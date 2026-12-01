package io.github.dogbone0714.friendlinks.checker;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Locale;
import java.util.regex.Pattern;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 抓取外部網頁的 HTML。
 *
 * <p>因為網址來自訪客提交，必須防範 SSRF：只允許 http/https、拒絕內網 / 回環位址、
 * 手動處理每一次轉址並重新驗證、限制回應大小與逾時。</p>
 */
@Slf4j
@Component
public class SafeHtmlFetcher {

    static final int MAX_BYTES = 2 * 1024 * 1024;
    static final int MAX_REDIRECTS = 5;
    static final String USER_AGENT =
        "Mozilla/5.0 (compatible; HaloFriendLinksUniverse/1.0; +https://github.com/dogbone0714/halo-friend-links)";

    private static final Pattern META_CHARSET =
        Pattern.compile("<meta[^>]+charset=[\"']?([\\w-]+)", Pattern.CASE_INSENSITIVE);

    private final HttpClient client = HttpClient.newBuilder()
        .followRedirects(HttpClient.Redirect.NEVER)
        .connectTimeout(Duration.ofSeconds(8))
        .build();

    public record Page(URI finalUri, int status, String html) {
        public boolean ok() {
            return status >= 200 && status < 300;
        }
    }

    public static class FetchException extends Exception {
        public FetchException(String message) {
            super(message);
        }
    }

    /**
     * 同步抓取；請在 boundedElastic 等可阻塞的執行緒呼叫。
     */
    public Page fetch(String url, Duration timeout) throws FetchException {
        var uri = UrlUtils.parseHttpUrl(url);
        if (uri == null) {
            throw new FetchException("不是合法的 http(s) 網址");
        }
        for (int i = 0; i <= MAX_REDIRECTS; i++) {
            assertPublicHost(uri.getHost());
            var request = HttpRequest.newBuilder(uri)
                .timeout(timeout)
                .header("User-Agent", USER_AGENT)
                .header("Accept", "text/html,application/xhtml+xml;q=0.9,*/*;q=0.5")
                .GET()
                .build();
            HttpResponse<InputStream> response;
            try {
                response = client.send(request, HttpResponse.BodyHandlers.ofInputStream());
            } catch (IOException e) {
                throw new FetchException("連線失敗：" + e.getClass().getSimpleName()
                    + (e.getMessage() == null ? "" : " " + e.getMessage()));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new FetchException("連線被中斷");
            }
            int status = response.statusCode();
            if (status >= 300 && status < 400) {
                closeQuietly(response.body());
                var location = response.headers().firstValue("Location").orElse(null);
                if (location == null) {
                    throw new FetchException("轉址缺少 Location (" + status + ")");
                }
                var next = UrlUtils.parseHttpUrl(uri.resolve(location).toString());
                if (next == null) {
                    throw new FetchException("轉址目標不合法：" + location);
                }
                uri = next;
                continue;
            }
            var contentType = response.headers().firstValue("Content-Type").orElse("");
            byte[] body;
            try (var in = response.body()) {
                body = readLimited(in);
            } catch (IOException e) {
                throw new FetchException("讀取回應失敗：" + e.getMessage());
            }
            return new Page(uri, status, decode(body, contentType));
        }
        throw new FetchException("轉址次數過多");
    }

    static void assertPublicHost(String host) throws FetchException {
        InetAddress[] addresses;
        try {
            addresses = InetAddress.getAllByName(host);
        } catch (UnknownHostException e) {
            throw new FetchException("找不到網域：" + host);
        }
        for (var address : addresses) {
            if (isPrivate(address)) {
                throw new FetchException("拒絕存取內部網路位址：" + host);
            }
        }
    }

    static boolean isPrivate(InetAddress address) {
        if (address.isAnyLocalAddress() || address.isLoopbackAddress()
            || address.isLinkLocalAddress() || address.isSiteLocalAddress()
            || address.isMulticastAddress()) {
            return true;
        }
        var bytes = address.getAddress();
        if (address instanceof Inet6Address) {
            // fc00::/7 唯一本地位址
            return (bytes[0] & 0xfe) == 0xfc;
        }
        int b0 = bytes[0] & 0xff;
        int b1 = bytes[1] & 0xff;
        // 100.64.0.0/10 電信級 NAT、0.0.0.0/8
        return (b0 == 100 && b1 >= 64 && b1 <= 127) || b0 == 0;
    }

    private static byte[] readLimited(InputStream in) throws IOException {
        var out = new ByteArrayOutputStream();
        var buffer = new byte[8192];
        int read;
        while ((read = in.read(buffer)) != -1) {
            int allowed = Math.min(read, MAX_BYTES - out.size());
            out.write(buffer, 0, allowed);
            if (out.size() >= MAX_BYTES) {
                break;
            }
        }
        return out.toByteArray();
    }

    static String decode(byte[] body, String contentType) {
        var charset = charsetFrom(contentType);
        if (charset == null) {
            var head = new String(body, 0, Math.min(body.length, 4096), StandardCharsets.ISO_8859_1);
            var m = META_CHARSET.matcher(head);
            if (m.find()) {
                charset = safeCharset(m.group(1));
            }
        }
        return new String(body, charset == null ? StandardCharsets.UTF_8 : charset);
    }

    private static Charset charsetFrom(String contentType) {
        var lower = contentType.toLowerCase(Locale.ROOT);
        var idx = lower.indexOf("charset=");
        if (idx < 0) {
            return null;
        }
        var name = contentType.substring(idx + 8).split("[;\\s]")[0].replace("\"", "");
        return safeCharset(name);
    }

    private static Charset safeCharset(String name) {
        try {
            return Charset.forName(name);
        } catch (Exception e) {
            return null;
        }
    }

    private static void closeQuietly(InputStream in) {
        try {
            in.close();
        } catch (IOException ignored) {
            // ignore
        }
    }
}

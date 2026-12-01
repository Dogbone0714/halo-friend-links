package io.github.dogbone0714.friendlinks.checker;

import java.net.URI;
import java.util.Locale;
import org.springframework.lang.Nullable;

public final class UrlUtils {

    private UrlUtils() {
    }

    /**
     * 解析 http(s) 網址；不合法時回傳 null。
     */
    @Nullable
    public static URI parseHttpUrl(@Nullable String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            var uri = URI.create(raw.trim());
            var scheme = uri.getScheme();
            if (scheme == null || uri.getHost() == null) {
                return null;
            }
            scheme = scheme.toLowerCase(Locale.ROOT);
            if (!scheme.equals("http") && !scheme.equals("https")) {
                return null;
            }
            return uri;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /**
     * 將網域正規化：轉小寫、去掉結尾的點與 www. 前綴。
     */
    @Nullable
    public static String normalizeHost(@Nullable String host) {
        if (host == null || host.isBlank()) {
            return null;
        }
        var h = host.trim().toLowerCase(Locale.ROOT);
        while (h.endsWith(".")) {
            h = h.substring(0, h.length() - 1);
        }
        if (h.startsWith("www.")) {
            h = h.substring(4);
        }
        return h.isEmpty() ? null : h;
    }

    @Nullable
    public static String hostOf(@Nullable String url) {
        var uri = parseHttpUrl(url);
        return uri == null ? null : normalizeHost(uri.getHost());
    }
}

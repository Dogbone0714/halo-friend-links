package io.github.dogbone0714.friendlinks.checker;

import java.net.URI;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

/**
 * 純函式的 HTML 分析器：找出頁面上指向指定網域的連結，並收集所有對外連結的網域。
 */
public final class BacklinkDetector {

    /** 每個頁面最多記錄多少個對外網域，避免巨型頁面撐爆儲存。 */
    public static final int MAX_OUTBOUND_HOSTS = 500;

    private static final Pattern LINK_PAGE_HINT = Pattern.compile(
        "友鏈|友链|友情鏈接|友情链接|友站|朋友|鄰居|邻居|blogroll|friends?|links?",
        Pattern.CASE_INSENSITIVE);

    private BacklinkDetector() {
    }

    public record Analysis(
        String title,
        Optional<String> backlinkHref,
        Set<String> outboundHosts
    ) {
        public boolean found() {
            return backlinkHref.isPresent();
        }
    }

    public static Document parse(String html, String baseUri) {
        return Jsoup.parse(html, baseUri);
    }

    /**
     * 分析頁面。
     *
     * @param doc 已解析的 HTML
     * @param pageHost 此頁面自己的網域（站內連結不算對外連結）
     * @param targetHosts 要尋找的網域（本站，已正規化）
     */
    public static Analysis analyze(Document doc, String pageHost, Collection<String> targetHosts) {
        var self = UrlUtils.normalizeHost(pageHost);
        String backlink = null;
        var outbound = new LinkedHashSet<String>();
        for (Element a : doc.select("a[href]")) {
            var href = a.absUrl("href");
            var host = UrlUtils.hostOf(href);
            if (host == null || host.equals(self)) {
                continue;
            }
            if (backlink == null && matchesAny(host, targetHosts)) {
                backlink = href;
            }
            if (outbound.size() < MAX_OUTBOUND_HOSTS) {
                outbound.add(host);
            }
        }
        return new Analysis(doc.title(), Optional.ofNullable(backlink), outbound);
    }

    /**
     * 網域相符：完全相同，或是目標網域的子網域（例如 blog.example.com 對 example.com 不算，
     * 但 example.com 對 example.com 算）。只做完全比對以避免誤判。
     */
    static boolean matchesAny(String host, Collection<String> targets) {
        for (String t : targets) {
            if (host.equals(t)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 從首頁中猜出可能的友鏈頁網址，依可信度排序。
     */
    public static List<String> guessLinkPages(Document doc, String pageHost) {
        var self = UrlUtils.normalizeHost(pageHost);
        var result = new LinkedHashSet<String>();
        for (Element a : doc.select("a[href]")) {
            var href = a.absUrl("href");
            var host = UrlUtils.hostOf(href);
            if (host == null || !host.equals(self)) {
                continue;
            }
            var text = (a.text() + " " + a.attr("title")).toLowerCase(Locale.ROOT);
            var path = Optional.ofNullable(URI.create(href).getPath()).orElse("")
                .toLowerCase(Locale.ROOT);
            if (LINK_PAGE_HINT.matcher(text).find() || path.matches(
                ".*/(links?|friends?|friend-links?|flinks?|blogroll)/?(index\\.html?)?$")) {
                result.add(stripFragment(href));
            }
            if (result.size() >= 3) {
                break;
            }
        }
        return List.copyOf(result);
    }

    private static String stripFragment(String href) {
        var i = href.indexOf('#');
        return i >= 0 ? href.substring(0, i) : href;
    }
}

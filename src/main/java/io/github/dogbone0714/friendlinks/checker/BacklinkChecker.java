package io.github.dogbone0714.friendlinks.checker;

import io.github.dogbone0714.friendlinks.extension.FriendLink.BacklinkState;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 實際走訪對方網站、判斷是否有反向連結。同步執行，呼叫端需在可阻塞的執行緒上執行。
 */
@Component
@RequiredArgsConstructor
public class BacklinkChecker {

    private final SafeHtmlFetcher fetcher;

    public record Result(
        BacklinkState state,
        String backlinkHref,
        String checkedPage,
        Integer httpStatus,
        String siteTitle,
        String message,
        List<String> outboundHosts
    ) {
    }

    public Result check(String siteUrl, String linkPageUrl, Collection<String> selfHosts,
        Duration timeout) {
        if (selfHosts.isEmpty()) {
            return new Result(BacklinkState.UNKNOWN, null, null, null, null,
                "無法判斷本站網域，請先在 Halo 設定外部存取網址", List.of());
        }
        boolean explicitPage = linkPageUrl != null && !linkPageUrl.isBlank();
        var firstUrl = explicitPage ? linkPageUrl.trim() : siteUrl;

        SafeHtmlFetcher.Page first;
        try {
            first = fetcher.fetch(firstUrl, timeout);
        } catch (SafeHtmlFetcher.FetchException e) {
            return new Result(BacklinkState.UNREACHABLE, null, firstUrl, null, null,
                e.getMessage(), List.of());
        }
        if (!first.ok()) {
            return new Result(BacklinkState.UNREACHABLE, null, first.finalUri().toString(),
                first.status(), null, "HTTP " + first.status(), List.of());
        }
        var doc = BacklinkDetector.parse(first.html(), first.finalUri().toString());
        var pageHost = first.finalUri().getHost();
        var analysis = BacklinkDetector.analyze(doc, pageHost, selfHosts);
        var siteTitle = analysis.title();

        if (analysis.found() || explicitPage) {
            return toResult(analysis, first, siteTitle, explicitPage ? null : "在首頁找到");
        }

        // 沒指定友鏈頁且首頁沒找到：嘗試從首頁導覽列猜出友鏈頁。
        var notes = new ArrayList<String>();
        Result bestMissing = null;
        for (String candidate : BacklinkDetector.guessLinkPages(doc, pageHost)) {
            try {
                var page = fetcher.fetch(candidate, timeout);
                if (!page.ok()) {
                    notes.add(candidate + " → HTTP " + page.status());
                    continue;
                }
                var cDoc = BacklinkDetector.parse(page.html(), page.finalUri().toString());
                var cAnalysis = BacklinkDetector.analyze(cDoc, page.finalUri().getHost(), selfHosts);
                if (cAnalysis.found()) {
                    return toResult(cAnalysis, page, siteTitle, "自動探索到友鏈頁");
                }
                if (bestMissing == null) {
                    bestMissing = toResult(cAnalysis, page, siteTitle,
                        "自動探索到友鏈頁，但沒有本站連結");
                }
            } catch (SafeHtmlFetcher.FetchException e) {
                notes.add(candidate + " → " + e.getMessage());
            }
        }
        if (bestMissing != null) {
            return bestMissing;
        }
        var msg = "首頁找不到本站連結，也沒有探索到友鏈頁"
            + (notes.isEmpty() ? "" : "（" + String.join("；", notes) + "）");
        return new Result(BacklinkState.MISSING, null, first.finalUri().toString(), first.status(),
            siteTitle, msg, List.copyOf(analysis.outboundHosts()));
    }

    private static Result toResult(BacklinkDetector.Analysis analysis, SafeHtmlFetcher.Page page,
        String siteTitle, String note) {
        var state = analysis.found() ? BacklinkState.FOUND : BacklinkState.MISSING;
        return new Result(state, analysis.backlinkHref().orElse(null), page.finalUri().toString(),
            page.status(), siteTitle, note, List.copyOf(analysis.outboundHosts()));
    }
}

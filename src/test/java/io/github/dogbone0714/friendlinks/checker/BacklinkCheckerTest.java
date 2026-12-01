package io.github.dogbone0714.friendlinks.checker;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.dogbone0714.friendlinks.extension.FriendLink.BacklinkState;
import java.net.URI;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;

class BacklinkCheckerTest {

    private final SafeHtmlFetcher fetcher = mock(SafeHtmlFetcher.class);
    private final BacklinkChecker checker = new BacklinkChecker(fetcher);
    private final Duration timeout = Duration.ofSeconds(5);

    private static SafeHtmlFetcher.Page page(String url, String html) {
        return new SafeHtmlFetcher.Page(URI.create(url), 200, html);
    }

    @Test
    void discoversLinkPageFromHomepage() throws Exception {
        when(fetcher.fetch(eq("https://friend.com"), any())).thenReturn(page("https://friend.com/",
            "<title>Friend</title><a href='/links'>友鏈</a>"));
        when(fetcher.fetch(eq("https://friend.com/links"), any())).thenReturn(page(
            "https://friend.com/links", "<a href='https://me.dev'>me</a><a href='https://c.org'>c</a>"));

        var r = checker.check("https://friend.com", null, List.of("me.dev"), timeout);

        assertThat(r.state()).isEqualTo(BacklinkState.FOUND);
        assertThat(r.checkedPage()).isEqualTo("https://friend.com/links");
        assertThat(r.siteTitle()).isEqualTo("Friend");
        assertThat(r.outboundHosts()).containsExactly("me.dev", "c.org");
    }

    @Test
    void explicitLinkPageWithoutBacklinkIsMissing() throws Exception {
        when(fetcher.fetch(eq("https://friend.com/flinks"), any())).thenReturn(
            page("https://friend.com/flinks", "<a href='https://x.org'>x</a>"));

        var r = checker.check("https://friend.com", "https://friend.com/flinks",
            List.of("me.dev"), timeout);

        assertThat(r.state()).isEqualTo(BacklinkState.MISSING);
        assertThat(r.outboundHosts()).containsExactly("x.org");
    }

    @Test
    void unreachableSite() throws Exception {
        when(fetcher.fetch(any(), any())).thenThrow(new SafeHtmlFetcher.FetchException("逾時"));
        var r = checker.check("https://down.com", null, List.of("me.dev"), timeout);
        assertThat(r.state()).isEqualTo(BacklinkState.UNREACHABLE);
        assertThat(r.message()).isEqualTo("逾時");
    }

    @Test
    void httpErrorIsUnreachable() throws Exception {
        when(fetcher.fetch(any(), any())).thenReturn(
            new SafeHtmlFetcher.Page(URI.create("https://a.com"), 503, ""));
        var r = checker.check("https://a.com", null, List.of("me.dev"), timeout);
        assertThat(r.state()).isEqualTo(BacklinkState.UNREACHABLE);
        assertThat(r.httpStatus()).isEqualTo(503);
    }
}

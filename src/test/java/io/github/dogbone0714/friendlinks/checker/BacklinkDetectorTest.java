package io.github.dogbone0714.friendlinks.checker;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class BacklinkDetectorTest {

    private static final String PAGE = """
        <html><head><title>小明的友鏈</title></head><body>
          <nav><a href="/">首頁</a><a href="/links">友情鏈接</a><a href="/about">關於</a></nav>
          <ul>
            <li><a href="https://alice.dev/">Alice</a></li>
            <li><a href="https://WWW.MyBlog.com/posts/1">我的部落格</a></li>
            <li><a href="//bob.io">Bob</a></li>
            <li><a href="mailto:me@x.com">信箱</a></li>
            <li><a href="https://alice.dev/about">Alice 2</a></li>
          </ul>
        </body></html>
        """;

    @Test
    void findsBacklinkIgnoringCaseAndWww() {
        var doc = BacklinkDetector.parse(PAGE, "https://xiaoming.net/links");
        var result = BacklinkDetector.analyze(doc, "xiaoming.net", List.of("myblog.com"));

        assertThat(result.found()).isTrue();
        assertThat(result.backlinkHref()).contains("https://WWW.MyBlog.com/posts/1");
        assertThat(result.title()).isEqualTo("小明的友鏈");
    }

    @Test
    void collectsDistinctOutboundHostsExcludingSelf() {
        var doc = BacklinkDetector.parse(PAGE, "https://xiaoming.net/links");
        var result = BacklinkDetector.analyze(doc, "www.xiaoming.net", List.of("nope.com"));

        assertThat(result.found()).isFalse();
        assertThat(result.outboundHosts()).containsExactly("alice.dev", "myblog.com", "bob.io");
    }

    @Test
    void subdomainIsNotTreatedAsBacklink() {
        var html = "<a href='https://evil.myblog.com.attacker.io'>x</a>"
            + "<a href='https://blog.myblog.com'>y</a>";
        var doc = BacklinkDetector.parse(html, "https://a.com");
        var result = BacklinkDetector.analyze(doc, "a.com", List.of("myblog.com"));
        assertThat(result.found()).isFalse();
    }

    @Test
    void guessesLinkPagesFromNavigation() {
        var doc = BacklinkDetector.parse(PAGE, "https://xiaoming.net/");
        assertThat(BacklinkDetector.guessLinkPages(doc, "xiaoming.net"))
            .containsExactly("https://xiaoming.net/links");
    }

    @Test
    void guessesByPathWhenTextIsNotHelpful() {
        var doc = BacklinkDetector.parse("<a href='/friends/'>🌟</a><a href='https://other.com/links'>x</a>",
            "https://a.com/");
        assertThat(BacklinkDetector.guessLinkPages(doc, "a.com"))
            .containsExactly("https://a.com/friends/");
    }
}

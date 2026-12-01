package io.github.dogbone0714.friendlinks.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.ZoneOffset;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class SubmissionRequestTest {

    private static SubmissionRequest req(String name, String url, String linkPage, String email) {
        return new SubmissionRequest(name, url, null, null, linkPage, email, null, null).trimmed();
    }

    @Test
    void validSubmission() {
        assertThat(req(" 小明 ", "https://xm.net", "https://www.xm.net/links", "a@b.co")
            .validate(true)).isEmpty();
    }

    @Test
    void rejectsBadInput() {
        assertThat(req("", "javascript:alert(1)", null, "nope").validate(true))
            .contains("請填寫網站名稱", "網站網址必須是 http:// 或 https:// 開頭的完整網址",
                "請填寫放置本站連結的友鏈頁網址", "信箱格式不正確");
    }

    @Test
    void linkPageMustBeSameSite() {
        assertThat(req("x", "https://a.com", "https://b.com/links", null).validate(false))
            .containsExactly("友鏈頁必須和網站在同一個網域");
    }

    @Test
    void honeypot() {
        assertThat(new SubmissionRequest("x", "https://a.com", null, null, null, null, null,
            "spam").trimmed().isBot()).isTrue();
    }

    @Test
    void rateLimiter() {
        var now = new Instant[] {Instant.parse("2026-01-01T00:00:00Z")};
        var clock = new Clock() {
            @Override public ZoneOffset getZone() { return ZoneOffset.UTC; }
            @Override public Clock withZone(java.time.ZoneId zone) { return this; }
            @Override public Instant instant() { return now[0]; }
        };
        var limiter = new SubmissionRateLimiter(clock);
        assertThat(limiter.tryAcquire("ip")).isTrue();
        assertThat(limiter.tryAcquire("ip")).isTrue();
        assertThat(limiter.tryAcquire("ip")).isTrue();
        assertThat(limiter.tryAcquire("ip")).isFalse();
        assertThat(limiter.tryAcquire("other")).isTrue();
        now[0] = now[0].plus(Duration.ofMinutes(11));
        assertThat(limiter.tryAcquire("ip")).isTrue();
    }
}

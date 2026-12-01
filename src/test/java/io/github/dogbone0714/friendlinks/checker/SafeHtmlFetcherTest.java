package io.github.dogbone0714.friendlinks.checker;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.junit.jupiter.api.Test;

class SafeHtmlFetcherTest {

    @Test
    void detectsPrivateAddresses() throws Exception {
        for (var ip : new String[] {"127.0.0.1", "10.1.2.3", "192.168.0.1", "172.16.5.5",
            "169.254.169.254", "0.0.0.0", "100.64.0.1", "::1", "fd00::1", "fe80::1"}) {
            assertThat(SafeHtmlFetcher.isPrivate(InetAddress.getByName(ip))).as(ip).isTrue();
        }
        for (var ip : new String[] {"1.1.1.1", "8.8.8.8", "2606:4700:4700::1111"}) {
            assertThat(SafeHtmlFetcher.isPrivate(InetAddress.getByName(ip))).as(ip).isFalse();
        }
    }

    @Test
    void refusesLoopbackAndBadSchemes() {
        var fetcher = new SafeHtmlFetcher();
        assertThatThrownBy(() -> fetcher.fetch("http://127.0.0.1:8090/", Duration.ofSeconds(2)))
            .isInstanceOf(SafeHtmlFetcher.FetchException.class)
            .hasMessageContaining("內部網路");
        assertThatThrownBy(() -> fetcher.fetch("file:///etc/passwd", Duration.ofSeconds(2)))
            .isInstanceOf(SafeHtmlFetcher.FetchException.class);
    }

    @Test
    void decodesUsingMetaCharset() {
        var html = "<meta charset=\"big5\"><p>友鏈</p>";
        var bytes = html.getBytes(java.nio.charset.Charset.forName("Big5"));
        assertThat(SafeHtmlFetcher.decode(bytes, "text/html")).contains("友鏈");
        assertThat(SafeHtmlFetcher.decode("友鏈".getBytes(StandardCharsets.UTF_8),
            "text/html; charset=UTF-8")).isEqualTo("友鏈");
    }
}

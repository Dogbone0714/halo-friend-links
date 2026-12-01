package io.github.dogbone0714.friendlinks.service;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.dogbone0714.friendlinks.extension.FriendLink;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class FriendLinkServiceTest {

    @Test
    void checkDueLogic() {
        var link = new FriendLink();
        link.getSpec().setUrl("https://a.com");
        var now = Instant.parse("2026-06-01T00:00:00Z");
        var day = Duration.ofDays(1);

        assertThat(FriendLinkService.isCheckDue(link, day, now)).as("never checked").isTrue();

        link.getStatus().setLastCheckedAt(now.minus(Duration.ofHours(2)));
        link.getStatus().setCheckedFingerprint(FriendLinkService.fingerprint(link));
        assertThat(FriendLinkService.isCheckDue(link, day, now)).as("fresh").isFalse();

        link.getSpec().setLinkPageUrl("https://a.com/links");
        assertThat(FriendLinkService.isCheckDue(link, day, now)).as("url changed").isTrue();

        link.getStatus().setCheckedFingerprint(FriendLinkService.fingerprint(link));
        link.getStatus().setLastCheckedAt(now.minus(Duration.ofHours(25)));
        assertThat(FriendLinkService.isCheckDue(link, day, now)).as("expired").isTrue();
    }

    @Test
    void settingsDefaultsAndClamping() {
        var s = PluginSettings.defaults();
        assertThat(s.check().interval()).isEqualTo(Duration.ofHours(24));
        assertThat(s.submission().isEnabled()).isTrue();
        assertThat(s.submission().autoApproveMode()).isEqualTo(PluginSettings.AutoApprove.BACKLINK);
        var custom = new PluginSettings(
            new PluginSettings.Basic(null, null, "https://old.me.dev/\nwww.Alias.io , x.com"),
            new PluginSettings.Submission(false, "garbage", true),
            new PluginSettings.Check(0, 999, null, null, null));
        assertThat(custom.basic().aliasHosts()).containsExactly("old.me.dev", "alias.io", "x.com");
        assertThat(custom.submission().autoApproveMode()).isEqualTo(PluginSettings.AutoApprove.NONE);
        assertThat(custom.check().interval()).isEqualTo(Duration.ofHours(1));
        assertThat(custom.check().timeout()).isEqualTo(Duration.ofSeconds(60));
    }
}

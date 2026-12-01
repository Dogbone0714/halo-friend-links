package io.github.dogbone0714.friendlinks.service;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.dogbone0714.friendlinks.extension.FriendLink;
import io.github.dogbone0714.friendlinks.extension.FriendLink.BacklinkState;
import io.github.dogbone0714.friendlinks.vo.GraphVo;
import java.util.List;
import org.junit.jupiter.api.Test;
import run.halo.app.extension.Metadata;

class GraphServiceTest {

    private static FriendLink friend(String name, String url, BacklinkState state,
        String... outbound) {
        var f = new FriendLink();
        var m = new Metadata();
        m.setName(name);
        f.setMetadata(m);
        f.getSpec().setDisplayName(name);
        f.getSpec().setUrl(url);
        f.getSpec().setState(FriendLink.State.APPROVED);
        f.getStatus().setBacklink(state);
        f.getStatus().setOutboundHosts(List.of(outbound));
        return f;
    }

    private final SettingsService.SiteInfo site = new SettingsService.SiteInfo(
        "我的站", "https://me.dev", null, null, List.of("me.dev"));

    @Test
    void buildsUniverse() {
        var friends = List.of(
            friend("a", "https://a.com", BacklinkState.FOUND, "me.dev", "b.com", "shared.net",
                "github.com"),
            friend("b", "https://www.b.com", BacklinkState.MISSING, "a.com", "shared.net",
                "github.com"),
            friend("c", "https://c.com", BacklinkState.UNKNOWN, "a.com", "lonely.org"),
            // 同網域重複的友站只算一次
            friend("a2", "https://a.com/blog", BacklinkState.FOUND));

        var g = GraphService.build(friends, site, PluginSettings.defaults());

        assertThat(g.stats().friends()).isEqualTo(3);
        assertThat(g.stats().mutual()).isEqualTo(1);
        assertThat(g.stats().oneWay()).isEqualTo(1);
        assertThat(g.stats().unknown()).isEqualTo(1);
        assertThat(g.edges()).contains(
            new GraphVo.Edge("self", "a", "mutual"),
            new GraphVo.Edge("self", "b", "oneway"),
            new GraphVo.Edge("self", "c", "unknown"),
            new GraphVo.Edge("a", "b", "friend-mutual"),
            new GraphVo.Edge("c", "a", "friend-oneway"));
        assertThat(g.stats().friendToFriend()).isEqualTo(2);

        // shared.net 被兩位朋友連到 → 發現的星球；github.com 是常見平台被忽略；lonely.org 只有一位
        assertThat(g.nodes()).extracting(GraphVo.Node::id)
            .contains("host:shared.net")
            .doesNotContain("host:github.com", "host:lonely.org", "a2");
        assertThat(g.stats().discovered()).isEqualTo(1);
        assertThat(g.self().degree()).isEqualTo(3);
    }

    @Test
    void discoveredCanBeDisabled() {
        var settings = new PluginSettings(null, null,
            new PluginSettings.Check(null, null, false, null, null));
        var g = GraphService.build(List.of(
            friend("a", "https://a.com", BacklinkState.FOUND, "x.com"),
            friend("b", "https://b.com", BacklinkState.FOUND, "x.com")), site, settings);
        assertThat(g.stats().discovered()).isZero();
        assertThat(g.nodes()).hasSize(2);
    }
}

package io.github.dogbone0714.friendlinks.service;

import io.github.dogbone0714.friendlinks.checker.UrlUtils;
import io.github.dogbone0714.friendlinks.extension.FriendLink;
import io.github.dogbone0714.friendlinks.extension.FriendLink.BacklinkState;
import io.github.dogbone0714.friendlinks.vo.GraphVo;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;

@Service
@RequiredArgsConstructor
public class GraphService {

    public static final String SELF_ID = "self";
    static final int MAX_DISCOVERED = 150;

    /** 幾乎每個部落格都會連到的平台，不算「發現的星球」。 */
    static final Set<String> COMMON_PLATFORMS = Set.of(
        "github.com", "gitlab.com", "gitee.com", "twitter.com", "x.com", "facebook.com",
        "instagram.com", "threads.net", "youtube.com", "bilibili.com", "space.bilibili.com",
        "weibo.com", "zhihu.com", "t.me", "telegram.me", "linkedin.com", "google.com",
        "halo.run", "docs.halo.run", "wordpress.org", "wordpress.com", "hexo.io",
        "gohugo.io", "typecho.org", "jekyllrb.com", "creativecommons.org",
        "beian.miit.gov.cn", "beian.gov.cn", "icp.gov.moe", "cloudflare.com",
        "vercel.com", "netlify.com", "upyun.com", "foreverblog.cn", "travellings.cn",
        "travellings.link", "feedly.com", "mastodon.social", "discord.gg", "reddit.com",
        "medium.com", "notion.so", "patreon.com", "afdian.com", "afdian.net", "ko-fi.com",
        "buymeacoffee.com", "plausible.io", "umami.is", "jsdelivr.net", "unpkg.com");

    private final FriendLinkService friendLinkService;
    private final SettingsService settingsService;

    public Mono<GraphVo> build() {
        return Mono.zip(friendLinkService.listApproved().collectList(),
                settingsService.siteInfo(), settingsService.load())
            .map(t -> build(t.getT1(), t.getT2(), t.getT3()));
    }

    static GraphVo build(List<FriendLink> friends, SettingsService.SiteInfo site,
        PluginSettings settings) {
        var selfHosts = new HashSet<>(site.hosts());
        var self = new GraphVo.Node(SELF_ID, site.title(), site.url(),
            site.hosts().isEmpty() ? null : site.hosts().getFirst(), site.logo(), "self",
            null, null, 0);

        // host -> friend name（同一網域只保留第一筆）
        var byHost = new LinkedHashMap<String, FriendLink>();
        for (var f : friends) {
            var host = UrlUtils.hostOf(f.getSpec().getUrl());
            if (host != null && !selfHosts.contains(host)) {
                byHost.putIfAbsent(host, f);
            }
        }

        var edges = new ArrayList<GraphVo.Edge>();
        int mutual = 0;
        int oneWay = 0;
        int unknown = 0;
        int unreachable = 0;
        var degree = new HashMap<String, Integer>();

        for (var entry : byHost.entrySet()) {
            var f = entry.getValue();
            var id = f.getMetadata().getName();
            var state = Objects.requireNonNullElse(f.getStatusOrDefault().getBacklink(),
                BacklinkState.UNKNOWN);
            String kind;
            switch (state) {
                case FOUND -> {
                    kind = "mutual";
                    mutual++;
                }
                case MISSING -> {
                    kind = "oneway";
                    oneWay++;
                }
                case UNREACHABLE -> {
                    kind = "unknown";
                    unreachable++;
                }
                default -> {
                    kind = "unknown";
                    unknown++;
                }
            }
            edges.add(new GraphVo.Edge(SELF_ID, id, kind));
            bump(degree, SELF_ID);
            bump(degree, id);
        }

        // 友站之間的連線：A 的友鏈頁有 B 的網址
        var pairKinds = new LinkedHashMap<String, String[]>();
        int friendToFriend = 0;
        var externalRefs = new HashMap<String, Set<String>>();
        var ignored = new HashSet<>(COMMON_PLATFORMS);
        ignored.addAll(settings.check().ignoredHostList());

        for (var entry : byHost.entrySet()) {
            var aHost = entry.getKey();
            var a = entry.getValue().getMetadata().getName();
            var outbound = entry.getValue().getStatusOrDefault().getOutboundHosts();
            if (outbound == null) {
                continue;
            }
            for (var h : outbound) {
                if (h == null || h.equals(aHost) || selfHosts.contains(h)) {
                    continue;
                }
                var target = byHost.get(h);
                if (target != null) {
                    var b = target.getMetadata().getName();
                    var key = a.compareTo(b) < 0 ? a + "\u0000" + b : b + "\u0000" + a;
                    var existing = pairKinds.get(key);
                    if (existing == null) {
                        pairKinds.put(key, new String[] {a, b, "oneway"});
                    } else if (!existing[0].equals(a)) {
                        existing[2] = "mutual";
                    }
                } else if (!ignored.contains(h)) {
                    externalRefs.computeIfAbsent(h, k -> new HashSet<>()).add(a);
                }
            }
        }
        for (var p : pairKinds.values()) {
            edges.add(new GraphVo.Edge(p[0], p[1], "friend-" + p[2]));
            bump(degree, p[0]);
            bump(degree, p[1]);
            friendToFriend++;
        }

        var nodes = new ArrayList<GraphVo.Node>();
        int discovered = 0;
        if (settings.check().isShowDiscovered()) {
            int min = settings.check().minShared();
            var candidates = externalRefs.entrySet().stream()
                .filter(e -> e.getValue().size() >= min)
                .sorted((x, y) -> Integer.compare(y.getValue().size(), x.getValue().size()))
                .limit(MAX_DISCOVERED)
                .toList();
            for (var e : candidates) {
                var id = "host:" + e.getKey();
                for (var from : e.getValue()) {
                    edges.add(new GraphVo.Edge(from, id, "discovered"));
                    bump(degree, from);
                }
                degree.put(id, e.getValue().size());
                nodes.add(new GraphVo.Node(id, e.getKey(), "https://" + e.getKey(), e.getKey(),
                    null, "discovered", null, null, e.getValue().size()));
                discovered++;
            }
        }

        var friendNodes = new ArrayList<GraphVo.Node>();
        for (var entry : byHost.entrySet()) {
            var f = entry.getValue();
            var id = f.getMetadata().getName();
            var state = Objects.requireNonNullElse(f.getStatusOrDefault().getBacklink(),
                BacklinkState.UNKNOWN);
            friendNodes.add(new GraphVo.Node(id, f.getSpec().getDisplayName(), f.getSpec().getUrl(),
                entry.getKey(), f.getSpec().getLogo(), "friend", state.name(),
                f.getSpec().getGroup(), degree.getOrDefault(id, 0)));
        }
        friendNodes.addAll(nodes);

        var selfWithDegree = new GraphVo.Node(self.id(), self.label(), self.url(), self.host(),
            self.logo(), self.kind(), null, null, degree.getOrDefault(SELF_ID, 0));
        return new GraphVo(selfWithDegree, friendNodes, edges,
            new GraphVo.Stats(byHost.size(), mutual, oneWay, unknown, unreachable,
                friendToFriend, discovered));
    }

    private static void bump(Map<String, Integer> degree, String id) {
        degree.merge(id, 1, Integer::sum);
    }
}

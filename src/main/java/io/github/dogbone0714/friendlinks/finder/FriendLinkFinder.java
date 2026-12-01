package io.github.dogbone0714.friendlinks.finder;

import io.github.dogbone0714.friendlinks.service.FriendLinkService;
import io.github.dogbone0714.friendlinks.service.GraphService;
import io.github.dogbone0714.friendlinks.vo.FriendLinkVo;
import io.github.dogbone0714.friendlinks.vo.GraphVo;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import run.halo.app.theme.finders.Finder;

/**
 * 給主題模板使用：{@code ${friendLinkFinder.listAll()}}、
 * {@code ${friendLinkFinder.groupBy()}}、{@code ${friendLinkFinder.graph()}}。
 */
@Finder("friendLinkFinder")
@RequiredArgsConstructor
public class FriendLinkFinder {

    public static final String UNGROUPED = "其他";

    private final FriendLinkService friendLinkService;
    private final GraphService graphService;

    public Flux<FriendLinkVo> listAll() {
        return friendLinkService.listApproved().map(FriendLinkVo::from);
    }

    /** 只回傳雙向互連的友站。 */
    public Flux<FriendLinkVo> listMutual() {
        return listAll().filter(FriendLinkVo::mutual);
    }

    /** 依分組回傳，未分組的放在「其他」。 */
    public Mono<Map<String, List<FriendLinkVo>>> groupBy() {
        return listAll().collectList().map(list -> list.stream().collect(Collectors.groupingBy(
            v -> Objects.requireNonNullElse(blankToNull(v.group()), UNGROUPED),
            LinkedHashMap::new, Collectors.toList())));
    }

    public Mono<GraphVo> graph() {
        return graphService.build();
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s;
    }
}

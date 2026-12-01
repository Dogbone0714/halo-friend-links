package io.github.dogbone0714.friendlinks.endpoint;

import io.github.dogbone0714.friendlinks.extension.FriendLink;
import io.github.dogbone0714.friendlinks.service.FriendLinkService;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.server.RouterFunction;
import org.springframework.web.reactive.function.server.RouterFunctions;
import org.springframework.web.reactive.function.server.ServerResponse;
import reactor.core.publisher.Mono;
import run.halo.app.core.extension.endpoint.CustomEndpoint;
import run.halo.app.extension.GroupVersion;

/**
 * 後台 API：
 * <ul>
 *   <li>POST /apis/console.api.universe.friendlink.run/v1alpha1/friendlinks/{name}/check
 *   立即檢查某個友站</li>
 *   <li>POST /apis/console.api.universe.friendlink.run/v1alpha1/checks
 *   檢查全部（非拒絕的）友站，背景執行</li>
 * </ul>
 */
@Component
@RequiredArgsConstructor
public class ConsoleFriendLinkEndpoint implements CustomEndpoint {

    private final FriendLinkService friendLinkService;

    @Override
    public RouterFunction<ServerResponse> endpoint() {
        return RouterFunctions.route()
            .POST("/friendlinks/{name}/check", req -> friendLinkService
                .check(req.pathVariable("name"))
                .flatMap(link -> ServerResponse.ok().bodyValue(link)))
            .POST("/checks", req -> {
                friendLinkService.listAll()
                    .filter(l -> l.getSpec().getState() != FriendLink.State.REJECTED)
                    .flatMap(l -> friendLinkService.check(l.getMetadata().getName())
                        .onErrorResume(e -> Mono.empty()), 4)
                    .subscribe();
                return ServerResponse.accepted().bodyValue(Map.of("message", "已開始在背景檢查"));
            })
            .build();
    }

    @Override
    public GroupVersion groupVersion() {
        return new GroupVersion("console.api." + FriendLink.GROUP, FriendLink.VERSION);
    }
}

package io.github.dogbone0714.friendlinks.endpoint;

import io.github.dogbone0714.friendlinks.checker.UrlUtils;
import io.github.dogbone0714.friendlinks.extension.FriendLink;
import io.github.dogbone0714.friendlinks.service.FriendLinkService;
import io.github.dogbone0714.friendlinks.service.GraphService;
import io.github.dogbone0714.friendlinks.service.SettingsService;
import io.github.dogbone0714.friendlinks.service.SubmissionRateLimiter;
import io.github.dogbone0714.friendlinks.service.SubmissionRequest;
import io.github.dogbone0714.friendlinks.vo.FriendLinkVo;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.server.RouterFunction;
import org.springframework.web.reactive.function.server.RouterFunctions;
import org.springframework.web.reactive.function.server.ServerRequest;
import org.springframework.web.reactive.function.server.ServerResponse;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;
import run.halo.app.core.extension.endpoint.CustomEndpoint;
import run.halo.app.extension.GroupVersion;
import run.halo.app.extension.Metadata;
import run.halo.app.extension.ReactiveExtensionClient;

/**
 * 訪客（匿名）可使用的 API：
 * <ul>
 *   <li>GET  /apis/api.universe.friendlink.run/v1alpha1/friendlinks 已收錄友站</li>
 *   <li>GET  /apis/api.universe.friendlink.run/v1alpha1/graph 宇宙網絡圖</li>
 *   <li>GET  /apis/api.universe.friendlink.run/v1alpha1/site 本站資訊（交換連結用）</li>
 *   <li>POST /apis/api.universe.friendlink.run/v1alpha1/submissions 提交友站</li>
 * </ul>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PublicFriendLinkEndpoint implements CustomEndpoint {

    private final FriendLinkService friendLinkService;
    private final GraphService graphService;
    private final SettingsService settingsService;
    private final SubmissionRateLimiter rateLimiter;
    private final ReactiveExtensionClient client;

    @Override
    public RouterFunction<ServerResponse> endpoint() {
        return RouterFunctions.route()
            .GET("/friendlinks", this::listFriends)
            .GET("/graph", req -> ServerResponse.ok().body(graphService.build(), Object.class))
            .GET("/site", this::site)
            .POST("/submissions", this::submit)
            .build();
    }

    @Override
    public GroupVersion groupVersion() {
        return new GroupVersion("api." + FriendLink.GROUP, FriendLink.VERSION);
    }

    private Mono<ServerResponse> listFriends(ServerRequest request) {
        return friendLinkService.listApproved()
            .map(FriendLinkVo::from)
            .collectList()
            .flatMap(list -> ServerResponse.ok().bodyValue(list));
    }

    private Mono<ServerResponse> site(ServerRequest request) {
        return Mono.zip(settingsService.siteInfo(), settingsService.load())
            .flatMap(t -> {
                var site = t.getT1();
                var settings = t.getT2();
                var body = new LinkedHashMap<String, Object>();
                body.put("title", site.title());
                body.put("url", site.url());
                body.put("logo", site.logo());
                body.put("description", site.description());
                body.put("pageTitle", settings.basic().title());
                body.put("pageDescription", settings.basic().description());
                body.put("submissionEnabled", settings.submission().isEnabled());
                body.put("linkPageRequired", settings.submission().isLinkPageRequired());
                body.put("autoApprove", settings.submission().autoApproveMode().name());
                return ServerResponse.ok().bodyValue(body);
            });
    }

    private Mono<ServerResponse> submit(ServerRequest request) {
        return request.bodyToMono(SubmissionRequest.class)
            .switchIfEmpty(Mono.error(new IllegalArgumentException("缺少提交內容")))
            .map(SubmissionRequest::trimmed)
            .zipWith(settingsService.load())
            .flatMap(t -> {
                var body = t.getT1();
                var settings = t.getT2();
                if (!settings.submission().isEnabled()) {
                    return error(HttpStatus.FORBIDDEN, "目前沒有開放自助提交友站");
                }
                if (body.isBot()) {
                    // 蜜罐被填：假裝成功，不留下任何資料
                    return ServerResponse.accepted()
                        .bodyValue(Map.of("state", FriendLink.State.PENDING.name()));
                }
                List<String> errors = body.validate(settings.submission().isLinkPageRequired());
                if (!errors.isEmpty()) {
                    return ServerResponse.badRequest()
                        .bodyValue(Map.of("message", errors.getFirst(), "errors", errors));
                }
                var host = UrlUtils.hostOf(body.url());
                return settingsService.siteInfo().flatMap(site -> {
                    if (site.hosts().contains(host)) {
                        return error(HttpStatus.BAD_REQUEST, "這是本站自己的網址喔");
                    }
                    if (!rateLimiter.tryAcquire(clientIp(request))) {
                        return error(HttpStatus.TOO_MANY_REQUESTS, "提交太頻繁了，請稍後再試");
                    }
                    return friendLinkService.findByHost(host)
                        .flatMap(existing -> error(HttpStatus.CONFLICT,
                            existing.getSpec().getState() == FriendLink.State.REJECTED
                                ? "這個網站之前的申請未通過，請直接聯絡站長"
                                : "這個網站已經在名單中（或正在審核）囉"))
                        .switchIfEmpty(Mono.defer(() -> create(body)));
                });
            })
            .onErrorResume(IllegalArgumentException.class,
                e -> error(HttpStatus.BAD_REQUEST, e.getMessage()));
    }

    private Mono<ServerResponse> create(SubmissionRequest body) {
        var link = new FriendLink();
        var metadata = new Metadata();
        metadata.setGenerateName("friendlink-");
        link.setMetadata(metadata);
        var spec = link.getSpec();
        spec.setDisplayName(body.displayName());
        spec.setUrl(body.url());
        spec.setLogo(body.logo());
        spec.setDescription(body.description());
        spec.setLinkPageUrl(body.linkPageUrl());
        spec.setEmail(body.email());
        spec.setMessage(body.message());
        spec.setSource(FriendLink.Source.SUBMISSION);
        spec.setState(FriendLink.State.PENDING);
        spec.setPriority(0);
        return client.create(link)
            .doOnNext(created -> log.info("收到友站提交：{} {}", body.displayName(), body.url()))
            // 立刻檢查一次反向連結；若設定為自動收錄且已互連，就會直接通過。
            .flatMap(created -> friendLinkService.check(created.getMetadata().getName())
                .onErrorResume(e -> {
                    log.warn("檢查新提交的友站失敗：{}", e.getMessage());
                    return Mono.just(created);
                }))
            .subscribeOn(Schedulers.boundedElastic())
            .flatMap(saved -> ServerResponse.status(HttpStatus.CREATED).bodyValue(Map.of(
                "name", saved.getMetadata().getName(),
                "state", saved.getSpec().getState().name(),
                "backlink", saved.getStatusOrDefault().getBacklink().name(),
                "message", Optional.ofNullable(saved.getStatusOrDefault().getMessage()).orElse("")
            )));
    }

    static String clientIp(ServerRequest request) {
        var headers = request.headers();
        var real = headers.firstHeader("X-Real-IP");
        if (real != null && !real.isBlank()) {
            return real.trim();
        }
        var forwarded = headers.firstHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.remoteAddress()
            .map(a -> a.getAddress() == null ? a.getHostString() : a.getAddress().getHostAddress())
            .orElse("unknown");
    }

    private static Mono<ServerResponse> error(HttpStatus status, String message) {
        return ServerResponse.status(status).bodyValue(Map.of("message", message));
    }
}

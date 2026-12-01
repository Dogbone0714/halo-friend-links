package io.github.dogbone0714.friendlinks.route;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.dogbone0714.friendlinks.finder.FriendLinkFinder;
import io.github.dogbone0714.friendlinks.service.SettingsService;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.reactive.function.server.RouterFunction;
import org.springframework.web.reactive.function.server.RouterFunctions;
import org.springframework.web.reactive.function.server.ServerResponse;
import reactor.core.publisher.Mono;
import run.halo.app.infra.utils.JsonUtils;
import run.halo.app.theme.TemplateNameResolver;
import run.halo.app.theme.router.ModelConst;

/**
 * 前台頁面 /friends。主題若提供 friends.html 會優先使用主題的模板，
 * 否則使用外掛內建的宇宙頁面。
 */
@Configuration
@RequiredArgsConstructor
public class FriendsPageRouter {

    /** 保留 null 欄位，模板才能安全地判斷 {@code x.logo != null}。 */
    private static final ObjectMapper MAPPER = JsonUtils.mapper().copy()
        .setSerializationInclusion(JsonInclude.Include.ALWAYS);

    private final TemplateNameResolver templateNameResolver;
    private final SettingsService settingsService;
    private final FriendLinkFinder finder;

    @Bean
    RouterFunction<ServerResponse> friendLinksUniverseRoute() {
        return RouterFunctions.route()
            .GET("/friends", request -> Mono.zip(settingsService.load(),
                    settingsService.siteInfo(), finder.groupBy())
                .flatMap(t -> {
                    var model = new HashMap<String, Object>();
                    model.put(ModelConst.TEMPLATE_ID, "friends");
                    model.put("title", t.getT1().basic().title());
                    model.put("pageDescription", t.getT1().basic().description());
                    model.put("submissionEnabled", t.getT1().submission().isEnabled());
                    model.put("linkPageRequired", t.getT1().submission().isLinkPageRequired());
                    model.put("mySite", toMap(t.getT2()));
                    var groups = new LinkedHashMap<String, List<Map<String, Object>>>();
                    t.getT3().forEach((k, v) -> groups.put(k, v.stream().map(FriendsPageRouter::toMap).toList()));
                    model.put("groups", groups);
                    return templateNameResolver
                        .resolveTemplateNameOrDefault(request.exchange(), "friends")
                        .flatMap(name -> ServerResponse.ok().render(name, model));
                }))
            .build();
    }

    /** 模板一律使用 Map，避免 SpEL 在外掛類別載入器下呼叫 record 方法的問題。 */
    @SuppressWarnings("unchecked")
    static Map<String, Object> toMap(Object value) {
        return MAPPER.convertValue(value, Map.class);
    }
}

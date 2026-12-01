package io.github.dogbone0714.friendlinks.service;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.dogbone0714.friendlinks.checker.UrlUtils;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;
import run.halo.app.extension.ConfigMap;
import run.halo.app.extension.ReactiveExtensionClient;
import run.halo.app.infra.ExternalUrlSupplier;
import run.halo.app.infra.utils.JsonUtils;
import run.halo.app.plugin.ReactiveSettingFetcher;

@Component
@RequiredArgsConstructor
public class SettingsService {

    private final ReactiveSettingFetcher settingFetcher;
    private final ReactiveExtensionClient client;
    private final ExternalUrlSupplier externalUrlSupplier;

    /** 本站資訊：顯示在宇宙中心，也是訪客交換連結時要填的資料。 */
    public record SiteInfo(String title, String url, String logo, String description,
                           List<String> hosts) {
    }

    public Mono<PluginSettings> load() {
        var basic = settingFetcher.fetch(PluginSettings.GROUP_BASIC, PluginSettings.Basic.class)
            .map(Optional::of).defaultIfEmpty(Optional.empty());
        var submission = settingFetcher
            .fetch(PluginSettings.GROUP_SUBMISSION, PluginSettings.Submission.class)
            .map(Optional::of).defaultIfEmpty(Optional.empty());
        var check = settingFetcher.fetch(PluginSettings.GROUP_CHECK, PluginSettings.Check.class)
            .map(Optional::of).defaultIfEmpty(Optional.empty());
        return Mono.zip(basic, submission, check)
            .map(t -> new PluginSettings(t.getT1().orElse(null), t.getT2().orElse(null),
                t.getT3().orElse(null)))
            .onErrorReturn(PluginSettings.defaults());
    }

    public Mono<SiteInfo> siteInfo() {
        return Mono.zip(load(), systemBasic())
            .map(t -> {
                var settings = t.getT1();
                var basic = t.getT2();
                var url = siteUrl();
                var hosts = new LinkedHashSet<String>();
                Optional.ofNullable(UrlUtils.hostOf(url)).ifPresent(hosts::add);
                hosts.addAll(settings.basic().aliasHosts());
                return new SiteInfo(
                    text(basic, "title", "我的部落格"),
                    url,
                    text(basic, "logo", null),
                    text(basic, "subtitle", null),
                    new ArrayList<>(hosts));
            });
    }

    private String siteUrl() {
        try {
            var raw = externalUrlSupplier.getRaw();
            if (raw != null) {
                return raw.toString().replaceAll("/+$", "");
            }
        } catch (Exception ignored) {
            // fall through
        }
        return externalUrlSupplier.get().toString().replaceAll("/+$", "");
    }

    private Mono<JsonNode> systemBasic() {
        return client.fetch(ConfigMap.class, "system")
            .map(cm -> Optional.ofNullable(cm.getData()).map(d -> d.get("basic")).orElse("{}"))
            .map(json -> JsonUtils.jsonToObject(json, JsonNode.class))
            .onErrorResume(e -> Mono.empty())
            .defaultIfEmpty(JsonUtils.mapper().createObjectNode());
    }

    private static String text(JsonNode node, String field, String fallback) {
        var v = node.get(field);
        return v == null || v.isNull() || v.asText().isBlank() ? fallback : v.asText();
    }

}

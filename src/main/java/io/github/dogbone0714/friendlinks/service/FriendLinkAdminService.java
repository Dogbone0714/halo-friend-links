package io.github.dogbone0714.friendlinks.service;

import static io.github.dogbone0714.friendlinks.service.FriendLinkAdminException.CONFLICT;
import static io.github.dogbone0714.friendlinks.service.FriendLinkAdminException.INVALID_ARGUMENT;
import static io.github.dogbone0714.friendlinks.service.FriendLinkAdminException.NOT_FOUND;

import io.github.dogbone0714.friendlinks.checker.UrlUtils;
import io.github.dogbone0714.friendlinks.extension.FriendLink;
import io.github.dogbone0714.friendlinks.extension.FriendLink.Source;
import io.github.dogbone0714.friendlinks.extension.FriendLink.State;
import java.time.Duration;
import java.util.function.Consumer;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;
import reactor.util.retry.Retry;
import run.halo.app.extension.Metadata;
import run.halo.app.extension.ReactiveExtensionClient;

/**
 * 管理員對友站的新增、修改與審核。反向連結檢查由 Reconciler 在資料異動後自動進行。
 */
@Service
@RequiredArgsConstructor
public class FriendLinkAdminService {

    private final ReactiveExtensionClient client;
    private final FriendLinkService friendLinkService;
    private final SettingsService settingsService;

    /**
     * 要寫入的欄位。{@code null} 表示不變更，空字串表示清空（名稱與網址不可清空）。
     */
    public record Changes(
        String displayName,
        String url,
        String logo,
        String description,
        String linkPageUrl,
        String email,
        String group,
        Integer priority
    ) {
        boolean isEmpty() {
            return displayName == null && url == null && logo == null && description == null
                && linkPageUrl == null && email == null && group == null && priority == null;
        }
    }

    public Mono<FriendLink> get(String name) {
        return client.fetch(FriendLink.class, name)
            .filter(l -> l.getMetadata().getDeletionTimestamp() == null)
            .switchIfEmpty(Mono.error(() ->
                new FriendLinkAdminException(NOT_FOUND, "找不到友站：" + name)));
    }

    public Mono<FriendLink> create(Changes changes, State state) {
        return Mono.defer(() -> {
            var link = new FriendLink();
            var metadata = new Metadata();
            metadata.setGenerateName("friendlink-");
            link.setMetadata(metadata);
            link.getSpec().setSource(Source.ADMIN);
            link.getSpec().setState(state);
            apply(link.getSpec(), changes);
            return ensureHostAvailable(link).then(Mono.defer(() -> client.create(link)));
        });
    }

    public Mono<FriendLink> update(String name, Changes changes) {
        if (changes.isEmpty()) {
            return Mono.error(new FriendLinkAdminException(INVALID_ARGUMENT, "沒有指定要修改的欄位"));
        }
        return modify(name, link -> {
            var oldHost = UrlUtils.hostOf(link.getSpec().getUrl());
            apply(link.getSpec(), changes);
            var newHost = UrlUtils.hostOf(link.getSpec().getUrl());
            return newHost == null || newHost.equals(oldHost)
                ? Mono.empty() : ensureHostAvailable(link);
        });
    }

    public Mono<FriendLink> review(String name, State state) {
        return modify(name, link -> {
            link.getSpec().setState(state);
            return Mono.empty();
        });
    }

    /** 取得最新資料、套用變更後寫回；遇到版本衝突時重新來過。 */
    private Mono<FriendLink> modify(String name, Function<FriendLink, Mono<Void>> change) {
        return Mono.defer(() -> get(name)
                .flatMap(link -> change.apply(link)
                    .then(Mono.defer(() -> client.update(link)))))
            .retryWhen(Retry.backoff(5, Duration.ofMillis(100))
                .filter(OptimisticLockingFailureException.class::isInstance));
    }

    private Mono<Void> ensureHostAvailable(FriendLink link) {
        var host = UrlUtils.hostOf(link.getSpec().getUrl());
        return settingsService.siteInfo()
            .flatMap(site -> site.hosts().contains(host)
                ? Mono.<Void>error(new FriendLinkAdminException(INVALID_ARGUMENT, "這是本站自己的網址"))
                : Mono.<Void>empty())
            .then(Mono.defer(() -> friendLinkService.listAll()
                .filter(l -> host.equals(UrlUtils.hostOf(l.getSpec().getUrl()))
                    && !l.getMetadata().getName().equals(link.getMetadata().getName()))
                .next()
                .flatMap(existing -> Mono.<Void>error(new FriendLinkAdminException(CONFLICT,
                    "這個網域已經存在：" + existing.getMetadata().getName()
                        + "（" + existing.getSpec().getState() + "）")))));
    }

    private static void apply(FriendLink.Spec spec, Changes c) {
        set(c.displayName(), spec::setDisplayName);
        set(c.url(), spec::setUrl);
        set(c.logo(), spec::setLogo);
        set(c.description(), spec::setDescription);
        set(c.linkPageUrl(), spec::setLinkPageUrl);
        set(c.email(), spec::setEmail);
        set(c.group(), spec::setGroup);
        if (c.priority() != null) {
            spec.setPriority(c.priority());
        }
        validate(spec, c);
    }

    private static void set(String value, Consumer<String> setter) {
        if (value != null) {
            setter.accept(value.isBlank() ? null : value.strip());
        }
    }

    /** 沿用訪客提交的規則，但只檢查這次有動到的選填欄位，避免舊資料擋住無關的修改。 */
    private static void validate(FriendLink.Spec spec, Changes c) {
        var linkPageTouched = c.url() != null || c.linkPageUrl() != null;
        // Halo 附件的網址可能是站內相對路徑
        var checkLogo = c.logo() != null && !isSitePath(spec.getLogo());
        var errors = new SubmissionRequest(spec.getDisplayName(), spec.getUrl(),
            checkLogo ? spec.getLogo() : null,
            c.description() != null ? spec.getDescription() : null,
            linkPageTouched ? spec.getLinkPageUrl() : null,
            c.email() != null ? spec.getEmail() : null,
            null, null).validate(false);
        if (!errors.isEmpty()) {
            throw new FriendLinkAdminException(INVALID_ARGUMENT, String.join("；", errors));
        }
    }

    private static boolean isSitePath(String url) {
        return url != null && url.startsWith("/") && !url.startsWith("//");
    }
}

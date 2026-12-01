package io.github.dogbone0714.friendlinks.service;

import io.github.dogbone0714.friendlinks.checker.BacklinkChecker;
import io.github.dogbone0714.friendlinks.checker.UrlUtils;
import io.github.dogbone0714.friendlinks.extension.FriendLink;
import io.github.dogbone0714.friendlinks.extension.FriendLink.BacklinkState;
import io.github.dogbone0714.friendlinks.extension.FriendLink.Source;
import io.github.dogbone0714.friendlinks.extension.FriendLink.State;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.Objects;
import java.util.function.Predicate;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;
import reactor.util.retry.Retry;
import run.halo.app.extension.ReactiveExtensionClient;

@Slf4j
@Service
@RequiredArgsConstructor
public class FriendLinkService {

    /** 排序：優先級小的在前，其次依建立時間。 */
    public static final Comparator<FriendLink> DISPLAY_ORDER = Comparator
        .comparing((FriendLink l) -> Objects.requireNonNullElse(l.getSpec().getPriority(), 0))
        .thenComparing(l -> l.getMetadata().getCreationTimestamp(),
            Comparator.nullsLast(Comparator.naturalOrder()))
        .thenComparing(l -> l.getMetadata().getName());

    private final ReactiveExtensionClient client;
    private final SettingsService settingsService;
    private final BacklinkChecker checker;

    public Flux<FriendLink> listAll() {
        return client.list(FriendLink.class, notDeleting(), DISPLAY_ORDER);
    }

    public Flux<FriendLink> listApproved() {
        return client.list(FriendLink.class,
            notDeleting().and(l -> l.getSpec().getState() == State.APPROVED), DISPLAY_ORDER);
    }

    private static Predicate<FriendLink> notDeleting() {
        return l -> l.getMetadata().getDeletionTimestamp() == null;
    }

    public static String fingerprint(FriendLink link) {
        return Objects.toString(link.getSpec().getUrl(), "") + "|"
            + Objects.toString(link.getSpec().getLinkPageUrl(), "");
    }

    /** 是否該重新檢查：從沒查過、網址改了、或已超過檢查間隔。 */
    public static boolean isCheckDue(FriendLink link, Duration interval, Instant now) {
        var status = link.getStatusOrDefault();
        if (status.getLastCheckedAt() == null) {
            return true;
        }
        if (!fingerprint(link).equals(status.getCheckedFingerprint())) {
            return true;
        }
        return !status.getLastCheckedAt().plus(interval).isAfter(now);
    }

    /**
     * 檢查指定友站的反向連結並寫回 status。
     */
    public Mono<FriendLink> check(String name) {
        return Mono.zip(client.get(FriendLink.class, name), settingsService.load(),
                settingsService.siteInfo())
            .flatMap(t -> {
                var link = t.getT1();
                var settings = t.getT2();
                var site = t.getT3();
                return Mono.fromCallable(() -> checker.check(link.getSpec().getUrl(),
                        link.getSpec().getLinkPageUrl(), site.hosts(), settings.check().timeout()))
                    .subscribeOn(Schedulers.boundedElastic())
                    .flatMap(result -> save(name, fingerprint(link), result, settings));
            });
    }

    private Mono<FriendLink> save(String name, String fingerprint, BacklinkChecker.Result result,
        PluginSettings settings) {
        return Mono.defer(() -> client.get(FriendLink.class, name)
                .flatMap(latest -> {
                    var status = latest.getStatusOrDefault();
                    status.setBacklink(result.state());
                    status.setBacklinkHref(result.backlinkHref());
                    status.setCheckedPage(result.checkedPage());
                    status.setHttpStatus(result.httpStatus());
                    status.setSiteTitle(result.siteTitle());
                    status.setMessage(result.message());
                    status.setOutboundHosts(result.outboundHosts());
                    status.setLastCheckedAt(Instant.now());
                    status.setCheckedFingerprint(fingerprint);
                    var spec = latest.getSpec();
                    if (spec.getState() == State.PENDING
                        && spec.getSource() == Source.SUBMISSION
                        && result.state() == BacklinkState.FOUND
                        && settings.submission().autoApproveMode()
                        == PluginSettings.AutoApprove.BACKLINK) {
                        spec.setState(State.APPROVED);
                        log.info("友站 {} 已放上本站連結，自動收錄", spec.getDisplayName());
                    }
                    return client.update(latest);
                }))
            .retryWhen(Retry.backoff(5, Duration.ofMillis(100))
                .filter(OptimisticLockingFailureException.class::isInstance));
    }

    /** 依網域找出已存在的友站（任何狀態），用於避免重複提交。 */
    public Mono<FriendLink> findByHost(String host) {
        return listAll()
            .filter(l -> host.equals(UrlUtils.hostOf(l.getSpec().getUrl())))
            .next();
    }
}

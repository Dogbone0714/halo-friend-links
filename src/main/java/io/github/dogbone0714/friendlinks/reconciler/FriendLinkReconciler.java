package io.github.dogbone0714.friendlinks.reconciler;

import io.github.dogbone0714.friendlinks.extension.FriendLink;
import io.github.dogbone0714.friendlinks.service.FriendLinkService;
import io.github.dogbone0714.friendlinks.service.PluginSettings;
import io.github.dogbone0714.friendlinks.service.SettingsService;
import java.time.Duration;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import run.halo.app.extension.ExtensionClient;
import run.halo.app.extension.controller.Controller;
import run.halo.app.extension.controller.ControllerBuilder;
import run.halo.app.extension.controller.Reconciler;

/**
 * 定期為每個友站重新檢查反向連結。
 *
 * <p>新增、修改網址或超過檢查間隔時會觸發檢查，檢查完後再排程到下一次到期時間。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class FriendLinkReconciler implements Reconciler<Reconciler.Request> {

    private static final Duration CHECK_BLOCK_TIMEOUT = Duration.ofMinutes(3);

    private final ExtensionClient client;
    private final FriendLinkService friendLinkService;
    private final SettingsService settingsService;

    @Override
    public Result reconcile(Request request) {
        var link = client.fetch(FriendLink.class, request.name()).orElse(null);
        if (link == null || link.getMetadata().getDeletionTimestamp() != null
            || link.getSpec().getState() == FriendLink.State.REJECTED) {
            return Result.doNotRetry();
        }
        var settings = settingsService.load().blockOptional()
            .orElseGet(PluginSettings::defaults);
        var interval = settings.check().interval();
        var now = Instant.now();
        if (FriendLinkService.isCheckDue(link, interval, now)) {
            try {
                link = friendLinkService.check(request.name()).block(CHECK_BLOCK_TIMEOUT);
            } catch (Exception e) {
                log.warn("檢查友站 {} 失敗：{}", request.name(), e.getMessage());
                return Result.requeue(Duration.ofMinutes(30));
            }
            if (link == null) {
                return Result.doNotRetry();
            }
        }
        var last = link.getStatusOrDefault().getLastCheckedAt();
        var next = last == null ? interval : Duration.between(now, last.plus(interval));
        if (next.isNegative() || next.isZero()) {
            next = Duration.ofMinutes(1);
        }
        return Result.requeue(next);
    }

    @Override
    public Controller setupWith(ControllerBuilder builder) {
        return builder
            .extension(new FriendLink())
            .syncAllOnStart(true)
            .workerCount(2)
            .build();
    }
}

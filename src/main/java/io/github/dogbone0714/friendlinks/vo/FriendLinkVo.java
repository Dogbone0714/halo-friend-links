package io.github.dogbone0714.friendlinks.vo;

import io.github.dogbone0714.friendlinks.checker.UrlUtils;
import io.github.dogbone0714.friendlinks.extension.FriendLink;
import java.time.Instant;

/**
 * 對外公開的友站資料（不含信箱、留言等私人欄位）。
 */
public record FriendLinkVo(
    String name,
    String displayName,
    String url,
    String host,
    String logo,
    String description,
    String group,
    Integer priority,
    String backlink,
    boolean mutual,
    Instant lastCheckedAt,
    Instant createdAt
) {
    public static FriendLinkVo from(FriendLink link) {
        var spec = link.getSpec();
        var status = link.getStatusOrDefault();
        var backlink = status.getBacklink() == null
            ? FriendLink.BacklinkState.UNKNOWN : status.getBacklink();
        return new FriendLinkVo(
            link.getMetadata().getName(),
            spec.getDisplayName(),
            spec.getUrl(),
            UrlUtils.hostOf(spec.getUrl()),
            spec.getLogo(),
            spec.getDescription(),
            spec.getGroup(),
            spec.getPriority(),
            backlink.name(),
            backlink == FriendLink.BacklinkState.FOUND,
            status.getLastCheckedAt(),
            link.getMetadata().getCreationTimestamp());
    }
}

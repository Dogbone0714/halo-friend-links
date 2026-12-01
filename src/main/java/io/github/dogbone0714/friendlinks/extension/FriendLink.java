package io.github.dogbone0714.friendlinks.extension;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import lombok.Data;
import lombok.EqualsAndHashCode;
import run.halo.app.extension.AbstractExtension;
import run.halo.app.extension.GVK;

/**
 * 一個友站。管理員手動新增或訪客自助提交都會成為一筆 FriendLink。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@GVK(group = FriendLink.GROUP, version = FriendLink.VERSION, kind = "FriendLink",
    plural = "friendlinks", singular = "friendlink")
public class FriendLink extends AbstractExtension {

    public static final String GROUP = "universe.friendlink.run";
    public static final String VERSION = "v1alpha1";

    @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
    private Spec spec = new Spec();

    private Status status = new Status();

    public Status getStatusOrDefault() {
        if (status == null) {
            status = new Status();
        }
        return status;
    }

    public enum State {
        /** 等待審核（訪客提交的預設狀態）。 */
        PENDING,
        /** 已收錄，會顯示在友站頁面與宇宙圖上。 */
        APPROVED,
        /** 已拒絕。 */
        REJECTED
    }

    public enum Source {
        ADMIN,
        SUBMISSION
    }

    public enum BacklinkState {
        /** 尚未檢查。 */
        UNKNOWN,
        /** 對方頁面上有指向本站的連結。 */
        FOUND,
        /** 對方頁面可存取，但找不到指向本站的連結。 */
        MISSING,
        /** 對方網站無法存取。 */
        UNREACHABLE
    }

    @Data
    public static class Spec {
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, maxLength = 64)
        private String displayName;

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "網站首頁網址")
        private String url;

        private String logo;

        @Schema(maxLength = 300)
        private String description;

        @Schema(description = "對方放置本站連結的頁面（友鏈頁）。留空會自動探索。")
        private String linkPageUrl;

        @Schema(description = "聯絡信箱，只有管理員看得到")
        private String email;

        @Schema(description = "分組名稱，例如：技術、生活")
        private String group;

        private Integer priority = 0;

        private State state = State.PENDING;

        private Source source = Source.ADMIN;

        @Schema(description = "提交者留言")
        private String message;
    }

    @Data
    public static class Status {
        private BacklinkState backlink = BacklinkState.UNKNOWN;

        @Schema(description = "在對方頁面找到的、指向本站的那個連結")
        private String backlinkHref;

        @Schema(description = "實際檢查的頁面")
        private String checkedPage;

        private Integer httpStatus;

        private String message;

        private String siteTitle;

        private Instant lastCheckedAt;

        @Schema(description = "上次檢查所依據的 spec 指紋，spec 變動時會重新檢查")
        private String checkedFingerprint;

        @Schema(description = "對方友鏈頁上所有對外連結的網域（用於繪製宇宙網絡）")
        private List<String> outboundHosts = new ArrayList<>();
    }
}

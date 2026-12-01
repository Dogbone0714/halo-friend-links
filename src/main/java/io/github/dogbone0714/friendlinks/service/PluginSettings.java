package io.github.dogbone0714.friendlinks.service;

import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import io.github.dogbone0714.friendlinks.checker.UrlUtils;

/**
 * 外掛設定（對應 setting.yaml 的三個群組），所有欄位都有預設值。
 */
public record PluginSettings(Basic basic, Submission submission, Check check) {

    public static final String GROUP_BASIC = "basic";
    public static final String GROUP_SUBMISSION = "submission";
    public static final String GROUP_CHECK = "check";

    public PluginSettings {
        basic = Optional.ofNullable(basic).orElseGet(() -> new Basic(null, null, null));
        submission = Optional.ofNullable(submission).orElseGet(() -> new Submission(null, null, null));
        check = Optional.ofNullable(check).orElseGet(() -> new Check(null, null, null, null, null));
    }

    public static PluginSettings defaults() {
        return new PluginSettings(null, null, null);
    }

    public record Basic(String pageTitle, String pageDescription, String siteAliases) {
        public String title() {
            return blankTo(pageTitle, "友站宇宙");
        }

        public String description() {
            return blankTo(pageDescription, "每一顆星都是一位朋友，每一條光線都是一個連結。");
        }

        /** 額外視為「本站」的網域，例如舊網域或 CDN 網域。 */
        public List<String> aliasHosts() {
            if (siteAliases == null) {
                return List.of();
            }
            return Arrays.stream(siteAliases.split("[\\s,，]+"))
                .map(s -> s.contains("://") ? UrlUtils.hostOf(s) : UrlUtils.normalizeHost(s))
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        }
    }

    public enum AutoApprove {
        /** 一律人工審核。 */
        NONE,
        /** 偵測到對方已放上本站連結時自動收錄。 */
        BACKLINK
    }

    public record Submission(Boolean enabled, String autoApprove, Boolean requireLinkPage) {
        public boolean isEnabled() {
            return enabled == null || enabled;
        }

        public AutoApprove autoApproveMode() {
            try {
                return autoApprove == null ? AutoApprove.BACKLINK : AutoApprove.valueOf(autoApprove);
            } catch (IllegalArgumentException e) {
                return AutoApprove.NONE;
            }
        }

        public boolean isLinkPageRequired() {
            return requireLinkPage != null && requireLinkPage;
        }
    }

    public record Check(Integer intervalHours, Integer timeoutSeconds, Boolean showDiscovered,
                        Integer discoveredMinShared, String ignoredHosts) {
        public Duration interval() {
            int h = intervalHours == null ? 24 : Math.max(1, Math.min(intervalHours, 24 * 30));
            return Duration.ofHours(h);
        }

        public Duration timeout() {
            int s = timeoutSeconds == null ? 10 : Math.max(3, Math.min(timeoutSeconds, 60));
            return Duration.ofSeconds(s);
        }

        public boolean isShowDiscovered() {
            return showDiscovered == null || showDiscovered;
        }

        public int minShared() {
            return discoveredMinShared == null ? 2 : Math.max(1, discoveredMinShared);
        }

        public List<String> ignoredHostList() {
            if (ignoredHosts == null) {
                return List.of();
            }
            return Arrays.stream(ignoredHosts.split("[\\s,，]+"))
                .map(UrlUtils::normalizeHost)
                .filter(Objects::nonNull)
                .toList();
        }
    }

    private static String blankTo(String v, String fallback) {
        return v == null || v.isBlank() ? fallback : v;
    }
}

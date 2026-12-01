package io.github.dogbone0714.friendlinks.service;

import io.github.dogbone0714.friendlinks.checker.UrlUtils;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * 訪客提交的友站資料。{@code website} 是給機器人填的蜜罐欄位，正常使用者看不到。
 */
public record SubmissionRequest(
    String displayName,
    String url,
    String logo,
    String description,
    String linkPageUrl,
    String email,
    String message,
    String website
) {
    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

    public SubmissionRequest trimmed() {
        return new SubmissionRequest(t(displayName), t(url), t(logo), t(description),
            t(linkPageUrl), t(email), t(message), t(website));
    }

    public boolean isBot() {
        return website != null && !website.isBlank();
    }

    public List<String> validate(boolean linkPageRequired) {
        var errors = new ArrayList<String>();
        if (displayName == null || displayName.isEmpty()) {
            errors.add("請填寫網站名稱");
        } else if (displayName.length() > 64) {
            errors.add("網站名稱最多 64 個字");
        }
        if (UrlUtils.parseHttpUrl(url) == null) {
            errors.add("網站網址必須是 http:// 或 https:// 開頭的完整網址");
        }
        if (logo != null && !logo.isEmpty() && UrlUtils.parseHttpUrl(logo) == null) {
            errors.add("頭像 / Logo 必須是 http(s) 網址");
        }
        if (linkPageUrl != null && !linkPageUrl.isEmpty()) {
            if (UrlUtils.parseHttpUrl(linkPageUrl) == null) {
                errors.add("友鏈頁網址必須是 http(s) 網址");
            } else if (UrlUtils.hostOf(url) != null
                && !UrlUtils.hostOf(url).equals(UrlUtils.hostOf(linkPageUrl))) {
                errors.add("友鏈頁必須和網站在同一個網域");
            }
        } else if (linkPageRequired) {
            errors.add("請填寫放置本站連結的友鏈頁網址");
        }
        if (description != null && description.length() > 300) {
            errors.add("網站描述最多 300 個字");
        }
        if (email != null && !email.isEmpty()
            && (email.length() > 120 || !EMAIL.matcher(email).matches())) {
            errors.add("信箱格式不正確");
        }
        if (message != null && message.length() > 500) {
            errors.add("留言最多 500 個字");
        }
        return errors;
    }

    private static String t(String s) {
        if (s == null) {
            return null;
        }
        var v = s.strip();
        return v.isEmpty() ? null : v;
    }
}

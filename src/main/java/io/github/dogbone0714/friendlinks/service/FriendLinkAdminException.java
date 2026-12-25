package io.github.dogbone0714.friendlinks.service;

/** 可預期的管理操作失敗，{@code code} 是穩定的錯誤碼。 */
public class FriendLinkAdminException extends RuntimeException {

    public static final String INVALID_ARGUMENT = "INVALID_ARGUMENT";
    public static final String NOT_FOUND = "NOT_FOUND";
    public static final String CONFLICT = "CONFLICT";

    private final String code;

    public FriendLinkAdminException(String code, String message) {
        super(message);
        this.code = code;
    }

    public String code() {
        return code;
    }
}

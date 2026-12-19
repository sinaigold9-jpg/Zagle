package com.zajel.app.domain;

/** نتيجة فحص رابط مشاركة من الخادم. */
public final class ShareResolution {

    public static final String OPEN = "open";
    public static final String JOIN = "join";
    public static final String REQUEST = "request";
    public static final String NONE = "none";

    public final String access;
    public final String groupId;
    public final String conversationId;
    public final String title;

    public ShareResolution(
            String access,
            String groupId,
            String conversationId,
            String title
    ) {
        this.access = isKnown(access) ? access : NONE;
        this.groupId = nz(groupId);
        this.conversationId = nz(conversationId);
        this.title = nz(title);
    }

    private static boolean isKnown(String value) {
        return OPEN.equals(value)
                || JOIN.equals(value)
                || REQUEST.equals(value)
                || NONE.equals(value);
    }

    private static String nz(String value) {
        return value == null || "null".equalsIgnoreCase(value.trim())
                ? ""
                : value.trim();
    }
}

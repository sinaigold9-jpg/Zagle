package com.zajel.app.core;

import java.net.URI;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * يبني روابط المشاركة ويحللها. لا يعتمد على Android حتى يُختبر على JVM.
 *
 * الأشكال:
 *   /g/{groupId}      مجموعة
 *   /m/{messageId}    منشور (رسالة) في مجموعة أو محادثة
 *   /c/{channelId}    قناة
 *   /p/{postId}       منشور قناة
 *   /b/{username}     بوت
 *   /u/{username}     ملف مستخدم (يفتح محادثة مباشرة معه)
 */
public final class ShareLinks {

    public enum Kind {
        GROUP("g"),
        MESSAGE("m"),
        CHANNEL("c"),
        POST("p"),
        BOT("b");

        public final String code;

        Kind(String code) {
            this.code = code;
        }

        static Kind fromCode(String code) {
            for (Kind kind : values()) {
                if (kind.code.equals(code)) {
                    return kind;
                }
            }

            return null;
        }
    }

    public static final class Target {
        public final Kind kind;
        public final String id;

        Target(Kind kind, String id) {
            this.kind = kind;
            this.id = id;
        }
    }

    private static final String USER_CODE = "u";

    private static final String HOST =
            URI.create(InviteConfig.ZAJEL_BASE_URL).getHost();

    private static final Pattern UUID_PATTERN = Pattern.compile(
            "^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-"
                    + "[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$");

    private static final Pattern BOT_PATTERN = Pattern.compile(
            "^(?i:zagl\\.bot|[a-z][a-z0-9_]{0,27}bot)$");

    private static final Pattern USERNAME_PATTERN =
            Pattern.compile("^[A-Za-z0-9_]{3,24}$");

    private ShareLinks() { }

    /** يعيد null إذا كان المعرّف غير صالح لهذا النوع. */
    public static String build(Kind kind, String id) {
        String clean = normalize(kind, id);

        if (clean == null) {
            return null;
        }

        return InviteConfig.ZAJEL_BASE_URL + "/" + kind.code + "/" + clean;
    }

    /** رابط ملف مستخدم. يعيد null إذا كان اسم المستخدم غير صالح. */
    public static String buildUser(String username) {
        String clean = normalizeUsername(username);

        if (clean == null) {
            return null;
        }

        return InviteConfig.ZAJEL_BASE_URL + "/" + USER_CODE + "/" + clean;
    }

    /** يعيد null إذا لم يكن الرابط رابط زاجل صالحًا. */
    public static Target parse(String raw) {
        String[] parts = pathParts(raw);

        if (parts == null) {
            return null;
        }

        Kind kind = Kind.fromCode(parts[1]);
        String id = normalize(kind, parts[2]);

        if (kind == null || id == null) {
            return null;
        }

        return new Target(kind, id);
    }

    /** يعيد اسم المستخدم من رابط /u/{username}، أو null. */
    public static String parseUser(String raw) {
        String[] parts = pathParts(raw);

        if (parts == null || !USER_CODE.equals(parts[1])) {
            return null;
        }

        return normalizeUsername(parts[2]);
    }

    /** يتحقق من الرابط ويعيد أجزاء المسار ["", kind, id] أو null. */
    private static String[] pathParts(String raw) {
        if (raw == null) {
            return null;
        }

        String value = raw.trim();

        if (value.isEmpty() || value.length() > 300) {
            return null;
        }

        URI uri;

        try {
            uri = new URI(value);
        } catch (Exception error) {
            return null;
        }

        if (!"https".equalsIgnoreCase(uri.getScheme())
                || uri.getUserInfo() != null
                || uri.getPort() != -1
                || uri.getHost() == null
                || !HOST.equalsIgnoreCase(uri.getHost())) {
            return null;
        }

        String path = uri.getPath();

        if (path == null) {
            return null;
        }

        String[] parts = path.split("/");

        if (parts.length != 3 || !parts[0].isEmpty()) {
            return null;
        }

        return parts;
    }

    private static String normalizeUsername(String username) {
        if (username == null) {
            return null;
        }

        String value = username.trim();

        while (value.startsWith("@")) {
            value = value.substring(1);
        }

        return USERNAME_PATTERN.matcher(value).matches() ? value : null;
    }

    private static String normalize(Kind kind, String id) {
        if (kind == null || id == null) {
            return null;
        }

        String value = id.trim();

        if (kind == Kind.BOT) {
            return BOT_PATTERN.matcher(value).matches() ? value : null;
        }

        return UUID_PATTERN.matcher(value).matches()
                ? value.toLowerCase(Locale.ROOT)
                : null;
    }
}

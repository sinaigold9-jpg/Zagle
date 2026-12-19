package com.zajel.app.domain;

import java.util.Locale;

/**
 * رسالة سجل مكالمة داخل المحادثة. الصيغة: call:<الحالة>:<voice|video>:<ثواني>
 * يرسلها المتصل دائمًا، فيعرف كل طرف اتجاه المكالمة من هوية المرسل.
 */
public final class CallMessage {

    public static final String STATUS_ANSWERED = "ended";
    public static final String STATUS_MISSED = "missed";
    public static final String STATUS_REJECTED = "rejected";
    public static final String STATUS_CANCELLED = "cancelled";

    public final String status;
    public final boolean video;
    public final long seconds;

    private CallMessage(String status, boolean video, long seconds) {
        this.status = status;
        this.video = video;
        this.seconds = seconds;
    }

    /** يعيد null إذا لم تكن الرسالة سجل مكالمة. */
    public static CallMessage parse(String body) {
        if (body == null) {
            return null;
        }

        String[] parts = body.trim().split(":");

        if (parts.length != 4 || !"call".equals(parts[0])) {
            return null;
        }

        String status = parts[1];

        if (!STATUS_ANSWERED.equals(status)
                && !STATUS_MISSED.equals(status)
                && !STATUS_REJECTED.equals(status)
                && !STATUS_CANCELLED.equals(status)) {
            return null;
        }

        boolean video;

        if ("video".equals(parts[2])) {
            video = true;
        } else if ("voice".equals(parts[2])) {
            video = false;
        } else {
            return null;
        }

        long seconds;

        try {
            seconds = Math.max(0L, Long.parseLong(parts[3]));
        } catch (NumberFormatException error) {
            return null;
        }

        return new CallMessage(status, video, seconds);
    }

    public boolean answered() {
        return STATUS_ANSWERED.equals(status);
    }

    private String kind() {
        return video ? "مكالمة فيديو" : "مكالمة صوتية";
    }

    /** outgoing = أنا المتصل. name = اسم الطرف الآخر. */
    public String title(boolean outgoing, String name) {
        String other = name == null || name.trim().isEmpty()
                ? "مستخدم زاجل" : name.trim();

        if (answered()) {
            return kind() + (outgoing ? " صادرة" : " واردة");
        }

        if (outgoing) {
            return "اتصلت بـ " + other;
        }

        if (STATUS_REJECTED.equals(status)) {
            return "رفضت اتصال " + other;
        }

        return "اتصل بك " + other;
    }

    public String subtitle(boolean outgoing) {
        if (answered()) {
            return duration(seconds);
        }

        if (STATUS_REJECTED.equals(status)) {
            return kind() + " • "
                    + (outgoing ? "تم رفض المكالمة" : "مرفوضة");
        }

        if (STATUS_CANCELLED.equals(status)) {
            return kind() + " • "
                    + (outgoing ? "أُلغيت" : "مكالمة فائتة");
        }

        return kind() + " • "
                + (outgoing ? "لم يتم الرد" : "مكالمة فائتة");
    }

    /** نص مختصر لقائمة المحادثات، بلا اتجاه. */
    public String preview() {
        if (answered()) {
            return kind() + " • " + duration(seconds);
        }

        if (STATUS_REJECTED.equals(status)) {
            return kind() + " مرفوضة";
        }

        return kind() + " فائتة";
    }

    public static String duration(long seconds) {
        long total = Math.max(0L, seconds);

        if (total >= 3600) {
            return String.format(Locale.US, "%d:%02d:%02d",
                    total / 3600, (total % 3600) / 60, total % 60);
        }

        return String.format(Locale.US, "%02d:%02d",
                total / 60, total % 60);
    }
}

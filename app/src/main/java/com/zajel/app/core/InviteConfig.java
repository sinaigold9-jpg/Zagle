package com.zajel.app.core;

/** Centralized links used by user-facing invitations and sharing. */
public final class InviteConfig {
    private InviteConfig() { }

    /** الرابط الرئيسي للتطبيق، وتتفرع منه روابط المشاركة. */
    public static final String ZAJEL_BASE_URL = "https://zagle.pages.dev";

    /** رابط الدعوة العام. */
    public static final String ZAJEL_INVITE_URL = ZAJEL_BASE_URL + "/";
}

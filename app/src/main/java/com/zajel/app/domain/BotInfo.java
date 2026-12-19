package com.zajel.app.domain;

public final class BotInfo {
    public final String id;
    public final String name;
    public final String username;
    public final String description;
    public final String webhookUrl;

    public BotInfo(
            String id,
            String name,
            String username,
            String description,
            String webhookUrl
    ) {
        this.id = safe(id);
        this.name = safe(name);
        this.username = safe(username);
        this.description = safe(description);
        this.webhookUrl = safe(webhookUrl);
    }

    public boolean hasWebhook() {
        return !webhookUrl.isEmpty();
    }

    private static String safe(String value) {
        return value == null || "null".equals(value) ? "" : value.trim();
    }
}

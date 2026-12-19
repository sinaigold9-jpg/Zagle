package com.zajel.app.data;

import com.zajel.app.domain.BotCommand;
import com.zajel.app.domain.BotInfo;
import java.util.List;

public interface BotRepository {
    /** Legacy command-response bot (kept for existing bots). */
    void create(
            String name,
            String username,
            String description,
            List<BotCommand> commands,
            Callback<String> callback
    );

    void commands(String botId, Callback<List<BotCommand>> callback);

    /** Creates a bot whose messages are handled by the owner's own server. */
    void createWebhookBot(
            String name,
            String username,
            String webhookUrl,
            Callback<String> callback
    );

    void myBots(Callback<List<BotInfo>> callback);

    /** Empty url removes the webhook. */
    void setWebhook(String username, String webhookUrl, Callback<Boolean> callback);

    void deleteBot(String username, Callback<Boolean> callback);

    void info(String botId, Callback<BotInfo> callback);

    void search(String query, Callback<List<BotInfo>> callback);

    interface Callback<T> {
        void success(T value);
        void error(Exception error);
    }
}

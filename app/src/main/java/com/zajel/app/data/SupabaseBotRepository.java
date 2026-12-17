package com.zajel.app.data;

import com.zajel.app.core.SupabaseClient;
import com.zajel.app.domain.BotCommand;
import com.zajel.app.domain.BotRules;
import com.zajel.app.domain.UserSession;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class SupabaseBotRepository implements BotRepository {
    private final SupabaseClient api;
    private final SecureSessionStore sessions;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    public SupabaseBotRepository(
            SupabaseClient api,
            SecureSessionStore sessions
    ) {
        this.api = api;
        this.sessions = sessions;
    }

    @Override
    public void create(
            String name,
            String username,
            String description,
            List<BotCommand> commands,
            Callback<String> callback
    ) {
        executor.execute(() -> {
            try {
                String nameError = BotRules.validateName(name);
                if (nameError != null) {
                    throw new IllegalArgumentException(nameError);
                }
                String validationError = BotRules.validateUsername(username);
                if (validationError != null) {
                    throw new IllegalArgumentException(validationError);
                }

                JSONArray commandRows = new JSONArray();
                for (BotCommand command : commands) {
                    commandRows.put(new JSONObject()
                            .put("command", command.command)
                            .put("response", command.response));
                }

                JSONObject body = new JSONObject()
                        .put("p_name", name.trim())
                        .put("p_username", username.trim())
                        .put("p_description",
                                description == null ? "" : description.trim())
                        .put("p_commands", commandRows);

                JSONObject response = api.request(
                        "POST",
                        "/rest/v1/rpc/create_user_bot",
                        required().accessToken,
                        body
                );
                String id = response.optString("value", "").trim();
                if (id.isEmpty() || "null".equalsIgnoreCase(id)) {
                    throw new IllegalStateException(
                            "لم تُرجع قاعدة البيانات معرّفًا صالحًا للبوت."
                    );
                }
                callback.success(id);
            } catch (Exception error) {
                callback.error(error);
            }
        });
    }

    @Override
    public void commands(String botId, Callback<List<BotCommand>> callback) {
        executor.execute(() -> {
            try {
                JSONArray rows = api.request(
                        "GET",
                        "/rest/v1/bot_commands?bot_id=eq."
                                + encode(botId)
                                + "&select=command,response&order=command.asc",
                        required().accessToken,
                        null
                ).optJSONArray("rows");

                List<BotCommand> result = new java.util.ArrayList<>();
                if (rows != null) {
                    for (int i = 0; i < rows.length(); i++) {
                        JSONObject row = rows.optJSONObject(i);
                        if (row != null) {
                            result.add(new BotCommand(
                                    row.optString("command"),
                                    row.optString("response")
                            ));
                        }
                    }
                }
                callback.success(result);
            } catch (Exception error) {
                callback.error(error);
            }
        });
    }

    private UserSession required() {
        UserSession user = sessions.read();
        if (user == null || user.accessToken == null
                || user.accessToken.isEmpty()) {
            throw new IllegalStateException("يجب تسجيل الدخول أولاً.");
        }
        return user;
    }

    private String encode(String value) throws Exception {
        return URLEncoder.encode(
                value == null ? "" : value,
                StandardCharsets.UTF_8.name()
        );
    }
}

package com.zajel.app.data;

import com.zajel.app.core.SupabaseClient;
import com.zajel.app.domain.BotCommand;
import com.zajel.app.domain.BotInfo;
import com.zajel.app.domain.BotRules;
import com.zajel.app.domain.UserSession;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class SupabaseBotRepository implements BotRepository {
    private static final String FIELDS =
            "id,name,username,description,webhook_url";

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
                callback.success(idFrom(response));
            } catch (Exception error) {
                callback.error(error);
            }
        });
    }

    @Override
    public void createWebhookBot(
            String name,
            String username,
            String webhookUrl,
            Callback<String> callback
    ) {
        executor.execute(() -> {
            try {
                String nameError = BotRules.validateName(name);
                if (nameError != null) {
                    throw new IllegalArgumentException(nameError);
                }
                String usernameError = BotRules.validateUsername(username);
                if (usernameError != null) {
                    throw new IllegalArgumentException(usernameError);
                }
                JSONObject body = new JSONObject()
                        .put("p_name", name.trim())
                        .put("p_username", username.trim())
                        .put("p_description", "")
                        .put("p_webhook_url",
                                webhookUrl == null ? "" : webhookUrl.trim());
                JSONObject response = api.request(
                        "POST",
                        "/rest/v1/rpc/create_webhook_bot",
                        required().accessToken,
                        body
                );
                callback.success(idFrom(response));
            } catch (Exception error) {
                callback.error(error);
            }
        });
    }

    @Override
    public void myBots(Callback<List<BotInfo>> callback) {
        executor.execute(() -> {
            try {
                UserSession user = required();
                JSONObject response = api.request(
                        "GET",
                        "/rest/v1/bots?owner_id=eq." + encode(user.userId)
                                + "&is_system=eq.false&select=" + FIELDS
                                + "&order=created_at.desc",
                        user.accessToken,
                        null
                );
                callback.success(toList(response.optJSONArray("rows")));
            } catch (Exception error) {
                callback.error(error);
            }
        });
    }

    @Override
    public void setWebhook(
            String username,
            String webhookUrl,
            Callback<Boolean> callback
    ) {
        executor.execute(() -> {
            try {
                JSONObject body = new JSONObject()
                        .put("p_username", username == null ? "" : username.trim())
                        .put("p_webhook_url",
                                webhookUrl == null ? "" : webhookUrl.trim());
                JSONObject response = api.request(
                        "POST",
                        "/rest/v1/rpc/set_bot_webhook",
                        required().accessToken,
                        body
                );
                callback.success(response.optBoolean("value", false));
            } catch (Exception error) {
                callback.error(error);
            }
        });
    }

    @Override
    public void deleteBot(String username, Callback<Boolean> callback) {
        executor.execute(() -> {
            try {
                JSONObject body = new JSONObject()
                        .put("p_username", username == null ? "" : username.trim());
                JSONObject response = api.request(
                        "POST",
                        "/rest/v1/rpc/delete_user_bot",
                        required().accessToken,
                        body
                );
                callback.success(response.optBoolean("value", false));
            } catch (Exception error) {
                callback.error(error);
            }
        });
    }

    @Override
    public void info(String botId, Callback<BotInfo> callback) {
        executor.execute(() -> {
            try {
                JSONObject response = api.request(
                        "GET",
                        "/rest/v1/bots?id=eq." + encode(botId)
                                + "&select=" + FIELDS + "&limit=1",
                        required().accessToken,
                        null
                );
                List<BotInfo> rows = toList(response.optJSONArray("rows"));
                if (rows.isEmpty()) {
                    throw new IllegalStateException("bot not found");
                }
                callback.success(rows.get(0));
            } catch (Exception error) {
                callback.error(error);
            }
        });
    }

    @Override
    public void search(String query, Callback<List<BotInfo>> callback) {
        executor.execute(() -> {
            try {
                String clean = (query == null ? "" : query)
                        .replaceAll("[,()*%\\\\]", " ").trim();
                if (clean.isEmpty()) {
                    callback.success(new ArrayList<>());
                    return;
                }
                String pattern = encode("*" + clean + "*");
                JSONObject response = api.request(
                        "GET",
                        "/rest/v1/bots?is_system=eq.false&or=(username.ilike."
                                + pattern + ",name.ilike." + pattern + ")"
                                + "&select=" + FIELDS + "&limit=20",
                        required().accessToken,
                        null
                );
                callback.success(toList(response.optJSONArray("rows")));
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

                List<BotCommand> result = new ArrayList<>();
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

    private List<BotInfo> toList(JSONArray rows) {
        List<BotInfo> result = new ArrayList<>();
        if (rows == null) {
            return result;
        }
        for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.optJSONObject(i);
            if (row != null) {
                result.add(new BotInfo(
                        row.optString("id"),
                        row.optString("name"),
                        row.optString("username"),
                        row.optString("description"),
                        row.optString("webhook_url")
                ));
            }
        }
        return result;
    }

    private String idFrom(JSONObject response) {
        String id = response.optString("value", "").trim();
        if (id.isEmpty() || "null".equalsIgnoreCase(id)) {
            throw new IllegalStateException("invalid bot id");
        }
        return id;
    }

    private UserSession required() {
        UserSession user = sessions.read();
        if (user == null || user.accessToken == null
                || user.accessToken.isEmpty()) {
            throw new IllegalStateException("Not signed in");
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

package com.zajel.app.data;

import com.zajel.app.core.ShareLinks;
import com.zajel.app.core.SupabaseClient;
import com.zajel.app.domain.ShareResolution;
import com.zajel.app.domain.UserSession;

import org.json.JSONObject;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class SupabaseShareRepository implements ShareRepository {

    private final SupabaseClient api;
    private final SecureSessionStore sessions;

    private final ExecutorService executor =
            Executors.newSingleThreadExecutor();

    public SupabaseShareRepository(
            SupabaseClient api,
            SecureSessionStore sessions
    ) {
        this.api = api;
        this.sessions = sessions;
    }

    @Override
    public void resolve(
            ShareLinks.Target target,
            Callback<ShareResolution> cb
    ) {
        executor.execute(() -> {
            try {
                UserSession user = required();

                JSONObject response = api.request(
                        "POST",
                        "/rest/v1/rpc/resolve_share_link",
                        user.accessToken,
                        new JSONObject()
                                .put("p_kind", kindOf(target))
                                .put("p_id", target.id)
                );

                cb.success(new ShareResolution(
                        text(response, "access"),
                        text(response, "group_id"),
                        text(response, "conversation_id"),
                        text(response, "title")
                ));

            } catch (Exception error) {
                cb.error(error);
            }
        });
    }

    @Override
    public void joinGroup(
            String groupId,
            boolean privateGroup,
            Callback<String> cb
    ) {
        executor.execute(() -> {
            try {
                UserSession user = required();

                if (groupId == null || groupId.trim().isEmpty()) {
                    throw new IllegalArgumentException(
                            "معرّف المجموعة مطلوب."
                    );
                }

                JSONObject response = api.request(
                        "POST",
                        privateGroup
                                ? "/rest/v1/rpc/request_private_group_join"
                                : "/rest/v1/rpc/join_public_group",
                        user.accessToken,
                        new JSONObject().put("p_group_id", groupId.trim())
                );

                cb.success(text(response, "value"));

            } catch (Exception error) {
                cb.error(error);
            }
        });
    }

    private static String kindOf(ShareLinks.Target target) {
        if (target == null) {
            throw new IllegalArgumentException("invalid_target");
        }

        switch (target.kind) {
            case GROUP:
                return "group";
            case MESSAGE:
                return "message";
            default:
                throw new IllegalArgumentException("unsupported_target");
        }
    }

    private static String text(JSONObject json, String key) {
        if (json == null || json.isNull(key)) {
            return "";
        }

        String value = json.optString(key, "");
        return "null".equalsIgnoreCase(value) ? "" : value.trim();
    }

    private UserSession required() {
        UserSession user = sessions.read();

        if (user == null
                || user.userId.isEmpty()
                || user.accessToken.isEmpty()) {
            throw new IllegalStateException("Not signed in");
        }

        return user;
    }
}

package com.zajel.app;

import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import com.zajel.app.core.AppContainer;
import com.zajel.app.core.NetworkStatus;
import com.zajel.app.core.ShareLinks;
import com.zajel.app.data.ChatRepository;
import com.zajel.app.data.ExploreRepository;
import com.zajel.app.domain.Conversation;
import com.zajel.app.domain.ExploreItem;
import com.zajel.app.domain.UserSession;
import com.zajel.app.ui.BiometricHelper;

import java.util.List;

/**
 * يستقبل رابط ملف شخصي https://zagle.pages.dev/u/{username}
 * ويفتح محادثة مباشرة مع صاحبه داخل التطبيق.
 */
public final class UserLinkActivity extends BaseActivity {

    private AppContainer container;
    private LinearLayout card;
    private String username;

    private int ink;
    private int muted;
    private int accent;
    private int accentText;
    private int background;
    private int surface;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);

        ink = getColor(R.color.zajel_ink);
        muted = getColor(R.color.zajel_muted);
        accent = getColor(R.color.zajel_accent);
        accentText = getColor(R.color.zajel_accent_text);
        background = getColor(R.color.zajel_background);
        surface = getColor(R.color.zajel_surface);

        container = ((ZajelApplication) getApplication()).container();

        Uri data = getIntent() == null ? null : getIntent().getData();
        username = ShareLinks.parseUser(
                data == null ? null : data.toString());

        if (username == null) {
            goHome();
            return;
        }

        UserSession session = null;

        try {
            session = container.auth.current();
        } catch (Exception ignored) {
            // يُعامل كأنه غير مسجّل.
        }

        if (session == null) {
            Intent login = new Intent(this, AuthActivity.class);
            login.addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK
                            | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(login);
            finish();
            return;
        }

        showProgress();

        if (BiometricHelper.isEnabled(this)
                && BiometricHelper.isSupported(this)) {
            BiometricHelper.authenticate(
                    this,
                    "فتح زاجل",
                    new BiometricHelper.Callback() {
                        @Override
                        public void onSuccess() {
                            runOnUiThread(() -> openUser());
                        }

                        @Override
                        public void onFailure() {
                            runOnUiThread(() -> finish());
                        }
                    });
        } else {
            openUser();
        }
    }

    private void openUser() {
        container.explore.search(
                "@" + username,
                new ExploreRepository.Callback<List<ExploreItem>>() {
                    @Override
                    public void success(List<ExploreItem> rows) {
                        runOnUiThread(() -> {
                            if (dead()) {
                                return;
                            }

                            ExploreItem match = null;

                            if (rows != null) {
                                for (ExploreItem item : rows) {
                                    if (item != null
                                            && "user".equalsIgnoreCase(item.type)
                                            && ("@" + username)
                                                    .equalsIgnoreCase(
                                                            item.description)) {
                                        match = item;
                                        break;
                                    }
                                }
                            }

                            if (match == null
                                    || match.ownerId.isEmpty()) {
                                showCard(
                                        "المستخدم غير متاح",
                                        "لم نجد هذا المستخدم.",
                                        null,
                                        null);
                                return;
                            }

                            UserSession me = container.auth.current();

                            if (me != null
                                    && match.ownerId.equals(me.userId)) {
                                goHome();
                                return;
                            }

                            openChat(match);
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> {
                            if (!dead()) {
                                showFailure();
                            }
                        });
                    }
                });
    }

    private void openChat(ExploreItem user) {
        container.chats.openDirectConversation(
                user.ownerId,
                new ChatRepository.Callback<Conversation>() {
                    @Override
                    public void success(Conversation conversation) {
                        runOnUiThread(() -> {
                            if (dead()) {
                                return;
                            }

                            if (conversation == null
                                    || conversation.id == null
                                    || conversation.id.trim().isEmpty()) {
                                showFailure();
                                return;
                            }

                            Intent intent = new Intent(
                                    UserLinkActivity.this,
                                    ChatActivity.class);

                            intent.putExtra(
                                    ChatActivity.EXTRA_CONVERSATION_ID,
                                    conversation.id);
                            intent.putExtra(
                                    ChatActivity.EXTRA_CONVERSATION_TITLE,
                                    user.title.isEmpty()
                                            ? "محادثة"
                                            : user.title);

                            startActivity(intent);
                            finish();
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> {
                            if (dead()) {
                                return;
                            }

                            String text = error == null
                                    || error.getMessage() == null
                                    ? "" : error.getMessage();

                            if (text.contains("not allowed")
                                    || text.contains("user_blocks")) {
                                showCard(
                                        "تعذر فتح المحادثة",
                                        "لا يمكن مراسلة هذا المستخدم.",
                                        null,
                                        null);
                            } else {
                                showFailure();
                            }
                        });
                    }
                });
    }

    private void showFailure() {
        showCard(
                "تعذر فتح الرابط",
                NetworkStatus.isOnline(this)
                        ? "حدثت مشكلة. حاول مرة أخرى."
                        : "لا يوجد اتصال بالإنترنت.",
                "إعادة المحاولة",
                () -> {
                    showProgress();
                    openUser();
                });
    }

    private void goHome() {
        Intent intent = new Intent(this, MainActivity.class);
        intent.addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    private boolean dead() {
        return isFinishing() || isDestroyed();
    }

    // ───────────── الواجهة ─────────────

    private void ensureRoot() {
        if (card != null) {
            return;
        }

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setBackgroundColor(background);
        root.setPadding(dp(24), dp(24), dp(24), dp(24));

        card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setPadding(dp(20), dp(26), dp(20), dp(22));

        root.addView(card, new LinearLayout.LayoutParams(-1, -2));
        setContentView(root);
    }

    private void showProgress() {
        ensureRoot();
        card.removeAllViews();
        card.setBackground(null);

        ProgressBar bar = new ProgressBar(this);
        bar.setIndeterminate(true);
        bar.setIndeterminateTintList(ColorStateList.valueOf(accent));
        card.addView(bar, new LinearLayout.LayoutParams(dp(44), dp(44)));
    }

    private void showCard(
            String title,
            String body,
            String primary,
            Runnable action
    ) {
        ensureRoot();
        card.removeAllViews();
        card.setBackground(round(surface, dp(16)));

        TextView heading = text(title, 20, ink, true);
        heading.setGravity(Gravity.CENTER);
        card.addView(heading);

        TextView details = text(body, 14, muted, false);
        details.setGravity(Gravity.CENTER);
        details.setPadding(0, dp(10), 0, dp(20));
        card.addView(details);

        if (primary != null && action != null) {
            Button button = new Button(this);
            button.setText(primary);
            button.setAllCaps(false);
            button.setTextColor(accentText);
            button.setBackgroundTintList(ColorStateList.valueOf(accent));
            button.setOnClickListener(v -> action.run());
            card.addView(button, new LinearLayout.LayoutParams(-1, dp(50)));
        }

        TextView home = text("الرئيسية", 14, accent, true);
        home.setGravity(Gravity.CENTER);
        home.setPadding(dp(12), dp(16), dp(12), dp(4));
        home.setOnClickListener(v -> goHome());
        card.addView(home);
    }

    private TextView text(
            String value, float size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);

        if (bold) {
            view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        }

        return view;
    }

    private GradientDrawable round(int color, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(radius);
        return drawable;
    }

    private int dp(float value) {
        return (int) (value * getResources()
                .getDisplayMetrics().density + 0.5f);
    }
}

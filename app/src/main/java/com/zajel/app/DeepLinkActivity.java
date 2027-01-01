package com.zajel.app;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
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
import com.zajel.app.data.BotRepository;
import com.zajel.app.data.ShareRepository;
import com.zajel.app.domain.BotInfo;
import com.zajel.app.domain.ShareResolution;
import com.zajel.app.ui.BiometricHelper;

import java.util.List;

/**
 * يستقبل روابط https://zagle.pages.dev/... ويفتح الشاشة المناسبة.
 * أي رابط غير صالح أو غير مسموح لصاحبه يفتح زاجل فقط دون أي معلومات.
 */
public final class DeepLinkActivity extends BaseActivity {

    private static final String PREFS = "zajel_pending_link";
    private static final String KEY_URL = "url";

    private AppContainer container;
    private LinearLayout card;
    private ShareLinks.Target currentTarget;

    private int ink;
    private int muted;
    private int accent;
    private int accentText;
    private int background;
    private int surface;

    /** يحفظ الرابط حتى يسجّل المستخدم دخوله. */
    private static void savePending(Context context, String url) {
        prefs(context).edit().putString(KEY_URL, url).apply();
    }

    /** يُستدعى من الشاشة الرئيسية بعد الدخول لإكمال رابط مؤجل. */
    public static void resumePending(Context context) {
        SharedPreferences prefs = prefs(context);
        String url = prefs.getString(KEY_URL, null);

        if (url == null) {
            return;
        }

        prefs.edit().remove(KEY_URL).apply();

        if (ShareLinks.parse(url) == null) {
            return;
        }

        context.startActivity(
                new Intent(context, DeepLinkActivity.class)
                        .setAction(Intent.ACTION_VIEW)
                        .setData(Uri.parse(url)));
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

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
        String raw = data == null ? null : data.toString();
        ShareLinks.Target target = ShareLinks.parse(raw);

        if (target == null) {
            goHome();
            return;
        }

        if (!hasSession()) {
            savePending(this, raw);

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
                            runOnUiThread(() -> route(target));
                        }

                        @Override
                        public void onFailure() {
                            runOnUiThread(() -> finish());
                        }
                    });
        } else {
            route(target);
        }
    }

    private boolean hasSession() {
        try {
            return container.auth.current() != null;
        } catch (Exception error) {
            return false;
        }
    }

    // ───────────── التوجيه ─────────────

    private void route(ShareLinks.Target target) {
        currentTarget = target;

        switch (target.kind) {
            case BOT:
                openBot(target.id);
                break;

            case CHANNEL:
                openChannelByShareLink(target.id);
                break;

            case POST:
                container.channels.channelIdForPost(
                        target.id,
                        new com.zajel.app.data.ChannelRepository.Callback<String>() {
                            @Override
                            public void success(String channelId) {
                                runOnUiThread(() -> {
                                    if (dead()) {
                                        return;
                                    }

                                    Intent intent = new Intent(
                                            DeepLinkActivity.this,
                                            ChannelsActivity.class);

                                    intent.putExtra(
                                            ChannelsActivity.EXTRA_OPEN_CHANNEL_ID,
                                            channelId);

                                    intent.putExtra(
                                            ChannelsActivity.EXTRA_OPEN_POST_ID,
                                            target.id);

                                    intent.addFlags(
                                            Intent.FLAG_ACTIVITY_CLEAR_TOP
                                                    | Intent.FLAG_ACTIVITY_SINGLE_TOP);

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

                                    showCard(
                                            "تعذر فتح المنشور",
                                            "المنشور غير متاح أو تعذر تحميله.",
                                            "إعادة المحاولة",
                                            () -> {
                                                showProgress();
                                                route(target);
                                            });
                                });
                            }
                        });
                break;

            default:
                resolve(target);
                break;
        }
    }
    private void openChannelByShareLink(String channelId) {
        container.channels.joinByShareLink(
                channelId,
                new com.zajel.app.data.ChannelRepository.Callback<
                        com.zajel.app.domain.Channel>() {

                    @Override
                    public void success(
                            com.zajel.app.domain.Channel channel) {
                        runOnUiThread(() -> {
                            if (dead()) {
                                return;
                            }

                            Intent intent = new Intent(
                                    DeepLinkActivity.this,
                                    ChannelsActivity.class);

                            intent.putExtra(
                                    "com.zajel.app.extra.OPEN_CHANNEL_ID",
                                    channelId);

                            intent.addFlags(
                                    Intent.FLAG_ACTIVITY_CLEAR_TOP
                                            | Intent.FLAG_ACTIVITY_SINGLE_TOP);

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

                            showCard(
                                    "تعذر فتح القناة",
                                    NetworkStatus.isOnline(
                                            DeepLinkActivity.this)
                                            ? "تعذر الانضمام إلى القناة. "
                                                + "تحقق من الرابط وحاول مرة أخرى."
                                            : "لا يوجد اتصال بالإنترنت.",
                                    "إعادة المحاولة",
                                    () -> {
                                        showProgress();
                                        openChannelByShareLink(channelId);
                                    });
                        });
                    }
                });
    }
    private void openBot(String username) {
        if ("zagl.bot".equalsIgnoreCase(username)) {
            startActivity(BotChatActivity.botFather(this));
            finish();
            return;
        }

        container.bots.search(
                username,
                new BotRepository.Callback<List<BotInfo>>() {
                    @Override
                    public void success(List<BotInfo> rows) {
                        runOnUiThread(() -> {
                            if (dead()) {
                                return;
                            }

                            BotInfo match = null;

                            if (rows != null) {
                                for (BotInfo bot : rows) {
                                    if (bot != null
                                            && username.equalsIgnoreCase(
                                                    bot.username)) {
                                        match = bot;
                                        break;
                                    }
                                }
                            }

                            if (match == null) {
                                showCard(
                                        "البوت غير متاح",
                                        "لم نجد هذا البوت.",
                                        null,
                                        null);
                                return;
                            }

                            startActivity(BotChatActivity.forBot(
                                    DeepLinkActivity.this, match));
                            finish();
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

    private void resolve(ShareLinks.Target target) {
        container.share.resolve(
                target,
                new ShareRepository.Callback<ShareResolution>() {
                    @Override
                    public void success(ShareResolution result) {
                        runOnUiThread(() -> {
                            if (!dead()) {
                                handle(result);
                            }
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

    private void handle(ShareResolution result) {
        switch (result.access) {
            case ShareResolution.OPEN:
                if (result.conversationId.isEmpty()) {
                    goHome();
                } else {
                    openChat(result);
                }
                break;

            case ShareResolution.JOIN:
                showJoin(result, false);
                break;

            case ShareResolution.REQUEST:
                showJoin(result, true);
                break;

            default:
                // غير مرئي أو غير موجود: يفتح زاجل فقط دون كشف شيء.
                goHome();
                break;
        }
    }

    private void openChat(ShareResolution result) {
        Intent intent = new Intent(this, ChatActivity.class);

        intent.putExtra(
                ChatActivity.EXTRA_CONVERSATION_ID,
                result.conversationId);
        intent.putExtra(
                ChatActivity.EXTRA_CONVERSATION_TITLE,
                result.title.isEmpty() ? "المحادثة" : result.title);

        if (!result.groupId.isEmpty()) {
            intent.putExtra(GroupsActivity.EXTRA_GROUP_ID, result.groupId);
        }

        startActivity(intent);
        finish();
    }

    // ───────────── الانضمام ─────────────

    private void showJoin(ShareResolution result, boolean request) {
        showCard(
                result.title.isEmpty() ? "المجموعة" : result.title,
                request
                        ? "هذه مجموعة خاصة. أرسل طلب انضمام وسيراجعه المشرف."
                        : "هذه مجموعة عامة. يمكنك الانضمام إليها الآن.",
                request ? "طلب انضمام" : "انضمام",
                () -> join(result, request));
    }

    private void join(ShareResolution result, boolean request) {
        showProgress();

        container.share.joinGroup(
                result.groupId,
                request,
                new ShareRepository.Callback<String>() {
                    @Override
                    public void success(String value) {
                        runOnUiThread(() -> {
                            if (dead()) {
                                return;
                            }

                            if (request) {
                                showCard(
                                        "تم إرسال الطلب",
                                        "ستدخل المجموعة عند موافقة المشرف.",
                                        null,
                                        null);
                            } else if (value.isEmpty()) {
                                goHome();
                            } else {
                                openChat(new ShareResolution(
                                        ShareResolution.OPEN,
                                        result.groupId,
                                        value,
                                        result.title));
                            }
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> {
                            if (dead()) {
                                return;
                            }

                            showCard(
                                    "تعذر تنفيذ الطلب",
                                    friendly(error),
                                    "إعادة المحاولة",
                                    () -> join(result, request));
                        });
                    }
                });
    }

    private String friendly(Exception error) {
        String text = error == null || error.getMessage() == null
                ? ""
                : error.getMessage();

        if (!NetworkStatus.isOnline(this)) {
            return "لا يوجد اتصال بالإنترنت.";
        }

        if (text.contains("not allowed")
                || text.contains("is not allowed")) {
            return "لا يمكنك الانضمام إلى هذه المجموعة.";
        }

        if (text.contains("already")) {
            return "أنت عضو في هذه المجموعة بالفعل.";
        }

        if (text.contains("Authentication")
                || text.contains("JWT")
                || text.contains("401")) {
            return "انتهت الجلسة. سجّل الدخول مجددًا.";
        }

        return "تعذر تنفيذ الطلب. حاول مرة أخرى.";
    }

    private void showFailure() {
        showCard(
                "تعذر فتح الرابط",
                NetworkStatus.isOnline(this)
                        ? "حدثت مشكلة. حاول مرة أخرى."
                        : "لا يوجد اتصال بالإنترنت.",
                "إعادة المحاولة",
                () -> {
                    if (currentTarget != null) {
                        showProgress();
                        route(currentTarget);
                    }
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
        card.setBackgroundColor(surface);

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
            String value,
            float size,
            int color,
            boolean bold
    ) {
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

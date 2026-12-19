package com.zajel.app;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.zajel.app.core.AppContainer;
import com.zajel.app.data.BotRepository;
import com.zajel.app.data.BotWebhookClient;
import com.zajel.app.domain.BotCommand;
import com.zajel.app.domain.BotInfo;
import com.zajel.app.domain.Profile;
import com.zajel.app.domain.UserSession;

import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Chat with a bot. Zagl.bot (the bot manager) runs BotFatherFlow; other bots
 * exchange messages directly with their owner's server (webhook).
 */
public final class BotChatActivity extends Activity {
    public static final String EXTRA_BOT_ID = "bot_id";
    public static final String EXTRA_BOT_TITLE = "bot_title";
    public static final String EXTRA_BOT_USERNAME = "bot_username";

    public static final String BOT_FATHER_ID =
            "00000000-0000-0000-0000-000000000001";

    public static Intent botFather(Context context) {
        return new Intent(context, BotChatActivity.class)
                .putExtra(EXTRA_BOT_ID, BOT_FATHER_ID)
                .putExtra(EXTRA_BOT_TITLE, "Zagl.bot")
                .putExtra(EXTRA_BOT_USERNAME, "Zagl.bot");
    }

    public static Intent forBot(Context context, BotInfo bot) {
        return new Intent(context, BotChatActivity.class)
                .putExtra(EXTRA_BOT_ID, bot.id)
                .putExtra(EXTRA_BOT_TITLE, bot.name)
                .putExtra(EXTRA_BOT_USERNAME, bot.username);
    }

    private AppContainer container;
    private String botId;
    private String botTitle;
    private String botUsername;
    private boolean fatherMode;
    private String webhookUrl = "";
    private BotFatherFlow flow;
    private LinearLayout messages;
    private ScrollView scroll;
    private EditText input;
    private TextView send;
    private View typingRow;
    private final List<BotCommand> commands = new ArrayList<>();
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private int ink;
    private int muted;
    private int accent;
    private int card;
    private int inputColor;

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        container = ((ZajelApplication) getApplication()).container();
        botId = getIntent().getStringExtra(EXTRA_BOT_ID);
        botTitle = getIntent().getStringExtra(EXTRA_BOT_TITLE);
        botUsername = getIntent().getStringExtra(EXTRA_BOT_USERNAME);
        botUsername = botUsername == null ? "" : botUsername;
        if (container.auth.current() == null || botId == null || botId.isEmpty()) {
            finish();
            return;
        }
        fatherMode = BOT_FATHER_ID.equals(botId)
                || "Zagl.bot".equalsIgnoreCase(botUsername);
        ink = getColor(R.color.zajel_ink);
        muted = getColor(R.color.zajel_muted);
        accent = getColor(R.color.zajel_accent);
        card = getColor(R.color.zajel_card);
        inputColor = getColor(R.color.zajel_input);
        render();

        if (fatherMode) {
            flow = new BotFatherFlow(container.bots, new BotFatherFlow.Host() {
                @Override
                public void say(String text) {
                    addMessage("bot", text);
                }

                @Override
                public void post(Runnable action) {
                    runOnUiThread(() -> {
                        if (!isFinishing() && !isDestroyed()) {
                            action.run();
                        }
                    });
                }
            });
            flow.start();
        } else {
            loadBot();
        }
    }

    @Override
    protected void onDestroy() {
        executor.shutdownNow();
        super.onDestroy();
    }

    private void render() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(getColor(R.color.zajel_background));

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(18), dp(14), dp(18), dp(14));
        header.setBackgroundColor(getColor(R.color.zajel_surface));
        TextView back = text("‹", 30, accent, true);
        header.addView(back, new LinearLayout.LayoutParams(dp(42), -2));
        back.setOnClickListener(v -> finish());
        LinearLayout names = new LinearLayout(this);
        names.setOrientation(LinearLayout.VERTICAL);
        names.addView(text(safe(botTitle, "بوت"), 18, ink, true));
        names.addView(text("@" + safe(botUsername, ""), 13, muted, false));
        header.addView(names);
        page.addView(header);

        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        messages = new LinearLayout(this);
        messages.setOrientation(LinearLayout.VERTICAL);
        messages.setPadding(dp(16), dp(16), dp(16), dp(16));
        scroll.addView(messages);
        page.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));

        LinearLayout composer = new LinearLayout(this);
        composer.setGravity(Gravity.CENTER_VERTICAL);
        composer.setPadding(dp(10), dp(8), dp(10), dp(8));
        composer.setBackgroundColor(getColor(R.color.zajel_surface));
        input = new EditText(this);
        input.setSingleLine(true);
        input.setHint(fatherMode ? "اكتب /newbot لإنشاء بوت" : "اكتب رسالتك...");
        input.setTextColor(ink);
        input.setHintTextColor(muted);
        input.setTextSize(15);
        input.setImeOptions(EditorInfo.IME_ACTION_SEND);
        input.setPadding(dp(12), 0, dp(12), 0);
        input.setBackground(round(inputColor, dp(20)));
        composer.addView(input, new LinearLayout.LayoutParams(0, dp(46), 1f));
        send = text("إرسال", 14, accent, true);
        send.setGravity(Gravity.CENTER);
        send.setPadding(dp(12), 0, dp(8), 0);
        composer.addView(send);
        send.setOnClickListener(v -> sendMessage());
        input.setOnEditorActionListener((view, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEND) {
                sendMessage();
                return true;
            }
            return false;
        });
        page.addView(composer);
        setContentView(page);
    }

    private void loadBot() {
        send.setEnabled(false);
        container.bots.info(botId, new BotRepository.Callback<BotInfo>() {
            @Override
            public void success(BotInfo info) {
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    webhookUrl = info.hasWebhook() ? info.webhookUrl : "";
                    if (webhookUrl.isEmpty()) {
                        loadCommands();
                    } else {
                        send.setEnabled(true);
                        addMessage("bot", "مرحبًا! اكتب رسالتك أو /start للبدء.");
                    }
                });
            }

            @Override
            public void error(Exception error) {
                runOnUiThread(() -> {
                    if (!isFinishing() && !isDestroyed()) {
                        addMessage("system", "تعذر فتح هذا البوت الآن. "
                                + "حاول لاحقًا.");
                    }
                });
            }
        });
    }

    private void loadCommands() {
        container.bots.commands(botId, new BotRepository.Callback<List<BotCommand>>() {
            @Override
            public void success(List<BotCommand> rows) {
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    commands.clear();
                    if (rows != null) {
                        commands.addAll(rows);
                    }
                    send.setEnabled(true);
                    addMessage("bot", commands.isEmpty()
                            ? "هذا البوت لم يُجهَّز بعد."
                            : "مرحبًا! اكتب /start للبدء.");
                });
            }

            @Override
            public void error(Exception error) {
                runOnUiThread(() -> {
                    if (!isFinishing() && !isDestroyed()) {
                        addMessage("system", "تعذر فتح هذا البوت الآن. "
                                + "حاول لاحقًا.");
                    }
                });
            }
        });
    }

    private void sendMessage() {
        String value = input.getText().toString().trim();
        if (value.isEmpty() || !send.isEnabled() && !fatherMode) {
            return;
        }
        input.setText("");
        addMessage("user", value);

        if (fatherMode) {
            flow.handle(value);
        } else if (!webhookUrl.isEmpty()) {
            sendToWebhook(value);
        } else {
            answerFromCommands(value);
        }
    }

    private void answerFromCommands(String value) {
        String name = value.split("\\s+", 2)[0].toLowerCase(Locale.ROOT);
        for (BotCommand command : commands) {
            if (command.command.equalsIgnoreCase(name)) {
                addMessage("bot", command.response);
                return;
            }
        }
        addMessage("bot", "هذا الأمر غير متاح.");
    }

    private void sendToWebhook(String value) {
        UserSession session = container.auth.current();
        Profile profile = container.profiles.cached();
        String displayName = profile == null || profile.displayName == null
                ? "" : profile.displayName.trim();
        String first = value.split("\\s+", 2)[0];
        final String url = webhookUrl;

        showTyping(true);
        send.setEnabled(false);
        executor.execute(() -> {
            List<String> replies = null;
            boolean failed = false;
            try {
                SimpleDateFormat iso = new SimpleDateFormat(
                        "yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US);
                iso.setTimeZone(TimeZone.getTimeZone("UTC"));
                JSONObject payload = new JSONObject()
                        .put("event", "message")
                        .put("bot", botUsername)
                        .put("chat_id", session == null ? "" : session.userId)
                        .put("from", new JSONObject()
                                .put("id", session == null ? "" : session.userId)
                                .put("name", displayName))
                        .put("text", value)
                        .put("command", first.startsWith("/") ? first : JSONObject.NULL)
                        .put("timestamp", iso.format(new Date()));
                replies = BotWebhookClient.send(url, payload);
            } catch (Exception error) {
                failed = true;
            }
            final List<String> result = replies;
            final boolean error = failed;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                showTyping(false);
                send.setEnabled(true);
                if (error) {
                    addMessage("system", "تعذر الوصول إلى سيرفر هذا البوت "
                            + "الآن. حاول لاحقًا.");
                } else if (result != null) {
                    for (String reply : result) {
                        addMessage("bot", reply);
                    }
                }
            });
        });
    }

    private void showTyping(boolean show) {
        if (typingRow != null) {
            messages.removeView(typingRow);
            typingRow = null;
        }
        if (show) {
            typingRow = addMessage("bot", "...");
        }
    }

    private View addMessage(String sender, String value) {
        boolean mine = "user".equals(sender);
        TextView bubble = text(value, 15, "system".equals(sender) ? muted : ink, false);
        bubble.setPadding(dp(13), dp(10), dp(13), dp(10));
        bubble.setBackground(round(mine ? inputColor : card, dp(16)));
        LinearLayout row = new LinearLayout(this);
        row.setGravity(mine ? Gravity.END : Gravity.START);
        row.addView(bubble, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(10);
        messages.addView(row, params);
        scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
        return row;
    }

    private TextView text(String value, float size, int color, boolean bold) {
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

    private String safe(String value, String fallback) {
        return value == null || value.trim().isEmpty()
                ? fallback : value.trim();
    }
}

package com.zajel.app;

import android.app.Activity;
import android.app.AlertDialog;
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
import com.zajel.app.domain.BotCommand;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class BotChatActivity extends Activity {
    public static final String EXTRA_BOT_ID = "bot_id";
    public static final String EXTRA_BOT_TITLE = "bot_title";
    public static final String EXTRA_BOT_USERNAME = "bot_username";

    private AppContainer container;
    private String botId;
    private String botTitle;
    private String botUsername;
    private LinearLayout messages;
    private ScrollView scroll;
    private EditText input;
    private TextView send;
    private final List<BotCommand> commands = new ArrayList<>();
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
        ink = getColor(R.color.zajel_ink);
        muted = getColor(R.color.zajel_muted);
        accent = getColor(R.color.zajel_accent);
        card = getColor(R.color.zajel_card);
        inputColor = getColor(R.color.zajel_input);
        render();
        loadCommands();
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
        input.setHint("اكتب أمرًا مثل /start");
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

    private void loadCommands() {
        send.setEnabled(false);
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
                    addMessage("bot", botUsername.equalsIgnoreCase("Zagl.bot")
                            ? "مرحبًا! أنا Zagl.bot، أساعدك في إنشاء بوتات "
                                    + "بالأوامر. اكتب /help أو /createbot."
                            : "مرحبًا! اكتب /help لعرض الأوامر المتاحة.");
                });
            }

            @Override
            public void error(Exception error) {
                runOnUiThread(() -> {
                    if (!isFinishing() && !isDestroyed()) {
                        new AlertDialog.Builder(BotChatActivity.this)
                                .setTitle("تعذر فتح البوت")
                                .setMessage("تحقق من إعداد SQL الخاص بالبوتات "
                                        + "واتصال Supabase.")
                                .setPositiveButton("حسنًا", (dialog, which) ->
                                        finish())
                                .show();
                    }
                });
            }
        });
    }

    private void sendMessage() {
        String value = input.getText().toString().trim();
        if (value.isEmpty() || !send.isEnabled()) {
            return;
        }
        input.setText("");
        addMessage("user", value);
        String commandName = value.split("\\s+", 2)[0]
                .toLowerCase(Locale.ROOT);
        if (botUsername.equalsIgnoreCase("Zagl.bot")
                && "/createbot".equals(commandName)) {
            addMessage("bot", "لننشئ بوتك الآن.");
            startActivity(new Intent(this, BotCreatorActivity.class));
            return;
        }

        for (BotCommand command : commands) {
            if (command.command.equalsIgnoreCase(commandName)) {
                addMessage("bot", command.response);
                return;
            }
        }
        addMessage("bot", "هذا الأمر غير متاح. اكتب /help لعرض الأوامر.");
    }

    private void addMessage(String sender, String value) {
        TextView bubble = text(value, 15, ink, false);
        bubble.setPadding(dp(13), dp(10), dp(13), dp(10));
        bubble.setBackground(round(
                "user".equals(sender) ? getColor(R.color.zajel_input) : card,
                dp(16)
        ));
        LinearLayout row = new LinearLayout(this);
        row.setGravity("user".equals(sender)
                ? Gravity.END : Gravity.START);
        row.addView(bubble, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));
        LinearLayout.LayoutParams params =
                new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(10);
        messages.addView(row, params);
        scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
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

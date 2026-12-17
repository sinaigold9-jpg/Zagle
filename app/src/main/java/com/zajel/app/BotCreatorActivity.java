package com.zajel.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.zajel.app.core.AppContainer;
import com.zajel.app.data.BotRepository;
import com.zajel.app.domain.BotRules;
import com.zajel.app.domain.BotCommand;

import java.util.List;

public final class BotCreatorActivity extends Activity {
    private EditText nameInput;
    private EditText usernameInput;
    private EditText descriptionInput;
    private EditText commandsInput;
    private Button createButton;
    private AppContainer container;
    private int ink;
    private int muted;
    private int accent;
    private int input;

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        container = ((ZajelApplication) getApplication()).container();
        if (container.auth.current() == null) {
            finish();
            return;
        }
        ink = getColor(R.color.zajel_ink);
        muted = getColor(R.color.zajel_muted);
        accent = getColor(R.color.zajel_accent);
        input = getColor(R.color.zajel_input);
        render();
    }

    private void render() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(getColor(R.color.zajel_background));
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(20), dp(24), dp(20), dp(28));
        scroll.addView(page);
        setContentView(scroll);

        TextView back = text("‹  رجوع", 16, accent, true);
        page.addView(back);
        back.setOnClickListener(v -> finish());
        page.addView(text("إنشاء بوت", 27, ink, true));
        addLabel(page, "اسم العرض");
        nameInput = field("مساعد الطقس", false);
        page.addView(nameInput);
        addLabel(page, "اسم المستخدم (ينتهي بـ bot)");
        usernameInput = field("weatherbot", true);
        page.addView(usernameInput);
        TextView reserved = text(
                "الاسم Zagl.bot محجوز للبوت الرئيسي.",
                13, muted, false
        );
        reserved.setPadding(0, dp(6), 0, 0);
        page.addView(reserved);
        addLabel(page, "وصف مختصر (اختياري)");
        descriptionInput = field("ماذا يفعل هذا البوت؟", false);
        descriptionInput.setMinLines(2);
        descriptionInput.setGravity(android.view.Gravity.TOP | android.view.Gravity.START);
        page.addView(descriptionInput);
        addLabel(page, "الأوامر والردود");
        commandsInput = field(
                "/start = أهلاً بك! اكتب /help لمعرفة الأوامر.\n"
                        + "/help = أستطيع مساعدتك في...",
                false
        );
        commandsInput.setMinLines(6);
        commandsInput.setGravity(android.view.Gravity.TOP | android.view.Gravity.START);
        page.addView(commandsInput);
        TextView format = text(
                "اكتب أمرًا واحدًا في كل سطر بهذا الشكل: /command = الرد",
                13, muted, false
        );
        format.setPadding(0, dp(6), 0, dp(14));
        page.addView(format);

        createButton = button("إنشاء البوت");
        page.addView(createButton, new LinearLayout.LayoutParams(-1, dp(50)));
        createButton.setOnClickListener(v -> createBot());
    }

    private void createBot() {
        String name = nameInput.getText().toString().trim();
        String username = usernameInput.getText().toString().trim();
        String description = descriptionInput.getText().toString().trim();
        String nameError = BotRules.validateName(name);
        if (nameError != null) {
            showError(nameError);
            return;
        }
        String usernameError = BotRules.validateUsername(username);
        if (usernameError != null) {
            showError(usernameError);
            return;
        }
        if (description.length() > 500) {
            showError("يجب ألا يتجاوز الوصف 500 حرف.");
            return;
        }

        final List<BotCommand> commands;
        try {
            commands = BotRules.parseCommands(
                    commandsInput.getText().toString()
            );
        } catch (IllegalArgumentException error) {
            showError(error.getMessage());
            return;
        }

        createButton.setEnabled(false);
        createButton.setText("جارٍ إنشاء البوت...");
        container.bots.create(
                name,
                username,
                description,
                commands,
                new BotRepository.Callback<String>() {
                    @Override
                    public void success(String id) {
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }
                            createButton.setEnabled(true);
                            createButton.setText("إنشاء البوت");
                            new AlertDialog.Builder(BotCreatorActivity.this)
                                    .setTitle("تم إنشاء البوت")
                                    .setMessage("يمكن العثور على @" + username
                                            + " من صفحة استكشف.")
                                    .setPositiveButton("فتح البوت", (dialog, which) -> {
                                        Intent intent = new Intent(
                                                BotCreatorActivity.this,
                                                BotChatActivity.class
                                        );
                                        intent.putExtra(
                                                BotChatActivity.EXTRA_BOT_ID, id
                                        );
                                        intent.putExtra(
                                                BotChatActivity.EXTRA_BOT_TITLE, name
                                        );
                                        intent.putExtra(
                                                BotChatActivity.EXTRA_BOT_USERNAME,
                                                username
                                        );
                                        startActivity(intent);
                                        finish();
                                    })
                                    .setNegativeButton("حسنًا", (dialog, which) ->
                                            finish())
                                    .setOnCancelListener(dialog -> finish())
                                    .show();
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }
                            createButton.setEnabled(true);
                            createButton.setText("إنشاء البوت");
                            showError("تعذر إنشاء البوت: "
                                    + safeMessage(error));
                        });
                    }
                }
        );
    }

    private void addLabel(LinearLayout page, String value) {
        TextView label = text(value, 15, ink, true);
        label.setPadding(0, dp(16), 0, dp(7));
        page.addView(label);
    }

    private EditText field(String hint, boolean singleLine) {
        EditText field = new EditText(this);
        field.setHint(hint);
        field.setTextColor(ink);
        field.setHintTextColor(muted);
        field.setTextSize(15);
        field.setSingleLine(singleLine);
        field.setPadding(dp(12), dp(10), dp(12), dp(10));
        field.setBackground(round(input, dp(12)));
        return field;
    }

    private Button button(String label) {
        Button result = new Button(this);
        result.setText(label);
        result.setAllCaps(false);
        result.setTextColor(getColor(R.color.zajel_accent_text));
        result.setBackground(round(accent, dp(12)));
        return result;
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

    private void showError(String message) {
        new AlertDialog.Builder(this)
                .setTitle("تعذر تنفيذ الطلب")
                .setMessage(message)
                .setPositiveButton("حسنًا", null)
                .show();
    }

    private String safeMessage(Exception error) {
        String message = error == null ? null : error.getMessage();
        return message == null || message.trim().isEmpty()
                ? "تحقق من اتصالك وإعدادات Supabase."
                : message;
    }
}

package com.zajel.app;

import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.zajel.app.core.ThemeManager;

/** شاشة إعدادات المظهر القابلة للتوسع مستقبلاً. */
public final class AppearanceActivity extends BaseActivity {

    private int ink;
    private int muted;
    private int accent;
    private int accentText;
    private int background;
    private int surface;
    private int card;
    private int input;
    private int divider;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);

        ink = getColor(R.color.zajel_ink);
        muted = getColor(R.color.zajel_muted);
        accent = getColor(R.color.zajel_accent);
        accentText = getColor(R.color.zajel_accent_text);
        background = getColor(R.color.zajel_background);
        surface = getColor(R.color.zajel_surface);
        card = getColor(R.color.zajel_card);
        input = getColor(R.color.zajel_input);
        divider = getColor(R.color.zajel_divider);

        buildScreen();
    }

    private void buildScreen() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(background);

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(16), dp(12), dp(16), dp(12));
        header.setBackgroundColor(surface);

        ImageButton back = createBackButton(accent);
        header.addView(back);

        TextView title = text("المظهر", 10, ink, true);
        title.setGravity(Gravity.CENTER);
        header.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));

        root.addView(header);

        View line = new View(this);
        line.setBackgroundColor(divider);
        root.addView(line, new LinearLayout.LayoutParams(-1, dp(1)));

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(20), dp(16), dp(28));
        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));

        TextView sectionTitle = text("النمط", 14, muted, true);
        sectionTitle.setPadding(dp(4), dp(4), dp(4), dp(8));
        content.addView(sectionTitle);

        LinearLayout themeCard = new LinearLayout(this);
        themeCard.setOrientation(LinearLayout.VERTICAL);
        themeCard.setPadding(dp(14), dp(14), dp(14), dp(14));
        themeCard.setBackground(round(card, dp(16), true));
        themeCard.addView(buildThemeSelector());
        content.addView(themeCard, new LinearLayout.LayoutParams(-1, -2));

        TextView templateTitle = text("قالب زاجل", 14, muted, true);
        templateTitle.setPadding(dp(4), dp(24), dp(4), dp(8));
        content.addView(templateTitle);

        LinearLayout templateCard = new LinearLayout(this);
        templateCard.setOrientation(LinearLayout.HORIZONTAL);
        templateCard.setGravity(Gravity.CENTER_VERTICAL);
        templateCard.setPadding(dp(14), dp(14), dp(14), dp(14));
        templateCard.setBackground(round(card, dp(16), true));

        TextView templatePreview = text("زاجل", 18, accentText, true);
        templatePreview.setGravity(Gravity.CENTER);
        templatePreview.setBackground(round(accent, dp(14), false));
        templatePreview.setPadding(dp(12), dp(18), dp(12), dp(18));
        templateCard.addView(
                templatePreview,
                new LinearLayout.LayoutParams(dp(72), dp(72)));

        TextView templateInfo = text(
                "القالب الحالي\nيمكن توسيعه وإضافة قوالب جديدة لاحقًا",
                13,
                ink,
                false);
        templateInfo.setPadding(dp(12), 0, dp(12), 0);
        templateCard.addView(
                templateInfo,
                new LinearLayout.LayoutParams(0, -2, 1f));

        content.addView(templateCard,
                new LinearLayout.LayoutParams(-1, -2));

        setContentView(root);
    }

    private View buildThemeSelector() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        int current = ThemeManager.getMode(this);
        int[] modes = {
                ThemeManager.MODE_SYSTEM,
                ThemeManager.MODE_LIGHT,
                ThemeManager.MODE_DARK
        };

        for (int mode : modes) {
            boolean selected = mode == current;

            TextView chip = text(
                    ThemeManager.label(mode),
                    14,
                    selected ? accentText : ink,
                    true);
            chip.setGravity(Gravity.CENTER);
            chip.setSingleLine(true);
            chip.setPadding(dp(6), dp(11), dp(6), dp(11));
            chip.setBackground(
                    round(selected ? accent : input, dp(12), false));

            LinearLayout.LayoutParams params =
                    new LinearLayout.LayoutParams(0, -2, 1);
            params.setMargins(dp(3), 0, dp(3), 0);
            row.addView(chip, params);

            chip.setOnClickListener(v -> {
                if (mode == ThemeManager.getMode(this)) {
                    return;
                }

                ThemeManager.setMode(this, mode);
                recreate();
            });
        }

        return row;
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

    private GradientDrawable round(
            int color, int radius, boolean stroke) {

        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(radius);
        if (stroke) {
            drawable.setStroke(dp(1), divider);
        }
        return drawable;
    }

    private int dp(float value) {
        return (int) (value * getResources()
                .getDisplayMetrics().density + 0.5f);
    }
}

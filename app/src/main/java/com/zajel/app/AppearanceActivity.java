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
    public static final String EXTRA_PAGE = "appearance_page";
    private static final int PAGE_MAIN = 0;
    private static final int PAGE_TEMPLATES = 1;
    private static final int PAGE_THEME = 2;

    private int page = PAGE_MAIN;
    private LinearLayout content;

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
        page = getIntent() == null
                ? PAGE_MAIN
                : getIntent().getIntExtra(EXTRA_PAGE, PAGE_MAIN);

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

        TextView title = text(page == PAGE_TEMPLATES
                ? "القوالب"
                : page == PAGE_THEME ? "النمط" : "المظهر", 15, ink, true);
        title.setGravity(Gravity.CENTER);
        header.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));

        root.addView(header);

        View line = new View(this);
        line.setBackgroundColor(divider);
        root.addView(line, new LinearLayout.LayoutParams(-1, dp(1)));

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);

        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(20), dp(16), dp(28));
        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));

        if (page == PAGE_TEMPLATES) {
            buildTemplatesPage();
        } else if (page == PAGE_THEME) {
            buildThemePage();
        } else {
            buildMainPage();
        }

        setContentView(root);
    }

    private void buildMainPage() {
        content.addView(buildNavigationRow(
                "القوالب",
                "معاينة قالب زاجل",
                () -> {
                    page = PAGE_TEMPLATES;
                    getIntent().putExtra(EXTRA_PAGE, page);
                    recreate();
                }));
        content.addView(buildNavigationRow(
                "النمط",
                ThemeManager.label(ThemeManager.getMode(this)),
                () -> {
                    page = PAGE_THEME;
                    getIntent().putExtra(EXTRA_PAGE, page);
                    recreate();
                }));
    }

    private void buildTemplatesPage() {
        LinearLayout preview = new LinearLayout(this);
        preview.setOrientation(LinearLayout.HORIZONTAL);
        preview.setGravity(Gravity.CENTER_VERTICAL);
        preview.setPadding(dp(12), dp(10), dp(12), dp(10));
        preview.setBackground(round(card, dp(14), true));

        TextView avatar = text("ز", 20, accentText, true);
        avatar.setGravity(Gravity.CENTER);
        avatar.setBackground(round(accent, dp(24), false));
        avatar.setPadding(0, 0, 0, 0);
        preview.addView(
                avatar,
                new LinearLayout.LayoutParams(dp(48), dp(48)));

        LinearLayout bubble = new LinearLayout(this);
        bubble.setOrientation(LinearLayout.VERTICAL);
        bubble.setPadding(dp(12), dp(8), dp(12), dp(8));
        bubble.setBackground(round(accent, dp(16), false));
        TextView name = text("زاجل", 16, accentText, true);
        bubble.addView(name);
        TextView message = text("مرحبًا بك في زاجل", 14, accentText, false);
        bubble.addView(message);
        preview.addView(
                bubble,
                new LinearLayout.LayoutParams(0, -2, 1));

        content.addView(preview,
                new LinearLayout.LayoutParams(-1, dp(72)));
    }

    private void buildThemePage() {
        TextView sectionTitle = text("النمط", 14, muted, true);
        sectionTitle.setPadding(dp(4), dp(4), dp(4), dp(8));
        content.addView(sectionTitle);

        LinearLayout themeCard = new LinearLayout(this);
        themeCard.setOrientation(LinearLayout.VERTICAL);
        themeCard.setPadding(dp(14), dp(14), dp(14), dp(14));
        themeCard.setBackgroundColor(card);
        themeCard.addView(buildThemeSelector());
        content.addView(themeCard, new LinearLayout.LayoutParams(-1, -2));
    }

    private View buildNavigationRow(
            String title,
            String subtitle,
            Runnable onClick) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(dp(16), dp(14), dp(16), dp(14));
        row.setBackground(round(card, dp(14), true));
        row.setClickable(true);
        row.setFocusable(true);

        row.addView(text(title, 16, ink, true));
        TextView detail = text(subtitle, 13, muted, false);
        detail.setPadding(0, dp(4), 0, 0);
        row.addView(detail);
        row.setOnClickListener(v -> onClick.run());

        LinearLayout.LayoutParams params =
                new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(10);
        row.setLayoutParams(params);
        return row;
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

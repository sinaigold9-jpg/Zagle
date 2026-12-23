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
        String[] templates = {"الافتراضي"};

        for (int i = 0; i < templates.length; i += 2) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.TOP);

            for (int column = 0; column < 2; column++) {
                int index = i + column;

                LinearLayout.LayoutParams params =
                        new LinearLayout.LayoutParams(0, -2, 1f);
                params.setMargins(dp(4), 0, dp(4), dp(10));

                if (index < templates.length) {
                    row.addView(
                            buildTemplateCard(templates[index]),
                            params);
                } else {
                    View spacer = new View(this);
                    row.addView(spacer, params);
                }
            }

            content.addView(row);
        }
    }

    private View buildTemplateCard(String templateName) {
        LinearLayout cardView = new LinearLayout(this);
        cardView.setOrientation(LinearLayout.VERTICAL);
        cardView.setPadding(dp(8), dp(8), dp(8), dp(8));
        cardView.setBackground(round(card, dp(14), true));

        TextView title = text(templateName, 14, ink, true);
        title.setPadding(dp(2), dp(2), dp(2), dp(8));
        cardView.addView(title);

        LinearLayout chatPreview = new LinearLayout(this);
        chatPreview.setOrientation(LinearLayout.VERTICAL);
        chatPreview.setGravity(Gravity.BOTTOM);
        chatPreview.setPadding(dp(6), dp(8), dp(6), dp(8));
        chatPreview.setBackground(round(background, dp(10), false));

        addTemplateMessage(chatPreview, "أهلًا بك في زاجل", false);
        addTemplateMessage(chatPreview, "أهلًا، كيف حالك؟", true);
        addTemplateMessage(chatPreview, "أنا بخير، شكرًا", false);

        cardView.addView(
                chatPreview,
                new LinearLayout.LayoutParams(
                        -1, dp(142)));

        return cardView;
    }

    private void addTemplateMessage(
            LinearLayout chatPreview,
            String message,
            boolean mine) {

        LinearLayout line = new LinearLayout(this);
        line.setOrientation(LinearLayout.HORIZONTAL);
        line.setGravity(mine ? Gravity.END : Gravity.START);
        line.setPadding(0, dp(3), 0, dp(3));

        TextView bubble = text(
                message,
                11,
                mine ? accentText : ink,
                false);

        bubble.setMaxWidth(dp(145));
        bubble.setPadding(dp(8), dp(6), dp(8), dp(6));
        bubble.setBackground(round(
                mine ? accent : card,
                dp(12),
                false));

        line.addView(
                bubble,
                new LinearLayout.LayoutParams(-2, -2));

        chatPreview.addView(
                line,
                new LinearLayout.LayoutParams(-1, -2));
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

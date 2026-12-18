package com.zajel.app;

import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

public final class FriendRequestsActivity extends BaseActivity {

    private int ink;
    private int muted;
    private int accent;
    private int accentText;
    private int background;
    private int surface;
    private int divider;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);

        loadColors();
        render();
    }

    private void loadColors() {
        ink = getColor(R.color.zajel_ink);
        muted = getColor(R.color.zajel_muted);
        accent = getColor(R.color.zajel_accent);
        accentText = getColor(R.color.zajel_accent_text);
        background = getColor(R.color.zajel_background);
        surface = getColor(R.color.zajel_surface);
        divider = getColor(R.color.zajel_divider);
    }

    private void render() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(20), dp(20), dp(24));
        root.setBackgroundColor(background);

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        TextView back = text("‹", 32, ink, true);
        back.setGravity(Gravity.CENTER);
        back.setPadding(dp(4), 0, dp(12), 0);
        header.addView(back);
        back.setOnClickListener(v -> finish());

        TextView title = text("التواصل", 24, ink, true);
        header.addView(
                title,
                new LinearLayout.LayoutParams(0, -2, 1f));

        root.addView(header);

        View line = new View(this);
        line.setBackgroundColor(divider);

        LinearLayout.LayoutParams lineParams =
                new LinearLayout.LayoutParams(-1, dp(1));
        lineParams.topMargin = dp(12);
        lineParams.bottomMargin = dp(20);
        root.addView(line, lineParams);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setPadding(dp(20), dp(24), dp(20), dp(24));
        card.setBackground(rounded(surface, dp(16)));

        TextView heading = text(
                "تواصل مع أي مستخدم",
                20,
                ink,
                true);
        heading.setGravity(Gravity.CENTER);
        card.addView(heading);

        TextView description = text(
                "لم تعد بحاجة إلى إرسال طلب صداقة. "
                        + "ابحث عن المستخدم وافتح محادثة مباشرة.",
                15,
                muted,
                false);
        description.setGravity(Gravity.CENTER);
        description.setPadding(0, dp(12), 0, dp(20));
        card.addView(description);

        Button exploreButton = button("البحث عن المستخدمين");
        card.addView(
                exploreButton,
                new LinearLayout.LayoutParams(-1, dp(48)));

        exploreButton.setOnClickListener(v -> openExplore());

        LinearLayout.LayoutParams cardParams =
                new LinearLayout.LayoutParams(-1, -2);
        cardParams.topMargin = dp(8);
        root.addView(card, cardParams);

        setContentView(root);
    }
        private void openExplore() {
        Intent intent = new Intent(
                FriendRequestsActivity.this,
                ExploreActivity.class);
        startActivity(intent);
        finish();
    }

    private Button button(String label) {
        Button result = new Button(this);
        result.setText(label);
        result.setTextSize(15);
        result.setAllCaps(false);
        result.setTextColor(accentText);
        result.setBackground(rounded(accent, dp(12)));
        return result;
    }

    private TextView text(
            String value,
            int size,
            int color,
            boolean bold) {

        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);

        if (bold) {
            view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        }

        return view;
    }

    private GradientDrawable rounded(int color, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(radius);
        return drawable;
    }

    private int dp(float value) {
        return (int) (
                value * getResources().getDisplayMetrics().density
                        + 0.5f);
    }
}

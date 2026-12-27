package com.zajel.app.ui;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** عناصر شاشات الدخول. */
public final class AuthUi {

    public static final int NAVY = Color.rgb(0, 65, 107);
    public static final int MUTED = Color.rgb(90, 107, 130);
    public static final int TEAL = Color.rgb(6, 138, 167);
    public static final int LINK = Color.rgb(42, 159, 203);
    public static final int ERROR = Color.rgb(200, 65, 65);

    private static final int BACKGROUND = Color.rgb(248, 250, 253);
    private static final int BORDER = Color.rgb(213, 222, 233);
    private static final int ICON = Color.rgb(74, 86, 112);

    private final Activity activity;
    private LinearLayout form;

    public AuthUi(Activity activity) {
        this.activity = activity;
    }

    public int dp(float value) {
        return (int) (value * activity.getResources()
                .getDisplayMetrics().density + 0.5f);
    }

    public void newPage(int waveDp, int topDp) {
        activity.getWindow().setStatusBarColor(BACKGROUND);
        activity.getWindow().setNavigationBarColor(Color.WHITE);
        activity.getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                        | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        activity.getWindow().setSoftInputMode(
                WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);

        FrameLayout root = new FrameLayout(activity);
        root.setBackgroundColor(BACKGROUND);
        root.addView(new WaveView(activity), new FrameLayout.LayoutParams(
                -1, dp(waveDp), Gravity.BOTTOM));

        ScrollView scroll = new ScrollView(activity);
        scroll.setFillViewport(true);

        form = new LinearLayout(activity);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        form.setPadding(dp(17), dp(topDp), dp(17), dp(24));

        scroll.addView(form);
        root.addView(scroll, new FrameLayout.LayoutParams(-1, -1));
        activity.setContentView(root);
    }

    public TextView text(String value, float size, int color,
                         boolean bold, int topDp) {
        TextView view = new TextView(activity);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setGravity(Gravity.CENTER);

        if (bold) {
            view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        }

        form.addView(view, params(-2, topDp));
        return view;
    }

    public EditText field(String hint, AuthIcon.Type icon,
                          boolean password, int heightDp, int topDp) {
        EditText edit = input(hint, icon, password);
        form.addView(edit, params(dp(heightDp), topDp));
        return edit;
    }

    /** حقل البريد وبجانبه زر إرسال الرمز. */
    public EditText emailWithButton(String hint, String label,
                                    int topDp, View.OnClickListener click) {
        LinearLayout row = new LinearLayout(activity);
        EditText edit = input(hint, AuthIcon.Type.MAIL, false);
        row.addView(edit, new LinearLayout.LayoutParams(0, -1, 1f));

        Button send = plainButton(label, 14, Color.WHITE);
        send.setBackground(round(TEAL, 0));
        send.setCompoundDrawablesRelative(
                new AuthIcon(AuthIcon.Type.SEND, Color.WHITE, dp(14)),
                null, null, null);
        send.setCompoundDrawablePadding(dp(5));
        send.setPadding(dp(10), 0, dp(10), 0);
        send.setOnClickListener(click);

        LinearLayout.LayoutParams sendParams =
                new LinearLayout.LayoutParams(dp(106), -1);
        sendParams.setMarginStart(dp(7));
        row.addView(send, sendParams);

        form.addView(row, params(dp(44), topDp));
        return edit;
    }

    public Button button(String label, boolean filled, int topDp) {
        Button button = plainButton(label, filled ? 19 : 17,
                filled ? Color.WHITE : TEAL);
        button.setBackground(filled
                ? round(TEAL, 0)
                : round(BACKGROUND, TEAL));
        form.addView(button, params(dp(47), topDp));
        return button;
    }

    private EditText input(String hint, AuthIcon.Type icon,
                           boolean password) {
        EditText edit = new EditText(activity);
        edit.setHint(hint);
        edit.setTextSize(16);
        edit.setSingleLine(true);
        edit.setTextColor(NAVY);
        edit.setHintTextColor(MUTED);
        edit.setInputType(password
                ? InputType.TYPE_CLASS_TEXT
                        | InputType.TYPE_TEXT_VARIATION_PASSWORD
                : InputType.TYPE_CLASS_TEXT);
        edit.setTypeface(Typeface.DEFAULT);
        edit.setTextDirection(View.TEXT_DIRECTION_RTL);
        edit.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        edit.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        edit.setBackground(round(BACKGROUND, BORDER));
        edit.setPadding(dp(13), 0, dp(13), 0);
        edit.setCompoundDrawablesRelative(
                new AuthIcon(icon, ICON, dp(22)), null, null, null);
        edit.setCompoundDrawablePadding(dp(13));
        return edit;
    }

    private Button plainButton(String label, int size, int color) {
        Button button = new Button(activity);
        button.setText(label);
        button.setTextSize(size);
        button.setTextColor(color);
        button.setAllCaps(false);
        button.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        button.setStateListAnimator(null);
        button.setMinHeight(0);
        button.setMinimumHeight(0);
        button.setPadding(0, 0, 0, 0);
        return button;
    }

    private GradientDrawable round(int fill, int stroke) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(fill);
        shape.setCornerRadius(dp(12));

        if (stroke != 0) {
            shape.setStroke(dp(1.3f), stroke);
        }

        return shape;
    }

    private LinearLayout.LayoutParams params(int height, int topDp) {
        LinearLayout.LayoutParams params =
                new LinearLayout.LayoutParams(-1, height);
        params.topMargin = dp(topDp);
        return params;
    }
}

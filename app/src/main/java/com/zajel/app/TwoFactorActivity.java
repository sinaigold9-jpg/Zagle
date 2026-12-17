package com.zajel.app;

import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputFilter;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.zajel.app.core.AppContainer;
import com.zajel.app.data.TwoFactorRepository;
import com.zajel.app.ui.QrCodeGenerator;

/**
 * تفعيل وإيقاف المصادقة الثنائية عبر تطبيق المصادقة
 * (Google Authenticator وما شابهه).
 */
public final class TwoFactorActivity extends BaseActivity {

    private static final String GENERIC =
            "تعذر إكمال العملية. حاول مرة أخرى.";

    private AppContainer container;
    private LinearLayout content;
    private TextView status;
    private Button primary;
    private EditText codeField;
    private boolean busy;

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

        container = ((ZajelApplication) getApplication()).container();

        buildScreen();
        loadStatus();
    }

    // ───────────── الهيكل ─────────────

    private void buildScreen() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(background);

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(16), dp(12), dp(16), dp(12));
        header.setBackgroundColor(surface);

        TextView back = text("رجوع", 14, accent, true);
        back.setPadding(dp(4), dp(10), dp(14), dp(10));
        back.setOnClickListener(v -> finish());
        header.addView(back);

        header.addView(
                text("المصادقة الثنائية", 19, ink, true),
                new LinearLayout.LayoutParams(0, -2, 1f));

        root.addView(header);

        View line = new View(this);
        line.setBackgroundColor(divider);
        root.addView(line, new LinearLayout.LayoutParams(-1, dp(1)));

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);

        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(20), dp(24), dp(20), dp(28));

        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));

        setContentView(root);
    }

    private void reset() {
        content.removeAllViews();
        primary = null;
        codeField = null;
        busy = false;
    }

    private void addStatus() {
        status = text("", 13, muted, false);
        status.setGravity(Gravity.CENTER);
        status.setPadding(dp(8), dp(14), dp(8), 0);
        content.addView(status);
    }

    // ───────────── الحالة ─────────────

    private void loadStatus() {
        reset();
        addStatus();

        container.twoFactor.status(
                new TwoFactorRepository.Callback<
                        TwoFactorRepository.Status>() {
                    @Override
                    public void success(
                            TwoFactorRepository.Status value) {
                        runOnUiThread(() -> {
                            if (!alive()) {
                                return;
                            }

                            if (value.enabled) {
                                renderOn();
                            } else {
                                renderOff();
                            }
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> {
                            if (!alive()) {
                                return;
                            }

                            reset();
                            addStatus();
                            status.setText(message(error));

                            Button retry = button("إعادة المحاولة");
                            retry.setOnClickListener(v -> loadStatus());
                            content.addView(retry, fullWidth(16));
                        });
                    }
                });
    }

    // ───────────── غير مفعّلة ─────────────

    private void renderOff() {
        reset();

        content.addView(text(
                "المصادقة الثنائية غير مفعّلة", 18, ink, true));

        TextView hint = text(
                "أضف حماية إضافية باستخدام تطبيق Google Authenticator.",
                14, muted, false);
        hint.setPadding(0, dp(8), 0, dp(20));
        content.addView(hint);

        primary = button("تفعيل");
        primary.setOnClickListener(v -> startEnroll());
        content.addView(primary, fullWidth(0));

        addStatus();
    }

    private void startEnroll() {
        if (busy) {
            return;
        }

        setBusy(true);
        status.setText("");

        container.twoFactor.beginEnroll(
                new TwoFactorRepository.Callback<
                        TwoFactorRepository.Enrollment>() {
                    @Override
                    public void success(
                            TwoFactorRepository.Enrollment value) {
                        runOnUiThread(() -> {
                            if (alive()) {
                                renderEnroll(value);
                            }
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> {
                            if (!alive()) {
                                return;
                            }

                            setBusy(false);
                            status.setText(message(error));
                        });
                    }
                });
    }

    // ───────────── التفعيل بالباركود ─────────────

    private void renderEnroll(
            TwoFactorRepository.Enrollment enrollment) {

        reset();

        content.addView(text("امسح الباركود", 18, ink, true));

        Bitmap qr = QrCodeGenerator.create(enrollment.uri, dp(220));

        if (qr != null) {
            ImageView image = new ImageView(this);
            image.setImageBitmap(qr);
            image.setPadding(dp(10), dp(10), dp(10), dp(10));
            image.setBackground(round(0xFFFFFFFF, dp(12)));
            image.setContentDescription("باركود المصادقة الثنائية");

            LinearLayout.LayoutParams params =
                    new LinearLayout.LayoutParams(dp(240), dp(240));
            params.gravity = Gravity.CENTER_HORIZONTAL;
            params.topMargin = dp(16);
            content.addView(image, params);
        }

        TextView keyLabel = text(
                "أو أدخل المفتاح يدويًا:", 13, muted, false);
        keyLabel.setPadding(0, dp(16), 0, dp(4));
        content.addView(keyLabel);

        TextView key = text(
                enrollment.secret, 15, ink, true);
        key.setTextDirection(View.TEXT_DIRECTION_LTR);
        key.setTextIsSelectable(true);
        key.setPadding(dp(12), dp(10), dp(12), dp(10));
        key.setBackground(round(input, dp(12)));
        content.addView(key, fullWidth(0));

        Button open = button("فتح في تطبيق المصادقة");
        open.setOnClickListener(v -> openAuthenticator(enrollment));
        content.addView(open, fullWidth(12));

        codeField = codeInput("الرمز المكوّن من 6 أرقام");
        content.addView(codeField, fullWidth(16));

        primary = button("تأكيد");
        primary.setOnClickListener(v -> confirmEnroll(enrollment));
        content.addView(primary, fullWidth(10));

        addStatus();
    }

    private void openAuthenticator(
            TwoFactorRepository.Enrollment enrollment) {

        try {
            startActivity(new Intent(
                    Intent.ACTION_VIEW, Uri.parse(enrollment.uri)));
        } catch (Exception error) {
            status.setText("لا يوجد تطبيق مصادقة على جهازك.");
        }
    }

    private void confirmEnroll(
            TwoFactorRepository.Enrollment enrollment) {

        if (busy) {
            return;
        }

        String code = codeField.getText().toString().trim();

        if (!code.matches("[0-9]{6}")) {
            status.setText("أدخل الرمز المكوّن من 6 أرقام.");
            return;
        }

        setBusy(true);
        status.setText("");

        container.twoFactor.confirmEnroll(
                enrollment.factorId,
                code,
                new TwoFactorRepository.Callback<Void>() {
                    @Override
                    public void success(Void ignored) {
                        runOnUiThread(() -> {
                            if (!alive()) {
                                return;
                            }

                            toast("تم تفعيل المصادقة الثنائية");
                            loadStatus();
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> {
                            if (!alive()) {
                                return;
                            }

                            setBusy(false);
                            status.setText(message(error));
                        });
                    }
                });
    }

    // ───────────── مفعّلة ─────────────

    private void renderOn() {
        reset();

        TextView title = text(
                "المصادقة الثنائية مفعّلة", 18, accent, true);
        content.addView(title);

        codeField = codeInput("رمز التطبيق لإيقافها");
        content.addView(codeField, fullWidth(20));

        primary = button("إيقاف المصادقة الثنائية");
        primary.setOnClickListener(v -> disable());
        content.addView(primary, fullWidth(10));

        addStatus();
    }

    private void disable() {
        if (busy) {
            return;
        }

        String code = codeField.getText().toString().trim();

        if (!code.matches("[0-9]{6}")) {
            status.setText("أدخل الرمز المكوّن من 6 أرقام.");
            return;
        }

        setBusy(true);
        status.setText("");

        container.twoFactor.disable(
                code,
                new TwoFactorRepository.Callback<Void>() {
                    @Override
                    public void success(Void ignored) {
                        runOnUiThread(() -> {
                            if (!alive()) {
                                return;
                            }

                            toast("تم إيقاف المصادقة الثنائية");
                            loadStatus();
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> {
                            if (!alive()) {
                                return;
                            }

                            setBusy(false);
                            status.setText(message(error));
                        });
                    }
                });
    }

    // ───────────── أدوات مساعدة ─────────────

    private void setBusy(boolean value) {
        busy = value;

        if (primary != null) {
            primary.setEnabled(!value);
            primary.setAlpha(value ? 0.6f : 1f);
        }
    }

    private String message(Exception error) {
        String value = error == null ? null : error.getMessage();

        return value == null || value.trim().isEmpty()
                ? GENERIC
                : value;
    }

    private void toast(String value) {
        Toast.makeText(this, value, Toast.LENGTH_SHORT).show();
    }

    private boolean alive() {
        return !isFinishing() && !isDestroyed();
    }

    private EditText codeInput(String hint) {
        EditText view = new EditText(this);
        view.setHint(hint);
        view.setHintTextColor(muted);
        view.setTextColor(ink);
        view.setTextSize(20);
        view.setGravity(Gravity.CENTER);
        view.setSingleLine(true);
        view.setInputType(InputType.TYPE_CLASS_NUMBER);
        view.setFilters(new InputFilter[] {
                new InputFilter.LengthFilter(6)
        });
        view.setPadding(dp(14), dp(10), dp(14), dp(10));
        view.setBackground(round(input, dp(12)));
        return view;
    }

    private Button button(String label) {
        Button view = new Button(this);
        view.setText(label);
        view.setAllCaps(false);
        view.setTextSize(15);
        view.setMinHeight(dp(50));
        view.setTextColor(accentText);
        view.setBackgroundTintList(ColorStateList.valueOf(accent));
        return view;
    }

    private LinearLayout.LayoutParams fullWidth(int topDp) {
        LinearLayout.LayoutParams params =
                new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(topDp);
        return params;
    }

    private TextView text(
            String value, float size, int color, boolean bold) {

        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setGravity(Gravity.START);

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

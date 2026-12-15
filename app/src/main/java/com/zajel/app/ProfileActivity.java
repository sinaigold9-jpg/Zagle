package com.zajel.app;

import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.zajel.app.core.AppContainer;
import com.zajel.app.data.ProfileRepository;
import com.zajel.app.domain.Profile;
import com.zajel.app.domain.UserSession;

import java.io.File;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class ProfileActivity extends BaseActivity {

    private static final int REQUEST_PICK_AVATAR = 7411;
    private static final int AVATAR_DECODE_SIDE = 512;

    private AppContainer container;

    private ImageView avatarImage;
    private TextView avatarInitial;
    private TextView avatarAction;
    private TextView profileName;
    private TextView username;
    private TextView profileStatus;
    private TextView editUsernameButton;
    private FrameLayout avatarFrame;

    private Profile currentProfile;
    private boolean profileLoaded;
    private boolean avatarShown;
    private boolean busy;

    private final ExecutorService decoder =
            Executors.newSingleThreadExecutor();

    private int ink;
    private int muted;
    private int accent;
    private int background;
    private int surface;
    private int input;
    private int accentText;
    private int divider;

    private int dp(float value) {
        return (int) (value * getResources()
                .getDisplayMetrics().density + 0.5f);
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);

        ink = getColor(R.color.zajel_ink);
        muted = getColor(R.color.zajel_muted);
        accent = getColor(R.color.zajel_accent);
        background = getColor(R.color.zajel_background);
        surface = getColor(R.color.zajel_surface);
        input = getColor(R.color.zajel_input);
        accentText = getColor(R.color.zajel_accent_text);
        divider = getColor(R.color.zajel_divider);

        container = ((ZajelApplication) getApplication()).container();
        UserSession session = container.auth.current();

        if (session == null) {
            openLogin();
            return;
        }

        buildScreen(session);
        showSavedProfile();
        loadProfile();
    }

    @Override
    protected void onDestroy() {
        decoder.shutdownNow();
        super.onDestroy();
    }

    // ───────────── الواجهة ─────────────

    private void buildScreen(UserSession session) {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(background);

        root.addView(buildHeader());

        View line = new View(this);
        line.setBackgroundColor(divider);
        root.addView(line, new LinearLayout.LayoutParams(-1, dp(1)));

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setGravity(Gravity.CENTER_HORIZONTAL);
        content.setPadding(dp(20), dp(28), dp(20), dp(28));

        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));

        // الصورة
        avatarFrame = new FrameLayout(this);
        avatarFrame.setBackground(round(input, dp(60)));
        avatarFrame.setClickable(true);
        avatarFrame.setFocusable(true);
        avatarFrame.setContentDescription("صورة الملف الشخصي");
        avatarFrame.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setOval(0, 0, view.getWidth(), view.getHeight());
            }
        });
        avatarFrame.setClipToOutline(true);

        avatarInitial = text("ز", 44, accent, true);
        avatarInitial.setGravity(Gravity.CENTER);
        avatarFrame.addView(avatarInitial,
                new FrameLayout.LayoutParams(-1, -1));

        avatarImage = new ImageView(this);
        avatarImage.setScaleType(ImageView.ScaleType.CENTER_CROP);
        avatarImage.setVisibility(View.GONE);
        avatarFrame.addView(avatarImage,
                new FrameLayout.LayoutParams(-1, -1));

        LinearLayout.LayoutParams avatarParams =
                new LinearLayout.LayoutParams(dp(120), dp(120));
        avatarParams.gravity = Gravity.CENTER_HORIZONTAL;
        content.addView(avatarFrame, avatarParams);

        avatarAction = text("تغيير الصورة", 14, accent, true);
        avatarAction.setGravity(Gravity.CENTER);
        avatarAction.setPadding(dp(12), dp(10), dp(12), dp(10));
        avatarAction.setClickable(true);
        avatarAction.setFocusable(true);
        content.addView(avatarAction);

        avatarFrame.setOnClickListener(v -> showAvatarMenu());
        avatarAction.setOnClickListener(v -> showAvatarMenu());

        // الاسم واسم المستخدم
        profileName = text("مستخدم زاجل", 24, ink, true);
        profileName.setGravity(Gravity.CENTER);
        profileName.setPadding(0, dp(8), 0, dp(2));
        content.addView(profileName);

        username = text("", 15, muted, false);
        username.setGravity(Gravity.CENTER);
        username.setPadding(0, dp(2), 0, dp(12));
        username.setVisibility(View.GONE);
        content.addView(username);

        editUsernameButton =
                text("تعيين اسم مستخدم", 15, accent, true);
        editUsernameButton.setGravity(Gravity.CENTER);
        editUsernameButton.setPadding(
                dp(16), dp(11), dp(16), dp(11));
        editUsernameButton.setBackground(round(input, dp(14)));
        editUsernameButton.setEnabled(false);
        editUsernameButton.setAlpha(0.5f);
        content.addView(editUsernameButton);
        editUsernameButton.setOnClickListener(
                v -> showUsernameEditor());

        // البريد الإلكتروني أو رقم الهاتف
        View separator = new View(this);
        separator.setBackgroundColor(divider);
        LinearLayout.LayoutParams separatorParams =
                new LinearLayout.LayoutParams(-1, dp(1));
        separatorParams.topMargin = dp(24);
        content.addView(separator, separatorParams);

        TextView label = text(
                "البريد الإلكتروني أو رقم الهاتف", 13, muted, false);
        label.setPadding(0, dp(16), 0, dp(5));
        label.setGravity(Gravity.START);
        content.addView(label, new LinearLayout.LayoutParams(-1, -2));

        TextView email = text(
                displayValue(session.email), 15, ink, false);
        email.setGravity(Gravity.START);
        content.addView(email, new LinearLayout.LayoutParams(-1, -2));

        // حالة التقدم والأخطاء فقط (تظهر عند الحاجة)
        profileStatus = text("", 13, muted, false);
        profileStatus.setGravity(Gravity.CENTER);
        profileStatus.setPadding(0, dp(20), 0, dp(4));
        profileStatus.setVisibility(View.GONE);
        content.addView(profileStatus);

        setContentView(root);
    }

    private View buildHeader() {
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        // الاتجاه ثابت LTR ليبقى زر الإعدادات أعلى اليمين دائمًا.
        header.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        header.setPadding(dp(12), dp(8), dp(12), dp(8));
        header.setBackgroundColor(surface);

        TextView back = text("‹  رجوع", 16, accent, true);
        back.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
        back.setPadding(dp(4), dp(10), dp(8), dp(10));
        back.setOnClickListener(v -> finish());
        header.addView(back, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView title = text("الملف الشخصي", 19, ink, true);
        title.setGravity(Gravity.CENTER);
        header.addView(title, new LinearLayout.LayoutParams(-2, -2));

        FrameLayout settingsSlot = new FrameLayout(this);

        TextView settings = text("⚙", 24, ink, false);
        settings.setGravity(Gravity.CENTER);
        settings.setBackground(round(input, dp(22)));
        settings.setContentDescription("الإعدادات");
        settings.setClickable(true);
        settings.setFocusable(true);
        settings.setOnClickListener(v ->
                startActivity(new Intent(
                        this, ProfileSettingsActivity.class)));

        settingsSlot.addView(settings, new FrameLayout.LayoutParams(
                dp(44), dp(44), Gravity.RIGHT | Gravity.CENTER_VERTICAL));

        header.addView(settingsSlot,
                new LinearLayout.LayoutParams(0, dp(48), 1f));

        return header;
    }

    // ───────────── البيانات ─────────────

    /** يعرض النسخة المحفوظة فورًا، حتى بدون إنترنت. */
    private void showSavedProfile() {
        Profile saved = container.profiles.cached();

        if (saved != null) {
            applyProfile(saved);
        }

        showAvatarFromDisk();
    }

    private void loadProfile() {
        container.profiles.get(
                new ProfileRepository.Callback<Profile>() {
                    @Override
                    public void success(Profile profile) {
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            if (profile == null) {
                                showLoadFailure();
                                return;
                            }

                            applyProfile(profile);
                            setStatus("");
                            syncAvatar();
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            // إن كانت هناك نسخة معروضة نتركها دون رسالة.
                            if (!profileLoaded) {
                                showLoadFailure();
                            }
                        });
                    }
                });
    }

    private void applyProfile(Profile profile) {
        currentProfile = profile;
        profileLoaded = true;

        profileName.setText(
                nonEmpty(profile.displayName, "مستخدم زاجل"));

        renderUsername();
        updateInitial();

        editUsernameButton.setEnabled(!busy);
        editUsernameButton.setAlpha(busy ? 0.5f : 1f);
    }

    private void renderUsername() {
        String value = currentProfile == null
                ? null : currentProfile.username;

        if (value == null || value.trim().isEmpty()) {
            username.setVisibility(View.GONE);
            editUsernameButton.setText("تعيين اسم مستخدم");
        } else {
            username.setText(
                    "@" + value.trim().replaceFirst("^@", ""));
            username.setVisibility(View.VISIBLE);
            editUsernameButton.setText("تعديل اسم المستخدم");
        }
    }

    private void showLoadFailure() {
        setStatus("تعذر تحميل بيانات الملف الشخصي. "
                + "اضغط هنا لإعادة المحاولة.");
        profileStatus.setOnClickListener(v -> {
            setStatus("");
            loadProfile();
        });
    }

    // ───────────── الصورة ─────────────

    private void showAvatarFromDisk() {
        File file = container.profiles.cachedAvatarFile();

        if (file == null) {
            setAvatarBitmap(null);
            return;
        }

        decoder.execute(() -> {
            Bitmap bitmap = decode(file);

            runOnUiThread(() -> {
                if (!isFinishing() && !isDestroyed()) {
                    setAvatarBitmap(bitmap);
                }
            });
        });
    }

    /** ينزّل الصورة الحالية من Backblaze إن لم تكن محفوظة على الجهاز. */
    private void syncAvatar() {
        container.profiles.loadAvatar(
                new ProfileRepository.Callback<File>() {
                    @Override
                    public void success(File file) {
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            if (file == null) {
                                setAvatarBitmap(null);
                            } else {
                                showAvatarFromDisk();
                            }
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        // بدون إنترنت أو فشل التنزيل: نُبقي المعروض كما هو.
                    }
                });
    }

    private void setAvatarBitmap(Bitmap bitmap) {
        avatarShown = bitmap != null;

        if (bitmap != null) {
            avatarImage.setImageBitmap(bitmap);
            avatarImage.setVisibility(View.VISIBLE);
            avatarInitial.setVisibility(View.GONE);
        } else {
            avatarImage.setImageDrawable(null);
            avatarImage.setVisibility(View.GONE);
            avatarInitial.setVisibility(View.VISIBLE);
            updateInitial();
        }
    }

    private void updateInitial() {
        String name = currentProfile == null
                ? "" : nonEmpty(currentProfile.displayName, "");

        avatarInitial.setText(
                name.isEmpty() ? "ز" : name.substring(0, 1));
    }

    private Bitmap decode(File file) {
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(file.getAbsolutePath(), bounds);

            int sample = 1;

            while (Math.max(bounds.outWidth, bounds.outHeight)
                    / sample > AVATAR_DECODE_SIDE) {
                sample *= 2;
            }

            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inSampleSize = sample;

            return BitmapFactory.decodeFile(
                    file.getAbsolutePath(), options);

        } catch (Exception | OutOfMemoryError error) {
            return null;
        }
    }

    private void showAvatarMenu() {
        if (busy) {
            return;
        }

        String[] items = avatarShown
                ? new String[] { "اختيار صورة جديدة", "إزالة الصورة" }
                : new String[] { "اختيار صورة" };

        new AlertDialog.Builder(this)
                .setTitle("صورة الملف الشخصي")
                .setItems(items, (dialog, which) -> {
                    if (which == 0) {
                        pickAvatar();
                    } else {
                        confirmRemoveAvatar();
                    }
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }

    private void pickAvatar() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("image/*");

        try {
            startActivityForResult(intent, REQUEST_PICK_AVATAR);
        } catch (Exception error) {
            setStatus("تعذر فتح نافذة اختيار الصور على جهازك.");
        }
    }

    @Override
    protected void onActivityResult(
            int requestCode, int resultCode, Intent data) {

        super.onActivityResult(requestCode, resultCode, data);

        if (requestCode != REQUEST_PICK_AVATAR
                || resultCode != RESULT_OK
                || data == null
                || data.getData() == null) {
            return;
        }

        uploadAvatar(data.getData());
    }

    private void uploadAvatar(Uri uri) {
        setBusy(true);
        setStatus("جارٍ رفع الصورة...");

        container.profiles.updateAvatar(
                uri,
                new ProfileRepository.Callback<Profile>() {
                    @Override
                    public void success(Profile profile) {
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            setBusy(false);
                            setStatus("");

                            if (profile != null) {
                                applyProfile(profile);
                            }

                            Toast.makeText(
                                    ProfileActivity.this,
                                    "تم تحديث الصورة",
                                    Toast.LENGTH_SHORT).show();

                            if (container.profiles
                                    .cachedAvatarFile() == null) {
                                syncAvatar();
                            } else {
                                showAvatarFromDisk();
                            }
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            setBusy(false);
                            setStatus("تعذر تحديث الصورة: "
                                    + errorMessage(error));
                        });
                    }
                });
    }

    private void confirmRemoveAvatar() {
        new AlertDialog.Builder(this)
                .setTitle("إزالة الصورة")
                .setMessage("هل تريد إزالة صورة الملف الشخصي؟")
                .setNegativeButton("إلغاء", null)
                .setPositiveButton("إزالة", (dialog, which) ->
                        removeAvatar())
                .show();
    }

    private void removeAvatar() {
        setBusy(true);
        setStatus("جارٍ إزالة الصورة...");

        container.profiles.removeAvatar(
                new ProfileRepository.Callback<Profile>() {
                    @Override
                    public void success(Profile profile) {
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            setBusy(false);
                            setStatus("");

                            if (profile != null) {
                                applyProfile(profile);
                            }

                            setAvatarBitmap(null);

                            Toast.makeText(
                                    ProfileActivity.this,
                                    "تمت إزالة الصورة",
                                    Toast.LENGTH_SHORT).show();
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }
                                                        setBusy(false);
                            setStatus("تعذرت إزالة الصورة: "
                                    + errorMessage(error));
                        });
                    }
                });
    }

    // ───────────── اسم المستخدم ─────────────

    private void showUsernameEditor() {
        if (!profileLoaded || currentProfile == null || busy) {
            return;
        }

        EditText field = new EditText(this);
        field.setSingleLine(true);
        field.setInputType(
                InputType.TYPE_CLASS_TEXT
                        | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        field.setHint("مثال: mohamed_123");

        String oldValue = currentProfile.username == null
                ? ""
                : currentProfile.username.replaceFirst("^@", "");

        field.setText(oldValue);
        field.setSelection(field.getText().length());

        LinearLayout wrapper = new LinearLayout(this);
        wrapper.setPadding(dp(20), dp(8), dp(20), 0);
        wrapper.addView(field,
                new LinearLayout.LayoutParams(-1, -2));

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("اسم المستخدم")
                .setMessage(
                        "من 3 إلى 24 حرفًا: حروف إنجليزية وأرقام "
                                + "وشرطة سفلية فقط.")
                .setView(wrapper)
                .setNegativeButton("إلغاء", null)
                .setNeutralButton("إزالة الاسم", null)
                .setPositiveButton("حفظ", null)
                .create();

        dialog.setOnShowListener(ignored -> {
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL)
                    .setOnClickListener(v -> {
                        dialog.dismiss();
                        saveUsername("");
                    });

            dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                    .setOnClickListener(v -> {
                        String value = field.getText()
                                .toString().trim()
                                .replaceFirst("^@", "");

                        if (!value.isEmpty()
                                && !value.matches(
                                        "[A-Za-z0-9_]{3,24}")) {
                            field.setError(
                                    "استخدم 3–24 حرفًا إنجليزيًا "
                                            + "أو رقمًا أو _");
                            return;
                           }
                        
                        dialog.dismiss();
                        saveUsername(value);
                    });
        });

        dialog.show();
    }

    private void saveUsername(String value) {
        if (currentProfile == null) {
            return;
        }

        setBusy(true);
        setStatus("جارٍ حفظ اسم المستخدم...");

        container.profiles.update(
                value,
                currentProfile.displayName,
                currentProfile.avatarUrl,
                new ProfileRepository.Callback<Profile>() {
                    @Override
                    public void success(Profile profile) {
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            setBusy(false);
                            setStatus("");

                            if (profile != null) {
                                applyProfile(profile);
                            }

                            Toast.makeText(
                                    ProfileActivity.this,
                                    "تم حفظ اسم المستخدم",
                                    Toast.LENGTH_SHORT).show();
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            setBusy(false);
                            setStatus(
                                    "تعذر حفظ اسم المستخدم. "
                                            + "قد يكون الاسم مستخدمًا "
                                            + "أو أن هناك مشكلة في الاتصال.");
                        });
                    }
                });
    }

    // ───────────── أدوات مساعدة ─────────────
    private void setBusy(boolean value) {
        busy = value;

        avatarFrame.setEnabled(!value);
        avatarAction.setEnabled(!value);
        avatarAction.setAlpha(value ? 0.5f : 1f);

        boolean canEdit = profileLoaded && !value;
        editUsernameButton.setEnabled(canEdit);
        editUsernameButton.setAlpha(canEdit ? 1f : 0.5f);
    }

    private void setStatus(String message) {
        profileStatus.setOnClickListener(null);
        profileStatus.setClickable(false);
        profileStatus.setText(message);
        profileStatus.setVisibility(
                message == null || message.isEmpty()
                        ? View.GONE : View.VISIBLE);
    }

    private String errorMessage(Exception error) {
        String message = error == null ? null : error.getMessage();

        return message == null || message.trim().isEmpty()
                ? "حاول مرة أخرى."
                : message;
    }

    private void openLogin() {
        Intent intent = new Intent(this, AuthActivity.class);
        intent.addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    private String displayValue(String value) {
        return value == null || value.trim().isEmpty()
                ? "غير متاح" : value.trim();
    }

    private String nonEmpty(String value, String fallback) {
        return value == null || value.trim().isEmpty()
                ? fallback : value.trim();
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

    private GradientDrawable round(int color, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(radius);
        return drawable;
    }
            }

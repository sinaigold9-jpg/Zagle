package com.zajel.app;

import android.app.AlertDialog;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.zajel.app.data.DriveAppDataRepository;
import com.zajel.app.data.GoogleDriveAuth;
import com.zajel.app.data.SupabaseBackupExporter;
import com.zajel.app.domain.UserSession;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import javax.crypto.AEADBadTagException;
import javax.crypto.SecretKey;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

public final class BackupActivity extends BaseActivity {

    private static final int REQUEST_SAVE_RESTORED = 7402;

    // حصة النسخ الاحتياطي لكل مستخدم: 1 GB.
    private static final long QUOTA_BYTES = 1024L * 1024L * 1024L;
    private static final int MAX_BACKUP_BYTES = 100 * 1024 * 1024;

    // 12 بايت IV + 16 بايت وسم GCM تضيفها دالة التشفير.
    private static final int GCM_OVERHEAD_BYTES = 28;

    private static final int PBKDF2_ITERATIONS = 600000;
    private static final int MIN_PASSWORD_LENGTH = 8;

    private interface TokenAction {
        void run(String accessToken) throws Exception;
    }

    private TextView status;
    private EditText passwordField;
    private EditText confirmField;
    private Button backupButton;
    private Button listButton;
    private LinearLayout listContainer;

    private GoogleDriveAuth googleAuth;
    private GoogleDriveAuth.Callback pendingCallback;

    // البيانات المفكوكة بانتظار اختيار مكان الحفظ.
    private byte[] pendingPlain;

    private final DriveAppDataRepository drive =
            new DriveAppDataRepository();

    private final ExecutorService executor =
            Executors.newSingleThreadExecutor();

    private int ink;
    private int muted;
    private int accent;
    private int accentText;
    private int background;
    private int card;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);

        ink = getColor(R.color.zajel_ink);
        muted = getColor(R.color.zajel_muted);
        accent = getColor(R.color.zajel_accent);
        accentText = getColor(R.color.zajel_accent_text);
        background = getColor(R.color.zajel_background);
        card = getColor(R.color.zajel_card);

        googleAuth = new GoogleDriveAuth(this);
        render();
    }

    private void render() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(background);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(32), dp(20), dp(24));
        root.setBackgroundColor(background);

        scroll.addView(root);
        setContentView(scroll);

        TextView title = text(
                "النسخ الاحتياطي في Google Drive", 24, ink, true);
        root.addView(title);

        TextView info = text(
                "تُصدَّر محادثاتك ورسائلك من Supabase، وتُشفَّر على "
                        + "جهازك بكلمة سر تختارها، ثم تُرفع إلى مجلد "
                        + "التطبيق الخاص في حساب Google Drive الخاص بك.\n\n"
                        + "كلمة السر لا تُحفظ في أي مكان ولا يمكن "
                        + "استرجاعها. إن نسيتها فلن تُفتح النسخ.\n\n"
                        + "المرفقات تُحفظ كبيانات وصفية فقط، دون محتوى "
                        + "الصور والفيديو والملفات.",
                14, muted, false);
        info.setPadding(0, dp(12), 0, dp(16));
        root.addView(info);

        passwordField = passwordInput("كلمة سر النسخة (8 أحرف على الأقل)");
        root.addView(passwordField);

        confirmField = passwordInput("تأكيد كلمة السر (عند إنشاء نسخة)");
        root.addView(confirmField);

        backupButton = button("إنشاء ورفع نسخة مشفّرة");
        LinearLayout.LayoutParams backupParams =
                new LinearLayout.LayoutParams(-1, -2);
        backupParams.topMargin = dp(12);
        root.addView(backupButton, backupParams);

        listButton = button("عرض النسخ على Drive");
        LinearLayout.LayoutParams listParams =
                new LinearLayout.LayoutParams(-1, -2);
        listParams.topMargin = dp(8);
        root.addView(listButton, listParams);

        status = text("جاهز", 14, muted, false);
        status.setPadding(0, dp(18), 0, dp(10));
        root.addView(status);

        listContainer = new LinearLayout(this);
        listContainer.setOrientation(LinearLayout.VERTICAL);
        root.addView(listContainer);

        backupButton.setOnClickListener(v -> startBackup());
        listButton.setOnClickListener(v -> startList());
    }

    private EditText passwordInput(String hint) {
        EditText field = new EditText(this);
        field.setHint(hint);
        field.setSingleLine(true);
        field.setTextColor(ink);
        field.setHintTextColor(muted);
        field.setInputType(
                InputType.TYPE_CLASS_TEXT
                        | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        return field;
    }

    private Button button(String label) {
        Button view = new Button(this);
        view.setText(label);
        view.setAllCaps(false);
        view.setTextColor(accentText);
        view.setBackgroundTintList(ColorStateList.valueOf(accent));
        return view;
    }

    private TextView text(
            String value, float size, int color, boolean bold) {

        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);

        if (bold) {
            view.setTypeface(
                    android.graphics.Typeface.DEFAULT,
                    android.graphics.Typeface.BOLD);
        }

        return view;
    }

    private int dp(float value) {
        return (int) (value * getResources()
                .getDisplayMetrics().density + 0.5f);
    }
    
    // ───────────── تفويض Google وتنفيذ العملية ─────────────

    /**
     * يطلب إذن Google ثم ينفذ العملية على خيط خلفي.
     */
    private void withToken(TokenAction action) {
        setBusy(true);
        showStatus("جارٍ طلب إذن الوصول من Google...");

        pendingCallback = new GoogleDriveAuth.Callback() {
            @Override
            public void onAuthorized(String accessToken) {
                executor.execute(() -> {
                    try {
                        action.run(accessToken);
                    } catch (AEADBadTagException e) {
                        showStatus(
                                "كلمة السر غير صحيحة أو النسخة تالفة.");
                    } catch (Exception e) {
                        showStatus("تعذرت العملية: " + safeMessage(e));
                    } finally {
                        setBusy(false);
                    }
                });
            }

            @Override
            public void onError(String message) {
                showStatus(message);
                setBusy(false);
            }
        };

        try {
            googleAuth.authorize(pendingCallback);
        } catch (Exception e) {
            showStatus("تعذر بدء تفويض Google: " + safeMessage(e));
            setBusy(false);
        }
    }

    private String currentUserId() {
        UserSession session = ((ZajelApplication) getApplication())
                .container().auth.current();

        if (session == null
                || session.userId == null
                || session.userId.trim().isEmpty()) {
            throw new IllegalStateException(
                    "يجب تسجيل الدخول إلى زاجل أولاً.");
        }

        return session.userId;
    }

    /**
     * يقرأ كلمة السر من الحقل (على خيط الواجهة) ويتحقق منها.
     */
    private char[] readPassword(boolean needConfirmation) {
        String value = passwordField.getText().toString();

        if (value.length() < MIN_PASSWORD_LENGTH) {
            showStatus("كلمة السر يجب ألا تقل عن "
                    + MIN_PASSWORD_LENGTH + " أحرف.");
            return null;
        }

        if (needConfirmation
                && !value.equals(confirmField.getText().toString())) {
            showStatus("كلمتا السر غير متطابقتين.");
            return null;
        }

        return value.toCharArray();
    }

    /**
     * مفتاح AES-256 مشتق من كلمة السر. الملح مشتق من معرّف
     * المستخدم، فيُعاد اشتقاق المفتاح نفسه على أي جهاز.
     */
    private SecretKey deriveKey(String userId, char[] password)
            throws Exception {

        byte[] salt = ("zajel-backup-v1:" + userId)
                .getBytes(StandardCharsets.UTF_8);

        PBEKeySpec spec = new PBEKeySpec(
                password, salt, PBKDF2_ITERATIONS, 256);

        try {
            SecretKeyFactory factory = SecretKeyFactory
                    .getInstance("PBKDF2WithHmacSHA256");

            return new SecretKeySpec(
                    factory.generateSecret(spec).getEncoded(), "AES");
        } finally {
            spec.clearPassword();
        }
    }

    // ───────────── إنشاء نسخة ─────────────

    private void startBackup() {
        char[] password = readPassword(true);

        if (password == null) {
            return;
        }

        withToken(token -> uploadBackup(token, password));
    }

    private void uploadBackup(String token, char[] password)
            throws Exception {

        String userId = currentUserId();

        showStatus("جارٍ جلب المحادثات والرسائل من Supabase...");

        JSONObject backup = new SupabaseBackupExporter(
                getApplicationContext()).exportCurrentUser();

        byte[] plaintext = backup.toString()
                .getBytes(StandardCharsets.UTF_8);

        if (plaintext.length == 0
                || plaintext.length > MAX_BACKUP_BYTES) {
            throw new IllegalStateException(
                    "حجم النسخة فارغ أو يتجاوز حد 100 ميجابايت.");
        }

        showStatus("جارٍ التحقق من المساحة المتاحة...");

        long used = drive.totalBackupBytes(token);
        long needed = plaintext.length + GCM_OVERHEAD_BYTES;

        if (used + needed > QUOTA_BYTES) {
            throw new IllegalStateException(
                    "تجاوزت حصة النسخ الاحتياطي (1 GB). المستخدم: "
                            + formatSize(used) + "، المطلوب: "
                            + formatSize(needed)
                            + ". احذف نسخة قديمة من القائمة ثم أعد المحاولة.");
        }

        showStatus("جارٍ اشتقاق مفتاح التشفير...");

        SecretKey key = deriveKey(userId, password);
        Arrays.fill(password, '\0');

        showStatus("جارٍ التشفير والرفع...");

        String fileId = drive.uploadEncryptedBackup(
                plaintext, token, key);

        loadList(token);

        showStatus(
                "اكتمل رفع النسخة المشفّرة.\n\n"
                        + "عدد المحادثات: "
                        + backup.optInt("conversations_count", 0) + "\n"
                        + "عدد الرسائل: "
                        + backup.optInt("messages_count", 0) + "\n"
                        + "حجم البيانات قبل التشفير: "
                        + formatSize(plaintext.length) + "\n"
                        + "معرّف النسخة: " + fileId);
    }

    // ───────────── قائمة النسخ ─────────────

    private void startList() {
        withToken(this::loadList);
    }

    private void loadList(String token) throws Exception {
        showStatus("جارٍ جلب النسخ من Drive...");

        JSONArray backups = drive.listBackups(token);

        long used = 0L;

        for (int i = 0; i < backups.length(); i++) {
            JSONObject file = backups.optJSONObject(i);

            if (file != null) {
                used += file.optLong("size", 0L);
            }
        }

        final long total = used;

        runOnUiThread(() -> showBackups(backups));

        showStatus(backups.length() == 0
                ? "لا توجد نسخ احتياطية في مجلد التطبيق."
                : "عدد النسخ: " + backups.length()
                        + " — المستخدم: " + formatSize(total)
                        + " من 1 GB");
    }

    private void showBackups(JSONArray backups) {
        listContainer.removeAllViews();

        for (int i = 0; i < backups.length(); i++) {
            JSONObject file = backups.optJSONObject(i);

            if (file == null) {
                continue;
            }

            final String id = file.optString("id", "");
            final String name = file.optString("name", "نسخة");

            if (id.isEmpty()) {
                continue;
            }

            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setPadding(dp(14), dp(12), dp(14), dp(12));

            android.graphics.drawable.GradientDrawable bg =
                    new android.graphics.drawable.GradientDrawable();
            bg.setColor(card);
            bg.setCornerRadius(dp(14));
            item.setBackground(bg);

            TextView title = text(name, 14, ink, true);
            item.addView(title);

            TextView meta = text(
                    formatSize(file.optLong("size", 0L)) + "  •  "
                            + file.optString("createdTime", ""),
                    12, muted, false);
            meta.setPadding(0, dp(4), 0, dp(8));
            item.addView(meta);

            LinearLayout actions = new LinearLayout(this);
            actions.setOrientation(LinearLayout.HORIZONTAL);
            actions.setGravity(Gravity.CENTER_VERTICAL);

            Button restore = button("حفظ على الجهاز");
            Button delete = button("حذف");

            actions.addView(restore,
                    new LinearLayout.LayoutParams(0, dp(46), 2));

            LinearLayout.LayoutParams deleteParams =
                    new LinearLayout.LayoutParams(0, dp(46), 1);
            deleteParams.setMargins(dp(8), 0, 0, 0);
            actions.addView(delete, deleteParams);

            item.addView(actions);

            LinearLayout.LayoutParams itemParams =
                    new LinearLayout.LayoutParams(-1, -2);
            itemParams.bottomMargin = dp(10);
            listContainer.addView(item, itemParams);

            restore.setOnClickListener(v -> restoreBackup(id, name));
            delete.setOnClickListener(v -> confirmDelete(id, name));
        }
    }
    
    // ───────────── فك التشفير وحفظ ملف JSON على الجهاز ─────────────

    private void restoreBackup(String fileId, String name) {
        char[] password = readPassword(false);

        if (password == null) {
            return;
        }

        withToken(token -> {
            String userId = currentUserId();

            showStatus("جارٍ اشتقاق مفتاح التشفير...");

            SecretKey key = deriveKey(userId, password);
            Arrays.fill(password, '\0');

            showStatus("جارٍ تنزيل النسخة وفك تشفيرها...");

            byte[] plain = drive.downloadAndDecryptBackup(
                    fileId, token, key);

            if (plain.length == 0 || plain.length > MAX_BACKUP_BYTES) {
                throw new IllegalStateException(
                        "حجم النسخة غير صالح أو يتجاوز الحد الآمن.");
            }

            JSONObject manifest = new JSONObject(
                    new String(plain, StandardCharsets.UTF_8));

            if (!"zajel-supabase-backup-v1".equals(
                    manifest.optString("format", ""))) {
                throw new IllegalStateException(
                        "تم فك التشفير، لكن صيغة النسخة غير مدعومة.");
            }

            pendingPlain = plain;

            showStatus(
                    "تم فك التشفير بنجاح.\n"
                            + "المحادثات: "
                            + manifest.optInt("conversations_count", 0)
                            + " — الرسائل: "
                            + manifest.optInt("messages_count", 0)
                            + "\n\nاختر مكان حفظ الملف على جهازك.");

            runOnUiThread(() -> launchSave(name));
        });
    }

    private void launchSave(String driveName) {
        String fileName = driveName.endsWith(".enc")
                ? driveName.substring(0, driveName.length() - 4)
                        + ".json"
                : driveName + ".json";

        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/json");
        intent.putExtra(Intent.EXTRA_TITLE, fileName);

        try {
            startActivityForResult(intent, REQUEST_SAVE_RESTORED);
        } catch (Exception e) {
            wipePending();
            showStatus("تعذر فتح منتقي الملفات: " + safeMessage(e));
        }
    }

    private void writePendingTo(Uri destination) {
        final byte[] data = pendingPlain;

        if (data == null) {
            showStatus("لا توجد بيانات للحفظ. أعد المحاولة.");
            return;
        }

        setBusy(true);

        executor.execute(() -> {
            try (OutputStream out = getContentResolver()
                    .openOutputStream(destination, "wt")) {

                if (out == null) {
                    throw new IllegalStateException(
                            "تعذر فتح مكان الحفظ.");
                }

                out.write(data);
                out.flush();

                showStatus(
                        "تم حفظ الملف على جهازك.\n\n"
                                + "تنبيه: الملف غير مشفّر ويحتوي رسائلك "
                                + "نصًا صريحًا. احفظه في مكان آمن "
                                + "واحذفه عند عدم الحاجة إليه.");
            } catch (Exception e) {
                showStatus("تعذر حفظ الملف: " + safeMessage(e));
            } finally {
                wipePending();
                setBusy(false);
            }
        });
    }

    private void wipePending() {
        byte[] data = pendingPlain;
        pendingPlain = null;

        if (data != null) {
            Arrays.fill(data, (byte) 0);
        }
    }

    // ───────────── حذف نسخة ─────────────

    private void confirmDelete(String fileId, String name) {
        new AlertDialog.Builder(this)
                .setTitle("حذف النسخة")
                .setMessage("سيتم حذف هذه النسخة من Google Drive نهائيًا:\n"
                        + name)
                .setNegativeButton("إلغاء", null)
                .setPositiveButton("حذف", (dialog, which) ->
                        withToken(token -> {
                            showStatus("جارٍ حذف النسخة...");
                            drive.deleteBackup(fileId, token);
                            loadList(token);
                            showStatus("تم حذف النسخة.");
                        }))
                .show();
    }

    // ───────────── نتائج الأنشطة ─────────────

    @Override
    protected void onActivityResult(
            int requestCode,
            int resultCode,
            Intent data
    ) {
        super.onActivityResult(requestCode, resultCode, data);

        if (requestCode == REQUEST_SAVE_RESTORED) {
            if (resultCode == RESULT_OK
                    && data != null
                    && data.getData() != null) {
                writePendingTo(data.getData());
            } else {
                wipePending();
                showStatus("أُلغي الحفظ. لم يُكتب أي ملف على جهازك.");
            }
            return;
        }

        if (requestCode != GoogleDriveAuth.REQUEST_DRIVE_AUTH) {
            return;
        }

        GoogleDriveAuth.Callback callback = pendingCallback;

        if (callback == null) {
            setBusy(false);
            showStatus("انتهت جلسة التفويض؛ حاول مرة أخرى.");
            return;
        }

        googleAuth.handleActivityResult(
                requestCode, resultCode, data, callback);
    }

    // ───────────── أدوات مساعدة ─────────────

    private void setBusy(boolean busy) {
        runOnUiThread(() -> {
            if (backupButton != null) {
                backupButton.setEnabled(!busy);
            }

            if (listButton != null) {
                listButton.setEnabled(!busy);
            }
        });
    }

    private void showStatus(String message) {
        runOnUiThread(() -> {
            if (status != null) {
                status.setText(message);
            }
        });
    }

    private static String formatSize(long bytes) {
        if (bytes < 1024L) {
            return bytes + " B";
        }

        if (bytes < 1024L * 1024L) {
            return String.format(
                    Locale.US, "%.1f KB", bytes / 1024.0);
        }

        if (bytes < 1024L * 1024L * 1024L) {
            return String.format(
                    Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0));
        }

        return String.format(
                Locale.US, "%.2f GB",
                bytes / (1024.0 * 1024.0 * 1024.0));
    }

    private static String safeMessage(Throwable error) {
        String message = error == null ? null : error.getMessage();

        if (message == null || message.trim().isEmpty()) {
            return "خطأ غير معروف";
        }

        return message;
    }

    @Override
    protected void onDestroy() {
        wipePending();
        executor.shutdown();
        super.onDestroy();
    }
                 }

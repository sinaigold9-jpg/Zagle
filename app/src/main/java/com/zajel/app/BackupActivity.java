package com.zajel.app;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.zajel.app.data.DriveAppDataRepository;
import com.zajel.app.data.GoogleDriveAuth;
import com.zajel.app.data.SupabaseBackupExporter;

import org.json.JSONArray;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;

public final class BackupActivity extends Activity {

    private static final String KEY_ALIAS =
            "zajel_drive_backup_aes_v1";

    private static final int MAX_BACKUP_BYTES =
            100 * 1024 * 1024;

    private TextView status;
    private Button backupButton;
    private Button inspectButton;

    private GoogleDriveAuth googleAuth;
    private GoogleDriveAuth.Callback pendingCallback;

    private final DriveAppDataRepository drive =
            new DriveAppDataRepository();

    private final ExecutorService executor =
            Executors.newSingleThreadExecutor();

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);

        googleAuth = new GoogleDriveAuth(this);
        render();
    }

    private void render() {
        ScrollView scroll = new ScrollView(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(32, 40, 32, 32);

        TextView title = new TextView(this);
        title.setText("النسخ الاحتياطي في Google Drive");
        title.setTextSize(24);
        root.addView(title);

        TextView info = new TextView(this);
        info.setText(
                "يتم تصدير المحادثات والرسائل المتاحة لحسابك " +
                "من Supabase، ثم تشفير البيانات قبل رفعها إلى " +
                "مجلد التطبيق الخاص في Google Drive.\n\n" +
                "المرفقات تشمل بياناتها الوصفية فقط، وليس محتوى " +
                "الصور والفيديو والملفات الفعلي."
        );
        info.setPadding(0, 16, 0, 16);
        root.addView(info);

        backupButton = new Button(this);
        backupButton.setText("إنشاء ورفع نسخة مشفّرة");
        root.addView(backupButton);

        inspectButton = new Button(this);
        inspectButton.setText("فحص أحدث نسخة على Drive");
        root.addView(inspectButton);

        status = new TextView(this);
        status.setText("جاهز");
        status.setPadding(0, 24, 0, 0);
        root.addView(status);

        backupButton.setOnClickListener(
                v -> requestGoogleAuthorization(true)
        );

        inspectButton.setOnClickListener(
                v -> requestGoogleAuthorization(false)
        );

        scroll.addView(root);
        setContentView(scroll);
    }

    private void requestGoogleAuthorization(boolean createBackup) {
        setBusy(true);
        showStatus("جارٍ طلب إذن الوصول من Google...");

        pendingCallback = new GoogleDriveAuth.Callback() {
            @Override
            public void onAuthorized(String accessToken) {
                executor.execute(() -> {
                    try {
                        if (createBackup) {
                            uploadBackup(accessToken);
                        } else {
                            inspectLatestBackup(accessToken);
                        }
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

    private void uploadBackup(String accessToken) throws Exception {
        showStatus("جارٍ جلب المحادثات والرسائل من Supabase...");

        SupabaseBackupExporter exporter =
                new SupabaseBackupExporter(getApplicationContext());

        JSONObject backup = exporter.exportCurrentUser();

        byte[] plaintext = backup.toString().getBytes(
                StandardCharsets.UTF_8
        );

        if (plaintext.length == 0 || plaintext.length > MAX_BACKUP_BYTES) {
            throw new IllegalStateException(
                    "حجم النسخة فارغ أو يتجاوز حد 100 ميجابايت."
            );
        }

        showStatus("تم تجهيز البيانات. جارٍ التشفير والرفع...");

        SecretKey key = getOrCreateEncryptionKey();

        String fileId = drive.uploadEncryptedBackup(
                plaintext,
                accessToken,
                key
        );

        showStatus(
                "اكتمل رفع النسخة المشفّرة.\n\n" +
                "عدد المحادثات: " +
                backup.optInt("conversations_count", 0) + "\n" +
                "عدد الرسائل: " +
                backup.optInt("messages_count", 0) + "\n" +
                "حجم البيانات قبل التشفير: " +
                plaintext.length + " بايت\n" +
                "معرّف النسخة: " + fileId + "\n\n" +
                "المرفقات لم تُضمّن كملفات فعلية. " +
                "لم يتم اختبار الاستعادة الكاملة بعد."
        );
    }

    private void inspectLatestBackup(String accessToken)
            throws Exception {

        showStatus("جارٍ البحث عن النسخ الاحتياطية...");

        JSONArray backups = drive.listBackups(accessToken);

        if (backups.length() == 0) {
            showStatus("لا توجد نسخ احتياطية في مجلد التطبيق.");
            return;
        }

        JSONObject newest = backups.getJSONObject(0);
        String fileId = newest.optString("id", "");
        String name = newest.optString("name", "نسخة احتياطية");

        if (fileId.isEmpty()) {
            throw new IllegalStateException(
                    "تعذر تحديد معرّف النسخة."
            );
        }

        showStatus("جارٍ تنزيل أحدث نسخة وفك تشفيرها...");

        SecretKey key = getOrCreateEncryptionKey();

        byte[] plaintext = drive.downloadAndDecryptBackup(
                fileId,
                accessToken,
                key
        );

        if (plaintext.length == 0 || plaintext.length > MAX_BACKUP_BYTES) {
            throw new IllegalStateException(
                    "حجم النسخة غير صالح أو يتجاوز الحد الآمن."
            );
        }

        JSONObject manifest = new JSONObject(
                new String(plaintext, StandardCharsets.UTF_8)
        );

        String format = manifest.optString("format", "");

        if (!"zajel-supabase-backup-v1".equals(format)) {
            throw new IllegalStateException(
                    "النسخة مفكوكة التشفير، لكن صيغتها غير مدعومة. " +
                    "قد تكون نسخة قديمة."
            );
        }

        showStatus(
                "تم تنزيل النسخة وفك تشفيرها والتحقق من محتواها.\n\n" +
                "اسم الملف: " + name + "\n" +
                "عدد المحادثات: " +
                manifest.optInt("conversations_count", 0) + "\n" +
                "عدد الرسائل: " +
                manifest.optInt("messages_count", 0) + "\n" +
                "تاريخ الإنشاء: " +
                manifest.optLong("created_at", 0) + "\n\n" +
                "هذا فحص للنسخة فقط؛ لم تتم استعادة البيانات " +
                "إلى قاعدة بيانات التطبيق."
        );
    }

    private SecretKey getOrCreateEncryptionKey() throws Exception {
        KeyStore keyStore = KeyStore.getInstance("AndroidKeyStore");
        keyStore.load(null);

        if (keyStore.containsAlias(KEY_ALIAS)) {
            java.security.Key existing =
                    keyStore.getKey(KEY_ALIAS, null);

            if (existing instanceof SecretKey) {
                return (SecretKey) existing;
            }

            throw new IllegalStateException(
                    "مفتاح التشفير المحفوظ غير صالح."
            );
        }

        KeyGenerator generator = KeyGenerator.getInstance(
                KeyProperties.KEY_ALGORITHM_AES,
                "AndroidKeyStore"
        );

        generator.init(
                new KeyGenParameterSpec.Builder(
                        KEY_ALIAS,
                        KeyProperties.PURPOSE_ENCRYPT |
                                KeyProperties.PURPOSE_DECRYPT
                )
                        .setKeySize(256)
                        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(
                                KeyProperties.ENCRYPTION_PADDING_NONE
                        )
                        .setRandomizedEncryptionRequired(true)
                        .build()
        );

        return generator.generateKey();
    }

    @Override
    protected void onActivityResult(
            int requestCode,
            int resultCode,
            Intent data
    ) {
        super.onActivityResult(requestCode, resultCode, data);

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
                requestCode,
                resultCode,
                data,
                callback
        );
    }

    private void setBusy(boolean busy) {
        runOnUiThread(() -> {
            if (backupButton != null) {
                backupButton.setEnabled(!busy);
            }
            if (inspectButton != null) {
                inspectButton.setEnabled(!busy);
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

    private static String safeMessage(Throwable error) {
        String message = error == null ? null : error.getMessage();

        if (message == null || message.trim().isEmpty()) {
            return "خطأ غير معروف";
        }

        return message;
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        executor.shutdown();
    }
                    }
            

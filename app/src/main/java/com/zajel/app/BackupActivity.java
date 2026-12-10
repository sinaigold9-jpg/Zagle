package com.zajel.app;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.core.content.FileProvider;

import com.zajel.app.data.DriveAppDataRepository;
import com.zajel.app.data.GoogleDriveAuth;
import com.zajel.app.data.LocalBackupRepository;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.nio.file.Files;
import java.security.KeyStore;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;

public final class BackupActivity extends Activity {

    private CheckBox includeMessages;
    private CheckBox includeMedia;
    private CheckBox includeFiles;

    private TextView status;
    private Button backupButton;
    private Button inspectButton;

    private GoogleDriveAuth googleAuth;
    private GoogleDriveAuth.Callback pendingCallback;

    private final DriveAppDataRepository drive =
            new DriveAppDataRepository();

    private final ExecutorService executor =
            Executors.newSingleThreadExecutor();

    private static final String KEY_ALIAS =
            "zajel_drive_backup_aes_v1";

    private static final int MAX_BACKUP_BYTES =
            100 * 1024 * 1024;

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
                "تُشفّر النسخة قبل رفعها إلى مجلد التطبيق الخاص " +
                "في حساب Google الذي تمنحه الإذن. " +
                "يتطلب الاتصال إعداد Google Cloud وDrive API."
        );
        info.setPadding(0, 16, 0, 16);
        root.addView(info);

        includeMessages = makeCheckBox(
                "بيانات الرسائل المتاحة محليًا", true
        );
        includeMedia = makeCheckBox(
                "بيانات الوسائط المتاحة محليًا", false
        );
        includeFiles = makeCheckBox(
                "بيانات الملفات المتاحة محليًا", true
        );

        root.addView(includeMessages);
        root.addView(includeMedia);
        root.addView(includeFiles);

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

    private CheckBox makeCheckBox(
            String text,
            boolean checked
    ) {
        CheckBox box = new CheckBox(this);
        box.setText(text);
        box.setChecked(checked);
        return box;
    }

    private void requestGoogleAuthorization(
            boolean createBackup
    ) {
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
                        showStatus(
                                "تعذرت العملية: " + safeMessage(e)
                        );
                    } finally {
                        runOnUiThread(() -> setBusy(false));
                    }
                });
            }

            @Override
            public void onError(String message) {
                showStatus(message);
                setBusy(false);
            }
        };

        googleAuth.authorize(pendingCallback);
    }

    private void uploadBackup(String accessToken)
            throws Exception {

        showStatus("جارٍ تجهيز بيانات النسخة...");

        LocalBackupRepository local =
                new LocalBackupRepository(this);

        File temp = File.createTempFile(
                "zajel-backup-", ".json", getCacheDir()
        );

        try {
            Uri tempUri = FileProvider.getUriForFile(
                    this,
                    getPackageName() + ".fileprovider",
                    temp
            );

            local.exportTo(
                    tempUri,
                    includeMessages.isChecked(),
                    includeMedia.isChecked(),
                    includeFiles.isChecked()
            );

            byte[] plaintext = Files.readAllBytes(temp.toPath());

            if (plaintext.length == 0
                    || plaintext.length > MAX_BACKUP_BYTES) {
                throw new IllegalStateException(
                        "حجم النسخة فارغ أو يتجاوز حد 100 ميجابايت"
                );
            }

            JSONObject manifest = new JSONObject(
                    new String(
                            plaintext,
                            java.nio.charset.StandardCharsets.UTF_8
                    )
            );

            if (!"zajel-backup-v1".equals(
                    manifest.optString("format")
            )) {
                throw new IllegalStateException(
                        "صيغة النسخة المحلية غير معروفة"
                );
            }

            showStatus("جارٍ تشفير النسخة ورفعها...");

            SecretKey key = getOrCreateEncryptionKey();

            String fileId = drive.uploadEncryptedBackup(
                    plaintext,
                    accessToken,
                    key
            );

            showStatus(
                    "تم رفع النسخة المشفّرة بنجاح.\n" +
                    "معرّف النسخة: " + fileId + "\n\n" +
                    "تنبيه: محتوى المصدر الحالي يتضمن بيانات وصفية " +
                    "محلية، وليس بالضرورة كل الرسائل والوسائط الفعلية."
            );

        } finally {
            // Delete the unencrypted temporary export.
            // Ignore deletion failure; do not report false success.
            //noinspection ResultOfMethodCallIgnored
            temp.delete();
        }
    }

    private void inspectLatestBackup(String accessToken)
            throws Exception {

        showStatus("جارٍ البحث عن النسخ على Google Drive...");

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
                    "تعذر تحديد معرّف النسخة"
            );
        }

        showStatus("جارٍ تنزيل النسخة وفك التشفير...");

        SecretKey key = getOrCreateEncryptionKey();

        byte[] plaintext = drive.downloadAndDecryptBackup(
                fileId,
                accessToken,
                key
        );

        JSONObject manifest = new JSONObject(
                new String(
                        plaintext,
                        java.nio.charset.StandardCharsets.UTF_8
                )
        );

        if (!"zajel-backup-v1".equals(
                manifest.optString("format")
        )) {
            throw new IllegalStateException(
                    "تم فك التشفير، لكن صيغة النسخة غير مدعومة"
            );
        }

        showStatus(
                "تم تنزيل أحدث نسخة وفك تشفيرها وفحص صيغة JSON.\n" +
                "الاسم: " + name + "\n" +
                "تاريخ الإنشاء: " +
                manifest.optLong("created_at", 0) + "\n\n" +
                "هذا فحص فقط؛ لم يتم استبدال بيانات التطبيق " +
                "أو استعادة المحادثات."
        );
    }

    /**
     * Creates an AES-256 key in Android Keystore.
     *
     * The key is not exported from Keystore. It normally will not
     * be available after uninstalling the app or on a new device.
     */
    private SecretKey getOrCreateEncryptionKey()
            throws Exception {

        KeyStore keyStore = KeyStore.getInstance("AndroidKeyStore");
        keyStore.load(null);

        if (keyStore.containsAlias(KEY_ALIAS)) {
            java.security.Key existing =
                    keyStore.getKey(KEY_ALIAS, null);

            if (existing instanceof SecretKey) {
                return (SecretKey) existing;
            }

            throw new IllegalStateException(
                    "مفتاح التشفير المحفوظ غير صالح"
            );
        }

        KeyGenerator generator = KeyGenerator.getInstance(
                KeyProperties.KEY_ALGORITHM_AES,
                "AndroidKeyStore"
        );

        generator.init(
                new KeyGenParameterSpec.Builder(
                        KEY_ALIAS,
                        KeyProperties.PURPOSE_ENCRYPT
                                | KeyProperties.PURPOSE_DECRYPT
                )
                        .setKeySize(256)
                        .setBlockModes(
                                KeyProperties.BLOCK_MODE_GCM
                        )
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
            

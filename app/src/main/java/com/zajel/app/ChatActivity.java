package com.zajel.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.zajel.app.core.AppContainer;
import com.zajel.app.core.NetworkStatus;
import com.zajel.app.data.ChatRepository;
import com.zajel.app.domain.Attachment;
import com.zajel.app.domain.Message;
import com.zajel.app.domain.UserSession;

import java.util.List;
import java.util.Locale;

public final class ChatActivity extends Activity {

    public static final String EXTRA_CONVERSATION_ID =
            "com.zajel.app.CONVERSATION_ID";

    public static final String EXTRA_CONVERSATION_TITLE =
            "com.zajel.app.CONVERSATION_TITLE";

    private static final int REQUEST_ATTACHMENT = 7401;

    private AppContainer container;
    private String conversationId;
    private String conversationTitle;
    private String currentUserId;

    private LinearLayout messagesContainer;
    private ScrollView messagesScroll;
    private EditText messageInput;
    private TextView statusText;
    private Button sendButton;
    private Button attachmentButton;

    private int ink;
    private int muted;
    private int accent;
    private int background;
    private int surface;
    private int card;
    private int divider;
    private int inputColor;
    private int accentText;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);

        loadColors();

        container = ((ZajelApplication) getApplication())
                .container();

        UserSession session = container.auth.current();

        if (session == null) {
            startActivity(new Intent(this, AuthActivity.class));
            finish();
            return;
        }

        currentUserId = session.userId;

        conversationId = getIntent().getStringExtra(
                EXTRA_CONVERSATION_ID);

        conversationTitle = getIntent().getStringExtra(
                EXTRA_CONVERSATION_TITLE);

        if (conversationId == null
                || conversationId.trim().isEmpty()) {
            showError("معرّف المحادثة غير صالح.");
            finish();
            return;
        }

        if (conversationTitle == null
                || conversationTitle.trim().isEmpty()) {
            conversationTitle = "المحادثة";
        }

        buildScreen();
        loadMessages();
    }

    private void loadColors() {
        ink = getColor(R.color.zajel_ink);
        muted = getColor(R.color.zajel_muted);
        accent = getColor(R.color.zajel_accent);
        background = getColor(R.color.zajel_background);
        surface = getColor(R.color.zajel_surface);
        card = getColor(R.color.zajel_card);
        divider = getColor(R.color.zajel_divider);
        inputColor = getColor(R.color.zajel_input);
        accentText = getColor(R.color.zajel_accent_text);
    }

    private boolean isOnline() {
        return NetworkStatus.isOnline(this);
    }

    private void buildScreen() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(background);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        // رأس المحادثة
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(12), dp(10), dp(12), dp(10));
        header.setBackgroundColor(surface);

        TextView back = text("رجوع", 14, accent, true);
        back.setGravity(Gravity.CENTER);

        header.addView(
                back,
                new LinearLayout.LayoutParams(dp(58), dp(44)));

        back.setOnClickListener(v -> finish());

        LinearLayout titleBox = new LinearLayout(this);
        titleBox.setOrientation(LinearLayout.VERTICAL);
        titleBox.setPadding(dp(8), 0, dp(8), 0);

        TextView title = text(
                conversationTitle, 18, ink, true);
        titleBox.addView(title);

        TextView subtitle = text(
                "المحادثة والرسائل", 12, muted, false);
        subtitle.setPadding(0, dp(3), 0, 0);
        titleBox.addView(subtitle);

        header.addView(
                titleBox,
                new LinearLayout.LayoutParams(0, -2, 1));

        TextView refresh = text("تحديث", 13, accent, true);
        refresh.setGravity(Gravity.CENTER);

        header.addView(
                refresh,
                new LinearLayout.LayoutParams(dp(58), dp(44)));

        refresh.setOnClickListener(v -> loadMessages());

        root.addView(header);

        View line = new View(this);
        line.setBackgroundColor(divider);

        root.addView(
                line,
                new LinearLayout.LayoutParams(-1, dp(1)));

        // قائمة الرسائل
        messagesScroll = new ScrollView(this);
        messagesScroll.setFillViewport(true);
        messagesScroll.setClipToPadding(false);
        messagesScroll.setVerticalScrollBarEnabled(true);

        messagesContainer = new LinearLayout(this);
        messagesContainer.setOrientation(LinearLayout.VERTICAL);
        messagesContainer.setPadding(
                dp(12), dp(12), dp(12), dp(16));
        messagesContainer.setLayoutDirection(
                View.LAYOUT_DIRECTION_RTL);

        messagesScroll.addView(messagesContainer);

        root.addView(
                messagesScroll,
                new LinearLayout.LayoutParams(-1, 0, 1));

        statusText = text(
                "جارٍ تحميل الرسائل...", 13, muted, false);
        statusText.setGravity(Gravity.CENTER);
        statusText.setPadding(dp(12), dp(5), dp(12), dp(5));
        root.addView(statusText);

        // شريط كتابة الرسائل
        LinearLayout composer = new LinearLayout(this);
        composer.setOrientation(LinearLayout.HORIZONTAL);
        composer.setGravity(Gravity.CENTER_VERTICAL);
        composer.setPadding(
                dp(10), dp(9), dp(10), dp(9));
        composer.setBackgroundColor(surface);

        messageInput = new EditText(this);
        messageInput.setSingleLine(false);
        messageInput.setMinLines(1);
        messageInput.setMaxLines(4);
        messageInput.setTextSize(15);
        messageInput.setTextColor(ink);
        messageInput.setHintTextColor(muted);
        messageInput.setHint("اكتب رسالتك...");
        messageInput.setPadding(
                dp(14), dp(8), dp(14), dp(8));
        messageInput.setBackground(
                rounded(inputColor, dp(20)));
        messageInput.setLayoutDirection(
                View.LAYOUT_DIRECTION_RTL);

        composer.addView(
                messageInput,
                new LinearLayout.LayoutParams(0, -2, 1));

        attachmentButton = new Button(this);
        attachmentButton.setText("📎");
        attachmentButton.setTextSize(16);
        attachmentButton.setAllCaps(false);
        attachmentButton.setContentDescription("إرفاق ملف");
        attachmentButton.setTextColor(accent);
        attachmentButton.setBackground(
                rounded(inputColor, dp(16)));

        LinearLayout.LayoutParams attachmentParams =
                new LinearLayout.LayoutParams(dp(48), dp(46));
        attachmentParams.setMargins(dp(6), 0, 0, 0);

        composer.addView(attachmentButton, attachmentParams);
        attachmentButton.setOnClickListener(
                v -> chooseAttachment());

        sendButton = new Button(this);
        sendButton.setText("إرسال");
        sendButton.setTextColor(accentText);
        sendButton.setTextSize(13);
        sendButton.setAllCaps(false);
        sendButton.setBackground(rounded(accent, dp(18)));

        LinearLayout.LayoutParams sendParams =
                new LinearLayout.LayoutParams(dp(76), dp(46));
        sendParams.setMargins(dp(6), 0, 0, 0);

        composer.addView(sendButton, sendParams);
        sendButton.setOnClickListener(v -> sendMessage());

        root.addView(composer);

        setContentView(root);
            }
    
    private void loadMessages() {
        if (isFinishing() || messagesContainer == null) {
            return;
        }

        statusText.setText("جارٍ تحميل الرسائل...");

        container.chats.messages(
                conversationId,
                new ChatRepository.Callback<List<Message>>() {

                    @Override
                    public void success(List<Message> rows) {
                        runOnUiThread(() -> {
                            if (isFinishing()
                                    || messagesContainer == null) {
                                return;
                            }

                            boolean online = isOnline();

                            messagesContainer.removeAllViews();

                            if (rows == null || rows.isEmpty()) {
                                statusText.setText(online
                                        ? "لا توجد رسائل بعد. ابدأ المحادثة."
                                        : "لا يوجد اتصال بالإنترنت، ولا توجد رسائل محفوظة.");
                                return;
                            }

                            statusText.setText(online
                                    ? "عدد الرسائل: " + rows.size()
                                    : "وضع عدم الاتصال • رسائل محفوظة: "
                                            + rows.size());

                            for (Message message : rows) {
                                if (message != null) {
                                    addMessage(message);
                                }
                            }

                            messagesScroll.post(() ->
                                    messagesScroll.fullScroll(
                                            View.FOCUS_DOWN));
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> {
                            if (isFinishing()) {
                                return;
                            }

                            if (!isOnline()) {
                                // بدون إنترنت ولا نسخة محفوظة: شريط فقط، بلا نافذة خطأ.
                                statusText.setText(
                                        "لا يوجد اتصال بالإنترنت. "
                                        + "ستظهر الرسائل عند عودة الاتصال.");
                                return;
                            }

                            statusText.setText(
                                    "تعذر تحميل الرسائل.");

                            showError(
                                    "تعذر تحميل الرسائل من الخادم. "
                                    + "تحقق من الاتصال وصلاحيات قاعدة "
                                    + "البيانات، ثم اضغط تحديث.");
                        });
                    }
                });
    }

    private void addMessage(Message message) {
        boolean mine = currentUserId != null
                && currentUserId.equals(message.senderId);

        LinearLayout wrapper = new LinearLayout(this);
        wrapper.setOrientation(LinearLayout.VERTICAL);
        wrapper.setGravity(mine ? Gravity.END : Gravity.START);
        wrapper.setPadding(0, dp(4), 0, dp(4));

        LinearLayout bubble = new LinearLayout(this);
        bubble.setOrientation(LinearLayout.VERTICAL);
        bubble.setPadding(
                dp(12), dp(9), dp(12), dp(7));
        bubble.setBackground(
                rounded(mine ? accent : card, dp(16)));

        TextView sender = text(
                mine ? "أنت" : "الطرف الآخر",
                11,
                mine ? accentText : muted,
                true);

        bubble.addView(sender);

        String body = message.body == null
                ? "" : message.body.trim();

        Attachment attachment = message.attachment;

        if (attachment != null) {
            String attachmentName =
                    attachment.name == null
                            || attachment.name.trim().isEmpty()
                    ? "ملف مرفق" : attachment.name;

            TextView attachmentView = text(
                    "📎 " + attachmentName,
                    14,
                    mine ? accentText : ink,
                    true);

            attachmentView.setPadding(
                    0, dp(6), 0, dp(3));

            bubble.addView(attachmentView);

            if (attachment.sizeBytes > 0) {
                TextView size = text(
                        formatSize(attachment.sizeBytes),
                        11,
                        mine ? accentText : muted,
                        false);

                bubble.addView(size);
            }

        } else if (!body.isEmpty()) {
            TextView content = text(
                    body,
                    15,
                    mine ? accentText : ink,
                    false);

            content.setPadding(0, dp(5), 0, dp(2));
            content.setMaxWidth(
                    (int) (getResources()
                            .getDisplayMetrics().widthPixels * 0.72f));

            bubble.addView(content);

        } else {
            TextView empty = text(
                    "رسالة بدون محتوى نصي",
                    13,
                    mine ? accentText : muted,
                    false);

            bubble.addView(empty);
        }

        if (message.createdAt != null
                && !message.createdAt.trim().isEmpty()) {
            TextView time = text(
                    message.createdAt,
                    10,
                    mine ? accentText : muted,
                    false);

            time.setPadding(0, dp(5), 0, 0);
            bubble.addView(time);
        }

        LinearLayout.LayoutParams bubbleParams =
                new LinearLayout.LayoutParams(-2, -2);

        bubbleParams.setMargins(0, dp(2), 0, dp(2));
        bubble.setLayoutParams(bubbleParams);

        wrapper.addView(bubble);
        messagesContainer.addView(wrapper);
    }

    private void sendMessage() {
        String body = messageInput.getText()
                .toString().trim();

        if (body.isEmpty()) {
            messageInput.setError("اكتب رسالة أولًا");
            return;
        }

        if (!isOnline()) {
            // يبقى النص في الحقل ولا يضيع.
            statusText.setText(
                    "لا يوجد اتصال بالإنترنت. لم تُرسل الرسالة.");
            return;
        }

        setSending(true);
        statusText.setText("جارٍ إرسال الرسالة...");

        container.chats.sendText(
                conversationId,
                body,
                new ChatRepository.Callback<Message>() {

                    @Override
                    public void success(Message sent) {
                        runOnUiThread(() -> {
                            if (isFinishing()) {
                                return;
                            }

                            setSending(false);
                            messageInput.setText("");
                            hideKeyboard();
                            loadMessages();
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> {
                            if (isFinishing()) {
                                return;
                            }

                            setSending(false);
                            statusText.setText(
                                    "تعذر إرسال الرسالة.");

                            showError(
                                    "لم يتم إرسال الرسالة. "
                                    + "تحقق من الاتصال وصلاحيات "
                                    + "قاعدة البيانات ثم حاول مجددًا.");
                        });
                    }
                });
    }

    private void chooseAttachment() {
        if (!isOnline()) {
            statusText.setText(
                    "لا يوجد اتصال بالإنترنت. لا يمكن إرسال ملف الآن.");
            return;
        }

        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");

        try {
            startActivityForResult(
                    intent,
                    REQUEST_ATTACHMENT);
        } catch (Exception error) {
            showError("تعذر فتح نافذة اختيار الملفات على جهازك.");
        }
    }

    @Override
    protected void onActivityResult(
            int requestCode,
            int resultCode,
            Intent data) {

        super.onActivityResult(requestCode, resultCode, data);

        if (requestCode != REQUEST_ATTACHMENT
                || resultCode != RESULT_OK
                || data == null
                || data.getData() == null) {
            return;
        }

        Uri uri = data.getData();

        String displayName = getDisplayName(uri);
        String mimeType = getContentResolver().getType(uri);

        if (mimeType == null || mimeType.trim().isEmpty()) {
            mimeType = "application/octet-stream";
        }

        uploadAttachment(uri, displayName, mimeType);
    }

    private String getDisplayName(Uri uri) {
        Cursor cursor = null;

        try {
            cursor = getContentResolver().query(
                    uri,
                    new String[] { OpenableColumns.DISPLAY_NAME },
                    null,
                    null,
                    null);

            if (cursor != null && cursor.moveToFirst()) {
                int index = cursor.getColumnIndex(
                        OpenableColumns.DISPLAY_NAME);

                if (index >= 0) {
                    String name = cursor.getString(index);

                    if (name != null && !name.trim().isEmpty()) {
                        return name.trim();
                    }
                }
            }
        } catch (Exception ignored) {
            // نستخدم اسمًا بديلًا إذا تعذر قراءة اسم الملف.
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }

        String lastSegment = uri.getLastPathSegment();

        if (lastSegment != null && !lastSegment.trim().isEmpty()) {
            return lastSegment;
        }

        return "attachment";
    }

    private void uploadAttachment(
            Uri uri,
            String displayName,
            String mimeType) {

        if (uri == null) {
            showError("لم يتم اختيار ملف صالح.");
            return;
        }

        if (!isOnline()) {
            statusText.setText(
                    "لا يوجد اتصال بالإنترنت. لا يمكن إرسال ملف الآن.");
            return;
        }

        setSending(true);
        statusText.setText("جارٍ رفع الملف وإرساله...");

        container.chats.sendAttachment(
                conversationId,
                uri,
                displayName,
                mimeType,
                new ChatRepository.Callback<Message>() {

                    @Override
                    public void success(Message sent) {
                        runOnUiThread(() -> {
                            if (isFinishing()) {
                                return;
                            }

                            setSending(false);
                            statusText.setText(
                                    "تم إرسال الملف بنجاح.");

                            loadMessages();
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> {
                            if (isFinishing()) {
                                return;
                            }

                            setSending(false);
                            statusText.setText(
                                    "تعذر إرسال الملف.");

                            showError(describeUploadError(error));
                        });
                    }
                });
    }

    /**
     * يحوّل خطأ الرفع إلى سبب مفهوم بالعربية مع الرمز التقني،
     * حتى نعرف أي حلقة (Worker / Backblaze / Supabase) هي التي تفشل.
     */
    private String describeUploadError(Exception error) {
        String code = error == null || error.getMessage() == null
                ? "unknown_error"
                : error.getMessage();

        String reason;

        if (code.contains("media_upload_url_request_failed_401")) {
            reason = "انتهت جلسة الدخول. سجّل الخروج ثم الدخول مجددًا.";
        } else if (code.contains("media_upload_url_request_failed_503")) {
            reason = "خادم الملفات غير مهيّأ بعد "
                    + "(إعدادات Backblaze أو قاعدة D1 في Cloudflare).";
        } else if (code.contains("media_upload_url_request_failed_404")) {
            reason = "مسار الرفع غير موجود على الخادم. "
                    + "قد لا يكون Cloudflare Worker محدّثًا أو منشورًا.";
        } else if (code.contains("media_upload_url_request_failed_413")
                || code.contains("invalid_media_size")) {
            reason = "الملف فارغ أو أكبر من الحد المسموح (25 ميجابايت).";
        } else if (code.contains("media_upload_url_request_failed_415")
                || code.contains("media_upload_url_request_failed_400")) {
            reason = "نوع الملف غير مدعوم. المدعوم: صور وفيديو وصوت "
                    + "وPDF وTXT وZIP وملفات Office الحديثة.";
        } else if (code.contains("media_upload_url_request_failed_502")) {
            reason = "خدمة التحقق من الهوية لا تستجيب. حاول بعد قليل.";
        } else if (code.contains("backblaze_upload_failed_")) {
            reason = "رفض Backblaze استلام الملف "
                    + "(غالبًا التوقيع أو صلاحيات المفتاح أو اسم الـ Bucket).";
        } else if (code.contains("HTTP ")) {
            reason = "تم رفع الملف لكن فشل حفظ الرسالة في قاعدة البيانات.";
        } else if (error instanceof java.io.IOException) {
            reason = "مشكلة في الاتصال بالإنترنت أو بالخادم.";
        } else {
            reason = "حدث خطأ غير متوقع أثناء الرفع.";
        }

        return "لم يتم إرسال الملف.\n\n" + reason
                + "\n\nالرمز التقني:\n" + code;
    }

    private void setSending(boolean sending) {
        if (sendButton != null) {
            sendButton.setEnabled(!sending);
        }

        if (attachmentButton != null) {
            attachmentButton.setEnabled(!sending);
        }

        if (messageInput != null) {
            messageInput.setEnabled(!sending);
        }
    }

    private void hideKeyboard() {
        try {
            if (messageInput == null) {
                return;
            }

            InputMethodManager manager =
                    (InputMethodManager) getSystemService(
                            Context.INPUT_METHOD_SERVICE);

            if (manager != null) {
                manager.hideSoftInputFromWindow(
                        messageInput.getWindowToken(),
                        0);
            }
        } catch (Exception ignored) {
            // لا نوقف عمل المحادثة بسبب لوحة المفاتيح.
        }
    }

    private String formatSize(long bytes) {
        if (bytes < 1024) {
            return bytes + " بايت";
        }

        if (bytes < 1024L * 1024L) {
            return String.format(
                    Locale.US,
                    "%.1f KB",
                    bytes / 1024.0);
        }

        return String.format(
                Locale.US,
                "%.1f MB",
                bytes / (1024.0 * 1024.0));
    }

    private TextView text(
            String value,
            float size,
            int color,
            boolean bold) {

        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setTextDirection(
                View.TEXT_DIRECTION_FIRST_STRONG);

        if (bold) {
            view.setTypeface(
                    Typeface.DEFAULT,
                    Typeface.BOLD);
        }

        return view;
    }

    private GradientDrawable rounded(
            int color,
            int radius) {

        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(radius);
        return drawable;
    }

    private int dp(float value) {
        return (int) (value * getResources()
                .getDisplayMetrics().density + 0.5f);
    }

    private void showError(String message) {
        if (isFinishing()) {
            return;
        }

        new AlertDialog.Builder(this)
                .setTitle("زاجل")
                .setMessage(message)
                .setPositiveButton("حسنًا", null)
                .show();
    }
                                }

package com.zajel.app;

import android.Manifest;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.widget.PopupMenu;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.zajel.app.core.AppContainer;
import com.zajel.app.core.NetworkStatus;
import com.zajel.app.data.ChatRepository;
import com.zajel.app.data.GroupRepository;
import com.zajel.app.domain.GroupMember;
import com.zajel.app.domain.Message;
import com.zajel.app.domain.UserSession;
import com.zajel.app.ui.AttachmentBinder;
import com.zajel.app.ui.VoiceRecorder;

import java.io.File;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

public final class ChatActivity extends BaseActivity {

    public static final String EXTRA_CONVERSATION_ID =
            "com.zajel.app.CONVERSATION_ID";

    public static final String EXTRA_CONVERSATION_TITLE =
            "com.zajel.app.CONVERSATION_TITLE";

    private static final String EXTRA_GROUP_ID =
            "com.zajel.app.extra.GROUP_ID";

    private static final int REQUEST_ATTACHMENT = 7401;
    private static final int REQUEST_MICROPHONE = 7403;

    private final Handler handler = new Handler(Looper.getMainLooper());

    private AppContainer container;
    private AttachmentBinder attachments;
    private VoiceRecorder recorder;

    private String conversationId;
    private String conversationTitle;
    private String currentUserId;
    private String groupId;
    private String currentGroupRole = "member";
    private TextView groupMenuButton;
    private TextView groupManageButton;

    private LinearLayout messagesContainer;
    private ScrollView messagesScroll;
    private LinearLayout composer;
    private LinearLayout recordingBar;
    private EditText messageInput;
    private TextView statusText;
    private TextView recordingTime;
    private TextView attachButton;
    private TextView actionButton;

    private boolean sending;

    private int ink;
    private int muted;
    private int accent;
    private int background;
    private int surface;
    private int card;
    private int divider;
    private int inputColor;
    private int accentText;

    private final Runnable recordingTicker = new Runnable() {
        @Override
        public void run() {
            if (recorder == null || !recorder.isRecording()) {
                return;
            }

            long seconds = recorder.elapsedMillis() / 1000;

            recordingTime.setText(String.format(
                    Locale.US, "●  جارٍ التسجيل  %d:%02d",
                    seconds / 60, seconds % 60));

            handler.postDelayed(this, 500);
        }
    };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);

        loadColors();
        container = ((ZajelApplication) getApplication()).container();

        UserSession session = container.auth.current();

        if (session == null) {
            startActivity(new Intent(this, AuthActivity.class));
            finish();
            return;
        }

        currentUserId = session.userId;
        conversationId = getIntent().getStringExtra(EXTRA_CONVERSATION_ID);
        conversationTitle =
                getIntent().getStringExtra(EXTRA_CONVERSATION_TITLE);
        groupId = getIntent().getStringExtra(EXTRA_GROUP_ID);

        if (conversationId == null || conversationId.trim().isEmpty()) {
            Toast.makeText(this, "معرّف المحادثة غير صالح.",
                    Toast.LENGTH_LONG).show();
            finish();
            return;
        }

        if (conversationTitle == null
                || conversationTitle.trim().isEmpty()) {
            conversationTitle = "المحادثة";
        }

        attachments = new AttachmentBinder(this, container.chats);
        recorder = new VoiceRecorder(this, () -> finishRecording());

        buildScreen();
        loadMessages();

        if (isGroupChat()) {
            loadCurrentGroupRole();
        }
    }

    @Override
    protected void onStop() {
        super.onStop();

        if (recorder != null && recorder.isRecording()) {
            cancelRecording();
        }

        if (attachments != null) {
            attachments.stopAudio();
        }
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);

        if (attachments != null) {
            attachments.release();
        }

        super.onDestroy();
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

    // ───────────── الواجهة ─────────────

    private void buildScreen() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(background);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        root.addView(buildHeader());

        View line = new View(this);
        line.setBackgroundColor(divider);
        root.addView(line, new LinearLayout.LayoutParams(-1, dp(1)));

        messagesScroll = new ScrollView(this);
        messagesScroll.setFillViewport(true);

        messagesContainer = new LinearLayout(this);
        messagesContainer.setOrientation(LinearLayout.VERTICAL);
        messagesContainer.setPadding(dp(12), dp(12), dp(12), dp(12));
        messagesScroll.addView(messagesContainer);

        messagesScroll.addOnLayoutChangeListener(
                (v, left, top, right, bottom,
                 oldLeft, oldTop, oldRight, oldBottom) -> {
                    if (bottom < oldBottom) {
                        scrollToBottom();
                    }
                });

        root.addView(messagesScroll,
                new LinearLayout.LayoutParams(-1, 0, 1));

        statusText = text("", 13, muted, false);
        statusText.setGravity(Gravity.CENTER);
        statusText.setPadding(dp(12), dp(4), dp(12), dp(4));
        root.addView(statusText);

        composer = buildComposer();
        root.addView(composer);

        recordingBar = buildRecordingBar();
        recordingBar.setVisibility(View.GONE);
        root.addView(recordingBar);

        setContentView(root);
    }

    private LinearLayout buildHeader() {
        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(8), dp(8), dp(8), dp(8));
        header.setBackgroundColor(surface);

        TextView back = icon("›", "رجوع");
        back.setTextSize(30);
        back.setTextColor(ink);
        back.setOnClickListener(v -> finish());
        header.addView(back, square(40));

        TextView title = text(conversationTitle, 18, ink, true);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setPadding(dp(8), 0, dp(8), 0);
        header.addView(title, new LinearLayout.LayoutParams(0, -2, 1));

        TextView videoCall = icon("🎥", "مكالمة فيديو");
        videoCall.setOnClickListener(v -> showCallNotice("مكالمة الفيديو"));
        header.addView(videoCall, square(44));

        TextView voiceCall = icon("📞", "مكالمة صوتية");
        voiceCall.setOnClickListener(v -> showCallNotice("المكالمة الصوتية"));
        header.addView(voiceCall, square(44));

        if (isGroupChat()) {
            groupManageButton = text("إدارة", 13, accent, true);
            groupManageButton.setGravity(Gravity.CENTER);
            groupManageButton.setVisibility(View.GONE);
            groupManageButton.setOnClickListener(
                    v -> showGroupManagementMenu());
            header.addView(groupManageButton, square(48));

            groupMenuButton = icon("⋮", "خيارات المجموعة");
            groupMenuButton.setOnClickListener(
                    v -> showGroupMemberMenu());
            header.addView(groupMenuButton, square(36));
        }

        TextView refresh = icon("⟳", "تحديث");
        refresh.setTextColor(accent);
        refresh.setOnClickListener(v -> loadMessages());
        header.addView(refresh, square(40));

        return header;
    }

    private boolean isGroupChat() {
        return groupId != null && !groupId.trim().isEmpty();
    }

    private boolean isGroupManager() {
        String role = currentGroupRole == null
                ? "" : currentGroupRole.trim().toLowerCase(Locale.ROOT);

        return "owner".equals(role)
                || "مالك".equals(role)
                || "admin".equals(role)
                || "administrator".equals(role)
                || "moderator".equals(role)
                || "مشرف".equals(role);
    }

    private void loadCurrentGroupRole() {
        container.groups.members(
                groupId,
                new GroupRepository.Callback<List<GroupMember>>() {
                    @Override
                    public void success(List<GroupMember> members) {
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            currentGroupRole = "member";

                            if (members != null) {
                                for (GroupMember member : members) {
                                    if (member != null
                                            && currentUserId != null
                                            && currentUserId.equals(
                                                    member.userId)) {
                                        currentGroupRole =
                                                member.role == null
                                                        ? "member"
                                                        : member.role;
                                        break;
                                    }
                                }
                            }

                            if (groupManageButton != null) {
                                groupManageButton.setVisibility(
                                        isGroupManager()
                                                ? View.VISIBLE
                                                : View.GONE);
                            }
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> {
                            currentGroupRole = "member";

                            if (groupManageButton != null) {
                                groupManageButton.setVisibility(View.GONE);
                            }
                        });
                    }
                });
    }

    private void showGroupMemberMenu() {
        if (!isGroupChat()) {
            return;
        }

        PopupMenu menu = new PopupMenu(this, groupMenuButton);

        boolean mutedNow = getPreferences(Context.MODE_PRIVATE)
                .getBoolean("group_muted_" + groupId, false);

        menu.getMenu().add(mutedNow ? "إلغاء الكتم" : "كتم")
                .setOnMenuItemClickListener(item -> {
                    getPreferences(Context.MODE_PRIVATE).edit()
                            .putBoolean(
                                    "group_muted_" + groupId, !mutedNow)
                            .apply();

                    Toast.makeText(
                            this,
                            !mutedNow
                                    ? "تم كتم المجموعة على هذا الجهاز"
                                    : "تم إلغاء كتم المجموعة على هذا الجهاز",
                            Toast.LENGTH_SHORT).show();

                    return true;
                });

        menu.getMenu().add("أعضاء المجموعة")
                .setOnMenuItemClickListener(item -> {
                    showGroupMembers();
                    return true;
                });

        menu.show();
    }

    private void showGroupManagementMenu() {
        if (!isGroupManager()) {
            Toast.makeText(this, "ليس لديك صلاحية إدارة المجموعة",
                    Toast.LENGTH_SHORT).show();
            return;
        }

        PopupMenu menu = new PopupMenu(this, groupManageButton);

        menu.getMenu().add("أعضاء المجموعة")
                .setOnMenuItemClickListener(item -> {
                    showGroupMembers();
                    return true;
                });
                menu.getMenu().add("طلبات الانضمام")
                .setOnMenuItemClickListener(item -> {
                    showJoinRequests();
                    return true;
                });

        menu.show();
    }

    private void showGroupMembers() {
        container.groups.members(
                groupId,
                new GroupRepository.Callback<List<GroupMember>>() {
                    @Override
                    public void success(List<GroupMember> members) {
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            StringBuilder details = new StringBuilder();

                            if (members != null) {
                                for (GroupMember member : members) {
                                    if (member != null) {
                                        details.append(
                                                member.userId == null
                                                        ? "عضو"
                                                        : member.userId);
                                        details.append(" — ");
                                        details.append(
                                                member.role == null
                                                        ? "member"
                                                        : member.role);
                                        details.append("\n");
                                    }
                                }
                            }

                            if (details.length() == 0) {
                                details.append("لا يوجد أعضاء لعرضهم.");
                            }

                            new AlertDialog.Builder(ChatActivity.this)
                                    .setTitle("أعضاء المجموعة")
                                    .setMessage(details.toString().trim())
                                    .setPositiveButton("إغلاق", null)
                                    .show();
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> showError(
                                "تعذر تحميل أعضاء المجموعة."));
                    }
                });
    }

    private void showJoinRequests() {
        if (!isGroupManager()) {
            return;
        }

        container.groups.joinRequests(
                groupId,
                new GroupRepository.Callback<
                        List<GroupRepository.JoinRequest>>() {
                    @Override
                    public void success(
                            List<GroupRepository.JoinRequest> requests) {
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            if (requests == null || requests.isEmpty()) {
                                new AlertDialog.Builder(ChatActivity.this)
                                        .setTitle("طلبات الانضمام")
                                        .setMessage(
                                                "لا توجد طلبات انضمام معلّقة.")
                                        .setPositiveButton("حسنًا", null)
                                        .show();
                                return;
                            }

                            String[] labels = new String[requests.size()];

                            for (int i = 0; i < requests.size(); i++) {
                                GroupRepository.JoinRequest request =
                                        requests.get(i);

                                labels[i] = request == null
                                        || request.userId == null
                                        ? "طلب انضمام"
                                        : request.userId;
                            }

                            new AlertDialog.Builder(ChatActivity.this)
                                    .setTitle("طلبات الانضمام")
                                    .setItems(labels, (dialog, which) ->
                                            reviewJoinRequest(
                                                    requests.get(which)))
                                    .setNegativeButton("إغلاق", null)
                                    .show();
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> showError(
                                "تعذر تحميل طلبات الانضمام."));
                    }
                });
    }

    private void reviewJoinRequest(
            GroupRepository.JoinRequest request) {
        if (request == null || request.id == null
                || !isGroupManager()) {
            return;
        }

        new AlertDialog.Builder(this)
                .setTitle("مراجعة طلب الانضمام")
                .setMessage("هل تريد قبول هذا الطلب؟")
                .setPositiveButton("قبول", (dialog, which) ->
                        sendJoinRequestDecision(request.id, true))
                .setNegativeButton("رفض", (dialog, which) ->
                        sendJoinRequestDecision(request.id, false))
                .setNeutralButton("إلغاء", null)
                .show();
    }

    private void sendJoinRequestDecision(
            String requestId, boolean approve) {
        container.groups.reviewJoinRequest(
                requestId,
                approve,
                new GroupRepository.Callback<String>() {
                    @Override
                    public void success(String value) {
                        runOnUiThread(() -> {
                            if (!isFinishing() && !isDestroyed()) {
                                Toast.makeText(
                                        ChatActivity.this,
                                        approve
                                                ? "تم قبول الطلب"
                                                : "تم رفض الطلب",
                                        Toast.LENGTH_SHORT).show();
                            }
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> showError(
                                "تعذر تنفيذ القرار. تحقق من صلاحياتك واتصالك."));
                    }
                });
    }

    private LinearLayout buildComposer() {
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.BOTTOM);
        bar.setPadding(dp(8), dp(8), dp(8), dp(8));
        bar.setBackgroundColor(surface);

        messageInput = new EditText(this);
        messageInput.setMaxLines(4);
        messageInput.setMinHeight(dp(46));
        messageInput.setTextSize(15);
        messageInput.setTextColor(ink);
        messageInput.setHintTextColor(muted);
        messageInput.setHint("اكتب رسالتك...");
        messageInput.setPadding(dp(14), dp(8), dp(14), dp(8));
        messageInput.setBackground(rounded(inputColor, dp(22)));
        bar.addView(messageInput,
                new LinearLayout.LayoutParams(0, -2, 1));

        attachButton = icon("📎", "إرفاق ملف");
        attachButton.setBackground(rounded(inputColor, dp(23)));
        attachButton.setOnClickListener(v -> chooseAttachment());
        bar.addView(attachButton, spaced(46));

        actionButton = icon("🎤", "تسجيل رسالة صوتية");
        actionButton.setTextColor(accentText);
        actionButton.setBackground(rounded(accent, dp(23)));
        actionButton.setOnClickListener(v -> {
            if (hasText()) {
                sendMessage();
            } else {
                requestRecording();
            }
        });
        bar.addView(actionButton, spaced(46));

        messageInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(
                    CharSequence s, int start, int count, int after) { }

            @Override
            public void onTextChanged(
                    CharSequence s, int start, int before, int count) {
                boolean typing = hasText();
                actionButton.setText(typing ? "➤" : "🎤");
                actionButton.setScaleX(typing ? -1f : 1f);
                actionButton.setContentDescription(
                        typing ? "إرسال" : "تسجيل رسالة صوتية");
            }

            @Override
            public void afterTextChanged(Editable s) { }
        });

        return bar;
    }

    private LinearLayout buildRecordingBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(8), dp(8), dp(8), dp(8));
        bar.setBackgroundColor(surface);

        TextView cancel = icon("🗑", "إلغاء التسجيل");
        cancel.setOnClickListener(v -> cancelRecording());
        bar.addView(cancel, square(46));

        recordingTime = text("", 15, ink, true);
        recordingTime.setGravity(Gravity.CENTER);
        bar.addView(recordingTime,
                new LinearLayout.LayoutParams(0, -2, 1));

        TextView send = icon("➤", "إرسال التسجيل");
        send.setScaleX(-1f);
        send.setTextColor(accentText);
        send.setBackground(rounded(accent, dp(23)));
        send.setOnClickListener(v -> finishRecording());
        bar.addView(send, square(46));

        return bar;
    }

    // ───────────── عرض الرسائل ─────────────

    private void loadMessages() {
        if (isFinishing() || messagesContainer == null) {
            return;
        }

        if (messagesContainer.getChildCount() == 0) {
            showStatus("جارٍ تحميل الرسائل...");
        }

        container.chats.messages(
                conversationId,
                new ChatRepository.Callback<List<Message>>() {
                    @Override
                    public void success(List<Message> rows) {
                        runOnUiThread(() -> showMessages(rows));
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> showStatus(isOnline()
                                ? "تعذر تحميل الرسائل. اضغط ⟳ للمحاولة."
                                : "لا يوجد اتصال بالإنترنت."));
                    }
                });
    }

    private void showMessages(List<Message> rows) {
        if (isFinishing() || isDestroyed()) {
            return;
        }

        attachments.stopAudio();
        messagesContainer.removeAllViews();

        if (rows != null) {
            for (Message message : rows) {
                if (message != null) {
                    addMessage(message);
                }
            }
        }

        if (!isOnline()) {
            showStatus("وضع عدم الاتصال");
        } else if (rows == null || rows.isEmpty()) {
            showStatus("لا توجد رسائل بعد. ابدأ المحادثة.");
        } else {
            showStatus("");
        }

        scrollToBottom();
    }

    private void addMessage(Message message) {
        boolean mine = currentUserId != null
                && currentUserId.equals(message.senderId);

        int textColor = mine ? accentText : ink;

        LinearLayout wrapper = new LinearLayout(this);
        wrapper.setOrientation(LinearLayout.VERTICAL);
        wrapper.setGravity(mine ? Gravity.END : Gravity.START);
        wrapper.setPadding(0, dp(5), 0, dp(5));

        LinearLayout bubble = new LinearLayout(this);
        bubble.setOrientation(LinearLayout.VERTICAL);
        bubble.setPadding(dp(10), dp(8), dp(10), dp(8));
        bubble.setBackground(rounded(mine ? accent : card, dp(16)));

        if (message.attachment != null) {
            attachments.bind(bubble, message.attachment, textColor);
        } else {
            String body = message.body == null ? "" : message.body.trim();

            TextView content = text(
                    body.isEmpty() ? "رسالة بدون محتوى" : body,
                    16, textColor, false);
            content.setMaxWidth((int) (getResources()
                    .getDisplayMetrics().widthPixels * 0.72f));
            bubble.addView(content);
        }

        wrapper.addView(bubble, new LinearLayout.LayoutParams(-2, -2));

        String when = formatDate(message.createdAt);

        if (!when.isEmpty()) {
            TextView date = text(when, 10, muted, false);
            date.setSingleLine(true);
            date.setPadding(dp(8), dp(2), dp(8), dp(2));
            date.setBackground(rounded(inputColor, dp(8)));

            LinearLayout.LayoutParams params =
                    new LinearLayout.LayoutParams(-2, -2);
            params.topMargin = dp(2);
            wrapper.addView(date, params);
        }

        messagesContainer.addView(wrapper);
    }

    private String formatDate(String value) {
        try {
            ZonedDateTime time = OffsetDateTime.parse(value)
                    .atZoneSameInstant(ZoneId.systemDefault());

            Locale arabic = new Locale("ar");
            LocalDate day = time.toLocalDate();
            LocalDate today = LocalDate.now();

            String date = day.equals(today)
                    ? "اليوم"
                    : day.equals(today.minusDays(1))
                    ? "أمس"
                    : time.format(
                            DateTimeFormatter.ofPattern("d/M/yyyy", arabic));

            return date + "  •  " + time.format(
                    DateTimeFormatter.ofPattern("h:mm a", arabic));

        } catch (Exception error) {
            return "";
        }
                                     }
        // ───────────── الرسائل النصية ─────────────

    private void sendMessage() {
        String body = messageInput.getText().toString().trim();

        if (body.isEmpty() || sending) {
            return;
        }

        if (!isOnline()) {
            showStatus("لا يوجد اتصال بالإنترنت. لم تُرسل الرسالة.");
            return;
        }

        setSending(true);
        showStatus("جارٍ الإرسال...");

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

                            if (body.equals(messageInput.getText()
                                    .toString().trim())) {
                                messageInput.setText("");
                                hideKeyboard();
                            }

                            showStatus("");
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
                            showStatus("تعذر إرسال الرسالة.");
                            showError("لم يتم إرسال الرسالة. تحقق من "
                                    + "الاتصال ثم حاول مجددًا.");
                        });
                    }
                });
    }

    // ───────────── الرسائل الصوتية ─────────────

    private void requestRecording() {
        if (sending) {
            return;
        }

        if (!isOnline()) {
            showStatus("لا يوجد اتصال بالإنترنت. لا يمكن التسجيل الآن.");
            return;
        }

        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(
                    new String[] { Manifest.permission.RECORD_AUDIO },
                    REQUEST_MICROPHONE);
            return;
        }

        startRecording();
    }

    @Override
    public void onRequestPermissionsResult(
            int request, String[] permissions, int[] results) {

        super.onRequestPermissionsResult(request, permissions, results);

        if (request != REQUEST_MICROPHONE) {
            return;
        }

        if (results.length > 0
                && results[0] == PackageManager.PERMISSION_GRANTED) {
            startRecording();
        } else {
            showError("اسمح للتطبيق باستخدام الميكروفون من إعدادات "
                    + "الهاتف لتسجيل رسالة صوتية.");
        }
    }

    private void startRecording() {
        attachments.stopAudio();

        try {
            recorder.start();
        } catch (Exception error) {
            showError("تعذر بدء التسجيل. تأكد أن الميكروفون غير مستخدم.");
            return;
        }

        hideKeyboard();
        composer.setVisibility(View.GONE);
        recordingBar.setVisibility(View.VISIBLE);
        handler.post(recordingTicker);
    }

    private void cancelRecording() {
        recorder.cancel();
        closeRecordingBar();
    }

    private void finishRecording() {
        if (!recorder.isRecording()) {
            return;
        }

        File voice = recorder.stop();
        closeRecordingBar();

        if (voice == null) {
            showStatus("التسجيل قصير جدًا ولم يُرسل.");
            return;
        }

        upload(Uri.fromFile(voice), voice.getName(),
                VoiceRecorder.MIME_TYPE, voice);
    }

    private void closeRecordingBar() {
        handler.removeCallbacks(recordingTicker);
        recordingBar.setVisibility(View.GONE);
        composer.setVisibility(View.VISIBLE);
    }

    // ───────────── المرفقات ─────────────

    private void chooseAttachment() {
        if (!isOnline()) {
            showStatus("لا يوجد اتصال بالإنترنت. لا يمكن إرسال ملف الآن.");
            return;
        }

        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");

        try {
            startActivityForResult(intent, REQUEST_ATTACHMENT);
        } catch (Exception error) {
            showError("تعذر فتح نافذة اختيار الملفات على جهازك.");
        }
    }

    @Override
    protected void onActivityResult(
            int requestCode, int resultCode, Intent data) {

        super.onActivityResult(requestCode, resultCode, data);

        if (requestCode != REQUEST_ATTACHMENT
                || resultCode != RESULT_OK
                || data == null
                || data.getData() == null) {
            return;
        }

        Uri uri = data.getData();
        String mime = getContentResolver().getType(uri);

        if (mime == null || mime.trim().isEmpty()) {
            mime = "application/octet-stream";
        }

        upload(uri, displayName(uri), mime, null);
    }

    private String displayName(Uri uri) {
        try (Cursor cursor = getContentResolver().query(
                uri,
                new String[] { OpenableColumns.DISPLAY_NAME },
                null, null, null)) {

            if (cursor != null && cursor.moveToFirst()) {
                String name = cursor.getString(0);

                if (name != null && !name.trim().isEmpty()) {
                    return name.trim();
                }
            }
        } catch (Exception ignored) {
            // نستخدم اسمًا بديلًا.
        }

        String last = uri.getLastPathSegment();
        return last == null || last.trim().isEmpty() ? "attachment" : last;
    }

    /** @param temporary ملف التسجيل الصوتي، أو null للملفات المختارة. */
    private void upload(Uri uri, String name, String mime, File temporary) {
        if (sending) {
            delete(temporary);
            return;
        }

        setSending(true);
        showStatus("جارٍ رفع الملف وإرساله...");

        container.chats.sendAttachment(
                conversationId, uri, name, mime,
                new ChatRepository.Callback<Message>() {
                    @Override
                    public void success(Message sent) {
                        runOnUiThread(() -> {
                            delete(temporary);

                            if (isFinishing()) {
                                return;
                            }

                            setSending(false);
                            showStatus("");
                            loadMessages();
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) {
                                delete(temporary);
                                return;
                            }

                            setSending(false);
                            showStatus("تعذر إرسال الملف.");

                            AlertDialog.Builder dialog =
                                    new AlertDialog.Builder(ChatActivity.this)
                                            .setMessage(
                                                    describeUploadError(error))
                                            .setNegativeButton(
                                                    "إغلاق",
                                                    (d, w) -> delete(temporary))
                                            .setOnCancelListener(
                                                    d -> delete(temporary));

                            if (temporary != null) {
                                dialog.setPositiveButton(
                                        "إعادة الإرسال",
                                        (d, w) -> upload(
                                                uri, name, mime, temporary));
                            }

                            dialog.show();
                        });
                    }
                });
    }

    private String describeUploadError(Exception error) {
        String code = error == null || error.getMessage() == null
                ? "unknown_error" : error.getMessage();

        String reason;

        if (code.contains("request_failed_401")) {
            reason = "انتهت جلسة الدخول. سجّل الخروج ثم الدخول مجددًا.";
        } else if (code.contains("request_failed_503")) {
            reason = "خادم الملفات غير مهيّأ بعد.";
        } else if (code.contains("request_failed_404")) {
            reason = "مسار الرفع غير موجود على الخادم.";
        } else if (code.contains("request_failed_413")
                || code.contains("invalid_media_size")) {
            reason = "الملف فارغ أو أكبر من 25 ميجابايت.";
        } else if (code.contains("request_failed_400")) {
            reason = "نوع الملف غير مدعوم.";
        } else if (code.contains("backblaze_upload_failed_")) {
            reason = "رفض Backblaze استلام الملف.";
        } else if (code.contains("HTTP ")) {
            reason = "تم رفع الملف لكن فشل حفظ الرسالة.";
        } else {
            reason = "مشكلة في الاتصال أو خطأ غير متوقع.";
        }

        return "لم يتم إرسال الملف.\n\n" + reason
                + "\n\nالرمز التقني:\n" + code;
    }

    // ───────────── أدوات مساعدة ─────────────

    private void showCallNotice(String type) {
        showError(type + " ستعمل بعد إضافة المرحلة الثانية.");
    }

    private void setSending(boolean value) {
        sending = value;
        actionButton.setEnabled(!value);
        attachButton.setEnabled(!value);
        actionButton.setAlpha(value ? 0.5f : 1f);
        attachButton.setAlpha(value ? 0.5f : 1f);
    }

    private void showStatus(String message) {
        statusText.setText(message);
        statusText.setVisibility(
                message.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private void showError(String message) {
        if (!isFinishing() && !isDestroyed()) {
            new AlertDialog.Builder(this)
                    .setTitle("زاجل")
                    .setMessage(message)
                    .setPositiveButton("حسنًا", null)
                    .show();
        }
    }

    private void scrollToBottom() {
        messagesScroll.post(() ->
                messagesScroll.scrollTo(0, messagesContainer.getBottom()));
    }

    private void hideKeyboard() {
        InputMethodManager manager = (InputMethodManager)
                getSystemService(Context.INPUT_METHOD_SERVICE);

        if (manager != null) {
            manager.hideSoftInputFromWindow(
                    messageInput.getWindowToken(), 0);
        }
    }

    private boolean hasText() {
        return !messageInput.getText().toString().trim().isEmpty();
    }

    private boolean isOnline() {
        return NetworkStatus.isOnline(this);
    }

    private void delete(File file) {
        if (file != null) {
            file.delete();
        }
    }

    private TextView text(
            String value, float size, int color, boolean bold) {

        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);

        if (bold) {
            view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        }

        return view;
    }

    private TextView icon(String symbol, String description) {
        TextView view = text(symbol, 20, ink, false);
        view.setGravity(Gravity.CENTER);
        view.setContentDescription(description);
        view.setClickable(true);
        view.setFocusable(true);
        return view;
    }

    private LinearLayout.LayoutParams square(int size) {
        return new LinearLayout.LayoutParams(dp(size), dp(size));
    }

    private LinearLayout.LayoutParams spaced(int size) {
        LinearLayout.LayoutParams params = square(size);
        params.setMarginStart(dp(6));
        return params;
    }

    private GradientDrawable rounded(int color, int radius) {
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

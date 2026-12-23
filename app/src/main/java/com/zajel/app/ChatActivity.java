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
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.zajel.app.core.AppContainer;
import com.zajel.app.core.NetworkStatus;
import com.zajel.app.data.CallRepository;
import com.zajel.app.data.ChatRepository;
import com.zajel.app.data.GroupRepository;
import com.zajel.app.domain.GroupMember;
import com.zajel.app.domain.CallInfo;
import com.zajel.app.domain.CallMessage;
import com.zajel.app.domain.Message;
import com.zajel.app.domain.UserSession;
import com.zajel.app.ui.AttachmentBinder;
import com.zajel.app.ui.CallBubble;
import com.zajel.app.ui.ChatIcons;
import com.zajel.app.ui.VoiceRecorder;
import com.zajel.app.ui.AvatarLoader;
import android.widget.ImageView;
import android.widget.FrameLayout;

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

    public static final String EXTRA_PEER_AVATAR =
            "com.zajel.app.extra.PEER_AVATAR";

    public static final String EXTRA_PEER_NAME =
            "com.zajel.app.extra.PEER_NAME";

    private static final String EXTRA_GROUP_ID =
            "com.zajel.app.extra.GROUP_ID";

    private static final int REQUEST_ATTACHMENT = 7401;
    private static final int REQUEST_MICROPHONE = 7403;
    private static final long INCOMING_CALL_POLL_MS = 2500L;
    private static final long MESSAGE_POLL_MS = 2500L;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean incomingCallPolling;
    private String incomingCallId = "";
    private boolean messagePolling;

    private AppContainer container;
    private AttachmentBinder attachments;
    private VoiceRecorder recorder;

    private String conversationId;
    private String conversationTitle;
    private String peerAvatarUrl;
    private String peerName;
    private String currentUserId;
    private String groupId;
    private String currentGroupRole = "member";

    private ImageButton groupMenuButton;

    private LinearLayout messagesContainer;
    private ScrollView messagesScroll;
    private LinearLayout composer;
    private LinearLayout recordingBar;
    private EditText messageInput;
    private TextView statusText;
    private TextView recordingTime;
    private ImageButton attachButton;
    private ImageButton actionButton;
    private SwipeRefreshLayout swipeRefresh;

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
                    Locale.US,
                    "●  جارٍ التسجيل  %d:%02d",
                    seconds / 60,
                    seconds % 60));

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
        conversationId =
                getIntent().getStringExtra(EXTRA_CONVERSATION_ID);
        conversationTitle =
                getIntent().getStringExtra(EXTRA_CONVERSATION_TITLE);
        peerAvatarUrl =
                getIntent().getStringExtra(EXTRA_PEER_AVATAR);
        peerName =
                getIntent().getStringExtra(EXTRA_PEER_NAME);
        groupId = getIntent().getStringExtra(EXTRA_GROUP_ID);

        if (conversationId == null || conversationId.trim().isEmpty()) {
            Toast.makeText(
                    this,
                    "معرّف المحادثة غير صالح.",
                    Toast.LENGTH_LONG).show();
            finish();
            return;
        }

        if (conversationTitle == null
                || conversationTitle.trim().isEmpty()) {
            conversationTitle = "المحادثة";
        }

        attachments = new AttachmentBinder(this, container.chats);
        recorder = new VoiceRecorder(this, this::finishRecording);

        buildScreen();
        loadMessages();
        startIncomingCallPolling();
        startMessagePolling();

        if (isGroupChat()) {
            loadCurrentGroupRole();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        startIncomingCallPolling();
        startMessagePolling();
    }

    @Override
    protected void onStop() {
        super.onStop();
        stopIncomingCallPolling();
        stopMessagePolling();

        if (recorder != null && recorder.isRecording()) {
            cancelRecording();
        }

        if (attachments != null) {
            attachments.stopAudio();
        }
    }

    @Override
    protected void onDestroy() {
        stopIncomingCallPolling();
        stopMessagePolling();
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
        messagesContainer.setPadding(
                dp(12), dp(12), dp(12), dp(12));
        messagesScroll.addView(messagesContainer);

        messagesScroll.addOnLayoutChangeListener(
                (v, left, top, right, bottom,
                 oldLeft, oldTop, oldRight, oldBottom) -> {
                    if (bottom < oldBottom) {
                        scrollToBottom();
                    }
                });

        swipeRefresh = new SwipeRefreshLayout(this);
        swipeRefresh.setOnRefreshListener(this::loadMessages);
        swipeRefresh.setColorSchemeColors(accent);
        swipeRefresh.setProgressBackgroundColorSchemeColor(surface);
        swipeRefresh.addView(messagesScroll);

        root.addView(
                swipeRefresh,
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

        ImageButton back = createBackButton(ink);
        header.addView(back, ChatIcons.box(this, 40, 0));

        FrameLayout peerAvatarBox = new FrameLayout(this);
        peerAvatarBox.setBackground(rounded(inputColor, dp(20)));

        TextView peerInitial =
                text(firstLetter(safeName(peerName, conversationTitle)),
                        16, accent, true);
        peerInitial.setGravity(Gravity.CENTER);
        peerAvatarBox.addView(
                peerInitial,
                new FrameLayout.LayoutParams(-1, -1));

        ImageView peerAvatar = new ImageView(this);
        peerAvatar.setScaleType(ImageView.ScaleType.CENTER_CROP);
        peerAvatar.setVisibility(View.GONE);
        peerAvatarBox.addView(
                peerAvatar,
                new FrameLayout.LayoutParams(-1, -1));

        AvatarLoader.get(this).bind(
                peerAvatar,
                peerInitial,
                peerAvatarUrl,
                safeName(peerName, conversationTitle));
        header.addView(
                peerAvatarBox,
                ChatIcons.box(this, 40, 4));

        TextView title = text(conversationTitle, 15, ink, true);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setPadding(dp(8), 0, dp(8), 0);
        header.addView(
                title,
                new LinearLayout.LayoutParams(0, -2, 1));

        if (!isGroupChat()) {
            ImageButton videoCall = ChatIcons.plain(
                    this,
                    R.drawable.ic_videocam,
                    "مكالمة فيديو",
                    accent);
            videoCall.setOnClickListener(v -> startCall(true));
            header.addView(videoCall, ChatIcons.box(this, 44, 2));

            ImageButton voiceCall = ChatIcons.plain(
                    this,
                    R.drawable.ic_call,
                    "مكالمة صوتية",
                    accent);
            voiceCall.setOnClickListener(v -> startCall(false));
            header.addView(voiceCall, ChatIcons.box(this, 44, 2));
        }

        if (isGroupChat()) {
            groupMenuButton = ChatIcons.plain(
                    this,
                    R.drawable.ic_more_vert,
                    "خيارات المجموعة",
                    ink);
            groupMenuButton.setVisibility(View.VISIBLE);
            groupMenuButton.setClickable(true);
            groupMenuButton.setFocusable(true);
            groupMenuButton.setOnClickListener(
                    v -> showGroupMemberMenu());
            header.addView(
                    groupMenuButton,
                    ChatIcons.box(this, 40, 0));
        }

        return header;
    }

    private boolean isGroupChat() {
        return groupId != null && !groupId.trim().isEmpty();
    }

    private boolean isGroupManager() {
        String role = currentGroupRole == null
                ? ""
                : currentGroupRole.trim().toLowerCase(Locale.ROOT);

        return "owner".equals(role)
                || "مالك".equals(role)
                || "admin".equals(role)
                || "administrator".equals(role)
                || "مسؤول".equals(role)
                || "مدير".equals(role);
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

                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> {
                            currentGroupRole = "member";
                        });
                    }
                });
    }

    private void showGroupMemberMenu() {
        if (!isGroupChat() || groupMenuButton == null) {
            return;
        }

        PopupMenu menu = new PopupMenu(this, groupMenuButton);

        menu.getMenu().add("عرض الأعضاء")
                .setOnMenuItemClickListener(item -> {
                    showGroupMembers();
                    return true;
                });

        if (isGroupManager()) {
            menu.getMenu().add("إدارة الأعضاء")
                    .setOnMenuItemClickListener(item -> {
                    Intent intent = new Intent(
                            ChatActivity.this,
                            GroupManagementActivity.class);

                    intent.putExtra(
                            GroupManagementActivity.EXTRA_GROUP_ID,
                            groupId);
                    intent.putExtra(
                            GroupManagementActivity.EXTRA_GROUP_TITLE,
                            conversationTitle);

                    startActivity(intent);
                    return true;
                });

            menu.getMenu().add("طلبات الانضمام")
                    .setOnMenuItemClickListener(item -> {
                    Intent intent = new Intent(
                            ChatActivity.this,
                            GroupJoinRequestsActivity.class);

                    intent.putExtra(
                            GroupJoinRequestsActivity.EXTRA_GROUP_ID,
                            groupId);
                    intent.putExtra(
                            GroupJoinRequestsActivity.EXTRA_GROUP_TITLE,
                            conversationTitle);

                    startActivity(intent);
                    return true;
                });

            menu.getMenu().add("إعدادات المجموعة")
                    .setOnMenuItemClickListener(item -> {
                    Intent intent = new Intent(
                            ChatActivity.this,
                            GroupSettingsActivity.class);

                    intent.putExtra(
                            GroupSettingsActivity.EXTRA_GROUP_ID,
                            groupId);
                    intent.putExtra(
                            GroupSettingsActivity.EXTRA_GROUP_TITLE,
                            conversationTitle);

                    startActivity(intent);
                    return true;
                });
        }

        boolean mutedNow = getPreferences(Context.MODE_PRIVATE)
                .getBoolean("group_muted_" + groupId, false);
        menu.getMenu().add(mutedNow ? "إلغاء كتم المجموعة" : "كتم المجموعة")
                .setOnMenuItemClickListener(item -> {
                    boolean mute = !mutedNow;
                    container.groups.setMuted(
                            groupId,
                            mute,
                            new GroupRepository.Callback<String>() {
                                @Override
                                public void success(String value) {
                                    runOnUiThread(() -> {
                                        getPreferences(Context.MODE_PRIVATE).edit()
                                                .putBoolean(
                                                        "group_muted_" + groupId,
                                                        mute)
                                                .apply();
                                        Toast.makeText(
                                                ChatActivity.this,
                                                mute
                                                        ? "تم كتم المجموعة"
                                                        : "تم إلغاء كتم المجموعة",
                                                Toast.LENGTH_SHORT).show();
                                    });
                                }

                                @Override
                                public void error(Exception error) {
                                    runOnUiThread(() ->
                                            showError("تعذر تغيير كتم المجموعة."));
                                }
                            });
                    return true;
                });

        menu.getMenu().add("مغادرة المجموعة")
                .setOnMenuItemClickListener(item -> {
                    new AlertDialog.Builder(this)
                            .setTitle("مغادرة المجموعة")
                            .setMessage("هل تريد مغادرة هذه المجموعة؟")
                            .setNegativeButton("إلغاء", null)
                            .setPositiveButton("مغادرة", (dialog, which) ->
                                    leaveGroup())
                            .show();
                    return true;
                });

        menu.show();
    }

    private void leaveGroup() {
        container.groups.leave(
                groupId,
                new GroupRepository.Callback<String>() {
                    @Override
                    public void success(String value) {
                        runOnUiThread(() -> {
                            Toast.makeText(
                                    ChatActivity.this,
                                    "تمت مغادرة المجموعة",
                                    Toast.LENGTH_SHORT).show();
                            finish();
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() ->
                                showError(error.getMessage() == null
                                        || error.getMessage().trim().isEmpty()
                                        ? "تعذر مغادرة المجموعة."
                                        : error.getMessage()));
                    }
                });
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
                                    if (member == null) {
                                        continue;
                                    }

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

                            if (details.length() == 0) {
                                details.append(
                                        "لا يوجد أعضاء لعرضهم.");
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

        bar.addView(
                messageInput,
                new LinearLayout.LayoutParams(0, -2, 1));

        attachButton = ChatIcons.filled(
                this,
                R.drawable.ic_attach,
                "إرفاق ملف",
                ink,
                inputColor);
        attachButton.setOnClickListener(v -> chooseAttachment());
        bar.addView(attachButton, ChatIcons.box(this, 46, 6));

        actionButton = ChatIcons.filled(
                this,
                R.drawable.ic_mic,
                "تسجيل رسالة صوتية",
                accentText,
                accent);
        actionButton.setOnClickListener(v -> {
            if (hasText()) {
                sendMessage();
            } else {
                requestRecording();
            }
        });
        bar.addView(actionButton, ChatIcons.box(this, 46, 6));

        messageInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(
                    CharSequence s,
                    int start,
                    int count,
                    int after) {
            }
            
            @Override
            public void onTextChanged(
                    CharSequence s,
                    int start,
                    int before,
                    int count) {
                boolean typing = hasText();

                ChatIcons.swap(
                        actionButton,
                        typing ? R.drawable.ic_send : R.drawable.ic_mic,
                        typing ? "إرسال" : "تسجيل رسالة صوتية");
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });

        return bar;
    }

    private LinearLayout buildRecordingBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(8), dp(8), dp(8), dp(8));
        bar.setBackgroundColor(surface);

        ImageButton cancel = ChatIcons.plain(
                this,
                R.drawable.ic_delete,
                "إلغاء التسجيل",
                muted);
        cancel.setOnClickListener(v -> cancelRecording());
        bar.addView(cancel, ChatIcons.box(this, 46, 0));

        recordingTime = text("", 15, ink, true);
        recordingTime.setGravity(Gravity.CENTER);
        bar.addView(
                recordingTime,
                new LinearLayout.LayoutParams(0, -2, 1));

        ImageButton send = ChatIcons.filled(
                this,
                R.drawable.ic_send,
                "إرسال التسجيل",
                accentText,
                accent);
        send.setOnClickListener(v -> finishRecording());
        bar.addView(send, ChatIcons.box(this, 46, 6));

        return bar;
    }
    
    private void loadMessages() {
        if (isFinishing() || messagesContainer == null) {
                stopRefreshing();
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
                        runOnUiThread(() -> {
                            stopRefreshing();
                            showMessages(rows);
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> {
                            stopRefreshing();
                            showStatus(
                                    isOnline()
                                            ? "تعذر تحميل الرسائل. اسحب للأسفل للمحاولة."
                                            : "لا يوجد اتصال بالإنترنت.");
                        });
                    }
                });
    }

    private void stopRefreshing() {
        if (swipeRefresh != null) {
            swipeRefresh.setRefreshing(false);
        }
    }

    private void showMessages(List<Message> rows) {
        if (isFinishing() || isDestroyed()) {
            return;
        }

        stopRefreshing();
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

    private void showMessagesQuiet(List<Message> rows) {
        if (isFinishing() || isDestroyed()) {
            return;
        }

        if (rows != null
                && messagesContainer.getChildCount() == rows.size()) {
            return;
        }

        messagesContainer.removeAllViews();

        if (rows != null) {
            for (Message message : rows) {
                if (message != null) {
                    addMessage(message);
                }
            }
        }

        scrollToBottom();
    }

    private void addMessage(Message message) {
        boolean mine = currentUserId != null
                && currentUserId.equals(message.senderId);

        // رسالة سجل مكالمة: المرسل هو المتصل دائمًا، فـ mine = مكالمة صادرة.
        CallMessage call = CallMessage.parse(message.body);

        int textColor = mine ? accentText : ink;

        LinearLayout wrapper = new LinearLayout(this);
        wrapper.setOrientation(LinearLayout.VERTICAL);
        wrapper.setGravity(call != null
                ? Gravity.CENTER_HORIZONTAL
                : (mine ? Gravity.END : Gravity.START));
        wrapper.setPadding(0, dp(5), 0, dp(5));

        LinearLayout bubble = new LinearLayout(this);
        bubble.setOrientation(LinearLayout.VERTICAL);
        bubble.setPadding(dp(10), dp(8), dp(10), dp(8));
        bubble.setBackground(rounded(
                call == null && mine ? accent : card, dp(16)));

        if (call != null) {
            CallBubble.bind(
                    this,
                    bubble,
                    call,
                    mine,
                    conversationTitle,
                    ink,
                    muted);
        } else if (message.attachment != null) {
            attachments.bind(bubble, message.attachment, textColor);
        } else {
            String body = message.body == null
                    ? ""
                    : message.body.trim();

            TextView content = text(
                    body.isEmpty() ? "رسالة بدون محتوى" : body,
                    16,
                    textColor,
                    false);

            content.setMaxWidth((int) (getResources()
                    .getDisplayMetrics().widthPixels * 0.72f));

            bubble.addView(content);
        }

        wrapper.addView(
                bubble,
                new LinearLayout.LayoutParams(-2, -2));

        if (isGroupChat()) {
            LinearLayout reactions = new LinearLayout(this);
            reactions.setOrientation(LinearLayout.HORIZONTAL);
            reactions.setGravity(Gravity.CENTER_HORIZONTAL);
            reactions.setPadding(0, dp(4), 0, 0);

            String[] emojis = {"😡", "😥", "♥️", "🤣", "👍"};
            for (String emoji : emojis) {
                TextView reaction = text(emoji, 16, ink, false);
                reaction.setGravity(Gravity.CENTER);
                reaction.setClickable(true);
                reaction.setFocusable(true);
                reaction.setPadding(dp(8), dp(5), dp(8), dp(5));
                reaction.setBackground(rounded(inputColor, dp(12)));

                LinearLayout.LayoutParams reactionParams =
                        new LinearLayout.LayoutParams(-2, -2);
                reactionParams.setMargins(dp(2), 0, dp(2), 0);
                reactions.addView(reaction, reactionParams);

                reaction.setOnClickListener(v ->
                        container.chats.react(
                                message.id,
                                emoji,
                                true,
                                new ChatRepository.Callback<Boolean>() {
                                    @Override
                                    public void success(Boolean value) {
                                        runOnUiThread(() -> {
                                            Toast.makeText(
                                                    ChatActivity.this,
                                                    "تمت إضافة التفاعل",
                                                    Toast.LENGTH_SHORT
                                            ).show();
                                        });
                                    }

                                    @Override
                                    public void error(Exception error) {
                                        runOnUiThread(() ->
                                                Toast.makeText(
                                                        ChatActivity.this,
                                                        "تعذر إضافة التفاعل",
                                                        Toast.LENGTH_SHORT
                                                ).show());
                                    }
                                }));
            }

            wrapper.addView(reactions,
                    new LinearLayout.LayoutParams(-2, -2));
        }

        String when = formatDate(message.createdAt);

        if (!when.isEmpty()) {
            TextView date = text(when, 15, muted, false);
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
                            DateTimeFormatter.ofPattern(
                                    "d/M/yyyy",
                                    arabic));

            return date + "  •  " + time.format(
                    DateTimeFormatter.ofPattern("h:mm a", arabic));

        } catch (Exception error) {
            return "";
        }
    }

    private void sendMessage() {
        String body = messageInput.getText().toString().trim();

        if (body.isEmpty() || sending) {
            return;
        }

        if (!isOnline()) {
            showStatus(
                    "لا يوجد اتصال بالإنترنت. لم تُرسل الرسالة.");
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
                            showError(
                                    "لم يتم إرسال الرسالة. تحقق من "
                                            + "الاتصال ثم حاول مجددًا.");
                        });
                    }
                });
    }

    private void requestRecording() {
        if (sending) {
            return;
        }

        if (!isOnline()) {
            showStatus(
                    "لا يوجد اتصال بالإنترنت. لا يمكن التسجيل الآن.");
            return;
        }

        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(
                    new String[] {Manifest.permission.RECORD_AUDIO},
                    REQUEST_MICROPHONE);
            return;
        }

        startRecording();
    }

    @Override
    public void onRequestPermissionsResult(
            int request,
            String[] permissions,
            int[] results) {

        super.onRequestPermissionsResult(
                request, permissions, results);

        if (request != REQUEST_MICROPHONE) {
            return;
        }

        if (results.length > 0
                && results[0] == PackageManager.PERMISSION_GRANTED) {
            startRecording();
        } else {
            showError(
                    "اسمح للتطبيق باستخدام الميكروفون من إعدادات "
                            + "الهاتف لتسجيل رسالة صوتية.");
        }
    }

    private void startRecording() {
        attachments.stopAudio();

        try {
            recorder.start();
        } catch (Exception error) {
            showError(
                    "تعذر بدء التسجيل. تأكد أن الميكروفون غير مستخدم.");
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

        upload(
                Uri.fromFile(voice),
                voice.getName(),
                VoiceRecorder.MIME_TYPE,
                voice);
    }

    private void closeRecordingBar() {
        handler.removeCallbacks(recordingTicker);
        recordingBar.setVisibility(View.GONE);
        composer.setVisibility(View.VISIBLE);
    }

    private void chooseAttachment() {
        if (!isOnline()) {
            showStatus(
                    "لا يوجد اتصال بالإنترنت. لا يمكن إرسال ملف الآن.");
            return;
        }

        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");

        try {
            startActivityForResult(intent, REQUEST_ATTACHMENT);
        } catch (Exception error) {
            showError(
                    "تعذر فتح نافذة اختيار الملفات على جهازك.");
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
        String mime = getContentResolver().getType(uri);

        if (mime == null || mime.trim().isEmpty()) {
            mime = "application/octet-stream";
        }

        upload(uri, displayName(uri), mime, null);
    }

    private String displayName(Uri uri) {
        try (Cursor cursor = getContentResolver().query(
                uri,
                new String[] {OpenableColumns.DISPLAY_NAME},
                null,
                null,
                null)) {

            if (cursor != null && cursor.moveToFirst()) {
                String name = cursor.getString(0);

                if (name != null && !name.trim().isEmpty()) {
                    return name.trim();
                }
            }
        } catch (Exception ignored) {
        }

        String last = uri.getLastPathSegment();

        return last == null || last.trim().isEmpty()
                ? "attachment"
                : last;
    }

    private void upload(
            Uri uri,
            String name,
            String mime,
            File temporary) {

        if (sending) {
            delete(temporary);
            return;
        }

        setSending(true);
        showStatus("جارٍ رفع الملف وإرساله...");

        container.chats.sendAttachment(
                conversationId,
                uri,
                name,
                mime,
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
                                    new AlertDialog.Builder(
                                            ChatActivity.this)
                                            .setMessage(
                                                    describeUploadError(error))
                                            .setNegativeButton(
                                                    "إغلاق",
                                                    (d, w) ->
                                                            delete(temporary))
                                            .setOnCancelListener(
                                                    d -> delete(temporary));

                            if (temporary != null) {
                                dialog.setPositiveButton(
                                        "إعادة الإرسال",
                                        (d, w) -> upload(
                                                uri,
                                                name,
                                                mime,
                                                temporary));
                            }

                            dialog.show();
                        });
                    }
                });
    }

    private String describeUploadError(Exception error) {
        String code = error == null || error.getMessage() == null
                ? "unknown_error"
                : error.getMessage();

        if (code.contains("request_failed_401")) {
            return "انتهت جلسة الدخول. سجّل الخروج ثم الدخول مجددًا.";
        }

        if (code.contains("request_failed_503")) {
            return "تعذر إرسال الملف الآن. حاول مرة أخرى لاحقًا.";
        }

        if (code.contains("request_failed_404")) {
            return "تعذر إرسال الملف. حدّث التطبيق وحاول مرة أخرى.";
        }

        if (code.contains("request_failed_413")
                || code.contains("invalid_media_size")) {
            return "الملف فارغ أو أكبر من 25 ميجابايت.";
        }

        if (code.contains("request_failed_400")) {
            return "نوع الملف غير مدعوم.";
        }

        if (code.contains("backblaze_upload_failed_")) {
            return "تعذر إرسال الملف. تحقق من اتصالك وحاول مجددًا.";
        }

        if (code.contains("HTTP ")) {
            return "تعذر حفظ الرسالة بعد رفع الملف. حاول مرة أخرى.";
        }

        return "تعذر إرسال الملف. تحقق من اتصالك وحاول مجددًا.";
    }

    private void startCall(boolean video) {
        if (!isOnline()) {
            showStatus("لا يوجد اتصال بالإنترنت. لا يمكن بدء مكالمة الآن.");
            return;
        }

        startActivity(CallActivity.outgoing(
                this,
                conversationId,
                conversationTitle,
                video));
    }

    private void setSending(boolean value) {
        sending = value;
        ChatIcons.setEnabledLook(actionButton, !value);
        ChatIcons.setEnabledLook(attachButton, !value);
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
                messagesScroll.scrollTo(
                        0,
                        messagesContainer.getBottom()));
    }

    private void hideKeyboard() {
        InputMethodManager manager = (InputMethodManager)
                getSystemService(Context.INPUT_METHOD_SERVICE);

        if (manager != null) {
            manager.hideSoftInputFromWindow(
                    messageInput.getWindowToken(),
                    0);
        }
    }

    private boolean hasText() {
        return !messageInput.getText()
                .toString()
                .trim()
                .isEmpty();
    }

    private void startIncomingCallPolling() {
        if (incomingCallPolling) {
            return;
        }

        incomingCallPolling = true;
        handler.post(incomingCallPoll);
    }

    private void stopIncomingCallPolling() {
        incomingCallPolling = false;
        handler.removeCallbacks(incomingCallPoll);
    }

    private final Runnable incomingCallPoll = new Runnable() {
        @Override
        public void run() {
            if (!incomingCallPolling || isFinishing() || isDestroyed()) {
                return;
            }

            container.calls.incoming(
                    new CallRepository.Callback<CallInfo>() {
                        @Override
                        public void success(CallInfo call) {
                            runOnUiThread(() -> {
                                if (!incomingCallPolling
                                        || isFinishing()
                                        || isDestroyed()) {
                                    return;
                                }

                                if (call == null
                                        || call.id == null
                                        || call.id.trim().isEmpty()) {
                                    incomingCallId = "";
                                } else if (!incomingCallId.equals(call.id)) {
                                    incomingCallId = call.id;
                                    startActivity(CallActivity.incoming(
                                            ChatActivity.this,
                                            call,
                                            call.isVideo()
                                                    ? "مكالمة فيديو واردة"
                                                    : "مكالمة صوتية واردة"));
                                }

                                scheduleIncomingCallPoll();
                            });
                        }

                        @Override
                        public void error(Exception error) {
                            runOnUiThread(() -> scheduleIncomingCallPoll());
                        }
                    });
        }
    };
    
    private void scheduleIncomingCallPoll() {
        handler.removeCallbacks(incomingCallPoll);

        if (incomingCallPolling) {
            handler.postDelayed(incomingCallPoll, INCOMING_CALL_POLL_MS);
        }
    }

    private void startMessagePolling() {
        if (messagePolling) {
            return;
        }

        messagePolling = true;
        handler.post(messagePoll);
    }

    private void stopMessagePolling() {
        messagePolling = false;
        handler.removeCallbacks(messagePoll);
    }

    private final Runnable messagePoll = new Runnable() {
        @Override
        public void run() {
            if (!messagePolling || isFinishing() || isDestroyed()) {
                return;
            }

            loadMessagesQuiet();
            handler.postDelayed(messagePoll, MESSAGE_POLL_MS);
        }
    };

    private void loadMessagesQuiet() {
        if (isFinishing() || messagesContainer == null) {
            return;
        }

        container.chats.messages(
                conversationId,
                new ChatRepository.Callback<List<Message>>() {
                    @Override
                    public void success(List<Message> rows) {
                        runOnUiThread(() -> {
                            stopRefreshing();

                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            showMessagesQuiet(rows);
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(ChatActivity.this::stopRefreshing);
                    }
                });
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
            String value,
            float size,
            int color,
            boolean bold) {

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

    private TextView icon(
            String symbol,
            String description) {

        TextView view = text(symbol, 20, ink, false);
        view.setGravity(Gravity.CENTER);
        view.setContentDescription(description);
        view.setClickable(true);
        view.setFocusable(true);

        return view;
    }

    private LinearLayout.LayoutParams square(int size) {
        return new LinearLayout.LayoutParams(
                dp(size),
                dp(size));
    }

    private LinearLayout.LayoutParams spaced(int size) {
        LinearLayout.LayoutParams params = square(size);
        params.setMarginStart(dp(6));
        return params;
    }

    private GradientDrawable rounded(
            int color,
            int radius) {

        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(radius);

        return drawable;
    }

    private String safeName(String... values) {
        if (values != null) {
            for (String value : values) {
                if (value != null && !value.trim().isEmpty()) {
                    return value.trim();
                }
            }
        }
        return "مستخدم";
    }

    private String firstLetter(String value) {
        String safe = safeName(value);
        return safe.substring(0, Math.min(1, safe.length()));
    }
    
    private int dp(float value) {
        return (int) (value * getResources()
                .getDisplayMetrics().density + 0.5f);
    }
}

package com.zajel.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.zajel.app.core.AppContainer;
import com.zajel.app.data.ChatRepository;
import com.zajel.app.data.SupabaseFriendRequestRepository;
import com.zajel.app.domain.Conversation;
import com.zajel.app.domain.Friend;

import java.util.List;

public final class MainActivity extends BaseActivity {

    private AppContainer container;

    private ScrollView homeScroll;
    private LinearLayout conversationsList;
    private LinearLayout friendsList;
    private LinearLayout chatSection;
    private LinearLayout friendsSection;
    private TextView conversationsStatus;
    private TextView friendsStatus;
    private EditText searchInput;
    private TextView clearSearch;
    private TextView homeTitle;
    private HeaderIconView searchButton;
    private HeaderIconView friendsButton;

    private boolean homeReady;
    private boolean showingFriends;
    private boolean loadingFriends;
    private boolean openingChat;

    private final java.util.List<View> conversationRows =
            new java.util.ArrayList<>();

    private final java.util.List<View> friendRows =
            new java.util.ArrayList<>();

    private int ink;
    private int muted;
    private int accent;
    private int background;
    private int surface;
    private int card;
    private int divider;
    private int input;
    private int accentText;

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);

        loadColors();
        container = ((ZajelApplication) getApplication()).container();

        if (container.auth.current() == null) {
            startActivity(new Intent(this, AuthActivity.class));
            finish();
            return;
        }

        showHome();
        homeReady = true;
    }

    @Override
    protected void onResume() {
        super.onResume();

        // Reload on every return so newly accepted friends
        // and new conversations appear immediately.
        if (homeReady) {
            loadConversations();
            loadFriends();
        }
    }

    private void loadColors() {
        ink = getColor(R.color.zajel_ink);
        muted = getColor(R.color.zajel_muted);
        accent = getColor(R.color.zajel_accent);
        background = getColor(R.color.zajel_background);
        surface = getColor(R.color.zajel_surface);
        card = getColor(R.color.zajel_card);
        divider = getColor(R.color.zajel_divider);
        input = getColor(R.color.zajel_input);
        accentText = getColor(R.color.zajel_accent_text);
    }

    private void showHome() {
        FrameLayout screen = new FrameLayout(this);
        screen.setBackgroundColor(background);

        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(background);

        screen.addView(
                page,
                new FrameLayout.LayoutParams(-1, -1));

        // الشريط العلوي: ترتيب ثابت من اليسار لليمين مهما كانت لغة الجهاز.
        // القائمة، البحث، الإشعارات، طلبات الصداقة، العنوان، ثم الأصدقاء.
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        header.setPadding(dp(6), dp(6), dp(6), dp(6));
        header.setBackgroundColor(surface);

        HeaderIconView menu =
                createHeaderButton("menu", "القائمة");
        menu.setOnClickListener(this::showNavigationMenu);
        addHeaderButton(header, menu);

        searchButton = createHeaderButton("search", "بحث");
        searchButton.setOnClickListener(v -> {
            if (searchInput.getVisibility() == View.VISIBLE) {
                closeSearch();
            } else {
                openSearch();
            }
        });
        addHeaderButton(header, searchButton);

        HeaderIconView notificationsButton =
                createHeaderButton("bell", "الإشعارات");
        notificationsButton.setOnClickListener(v ->
                open(NotificationsActivity.class));
        addHeaderButton(header, notificationsButton);

        HeaderIconView requestsButton =
                createHeaderButton("addfriend", "طلبات الصداقة");
        requestsButton.setOnClickListener(v ->
                open(FriendRequestsActivity.class));
        addHeaderButton(header, requestsButton);

        homeTitle = text("زاجل", 22, ink, true);
        homeTitle.setGravity(Gravity.CENTER);
        homeTitle.setSingleLine(true);

        LinearLayout.LayoutParams titleParams =
                new LinearLayout.LayoutParams(0, dp(44), 1f);
        titleParams.setMargins(dp(4), 0, dp(4), 0);
        header.addView(homeTitle, titleParams);

        searchInput = new EditText(this);
        searchInput.setSingleLine(true);
        searchInput.setTextSize(15);
        searchInput.setHint("ابحث في المحادثات");
        searchInput.setHintTextColor(muted);
        searchInput.setTextColor(ink);
        searchInput.setBackground(round(input, dp(16)));
        searchInput.setPadding(dp(10), 0, dp(10), 0);
        searchInput.setVisibility(View.GONE);
        searchInput.setImeOptions(
                android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);

        LinearLayout.LayoutParams searchParams =
                new LinearLayout.LayoutParams(0, dp(40), 1f);
        searchParams.setMargins(dp(2), 0, dp(2), 0);
        header.addView(searchInput, searchParams);

        clearSearch = text("إغلاق", 12, muted, true);
        clearSearch.setGravity(Gravity.CENTER);
        clearSearch.setVisibility(View.GONE);
        clearSearch.setSingleLine(true);
        header.addView(
                clearSearch,
                new LinearLayout.LayoutParams(dp(38), dp(42)));

        clearSearch.setOnClickListener(v -> {
            if (searchInput.getText().length() > 0) {
                searchInput.setText("");
            } else {
                closeSearch();
            }
        });

        searchInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(
                    CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(
                    CharSequence s, int start, int before, int count) {
                clearSearch.setText(
                        s.length() == 0 ? "إغلاق" : "مسح");
                filterConversations(s.toString());
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });

        // زر الأصدقاء على أقصى اليمين.
        friendsButton = createHeaderButton("friends", "الأصدقاء");
        friendsButton.setOnClickListener(v ->
                setFriendsMode(!showingFriends));
        addHeaderButton(header, friendsButton);

        page.addView(header);

        View line = new View(this);
        line.setBackgroundColor(divider);
        page.addView(
                line,
                new LinearLayout.LayoutParams(-1, dp(1)));

        homeScroll = new ScrollView(this);
        homeScroll.setFillViewport(false);
        homeScroll.setClipToPadding(false);
        homeScroll.setVerticalScrollBarEnabled(false);

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(0, dp(8), 0, dp(100));

        homeScroll.addView(content);
        page.addView(
                homeScroll,
                new LinearLayout.LayoutParams(-1, 0, 1));

        // قسم الأصدقاء: قائمة رأسية، والضغط على صديق يفتح المحادثة.
        friendsSection = new LinearLayout(this);
        friendsSection.setOrientation(LinearLayout.VERTICAL);
        friendsSection.setPadding(dp(16), dp(16), dp(16), dp(12));
        friendsSection.setBackgroundColor(card);
        friendsSection.setVisibility(View.GONE);

        LinearLayout friendsHeader = new LinearLayout(this);
        friendsHeader.setGravity(Gravity.CENTER_VERTICAL);
        friendsHeader.setOrientation(LinearLayout.HORIZONTAL);

        TextView friendsTitle = text("الأصدقاء", 21, ink, true);
        friendsHeader.addView(
                friendsTitle,
                new LinearLayout.LayoutParams(0, -2, 1));

        TextView addFriendsLink = text(
                "إضافة أصدقاء  ←", 14, accent, true);
        friendsHeader.addView(addFriendsLink);
        addFriendsLink.setOnClickListener(v ->
                open(ExploreActivity.class));

        friendsSection.addView(friendsHeader);

        friendsStatus = text(
                "جارٍ تحميل الأصدقاء...", 14, muted, false);
        friendsStatus.setPadding(0, dp(18), 0, dp(10));
        friendsSection.addView(friendsStatus);

        friendsList = new LinearLayout(this);
        friendsList.setOrientation(LinearLayout.VERTICAL);
        friendsSection.addView(friendsList);

        content.addView(friendsSection);

        // قسم المحادثات.
        chatSection = new LinearLayout(this);
        chatSection.setOrientation(LinearLayout.VERTICAL);
        chatSection.setPadding(dp(16), dp(16), dp(16), dp(12));
        chatSection.setBackgroundColor(card);

        LinearLayout chatHeader = new LinearLayout(this);
        chatHeader.setGravity(Gravity.CENTER_VERTICAL);
        chatHeader.setOrientation(LinearLayout.HORIZONTAL);

        TextView chatTitle = text("المحادثات", 21, ink, true);
        chatHeader.addView(
                chatTitle,
                new LinearLayout.LayoutParams(0, -2, 1));

        TextView contactsButton = text(
                "جهات الاتصال  ←", 14, accent, true);
        chatHeader.addView(contactsButton);
        contactsButton.setOnClickListener(v ->
                open(ContactsActivity.class));

        chatSection.addView(chatHeader);

        conversationsStatus = text(
                "جارٍ تحميل المحادثات...", 14, muted, false);
        conversationsStatus.setPadding(0, dp(18), 0, dp(10));
        chatSection.addView(conversationsStatus);

        conversationsList = new LinearLayout(this);
        conversationsList.setOrientation(LinearLayout.VERTICAL);
        chatSection.addView(conversationsList);

        content.addView(chatSection);

        TextView createButton = text("+", 36, accentText, false);
        createButton.setGravity(Gravity.CENTER);
        createButton.setElevation(dp(8));
        createButton.setBackground(round(accent, dp(30)));
        createButton.setContentDescription(
                "إنشاء مجموعة أو غرفة أو قناة");
        createButton.setOnClickListener(v -> showCreateMenu());

        FrameLayout.LayoutParams fabParams =
                new FrameLayout.LayoutParams(
                        dp(58), dp(58),
                        Gravity.BOTTOM | Gravity.END);
        fabParams.setMargins(0, 0, dp(18), dp(22));
        screen.addView(createButton, fabParams);

        setContentView(screen);
            }
    
    private void addHeaderButton(
            LinearLayout header, HeaderIconView button) {
        LinearLayout.LayoutParams params =
                new LinearLayout.LayoutParams(dp(40), dp(42));
        params.setMargins(dp(1), 0, dp(1), 0);
        header.addView(button, params);
    }

    private HeaderIconView createHeaderButton(
            String iconType, String description) {
        return new HeaderIconView(iconType, description);
    }

    /**
     * التبديل بين قائمة المحادثات وقائمة الأصدقاء.
     */
    private void setFriendsMode(boolean friendsMode) {
        showingFriends = friendsMode;

        friendsSection.setVisibility(
                friendsMode ? View.VISIBLE : View.GONE);
        chatSection.setVisibility(
                friendsMode ? View.GONE : View.VISIBLE);

        friendsButton.setActive(friendsMode);

        homeTitle.setText(friendsMode ? "الأصدقاء" : "زاجل");

        searchInput.setHint(friendsMode
                ? "ابحث في الأصدقاء"
                : "ابحث في المحادثات");

        filterConversations(searchInput.getText().toString());

        homeScroll.post(() -> homeScroll.scrollTo(0, 0));
    }

    private void openSearch() {
        homeTitle.setVisibility(View.GONE);
        searchInput.setVisibility(View.VISIBLE);
        clearSearch.setVisibility(View.VISIBLE);
        searchButton.setIconType("close");
        searchButton.setContentDescription("إغلاق البحث");
        searchInput.requestFocus();

        searchInput.post(() -> {
            InputMethodManager keyboard =
                    (InputMethodManager) getSystemService(
                            Context.INPUT_METHOD_SERVICE);
            if (keyboard != null) {
                keyboard.showSoftInput(
                        searchInput, InputMethodManager.SHOW_IMPLICIT);
            }
        });
    }

    private void closeSearch() {
        searchInput.setText("");
        searchInput.setVisibility(View.GONE);
        clearSearch.setVisibility(View.GONE);
        homeTitle.setVisibility(View.VISIBLE);
        searchButton.setIconType("search");
        searchButton.setContentDescription("بحث");

        InputMethodManager keyboard =
                (InputMethodManager) getSystemService(
                        Context.INPUT_METHOD_SERVICE);
        if (keyboard != null) {
            keyboard.hideSoftInputFromWindow(
                    searchInput.getWindowToken(), 0);
        }

        filterConversations("");
    }

    private final class HeaderIconView extends View {

        private final Paint paint =
                new Paint(Paint.ANTI_ALIAS_FLAG);
        private String iconType;
        private String description;
        private boolean active;

        HeaderIconView(String type, String contentDescription) {
            super(MainActivity.this);
            iconType = type;
            description = contentDescription;

            setContentDescription(contentDescription);
            setFocusable(true);
            setClickable(true);
            setBackground(round(surface, dp(12)));
        }

        void setIconType(String type) {
            iconType = type;
            invalidate();
        }

        void setActive(boolean value) {
            active = value;
            invalidate();
        }

        @Override
        public void setContentDescription(CharSequence value) {
            super.setContentDescription(value);
            description = value == null ? "" : value.toString();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);

            float cx = getWidth() / 2f;
            float cy = getHeight() / 2f;
            float r = dp(10);

            paint.setColor(active ? accent : ink);
            paint.setStrokeWidth(dp(1.8f));
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);

            Path path = new Path();

            switch (iconType) {
                case "bell":
                    path.moveTo(cx - r * 0.78f, cy + r * 0.52f);
                    path.lineTo(cx - r * 0.62f, cy + r * 0.25f);
                    path.lineTo(cx - r * 0.62f, cy - r * 0.18f);
                    path.cubicTo(
                            cx - r * 0.62f, cy - r * 0.95f,
                            cx + r * 0.62f, cy - r * 0.95f,
                            cx + r * 0.62f, cy - r * 0.18f);
                    path.lineTo(cx + r * 0.62f, cy + r * 0.25f);
                    path.lineTo(cx + r * 0.78f, cy + r * 0.52f);
                    path.close();
                    canvas.drawPath(path, paint);
                    canvas.drawLine(
                            cx - r * 0.78f, cy + r * 0.52f,
                            cx + r * 0.78f, cy + r * 0.52f, paint);
                    canvas.drawArc(
                            cx - r * 0.28f, cy + r * 0.42f,
                            cx + r * 0.28f, cy + r * 0.88f,
                            0, 180, false, paint);
                    break;

                case "friends":
                    canvas.drawCircle(
                            cx, cy - r * 0.43f, r * 0.31f, paint);
                    path.moveTo(cx - r * 0.83f, cy + r * 0.75f);
                    path.cubicTo(
                            cx - r * 0.78f, cy - r * 0.04f,
                            cx + r * 0.78f, cy - r * 0.04f,
                            cx + r * 0.83f, cy + r * 0.75f);
                    canvas.drawPath(path, paint);

                    canvas.drawCircle(
                            cx + r * 0.68f, cy - r * 0.53f,
                            r * 0.22f, paint);
                    path.reset();
                    path.moveTo(cx + r * 0.52f, cy - r * 0.12f);
                    path.cubicTo(
                            cx + r * 1.08f, cy - r * 0.16f,
                            cx + r * 1.08f, cy + r * 0.35f,
                            cx + r * 1.08f, cy + r * 0.55f);
                    canvas.drawPath(path, paint);
                    break;

                case "addfriend":
                    canvas.drawCircle(
                            cx - r * 0.2f, cy - r * 0.42f,
                            r * 0.3f, paint);
                    path.moveTo(cx - r * 0.9f, cy + r * 0.75f);
                    path.cubicTo(
                            cx - r * 0.85f, cy - r * 0.05f,
                            cx + r * 0.45f, cy - r * 0.05f,
                            cx + r * 0.5f, cy + r * 0.75f);
                    canvas.drawPath(path, paint);
                    canvas.drawLine(
                            cx + r * 0.5f, cy + r * 0.2f,
                            cx + r * 1.1f, cy + r * 0.2f, paint);
                    canvas.drawLine(
                            cx + r * 0.8f, cy - r * 0.1f,
                            cx + r * 0.8f, cy + r * 0.5f, paint);
                    break;

                case "search":
                    canvas.drawCircle(
                            cx - r * 0.16f, cy - r * 0.16f,
                            r * 0.58f, paint);
                    canvas.drawLine(
                            cx + r * 0.28f, cy + r * 0.28f,
                            cx + r * 0.83f, cy + r * 0.83f, paint);
                    break;

                case "close":
                    canvas.drawLine(
                            cx - r * 0.55f, cy - r * 0.55f,
                            cx + r * 0.55f, cy + r * 0.55f, paint);
                    canvas.drawLine(
                            cx + r * 0.55f, cy - r * 0.55f,
                            cx - r * 0.55f, cy + r * 0.55f, paint);
                    break;

                case "menu":
                    canvas.drawLine(
                            cx - r * 0.8f, cy - r * 0.55f,
                            cx + r * 0.8f, cy - r * 0.55f, paint);
                    canvas.drawLine(
                            cx - r * 0.8f, cy,
                            cx + r * 0.8f, cy, paint);
                    canvas.drawLine(
                            cx - r * 0.8f, cy + r * 0.55f,
                            cx + r * 0.8f, cy + r * 0.55f, paint);
                    break;

                default:
                    canvas.drawCircle(cx, cy, r * 0.65f, paint);
                    break;
            }

            paint.setStyle(Paint.Style.FILL);
        }
                               }
    
    private void showNavigationMenu(View anchor) {
        showAppMenu("القائمة الرئيسية", new String[] {
                "الملف الشخصي",
                "استكشاف",
                "جهات الاتصال",
                "القنوات",
                "المجتمعات والمجموعات",
                "الخصوصية والأمان",
                "النسخ الاحتياطي",
                "إدارة الملفات"
        }, new Runnable[] {
                () -> open(ProfileActivity.class),
                () -> open(ExploreActivity.class),
                () -> open(ContactsActivity.class),
                () -> open(ChannelsActivity.class),
                () -> open(CommunitiesActivity.class),
                () -> open(PrivacySecurityActivity.class),
                () -> open(BackupActivity.class),
                () -> open(FileManagerActivity.class)
        });
    }

    private void showCreateMenu() {
        String[] choices = {
                "إنشاء مجموعة",
                "إنشاء غرفة",
                "إنشاء قناة"
        };

        showAppMenu("إنشاء جديد", choices, new Runnable[] {
                () -> open(CommunitiesActivity.class),
                () -> showNotice(
                        "إنشاء الغرف وتحديد إعداداتها سيُستكمل في المرحلة التالية."),
                () -> open(ChannelsActivity.class)
        });
    }

    /**
     * يفلتر القائمتين (المحادثات والأصدقاء) بنفس نص البحث.
     */
    private void filterConversations(String query) {
        String needle = query == null ? ""
                : query.trim().toLowerCase(java.util.Locale.ROOT);

        applyFilter(conversationRows, needle);
        applyFilter(friendRows, needle);

        if (conversationsStatus != null
                && !conversationRows.isEmpty()) {
            conversationsStatus.setText(needle.isEmpty()
                    ? "أحدث المحادثات"
                    : "نتائج البحث في المحادثات");
        }
    }

    private void applyFilter(
            java.util.List<View> rows, String needle) {
        for (View view : rows) {
            Object tag = view.getTag();
            String title = tag == null ? "" : String.valueOf(tag);

            view.setVisibility(
                    title.toLowerCase(java.util.Locale.ROOT).contains(needle)
                            ? View.VISIBLE : View.GONE);
        }
    }

    private void showAppMenu(
            String title, String[] labels, Runnable[] actions) {

        Dialog dialog = new Dialog(this);

        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(18), dp(18), dp(18), dp(12));
        panel.setBackground(round(surface, dp(24)));

        TextView heading = text(title, 20, ink, true);
        heading.setPadding(dp(4), dp(4), dp(4), dp(12));
        panel.addView(heading);

        for (int i = 0; i < labels.length; i++) {
            final int index = i;

            TextView item = text(labels[i], 16, ink, false);
            item.setGravity(Gravity.CENTER_VERTICAL);
            item.setPadding(dp(14), dp(12), dp(14), dp(12));
            item.setBackground(round(input, dp(14)));

            LinearLayout.LayoutParams lp =
                    new LinearLayout.LayoutParams(-1, -2);
            lp.bottomMargin = dp(7);
            panel.addView(item, lp);

            item.setOnClickListener(v -> {
                dialog.dismiss();

                if (index < actions.length
                        && actions[index] != null) {
                    actions[index].run();
                }
            });
        }

        TextView cancel = text("إغلاق", 14, accent, true);
        cancel.setGravity(Gravity.CENTER);
        cancel.setPadding(dp(12), dp(12), dp(12), dp(8));
        panel.addView(cancel);
        cancel.setOnClickListener(v -> dialog.dismiss());

        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setContentView(panel);
        dialog.show();

        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(
                    new ColorDrawable(Color.TRANSPARENT));
            window.setLayout(
                    (int) (getResources().getDisplayMetrics()
                            .widthPixels * 0.88f),
                    -2);
        }
    }

    private void loadConversations() {
        container.chats.conversations(
                new ChatRepository.Callback<List<Conversation>>() {
                    @Override
                    public void success(List<Conversation> rows) {
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            conversationsList.removeAllViews();
                            conversationRows.clear();

                            if (rows == null || rows.isEmpty()) {
                                conversationsStatus.setText(
                                        "لا توجد محادثات حتى الآن");
                                return;
                            }

                            conversationsStatus.setText(
                                    "أحدث المحادثات");

                            for (Conversation conversation : rows) {
                                addConversation(conversation);
                            }

                            filterConversations(
                                    searchInput.getText().toString());
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            conversationsStatus.setText(
                                    "تعذر تحميل المحادثات. حاول لاحقًا.");
                        });
                    }
                });
    }

    private void addConversation(Conversation conversation) {
        LinearLayout wrapper = new LinearLayout(this);
        wrapper.setOrientation(LinearLayout.VERTICAL);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(12), 0, dp(12));

        TextView avatar = text(
                firstLetter(conversation.title), 21, accent, true);
        avatar.setGravity(Gravity.CENTER);
        avatar.setBackground(round(input, dp(28)));

        row.addView(
                avatar,
                new LinearLayout.LayoutParams(dp(52), dp(52)));

        LinearLayout details = new LinearLayout(this);
        details.setOrientation(LinearLayout.VERTICAL);
        details.setPadding(dp(12), 0, dp(8), 0);

        TextView name = text(
                safeTitle(conversation.title), 16, ink, true);
        details.addView(name);

        TextView type = text(
                conversation.direct ? "محادثة خاصة" : "مجموعة",
                12, muted, false);
        type.setPadding(0, dp(5), 0, 0);
        details.addView(type);

        row.addView(
                details,
                new LinearLayout.LayoutParams(0, -2, 1));

        TextView arrow = text("‹", 28, muted, false);
        row.addView(arrow);

        View line = new View(this);
        line.setBackgroundColor(divider);

        wrapper.addView(row);
        wrapper.addView(
                line,
                new LinearLayout.LayoutParams(-1, dp(1)));

        wrapper.setTag(safeTitle(conversation.title));

        conversationsList.addView(wrapper);
        conversationRows.add(wrapper);

        row.setOnClickListener(v -> {
            if (conversation.id == null
                    || conversation.id.trim().isEmpty()) {
                showNotice(
                        "تعذر فتح المحادثة لأن معرّفها غير صالح.");
                return;
            }

            Intent intent = new Intent(this, ChatActivity.class);
            intent.putExtra(
                    ChatActivity.EXTRA_CONVERSATION_ID,
                    conversation.id);
            intent.putExtra(
                    ChatActivity.EXTRA_CONVERSATION_TITLE,
                    safeTitle(conversation.title));

            startActivity(intent);
        });
    }

    private void loadFriends() {
        if (loadingFriends) {
            return;
        }

        loadingFriends = true;

        container.friendRequests.listFriends(
                new SupabaseFriendRequestRepository.Callback<List<Friend>>() {
                    @Override
                    public void success(List<Friend> rows) {
                        runOnUiThread(() -> {
                            loadingFriends = false;

                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            friendsList.removeAllViews();
                            friendRows.clear();

                            if (rows == null || rows.isEmpty()) {
                                friendsStatus.setVisibility(View.VISIBLE);
                                friendsStatus.setText(
                                        "لا يوجد أصدقاء بعد. "
                                                + "اضغط «إضافة أصدقاء» للبحث عنهم.");
                                return;
                            }

                            friendsStatus.setVisibility(View.GONE);

                            for (Friend friend : rows) {
                                if (friend != null) {
                                    addFriend(friend);
                                }
                            }

                            filterConversations(
                                    searchInput.getText().toString());
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> {
                            loadingFriends = false;

                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            friendsList.removeAllViews();
                            friendRows.clear();
                            friendsStatus.setVisibility(View.VISIBLE);
                            friendsStatus.setText(
                                    "تعذر تحميل الأصدقاء. حاول لاحقًا.");
                        });
                    }
                });
    }

    private void addFriend(Friend friend) {
        LinearLayout wrapper = new LinearLayout(this);
        wrapper.setOrientation(LinearLayout.VERTICAL);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(12), 0, dp(12));

        TextView avatar = text(
                firstLetter(friend.displayName), 21, accent, true);
        avatar.setGravity(Gravity.CENTER);
        avatar.setBackground(round(input, dp(28)));

        row.addView(
                avatar,
                new LinearLayout.LayoutParams(dp(52), dp(52)));

        LinearLayout details = new LinearLayout(this);
        details.setOrientation(LinearLayout.VERTICAL);
        details.setPadding(dp(12), 0, dp(8), 0);

        TextView name = text(friend.displayName, 16, ink, true);
        details.addView(name);

        TextView sub = text(
                friend.username.isEmpty()
                        ? "صديق"
                        : "@" + friend.username,
                12, muted, false);
        sub.setPadding(0, dp(5), 0, 0);
        details.addView(sub);

        row.addView(
                details,
                new LinearLayout.LayoutParams(0, -2, 1));

        TextView arrow = text("‹", 28, muted, false);
        row.addView(arrow);

        View line = new View(this);
        line.setBackgroundColor(divider);

        wrapper.addView(row);
        wrapper.addView(
                line,
                new LinearLayout.LayoutParams(-1, dp(1)));

        wrapper.setTag(friend.displayName + " " + friend.username);

        friendsList.addView(wrapper);
        friendRows.add(wrapper);

        row.setOnClickListener(v -> openFriendChat(friend, row));
    }

    private void openFriendChat(Friend friend, View row) {
        if (openingChat) {
            return;
        }

        if (friend.id == null || friend.id.trim().isEmpty()) {
            showNotice("معرّف الصديق غير متاح. حدّث الشاشة وحاول مجددًا.");
            return;
        }

        openingChat = true;
        row.setAlpha(0.5f);

        container.chats.openDirectConversation(
                friend.id,
                new ChatRepository.Callback<Conversation>() {
                    @Override
                    public void success(Conversation conversation) {
                        runOnUiThread(() -> {
                            openingChat = false;
                            row.setAlpha(1f);

                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            if (conversation == null
                                    || conversation.id == null
                                    || conversation.id.trim().isEmpty()) {
                                showNotice(
                                        "لم تُرجع قاعدة البيانات محادثة صالحة.");
                                return;
                            }

                            String title =
                                    conversation.title == null
                                            || conversation.title.trim().isEmpty()
                                    ? friend.displayName
                                    : conversation.title.trim();

                            Intent intent = new Intent(
                                    MainActivity.this,
                                    ChatActivity.class);
                            intent.putExtra(
                                    ChatActivity.EXTRA_CONVERSATION_ID,
                                    conversation.id);
                            intent.putExtra(
                                    ChatActivity.EXTRA_CONVERSATION_TITLE,
                                    title);

                            startActivity(intent);
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> {
                            openingChat = false;
                            row.setAlpha(1f);

                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            showNotice(
                                    "تعذر فتح المحادثة. تأكد من الاتصال "
                                            + "ومن تنفيذ إعداد SQL في Supabase، "
                                            + "ثم حاول مجددًا.");
                        });
                    }
                });
    }

    private void showNotice(String message) {
        new AlertDialog.Builder(this)
                .setMessage(message)
                .setPositiveButton("حسنًا", null)
                .show();
    }

    private void open(Class<? extends Activity> destination) {
        startActivity(new Intent(this, destination));
    }

    private String firstLetter(String value) {
        String safe = safeTitle(value);
        return safe.substring(0, 1);
    }

    private String safeTitle(String value) {
        if (value == null || value.trim().isEmpty()) {
            return "محادثة";
        }

        return value.trim();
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

    private int dp(float value) {
        return (int) (value * getResources()
                .getDisplayMetrics().density + 0.5f);
    }
            }

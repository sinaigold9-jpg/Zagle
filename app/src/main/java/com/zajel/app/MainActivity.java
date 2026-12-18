package com.zajel.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.zajel.app.core.AppContainer;
import com.zajel.app.core.NetworkStatus;
import com.zajel.app.data.ChatRepository;
import com.zajel.app.data.LocalChatCache;
import com.zajel.app.data.SupabaseFriendRequestRepository;
import com.zajel.app.data.SupabaseMessageRequestRepository;
import com.zajel.app.domain.Conversation;
import com.zajel.app.domain.Friend;
import com.zajel.app.domain.Profile;
import com.zajel.app.domain.UserSession;
import com.zajel.app.ui.AvatarLoader;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class MainActivity extends BaseActivity {

    private AppContainer container;
    private LocalChatCache chatCache;

    private ScrollView homeScroll;
    private LinearLayout friendsList;
    private LinearLayout iconsRow;
    private LinearLayout searchRow;
    private TextView friendsStatus;
    private EditText searchInput;
    private TextView clearSearch;

    // الدرج الجانبي
    private View drawerScrim;
    private LinearLayout drawerPanel;
    private ImageView drawerAvatarImage;
    private TextView drawerAvatarInitial;
    private TextView drawerName;
    private TextView drawerUser;
    private TextView messageRequestsItem;
    private int drawerWidth;
    private boolean drawerOpen;

    private boolean homeReady;
    private boolean loadingFriends;
    private boolean openingChat;

    private final List<View> friendRows = new ArrayList<>();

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
        chatCache = new LocalChatCache(this);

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

        // إعادة التحميل عند كل عودة ليظهر الأصدقاء الجدد فورًا.
        if (homeReady) {
            loadFriends();
            refreshDrawerHeader();
            refreshMessageRequestsCount();
        }
    }

    @Override
    public void onBackPressed() {
        if (drawerOpen) {
            closeDrawer();
            return;
        }

        super.onBackPressed();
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

    private String currentUserId() {
        UserSession session = container.auth.current();
        return session == null ? "" : session.userId;
    }

    private void showHome() {
        FrameLayout screen = new FrameLayout(this);
        screen.setBackgroundColor(background);

        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(background);

        screen.addView(page, new FrameLayout.LayoutParams(-1, -1));

        // الشريط العلوي: حاوية رأسية تحتوي صف الأزرار وصف البحث.
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setBackgroundColor(surface);

        // صف الأزرار: 4 أزرار بوزن متساوٍ تتوزع على كامل العرض.
        iconsRow = new LinearLayout(this);
        iconsRow.setOrientation(LinearLayout.HORIZONTAL);
        iconsRow.setGravity(Gravity.CENTER_VERTICAL);
        iconsRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        iconsRow.setPadding(dp(6), dp(6), dp(6), dp(6));

        HeaderIconView menu = new HeaderIconView("menu", "القائمة");
        menu.setOnClickListener(this::showNavigationMenu);
        addHeaderButton(iconsRow, menu);

        HeaderIconView searchButton =
                new HeaderIconView("search", "بحث");
        searchButton.setOnClickListener(v -> openSearch());
        addHeaderButton(iconsRow, searchButton);

        HeaderIconView notificationsButton =
                new HeaderIconView("bell", "الإشعارات");
        notificationsButton.setOnClickListener(v ->
                open(NotificationsActivity.class));
        addHeaderButton(iconsRow, notificationsButton);

        HeaderIconView requestsButton =
                new HeaderIconView("addfriend", "طلبات الصداقة");
        requestsButton.setOnClickListener(v ->
                open(FriendRequestsActivity.class));
        addHeaderButton(iconsRow, requestsButton);

        header.addView(iconsRow, new LinearLayout.LayoutParams(-1, -2));

        // صف البحث: مخفي حتى يضغط المستخدم على زر البحث.
        searchRow = new LinearLayout(this);
        searchRow.setOrientation(LinearLayout.HORIZONTAL);
        searchRow.setGravity(Gravity.CENTER_VERTICAL);
        searchRow.setPadding(dp(10), dp(6), dp(10), dp(6));
        searchRow.setVisibility(View.GONE);

        searchInput = new EditText(this);
        searchInput.setSingleLine(true);
        searchInput.setTextSize(15);
        searchInput.setHint("ابحث في الأصدقاء");
        searchInput.setHintTextColor(muted);
        searchInput.setTextColor(ink);
        searchInput.setBackground(round(input, dp(16)));
        searchInput.setPadding(dp(14), 0, dp(14), 0);
        searchInput.setImeOptions(EditorInfo.IME_ACTION_SEARCH);

        searchRow.addView(searchInput,
                new LinearLayout.LayoutParams(0, dp(42), 1f));

        clearSearch = text("إغلاق", 13, accent, true);
        clearSearch.setGravity(Gravity.CENTER);
        clearSearch.setSingleLine(true);
        clearSearch.setPadding(dp(12), 0, dp(12), 0);
        searchRow.addView(clearSearch,
                new LinearLayout.LayoutParams(-2, dp(42)));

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
                    CharSequence s, int start, int count, int after) { }

            @Override
            public void onTextChanged(
                    CharSequence s, int start, int before, int count) {
                clearSearch.setText(s.length() == 0 ? "إغلاق" : "مسح");
                filterFriends(s.toString());
            }

            @Override
            public void afterTextChanged(Editable s) { }
        });

        header.addView(searchRow, new LinearLayout.LayoutParams(-1, -2));

        page.addView(header);

        View line = new View(this);
        line.setBackgroundColor(divider);
        page.addView(line, new LinearLayout.LayoutParams(-1, dp(1)));

        homeScroll = new ScrollView(this);
        homeScroll.setFillViewport(false);
        homeScroll.setClipToPadding(false);
        homeScroll.setVerticalScrollBarEnabled(false);

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(0, dp(8), 0, dp(100));

        homeScroll.addView(content);
        page.addView(homeScroll, new LinearLayout.LayoutParams(-1, 0, 1));

        // القسم الرئيسي: الأصدقاء بواجهة المحادثات.
        LinearLayout section = new LinearLayout(this);
        section.setOrientation(LinearLayout.VERTICAL);
        section.setPadding(dp(16), dp(16), dp(16), dp(12));
        section.setBackgroundColor(card);

        LinearLayout sectionHeader = new LinearLayout(this);
        sectionHeader.setGravity(Gravity.CENTER_VERTICAL);
        sectionHeader.setOrientation(LinearLayout.HORIZONTAL);

        TextView sectionTitle = text("الأصدقاء", 21, ink, true);
        sectionHeader.addView(sectionTitle,
                new LinearLayout.LayoutParams(0, -2, 1));

        TextView contactsLink = text("جهات الاتصال  ←", 13, accent, true);
        contactsLink.setPadding(dp(8), dp(4), dp(8), dp(4));
        sectionHeader.addView(contactsLink);
        contactsLink.setOnClickListener(v ->
                open(ContactsActivity.class));

        TextView addFriendsLink = text("إضافة أصدقاء  ←", 13, accent, true);
        addFriendsLink.setPadding(dp(8), dp(4), 0, dp(4));
        sectionHeader.addView(addFriendsLink);
        addFriendsLink.setOnClickListener(v ->
                open(ExploreActivity.class));

        section.addView(sectionHeader);

        friendsStatus = text("جارٍ تحميل الأصدقاء...", 14, muted, false);
        friendsStatus.setPadding(0, dp(18), 0, dp(10));
        section.addView(friendsStatus);

        friendsList = new LinearLayout(this);
        friendsList.setOrientation(LinearLayout.VERTICAL);
        section.addView(friendsList);

        content.addView(section);

        TextView createButton = text("+", 36, accentText, false);
        createButton.setGravity(Gravity.CENTER);
        createButton.setElevation(dp(8));
        createButton.setBackground(round(accent, dp(30)));
        createButton.setContentDescription("إنشاء مجموعة أو غرفة أو قناة");
        createButton.setOnClickListener(v -> showCreateMenu());

        FrameLayout.LayoutParams fabParams =
                new FrameLayout.LayoutParams(
                        dp(58), dp(58), Gravity.BOTTOM | Gravity.END);
        fabParams.setMargins(0, 0, dp(18), dp(22));
        screen.addView(createButton, fabParams);

        // الدرج الجانبي يُضاف أخيرًا ليكون فوق كل شيء.
        buildDrawer(screen);

        setContentView(screen);
    }

    // كل زر بعرض 0 ووزن 1 ليأخذ نفس المساحة بالضبط.
    private void addHeaderButton(LinearLayout row, HeaderIconView button) {
        LinearLayout.LayoutParams params =
                new LinearLayout.LayoutParams(0, dp(46), 1f);
        params.setMargins(dp(2), 0, dp(2), 0);
        row.addView(button, params);
    }

    private void openSearch() {
        iconsRow.setVisibility(View.GONE);
        searchRow.setVisibility(View.VISIBLE);
        searchInput.requestFocus();

        searchInput.post(() -> {
            InputMethodManager keyboard = (InputMethodManager)
                    getSystemService(Context.INPUT_METHOD_SERVICE);
            if (keyboard != null) {
                keyboard.showSoftInput(
                        searchInput, InputMethodManager.SHOW_IMPLICIT);
            }
        });
    }

    private void closeSearch() {
        searchInput.setText("");
        searchRow.setVisibility(View.GONE);
        iconsRow.setVisibility(View.VISIBLE);

        InputMethodManager keyboard = (InputMethodManager)
                getSystemService(Context.INPUT_METHOD_SERVICE);
        if (keyboard != null) {
            keyboard.hideSoftInputFromWindow(
                    searchInput.getWindowToken(), 0);
        }

        filterFriends("");
                          }
        private final class HeaderIconView extends View {

        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final String iconType;

        HeaderIconView(String type, String contentDescription) {
            super(MainActivity.this);
            iconType = type;
            setContentDescription(contentDescription);
            setFocusable(true);
            setClickable(true);
            setBackground(round(surface, dp(12)));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);

            float cx = getWidth() / 2f;
            float cy = getHeight() / 2f;
            float r = dp(10);

            paint.setColor(ink);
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

    // ───────────── الدرج الجانبي ─────────────

    private void buildDrawer(FrameLayout screen) {
        drawerWidth = (int) (getResources()
                .getDisplayMetrics().widthPixels * 0.8f);

        drawerScrim = new View(this);
        drawerScrim.setBackgroundColor(0x66000000);
        drawerScrim.setVisibility(View.GONE);
        drawerScrim.setOnClickListener(v -> closeDrawer());
        screen.addView(drawerScrim, new FrameLayout.LayoutParams(-1, -1));

        drawerPanel = new LinearLayout(this);
        drawerPanel.setOrientation(LinearLayout.VERTICAL);
        drawerPanel.setBackgroundColor(surface);
        drawerPanel.setClickable(true);
        drawerPanel.setElevation(dp(16));
        drawerPanel.setVisibility(View.GONE);
        drawerPanel.setTranslationX(-drawerWidth);

        // رأس الدرج: صورة المستخدم واسمه (يفتح الملف الشخصي).
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.VERTICAL);
        head.setPadding(dp(20), dp(36), dp(20), dp(18));
        head.setBackgroundColor(card);
        head.setClickable(true);
        head.setOnClickListener(v -> {
            closeDrawer();
            open(ProfileActivity.class);
        });

        FrameLayout avatarBox = new FrameLayout(this);
        avatarBox.setBackground(round(input, dp(32)));

        drawerAvatarInitial = text("ز", 26, accent, true);
        drawerAvatarInitial.setGravity(Gravity.CENTER);
        avatarBox.addView(drawerAvatarInitial,
                new FrameLayout.LayoutParams(-1, -1));

        drawerAvatarImage = new ImageView(this);
        avatarBox.addView(drawerAvatarImage,
                new FrameLayout.LayoutParams(-1, -1));

        head.addView(avatarBox, new LinearLayout.LayoutParams(
                dp(64), dp(64)));

        drawerName = text("مستخدم زاجل", 18, ink, true);
        drawerName.setPadding(0, dp(12), 0, 0);
        head.addView(drawerName);

        drawerUser = text("", 13, muted, false);
        drawerUser.setPadding(0, dp(2), 0, 0);
        drawerUser.setVisibility(View.GONE);
        head.addView(drawerUser);

        drawerPanel.addView(head, new LinearLayout.LayoutParams(-1, -2));

        View headLine = new View(this);
        headLine.setBackgroundColor(divider);
        drawerPanel.addView(headLine,
                new LinearLayout.LayoutParams(-1, dp(1)));

        ScrollView itemsScroll = new ScrollView(this);
        itemsScroll.setVerticalScrollBarEnabled(false);

        LinearLayout items = new LinearLayout(this);
        items.setOrientation(LinearLayout.VERTICAL);
        items.setPadding(dp(8), dp(8), dp(8), dp(16));
        itemsScroll.addView(items);

        addDrawerItem(items, "الملف الشخصي", ProfileActivity.class);
        addDrawerItem(items, "استكشاف", ExploreActivity.class);
        addDrawerItem(items, "جهات الاتصال", ContactsActivity.class);
        addMessageRequestsDrawerItem(items);
        addDrawerItem(items, "القنوات", ChannelsActivity.class);
        addDrawerItem(items, "المجموعات", GroupsActivity.class);
        addDrawerItem(items, "النسخ الاحتياطي", BackupActivity.class);
        addDrawerItem(items, "إدارة الملفات", FileManagerActivity.class);

        drawerPanel.addView(itemsScroll,
                new LinearLayout.LayoutParams(-1, 0, 1f));

        // Gravity.LEFT مقصود: الدرج يخرج من الجنب الأيسر بجوار زر القائمة.
        screen.addView(drawerPanel, new FrameLayout.LayoutParams(
                drawerWidth, -1, Gravity.LEFT));

        refreshDrawerHeader();
    }

    private void addDrawerItem(
            LinearLayout parent,
            String label,
            Class<? extends Activity> destination) {

        TextView item = text(label, 16, ink, false);
        item.setGravity(Gravity.CENTER_VERTICAL);
        item.setPadding(dp(16), dp(14), dp(16), dp(14));
        item.setClickable(true);
        item.setFocusable(true);
        item.setOnClickListener(v -> {
            closeDrawer();
            open(destination);
        });

        parent.addView(item, new LinearLayout.LayoutParams(-1, -2));
    }

    /** بند الرسائل من خارج الأصدقاء، وبجانبه عدد الرسائل المعلقة. */
    private void addMessageRequestsDrawerItem(LinearLayout parent) {
        messageRequestsItem = text(
                MessageRequestsActivity.SCREEN_TITLE, 16, ink, false);
        messageRequestsItem.setGravity(Gravity.CENTER_VERTICAL);
        messageRequestsItem.setPadding(dp(16), dp(14), dp(16), dp(14));
        messageRequestsItem.setClickable(true);
        messageRequestsItem.setFocusable(true);
        messageRequestsItem.setOnClickListener(v -> {
            closeDrawer();
            open(MessageRequestsActivity.class);
        });

        parent.addView(messageRequestsItem,
                new LinearLayout.LayoutParams(-1, -2));
    }

    /** يحدّث عدد الرسائل المعلقة بجانب اسم الصفحة في الدرج. */
    private void refreshMessageRequestsCount() {
        container.messageRequests.count(
                new SupabaseMessageRequestRepository.Callback<Integer>() {
                    @Override
                    public void success(Integer total) {
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()
                                    || messageRequestsItem == null) {
                                return;
                            }

                            int count = total == null ? 0 : total;

                            messageRequestsItem.setText(count > 0
                                    ? MessageRequestsActivity.SCREEN_TITLE
                                            + "  (" + count + ")"
                                    : MessageRequestsActivity.SCREEN_TITLE);
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        // العدد اختياري؛ نترك الاسم كما هو عند الفشل.
                    }
                });
    }

    /** يحدّث اسم المستخدم وصورته في رأس الدرج من النسخة المحفوظة. */
    private void refreshDrawerHeader() {
        if (drawerName == null) {
            return;
        }

        Profile profile = container.profiles.cached();

        String name = profile == null
                || profile.displayName.trim().isEmpty()
                ? "مستخدم زاجل"
                : profile.displayName.trim();

        drawerName.setText(name);

        if (profile != null && !profile.username.isEmpty()) {
            drawerUser.setText("@" + profile.username);
            drawerUser.setVisibility(View.VISIBLE);
        } else {
            drawerUser.setVisibility(View.GONE);
        }

        AvatarLoader.get(this).bind(
                drawerAvatarImage,
                drawerAvatarInitial,
                profile == null ? "" : profile.avatarUrl,
                name);
    }

    private void showNavigationMenu(View anchor) {
        openDrawer();
    }

    private void openDrawer() {
        if (drawerOpen) {
            return;
        }

        drawerOpen = true;
        refreshDrawerHeader();

        drawerScrim.setAlpha(0f);
        drawerScrim.setVisibility(View.VISIBLE);
        drawerScrim.animate().alpha(1f).setDuration(200).start();

        drawerPanel.setVisibility(View.VISIBLE);
        drawerPanel.setTranslationX(-drawerWidth);
        drawerPanel.animate().translationX(0).setDuration(220).start();
    }

    private void closeDrawer() {
        if (!drawerOpen) {
            return;
        }

        drawerOpen = false;

        drawerScrim.animate().alpha(0f).setDuration(180)
                .withEndAction(() -> {
                    if (!drawerOpen) {
                        drawerScrim.setVisibility(View.GONE);
                    }
                }).start();

        drawerPanel.animate().translationX(-drawerWidth).setDuration(200)
                .withEndAction(() -> {
                    if (!drawerOpen) {
                        drawerPanel.setVisibility(View.GONE);
                    }
                }).start();
    }

    private void showCreateMenu() {
        String[] choices = {
                "إنشاء مجموعة",
                "إنشاء غرفة",
                "إنشاء قناة",
                "إنشاء بوت"
        };

        showAppMenu("إنشاء جديد", choices, new Runnable[] {
                () -> open(GroupsActivity.class),
                () -> showNotice(
                        "إنشاء الغرف وتحديد إعداداتها سيُستكمل في المرحلة التالية."),
                () -> open(ChannelsActivity.class),
                () -> open(BotCreatorActivity.class)
        });
    }

    private void filterFriends(String query) {
        String needle = query == null ? ""
                : query.trim().toLowerCase(Locale.ROOT);

        for (View view : friendRows) {
            Object tag = view.getTag();
            String title = tag == null ? "" : String.valueOf(tag);

            view.setVisibility(
                    title.toLowerCase(Locale.ROOT).contains(needle)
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

                if (index < actions.length && actions[index] != null) {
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

    // ───────────── الأصدقاء ─────────────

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

                            // نحفظ نسخة محلية لتظهر القائمة بدون إنترنت.
                            chatCache.saveFriends(currentUserId(), rows);

                            renderFriends(rows, false);
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> {
                            loadingFriends = false;

                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            List<Friend> cached =
                                    chatCache.loadFriends(currentUserId());

                            if (cached != null) {
                                renderFriends(cached, true);
                                return;
                            }

                            friendsList.removeAllViews();
                            friendRows.clear();
                            friendsStatus.setVisibility(View.VISIBLE);
                            friendsStatus.setText(
                                    NetworkStatus.isOnline(MainActivity.this)
                                            ? "تعذر تحميل الأصدقاء. حاول لاحقًا."
                                            : "لا يوجد اتصال بالإنترنت. "
                                                    + "ستظهر قائمة الأصدقاء عند عودة الاتصال.");
                        });
                    }
                });
    }

    private void renderFriends(List<Friend> rows, boolean fromCache) {
        friendsList.removeAllViews();
        friendRows.clear();

        friendsStatus.setVisibility(View.VISIBLE);

        if (rows == null || rows.isEmpty()) {
            friendsStatus.setText(
                    "لا يوجد أصدقاء بعد. "
                            + "اضغط «إضافة أصدقاء» للبحث عنهم.");
            return;
        }

        friendsStatus.setText(fromCache
                ? "أصدقاؤك • نسخة محفوظة (بدون اتصال)"
                : "أصدقاؤك");

        for (Friend friend : rows) {
            if (friend != null) {
                addFriend(friend);
            }
        }

        filterFriends(searchInput.getText().toString());
    }

    private void addFriend(Friend friend) {
        LinearLayout wrapper = new LinearLayout(this);
        wrapper.setOrientation(LinearLayout.VERTICAL);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(12), 0, dp(12));

        // الصورة إن وُجدت، وإلا أول حرف من الاسم داخل دائرة.
        FrameLayout avatarBox = new FrameLayout(this);
        avatarBox.setBackground(round(input, dp(26)));

        TextView initial = text(
                firstLetter(friend.displayName), 21, accent, true);
        initial.setGravity(Gravity.CENTER);
        avatarBox.addView(initial,
                new FrameLayout.LayoutParams(-1, -1));

        ImageView image = new ImageView(this);
        avatarBox.addView(image,
                new FrameLayout.LayoutParams(-1, -1));

        AvatarLoader.get(this).bind(
                image, initial, friend.avatarUrl, friend.displayName);

        row.addView(avatarBox,
                new LinearLayout.LayoutParams(dp(52), dp(52)));

        LinearLayout details = new LinearLayout(this);
        details.setOrientation(LinearLayout.VERTICAL);
        details.setPadding(dp(12), 0, dp(8), 0);

        TextView name = text(friend.displayName, 16, ink, true);
        details.addView(name);

        TextView sub = text(
                friend.username.isEmpty()
                        ? "محادثة خاصة"
                        : "@" + friend.username,
                12, muted, false);
        sub.setPadding(0, dp(5), 0, 0);
        details.addView(sub);

        row.addView(details, new LinearLayout.LayoutParams(0, -2, 1));

        TextView arrow = text("‹", 28, muted, false);
        row.addView(arrow);

        View line = new View(this);
        line.setBackgroundColor(divider);

        wrapper.addView(row);
        wrapper.addView(line, new LinearLayout.LayoutParams(-1, dp(1)));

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
                                    MainActivity.this, ChatActivity.class);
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

                            if (!NetworkStatus.isOnline(MainActivity.this)) {
                                showNotice(
                                        "لا يوجد اتصال بالإنترنت. "
                                                + "افتح هذه المحادثة مرة واحدة "
                                                + "بوجود اتصال ليتم حفظها، "
                                                + "وبعدها ستفتح بدون إنترنت.");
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
        return safeTitle(value).substring(0, 1);
    }

    private String safeTitle(String value) {
        if (value == null || value.trim().isEmpty()) {
            return "صديق";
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

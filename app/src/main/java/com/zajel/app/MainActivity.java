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
import android.os.Handler;
import android.os.Looper;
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
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.zajel.app.core.AppContainer;
import com.zajel.app.core.NetworkStatus;
import com.zajel.app.data.ChatRepository;
import com.zajel.app.data.ExploreRepository;
import com.zajel.app.data.CallRepository;
import com.zajel.app.domain.CallInfo;
import com.zajel.app.domain.CallMessage;
import com.zajel.app.domain.Conversation;
import com.zajel.app.domain.ExploreItem;
import com.zajel.app.domain.Profile;
import com.zajel.app.domain.UserSession;
import com.zajel.app.ui.AvatarLoader;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class MainActivity extends BaseActivity {

    private AppContainer container;
private com.zajel.app.ui.PeerRows peerRows;

    private LinearLayout conversationsList;
    private TextView conversationsStatus;
    private EditText searchInput;
    private TextView clearSearch;
    private SwipeRefreshLayout homeSwipeRefresh;
    private LinearLayout iconsRow;
    private LinearLayout searchRow;
    private LinearLayout searchResults;
    private TextView searchResultsStatus;
    private final Handler homeSearchHandler = new Handler(Looper.getMainLooper());
    private Runnable pendingHomeSearch;
    private int homeSearchGeneration;
    private static final long HOME_SEARCH_DEBOUNCE_MS = 300L;
    private static final long INCOMING_CALL_POLL_MS = 2500L;
    private static final long CONVERSATION_POLL_MS = 4000L;
    private final Handler incomingCallHandler =
            new Handler(Looper.getMainLooper());
    private String incomingCallId = "";
    private boolean incomingCallPolling;
    private boolean conversationPolling;

    private View drawerScrim;
    private LinearLayout drawerPanel;
    private ImageView drawerAvatarImage;
    private TextView drawerAvatarInitial;
    private TextView drawerName;
    private TextView drawerUser;

    private int drawerWidth;
    private boolean drawerOpen;
    private boolean homeReady;
    private boolean loadingConversations;

    private final List<View> conversationRows = new ArrayList<>();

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
    protected void onCreate(Bundle state) {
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
        loadConversations();
        startIncomingCallPolling();
        startConversationPolling();
    }

    @Override
    protected void onResume() {
        super.onResume();

        if (homeReady) {
            loadConversations();
            refreshDrawerHeader();
            startIncomingCallPolling();
            startConversationPolling();
        }
    }

    @Override
    protected void onPause() {
        stopIncomingCallPolling();
        stopConversationPolling();
        super.onPause();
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

    private void startIncomingCallPolling() {
        if (incomingCallPolling) {
            return;
        }

        incomingCallPolling = true;
        incomingCallHandler.post(incomingCallPoll);
    }

    private void stopIncomingCallPolling() {
        incomingCallPolling = false;
        incomingCallHandler.removeCallbacks(incomingCallPoll);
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
                                            MainActivity.this,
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
        incomingCallHandler.removeCallbacks(incomingCallPoll);

        if (incomingCallPolling) {
            incomingCallHandler.postDelayed(
                    incomingCallPoll,
                    INCOMING_CALL_POLL_MS);
        }
    }

    private void startConversationPolling() {
        if (conversationPolling) {
            return;
        }

        conversationPolling = true;
        incomingCallHandler.post(conversationPoll);
    }

    private void stopConversationPolling() {
        conversationPolling = false;
        incomingCallHandler.removeCallbacks(conversationPoll);
    }

    private final Runnable conversationPoll = new Runnable() {
        @Override
        public void run() {
            if (!conversationPolling || isFinishing() || isDestroyed()) {
                return;
            }

            loadConversationsQuiet();
            incomingCallHandler.postDelayed(
                    conversationPoll,
                    CONVERSATION_POLL_MS);
        }
    };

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

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setBackgroundColor(surface);

        iconsRow = new LinearLayout(this);
        iconsRow.setOrientation(LinearLayout.HORIZONTAL);
        iconsRow.setGravity(Gravity.CENTER_VERTICAL);
        iconsRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        iconsRow.setPadding(dp(6), dp(6), dp(6), dp(6));

        HeaderIconView menu =
                new HeaderIconView("menu", "القائمة");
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

        HeaderIconView profileButton =
                new HeaderIconView("profile", "الملف الشخصي");
        profileButton.setOnClickListener(v ->
                open(ProfileActivity.class));
        addHeaderButton(iconsRow, profileButton);

        header.addView(
                iconsRow,
                new LinearLayout.LayoutParams(-1, -2));

        searchRow = new LinearLayout(this);
        searchRow.setOrientation(LinearLayout.HORIZONTAL);
        searchRow.setGravity(Gravity.CENTER_VERTICAL);
        searchRow.setPadding(dp(10), dp(6), dp(10), dp(6));
        searchRow.setVisibility(View.GONE);

        searchInput = new EditText(this);
        searchInput.setSingleLine(true);
        searchInput.setTextSize(15);
        searchInput.setHint("ابحث عن أشخاص أو محادثات أو مجموعات...");
        searchInput.setHintTextColor(muted);
        searchInput.setTextColor(ink);
        searchInput.setBackground(round(input, dp(16)));
        searchInput.setPadding(dp(14), 0, dp(14), 0);
        searchInput.setImeOptions(EditorInfo.IME_ACTION_SEARCH);

        searchRow.addView(
                searchInput,
                new LinearLayout.LayoutParams(0, dp(42), 1f));

        clearSearch = text("حذف", 13, accent, true);
        clearSearch.setGravity(Gravity.CENTER);
        clearSearch.setSingleLine(true);
        clearSearch.setPadding(dp(12), 0, dp(12), 0);

        searchRow.addView(
                clearSearch,
                new LinearLayout.LayoutParams(-2, dp(42)));

        clearSearch.setOnClickListener(v -> {
            closeSearch();
        });

        searchInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(
                    CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(
                    CharSequence s, int start, int before, int count) {
                clearSearch.setText("حذف");
                searchHome(s.toString());
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });

        header.addView(
                searchRow,
                new LinearLayout.LayoutParams(-1, -2));

        page.addView(header);

        View line = new View(this);
        line.setBackgroundColor(divider);
        page.addView(
                line,
                new LinearLayout.LayoutParams(-1, dp(1)));

        ScrollView homeScroll = new ScrollView(this);
        homeScroll.setFillViewport(false);
        homeScroll.setClipToPadding(false);
        homeScroll.setVerticalScrollBarEnabled(false);

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(0, dp(8), 0, dp(100));

        homeScroll.addView(content);
        homeSwipeRefresh = new SwipeRefreshLayout(this);
        homeSwipeRefresh.setOnRefreshListener(this::loadConversations);
        homeSwipeRefresh.setColorSchemeColors(accent);
        homeSwipeRefresh.setProgressBackgroundColorSchemeColor(surface);
        homeSwipeRefresh.addView(homeScroll);
        page.addView(
                homeSwipeRefresh,
                new LinearLayout.LayoutParams(-1, 0, 1));

        searchResults = new LinearLayout(this);
        searchResults.setOrientation(LinearLayout.VERTICAL);
        searchResults.setPadding(dp(16), dp(8), dp(16), dp(4));
        searchResults.setVisibility(View.GONE);
        content.addView(searchResults);

        LinearLayout section = new LinearLayout(this);
        section.setOrientation(LinearLayout.VERTICAL);
        section.setPadding(dp(16), dp(16), dp(16), dp(12));
        section.setBackgroundColor(background);

        LinearLayout sectionHeader = new LinearLayout(this);
        sectionHeader.setGravity(Gravity.CENTER_VERTICAL);
        sectionHeader.setOrientation(LinearLayout.HORIZONTAL);

        TextView sectionTitle =
                text("المحادثات", 15, ink, true);

        sectionHeader.addView(
                sectionTitle,
                new LinearLayout.LayoutParams(0, -2, 1));

        section.addView(sectionHeader);

        conversationsStatus =
                text("جارٍ تحميل المحادثات...", 14, muted, false);
        conversationsStatus.setPadding(0, dp(18), 0, dp(10));
        section.addView(conversationsStatus);

        conversationsList = new LinearLayout(this);
        conversationsList.setOrientation(LinearLayout.VERTICAL);
        section.addView(conversationsList);

        content.addView(section);

        TextView createButton = text("+", 36, accentText, false);
        createButton.setGravity(Gravity.CENTER);
        createButton.setElevation(dp(8));
        createButton.setBackground(round(accent, dp(30)));
        createButton.setContentDescription(
                "إنشاء مجموعة أو قناة أو بوت");
        createButton.setOnClickListener(v -> showCreateMenu());

        FrameLayout.LayoutParams fabParams =
                new FrameLayout.LayoutParams(
                        dp(58), dp(58), Gravity.BOTTOM | Gravity.END);
        fabParams.setMargins(0, 0, dp(18), dp(22));
        screen.addView(createButton, fabParams);

        buildDrawer(screen);
        setContentView(screen);
    }

    private void addHeaderButton(
            LinearLayout row, HeaderIconView button) {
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
            InputMethodManager keyboard =
                    (InputMethodManager)
                            getSystemService(Context.INPUT_METHOD_SERVICE);

            if (keyboard != null) {
                keyboard.showSoftInput(
                        searchInput,
                        InputMethodManager.SHOW_IMPLICIT);
            }
        });
    }

    private void closeSearch() {
        searchInput.setText("");
        homeSearchGeneration++;
        if (pendingHomeSearch != null) {
            homeSearchHandler.removeCallbacks(pendingHomeSearch);
            pendingHomeSearch = null;
        }
        if (searchResults != null) {
            searchResults.removeAllViews();
            searchResults.setVisibility(View.GONE);
        }
        searchRow.setVisibility(View.GONE);
        iconsRow.setVisibility(View.VISIBLE);

        InputMethodManager keyboard =
                (InputMethodManager)
                        getSystemService(Context.INPUT_METHOD_SERVICE);

        if (keyboard != null) {
            keyboard.hideSoftInputFromWindow(
                    searchInput.getWindowToken(), 0);
        }

        filterConversations("");
    }

    private void searchHome(String rawQuery) {
        String query = rawQuery == null ? "" : rawQuery.trim();
        int generation = ++homeSearchGeneration;
        if (pendingHomeSearch != null) {
            homeSearchHandler.removeCallbacks(pendingHomeSearch);
            pendingHomeSearch = null;
        }

        filterConversations(query);
        if (searchResults == null) {
            return;
        }
        searchResults.removeAllViews();
        if (query.isEmpty()) {
            searchResults.setVisibility(View.GONE);
            return;
        }

        searchResults.setVisibility(View.VISIBLE);
        searchResultsStatus = text("جارٍ البحث...", 14, muted, false);
        searchResults.addView(searchResultsStatus);
        pendingHomeSearch = () -> {
            if (generation != homeSearchGeneration || isFinishing() || isDestroyed()) {
                return;
            }
            container.explore.search(query, new ExploreRepository.Callback<List<ExploreItem>>() {
                @Override
                public void success(List<ExploreItem> rows) {
                    runOnUiThread(() -> {
                        if (isFinishing() || isDestroyed()
                                || generation != homeSearchGeneration
                                || !query.equals(searchInput.getText().toString().trim())) {
                            return;
                        }
                        searchResults.removeAllViews();
                        if (matchesBotFather(query)) {
                            addBotFatherResult();
                        }
                        if (rows != null) {
                            for (ExploreItem item : rows) {
                                if (item == null) continue;
                                if ("room".equalsIgnoreCase(item.type)) continue;
                                if ("bot".equalsIgnoreCase(item.type)) continue;
                                if ("user".equalsIgnoreCase(item.type)) {
                                    addHomeUserResult(item);
                                } else {
                                    addHomePublicResult(item);
                                }
                            }
                        }
                        if (searchResults.getChildCount() == 0) {
                            searchResults.addView(text("لا توجد نتائج مطابقة.", 14, muted, false));
                        }
                    });
                }

                @Override
                public void error(Exception error) {
                    runOnUiThread(() -> {
                        if (isFinishing() || isDestroyed()
                                || generation != homeSearchGeneration) return;
                        searchResults.removeAllViews();
                        if (matchesBotFather(query)) {
                            addBotFatherResult();
                        } else {
                            searchResults.addView(text("تعذر البحث. حاول مرة أخرى.", 14, muted, false));
                        }
                    });
                }
            });
        };
        homeSearchHandler.postDelayed(pendingHomeSearch, HOME_SEARCH_DEBOUNCE_MS);
    }
    
    private void addHomeUserResult(ExploreItem item) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(12), dp(10), dp(12), dp(10));
        row.setBackgroundColor(background);

        FrameLayout avatar = new FrameLayout(this);
        avatar.setBackground(round(input, dp(26)));
        String title = safeTitle(item.title);
        TextView initial = text(firstLetter(title), 20, accent, true);
        initial.setGravity(Gravity.CENTER);
        avatar.addView(initial, new FrameLayout.LayoutParams(-1, -1));
        ImageView image = new ImageView(this);
        avatar.addView(image, new FrameLayout.LayoutParams(-1, -1));
        AvatarLoader.get(this).bind(image, initial, item.avatarUrl, title);
        row.addView(avatar, new LinearLayout.LayoutParams(dp(48), dp(48)));

        LinearLayout details = new LinearLayout(this);
        details.setOrientation(LinearLayout.VERTICAL);
        details.setPadding(dp(10), 0, dp(8), 0);
        details.addView(text(title, 15, ink, true));
        String description = item.description == null ? "" : item.description.trim();
        if (!description.isEmpty()) {
            TextView sub = text(description, 12, muted, false);
            sub.setMaxLines(2);
            details.addView(sub);
        }
        row.addView(details, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView message = text("مراسلة", 13, accentText, true);
        message.setGravity(Gravity.CENTER);
        message.setPadding(dp(12), dp(9), dp(12), dp(9));
        message.setBackground(round(accent, dp(10)));
        row.addView(message, new LinearLayout.LayoutParams(-2, -2));
        message.setOnClickListener(v -> openHomeDirectChat(item, message));
        row.setOnClickListener(v ->
                startActivity(ProfileActivity.forUser(this, item)));

        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(8);
        searchResults.addView(row, params);
    }

    private void addHomePublicResult(ExploreItem item) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(dp(12), dp(10), dp(12), dp(10));
        row.setBackgroundColor(background);
        String title = safeTitle(item.title);
        row.addView(text(title, 15, ink, true));
        row.addView(text(homeSearchTypeLabel(item.type), 12, accent, true));
        if (item.description != null && !item.description.trim().isEmpty()) {
            TextView detail = text(item.description.trim(), 13, muted, false);
            detail.setMaxLines(3);
            row.addView(detail);
        }
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(8);
        searchResults.addView(row, params);
    }
    
    private String homeSearchTypeLabel(String type) {
        if (type == null) return "محتوى عام";
        switch (type.toLowerCase(Locale.ROOT)) {
            case "group": return "مجموعة";
            case "bot": return "بوت";
            case "channel": return "قناة";
            default: return "محتوى عام";
        }
    }

    private void openHomeDirectChat(ExploreItem item, TextView action) {
        if (item == null || item.ownerId == null || item.ownerId.trim().isEmpty()) {
            showNotice("تعذر فتح المحادثة. حدّث النتائج وحاول مرة أخرى.");
            return;
        }
        action.setEnabled(false);
        container.chats.openDirectConversation(item.ownerId,
                new ChatRepository.Callback<Conversation>() {
                    @Override
                    public void success(Conversation conversation) {
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) return;
                            action.setEnabled(true);
                            if (conversation == null || conversation.id == null
                                    || conversation.id.trim().isEmpty()) {
                                showNotice("تعذر فتح المحادثة. حاول مرة أخرى.");
                                return;
                            }
                            Intent intent = new Intent(MainActivity.this, ChatActivity.class);
                            intent.putExtra(ChatActivity.EXTRA_CONVERSATION_ID, conversation.id);
                            intent.putExtra(ChatActivity.EXTRA_CONVERSATION_TITLE,
                                    safeTitle(conversation.title));
                            startActivity(intent);
                        });
                    }
                    
                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) return;
                            action.setEnabled(true);
                            showNotice(directChatErrorMessage(error));
                        });
                    }
                });
    }

    private boolean matchesBotFather(String query) {
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        if (q.startsWith("@")) q = q.substring(1);
        if (q.length() < 2) return false;
        return "zagl.bot".contains(q) || q.contains("zagl")
                || q.contains("زاجل");
    }
    
    private void addBotFatherResult() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(12), dp(10), dp(12), dp(10));
        row.setBackgroundColor(background);

        FrameLayout avatar = new FrameLayout(this);
        avatar.setBackground(round(input, dp(26)));
        TextView initial = text("Z", 20, accent, true);
        initial.setGravity(Gravity.CENTER);
        avatar.addView(initial, new FrameLayout.LayoutParams(-1, -1));
        row.addView(avatar, new LinearLayout.LayoutParams(dp(48), dp(48)));

        LinearLayout details = new LinearLayout(this);
        details.setOrientation(LinearLayout.VERTICAL);
        details.setPadding(dp(10), 0, dp(8), 0);
        details.addView(text("Zagl.bot", 15, ink, true));
        details.addView(text("@Zagl.bot • بوت إنشاء البوتات", 12, muted, false));
        row.addView(details, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView open = text("فتح", 13, accentText, true);
        open.setGravity(Gravity.CENTER);
        open.setPadding(dp(12), dp(9), dp(12), dp(9));
        open.setBackground(round(accent, dp(10)));
        row.addView(open, new LinearLayout.LayoutParams(-2, -2));

        View.OnClickListener go = v ->
                startActivity(BotChatActivity.botFather(this));
        open.setOnClickListener(go);
        row.setOnClickListener(go);

        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(8);
        searchResults.addView(row, params);
    }
    
    private String directChatErrorMessage(Exception error) {
        if (!NetworkStatus.isOnline(this)) {
            return "لا يوجد اتصال بالإنترنت.";
        }
        String text = error == null || error.getMessage() == null
                ? "" : error.getMessage();
        if (text.contains("not allowed") || text.contains("user_blocks")) {
            return "لا يمكن مراسلة هذا المستخدم.";
        }
        if (text.contains("Authentication") || text.contains("JWT")
                || text.contains("Not signed in") || text.contains("401")) {
            return "انتهت الجلسة. سجّل الدخول مجددًا.";
        }
        return "تعذر فتح المحادثة الآن. حاول بعد قليل.";
    }

    @Override
    protected void onDestroy() {
        stopIncomingCallPolling();
        stopConversationPolling();
        homeSearchGeneration++;
        if (pendingHomeSearch != null) {
            homeSearchHandler.removeCallbacks(pendingHomeSearch);
            pendingHomeSearch = null;
        }
                homeSearchHandler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
    
    private final class HeaderIconView extends View {

        private final Paint paint =
                new Paint(Paint.ANTI_ALIAS_FLAG);
        private final String iconType;

        HeaderIconView(String type, String description) {
            super(MainActivity.this);
            iconType = type;
            setContentDescription(description);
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
                            cx + r * 0.78f, cy + r * 0.52f,
                            paint);
                    canvas.drawArc(
                            cx - r * 0.28f, cy + r * 0.42f,
                            cx + r * 0.28f, cy + r * 0.88f,
                            0, 180, false, paint);
                    break;

                case "search":
                    canvas.drawCircle(
                            cx - r * 0.16f, cy - r * 0.16f,
                            r * 0.58f, paint);
                    canvas.drawLine(
                            cx + r * 0.28f, cy + r * 0.28f,
                            cx + r * 0.83f, cy + r * 0.83f,
                            paint);
                    break;

                case "menu":
                    canvas.drawLine(
                            cx - r * 0.8f, cy - r * 0.55f,
                            cx + r * 0.8f, cy - r * 0.55f,
                            paint);
                    canvas.drawLine(
                            cx - r * 0.8f, cy,
                            cx + r * 0.8f, cy,
                            paint);
                    canvas.drawLine(
                            cx - r * 0.8f, cy + r * 0.55f,
                            cx + r * 0.8f, cy + r * 0.55f,
                            paint);
                    break;

                case "profile":
                    canvas.drawCircle(cx, cy - r * 0.32f, r * 0.34f, paint);
                    canvas.drawArc(
                            cx - r * 0.72f, cy - r * 0.05f,
                            cx + r * 0.72f, cy + r * 1.12f,
                            180, 180, false, paint);
                    break;

                case "explore":
                    canvas.drawCircle(
                            cx - r * 0.2f, cy - r * 0.2f,
                            r * 0.65f, paint);
                    canvas.drawLine(
                            cx + r * 0.25f, cy + r * 0.25f,
                            cx + r * 0.85f, cy + r * 0.85f,
                            paint);
                    break;

                default:
                    canvas.drawCircle(cx, cy, r * 0.65f, paint);
                    break;
            }
            
            paint.setStyle(Paint.Style.FILL);
        }
    }
    
    private void stopHomeRefreshing() {
        if (homeSwipeRefresh != null) {
            homeSwipeRefresh.setRefreshing(false);
        }
    }

    private void loadConversationsQuiet() {
        if (loadingConversations || conversationsList == null) {
            return;
        }

        loadingConversations = true;

        container.chats.conversations(
                new ChatRepository.Callback<List<Conversation>>() {
                    @Override
                    public void success(List<Conversation> rows) {
                        runOnUiThread(() -> {
                            loadingConversations = false;

                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            stopHomeRefreshing();
                            renderConversations(rows);
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> {
                            loadingConversations = false;
                            stopHomeRefreshing();
                        });
                    }
                });
    }

    private void loadConversations() {
        if (loadingConversations || conversationsList == null) {
            stopHomeRefreshing();
            return;
        }

        List<Conversation> cached =
                container.chats.cachedConversations();
        if (cached != null && !cached.isEmpty()) {
            renderConversations(cached);
        }

        loadingConversations = true;
        conversationsStatus.setVisibility(View.VISIBLE);
        conversationsStatus.setText("جارٍ تحميل المحادثات...");

        container.chats.conversations(
                new ChatRepository.Callback<List<Conversation>>() {
                    @Override
                    public void success(List<Conversation> rows) {
                        runOnUiThread(() -> {
                            loadingConversations = false;
                            stopHomeRefreshing();

                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            renderConversations(rows);
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> {
                            loadingConversations = false;
                            stopHomeRefreshing();

                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            List<Conversation> cachedRows =
                                    container.chats.cachedConversations();
                            if (cachedRows != null && !cachedRows.isEmpty()) {
                                renderConversations(cachedRows);
                            } else {
                                conversationsList.removeAllViews();
                                conversationRows.clear();
                                conversationsStatus.setVisibility(View.GONE);
                            }
                        });
                    }
                });
    }

    private void renderConversations(List<Conversation> rows) {
        conversationsList.removeAllViews();
        conversationRows.clear();

        conversationsStatus.setOnClickListener(null);
        conversationsStatus.setVisibility(View.VISIBLE);

        if (rows == null || rows.isEmpty()) {
            conversationsStatus.setText(
                    "لا توجد محادثات حتى الآن. "
                            + "اكتشف الأشخاص وابدأ محادثة جديدة.");
            return;
        }

        conversationsStatus.setText("محادثاتك");

        for (Conversation conversation : rows) {
            if (conversation != null
                    && conversation.id != null
                    && !conversation.id.trim().isEmpty()) {
                addConversation(conversation);
            }
        }

        if (conversationRows.isEmpty()) {
            conversationsStatus.setText(
                    "لا توجد محادثات حتى الآن. "
                            + "اكتشف الأشخاص وابدأ محادثة جديدة.");
            return;
        }

        filterConversations(searchInput.getText().toString());
    }

    private void addConversation(Conversation conversation) {
        LinearLayout wrapper = new LinearLayout(this);
        wrapper.setOrientation(LinearLayout.VERTICAL);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(12), 0, dp(12));
        row.setBackgroundColor(background);
        row.setClickable(true);
        row.setFocusable(true);

        FrameLayout avatarBox = new FrameLayout(this);
        avatarBox.setBackground(round(input, dp(28)));

        String title = safeTitle(conversation.title);

        TextView initial = text(
                firstLetter(title), 21, accent, true);
        initial.setGravity(Gravity.CENTER);

        avatarBox.addView(
                initial,
                new FrameLayout.LayoutParams(-1, -1));

        ImageView avatarImage = new ImageView(this);
        avatarImage.setScaleType(ImageView.ScaleType.CENTER_CROP);
        avatarImage.setVisibility(View.GONE);
        avatarBox.addView(
                avatarImage,
                new FrameLayout.LayoutParams(-1, -1));

        AvatarLoader.get(this).bind(
                avatarImage,
                initial,
                conversation.peerAvatar,
                title);

        row.addView(
                avatarBox,
                new LinearLayout.LayoutParams(dp(52), dp(52)));

        LinearLayout details = new LinearLayout(this);
        details.setOrientation(LinearLayout.VERTICAL);
        details.setPadding(dp(12), 0, dp(8), 0);

        TextView name = text(title, 16, ink, true);
        details.addView(name);

        String preview = conversation.lastMessage;

        if (preview == null || preview.trim().isEmpty()) {
            preview = conversation.direct
                    ? "محادثة خاصة"
                    : "محادثة جماعية";
        }

        // سجل مكالمة: نعرض ملخصًا مقروءًا بدل النص الخام.
        CallMessage callPreview = CallMessage.parse(preview);

        if (callPreview != null) {
            preview = callPreview.preview();
        }

        TextView sub = text(preview, 13, muted, false);
        sub.setMaxLines(2);
        details.addView(sub);

        row.addView(
                details,
                new LinearLayout.LayoutParams(0, -2, 1f));

        TextView arrow = text("‹", 28, muted, false);
        row.addView(arrow);

        View line = new View(this);
        line.setBackgroundColor(divider);

        wrapper.addView(row);
        wrapper.addView(
                line,
                new LinearLayout.LayoutParams(-1, dp(1)));

        wrapper.setTag(title + " " + preview);

        conversationsList.addView(wrapper);
        conversationRows.add(wrapper);

        row.setOnClickListener(v -> openConversation(conversation));
    if (peerRows == null) {
    peerRows = new com.zajel.app.ui.PeerRows(this);
}

peerRows.bind(conversation.id, wrapper, avatarBox,
        initial, name, preview);
    }

    private void openConversation(Conversation conversation) {
        if (conversation == null
                || conversation.id == null
                || conversation.id.trim().isEmpty()) {
            showNotice("تعذر فتح المحادثة.");
            return;
        }

        Intent intent = new Intent(this, ChatActivity.class);
        intent.putExtra(
                ChatActivity.EXTRA_CONVERSATION_ID,
                conversation.id);
        intent.putExtra(
                ChatActivity.EXTRA_CONVERSATION_TITLE,
                safeTitle(conversation.title));
        intent.putExtra(
                ChatActivity.EXTRA_PEER_AVATAR,
                conversation.peerAvatar);
        intent.putExtra(
                ChatActivity.EXTRA_PEER_NAME,
                safeTitle(conversation.title));

        startActivity(intent);
    }

    private void filterConversations(String query) {
        if (conversationRows == null) {
            return;
        }

        String needle = query == null
                ? ""
                : query.trim().toLowerCase(Locale.ROOT);

        int visible = 0;

        for (View view : conversationRows) {
            Object tag = view.getTag();
            String value = tag == null
                    ? ""
                    : String.valueOf(tag);

            boolean matches = value.toLowerCase(Locale.ROOT)
                    .contains(needle);

            view.setVisibility(matches ? View.VISIBLE : View.GONE);

            if (matches) {
                visible++;
            }
        }

        if (!conversationRows.isEmpty()) {
            conversationsStatus.setVisibility(
                    visible == 0 ? View.VISIBLE : View.GONE);

            if (visible == 0) {
                conversationsStatus.setText(
                        "لا توجد محادثات مطابقة للبحث.");
            }
        }
    }
    
    private void buildDrawer(FrameLayout screen) {
        drawerWidth = (int) (
                getResources().getDisplayMetrics().widthPixels * 0.58f);

        drawerScrim = new View(this);
        drawerScrim.setBackgroundColor(0x66000000);
        drawerScrim.setVisibility(View.GONE);
        drawerScrim.setOnClickListener(v -> closeDrawer());

        screen.addView(
                drawerScrim,
                new FrameLayout.LayoutParams(-1, -1));

        drawerPanel = new LinearLayout(this);
        drawerPanel.setOrientation(LinearLayout.VERTICAL);
        drawerPanel.setBackgroundColor(surface);
        drawerPanel.setClickable(true);
        drawerPanel.setElevation(dp(16));
        drawerPanel.setVisibility(View.GONE);
        drawerPanel.setTranslationX(-drawerWidth);

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.VERTICAL);
        head.setPadding(dp(16), dp(24), dp(16), dp(12));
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

        avatarBox.addView(
                drawerAvatarInitial,
                new FrameLayout.LayoutParams(-1, -1));

        drawerAvatarImage = new ImageView(this);

        avatarBox.addView(
                drawerAvatarImage,
                new FrameLayout.LayoutParams(-1, -1));

        head.addView(
                avatarBox,
                new LinearLayout.LayoutParams(dp(56), dp(56)));

        drawerName = text("مستخدم زاجل", 18, ink, true);
        drawerName.setPadding(0, dp(12), 0, 0);
        head.addView(drawerName);

        drawerUser = text("", 13, muted, false);
        drawerUser.setPadding(0, dp(2), 0, 0);
        drawerUser.setVisibility(View.GONE);
        head.addView(drawerUser);

        drawerPanel.addView(
                head,
                new LinearLayout.LayoutParams(-1, -2));

        View headLine = new View(this);
        headLine.setBackgroundColor(divider);

        drawerPanel.addView(
                headLine,
                new LinearLayout.LayoutParams(-1, dp(1)));

        ScrollView itemsScroll = new ScrollView(this);
        itemsScroll.setVerticalScrollBarEnabled(false);

        LinearLayout items = new LinearLayout(this);
        items.setOrientation(LinearLayout.VERTICAL);
        items.setPadding(dp(8), dp(8), dp(8), dp(16));

        itemsScroll.addView(items);

        addDrawerItem(items, "المحادثات", MainActivity.class);
        addDrawerItem(items, "جهات الاتصال", ContactsActivity.class);
        addDrawerItem(items, "القنوات", ChannelsActivity.class);
        addDrawerItem(items, "المجموعات", GroupsActivity.class);
        addDrawerItem(items, "النسخ الاحتياطي", BackupActivity.class);
        addDrawerItem(items, "إدارة الملفات", FileManagerActivity.class);

        drawerPanel.addView(
                itemsScroll,
                new LinearLayout.LayoutParams(-1, 0, 1f));

        screen.addView(
                drawerPanel,
                new FrameLayout.LayoutParams(
                        drawerWidth, -1, Gravity.LEFT));

        refreshDrawerHeader();
    }

    private void addDrawerItem(
            LinearLayout parent,
            String label,
            Class<? extends Activity> destination) {

        TextView item = text(label, 16, ink, false);
        item.setGravity(Gravity.CENTER_VERTICAL);
        item.setPadding(dp(14), dp(12), dp(14), dp(12));
        item.setClickable(true);
        item.setFocusable(true);

        item.setOnClickListener(v -> {
            closeDrawer();

            if (destination != MainActivity.class) {
                open(destination);
            }
        });

        parent.addView(
                item,
                new LinearLayout.LayoutParams(-1, -2));
    }

    private void refreshDrawerHeader() {
        if (drawerName == null || container == null) {
            return;
        }

        Profile profile = container.profiles.cached();

        String name = profile == null
                || profile.displayName == null
                || profile.displayName.trim().isEmpty()
                ? "مستخدم زاجل"
                : profile.displayName.trim();

        drawerName.setText(name);

        if (profile != null
                && profile.username != null
                && !profile.username.trim().isEmpty()) {
            drawerUser.setText("@" + profile.username.trim());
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
        drawerScrim.animate()
                .alpha(1f)
                .setDuration(200)
                .start();

        drawerPanel.setVisibility(View.VISIBLE);
        drawerPanel.setTranslationX(-drawerWidth);
        drawerPanel.animate()
                .translationX(0)
                .setDuration(220)
                .start();
    }

    private void closeDrawer() {
        if (!drawerOpen) {
            return;
        }

        drawerOpen = false;

        drawerScrim.animate()
                .alpha(0f)
                .setDuration(180)
                .withEndAction(() -> {
                    if (!drawerOpen) {
                        drawerScrim.setVisibility(View.GONE);
                    }
                })
                .start();

        drawerPanel.animate()
                .translationX(-drawerWidth)
                .setDuration(200)
                .withEndAction(() -> {
                    if (!drawerOpen) {
                        drawerPanel.setVisibility(View.GONE);
                    }
                })
                .start();
    }

    private void showCreateMenu() {
        String[] choices = {
                "إنشاء مجموعة",
                "إنشاء قناة",
                "إنشاء بوت"
        };

        showAppMenu(
                "إنشاء جديد",
                choices,
                new Runnable[] {
                        () -> {
                            Intent intent = new Intent(
                                    this, GroupsActivity.class);
                            intent.putExtra(
                                    GroupsActivity.EXTRA_OPEN_CREATE,
                                    true);
                            startActivity(intent);
                        },
                        () -> {
                            Intent intent = new Intent(
                                    this, ChannelsActivity.class);
                            intent.putExtra(
                                    ChannelsActivity.EXTRA_OPEN_CREATE,
                                    true);
                            startActivity(intent);
                        },
                        () -> startActivity(BotChatActivity.botFather(this))
                });
    }

    private void showAppMenu(
            String title,
            String[] labels,
            Runnable[] actions) {

        Dialog dialog = new Dialog(this);

        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(18), dp(18), dp(18), dp(12));
        panel.setBackgroundColor(surface);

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
                    (int) (
                            getResources().getDisplayMetrics().widthPixels
                                    * 0.88f),
                    -2);
        }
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
            return "محادثة";
        }

        return value.trim();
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
        return (int) (
                value * getResources().getDisplayMetrics().density
                        + 0.5f);
    }
}

package com.zajel.app;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.zajel.app.core.AppContainer;
import com.zajel.app.data.ChatRepository;
import com.zajel.app.data.ExploreRepository;
import com.zajel.app.data.SupabaseFriendRequestRepository;
import com.zajel.app.domain.Conversation;
import com.zajel.app.domain.ExploreItem;
import com.zajel.app.domain.PublicAd;
import com.zajel.app.domain.PublicSuggestion;
import com.zajel.app.ui.AvatarLoader;

import java.util.ArrayList;
import java.util.List;

public final class ExploreActivity extends Activity {

    private LinearLayout content;
    private LinearLayout resultsContainer;
    private EditText search;
    private TextView status;
    private AppContainer container;
    private Button findButton;

    private final Handler searchHandler =
            new Handler(Looper.getMainLooper());

    private Runnable pendingSearch;
    private int searchGeneration = 0;

    private static final long SEARCH_DEBOUNCE_MS = 350L;

    private int ink;
    private int muted;
    private int accent;
    private int background;
    private int surface;
    private int cardColor;
    private int dividerColor;
    private int inputColor;
    private int accentText;

    private int dp(float value) {
        return (int) (value * getResources()
                .getDisplayMetrics().density + 0.5f);
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);

        container = ((ZajelApplication) getApplication()).container();

        if (container.auth.current() == null) {
            Intent intent = new Intent(this, AuthActivity.class);
            intent.addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK
                            | Intent.FLAG_ACTIVITY_CLEAR_TASK
            );
            startActivity(intent);
            finish();
            return;
        }

        loadThemeColors();
        render();
        loadPublicContent();
    }

    private void loadThemeColors() {
        ink = getColor(R.color.zajel_ink);
        muted = getColor(R.color.zajel_muted);
        accent = getColor(R.color.zajel_accent);
        background = getColor(R.color.zajel_background);
        surface = getColor(R.color.zajel_surface);
        cardColor = getColor(R.color.zajel_card);
        dividerColor = getColor(R.color.zajel_divider);
        inputColor = getColor(R.color.zajel_input);
        accentText = getColor(R.color.zajel_accent_text);
    }

    @Override
    protected void onResume() {
        super.onResume();

        if (content != null) {
            loadThemeColors();
            content.setBackgroundColor(background);
            refreshThemeColors();
        }
    }

    private void refreshThemeColors() {
        if (content == null) {
            return;
        }

        for (int i = 0; i < content.getChildCount(); i++) {
            View child = content.getChildAt(i);
            if (child instanceof TextView) {
                ((TextView) child).setTextColor(ink);
            }
        }

        // لا تمسح نتائج البحث عند العودة من شاشة المحادثة.
    }

    private void render() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        scroll.setBackgroundColor(background);

        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(20), dp(24), dp(20), dp(24));
        content.setBackgroundColor(background);

        scroll.addView(content, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        setContentView(scroll);

        TextView back = text("‹  رجوع", 17, accent, true);
        back.setPadding(0, 0, 0, dp(12));
        content.addView(back);
        back.setOnClickListener(v -> finish());

        TextView title = text("استكشف", 28, ink, true);
        content.addView(title);

        TextView subtitle = text(
                "ابحث عن المستخدمين والمجموعات والغرف والبوتات",
                15, muted, false
        );
        subtitle.setPadding(0, dp(8), 0, dp(16));
        content.addView(subtitle);

        Button createBot = button("إنشاء بوت جديد");
        LinearLayout.LayoutParams createBotParams =
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                );
        createBotParams.bottomMargin = dp(10);
        content.addView(createBot, createBotParams);
        createBot.setOnClickListener(v ->
                startActivity(new Intent(this, BotCreatorActivity.class)));

        LinearLayout searchRow = new LinearLayout(this);
        searchRow.setOrientation(LinearLayout.HORIZONTAL);
        searchRow.setGravity(Gravity.CENTER_VERTICAL);
        content.addView(searchRow);

        search = new EditText(this);
        search.setHint("اسم المستخدم أو الاسم الظاهر");
        search.setTextSize(16);
        search.setTextColor(ink);
        search.setHintTextColor(muted);
        search.setSingleLine(true);
        search.setInputType(
                InputType.TYPE_CLASS_TEXT
                        | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        );
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        search.setPadding(dp(12), dp(8), dp(12), dp(8));
        search.setMinHeight(dp(52));
        search.setBackground(round(inputColor, dp(12)));

        LinearLayout.LayoutParams searchParams =
                new LinearLayout.LayoutParams(
                        0,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        1f
                );

        searchParams.setMargins(0, 0, dp(8), 0);
        searchRow.addView(search, searchParams);

        Button clearButton = button("مسح");
        searchRow.addView(clearButton);

        clearButton.setOnClickListener(v -> {
            search.setText("");
            search.requestFocus();
        });

        findButton = button("بحث");

        LinearLayout.LayoutParams findParams =
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                );

        findParams.topMargin = dp(8);
        findParams.bottomMargin = dp(8);
        content.addView(findButton, findParams);

        findButton.setOnClickListener(v -> runSearch(true));

        search.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(
                    CharSequence s,
                    int start,
                    int count,
                    int after
            ) {
                // لا نحتاج إلى النص السابق.
            }

            @Override
            public void onTextChanged(
                    CharSequence s,
                    int start,
                    int before,
                    int count
            ) {
                scheduleSearch(s == null ? "" : s.toString());
            }

            @Override
            public void afterTextChanged(Editable editable) {
                // تتم جدولة البحث في onTextChanged.
            }
        });

        search.setOnEditorActionListener((view, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                cancelPendingSearch();
                runSearch(true);
                return true;
            }
            return false;
        });

        status = text("اكتب كلمة للبحث.", 14, muted, false);
        status.setPadding(0, dp(8), 0, dp(8));
        content.addView(status);

        resultsContainer = new LinearLayout(this);
        resultsContainer.setOrientation(LinearLayout.VERTICAL);
        content.addView(resultsContainer);
    }

    private void loadPublicContent() {
        container.explore.suggestions(
                new ExploreRepository.Callback<List<PublicSuggestion>>() {
                    @Override
                    public void success(List<PublicSuggestion> rows) {
                        runOnUiThread(() -> {
                            if (!isFinishing() && !isDestroyed()) {
                                section("اقتراحات", rowsToText(rows));
                            }
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        // لا يتوقف البحث إذا تعذر تحميل الاقتراحات.
                    }
                }
        );

        container.explore.publicAds(
                new ExploreRepository.Callback<List<PublicAd>>() {
                    @Override
                    public void success(List<PublicAd> rows) {
                        runOnUiThread(() -> {
                            if (!isFinishing() && !isDestroyed()) {
                                section("إعلانات عامة", adsToText(rows));
                            }
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        // لا يتوقف البحث إذا تعذر تحميل الإعلانات.
                    }
                }
        );
    }
    
    /**
     * جدولة البحث التلقائي بعد توقف الكتابة لفترة قصيرة.
     */
    private void scheduleSearch(String rawQuery) {
        cancelPendingSearch();

        final String query =
                rawQuery == null ? "" : rawQuery.trim();

        final int generation = ++searchGeneration;

        if (query.isEmpty()) {
            resultsContainer.removeAllViews();
            status.setText(
                    "اكتب اسمًا للبحث عن مستخدم أو محتوى عام."
            );
            findButton.setEnabled(true);
            return;
        }

        status.setText("جارٍ تجهيز البحث...");

        pendingSearch = () -> {
            if (generation != searchGeneration
                    || isFinishing()
                    || isDestroyed()) {
                return;
            }

            runSearch(false, query, generation);
        };

        searchHandler.postDelayed(
                pendingSearch,
                SEARCH_DEBOUNCE_MS
        );
    }

    private void cancelPendingSearch() {
        if (pendingSearch != null) {
            searchHandler.removeCallbacks(pendingSearch);
            pendingSearch = null;
        }
    }

    /**
     * البحث اليدوي من الزر أو لوحة المفاتيح.
     */
    private void runSearch(boolean hideKeyboard) {
        String query = search.getText().toString().trim();

        int generation = ++searchGeneration;

        cancelPendingSearch();

        if (query.isEmpty()) {
            resultsContainer.removeAllViews();
            status.setText("اكتب كلمة أو اسمًا للبحث أولًا.");
            return;
        }

        runSearch(hideKeyboard, query, generation);
    }

    /**
     * تنفيذ البحث مع التحقق من أن الاستجابة تخص النص الحالي.
     */
    private void runSearch(
            boolean hideKeyboard,
            String query,
            int generation
    ) {
        if (hideKeyboard) {
            hideKeyboard();
        }

        findButton.setEnabled(false);
        status.setText("جارٍ البحث...");
        resultsContainer.removeAllViews();

        container.explore.search(
                query,
                new ExploreRepository.Callback<List<ExploreItem>>() {
                    @Override
                    public void success(List<ExploreItem> rows) {
                        runOnUiThread(() -> {
                            if (isFinishing()
                                    || isDestroyed()
                                    || generation != searchGeneration
                                    || !query.equals(
                                            search.getText()
                                                    .toString()
                                                    .trim()
                                    )) {
                                return;
                            }

                            findButton.setEnabled(true);
                            resultsContainer.removeAllViews();

                            if (rows == null || rows.isEmpty()) {
                                status.setText(
                                        "لم يتم العثور على نتائج مطابقة."
                                );
                                return;
                            }

                            status.setText(
                                    "عدد النتائج: " + rows.size()
                            );

                            addHeading("نتائج البحث");

                            for (ExploreItem item : rows) {
                                if (item == null) {
                                    continue;
                                }

                                if ("user".equalsIgnoreCase(item.type)) {
                                    addUserResult(item);
                                } else if ("bot".equalsIgnoreCase(item.type)) {
                                    addBotResult(item);
                                } else {
                                    addPublicResult(item);
                                }
                            }
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> {
                            if (isFinishing()
                                    || isDestroyed()
                                    || generation != searchGeneration
                                    || !query.equals(
                                            search.getText()
                                                    .toString()
                                                    .trim()
                                    )) {
                                return;
                            }

                            findButton.setEnabled(true);

                            status.setText(
                                    "تعذر إكمال البحث. تحقق من الاتصال "
                                            + "وإعدادات قاعدة البيانات."
                            );
                        });
                    }
                }
        );
    }

    /**
     * دائرة بصورة الحساب أو المجموعة، وإن لم توجد صورة
     * يظهر أول حرف من الاسم.
     */
    private View avatarBadge(String name, String mediaId, int sizeDp) {
        FrameLayout box = new FrameLayout(this);
        box.setBackground(round(inputColor, dp(sizeDp / 2f)));

        TextView initial = text("", sizeDp * 0.4f, accent, true);
        initial.setGravity(Gravity.CENTER);
        box.addView(initial, new FrameLayout.LayoutParams(-1, -1));

        ImageView image = new ImageView(this);
        box.addView(image, new FrameLayout.LayoutParams(-1, -1));

        AvatarLoader.get(this).bind(image, initial, mediaId, name);

        box.setLayoutParams(
                new LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp)));

        return box;
    }

    private void addUserResult(ExploreItem item) {
        LinearLayout userCard = new LinearLayout(this);
        userCard.setOrientation(LinearLayout.VERTICAL);
        userCard.setPadding(dp(14), dp(14), dp(14), dp(14));
        userCard.setBackground(round(cardColor, dp(14)));

        LinearLayout.LayoutParams cardParams =
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                );

        cardParams.bottomMargin = dp(10);

        String title = safe(item.title, "مستخدم زاجل");

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);

        top.addView(avatarBadge(title, item.avatarUrl, 52));

        LinearLayout names = new LinearLayout(this);
        names.setOrientation(LinearLayout.VERTICAL);
        names.setPadding(dp(12), 0, 0, 0);

        names.addView(text(title, 17, ink, true));

        if (item.description != null
                && !item.description.trim().isEmpty()) {
            TextView username = text(
                    item.description.trim(),
                    14, muted, false
            );

            username.setPadding(0, dp(3), 0, 0);
            names.addView(username);
        }

        top.addView(names, new LinearLayout.LayoutParams(0, -2, 1f));
        userCard.addView(top);

        TextView relationship = text(
                relationshipLabel(item.relationshipStatus),
                13, muted, false
        );

        relationship.setPadding(0, dp(10), 0, dp(8));
        userCard.addView(relationship);

        Button action = button("");

        userCard.addView(action, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(46)
        ));

        configureRelationshipAction(item, action, relationship);

        resultsContainer.addView(userCard, cardParams);
    }

    private void configureRelationshipAction(
            ExploreItem item,
            Button action,
            TextView relationship
    ) {
        String current = safe(item.relationshipStatus, "none");

        switch (current) {
            case "friend":
                configureDirectChatAction(item, action);
                break;

            case "request_sent":
                action.setText("إلغاء طلب الصداقة");
                action.setOnClickListener(v ->
                        cancelFriendRequest(
                                item, action, relationship
                        ));
                break;

            case "request_received":
                action.setText("عرض طلبات الصداقة");
                action.setOnClickListener(v ->
                        startActivity(new Intent(
                                this,
                                FriendRequestsActivity.class
                        )));
                break;

            default:
                action.setText("إضافة صديق");
                action.setOnClickListener(v ->
                        sendFriendRequest(
                                item, action, relationship
                        ));
                break;
        }
    }

    private void configureDirectChatAction(
            ExploreItem item,
            Button action
    ) {
        action.setText("مراسلة");
        action.setEnabled(true);
        action.setOnClickListener(v -> openDirectChat(item, action));
    }

    private void openDirectChat(
            ExploreItem item,
            Button action
    ) {
        if (item == null
                || item.ownerId == null
                || item.ownerId.trim().isEmpty()) {
            showMessage(
                    "تعذر فتح المحادثة",
                    "معرّف المستخدم غير متاح. حدّث نتائج البحث وحاول مجددًا."
            );
            return;
        }

        action.setEnabled(false);
        action.setText("جارٍ فتح المحادثة...");

        container.chats.openDirectConversation(
                item.ownerId,
                new ChatRepository.Callback<Conversation>() {
                    @Override
                    public void success(Conversation conversation) {
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            if (conversation == null
                                    || conversation.id == null
                                    || conversation.id.trim().isEmpty()) {
                                configureDirectChatAction(item, action);
                                showMessage(
                                        "تعذر فتح المحادثة",
                                        "لم تُرجع قاعدة البيانات معرّف محادثة صالحًا."
                                );
                                return;
                            }

                            Intent intent = new Intent(
                                    ExploreActivity.this,
                                    ChatActivity.class
                            );
                            intent.putExtra(
                                    ChatActivity.EXTRA_CONVERSATION_ID,
                                    conversation.id
                            );
                            intent.putExtra(
                                    ChatActivity.EXTRA_CONVERSATION_TITLE,
                                    safe(conversation.title, item.title)
                            );

                            startActivity(intent);
                            configureDirectChatAction(item, action);
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            configureDirectChatAction(item, action);
                            showMessage(
                                    "تعذر فتح المحادثة",
                                    "تأكد من قبول طلب الصداقة ومن تنفيذ إعداد SQL "
                                            + "في Supabase، ثم حاول مجددًا."
                            );
                        });
                    }
                }
        );
            }
    
    private void sendFriendRequest(
            ExploreItem item,
            Button action,
            TextView relationship
    ) {
        if (item.ownerId == null
                || item.ownerId.trim().isEmpty()) {
            showMessage(
                    "تعذر تنفيذ العملية",
                    "معرّف المستخدم غير متاح."
            );
            return;
        }

        action.setEnabled(false);
        action.setText("جارٍ إرسال الطلب...");

        container.friendRequests.sendRequest(
                item.ownerId,
                new SupabaseFriendRequestRepository.Callback<String>() {
                    @Override
                    public void success(String result) {
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            String state = safe(result, "none");

                            relationship.setText(
                                    relationshipLabel(state)
                            );

                            switch (state) {
                                case "friend":
                                    configureDirectChatAction(item, action);
                                    break;

                                case "request_sent":
                                    action.setText(
                                            "إلغاء طلب الصداقة"
                                    );
                                    action.setEnabled(true);
                                    action.setOnClickListener(v ->
                                            cancelFriendRequest(
                                                    item,
                                                    action,
                                                    relationship
                                            ));
                                    break;

                                case "request_received":
                                    action.setText(
                                            "عرض طلبات الصداقة"
                                    );
                                    action.setEnabled(true);
                                    action.setOnClickListener(v ->
                                            startActivity(new Intent(
                                                    ExploreActivity.this,
                                                    FriendRequestsActivity.class
                                            )));
                                    break;

                                default:
                                    action.setText("إضافة صديق");
                                    action.setEnabled(true);
                                    break;
                            }
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            action.setEnabled(true);
                            action.setText("إضافة صديق");

                            action.setOnClickListener(v ->
                                    sendFriendRequest(
                                            item,
                                            action,
                                            relationship
                                    ));

                            showMessage(
                                    "تعذر إرسال الطلب",
                                    "لم يتم إرسال طلب الصداقة. تحقق من "
                                            + "الاتصال وصلاحيات Supabase "
                                            + "ثم حاول مجددًا."
                            );
                        });
                    }
                }
        );
    }

    private void cancelFriendRequest(
            ExploreItem item,
            Button action,
            TextView relationship
    ) {
        if (item.ownerId == null
                || item.ownerId.trim().isEmpty()) {
            showMessage(
                    "تعذر تنفيذ العملية",
                    "معرّف المستخدم غير متاح."
            );
            return;
        }

        new android.app.AlertDialog.Builder(this)
                .setTitle("إلغاء طلب الصداقة")
                .setMessage(
                        "هل تريد إلغاء طلب الصداقة المرسل إلى هذا المستخدم؟"
                )
                .setNegativeButton("رجوع", null)
                .setPositiveButton("إلغاء الطلب", (dialog, which) -> {
                    action.setEnabled(false);
                    action.setText("جارٍ إلغاء الطلب...");

                    container.friendRequests.cancelOutgoingRequest(
                            item.ownerId,
                            new SupabaseFriendRequestRepository.Callback<Void>() {
                                @Override
                                public void success(Void result) {
                                    runOnUiThread(() -> {
                                        if (isFinishing()
                                                || isDestroyed()) {
                                            return;
                                        }

                                        relationship.setText(
                                                relationshipLabel("none")
                                        );

                                        action.setText("إضافة صديق");
                                        action.setEnabled(true);

                                        action.setOnClickListener(v ->
                                                sendFriendRequest(
                                                        item,
                                                        action,
                                                        relationship
                                                ));
                                    });
                                }

                                @Override
                                public void error(Exception error) {
                                    runOnUiThread(() -> {
                                        if (isFinishing()
                                                || isDestroyed()) {
                                            return;
                                        }

                                        action.setText(
                                                "إلغاء طلب الصداقة"
                                        );
                                        action.setEnabled(true);

                                        action.setOnClickListener(v ->
                                                cancelFriendRequest(
                                                        item,
                                                        action,
                                                        relationship
                                                ));

                                        showMessage(
                                                "تعذر إلغاء الطلب",
                                                "لم يتم إلغاء طلب الصداقة. "
                                                        + "تحقق من الاتصال "
                                                        + "وصلاحيات Supabase "
                                                        + "ثم حاول مجددًا."
                                        );
                                    });
                                }
                            }
                    );
                })
                .show();
    }

    private String relationshipLabel(String state) {
        if (state == null) {
            return "لا توجد علاقة";
        }

        switch (state) {
            case "friend":
                return "أنتما صديقان";

            case "request_sent":
                return "طلب الصداقة مُرسل";

            case "request_received":
                return "أرسل إليك هذا المستخدم طلب صداقة";

            default:
                return "لستما صديقين بعد";
        }
    }

    /** نتيجة مجموعة أو غرفة: صورة (أو أول حرف) ونوع واسم ووصف. */
    private void addPublicResult(ExploreItem item) {
        LinearLayout itemCard = new LinearLayout(this);
        itemCard.setOrientation(LinearLayout.HORIZONTAL);
        itemCard.setGravity(Gravity.CENTER_VERTICAL);
        itemCard.setPadding(dp(14), dp(14), dp(14), dp(14));
        itemCard.setBackground(round(cardColor, dp(12)));

        String title = safe(item.title, "بدون اسم");

        itemCard.addView(avatarBadge(title, item.avatarUrl, 52));

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setPadding(dp(12), 0, 0, 0);

        texts.addView(text(title, 16, ink, true));

        TextView type = text(typeLabel(item.type), 12, accent, true);
        type.setPadding(0, dp(3), 0, 0);
        texts.addView(type);

        if (item.description != null
                && !item.description.trim().isEmpty()) {
            TextView description = text(
                    item.description.trim(), 14, muted, false);
            description.setPadding(0, dp(4), 0, 0);
            texts.addView(description);
        }

        itemCard.addView(texts, new LinearLayout.LayoutParams(0, -2, 1f));

        LinearLayout.LayoutParams params =
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                );

        params.bottomMargin = dp(8);

        resultsContainer.addView(itemCard, params);
    }

    private void addBotResult(ExploreItem item) {
        LinearLayout itemCard = new LinearLayout(this);
        itemCard.setOrientation(LinearLayout.VERTICAL);
        itemCard.setPadding(dp(14), dp(14), dp(14), dp(14));
        itemCard.setBackground(round(cardColor, dp(12)));

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(avatarBadge(item.title, "", 52));
        LinearLayout names = new LinearLayout(this);
        names.setOrientation(LinearLayout.VERTICAL);
        names.setPadding(dp(12), 0, 0, 0);
        names.addView(text(item.title, 16, ink, true));
        names.addView(text(item.description, 13, muted, false));
        top.addView(names, new LinearLayout.LayoutParams(0, -2, 1f));
        itemCard.addView(top);

        Button open = button("بدء المحادثة");
        LinearLayout.LayoutParams openParams =
                new LinearLayout.LayoutParams(-1, dp(44));
        openParams.topMargin = dp(12);
        itemCard.addView(open, openParams);
        open.setOnClickListener(v -> openBot(item, open));

        LinearLayout.LayoutParams params =
                new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(8);
        resultsContainer.addView(itemCard, params);
    }

    private void openBot(ExploreItem item, Button action) {
        action.setEnabled(false);
        Intent intent = new Intent(this, BotChatActivity.class);
        intent.putExtra(BotChatActivity.EXTRA_BOT_ID, item.id);
        intent.putExtra(BotChatActivity.EXTRA_BOT_TITLE, item.title);
        intent.putExtra(
                BotChatActivity.EXTRA_BOT_USERNAME,
                item.description.startsWith("@")
                        ? item.description.substring(1)
                        : item.description
        );
        startActivity(intent);
        action.setEnabled(true);
    }

    private String typeLabel(String type) {
        if ("group".equalsIgnoreCase(type)) {
            return "مجموعة";
        }

        if ("room".equalsIgnoreCase(type)) {
            return "غرفة";
        }

        if ("bot".equalsIgnoreCase(type)) {
            return "بوت";
        }

        return safe(type, "محتوى");
    }

    private void addHeading(String heading) {
        TextView label = text(heading, 20, ink, true);
        label.setPadding(0, dp(16), 0, dp(10));
        resultsContainer.addView(label);
    }

    private void section(String heading, List<String> values) {
        if (values == null || values.isEmpty()) {
            return;
        }

        addHeading(heading);

        for (String value : values) {
            addSimpleCard(value);
        }
    }

    private void addSimpleCard(String value) {
        TextView row = text(value, 15, ink, false);
        row.setPadding(dp(14), dp(14), dp(14), dp(14));
        row.setBackground(round(cardColor, dp(12)));

        LinearLayout.LayoutParams params =
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                );

        params.bottomMargin = dp(8);

        resultsContainer.addView(row, params);
    }

    private List<String> rowsToText(
            List<PublicSuggestion> rows
    ) {
        List<String> out = new ArrayList<>();

        if (rows == null) {
            return out;
        }

        for (PublicSuggestion item : rows) {
            if (item == null) {
                continue;
            }

            String title = safe(item.title, "");
            String reason = safe(item.reason, "");

            out.add(
                    title + (reason.isEmpty() ? "" : "\n" + reason)
            );
        }

        return out;
    }

    private List<String> adsToText(List<PublicAd> rows) {
        List<String> out = new ArrayList<>();

        if (rows == null) {
            return out;
        }

        for (PublicAd item : rows) {
            if (item == null) {
                continue;
            }

            String title = safe(item.title, "");
            String body = safe(item.body, "");

            out.add(
                    title + (body.isEmpty() ? "" : "\n" + body)
            );
        }

        return out;
    }

    private Button button(String label) {
        Button result = new Button(this);
        result.setText(label);
        result.setAllCaps(false);
        result.setTextColor(accentText);
        result.setBackground(round(accent, dp(12)));
        return result;
    }

    private TextView text(
            String value,
            float size,
            int color,
            boolean bold
    ) {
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

    private String safe(String value, String fallback) {
        return value == null || value.trim().isEmpty()
                ? fallback
                : value.trim();
    }

    private void showMessage(String title, String message) {
        new android.app.AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(message)
                .setPositiveButton("حسنًا", null)
                .show();
    }

    @Override
    protected void onDestroy() {
        cancelPendingSearch();
        searchGeneration++;
        searchHandler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    private void hideKeyboard() {
        try {
            InputMethodManager manager =
                    (InputMethodManager) getSystemService(
                            Context.INPUT_METHOD_SERVICE
                    );

            if (manager != null && search != null) {
                manager.hideSoftInputFromWindow(
                        search.getWindowToken(),
                        0
                );
            }
        } catch (Exception ignored) {
            // إخفاء لوحة المفاتيح ليس شرطًا لنجاح البحث.
        }
    }
                                                }

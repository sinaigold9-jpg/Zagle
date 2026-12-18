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
    private int searchGeneration;
    private static final long SEARCH_DEBOUNCE_MS = 350L;

    private int ink;
    private int muted;
    private int accent;
    private int background;
    private int cardColor;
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
        cardColor = getColor(R.color.zajel_card);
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

        content.addView(text("استكشف", 28, ink, true));

        TextView subtitle = text(
                "ابحث عن المستخدمين والمجموعات والغرف والبوتات",
                15, muted, false
        );
        subtitle.setPadding(0, dp(8), 0, dp(16));
        content.addView(subtitle);

        Button createBot = button("إنشاء بوت جديد");
        LinearLayout.LayoutParams createBotParams =
                new LinearLayout.LayoutParams(-1, -2);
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
                new LinearLayout.LayoutParams(0, -2, 1f);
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
                new LinearLayout.LayoutParams(-1, -2);
        findParams.topMargin = dp(8);
        findParams.bottomMargin = dp(8);
        content.addView(findButton, findParams);
        findButton.setOnClickListener(v -> runSearch(true));

        search.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(
                    CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(
                    CharSequence s, int start, int before, int count) {
                scheduleSearch(s == null ? "" : s.toString());
            }

            @Override
            public void afterTextChanged(Editable editable) {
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
                    }
                }
        );
    }

    private void scheduleSearch(String rawQuery) {
        cancelPendingSearch();

        String query = rawQuery == null ? "" : rawQuery.trim();
        int generation = ++searchGeneration;

        if (query.isEmpty()) {
            resultsContainer.removeAllViews();
            status.setText("ابحث عن مستخدم أو محتوى عام.");
            findButton.setEnabled(true);
            return;
        }

        status.setText("جارٍ البحث...");

        pendingSearch = () -> {
            if (generation != searchGeneration
                    || isFinishing()
                    || isDestroyed()) {
                return;
            }
            runSearch(false, query, generation);
        };

        searchHandler.postDelayed(pendingSearch, SEARCH_DEBOUNCE_MS);
    }

    private void cancelPendingSearch() {
        if (pendingSearch != null) {
            searchHandler.removeCallbacks(pendingSearch);
            pendingSearch = null;
        }
    }

    private void runSearch(boolean hideKeyboard) {
        String query = search.getText().toString().trim();
        int generation = ++searchGeneration;
        cancelPendingSearch();

        if (query.isEmpty()) {
            resultsContainer.removeAllViews();
            status.setText("اكتب كلمة للبحث.");
            findButton.setEnabled(true);
            return;
        }

        runSearch(hideKeyboard, query, generation);
    }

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
                                    || !query.equals(search.getText()
                                            .toString().trim())) {
                                return;
                            }

                            findButton.setEnabled(true);
                            resultsContainer.removeAllViews();

                            if (rows == null || rows.isEmpty()) {
                                status.setText("لا توجد نتائج.");
                                return;
                            }

                            status.setText("النتائج: " + rows.size());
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
                                    || generation != searchGeneration) {
                                return;
                            }

                            findButton.setEnabled(true);
                            status.setText("تعذر البحث. حاول مرة أخرى.");
                        });
                    }
                }
        );
}
        private View avatarBadge(String name, String mediaId, int sizeDp) {
        FrameLayout box = new FrameLayout(this);
        box.setBackground(round(inputColor, dp(sizeDp / 2f)));

        TextView initial = text("", sizeDp * 0.4f, accent, true);
        initial.setGravity(Gravity.CENTER);
        box.addView(initial, new FrameLayout.LayoutParams(-1, -1));

        ImageView image = new ImageView(this);
        box.addView(image, new FrameLayout.LayoutParams(-1, -1));

        AvatarLoader.get(this).bind(image, initial, mediaId, name);
        box.setLayoutParams(new LinearLayout.LayoutParams(
                dp(sizeDp), dp(sizeDp)));

        return box;
    }

    private void addUserResult(ExploreItem item) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(14), dp(14), dp(14), dp(14));
        card.setBackground(round(cardColor, dp(14)));

        LinearLayout.LayoutParams cardParams =
                new LinearLayout.LayoutParams(-1, -2);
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

        String description = safe(item.description, "");
        if (!description.isEmpty()) {
            TextView detail = text(description, 14, muted, false);
            detail.setPadding(0, dp(3), 0, 0);
            names.addView(detail);
        }

        top.addView(names, new LinearLayout.LayoutParams(0, -2, 1f));
        card.addView(top);

        Button action = button("مراسلة");
        LinearLayout.LayoutParams actionParams =
                new LinearLayout.LayoutParams(-1, dp(46));
        actionParams.topMargin = dp(12);
        card.addView(action, actionParams);

        configureDirectChatAction(item, action);
        resultsContainer.addView(card, cardParams);
    }

    private void configureDirectChatAction(
            ExploreItem item,
            Button action
    ) {
        action.setText("مراسلة");
        action.setEnabled(true);
        action.setOnClickListener(v -> openDirectChat(item, action));
    }

    private void openDirectChat(ExploreItem item, Button action) {
        if (item == null || item.ownerId == null
                || item.ownerId.trim().isEmpty()) {
            showMessage("تعذر فتح المحادثة", "حدّث النتائج وحاول مرة أخرى.");
            return;
        }

        action.setEnabled(false);
        action.setText("جارٍ الفتح...");

        container.chats.openDirectConversation(
                item.ownerId,
                new ChatRepository.Callback<Conversation>() {
                    @Override
                    public void success(Conversation conversation) {
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            configureDirectChatAction(item, action);

                            if (conversation == null
                                    || conversation.id == null
                                    || conversation.id.trim().isEmpty()) {
                                showMessage(
                                        "تعذر فتح المحادثة",
                                        "حاول مرة أخرى."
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
                                    "تحقق من الاتصال وحاول مرة أخرى."
                            );
                        });
                    }
                }
        );
    }

    private void addPublicResult(ExploreItem item) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(14), dp(14), dp(14), dp(14));
        card.setBackground(round(cardColor, dp(12)));

        String title = safe(item.title, "بدون اسم");
        card.addView(avatarBadge(title, item.avatarUrl, 52));

        LinearLayout details = new LinearLayout(this);
        details.setOrientation(LinearLayout.VERTICAL);
        details.setPadding(dp(12), 0, 0, 0);
        details.addView(text(title, 16, ink, true));
        details.addView(text(typeLabel(item.type), 12, accent, true));

        String description = safe(item.description, "");
        if (!description.isEmpty()) {
            TextView detail = text(description, 14, muted, false);
            detail.setPadding(0, dp(4), 0, 0);
            details.addView(detail);
        }

        card.addView(details, new LinearLayout.LayoutParams(0, -2, 1f));

        LinearLayout.LayoutParams params =
                new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(8);
        resultsContainer.addView(card, params);
    }

    private void addBotResult(ExploreItem item) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(14), dp(14), dp(14), dp(14));
        card.setBackground(round(cardColor, dp(12)));

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(avatarBadge(item.title, item.avatarUrl, 52));

        LinearLayout names = new LinearLayout(this);
        names.setOrientation(LinearLayout.VERTICAL);
        names.setPadding(dp(12), 0, 0, 0);
        names.addView(text(safe(item.title, "بوت"), 16, ink, true));
        names.addView(text(safe(item.description, ""), 13, muted, false));
        top.addView(names, new LinearLayout.LayoutParams(0, -2, 1f));
        card.addView(top);

        Button open = button("بدء المحادثة");
        LinearLayout.LayoutParams openParams =
                new LinearLayout.LayoutParams(-1, dp(44));
        openParams.topMargin = dp(12);
        card.addView(open, openParams);
        open.setOnClickListener(v -> openBot(item, open));

        LinearLayout.LayoutParams params =
                new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(8);
        resultsContainer.addView(card, params);
    }

    private void openBot(ExploreItem item, Button action) {
        if (item == null) {
            return;
        }

        action.setEnabled(false);

        String description = safe(item.description, "");
        String username = description.startsWith("@")
                ? description.substring(1)
                : description;

        Intent intent = new Intent(this, BotChatActivity.class);
        intent.putExtra(BotChatActivity.EXTRA_BOT_ID, item.id);
        intent.putExtra(BotChatActivity.EXTRA_BOT_TITLE, item.title);
        intent.putExtra(BotChatActivity.EXTRA_BOT_USERNAME, username);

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
        if (values == null || values.isEmpty()
                || resultsContainer == null) {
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
                new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(8);
        resultsContainer.addView(row, params);
                                                   }
        private List<String> rowsToText(List<PublicSuggestion> rows) {
        List<String> result = new ArrayList<>();

        if (rows == null) {
            return result;
        }

        for (PublicSuggestion item : rows) {
            if (item == null) {
                continue;
            }

            String title = safe(item.title, "");
            String reason = safe(item.reason, "");
            String value = title;

            if (!reason.isEmpty()) {
                value += "\n" + reason;
            }

            if (!value.trim().isEmpty()) {
                result.add(value);
            }
        }

        return result;
    }

    private List<String> adsToText(List<PublicAd> rows) {
        List<String> result = new ArrayList<>();

        if (rows == null) {
            return result;
        }

        for (PublicAd item : rows) {
            if (item == null) {
                continue;
            }

            String title = safe(item.title, "");
            String body = safe(item.body, "");
            String value = title;

            if (!body.isEmpty()) {
                value += "\n" + body;
            }

            if (!value.trim().isEmpty()) {
                result.add(value);
            }
        }

        return result;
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
        if (isFinishing() || isDestroyed()) {
            return;
        }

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
                        search.getWindowToken(), 0);
            }
        } catch (Exception ignored) {
        }
    }
    }

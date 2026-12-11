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
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.zajel.app.core.AppContainer;
import com.zajel.app.data.ChatRepository;
import com.zajel.app.domain.Conversation;

import java.util.List;

public final class MainActivity extends Activity {

    private static final int PICK_STORY_IMAGE = 501;

    private AppContainer container;
    private LinearLayout conversationsList;
    private TextView conversationsStatus;
    private EditText searchInput;
    private TextView clearSearch;
    private TextView homeTitle;
    private HeaderIconView searchButton;

    private final java.util.List<View> conversationRows =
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
        loadConversations();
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

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(6), dp(6), dp(6), dp(6));
        header.setBackgroundColor(surface);

        homeTitle = text("زاجل", 24, ink, true);
        homeTitle.setGravity(Gravity.CENTER_VERTICAL);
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

        HeaderIconView notificationsButton =
                createHeaderButton("bell", "الإشعارات");
        notificationsButton.setOnClickListener(v ->
                open(NotificationsActivity.class));
        addHeaderButton(header, notificationsButton);

        HeaderIconView requestsButton =
                createHeaderButton("friends", "طلبات الصداقة");
        requestsButton.setOnClickListener(v ->
                open(FriendRequestsActivity.class));
        addHeaderButton(header, requestsButton);

        searchButton = createHeaderButton("search", "بحث");
        searchButton.setOnClickListener(v -> {
            if (searchInput.getVisibility() == View.VISIBLE) {
                closeSearch();
            } else {
                openSearch();
            }
        });
        addHeaderButton(header, searchButton);

        HeaderIconView menu =
                createHeaderButton("menu", "القائمة");
        menu.setOnClickListener(this::showNavigationMenu);
        addHeaderButton(header, menu);

        page.addView(header);

        View line = new View(this);
        line.setBackgroundColor(divider);
        page.addView(
                line,
                new LinearLayout.LayoutParams(-1, dp(1)));

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(false);
        scroll.setClipToPadding(false);
        scroll.setVerticalScrollBarEnabled(false);

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(0, dp(8), 0, dp(100));

        scroll.addView(content);
        page.addView(
                scroll,
                new LinearLayout.LayoutParams(-1, 0, 1));

        LinearLayout storiesSection = new LinearLayout(this);
        storiesSection.setOrientation(LinearLayout.VERTICAL);
        storiesSection.setPadding(0, dp(12), 0, dp(14));
        storiesSection.setBackgroundColor(card);

        TextView storiesTitle = text(
                "القصص والحالات", 19, ink, true);
        storiesTitle.setPadding(dp(18), 0, dp(18), dp(12));
        storiesSection.addView(storiesTitle);

        HorizontalScrollView storiesScroll =
                new HorizontalScrollView(this);
        storiesScroll.setHorizontalScrollBarEnabled(false);
        storiesScroll.setClipToPadding(false);
        storiesScroll.setPadding(dp(12), 0, dp(12), dp(4));

        LinearLayout storiesRow = new LinearLayout(this);
        storiesRow.setOrientation(LinearLayout.HORIZONTAL);
        storiesRow.setGravity(Gravity.CENTER_VERTICAL);

        storiesRow.addView(createStoryItem(
                "حالتي", "＋", true, this::pickStoryImage));

        storiesScroll.addView(storiesRow);
        storiesSection.addView(storiesScroll);
        content.addView(storiesSection);

        View gap = new View(this);
        gap.setBackgroundColor(background);
        content.addView(
                gap,
                new LinearLayout.LayoutParams(-1, dp(10)));

        LinearLayout chatSection = new LinearLayout(this);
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

    private View createStoryItem(
            String label,
            String symbol,
            boolean ownStory,
            Runnable action) {

        LinearLayout item = new LinearLayout(this);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setGravity(Gravity.CENTER);
        item.setPadding(dp(5), dp(2), dp(5), dp(2));

        TextView circle = text(
                symbol, ownStory ? 28 : 25,
                ownStory ? accent : ink, false);
        circle.setGravity(Gravity.CENTER);

        GradientDrawable border = round(
                ownStory ? input : card, dp(36));
        border.setStroke(dp(2), ownStory ? accent : divider);
        circle.setBackground(border);

        item.addView(
                circle,
                new LinearLayout.LayoutParams(dp(64), dp(64)));

        TextView caption = text(label, 12, ink, false);
        caption.setGravity(Gravity.CENTER);
        caption.setMaxLines(1);
        caption.setPadding(0, dp(6), 0, 0);
        item.addView(caption);

        item.setLayoutParams(
                new LinearLayout.LayoutParams(dp(82), -2));
        item.setOnClickListener(v -> action.run());

        return item;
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
                () -> showStoryNotice(
                        "إنشاء الغرف وتحديد إعداداتها سيُستكمل في المرحلة التالية."),
                () -> open(ChannelsActivity.class)
        });
    }

    private void filterConversations(String query) {
        String needle = query == null ? ""
                : query.trim().toLowerCase(java.util.Locale.ROOT);

        for (View view : conversationRows) {
            Object tag = view.getTag();
            String title = tag == null ? "" : String.valueOf(tag);

            view.setVisibility(
                    title.toLowerCase(java.util.Locale.ROOT).contains(needle)
                            ? View.VISIBLE : View.GONE);
        }

        if (conversationsStatus != null) {
            conversationsStatus.setText(needle.isEmpty()
                    ? "أحدث المحادثات"
                    : "نتائج البحث في المحادثات");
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
                        runOnUiThread(() ->
                                conversationsStatus.setText(
                                        "تعذر تحميل المحادثات. حاول لاحقًا."));
                    }
                });
    }

    private void addConversation(Conversation conversation) {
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

        conversationsList.addView(row);
        conversationRows.add(row);
        row.setTag(safeTitle(conversation.title));

        View line = new View(this);
        line.setBackgroundColor(divider);
        conversationsList.addView(
                line,
                new LinearLayout.LayoutParams(-1, dp(1)));

        row.setOnClickListener(v -> {
            if (conversation.id == null
                    || conversation.id.trim().isEmpty()) {
                showStoryNotice(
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

    private void pickStoryImage() {
        Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
        intent.setType("image/*");
        intent.addCategory(Intent.CATEGORY_OPENABLE);

        try {
            startActivityForResult(
                    Intent.createChooser(intent, "اختر صورة للحالة"),
                    PICK_STORY_IMAGE);
        } catch (Exception e) {
            showStoryNotice(
                    "تعذر فتح معرض الصور على هذا الجهاز.");
        }
    }

    @Override
    protected void onActivityResult(
            int requestCode, int resultCode, Intent data) {

        super.onActivityResult(requestCode, resultCode, data);

        if (requestCode == PICK_STORY_IMAGE
                && resultCode == RESULT_OK
                && data != null
                && data.getData() != null) {

            Uri imageUri = data.getData();

            ImageView preview = new ImageView(this);
            preview.setImageURI(imageUri);
            preview.setAdjustViewBounds(true);
            preview.setScaleType(ImageView.ScaleType.FIT_CENTER);

            new AlertDialog.Builder(this)
                    .setTitle("معاينة الحالة")
                    .setView(preview)
                    .setMessage(
                            "تم اختيار الصورة للمعاينة فقط. نشر الحالة وحفظها وربطها بالأصدقاء يحتاج إلى استكمال نظام القصص.")
                    .setPositiveButton("حسنًا", null)
                    .show();
        }
    }

    private void showStoryNotice(String message) {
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
            

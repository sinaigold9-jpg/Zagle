package com.zajel.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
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
        header.setPadding(dp(18), dp(12), dp(14), dp(12));
        header.setBackgroundColor(surface);

        TextView title = text("زاجل", 27, ink, true);
        header.addView(
                title,
                new LinearLayout.LayoutParams(0, -2, 1));

        TextView search = text("⌕", 32, ink, false);
        search.setGravity(Gravity.CENTER);
        header.addView(
                search,
                new LinearLayout.LayoutParams(dp(44), dp(46)));
        search.setOnClickListener(v ->
                startActivity(new Intent(this, ExploreActivity.class)));

        TextView menu = text("☰", 27, ink, false);
        menu.setGravity(Gravity.CENTER);
        header.addView(
                menu,
                new LinearLayout.LayoutParams(dp(44), dp(46)));
        menu.setOnClickListener(this::showNavigationMenu);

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

        // القصص والحالات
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

        storiesRow.addView(createStoryItem(
                "الأصدقاء", "👥", false,
                () -> showStoryNotice(
                        "قصص الأصدقاء ستظهر هنا عند توفرها.")));

        storiesRow.addView(createStoryItem(
                "القصص العامة", "◎", false,
                () -> startActivity(
                        new Intent(this, ExploreActivity.class))));

        storiesScroll.addView(storiesRow);
        storiesSection.addView(storiesScroll);
        content.addView(storiesSection);

        View gap = new View(this);
        gap.setBackgroundColor(background);
        content.addView(
                gap,
                new LinearLayout.LayoutParams(-1, dp(10)));

        // المحادثات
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
                startActivity(
                        new Intent(this, ContactsActivity.class)));

        chatSection.addView(chatHeader);

        conversationsStatus = text(
                "جارٍ تحميل المحادثات...", 14, muted, false);
        conversationsStatus.setPadding(0, dp(18), 0, dp(10));
        chatSection.addView(conversationsStatus);

        conversationsList = new LinearLayout(this);
        conversationsList.setOrientation(LinearLayout.VERTICAL);
        chatSection.addView(conversationsList);

        content.addView(chatSection);

        // زر إنشاء جديد
        TextView createButton = text("✎", 30, accentText, false);
        createButton.setGravity(Gravity.CENTER);
        createButton.setElevation(dp(8));
        createButton.setBackground(round(accent, dp(30)));
        createButton.setContentDescription(
                "إنشاء مجموعة أو غرفة أو قناة");
        createButton.setOnClickListener(v -> showCreateMenu());

        FrameLayout.LayoutParams fabParams =
                new FrameLayout.LayoutParams(
                        dp(58), dp(58),
                        Gravity.BOTTOM | Gravity.START);
        fabParams.setMargins(dp(18), 0, 0, dp(22));
        screen.addView(createButton, fabParams);

        setContentView(screen);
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
        PopupMenu popup = new PopupMenu(this, anchor);

        popup.getMenu().add("استكشاف").setOnMenuItemClickListener(item -> {
            open(ExploreActivity.class);
            return true;
        });
        popup.getMenu().add("جهات الاتصال").setOnMenuItemClickListener(item -> {
            open(ContactsActivity.class);
            return true;
        });
        popup.getMenu().add("الإشعارات").setOnMenuItemClickListener(item -> {
            open(NotificationsActivity.class);
            return true;
        });
        popup.getMenu().add("القنوات").setOnMenuItemClickListener(item -> {
            open(ChannelsActivity.class);
            return true;
        });
        popup.getMenu().add("المجتمعات والمجموعات").setOnMenuItemClickListener(item -> {
            open(CommunitiesActivity.class);
            return true;
        });
        popup.getMenu().add("الخصوصية والأمان").setOnMenuItemClickListener(item -> {
            open(PrivacySecurityActivity.class);
            return true;
        });
        popup.getMenu().add("النسخ الاحتياطي").setOnMenuItemClickListener(item -> {
            open(BackupActivity.class);
            return true;
        });
        popup.getMenu().add("إدارة الملفات").setOnMenuItemClickListener(item -> {
            open(FileManagerActivity.class);
            return true;
        });

        popup.show();
    }

    private void showCreateMenu() {
        String[] choices = {
                "إنشاء مجموعة",
                "إنشاء غرفة",
                "إنشاء قناة"
        };

        new AlertDialog.Builder(this)
                .setTitle("إنشاء جديد")
                .setItems(choices, (dialog, which) -> {
                    if (which == 0) {
                        open(CommunitiesActivity.class);
                    } else if (which == 1) {
                        showStoryNotice(
                                "إنشاء الغرف وتحديد إعداداتها سيُستكمل في المرحلة التالية.");
                    } else {
                        open(ChannelsActivity.class);
                    }
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }

    private void loadConversations() {
        container.chats.conversations(
                new ChatRepository.Callback<List<Conversation>>() {
                    @Override
                    public void success(List<Conversation> rows) {
                        runOnUiThread(() -> {
                            conversationsList.removeAllViews();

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

        View line = new View(this);
        line.setBackgroundColor(divider);
        conversationsList.addView(
                line,
                new LinearLayout.LayoutParams(-1, dp(1)));

        row.setOnClickListener(v ->
                showStoryNotice(
                        "سيتم ربط فتح الرسائل بهذه المحادثة في الخطوة التالية."));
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

package com.zajel.app;

import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.zajel.app.core.AppContainer;
import com.zajel.app.data.GroupRepository;
import com.zajel.app.domain.Group;

import java.util.List;

public final class GroupsActivity extends BaseActivity {

    public static final String EXTRA_OPEN_CREATE =
            "com.zajel.app.extra.OPEN_CREATE";

    public static final String EXTRA_GROUP_ID =
            "com.zajel.app.extra.GROUP_ID";

    private AppContainer container;
    private LinearLayout content;
    private TextView listTab;
    private TextView createTab;
    private TextView status;
    private Button retryButton;
    private boolean showingCreatePage;
    private boolean loading;

    private int ink;
    private int muted;
    private int accent;
    private int background;
    private int surface;
    private int divider;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);

        ink = getColor(R.color.zajel_ink);
        muted = getColor(R.color.zajel_muted);
        accent = getColor(R.color.zajel_accent);
        background = getColor(R.color.zajel_background);
        surface = getColor(R.color.zajel_surface);
        divider = getColor(R.color.zajel_divider);

        container = ((ZajelApplication) getApplication()).container();

        buildScreen();

        boolean openCreate = getIntent() != null
                && getIntent().getBooleanExtra(
                        EXTRA_OPEN_CREATE, false);

        if (openCreate) {
            showCreateGroup();
        } else {
            showMyGroups();
        }
    }

    private void buildScreen() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(background);

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(16), dp(12), dp(16), dp(12));
        header.setBackgroundColor(surface);

        TextView back = text("رجوع", 14, accent, true);
        back.setPadding(dp(8), dp(8), dp(12), dp(8));
        back.setOnClickListener(v -> finish());
        header.addView(back);

        TextView title = text("المجموعات", 21, ink, true);
        title.setGravity(Gravity.CENTER);
        header.addView(
                title, new LinearLayout.LayoutParams(0, -2, 1f));

        root.addView(header);

        View line = new View(this);
        line.setBackgroundColor(divider);
        root.addView(
                line, new LinearLayout.LayoutParams(-1, dp(1)));

        LinearLayout tabs = new LinearLayout(this);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabs.setPadding(dp(12), dp(10), dp(12), dp(10));
        tabs.setBackgroundColor(surface);

        listTab = text("مجموعاتي", 15, accent, true);
        listTab.setGravity(Gravity.CENTER);
        listTab.setPadding(dp(8), dp(12), dp(8), dp(12));
        tabs.addView(
                listTab, new LinearLayout.LayoutParams(0, -2, 1f));

        createTab = text("إنشاء مجموعة", 15, muted, true);
        createTab.setGravity(Gravity.CENTER);
        createTab.setPadding(dp(8), dp(12), dp(8), dp(12));
        tabs.addView(
                createTab, new LinearLayout.LayoutParams(0, -2, 1f));

        listTab.setOnClickListener(v -> showMyGroups());
        createTab.setOnClickListener(v -> showCreateGroup());

        root.addView(tabs);

        View tabLine = new View(this);
        tabLine.setBackgroundColor(divider);
        root.addView(
                tabLine, new LinearLayout.LayoutParams(-1, dp(1)));

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);

        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(18), dp(16), dp(28));

        scroll.addView(content);
        root.addView(
                scroll, new LinearLayout.LayoutParams(-1, 0, 1f));

        setContentView(root);
    }

    private void selectTab(boolean create) {
        showingCreatePage = create;
        listTab.setTextColor(create ? muted : accent);
        createTab.setTextColor(create ? accent : muted);
    }

    private void showMyGroups() {
        if (content == null) {
            return;
        }

        selectTab(false);
        content.removeAllViews();
        status = null;
        retryButton = null;

        TextView heading = text("مجموعاتي", 20, ink, true);
        content.addView(heading);

        TextView subtitle = text(
                "المجموعات التي انضممت إليها أو تملكها تظهر هنا.",
                14, muted, false);
        subtitle.setPadding(0, dp(8), 0, dp(16));
        content.addView(subtitle);

        status = text("جارٍ تحميل مجموعاتك...", 14, muted, false);
        status.setGravity(Gravity.CENTER);
        status.setPadding(dp(8), dp(24), dp(8), dp(24));
        content.addView(status);

        loadGroups();
    }

    private void loadGroups() {
        if (loading || showingCreatePage) {
            return;
        }

        loading = true;

        if (retryButton != null) {
            content.removeView(retryButton);
            retryButton = null;
        }

        if (status != null) {
            status.setText("جارٍ تحميل مجموعاتك...");
            status.setVisibility(View.VISIBLE);
        }

        container.groups.myGroups(
                new GroupRepository.Callback<List<Group>>() {
            @Override
            public void success(List<Group> groups) {
                runOnUiThread(() -> {
                    loading = false;

                    if (isFinishing() || isDestroyed()
                            || showingCreatePage || status == null) {
                        return;
                    }

                    if (status != null) {
                        content.removeView(status);
                    }

                    if (retryButton != null) {
                        content.removeView(retryButton);
                        retryButton = null;
                    }

                    if (groups == null || groups.isEmpty()) {
                        content.addView(messageCard(
                                "لسه مفيش مجموعات",
                                "لما تنشئ مجموعة أو تنضم لمجموعة، هتظهر هنا."));
                        return;
                    }

                    for (Group group : groups) {
                        if (group != null) {
                            content.addView(groupCard(group));
                        }
                    }
                });
            }

            @Override
            public void error(Exception error) {
                runOnUiThread(() -> {
                    loading = false;

                    if (isFinishing() || isDestroyed()
                            || showingCreatePage || status == null) {
                        return;
                    }

                    status.setText(
                            "مش قادرين نعرض مجموعاتك دلوقتي. "
                                    + "حاول مرة تانية.");

                    if (retryButton == null) {
                        retryButton = button("إعادة المحاولة");

                        retryButton.setOnClickListener(v -> {
                            if (loading) {
                                return;
                            }

                            retryButton.setEnabled(false);
                            loadGroups();
                        });

                        content.addView(retryButton, fieldParams());
                    } else {
                        retryButton.setEnabled(true);
                    }
                });
            }
        });
                                }
        private void showCreateGroup() {
        selectTab(true);
        content.removeAllViews();

        TextView heading = text("إنشاء مجموعة جديدة", 20, ink, true);
        content.addView(heading);

        TextView subtitle = text(
                "أنشئ مجموعة وابدأ جمع أصدقائك فيها.",
                14, muted, false);
        subtitle.setPadding(0, dp(8), 0, dp(18));
        content.addView(subtitle);

        TextView nameLabel = text("اسم المجموعة *", 14, ink, true);
        content.addView(nameLabel);

        EditText name = input("اكتب اسم المجموعة");
        content.addView(name, fieldParams());

        TextView descriptionLabel = text(
                "وصف المجموعة (اختياري)", 14, ink, true);
        descriptionLabel.setPadding(0, dp(16), 0, dp(6));
        content.addView(descriptionLabel);

        EditText description = input("اكتب وصفًا بسيطًا للمجموعة");
        description.setMinLines(3);
        description.setGravity(Gravity.TOP | Gravity.START);
        content.addView(description, fieldParams());

        CheckBox privateGroup = new CheckBox(this);
        privateGroup.setText("مجموعة خاصة");
        privateGroup.setTextColor(ink);
        privateGroup.setTextSize(14);
        privateGroup.setPadding(0, dp(10), 0, dp(10));
        content.addView(privateGroup);

        TextView privacyHint = text(
                "المجموعة العامة يمكن اكتشافها والانضمام إليها حسب "
                        + "إعداداتها. المجموعة الخاصة تتطلب موافقة المالك "
                        + "على طلب الانضمام.",
                13, muted, false);
        privacyHint.setPadding(0, 0, 0, dp(18));
        content.addView(privacyHint);

        Button create = button("إنشاء المجموعة");
        content.addView(create, fieldParams());

        create.setOnClickListener(v -> {
            String groupName = name.getText().toString().trim();
            String groupDescription =
                    description.getText().toString().trim();

            if (groupName.isEmpty()) {
                name.setError("اكتب اسم المجموعة");
                name.requestFocus();
                return;
            }

            if (loading) {
                return;
            }

            loading = true;
            create.setEnabled(false);
            create.setText("جارٍ إنشاء المجموعة...");

            container.groups.createGroup(
                    groupName,
                    groupDescription,
                    null,
                    privateGroup.isChecked(),
                    new GroupRepository.Callback<Group>() {
                @Override
                public void success(Group group) {
                    runOnUiThread(() -> {
                        loading = false;

                        if (isFinishing() || isDestroyed()) {
                            return;
                        }

                        new AlertDialog.Builder(GroupsActivity.this)
                                .setTitle("تم إنشاء المجموعة")
                                .setMessage(
                                        "تقدر دلوقتي ترجع لقائمة مجموعاتك.")
                                .setPositiveButton(
                                        "عرض مجموعاتي",
                                        (dialog, which) -> showMyGroups())
                                .show();
                    });
                }

                @Override
                public void error(Exception error) {
                    runOnUiThread(() -> {
                        loading = false;

                        if (isFinishing() || isDestroyed()) {
                            return;
                        }

                        create.setEnabled(true);
                        create.setText("إنشاء المجموعة");

                        new AlertDialog.Builder(GroupsActivity.this)
                                .setTitle("لم يتم إنشاء المجموعة")
                                .setMessage(
                                        "حصلت مشكلة أثناء إنشاء المجموعة. "
                                                + "حاول مرة تانية بعد شوية.")
                                .setPositiveButton("حسنًا", null)
                                .show();
                    });
                }
            });
        });
    }

    private View groupCard(Group group) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        card.setBackground(round(surface, dp(16)));
        card.setClickable(true);
        card.setFocusable(true);

        TextView title = text(
                safe(group.title, "مجموعة بدون اسم"),
                17, ink, true);
        card.addView(title);

        TextView type = text(
                group.isPrivate ? "مجموعة خاصة" : "مجموعة عامة",
                12, accent, true);
        type.setPadding(0, dp(6), 0, dp(6));
        card.addView(type);

        if (group.description != null
                && !group.description.trim().isEmpty()) {
            card.addView(text(
                    group.description.trim(), 14, muted, false));
        }

        TextView owner = text(
                group.ownerId != null
                        && group.ownerId.equals(currentUserId())
                        ? "أنت مالك المجموعة"
                        : "أنت عضو في المجموعة",
                12, muted, false);
        owner.setPadding(0, dp(8), 0, 0);
        card.addView(owner);

        LinearLayout.LayoutParams params =
                new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(10);
        card.setLayoutParams(params);

        card.setOnClickListener(v -> openGroupChat(card, group));

        return card;
        }
        private void openGroupChat(View card, Group group) {
        if (card == null || group == null
                || isFinishing() || isDestroyed()) {
            return;
        }

        if (!card.isEnabled()) {
            return;
        }

        card.setEnabled(false);
        card.setAlpha(0.65f);

        container.groups.groupConversationId(
                group.id,
                new GroupRepository.Callback<String>() {
            @Override
            public void success(String conversationId) {
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }

                    if (conversationId == null
                            || conversationId.trim().isEmpty()
                            || "null".equalsIgnoreCase(
                                    conversationId.trim())) {
                        restoreGroupCard(card);

                        showGroupChatError(
                                "لم يتم العثور على معرّف محادثة "
                                        + "صالح لهذه المجموعة.");
                        return;
                    }

                    Intent intent = new Intent(
                            GroupsActivity.this,
                            ChatActivity.class);

                    intent.putExtra(
                            ChatActivity.EXTRA_CONVERSATION_ID,
                            conversationId.trim());

                    intent.putExtra(
                            ChatActivity.EXTRA_CONVERSATION_TITLE,
                            safe(group.title, "محادثة المجموعة"));

                    intent.putExtra(EXTRA_GROUP_ID, group.id);

                    try {
                        startActivity(intent);
                    } catch (Exception e) {
                        restoreGroupCard(card);
                        showGroupChatError(
                                "تعذّر فتح شاشة المحادثة: "
                                        + errorMessage(e));
                    }
                });
            }

            @Override
            public void error(Exception error) {
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }

                    restoreGroupCard(card);

                    showGroupChatError(
                            "تعذّر فتح محادثة المجموعة.\n\n"
                                    + errorMessage(error));
                });
            }
        });
    }

    private void restoreGroupCard(View card) {
        if (card != null && !isFinishing() && !isDestroyed()) {
            card.setEnabled(true);
            card.setAlpha(1f);
        }
    }

    private void showGroupChatError(String message) {
        if (isFinishing() || isDestroyed()) {
            return;
        }

        new AlertDialog.Builder(this)
                .setTitle("تعذّر فتح المجموعة")
                .setMessage(message)
                .setPositiveButton("حسنًا", null)
                .show();
    }

    private String errorMessage(Exception error) {
        if (error == null) {
            return "حدث خطأ غير معروف.";
        }

        String message = error.getMessage();

        if (message == null || message.trim().isEmpty()) {
            return "لم يقدّم الخادم تفاصيل إضافية عن الخطأ.";
        }

        return message;
    }

    private String currentUserId() {
        if (container.auth.current() == null) {
            return "";
        }
        return container.auth.current().userId;
            }
        private View messageCard(String title, String body) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(18), dp(16), dp(18));
        card.setBackground(round(surface, dp(16)));

        card.addView(text(title, 17, ink, true));

        TextView description = text(body, 14, muted, false);
        description.setPadding(0, dp(8), 0, 0);
        card.addView(description);

        return card;
    }

    private EditText input(String hint) {
        EditText field = new EditText(this);
        field.setSingleLine(false);
        field.setTextSize(15);
        field.setTextColor(ink);
        field.setHint(hint);
        field.setHintTextColor(muted);
        field.setPadding(dp(14), dp(12), dp(14), dp(12));
        field.setBackground(round(surface, dp(12)));
        return field;
    }

    private LinearLayout.LayoutParams fieldParams() {
        LinearLayout.LayoutParams params =
                new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(8);
        return params;
    }

    private Button button(String label) {
        Button result = new Button(this);
        result.setText(label);
        result.setAllCaps(false);
        result.setTextColor(getColor(R.color.zajel_accent_text));
        result.setBackground(round(accent, dp(12)));
        return result;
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

    private String safe(String value, String fallback) {
        return value == null || value.trim().isEmpty()
                ? fallback : value.trim();
    }

    private int dp(float value) {
        return (int) (value
                * getResources().getDisplayMetrics().density + 0.5f);
    }
}

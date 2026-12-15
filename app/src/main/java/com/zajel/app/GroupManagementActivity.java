package com.zajel.app;

import android.app.AlertDialog;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.zajel.app.core.AppContainer;
import com.zajel.app.data.GroupRepository;
import com.zajel.app.domain.GroupMember;

import java.util.List;
import java.util.Locale;

public final class GroupManagementActivity extends BaseActivity {

    public static final String EXTRA_GROUP_ID =
            "com.zajel.app.GROUP_ID";

    public static final String EXTRA_GROUP_TITLE =
            "com.zajel.app.GROUP_TITLE";

    private AppContainer container;
    private LinearLayout membersList;
    private TextView status;
    private TextView refreshButton;

    private String groupId;
    private String groupTitle;

    private int ink;
    private int muted;
    private int accent;
    private int background;
    private int surface;
    private int divider;

    private boolean loading;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);

        ink = getColor(R.color.zajel_ink);
        muted = getColor(R.color.zajel_muted);
        accent = getColor(R.color.zajel_accent);
        background = getColor(R.color.zajel_background);
        surface = getColor(R.color.zajel_surface);
        divider = getColor(R.color.zajel_divider);

        container =
                ((ZajelApplication) getApplication()).container();

        groupId = getIntent().getStringExtra(EXTRA_GROUP_ID);
        groupTitle = getIntent().getStringExtra(EXTRA_GROUP_TITLE);

        if (groupId == null || groupId.trim().isEmpty()) {
            showMessage(
                    "تعذّر فتح إدارة المجموعة",
                    "معرّف المجموعة غير صالح. ارجع إلى قائمة مجموعاتك وحاول مرة أخرى.");
            return;
        }

        groupId = groupId.trim();

        if (groupTitle == null || groupTitle.trim().isEmpty()) {
            groupTitle = "المجموعة";
        }

        buildScreen();
        loadMembers();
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
        back.setPadding(dp(4), dp(10), dp(14), dp(10));
        back.setOnClickListener(v -> finish());
        header.addView(back);

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);

        titles.addView(text("إدارة الأعضاء", 18, ink, true));
        titles.addView(text(groupTitle, 12, muted, false));

        header.addView(
                titles,
                new LinearLayout.LayoutParams(0, -2, 1f));

        root.addView(header);
        root.addView(separator());

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(18), dp(16), dp(24));

        scroll.addView(content);

        TextView introduction = text(
                "راجع أعضاء المجموعة وأدوارهم. "
                        + "يمكنك تحديث القائمة في أي وقت.",
                14, muted, false);
        introduction.setPadding(0, 0, 0, dp(16));
        content.addView(introduction);

        content.addView(text(
                "الأدوار داخل المجموعة",
                18, ink, true));

        content.addView(roleCard(
                "مالك المجموعة",
                "يمتلك المجموعة ويتولى إدارتها ونقل ملكيتها."));

        content.addView(roleCard(
                "مسؤول",
                "يساعد في إدارة المجموعة وفق الصلاحيات المحددة."));

        content.addView(roleCard(
                "عضو",
                "يشارك في المجموعة وفق إعداداتها."));

        TextView membersHeading = text(
                "قائمة الأعضاء",
                18, ink, true);
        membersHeading.setPadding(0, dp(22), 0, dp(10));
        content.addView(membersHeading);

        status = text("جارٍ تحميل الأعضاء...", 14, muted, false);
        status.setGravity(Gravity.CENTER);
        status.setPadding(dp(8), dp(18), dp(8), dp(18));
        content.addView(status);

        membersList = new LinearLayout(this);
        membersList.setOrientation(LinearLayout.VERTICAL);
        content.addView(membersList);

        refreshButton = text(
                "تحديث قائمة الأعضاء",
                14, accent, true);
        refreshButton.setGravity(Gravity.CENTER);
        refreshButton.setPadding(
                dp(12), dp(16), dp(12), dp(16));
        refreshButton.setOnClickListener(v -> loadMembers());
        content.addView(refreshButton);

        root.addView(
                scroll,
                new LinearLayout.LayoutParams(-1, 0, 1f));

        setContentView(root);
    }

    private View roleCard(String title, String description) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(14), dp(12), dp(14), dp(12));
        card.setBackground(round(surface, dp(12)));

        card.addView(text(title, 15, ink, true));

        TextView details = text(description, 13, muted, false);
        details.setPadding(0, dp(5), 0, 0);
        card.addView(details);

        LinearLayout.LayoutParams params =
                new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(8);
        card.setLayoutParams(params);

        return card;
    }

    private void loadMembers() {
        if (loading
                || status == null
                || membersList == null
                || isFinishing()
                || isDestroyed()) {
            return;
        }

        loading = true;

        status.setText("جارٍ تحميل الأعضاء...");
        status.setVisibility(View.VISIBLE);
        membersList.removeAllViews();

        if (refreshButton != null) {
            refreshButton.setEnabled(false);
            refreshButton.setAlpha(0.5f);
        }

        container.groups.members(
                groupId,
                new GroupRepository.Callback<List<GroupMember>>() {
                    @Override
                    public void success(List<GroupMember> values) {
                        runOnUiThread(() -> {
                            loading = false;

                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            if (refreshButton != null) {
                                refreshButton.setEnabled(true);
                                refreshButton.setAlpha(1f);
                            }

                            membersList.removeAllViews();

                            if (values == null || values.isEmpty()) {
                                status.setText(
                                        "لا يوجد أعضاء لعرضهم حاليًا.");
                                status.setVisibility(View.VISIBLE);
                                return;
                            }

                            int renderedCount = 0;

                            for (GroupMember member : values) {
                                if (member != null) {
                                    membersList.addView(
                                            memberCard(member));
                                    renderedCount++;
                                }
                            }

                            if (renderedCount == 0) {
                                status.setText(
                                        "لا توجد بيانات أعضاء صالحة للعرض.");
                                status.setVisibility(View.VISIBLE);
                            } else {
                                status.setVisibility(View.GONE);
                            }
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> {
                            loading = false;

                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            if (refreshButton != null) {
                                refreshButton.setEnabled(true);
                                refreshButton.setAlpha(1f);
                            }

                            membersList.removeAllViews();

                            String message = error == null
                                    ? null
                                    : error.getMessage();

                            if (message == null
                                    || message.trim().isEmpty()) {
                                message = "تعذّر الاتصال بالخدمة.";
                            }

                            status.setText(
                                    "تعذّر تحميل الأعضاء. "
                                            + message
                                            + "\nاضغط على تحديث قائمة الأعضاء للمحاولة مجددًا.");
                            status.setVisibility(View.VISIBLE);
                        });
                    }
                });
    }

    private View memberCard(GroupMember member) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(14), dp(12), dp(14), dp(12));
        card.setBackground(round(surface, dp(12)));

        LinearLayout details = new LinearLayout(this);
        details.setOrientation(LinearLayout.VERTICAL);

        String userId = member.userId == null
                || member.userId.trim().isEmpty()
                ? "معرّف العضو غير متاح"
                : "معرّف العضو: " + member.userId.trim();

        details.addView(text(userId, 13, ink, true));

        TextView role = text(
                roleLabel(member.role), 12, muted, false);
        role.setPadding(0, dp(5), 0, 0);
        details.addView(role);

        card.addView(
                details,
                new LinearLayout.LayoutParams(0, -2, 1f));

        TextView manage = text("إدارة", 13, accent, true);
        manage.setGravity(Gravity.CENTER);
        manage.setPadding(dp(12), dp(10), dp(12), dp(10));
        card.addView(manage);

        View.OnClickListener managementClick =
                v -> showManagementNotice(member);

        card.setOnClickListener(managementClick);
        manage.setOnClickListener(managementClick);

        LinearLayout.LayoutParams params =
                new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(8);
        card.setLayoutParams(params);

        return card;
    }

    private void showManagementNotice(GroupMember member) {
        String role = roleLabel(member.role);

        new AlertDialog.Builder(this)
                .setTitle("بيانات العضو")
                .setMessage(
                        "معرّف العضو:\n"
                                + (member.userId == null
                                ? "غير متاح"
                                : member.userId)
                                + "\n\nالدور الحالي: "
                                + role
                                + "\n\nتغيير الأدوار وإزالة الأعضاء "
                                + "غير مفعّلين من هذه الشاشة حاليًا.")
                .setPositiveButton("حسنًا", null)
                .show();
    }

    private String roleLabel(String role) {
        if (role == null) {
            return "عضو";
        }

        switch (role.trim().toLowerCase(Locale.ROOT)) {
            case "owner":
                return "مالك المجموعة";
            case "admin":
                return "مسؤول";
            case "moderator":
                return "مشرف";
            case "member":
            default:
                return "عضو";
        }
    }

    private void showMessage(String title, String message) {
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(message)
                .setPositiveButton(
                        "رجوع",
                        (dialog, which) -> finish())
                .setOnCancelListener(dialog -> finish())
                .show();
    }

    private View separator() {
        View line = new View(this);
        line.setBackgroundColor(divider);
        line.setLayoutParams(
                new LinearLayout.LayoutParams(-1, dp(1)));
        return line;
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
        return (int) (
                value * getResources().getDisplayMetrics().density + 0.5f);
    }
    }
                       

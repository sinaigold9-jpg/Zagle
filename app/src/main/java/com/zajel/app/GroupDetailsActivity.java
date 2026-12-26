package com.zajel.app;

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
import android.content.Intent;
import android.widget.Toast;

import com.zajel.app.data.SecureSessionStore;
import com.zajel.app.domain.UserSession;

public final class GroupDetailsActivity extends BaseActivity {

    public static final String EXTRA_GROUP_ID =
            "com.zajel.app.GROUP_ID";

    public static final String EXTRA_GROUP_TITLE =
            "com.zajel.app.GROUP_TITLE";

    public static final String EXTRA_GROUP_DESCRIPTION =
            "com.zajel.app.GROUP_DESCRIPTION";

    public static final String EXTRA_GROUP_PRIVATE =
            "com.zajel.app.GROUP_PRIVATE";

    private AppContainer container;
    private LinearLayout membersList;
    private TextView status;
    private LinearLayout managementActions;
    private String currentUserId = "";
    private String currentUserRole = "";
    
    private String groupId;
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
try {
    UserSession session = new SecureSessionStore(this).read();

    if (session != null && session.userId != null) {
        currentUserId = session.userId.trim();
    }
} catch (Exception e) {
    currentUserId = "";
}
        
        groupId = getIntent().getStringExtra(EXTRA_GROUP_ID);

        if (groupId == null || groupId.trim().isEmpty()) {
            showInvalidGroup();
            return;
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

        android.widget.ImageButton back = createBackButton(accent);
        header.addView(back);

        String title = getIntent().getStringExtra(EXTRA_GROUP_TITLE);
        if (title == null || title.trim().isEmpty()) {
            title = "تفاصيل المجموعة";
        }

        TextView heading = text(title, 19, ink, true);
        heading.setGravity(Gravity.CENTER);
        header.addView(
                heading,
                new LinearLayout.LayoutParams(0, -2, 1f));

        root.addView(header);
        root.addView(separator());

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(18), dp(16), dp(28));

        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));

        content.addView(text("معلومات المجموعة", 15, ink, true));

        boolean isPrivate = getIntent().getBooleanExtra(
                EXTRA_GROUP_PRIVATE, false);

        TextView privacy = text(
                isPrivate ? "مجموعة خاصة" : "مجموعة عامة",
                14, accent, true);
        privacy.setPadding(0, dp(10), 0, dp(10));
        content.addView(privacy);

        String description = getIntent().getStringExtra(
                EXTRA_GROUP_DESCRIPTION);

        if (description == null || description.trim().isEmpty()) {
            description = "لا يوجد وصف لهذه المجموعة.";
        }

        content.addView(messageCard(description));
managementActions = new LinearLayout(this);
managementActions.setOrientation(LinearLayout.VERTICAL);
managementActions.setVisibility(View.GONE);
content.addView(managementActions);
        
        TextView membersHeading = text("أعضاء المجموعة", 19, ink, true);
        membersHeading.setPadding(0, dp(24), 0, dp(10));
        content.addView(membersHeading);

        status = text("جارٍ تحميل الأعضاء...", 14, muted, false);
        status.setGravity(Gravity.CENTER);
        status.setPadding(dp(8), dp(18), dp(8), dp(18));
        content.addView(status);

        membersList = new LinearLayout(this);
        membersList.setOrientation(LinearLayout.VERTICAL);
        content.addView(membersList);

        TextView refresh = text("تحديث قائمة الأعضاء", 14, accent, true);
        refresh.setGravity(Gravity.CENTER);
        refresh.setPadding(dp(12), dp(16), dp(12), dp(16));
        refresh.setOnClickListener(v -> loadMembers());
        content.addView(refresh);

        setContentView(root);
    }

    private void loadMembers() {
        if (status == null || membersList == null) {
            return;
        }

        status.setText("جارٍ تحميل الأعضاء...");
        status.setVisibility(View.VISIBLE);
        membersList.removeAllViews();

        container.groups.members(
                groupId,
                new GroupRepository.Callback<List<GroupMember>>() {
                    @Override
                    public void success(List<GroupMember> values) {
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            membersList.removeAllViews();
currentUserRole = "";

if (values != null) {
    for (GroupMember member : values) {
        if (member != null
                && member.userId != null
                && member.userId.trim().equals(currentUserId)) {
            currentUserRole = member.role == null
                    ? ""
                    : member.role.trim().toLowerCase(
                            java.util.Locale.ROOT);
            break;
        }
    }
}

showManagementActions();
                            
                            if (values == null || values.isEmpty()) {
                                status.setText(
                                        "لا يوجد أعضاء لعرضهم حاليًا.");
                                status.setVisibility(View.VISIBLE);
                                return;
                            }

                            status.setVisibility(View.GONE);

                            for (GroupMember member : values) {
                                if (member != null) {
                                    membersList.addView(memberCard(member));
                                }
                            }
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            membersList.removeAllViews();
                            status.setText(
                                    "تعذّر تحميل الأعضاء الآن. "
                                            + "حاول مرة أخرى.");
                            status.setVisibility(View.VISIBLE);
                        });
                    }
                });
    }
private void showManagementActions() {
    if (managementActions == null) {
        return;
    }

    managementActions.removeAllViews();

    boolean canManage = "owner".equals(currentUserRole)
            || "admin".equals(currentUserRole);

    if (!canManage || currentUserId.isEmpty()) {
        managementActions.setVisibility(View.GONE);
        return;
    }

    managementActions.setVisibility(View.VISIBLE);

    TextView membersButton = text(
            "إدارة الأعضاء",
            15, accent, true);
    membersButton.setPadding(
            dp(14), dp(14), dp(14), dp(14));
    membersButton.setBackgroundColor(surface);
    membersButton.setOnClickListener(v -> {
        Intent intent = new Intent(
                this, GroupManagementActivity.class);
        intent.putExtra(
                GroupManagementActivity.EXTRA_GROUP_ID,
                groupId);
        intent.putExtra(
                GroupManagementActivity.EXTRA_GROUP_TITLE,
                getIntent().getStringExtra(EXTRA_GROUP_TITLE));
        startActivity(intent);
    });
    managementActions.addView(membersButton);

    TextView requestsButton = text(
            "طلبات الانضمام",
            15, accent, true);
    requestsButton.setPadding(
            dp(14), dp(14), dp(14), dp(14));
    requestsButton.setBackgroundColor(surface);
    requestsButton.setOnClickListener(v -> {
        Intent intent = new Intent(
                this, GroupJoinRequestsActivity.class);
        intent.putExtra(
                GroupJoinRequestsActivity.EXTRA_GROUP_ID,
                groupId);
        intent.putExtra(
                GroupJoinRequestsActivity.EXTRA_GROUP_TITLE,
                getIntent().getStringExtra(EXTRA_GROUP_TITLE));
        startActivity(intent);
    });
    managementActions.addView(requestsButton);
}
    
    private View memberCard(GroupMember member) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(14), dp(12), dp(14), dp(12));
        card.setBackgroundColor(surface);

        String userId = member.userId;
        if (userId == null || userId.trim().isEmpty()) {
            userId = "عضو";
        } else {
            userId = "معرّف العضو: " + userId;
        }

        card.addView(text(userId, 14, ink, true));

        TextView role = text(
                roleLabel(member.role), 12, muted, false);
        role.setPadding(0, dp(6), 0, 0);
        card.addView(role);

        LinearLayout.LayoutParams params =
                new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(8);
        card.setLayoutParams(params);

        return card;
    }

    private String roleLabel(String role) {
        if (role == null) {
            return "عضو";
        }

        switch (role.trim().toLowerCase()) {
            case "owner":
                return "مالك المجموعة";
            case "admin":
                return "مسؤول";
            case "moderator":
                return "مشرف";
            default:
                return "عضو";
        }
    }

    private View messageCard(String message) {
        TextView card = text(message, 14, muted, false);
        card.setPadding(dp(14), dp(14), dp(14), dp(14));
        card.setBackgroundColor(surface);
        return card;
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

    private void showInvalidGroup() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setPadding(dp(24), dp(24), dp(24), dp(24));
        root.setBackgroundColor(background);

        TextView message = text(
                "تعذّر فتح المجموعة. ارجع إلى قائمة مجموعاتك "
                        + "وافتح المجموعة مرة أخرى.",
                15, ink, false);
        root.addView(message);

        android.widget.ImageButton back = createBackButton(accent);
        root.addView(back);

        setContentView(root);
    }

    private int dp(float value) {
        return (int) (value
                * getResources().getDisplayMetrics().density + 0.5f);
    }
          }
          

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
import android.widget.Toast;

import com.zajel.app.core.AppContainer;
import com.zajel.app.data.GroupRepository;
import com.zajel.app.data.SecureSessionStore;
import com.zajel.app.domain.GroupMember;
import com.zajel.app.domain.UserSession;

import android.widget.FrameLayout;
import android.widget.ImageView;

import com.zajel.app.data.ProfileRepository;
import com.zajel.app.domain.Profile;
import com.zajel.app.ui.AvatarLoader;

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
    private String currentUserId = "";
    private String currentUserRole = "";

    private int ink;
    private int muted;
    private int accent;
    private int background;
    private int surface;
    private int divider;

    private boolean loading;
    private boolean operationInProgress;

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
                    "معرّف المجموعة غير صالح. ارجع إلى مجموعاتك وحاول مرة أخرى."
            );
            return;
        }

        groupId = groupId.trim();

        if (groupTitle == null || groupTitle.trim().isEmpty()) {
            groupTitle = "المجموعة";
        }

        try {
            UserSession session =
                    new SecureSessionStore(this).read();

            if (session != null && session.userId != null) {
                currentUserId = session.userId.trim();
            }
        } catch (Exception e) {
            showMessage(
                    "تعذّر التحقق من الحساب",
                    "أعد تسجيل الدخول ثم حاول فتح إدارة المجموعة."
            );
            return;
        }

        if (currentUserId.isEmpty()) {
            showMessage(
                    "يلزم تسجيل الدخول",
                    "سجّل الدخول مجددًا قبل إدارة أعضاء المجموعة."
            );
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

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.addView(text("إدارة الأعضاء", 18, ink, true));
        titles.addView(text(groupTitle, 12, muted, false));

        header.addView(
                titles,
                new LinearLayout.LayoutParams(0, -2, 1f)
        );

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
                        + "تظهر أدوات الإدارة وفق صلاحيات حسابك.",
                14, muted, false
        );
        introduction.setPadding(0, 0, 0, dp(16));
        content.addView(introduction);

        content.addView(text(
                "الأدوار داخل المجموعة",
                18, ink, true
        ));

        content.addView(roleCard(
                "مالك المجموعة",
                "يمتلك المجموعة، ويمكنه إدارة المسؤولين والأعضاء."
        ));

        content.addView(roleCard(
                "مسؤول",
                "يمكنه إدارة الأعضاء العاديين، وفق صلاحيات الخادم."
        ));

        content.addView(roleCard(
                "عضو",
                "يشارك في المجموعة دون أدوات الإدارة."
        ));

        TextView membersHeading = text(
                "قائمة الأعضاء",
                18, ink, true
        );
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
                14, accent, true
        );
        refreshButton.setGravity(Gravity.CENTER);
        refreshButton.setPadding(
                dp(12), dp(16), dp(12), dp(16)
        );
        refreshButton.setOnClickListener(v -> loadMembers());
        content.addView(refreshButton);

        root.addView(
                scroll,
                new LinearLayout.LayoutParams(-1, 0, 1f)
        );

        setContentView(root);
    }

    private View roleCard(String title, String description) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(14), dp(12), dp(14), dp(12));
        card.setBackgroundColor(surface);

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
                || operationInProgress
                || status == null
                || membersList == null
                || isFinishing()
                || isDestroyed()) {
            return;
        }

        loading = true;
        currentUserRole = "";

        status.setText("جارٍ تحميل الأعضاء...");
        status.setVisibility(View.VISIBLE);
        membersList.removeAllViews();
        setRefreshEnabled(false);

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

                            membersList.removeAllViews();
                            currentUserRole = "";

                            if (values != null) {
                                for (GroupMember member : values) {
                                    if (member == null
                                            || member.userId == null) {
                                        continue;
                                    }

                                    if (currentUserId.equals(
                                            member.userId.trim())) {
                                        currentUserRole =
                                                normalizeRole(member.role);
                                        break;
                                    }
                                }
                            }

                            if (values == null || values.isEmpty()) {
                                status.setText(
                                        "لا يوجد أعضاء لعرضهم حاليًا."
                                );
                                status.setVisibility(View.VISIBLE);
                                setRefreshEnabled(true);
                                return;
                            }

                            int renderedCount = 0;

                            for (GroupMember member : values) {
                                if (member == null
                                        || member.userId == null
                                        || member.userId.trim().isEmpty()) {
                                    continue;
                                }

                                membersList.addView(memberCard(member));
                                renderedCount++;
                            }

                            if (renderedCount == 0) {
                                status.setText(
                                        "لا توجد بيانات أعضاء صالحة للعرض."
                                );
                                status.setVisibility(View.VISIBLE);
                            } else {
                                status.setVisibility(View.GONE);
                            }

                            setRefreshEnabled(true);

                            if (!isManager()) {
                                Toast.makeText(
                                        GroupManagementActivity.this,
                                        "يمكنك عرض الأعضاء، لكن لا تملك صلاحيات الإدارة.",
                                        Toast.LENGTH_LONG
                                ).show();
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

                            membersList.removeAllViews();

                            String message = errorMessage(error);

                            status.setText(
                                    "تعذّر تحميل الأعضاء. "
                                            + message
                                            + "\nاضغط على تحديث قائمة الأعضاء للمحاولة مجددًا."
                            );
                            status.setVisibility(View.VISIBLE);
                            setRefreshEnabled(true);
                        });
                    }
                }
        );
    }

    private void setRefreshEnabled(boolean enabled) {
        if (refreshButton != null) {
            refreshButton.setEnabled(enabled);
            refreshButton.setAlpha(enabled ? 1f : 0.5f);
        }
    }
    
private View memberCard(GroupMember member) {
    LinearLayout card = new LinearLayout(this);
    card.setOrientation(LinearLayout.HORIZONTAL);
    card.setGravity(Gravity.CENTER_VERTICAL);
    card.setPadding(dp(14), dp(12), dp(14), dp(12));
    card.setBackgroundColor(surface);
    card.setClickable(true);
    card.setFocusable(true);

    FrameLayout avatarBox = new FrameLayout(this);

    TextView avatarInitial = text("م", 18, accent, true);
    avatarInitial.setGravity(Gravity.CENTER);
    avatarInitial.setBackground(round(surface, dp(24)));

    ImageView avatarImage = new ImageView(this);

    avatarBox.addView(
            avatarInitial,
            new FrameLayout.LayoutParams(-1, -1)
    );
    avatarBox.addView(
            avatarImage,
            new FrameLayout.LayoutParams(-1, -1)
    );

    LinearLayout.LayoutParams avatarParams =
            new LinearLayout.LayoutParams(dp(48), dp(48));
    avatarParams.setMargins(0, 0, dp(12), 0);
    card.addView(avatarBox, avatarParams);

    LinearLayout details = new LinearLayout(this);
    details.setOrientation(LinearLayout.VERTICAL);

    TextView name = text("مستخدم زاجل", 15, ink, true);
    details.addView(name);

    TextView role = text(
            roleLabel(member.role), 12, muted, false
    );
    role.setPadding(0, dp(5), 0, 0);
    details.addView(role);

    card.addView(
            details,
            new LinearLayout.LayoutParams(0, -2, 1f)
    );

    bindMemberProfile(
            member, name, avatarImage, avatarInitial
    );

    card.setOnClickListener(v -> {
        if (member.userId == null
                || member.userId.trim().isEmpty()) {
            return;
        }

        startActivity(UserProfileActivity.intent(
                GroupManagementActivity.this,
                member.userId.trim(),
                name.getText().toString()
        ));
    });

    if (isSelfAdmin(member)) {
        TextView manage = text(
                "الرجوع لعضو", 13, accent, true
        );
        manage.setGravity(Gravity.CENTER);
        manage.setPadding(dp(12), dp(10), dp(12), dp(10));
        manage.setOnClickListener(
                v -> confirmSelfDemotion(member)
        );
        card.addView(manage);

    } else if (canManageMember(member)) {
        TextView manage = text("إدارة", 13, accent, true);
        manage.setGravity(Gravity.CENTER);
        manage.setPadding(dp(12), dp(10), dp(12), dp(10));
        manage.setOnClickListener(
                v -> showManagementMenu(member)
        );
        card.addView(manage);
    }

    LinearLayout.LayoutParams params =
            new LinearLayout.LayoutParams(-1, -2);
    params.bottomMargin = dp(8);
    card.setLayoutParams(params);

    return card;
}

private void bindMemberProfile(
        GroupMember member,
        TextView nameView,
        ImageView avatarImage,
        TextView avatarInitial
)
    {    
    if (member == null
            || member.userId == null
            || member.userId.trim().isEmpty()) {
        return;
    }

    String memberId = member.userId.trim();

    Profile cached = container.profiles.cached(memberId);

    if (cached != null) {
        applyMemberProfile(
                cached, nameView, avatarImage, avatarInitial
        );
    }

    container.profiles.getById(
            memberId,
            new ProfileRepository.Callback<Profile>() {
                @Override
                public void success(Profile profile) {
                    runOnUiThread(() -> {
                        if (isFinishing() || isDestroyed()
                                || profile == null) {
                            return;
                        }

                        applyMemberProfile(
                                profile,
                                nameView,
                                avatarImage,
                                avatarInitial
                        );
                    });
                }

                @Override
                public void error(Exception error) {
                    // نحتفظ بالاسم الافتراضي أو البيانات المخزنة.
                }
            }
    );
}

private void applyMemberProfile(
        Profile profile,
        TextView nameView,
        ImageView avatarImage,
        TextView avatarInitial
) {
    String displayName =
            profile.displayName == null
                    || profile.displayName.trim().isEmpty()
                    ? "مستخدم زاجل"
                    : profile.displayName.trim();

    nameView.setText(displayName);

    AvatarLoader.get(this).bind(
            avatarImage,
            avatarInitial,
            profile.avatarUrl,
            displayName
    );
}

    private boolean isSelfAdmin(GroupMember member) {
        return member != null
                && member.userId != null
                && currentUserId.equals(member.userId.trim())
                && "admin".equals(currentUserRole)
                && "admin".equals(normalizeRole(member.role));
    }

    private void confirmSelfDemotion(GroupMember member) {
        if (!isSelfAdmin(member)) {
            Toast.makeText(
                    this,
                    "يمكنك خفض رتبتك أنت فقط.",
                    Toast.LENGTH_SHORT
            ).show();
            return;
        }

        new AlertDialog.Builder(this)
                .setTitle("الرجوع إلى عضو عادي")
                .setMessage(
                        "هل تريد إلغاء صلاحيات المسؤول والعودة إلى عضو عادي؟"
                )
                .setNegativeButton("إلغاء", null)
                .setPositiveButton(
                        "تأكيد",
                        (dialog, which) ->
                                changeMemberRole(member, "member")
                )
                .show();
    }

    private boolean isManager() {
        return isOwner()
                || "admin".equals(currentUserRole);
    }

    private boolean isOwner() {
        return "owner".equals(currentUserRole);
    }

    private boolean canManageMember(GroupMember member) {
        if (member == null
                || !isManager()
                || member.userId == null
                || member.userId.trim().isEmpty()) {
            return false;
        }

        String targetId = member.userId.trim();

        if (currentUserId.equals(targetId)) {
            return false;
        }

        String targetRole = normalizeRole(member.role);

        if ("owner".equals(targetRole)) {
            return false;
        }

        // المالك يدير الأعضاء والمسؤولين.
        if (isOwner()) {
            return "member".equals(targetRole)
                    || "admin".equals(targetRole);
        }

        // المسؤول يدير الأعضاء العاديين فقط.
        return "admin".equals(currentUserRole)
                && "member".equals(targetRole);
    }

    private void showManagementMenu(GroupMember member) {
        if (!canManageMember(member)) {
            Toast.makeText(
                    this,
                    "ليس لديك صلاحية تنفيذ هذه العملية.",
                    Toast.LENGTH_SHORT
            ).show();
            return;
        }

        String targetRole = normalizeRole(member.role);

        if (isOwner()) {
            String roleAction = "admin".equals(targetRole)
                    ? "إعادة المسؤول إلى عضو عادي"
                    : "ترقية العضو إلى مسؤول";

            String[] options = {
                    roleAction,
                    "إزالة العضو من المجموعة"
            };

            new AlertDialog.Builder(this)
                    .setTitle("إدارة العضو")
                    .setItems(options, (dialog, which) -> {
                        if (which == 0) {
                            String newRole = "admin".equals(targetRole)
                                    ? "member"
                                    : "admin";

                            confirmRoleChange(member, newRole);
                        } else if (which == 1) {
                            confirmRemoveMember(member);
                        }
                    })
                    .setNegativeButton("إلغاء", null)
                    .show();

            return;
        }

        new AlertDialog.Builder(this)
                .setTitle("إدارة العضو")
                .setMessage(
                        "يمكنك إزالة العضو العادي من المجموعة."
                )
                .setPositiveButton(
                        "إزالة العضو",
                        (dialog, which) ->
                                confirmRemoveMember(member)
                )
                .setNegativeButton("إلغاء", null)
                .show();
    }

    private void confirmRoleChange(
            GroupMember member,
            String newRole
    ) {
        if (!isOwner() || !canManageMember(member)) {
            showMessage(
                    "العملية غير مسموحة",
                    "تغيير أدوار الأعضاء متاح لمالك المجموعة فقط."
            );
            return;
        }

        String description = "admin".equals(newRole)
                ? "هل تريد ترقية هذا العضو إلى مسؤول؟"
                : "هل تريد إعادة هذا المسؤول إلى عضو عادي؟";

        new AlertDialog.Builder(this)
                .setTitle("تأكيد تغيير الدور")
                .setMessage(description)
                .setPositiveButton(
                        "تأكيد",
                        (dialog, which) ->
                                changeMemberRole(member, newRole)
                )
                .setNegativeButton("إلغاء", null)
                .show();
    }

    private void changeMemberRole(
            GroupMember member,
            String newRole
    ) {
        boolean selfDemotion =
                isSelfAdmin(member)
                        && "member".equals(newRole);

        if (operationInProgress
                || loading
                || !(selfDemotion
                || (isOwner() && canManageMember(member)))) {
            return;
        }

        operationInProgress = true;
        setRefreshEnabled(false);

        container.groups.changeMemberRole(
                groupId,
                member.userId,
                newRole,
                new GroupRepository.Callback<String>() {
                    @Override
                    public void success(String result) {
                        runOnUiThread(() -> {
                            operationInProgress = false;

                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            Toast.makeText(
                                    GroupManagementActivity.this,
                                    "تم تحديث دور العضو بنجاح.",
                                    Toast.LENGTH_SHORT
                            ).show();

                            loadMembers();
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> {
                            operationInProgress = false;

                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            setRefreshEnabled(true);
                            showOperationError(
                                    "تعذّر تغيير دور العضو",
                                    error
                            );
                        });
                    }
                }
        );
    }

    private void confirmRemoveMember(GroupMember member) {
        if (!canManageMember(member)) {
            showMessage(
                    "العملية غير مسموحة",
                    "لا تملك صلاحية إزالة هذا العضو."
            );
            return;
        }

        new AlertDialog.Builder(this)
                .setTitle("إزالة العضو")
                .setMessage(
                        "هل أنت متأكد من إزالة هذا العضو من المجموعة؟ "
                                + "سيُزال أيضًا من المحادثة المرتبطة بالمجموعة."
                )
                .setPositiveButton(
                        "إزالة",
                        (dialog, which) -> removeMember(member)
                )
                .setNegativeButton("إلغاء", null)
                .show();
    }

    private void removeMember(GroupMember member) {
        if (operationInProgress
                || loading
                || !canManageMember(member)) {
            return;
        }

        operationInProgress = true;
        setRefreshEnabled(false);

        container.groups.removeMember(
                groupId,
                member.userId,
                new GroupRepository.Callback<String>() {
                    @Override
                    public void success(String result) {
                        runOnUiThread(() -> {
                            operationInProgress = false;

                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            Toast.makeText(
                                    GroupManagementActivity.this,
                                    "تمت إزالة العضو من المجموعة.",
                                    Toast.LENGTH_SHORT
                            ).show();

                            loadMembers();
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> {
                            operationInProgress = false;

                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            setRefreshEnabled(true);
                            showOperationError(
                                    "تعذّرت إزالة العضو",
                                    error
                            );
                        });
                    }
                }
        );
    }

    private void showOperationError(
            String title,
            Exception error
    ) {
        showMessage(title, errorMessage(error));
    }

    private String normalizeRole(String role) {
        return role == null
                ? "member"
                : role.trim().toLowerCase(Locale.ROOT);
    }

    private String roleLabel(String role) {
        switch (normalizeRole(role)) {
            case "owner":
                return "مالك المجموعة";
            case "admin":
                return "مسؤول";
            case "member":
            default:
                return "عضو";
        }
    }

    private String errorMessage(Exception error) {
        return "تعذر إتمام العملية. تحقق من اتصالك وحاول مرة أخرى.";
    }

    private void showMessage(String title, String message) {
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(message)
                .setPositiveButton(
                        "حسنًا",
                        (dialog, which) -> finish()
                )
                .setOnCancelListener(dialog -> finish())
                .show();
    }

    private View separator() {
        View line = new View(this);
        line.setBackgroundColor(divider);
        line.setLayoutParams(
                new LinearLayout.LayoutParams(-1, dp(1))
        );
        return line;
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

    private int dp(float value) {
        return (int) (
                value * getResources().getDisplayMetrics().density
                        + 0.5f
        );
    }
}

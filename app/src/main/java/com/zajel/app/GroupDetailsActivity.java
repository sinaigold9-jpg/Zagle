
package com.zajel.app;

import android.app.AlertDialog;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import android.content.Intent;

import com.zajel.app.core.AppContainer;
import com.zajel.app.data.GroupRepository;
import com.zajel.app.data.ProfileRepository;
import com.zajel.app.data.SecureSessionStore;
import com.zajel.app.domain.Group;
import com.zajel.app.domain.GroupMember;
import com.zajel.app.domain.Profile;
import com.zajel.app.domain.UserSession;
import com.zajel.app.ui.AvatarLoader;

import java.util.List;
import java.util.Locale;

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
    private LinearLayout managementActions;
    private TextView status;
    private EditText descriptionInput;
    private TextView saveDescriptionButton;
    private TextView descriptionView;
    private TextView groupTitleView;
    private TextView groupPrivacyView;
    private ImageView groupAvatarImage;
    private TextView groupAvatarInitial;

    private String groupId;
    private String currentUserId = "";
    private String currentUserRole = "";

    private int ink;
    private int muted;
    private int accent;
    private int background;
    private int surface;
    private int divider;

    private boolean descriptionSaving;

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

        try {
            UserSession session =
                    new SecureSessionStore(this).read();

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

        groupId = groupId.trim();

        buildScreen();
        loadGroupInfo();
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

        header.addView(createBackButton(accent));

        String title =
                getIntent().getStringExtra(EXTRA_GROUP_TITLE);

        if (title == null || title.trim().isEmpty()) {
            title = "تفاصيل المجموعة";
        }

        FrameLayout avatarFrame = new FrameLayout(this);
        avatarFrame.setBackground(
                round(getColor(R.color.zajel_input), dp(22)));

        groupAvatarInitial = text(
                title.substring(0, 1), 16, accent, true);
        groupAvatarInitial.setGravity(Gravity.CENTER);

        groupAvatarImage = new ImageView(this);

        avatarFrame.addView(
                groupAvatarInitial,
                new FrameLayout.LayoutParams(-1, -1));
        avatarFrame.addView(
                groupAvatarImage,
                new FrameLayout.LayoutParams(-1, -1));

        header.addView(
                avatarFrame,
                new LinearLayout.LayoutParams(dp(44), dp(44)));

        groupTitleView = text(title, 19, ink, true);
        groupTitleView.setGravity(Gravity.CENTER);

        header.addView(
                groupTitleView,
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
        root.addView(
                scroll,
                new LinearLayout.LayoutParams(-1, 0, 1f));

        content.addView(
                text("معلومات المجموعة", 18, ink, true));

        boolean isPrivate = getIntent().getBooleanExtra(
                EXTRA_GROUP_PRIVATE, false);

        groupPrivacyView = text(
                isPrivate ? "مجموعة خاصة" : "مجموعة عامة",
                14, accent, true);
        groupPrivacyView.setPadding(0, dp(10), 0, dp(10));
        content.addView(groupPrivacyView);

        String description =
                getIntent().getStringExtra(EXTRA_GROUP_DESCRIPTION);

        if (description == null) {
            description = "";
        }

        descriptionView = (TextView) messageCard(
                description.trim().isEmpty()
                        ? "لا يوجد وصف لهذه المجموعة."
                        : description);

        content.addView(descriptionView);

        descriptionInput = new EditText(this);
        descriptionInput.setText(description);
        descriptionInput.setTextSize(14);
        descriptionInput.setTextColor(ink);
        descriptionInput.setHint("أضف نبذة عن المجموعة...");
        descriptionInput.setGravity(Gravity.TOP | Gravity.START);
        descriptionInput.setMinLines(3);
        descriptionInput.setMaxLines(6);
        descriptionInput.setPadding(
                dp(12), dp(12), dp(12), dp(12));
        descriptionInput.setBackgroundColor(surface);
        descriptionInput.setVisibility(View.GONE);
        content.addView(descriptionInput);

        saveDescriptionButton = text(
                "حفظ النبذة", 14, accent, true);
        saveDescriptionButton.setGravity(Gravity.CENTER);
        saveDescriptionButton.setPadding(
                dp(12), dp(14), dp(12), dp(14));
        saveDescriptionButton.setVisibility(View.GONE);
        saveDescriptionButton.setOnClickListener(
                v -> saveGroupDescription());
        content.addView(saveDescriptionButton);

        managementActions = new LinearLayout(this);
        managementActions.setOrientation(LinearLayout.VERTICAL);
        managementActions.setVisibility(View.GONE);
        content.addView(managementActions);

        TextView membersHeading =
                text("أعضاء المجموعة", 19, ink, true);
        membersHeading.setPadding(0, dp(24), 0, dp(10));
        content.addView(membersHeading);

        status = text("جارٍ تحميل الأعضاء...", 14, muted, false);
        status.setGravity(Gravity.CENTER);
        status.setPadding(dp(8), dp(18), dp(8), dp(18));
        content.addView(status);

        membersList = new LinearLayout(this);
        membersList.setOrientation(LinearLayout.VERTICAL);
        content.addView(membersList);

        TextView refresh = text(
                "تحديث قائمة الأعضاء", 14, accent, true);
        refresh.setGravity(Gravity.CENTER);
        refresh.setPadding(dp(12), dp(16), dp(12), dp(16));
        refresh.setOnClickListener(v -> loadMembers());
        content.addView(refresh);

        setContentView(root);
    }

    private void loadGroupInfo() {
        container.groups.myGroups(
                new GroupRepository.Callback<List<Group>>() {
                    @Override
                    public void success(List<Group> groups) {
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()
                                    || groups == null) {
                                return;
                            }

                            for (Group group : groups) {
                                if (group == null
                                        || group.id == null
                                        || !groupId.equals(group.id)) {
                                    continue;
                                }

                                String title = group.title == null
                                        || group.title.trim().isEmpty()
                                        ? "المجموعة"
                                        : group.title.trim();

                                groupTitleView.setText(title);
                                getIntent().putExtra(
                                        EXTRA_GROUP_TITLE, title);

                                groupPrivacyView.setText(
                                        group.isPrivate
                                                ? "مجموعة خاصة"
                                                : "مجموعة عامة");
                                getIntent().putExtra(
                                        EXTRA_GROUP_PRIVATE,
                                        group.isPrivate);

                                String description =
                                        group.description == null
                                                ? ""
                                                : group.description.trim();

                                descriptionView.setText(
                                        description.isEmpty()
                                                ? "لا يوجد وصف لهذه المجموعة."
                                                : description);
                                descriptionInput.setText(description);
                                getIntent().putExtra(
                                        EXTRA_GROUP_DESCRIPTION,
                                        description);

                                AvatarLoader.get(
                                        GroupDetailsActivity.this).bind(
                                        groupAvatarImage,
                                        groupAvatarInitial,
                                        group.avatarUrl,
                                        title);
                                return;
                            }
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        // نحتفظ بالبيانات المبدئية عند تعذر الاتصال.
                    }
                });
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
                                    if (member == null
                                            || member.userId == null
                                            || !member.userId.trim()
                                            .equals(currentUserId)) {
                                        continue;
                                    }

                                    currentUserRole =
                                            normalizeRole(member.role);
                                    break;
                                }
                            }

                            updateDescriptionControls();
                            showManagementActions();

                            if (values == null || values.isEmpty()) {
                                status.setText(
                                        "لا يوجد أعضاء لعرضهم حاليًا.");
                                status.setVisibility(View.VISIBLE);
                                return;
                            }

                            int count = 0;

                            for (GroupMember member : values) {
                                if (member == null) {
                                    continue;
                                }

                                membersList.addView(memberCard(member));
                                count++;
                            }

                            if (count == 0) {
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

    private String normalizeRole(String role) {
        return role == null
                ? ""
                : role.trim().toLowerCase(Locale.ROOT);
    }

    private boolean isOwner() {
        return "owner".equals(currentUserRole);
    }

    private boolean isAdmin() {
        return "admin".equals(currentUserRole);
    }

    private boolean canEditDescription() {
        return isOwner() || isAdmin();
    }

    private void updateDescriptionControls() {
        boolean canEdit = canEditDescription();

        descriptionInput.setVisibility(
                canEdit ? View.VISIBLE : View.GONE);

        saveDescriptionButton.setVisibility(
                canEdit ? View.VISIBLE : View.GONE);

        descriptionInput.setEnabled(canEdit);
        saveDescriptionButton.setEnabled(canEdit);
    }

    private void saveGroupDescription() {
        if (!canEditDescription()) {
            Toast.makeText(
                    this,
                    "تحرير النبذة متاح للمالك والمسؤول فقط.",
                    Toast.LENGTH_SHORT).show();
            return;
        }

        if (descriptionSaving) {
            return;
        }

        String description =
                descriptionInput.getText().toString().trim();

        if (description.length() > 2000) {
            descriptionInput.setError(
                    "النبذة يجب ألا تتجاوز 2000 حرف.");
            return;
        }

        descriptionSaving = true;
        saveDescriptionButton.setEnabled(false);
        saveDescriptionButton.setText("جارٍ الحفظ...");

        container.groups.updateGroupDescription(
                groupId,
                description,
                new GroupRepository.Callback<String>() {
                    @Override
                    public void success(String result) {
                        runOnUiThread(() -> {
                            descriptionSaving = false;

                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            saveDescriptionButton.setEnabled(true);
                            saveDescriptionButton.setText("حفظ النبذة");

                            descriptionView.setText(
                                    description.isEmpty()
                                            ? "لا يوجد وصف لهذه المجموعة."
                                            : description);

                            getIntent().putExtra(
                                    EXTRA_GROUP_DESCRIPTION,
                                    description);

                            Toast.makeText(
                                    GroupDetailsActivity.this,
                                    "تم حفظ نبذة المجموعة.",
                                    Toast.LENGTH_SHORT).show();
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> {
                            descriptionSaving = false;

                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            saveDescriptionButton.setEnabled(true);
                            saveDescriptionButton.setText("حفظ النبذة");

                            new AlertDialog.Builder(
                                    GroupDetailsActivity.this)
                                    .setTitle("تعذّر حفظ النبذة")
                                    .setMessage(
                                            "تحقق من الاتصال وصلاحيات المجموعة، "
                                                    + "ثم حاول مرة أخرى.")
                                    .setPositiveButton("حسنًا", null)
                                    .show();
                        });
                    }
                });
    }

    private void showManagementActions() {
        if (managementActions == null) {
            return;
        }

        managementActions.removeAllViews();

        if ((!isOwner() && !isAdmin())
                || currentUserId.isEmpty()) {
            managementActions.setVisibility(View.GONE);
            return;
        }

        managementActions.setVisibility(View.VISIBLE);

        TextView membersButton = text(
                "إدارة الأعضاء", 15, accent, true);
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
                "طلبات الانضمام", 15, accent, true);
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
        String memberId = member.userId == null
                ? ""
                : member.userId.trim();

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(14), dp(12), dp(14), dp(12));
        card.setBackgroundColor(surface);

        FrameLayout avatarFrame = new FrameLayout(this);
        avatarFrame.setBackground(
                round(getColor(R.color.zajel_input), dp(24)));

        TextView initial = text("؟", 16, accent, true);
        initial.setGravity(Gravity.CENTER);
        ImageView avatar = new ImageView(this);

        avatarFrame.addView(
                initial,
                new FrameLayout.LayoutParams(-1, -1));
        avatarFrame.addView(
                avatar,
                new FrameLayout.LayoutParams(-1, -1));

        LinearLayout.LayoutParams avatarParams =
                new LinearLayout.LayoutParams(dp(48), dp(48));
        avatarParams.setMarginEnd(dp(12));
        card.addView(avatarFrame, avatarParams);

        LinearLayout details = new LinearLayout(this);
        details.setOrientation(LinearLayout.VERTICAL);

        TextView name = text("جارٍ تحميل الاسم...", 14, ink, true);
        details.addView(name);

        TextView role = text(
                roleLabel(member.role), 12, muted, false);
        role.setPadding(0, dp(6), 0, 0);
        details.addView(role);

        card.addView(
                details,
                new LinearLayout.LayoutParams(0, -2, 1f));

        if (!memberId.isEmpty()) {
            Profile cached = container.profiles.cached(memberId);
            if (cached != null) {
                String cachedName = profileName(cached);
                name.setText(cachedName);
                AvatarLoader.get(this).bind(
                        avatar, initial, cached.avatarUrl, cachedName);
            } else {
                name.setText("عضو");
            }

            card.setOnClickListener(v -> startActivity(
                    UserProfileActivity.intent(
                            GroupDetailsActivity.this,
                            memberId,
                            name.getText().toString())));

            container.profiles.getById(
                    memberId,
                    new ProfileRepository.Callback<Profile>() {
                        @Override
                        public void success(Profile profile) {
                            runOnUiThread(() -> {
                                if (isFinishing() || isDestroyed()) {
                                    return;
                                }

                                String displayName = profileName(profile);
                                name.setText(displayName);

                                AvatarLoader.get(
                                        GroupDetailsActivity.this).bind(
                                        avatar,
                                        initial,
                                        profile == null
                                                ? ""
                                                : profile.avatarUrl,
                                        displayName);
                            });
                        }

                        @Override
                        public void error(Exception error) {
                            runOnUiThread(() -> {
                                if (isFinishing() || isDestroyed()) {
                                    return;
                                }

                                Profile local =
                                        container.profiles.cached(memberId);
                                name.setText(profileName(local));
                            });
                        }
                    });
        } else {
            name.setText("عضو");
        }

        LinearLayout.LayoutParams params =
                new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(8);
        card.setLayoutParams(params);

        return card;
    }

    private String profileName(Profile profile) {
        if (profile != null) {
            if (profile.displayName != null
                    && !profile.displayName.trim().isEmpty()) {
                return profile.displayName.trim();
            }

            if (profile.username != null
                    && !profile.username.trim().isEmpty()) {
                return profile.username.trim();
            }
        }

        return "عضو";
    }

    private String roleLabel(String role) {
        switch (normalizeRole(role)) {
            case "owner":
                return "مالك المجموعة";
            case "admin":
                return "مسؤول";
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
        root.addView(createBackButton(accent));

        setContentView(root);
    }

    private int dp(float value) {
        return (int) (
                value
                        * getResources().getDisplayMetrics().density
                        + 0.5f);
    }
}

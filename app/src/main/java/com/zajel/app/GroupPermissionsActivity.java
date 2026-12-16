package com.zajel.app;

import android.app.AlertDialog;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import com.zajel.app.core.AppContainer;
import com.zajel.app.data.GroupRepository;
import com.zajel.app.data.SecureSessionStore;
import com.zajel.app.domain.UserSession;

import org.json.JSONObject;

public final class GroupPermissionsActivity extends BaseActivity {

    public static final String EXTRA_GROUP_ID =
            "com.zajel.app.GROUP_ID";

    public static final String EXTRA_GROUP_TITLE =
            "com.zajel.app.GROUP_TITLE";

    private AppContainer container;

    private String groupId;
    private String groupTitle;
    private String currentUserId = "";

    private int ink;
    private int muted;
    private int accent;
    private int background;
    private int surface;
    private int divider;

    private LinearLayout content;
    private TextView statusView;
    private TextView saveView;
    private TextView refreshView;

    private Switch adminsOnlySwitch;
    private Switch membersInviteSwitch;
    private Switch membersEditInfoSwitch;

    private boolean loading;
    private boolean saving;
    private boolean isManager;
    private boolean switchesReady;

    private boolean originalPrivate;
    private boolean originalAdminsOnly;
    private boolean originalMembersInvite;
    private boolean originalMembersEditInfo;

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
            showFatalError(
                    "لم يتم تحديد المجموعة المطلوبة."
            );
            return;
        }

        groupId = groupId.trim();

        if (groupTitle == null || groupTitle.trim().isEmpty()) {
            groupTitle = "المجموعة";
        }

        try {
            UserSession session = new SecureSessionStore(this).read();

            if (session != null && session.userId != null) {
                currentUserId = session.userId.trim();
            }
        } catch (Exception error) {
            showFatalError(
                    "تعذّر التحقق من الحساب. أعد تسجيل الدخول."
            );
            return;
        }

        if (currentUserId.isEmpty()) {
            showFatalError(
                    "يجب تسجيل الدخول أولًا لفتح صلاحيات المجموعة."
            );
            return;
        }

        buildScreen();
        loadSettings();
    }

    private void buildScreen() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(background);

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(16), dp(14), dp(16), dp(14));
        header.setBackgroundColor(surface);

        TextView back = text("رجوع", 14, accent, true);
        back.setPadding(dp(4), dp(10), dp(14), dp(10));
        back.setOnClickListener(v -> finish());
        header.addView(back);

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.addView(text("صلاحيات المجموعة", 18, ink, true));
        titles.addView(text(groupTitle, 12, muted, false));

        header.addView(
                titles,
                new LinearLayout.LayoutParams(0, -2, 1f)
        );

        refreshView = text("تحديث", 14, accent, true);
        refreshView.setPadding(dp(8), dp(10), dp(4), dp(10));
        refreshView.setOnClickListener(v -> loadSettings());
        header.addView(refreshView);

        root.addView(header);
        root.addView(separator());

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);

        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(20), dp(16), dp(24));

        scroll.addView(content);

        content.addView(text(
                "التحكم في المجموعة",
                20, ink, true
        ));

        TextView description = text(
                "تُحمّل هذه الخيارات من إعدادات المجموعة "
                        + "المحفوظة. لا يمكن حفظ التغييرات إلا "
                        + "إذا كنت مالك المجموعة أو مسؤولًا مخولًا.",
                14, muted, false
        );
        description.setPadding(0, dp(9), 0, dp(18));
        content.addView(description);

        adminsOnlySwitch = addPermission(
                content,
                "الرسائل للمشرفين فقط",
                "عند التفعيل، يجب أن تمنع واجهة إرسال الرسائل "
                        + "الأعضاء العاديين من الإرسال."
        );

        membersInviteSwitch = addPermission(
                content,
                "السماح للأعضاء بدعوة أشخاص",
                "يسمح للأعضاء العاديين بدعوة أشخاص جدد "
                        + "وفق قواعد المجموعة."
        );

        membersEditInfoSwitch = addPermission(
                content,
                "السماح للأعضاء بتعديل المعلومات",
                "يتحكم في السماح للأعضاء بتعديل معلومات "
                        + "المجموعة من الواجهات الداعمة لذلك."
        );

        statusView = text(
                "جارٍ تحميل إعدادات المجموعة...",
                13, muted, false
        );
        statusView.setPadding(
                dp(4), dp(14), dp(4), dp(14)
        );
        content.addView(statusView);

        saveView = text(
                "حفظ الصلاحيات",
                15, -1, true
        );
        saveView.setGravity(Gravity.CENTER);
        saveView.setPadding(
                dp(16), dp(14), dp(16), dp(14)
        );
        saveView.setBackground(round(accent, dp(12)));
        saveView.setOnClickListener(v -> saveSettings());
        content.addView(saveView);

        root.addView(
                scroll,
                new LinearLayout.LayoutParams(-1, 0, 1f)
        );

        setContentView(root);
        setControlsEnabled(false);
    }

    private Switch addPermission(
            LinearLayout parent,
            String title,
            String description
    ) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(14), dp(13), dp(14), dp(13));
        card.setBackground(round(surface, dp(12)));

        Switch toggle = new Switch(this);
        toggle.setText(title);
        toggle.setTextSize(15);
        toggle.setTextColor(ink);
        toggle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        toggle.setGravity(Gravity.CENTER_VERTICAL);
        toggle.setChecked(false);

        TextView detail = text(
                description, 12, muted, false
        );
        detail.setPadding(0, dp(8), 0, 0);

        card.addView(toggle);
        card.addView(detail);

        LinearLayout.LayoutParams params =
                new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(10);
        parent.addView(card, params);

        return toggle;
    }

    private void loadSettings() {
        if (loading || saving || isFinishing() || isDestroyed()) {
            return;
        }

        loading = true;
        switchesReady = false;
        setControlsEnabled(false);
        setStatus("جارٍ تحميل الإعدادات...", muted);

        container.groups.myGroups(
                new GroupRepository.Callback<
                        java.util.List<com.zajel.app.domain.Group>>() {
                    @Override
                    public void success(
                            java.util.List<com.zajel.app.domain.Group> groups
                    ) {
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            com.zajel.app.domain.Group found = null;

                            if (groups != null) {
                                for (com.zajel.app.domain.Group group : groups) {
                                    if (group != null
                                            && group.id != null
                                            && groupId.equals(group.id.trim())) {
                                        found = group;
                                        break;
                                    }
                                }
                            }

                            if (found == null) {
                                loading = false;
                                setControlsEnabled(false);
                                setStatus(
                                        "لم يتم العثور على المجموعة ضمن "
                                                + "مجموعات حسابك.",
                                        muted
                                );
                                return;
                            }

                            boolean owner = found.ownerId != null
                                    && currentUserId.equals(
                                            found.ownerId.trim()
                                    );

                            checkManagerRole(owner);
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> {
                            loading = false;
                            setControlsEnabled(false);
                            setStatus(
                                    "تعذّر تحميل المجموعات: "
                                            + errorMessage(error),
                                    muted
                            );
                        });
                    }
                }
        );
    }

    private void checkManagerRole(boolean owner) {
        container.groups.members(
                groupId,
                new GroupRepository.Callback<
                        java.util.List<com.zajel.app.domain.GroupMember>>() {
                    @Override
                    public void success(
                            java.util.List<com.zajel.app.domain.GroupMember> members
                    ) {
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            boolean manager = owner;

                            if (!manager && members != null) {
                                for (com.zajel.app.domain.GroupMember member
                                        : members) {
                                    if (member == null
                                            || member.userId == null
                                            || !currentUserId.equals(
                                                    member.userId.trim())) {
                                        continue;
                                    }

                                    String role = member.role == null
                                            ? ""
                                            : member.role.trim()
                                                    .toLowerCase(
                                                            java.util.Locale.ROOT
                                                    );

                                    manager = "admin".equals(role)
                                            || "owner".equals(role);
                                    break;
                                }
                            }

                            isManager = manager;

                            if (!isManager) {
                                loading = false;
                                setControlsEnabled(false);
                                setStatus(
                                        "عرض الصلاحيات متاح، لكن تعديلها "
                                                + "يتطلب صلاحية المالك أو المسؤول.",
                                        muted
                                );
                                return;
                            }

                            requestSettings();
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> {
                            loading = false;
                            setControlsEnabled(false);
                            setStatus(
                                    "تعذّر التحقق من دورك: "
                                            + errorMessage(error),
                                    muted
                            );
                        });
                    }
                }
        );
    }

    private void requestSettings() {
        container.groups.getGroupSettings(
                groupId,
                new GroupRepository.Callback<JSONObject>() {
                    @Override
                    public void success(JSONObject settings) {
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            loading = false;

                            if (settings == null) {
                                setControlsEnabled(false);
                                setStatus(
                                        "الخدمة لم تُرجع إعدادات صالحة.",
                                        muted
                                );
                                return;
                            }

                            originalPrivate = settings.optBoolean(
                                    "is_private", false
                            );
                            originalAdminsOnly = settings.optBoolean(
                                    "admin_only_messages", false
                            );
                            originalMembersInvite = settings.optBoolean(
                                    "members_can_invite", false
                            );
                            originalMembersEditInfo = settings.optBoolean(
                                    "members_can_edit_info", false
                            );

                            adminsOnlySwitch.setChecked(
                                    originalAdminsOnly
                            );
                            membersInviteSwitch.setChecked(
                                    originalMembersInvite
                            );
                            membersEditInfoSwitch.setChecked(
                                    originalMembersEditInfo
                            );

                            switchesReady = true;
                            setControlsEnabled(true);
                            setStatus(
                                    "تم تحميل الإعدادات المحفوظة.",
                                    accent
                            );
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> {
                            loading = false;
                            setControlsEnabled(false);
                            setStatus(
                                    "فشل تحميل الصلاحيات: "
                                            + errorMessage(error),
                                    muted
                            );
                        });
                    }
                }
        );
    }

    private void saveSettings() {
        if (saving || loading || !switchesReady) {
            return;
        }

        if (!isManager) {
            setStatus(
                    "لا تملك صلاحية تعديل إعدادات المجموعة.",
                    muted
            );
            return;
        }

        boolean adminsOnly = adminsOnlySwitch.isChecked();
        boolean membersInvite = membersInviteSwitch.isChecked();
        boolean membersEditInfo = membersEditInfoSwitch.isChecked();

        saving = true;
        setControlsEnabled(false);
        setStatus("جارٍ حفظ الصلاحيات...", muted);

        container.groups.updateGroupSettings(
                groupId,
                originalPrivate,
                adminsOnly,
                membersInvite,
                membersEditInfo,
                new GroupRepository.Callback<String>() {
                    @Override
                    public void success(String result) {
                        runOnUiThread(() -> {
                            saving = false;

                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            originalAdminsOnly = adminsOnly;
                            originalMembersInvite = membersInvite;
                            originalMembersEditInfo = membersEditInfo;

                            setControlsEnabled(true);
                            setStatus(
                                    "تم حفظ الصلاحيات بنجاح.",
                                    accent
                            );

                            Toast.makeText(
                                    GroupPermissionsActivity.this,
                                    "تم حفظ صلاحيات المجموعة",
                                    Toast.LENGTH_SHORT
                            ).show();
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> {
                            saving = false;

                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            setControlsEnabled(true);
                            setStatus(
                                    "لم يتم الحفظ: "
                                            + errorMessage(error),
                                    muted
                            );

                            new AlertDialog.Builder(
                                    GroupPermissionsActivity.this
                            )
                                    .setTitle("فشل حفظ الصلاحيات")
                                    .setMessage(errorMessage(error))
                                    .setPositiveButton("حسنًا", null)
                                    .show();
                        });
                    }
                }
        );
    }

    private void setControlsEnabled(boolean enabled) {
        if (adminsOnlySwitch != null) {
            adminsOnlySwitch.setEnabled(enabled);
        }

        if (membersInviteSwitch != null) {
            membersInviteSwitch.setEnabled(enabled);
        }

        if (membersEditInfoSwitch != null) {
            membersEditInfoSwitch.setEnabled(enabled);
        }
        
        if (membersInviteSwitch != null) {
            membersInviteSwitch.setEnabled(enabled);
        }

        if (membersEditInfoSwitch != null) {
            membersEditInfoSwitch.setEnabled(enabled);
        }

        if (saveView != null) {
            saveView.setEnabled(enabled);
            saveView.setAlpha(enabled ? 1f : 0.5f);
        }
        
        if (refreshView != null) {
            refreshView.setEnabled(!loading && !saving);
            refreshView.setAlpha(
                    (!loading && !saving) ? 1f : 0.5f
            );
        }
    }

    private void setStatus(String message, int color) {
        if (statusView != null) {
            statusView.setText(message);
            statusView.setTextColor(color);
        }
    }

    private void showFatalError(String message) {
        new AlertDialog.Builder(this)
                .setTitle("تعذّر فتح الصلاحيات")
                .setMessage(message)
                .setPositiveButton(
                        "رجوع",
                        (dialog, which) -> finish()
                )
                .setCancelable(false)
                .show();
    }
    
    private String errorMessage(Exception error) {
        if (error == null
                || error.getMessage() == null
                || error.getMessage().trim().isEmpty()) {
            return "حدث خطأ أثناء الاتصال بالخدمة.";
        }

        return error.getMessage();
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
            view.setTypeface(
                    Typeface.DEFAULT,
                    Typeface.BOLD
            );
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
                value * getResources()
                        .getDisplayMetrics().density + 0.5f
        );
    }
}

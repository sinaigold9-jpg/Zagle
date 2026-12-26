package com.zajel.app;

import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.EditText;
import android.widget.Toast;

import com.zajel.app.core.AppContainer;
import com.zajel.app.data.GroupRepository;
import com.zajel.app.data.SecureSessionStore;
import com.zajel.app.domain.Group;
import com.zajel.app.domain.GroupMember;
import com.zajel.app.domain.UserSession;

import java.util.List;
import java.util.Locale;

public final class GroupSettingsActivity extends BaseActivity {

    public static final String EXTRA_GROUP_ID =
            "com.zajel.app.GROUP_ID";

    public static final String EXTRA_GROUP_TITLE =
            "com.zajel.app.GROUP_TITLE";

    public static final String EXTRA_GROUP_DESCRIPTION =
            "com.zajel.app.GROUP_DESCRIPTION";

    public static final String EXTRA_GROUP_PRIVATE =
            "com.zajel.app.GROUP_PRIVATE";

    private AppContainer container;
    private LinearLayout content;
    private TextView refreshView;

    private String groupId;
    private String groupTitle;
    private String groupDescription;
    private String currentUserId = "";
    private String currentUserRole = "";

    private boolean groupPrivate;
    private boolean loading;
    private boolean isManager;
    private boolean isOwner;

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

        container =
                ((ZajelApplication) getApplication()).container();

        groupId = getIntent().getStringExtra(EXTRA_GROUP_ID);
        groupTitle = getIntent().getStringExtra(EXTRA_GROUP_TITLE);
        groupDescription =
                getIntent().getStringExtra(EXTRA_GROUP_DESCRIPTION);

        groupPrivate = getIntent().getBooleanExtra(
                EXTRA_GROUP_PRIVATE, false
        );

        if (groupId == null || groupId.trim().isEmpty()) {
            showInvalidGroup();
            return;
        }

        groupId = groupId.trim();

        groupTitle = safe(groupTitle, "المجموعة");

        try {
            UserSession session = new SecureSessionStore(this).read();

            if (session != null && session.userId != null) {
                currentUserId = session.userId.trim();
            }
        } catch (Exception e) {
            showFatalError(
                    "تعذّر التحقق من الحساب. أعد تسجيل الدخول "
                            + "ثم حاول فتح إعدادات المجموعة."
            );
            return;
        }

        if (currentUserId.isEmpty()) {
            showFatalError(
                    "سجّل الدخول أولًا لعرض إعدادات المجموعة."
            );
            return;
        }

        buildScreen();
        loadGroupDetails();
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

        android.widget.ImageButton back = createBackButton(accent);
        header.addView(back);

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.addView(text("إعدادات المجموعة", 18, ink, true));
        titles.addView(text(groupTitle, 12, muted, false));

        header.addView(
                titles,
                new LinearLayout.LayoutParams(0, -2, 1f)
        );

        refreshView = text("تحديث", 14, accent, true);
        refreshView.setPadding(dp(8), dp(10), dp(4), dp(10));
        refreshView.setOnClickListener(v -> loadGroupDetails());
        header.addView(refreshView);

        root.addView(header);
        root.addView(separator());

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);

        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(18), dp(16), dp(28));

        scroll.addView(content);

        content.addView(text(
                "جارٍ تحميل بيانات المجموعة...",
                14, muted, false
        ));

        root.addView(
                scroll,
                new LinearLayout.LayoutParams(-1, 0, 1f)
        );

        setContentView(root);
    }

    private void loadGroupDetails() {
        if (loading || isFinishing() || isDestroyed()) {
            return;
        }

        loading = true;
        setRefreshEnabled(false);

        content.removeAllViews();
        content.addView(text(
                "جارٍ تحميل بيانات المجموعة...",
                14, muted, false
        ));

        container.groups.myGroups(
                new GroupRepository.Callback<List<Group>>() {
                    @Override
                    public void success(List<Group> groups) {
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            Group found = null;

                            if (groups != null) {
                                for (Group group : groups) {
                                    if (group != null
                                            && group.id != null
                                            && groupId.equals(
                                                    group.id.trim())) {
                                        found = group;
                                        break;
                                    }
                                }
                            }

                            if (found == null) {
                                loading = false;
                                setRefreshEnabled(true);
                                showLoadError(
                                        "لم يتم العثور على المجموعة "
                                                + "ضمن مجموعات حسابك."
                                );
                                return;
                            }

                            groupTitle = safe(
                                    found.title,
                                    "المجموعة"
                            );
                            groupDescription = found.description;
                            groupPrivate = found.isPrivate;

                            loadMemberRole(found);
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            loading = false;
                            setRefreshEnabled(true);
                            showLoadError(errorMessage(error));
                        });
                    }
                }
        );
    }

    private void loadMemberRole(Group group) {
        container.groups.members(
                groupId,
                new GroupRepository.Callback<List<GroupMember>>() {
                    @Override
                    public void success(List<GroupMember> members) {
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            currentUserRole = "";

                            isOwner = group.ownerId != null
                                    && currentUserId.equals(
                                            group.ownerId.trim()
                                    );

                            if (members != null) {
                                for (GroupMember member : members) {
                                    if (member != null
                                            && member.userId != null
                                            && currentUserId.equals(
                                                    member.userId.trim())) {
                                        currentUserRole =
                                                normalizeRole(member.role);
                                        break;
                                    }
                                }
                            }

                            if (isOwner) {
                                currentUserRole = "owner";
                            }

                            isManager = isOwner
                                    || "admin".equals(currentUserRole);

                            loading = false;
                            setRefreshEnabled(true);
                            renderSettings();
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            loading = false;
                            setRefreshEnabled(true);

                            showLoadError(
                                    "تعذّر التحقق من عضويتك وصلاحياتك. "
                                            + errorMessage(error)
                            );
                        });
                    }
                }
        );
    }

    private void renderSettings() {
        content.removeAllViews();

        content.addView(text(
                "معلومات المجموعة",
                18, ink, true
        ));

        content.addView(settingCard(
                "اسم المجموعة",
                groupTitle,
                "الاسم الحالي المسجل للمجموعة.",
                null
        ));

        String description =
                groupDescription == null
                        || groupDescription.trim().isEmpty()
                        || "null".equalsIgnoreCase(
                                groupDescription.trim())
                        ? "لا يوجد وصف للمجموعة."
                        : groupDescription.trim();

        content.addView(settingCard(
        "نبذة عن المجموعة",
        description,
        isManager
                ? "أضف نبذة المجموعة أو حدّثها."
                : "نبذة المجموعة الحالية.",
        isManager ? this::showDescriptionEditor : null,
        isManager
                ? (description.equals("لا يوجد وصف للمجموعة.")
                        ? "إضافة نبذة"
                        : "تعديل النبذة")
                : ""
));

        content.addView(settingCard(
                "خصوصية المجموعة",
                groupPrivate ? "مجموعة خاصة" : "مجموعة عامة",
                groupPrivate
                        ? "المجموعة مسجلة كخاصة."
                        : "المجموعة مسجلة كعامة.",
                null
        ));

        content.addView(settingCard(
                "صلاحيتك الحالية",
                roleLabel(currentUserRole),
                isManager
                        ? "تتوفر لك أدوات الإدارة وفق صلاحيات حسابك."
                        : "يمكنك عرض معلومات المجموعة واستخدام "
                                + "خيارات الأعضاء المتاحة لك.",
                null
        ));

        TextView heading = text(
                isManager ? "إدارة المجموعة" : "خيارات الأعضاء",
                18, ink, true
        );
        heading.setPadding(0, dp(24), 0, dp(10));
        content.addView(heading);

        if (isManager) {
            content.addView(settingCard(
                    "إدارة الأعضاء",
                    "عرض الأعضاء وإدارة أدوارهم",
                    "تُنفذ تغييرات الأدوار والإزالة عبر خدمات "
                            + "الخلفية التي تتحقق من الصلاحيات.",
                    () -> openActivity(
                            GroupManagementActivity.class
                    )
            ));

            content.addView(settingCard(
                    "طلبات الانضمام",
                    "مراجعة الطلبات المعلقة",
                    "فتح شاشة مراجعة طلبات الانضمام للمجموعة.",
                    () -> openActivity(
                            GroupJoinRequestsActivity.class
                    )
            ));

            content.addView(settingCard(
                    "دعوة أعضاء",
                    "اختيار الأصدقاء لإضافتهم إلى المجموعة",
                    "تتحقق خدمة الإضافة من صلاحيات الدعوة "
                            + "وقواعد المجموعة.",
                    () -> openActivity(
                            GroupInviteActivity.class
                    )
            ));

            content.addView(settingCard(
                    "صلاحيات المجموعة",
                    "إعدادات الرسائل والدعوات وتعديل المعلومات",
                    "عدّل صلاحيات المجموعة من الشاشة التالية. "
                            + "إذا تعذر الحفظ، حاول مرة أخرى لاحقًا.",
                    () -> openActivity(
                            GroupPermissionsActivity.class
                    )
            ));
        } else {
            content.addView(settingCard(
                    "إدارة الأعضاء",
                    "متاحة للمالك والمسؤولين",
                    "لا تملك صلاحية إدارة أعضاء هذه المجموعة.",
                    null
            ));

            content.addView(settingCard(
                    "إعدادات الإدارة",
                    "متاحة للمالك والمسؤولين",
                    "يمكنك استخدام خيارات العضو المتاحة من "
                            + "المحادثة، مثل كتم الإشعارات إذا كانت "
                            + "مدعومة.",
                    null
            ));
        }

        TextView notice = text(
                "تختلف الخيارات المتاحة حسب دورك في المجموعة.",
                13, muted, false
        );
        notice.setPadding(dp(4), dp(20), dp(4), dp(8));
        content.addView(notice);
    }

private View settingCard(
        String title,
        String value,
        String description,
        Runnable action
) {
    return settingCard(title, value, description, action, "فتح");
}

private View settingCard(
        String title,
        String value,
        String description,
        Runnable action,
        String actionLabel
) {
    LinearLayout card = new LinearLayout(this);
    card.setOrientation(LinearLayout.VERTICAL);
    card.setPadding(dp(14), dp(13), dp(14), dp(13));
    card.setBackgroundColor(surface);

    card.addView(text(title, 15, ink, true));

    TextView valueView = text(value, 14, accent, true);
    valueView.setPadding(0, dp(7), 0, 0);
    card.addView(valueView);

    TextView descriptionView = text(
            description, 12, muted, false
    );
    descriptionView.setPadding(0, dp(5), 0, 0);
    card.addView(descriptionView);

    if (action != null) {
        TextView actionView = text(actionLabel, 13, accent, true);
        actionView.setGravity(Gravity.END);
        actionView.setPadding(0, dp(12), 0, 0);
        card.addView(actionView);

        card.setClickable(true);
        card.setFocusable(true);
        card.setOnClickListener(v -> action.run());
    }

    LinearLayout.LayoutParams params =
            new LinearLayout.LayoutParams(-1, -2);
    params.bottomMargin = dp(9);
    card.setLayoutParams(params);

    return card;
}
    
private void showDescriptionEditor() {
    if (!isManager) {
        return;
    }

    EditText input = new EditText(this);
    input.setText(
            groupDescription == null
                    || "null".equalsIgnoreCase(
                            groupDescription.trim())
                    ? ""
                    : groupDescription
    );
    input.setHint("اكتب نبذة عن المجموعة");
    input.setMinLines(3);
    input.setMaxLines(6);
    input.setGravity(Gravity.TOP | Gravity.START);
    input.setPadding(dp(12), dp(10), dp(12), dp(10));

    AlertDialog dialog = new AlertDialog.Builder(this)
            .setTitle("نبذة عن المجموعة")
            .setView(input)
            .setNegativeButton("إلغاء", null)
            .setPositiveButton("حفظ", null)
            .create();

    dialog.setOnShowListener(ignored ->
            dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                    .setOnClickListener(v -> {
                        String description =
                                input.getText().toString().trim();

                        dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                                .setEnabled(false);

                        container.groups.updateGroupDescription(
                                groupId,
                                description,
                                new GroupRepository.Callback<String>() {
                                    @Override
                                    public void success(String result) {
                                        runOnUiThread(() -> {
                                            if (isFinishing()
                                                    || isDestroyed()) {
                                                return;
                                            }

                                            groupDescription = description;
                                            dialog.dismiss();
                                            renderSettings();

                                            Toast.makeText(
                                                    GroupSettingsActivity.this,
                                                    "تم تحديث نبذة المجموعة.",
                                                    Toast.LENGTH_SHORT
                                            ).show();
                                        });
                                    }

                                    @Override
                                    public void error(Exception error) {
                                        runOnUiThread(() -> {
                                            if (isFinishing()
                                                    || isDestroyed()) {
                                                return;
                                            }

                                            dialog.getButton(
                                                    AlertDialog.BUTTON_POSITIVE
                                            ).setEnabled(true);

                                            new AlertDialog.Builder(
                                                    GroupSettingsActivity.this
                                            )
                                                    .setTitle("تعذّر حفظ النبذة")
                                                    .setMessage(
                                                            descriptionErrorMessage(
                                                                    error
                                                            )
                                                    )
                                                    .setPositiveButton(
                                                            "حسنًا", null
                                                    )
                                                    .show();
                                        });
                                    }
                                });
                    })
    );

    dialog.show();
}

private String descriptionErrorMessage(Exception error) {
    String details = error == null || error.getMessage() == null
            ? ""
            : error.getMessage().toLowerCase(Locale.ROOT);

    if (details.contains("description must not exceed 2000 characters")
            || details.contains("نبذة المجموعة طويلة")
            || details.contains("2000 characters")) {
        return "لم تُحفظ النبذة لأنها طويلة جدًا. اختصرها ثم حاول مرة أخرى.";
    }

    return "تعذّر حفظ النبذة الآن. تحقق من اتصالك وحاول مرة أخرى.";
}
    
    private void openActivity(Class<?> activityClass) {
        if (!isManager) {
            Toast.makeText(
                    this,
                    "لا تملك صلاحية فتح أدوات الإدارة.",
                    Toast.LENGTH_SHORT
            ).show();
            return;
        }

        Intent intent = new Intent(this, activityClass);
        intent.putExtra(EXTRA_GROUP_ID, groupId);
        intent.putExtra(EXTRA_GROUP_TITLE, groupTitle);
        intent.putExtra(EXTRA_GROUP_DESCRIPTION, groupDescription);
        intent.putExtra(EXTRA_GROUP_PRIVATE, groupPrivate);

        startActivity(intent);
    }

    private void showLoadError(String message) {
        content.removeAllViews();

        TextView title = text(
                "تعذّر تحميل إعدادات المجموعة",
                17, ink, true
        );
        title.setGravity(Gravity.CENTER);
        content.addView(title);

        TextView details = text(message, 13, muted, false);
        details.setGravity(Gravity.CENTER);
        details.setPadding(0, dp(12), 0, dp(18));
        content.addView(details);

        TextView retry = text(
                "إعادة المحاولة", 14, accent, true
        );
        retry.setGravity(Gravity.CENTER);
        retry.setPadding(dp(12), dp(14), dp(12), dp(14));
        retry.setOnClickListener(v -> loadGroupDetails());
        content.addView(retry);
    }

    private void showInvalidGroup() {
        new AlertDialog.Builder(this)
                .setTitle("تعذّر فتح الإعدادات")
                .setMessage(
                        "معرّف المجموعة غير صالح. ارجع إلى قائمة "
                                + "مجموعاتك وافتح المجموعة مرة أخرى."
                )
                .setPositiveButton(
                        "رجوع",
                        (dialog, which) -> finish()
                )
                .setOnCancelListener(dialog -> finish())
                .show();
    }

    private void showFatalError(String message) {
        new AlertDialog.Builder(this)
                .setTitle("تعذّر فتح إعدادات المجموعة")
                .setMessage(message)
                .setPositiveButton(
                        "حسنًا",
                        (dialog, which) -> finish()
                )
                .setCancelable(false)
                .show();
    }

    private void setRefreshEnabled(boolean enabled) {
        if (refreshView != null) {
            refreshView.setEnabled(enabled);
            refreshView.setAlpha(enabled ? 1f : 0.5f);
        }
    }

    private String normalizeRole(String role) {
        if (role == null) {
            return "";
        }

        String value = role.trim().toLowerCase(Locale.ROOT);

        if ("مالك".equals(value)) {
            return "owner";
        }

        if ("مسؤول".equals(value)
                || "مدير".equals(value)
                || "administrator".equals(value)) {
            return "admin";
        }

        if ("عضو".equals(value)) {
            return "member";
        }

        return value;
    }

    private String roleLabel(String role) {
        switch (normalizeRole(role)) {
            case "owner":
                return "مالك المجموعة";
            case "admin":
                return "مسؤول";
            case "member":
                return "عضو";
            default:
                return "الدور غير محدد";
        }
    }

    private String safe(String value, String fallback) {
        if (value == null
                || value.trim().isEmpty()
                || "null".equalsIgnoreCase(value.trim())) {
            return fallback;
        }

        return value.trim();
    }
    
    private String errorMessage(Exception error) {
        return "تعذر حفظ الإعدادات. تحقق من اتصالك وحاول مرة أخرى.";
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

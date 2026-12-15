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

public final class GroupSettingsActivity extends BaseActivity {

    public static final String EXTRA_GROUP_ID =
            "com.zajel.app.GROUP_ID";

    public static final String EXTRA_GROUP_TITLE =
            "com.zajel.app.GROUP_TITLE";

    public static final String EXTRA_GROUP_DESCRIPTION =
            "com.zajel.app.GROUP_DESCRIPTION";

    public static final String EXTRA_GROUP_PRIVATE =
            "com.zajel.app.GROUP_PRIVATE";

    private int ink;
    private int muted;
    private int accent;
    private int background;
    private int surface;
    private int divider;

    private String groupId;
    private String groupTitle;
    private String groupDescription;
    private boolean groupPrivate;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);

        ink = getColor(R.color.zajel_ink);
        muted = getColor(R.color.zajel_muted);
        accent = getColor(R.color.zajel_accent);
        background = getColor(R.color.zajel_background);
        surface = getColor(R.color.zajel_surface);
        divider = getColor(R.color.zajel_divider);

        groupId = getIntent().getStringExtra(EXTRA_GROUP_ID);
        groupTitle = getIntent().getStringExtra(EXTRA_GROUP_TITLE);
        groupDescription =
                getIntent().getStringExtra(EXTRA_GROUP_DESCRIPTION);
        groupPrivate = getIntent().getBooleanExtra(
                EXTRA_GROUP_PRIVATE, false);

        if (groupId == null || groupId.trim().isEmpty()) {
            showInvalidGroup();
            return;
        }

        if (groupTitle == null || groupTitle.trim().isEmpty()) {
            groupTitle = "المجموعة";
        }

        buildScreen();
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

        titles.addView(text("إعدادات المجموعة", 18, ink, true));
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
        content.setPadding(dp(16), dp(18), dp(16), dp(28));

        scroll.addView(content);

        content.addView(text(
                "معلومات المجموعة",
                18, ink, true));

        content.addView(settingCard(
                "اسم المجموعة",
                groupTitle,
                "عرض الاسم الحالي للمجموعة.",
                null));

        String description = groupDescription;

        if (description == null || description.trim().isEmpty()) {
            description = "لا يوجد وصف للمجموعة.";
        }

        content.addView(settingCard(
                "وصف المجموعة",
                description,
                "الوصف الحالي للمجموعة.",
                null));

        content.addView(settingCard(
                "خصوصية المجموعة",
                groupPrivate ? "مجموعة خاصة" : "مجموعة عامة",
                groupPrivate
                        ? "تحتاج المجموعة الخاصة إلى آلية انضمام معتمدة."
                        : "المجموعة مصنفة حاليًا على أنها عامة.",
                null));

        TextView managementHeading = text(
                "إدارة المجموعة",
                18, ink, true);
        managementHeading.setPadding(0, dp(24), 0, dp(10));
        content.addView(managementHeading);

        content.addView(settingCard(
                "صلاحيات الأعضاء",
                "إدارة الأدوار والمسؤولين",
                "مراجعة أدوار الأعضاء وصلاحياتهم.",
                () -> openManagement()));

        content.addView(settingCard(
                "إضافة أعضاء",
                "دعوة الأصدقاء إلى المجموعة",
                "اختيار الأصدقاء المراد إضافتهم.",
                () -> openInvites()));

        content.addView(settingCard(
                "طلبات الانضمام",
                "إدارة طلبات الانضمام للمجموعة",
                "تفعيل مراجعة الطلبات يتطلب ربط الخدمة الخلفية.",
                () -> showPendingNotice()));

        content.addView(settingCard(
                "صلاحيات إرسال الرسائل",
                "التحكم في من يمكنه إرسال الرسائل",
                "يتطلب تطبيق هذا الإعداد ربطه بصلاحيات قاعدة البيانات.",
                () -> showPendingNotice()));

        TextView notice = text(
                "ملاحظة: هذه الشاشة تعرض الإعدادات المتاحة "
                        + "للمراجعة. لم يتم حفظ تغييرات أو تعديل "
                        + "صلاحيات المجموعة من هذه الواجهة.",
                13, muted, false);

        notice.setPadding(
                dp(4), dp(20), dp(4), dp(8));

        content.addView(notice);

        root.addView(
                scroll,
                new LinearLayout.LayoutParams(-1, 0, 1f));

        setContentView(root);
    }

    private View settingCard(
            String title,
            String value,
            String description,
            Runnable action) {

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(14), dp(13), dp(14), dp(13));
        card.setBackground(round(surface, dp(12)));

        card.addView(text(title, 15, ink, true));

        TextView valueView = text(value, 14, accent, true);
        valueView.setPadding(0, dp(7), 0, 0);
        card.addView(valueView);

        TextView descriptionView = text(
                description, 12, muted, false);
        descriptionView.setPadding(0, dp(5), 0, 0);
        card.addView(descriptionView);

        if (action != null) {
            TextView actionView = text(
                    "فتح", 13, accent, true);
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

    private void openManagement() {
        android.content.Intent intent =
                new android.content.Intent(
                        this, GroupManagementActivity.class);

        intent.putExtra(
                GroupManagementActivity.EXTRA_GROUP_ID, groupId);
        intent.putExtra(
                GroupManagementActivity.EXTRA_GROUP_TITLE, groupTitle);

        startActivity(intent);
    }

    private void openInvites() {
        android.content.Intent intent =
                new android.content.Intent(
                        this, GroupInviteActivity.class);

        intent.putExtra(
                GroupInviteActivity.EXTRA_GROUP_ID, groupId);
        intent.putExtra(
                GroupInviteActivity.EXTRA_GROUP_TITLE, groupTitle);

        startActivity(intent);
    }

    private void showPendingNotice() {
        new AlertDialog.Builder(this)
                .setTitle("الإعداد غير مفعّل بعد")
                .setMessage(
                        "سيتم تفعيل هذه الوظيفة بعد ربط الواجهة "
                                + "بالخدمات الخلفية والتحقق من "
                                + "صلاحيات المستخدم.")
                .setPositiveButton("حسنًا", null)
                .show();
    }

    private void showInvalidGroup() {
        new AlertDialog.Builder(this)
                .setTitle("تعذّر فتح الإعدادات")
                .setMessage(
                        "ارجع إلى قائمة مجموعاتك وافتح المجموعة "
                                + "مرة أخرى.")
                .setPositiveButton(
                        "رجوع", (dialog, which) -> finish())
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
            view.setTypeface(
                    Typeface.DEFAULT, Typeface.BOLD);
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
                        .getDisplayMetrics().density + 0.5f);
    }
                       }
                          

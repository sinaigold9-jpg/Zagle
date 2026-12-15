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

public final class GroupPermissionsActivity extends BaseActivity {

    public static final String EXTRA_GROUP_ID =
            "com.zajel.app.GROUP_ID";

    public static final String EXTRA_GROUP_TITLE =
            "com.zajel.app.GROUP_TITLE";

    private int ink;
    private int muted;
    private int accent;
    private int background;
    private int surface;
    private int divider;

    private String groupId;
    private String groupTitle;

    private Switch adminsOnlySwitch;
    private Switch membersInviteSwitch;
    private Switch membersEditInfoSwitch;
    private Switch approveRequestsSwitch;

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

        if (groupId == null || groupId.trim().isEmpty()) {
            new AlertDialog.Builder(this)
                    .setTitle("تعذّر فتح الصلاحيات")
                    .setMessage("لم يتم تحديد المجموعة المطلوبة.")
                    .setPositiveButton(
                            "رجوع",
                            (dialog, which) -> finish())
                    .setOnCancelListener(dialog -> finish())
                    .show();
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

        titles.addView(text("صلاحيات المجموعة", 18, ink, true));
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
        content.setPadding(dp(16), dp(20), dp(16), dp(24));

        scroll.addView(content);

        content.addView(text(
                "التحكم في المجموعة",
                20, ink, true));

        TextView description = text(
                "راجع الخيارات التالية لتحديد طريقة إدارة "
                        + "المجموعة. التغييرات هنا تجريبية فقط "
                        + "ولا تُحفظ في قاعدة البيانات حاليًا.",
                14, muted, false);
        description.setPadding(0, dp(9), 0, dp(18));
        content.addView(description);

        adminsOnlySwitch = addPermission(
                content,
                "الرسائل للمشرفين فقط",
                "عند تفعيلها، يُفترض أن يتمكن المشرفون "
                        + "فقط من إرسال الرسائل.");

        membersInviteSwitch = addPermission(
                content,
                "السماح للأعضاء بدعوة أشخاص",
                "التحكم في قدرة الأعضاء العاديين على دعوة "
                        + "أشخاص جدد للمجموعة.");

        membersEditInfoSwitch = addPermission(
                content,
                "السماح للأعضاء بتعديل المعلومات",
                "التحكم في تعديل اسم المجموعة ووصفها "
                        + "بواسطة الأعضاء.");

        approveRequestsSwitch = addPermission(
                content,
                "مراجعة طلبات الانضمام",
                "يفترض أن تُراجع طلبات الانضمام للمجموعة "
                        + "قبل قبول الأعضاء الجدد.");

        TextView warning = text(
                "تنبيه: هذه الخيارات لا تعكس بالضرورة "
                        + "إعدادات المجموعة الحالية. لا يوجد "
                        + "تحميل أو حفظ فعلي للصلاحيات في هذه المرحلة.",
                13, muted, false);
        warning.setPadding(
                dp(4), dp(14), dp(4), dp(16));
        content.addView(warning);

        TextView save = text(
                "حفظ الصلاحيات",
                15, -1, true);
        save.setGravity(Gravity.CENTER);
        save.setPadding(dp(16), dp(14), dp(16), dp(14));
        save.setBackground(round(accent, dp(12)));
        save.setOnClickListener(v ->
                showNotConnectedNotice());

        content.addView(save);

        root.addView(
                scroll,
                new LinearLayout.LayoutParams(-1, 0, 1f));

        setContentView(root);
    }

    private Switch addPermission(
            LinearLayout parent,
            String title,
            String description) {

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
                description, 12, muted, false);
        detail.setPadding(0, dp(8), 0, 0);

        card.addView(toggle);
        card.addView(detail);

        LinearLayout.LayoutParams params =
                new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(10);
        parent.addView(card, params);

        return toggle;
    }

    private void showNotConnectedNotice() {
        new AlertDialog.Builder(this)
                .setTitle("الحفظ غير مفعّل")
                .setMessage(
                        "لم يتم حفظ أي تغيير. يلزم ربط هذه "
                                + "الواجهة بخدمة الصلاحيات في "
                                + "Supabase والتحقق من دور "
                                + "المستخدم قبل تطبيق الإعدادات.")
                .setPositiveButton("حسنًا", null)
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
            String value,
            float size,
            int color,
            boolean bold) {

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

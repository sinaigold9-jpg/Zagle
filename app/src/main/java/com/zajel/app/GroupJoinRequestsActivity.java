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

public final class GroupJoinRequestsActivity extends BaseActivity {

    public static final String EXTRA_GROUP_ID =
            "com.zajel.app.GROUP_ID";

    public static final String EXTRA_GROUP_TITLE =
            "com.zajel.app.GROUP_TITLE";

    private String groupId;
    private String groupTitle;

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

        groupId = getIntent().getStringExtra(EXTRA_GROUP_ID);
        groupTitle = getIntent().getStringExtra(EXTRA_GROUP_TITLE);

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

        LinearLayout heading = new LinearLayout(this);
        heading.setOrientation(LinearLayout.VERTICAL);

        heading.addView(text(
                "طلبات الانضمام", 18, ink, true));

        heading.addView(text(
                groupTitle, 12, muted, false));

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
        content.setPadding(dp(18), dp(22), dp(18), dp(24));

        scroll.addView(content);

        content.addView(text(
                "إدارة طلبات الأعضاء",
                20, ink, true));

        TextView introduction = text(
                "تُستخدم هذه الصفحة لمراجعة الأشخاص الذين "
                        + "يرغبون في الانضمام إلى المجموعة "
                        + "والتعامل مع طلباتهم.",
                14, muted, false);

        introduction.setPadding(0, dp(10), 0, dp(20));
        content.addView(introduction);

        LinearLayout information = new LinearLayout(this);
        information.setOrientation(LinearLayout.VERTICAL);
        information.setGravity(Gravity.CENTER_HORIZONTAL);
        information.setPadding(
                dp(20), dp(26), dp(20), dp(26));
        information.setBackground(round(surface, dp(16)));

        TextView symbol = text(
                "⋯", 36, accent, true);
        symbol.setGravity(Gravity.CENTER);
        information.addView(symbol);

        TextView emptyTitle = text(
                "قائمة الطلبات غير متصلة بعد",
                16, ink, true);
        emptyTitle.setGravity(Gravity.CENTER);
        emptyTitle.setPadding(0, dp(12), 0, dp(8));
        information.addView(emptyTitle);

        TextView details = text(
                "لم يتم ربط هذه الصفحة بقاعدة البيانات "
                        + "حتى الآن، لذلك لا يمكن عرض الطلبات "
                        + "الحقيقية أو قبولها أو رفضها من هنا.",
                13, muted, false);
        details.setGravity(Gravity.CENTER);
        information.addView(details);

        LinearLayout.LayoutParams infoParams =
                new LinearLayout.LayoutParams(-1, -2);
        infoParams.topMargin = dp(8);
        content.addView(information, infoParams);

        TextView nextStep = text(
                "ما الذي يلزم لتفعيل الصفحة؟",
                16, ink, true);
        nextStep.setPadding(0, dp(24), 0, dp(12));
        content.addView(nextStep);

        content.addView(infoCard(
                "1. تحميل الطلبات",
                "قراءة طلبات الانضمام الخاصة بهذه المجموعة "
                        + "من الخدمة الخلفية."));

        content.addView(infoCard(
                "2. مراجعة الطلب",
                "عرض بيانات مقدم الطلب والتحقق من صلاحية "
                        + "المستخدم الذي يدير المجموعة."));

        content.addView(infoCard(
                "3. قبول الطلب أو رفضه",
                "تنفيذ القرار من خلال العملية الخلفية "
                        + "المعتمدة وتحديث القائمة بعد نجاحها."));

        TextView footer = text(
                "لم يتم تنفيذ أي قبول أو رفض، ولم يتم تغيير "
                        + "أي بيانات في قاعدة البيانات من هذه الصفحة.",
                12, muted, false);
        footer.setPadding(0, dp(20), 0, dp(8));
        content.addView(footer);

        root.addView(
                scroll,
                new LinearLayout.LayoutParams(-1, 0, 1f));

        setContentView(root);
    }

    private View infoCard(String title, String description) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(14), dp(13), dp(14), dp(13));
        card.setBackground(round(surface, dp(12)));

        card.addView(text(title, 14, ink, true));

        TextView details = text(
                description, 12, muted, false);
        details.setPadding(0, dp(6), 0, 0);
        card.addView(details);

        LinearLayout.LayoutParams params =
                new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(9);
        card.setLayoutParams(params);

        return card;
    }

    private void showInvalidGroup() {
        new AlertDialog.Builder(this)
                .setTitle("تعذّر فتح طلبات الانضمام")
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
                value * getResources()
                        .getDisplayMetrics().density + 0.5f);
    }
    }
          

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
import android.widget.FrameLayout;
import android.widget.ImageView;

import com.zajel.app.data.ProfileRepository;
import com.zajel.app.domain.Profile;
import com.zajel.app.ui.AvatarLoader;

import java.util.List;

public final class GroupJoinRequestsActivity extends BaseActivity {

    public static final String EXTRA_GROUP_ID =
            "com.zajel.app.GROUP_ID";

    public static final String EXTRA_GROUP_TITLE =
            "com.zajel.app.GROUP_TITLE";

    private AppContainer container;
    private String groupId;
    private String groupTitle;

    private LinearLayout content;
    private TextView statusView;
    private TextView refreshView;

    private int ink;
    private int muted;
    private int accent;
    private int background;
    private int surface;
    private int divider;

    private boolean loading;
    private boolean actionRunning;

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

        groupId = getIntent().getStringExtra(EXTRA_GROUP_ID);
        groupTitle = getIntent().getStringExtra(EXTRA_GROUP_TITLE);

        if (groupId == null || groupId.trim().isEmpty()) {
            showInvalidGroup();
            return;
        }

        groupId = groupId.trim();

        if (groupTitle == null || groupTitle.trim().isEmpty()) {
            groupTitle = "المجموعة";
        } else {
            groupTitle = groupTitle.trim();
        }

        buildScreen();
        loadRequests();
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

        LinearLayout heading = new LinearLayout(this);
        heading.setOrientation(LinearLayout.VERTICAL);

        heading.addView(text("طلبات الانضمام", 18, ink, true));
        heading.addView(text(groupTitle, 12, muted, false));

        header.addView(
                heading,
                new LinearLayout.LayoutParams(0, -2, 1f));

        refreshView = text("تحديث", 14, accent, true);
        refreshView.setPadding(dp(8), dp(10), dp(4), dp(10));
        refreshView.setOnClickListener(v -> loadRequests());
        header.addView(refreshView);

        root.addView(header);
        root.addView(separator());

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);

        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(18), dp(16), dp(24));

        scroll.addView(content);

        statusView = text("جارٍ تحميل طلبات الانضمام...", 14, muted, false);
        statusView.setGravity(Gravity.CENTER);
        statusView.setPadding(dp(12), dp(28), dp(12), dp(28));
        content.addView(statusView);

        root.addView(
                scroll,
                new LinearLayout.LayoutParams(-1, 0, 1f));

        setContentView(root);
    }

    private void loadRequests() {
        if (loading || isFinishing()) {
            return;
        }

        loading = true;
        refreshView.setEnabled(false);
        refreshView.setAlpha(0.5f);

        content.removeAllViews();

        statusView = text(
                "جارٍ تحميل طلبات الانضمام...",
                14, muted, false);
        statusView.setGravity(Gravity.CENTER);
        statusView.setPadding(dp(12), dp(28), dp(12), dp(28));
        content.addView(statusView);

        container.groups.joinRequests(
                groupId,
                new GroupRepository.Callback<
                        List<GroupRepository.JoinRequest>>() {

                    @Override
                    public void success(
                            List<GroupRepository.JoinRequest> requests) {
                        runOnUiThread(() -> {
                            loading = false;
                            refreshView.setEnabled(true);
                            refreshView.setAlpha(1f);

                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            renderRequests(requests);
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> {
                            loading = false;
                            refreshView.setEnabled(true);
                            refreshView.setAlpha(1f);

                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            showLoadError(error);
                        });
                    }
                });
    }

    private void renderRequests(
            List<GroupRepository.JoinRequest> requests) {

        content.removeAllViews();

        content.addView(text(
                "طلبات المجموعة",
                20, ink, true));

        TextView description = text(
                "راجع الطلبات المعلقة، ثم اختر قبول الطلب أو رفضه.",
                13, muted, false);
        description.setPadding(0, dp(8), 0, dp(18));
        content.addView(description);

        if (requests == null || requests.isEmpty()) {
            LinearLayout empty = new LinearLayout(this);
            empty.setOrientation(LinearLayout.VERTICAL);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(dp(20), dp(30), dp(20), dp(30));
            empty.setBackgroundColor(surface);

            TextView symbol = text("✓", 30, accent, true);
            symbol.setGravity(Gravity.CENTER);
            empty.addView(symbol);

            TextView title = text(
                    "لا توجد طلبات معلقة",
                    16, ink, true);
            title.setGravity(Gravity.CENTER);
            title.setPadding(0, dp(10), 0, dp(6));
            empty.addView(title);

            TextView details = text(
                    "ستظهر هنا طلبات الانضمام التي تنتظر المراجعة.",
                    13, muted, false);
            details.setGravity(Gravity.CENTER);
            empty.addView(details);

            content.addView(empty);
            return;
        }

        for (GroupRepository.JoinRequest request : requests) {
            if (request == null) {
                continue;
            }

            content.addView(requestCard(request));
        }
    }

        private View requestCard(
            GroupRepository.JoinRequest request) {

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(15), dp(14), dp(15), dp(14));
        card.setBackgroundColor(surface);

        LinearLayout profileRow = new LinearLayout(this);
        profileRow.setOrientation(LinearLayout.HORIZONTAL);
        profileRow.setGravity(Gravity.CENTER_VERTICAL);

        FrameLayout avatarBox = new FrameLayout(this);
        LinearLayout.LayoutParams avatarParams =
                new LinearLayout.LayoutParams(dp(48), dp(48));
        avatarParams.setMargins(0, 0, dp(12), 0);
        profileRow.addView(avatarBox, avatarParams);

        ImageView avatar = new ImageView(this);
        FrameLayout.LayoutParams imageParams =
                new FrameLayout.LayoutParams(-1, -1);
        avatarBox.addView(avatar, imageParams);

        TextView initial = text("؟", 18, ink, true);
        initial.setGravity(Gravity.CENTER);
        initial.setBackground(round(surface, dp(24)));

        FrameLayout.LayoutParams initialParams =
                new FrameLayout.LayoutParams(-1, -1);
        avatarBox.addView(initial, initialParams);

        TextView user = text(
                "جارٍ تحميل الاسم...",
                15, ink, true);
        profileRow.addView(
                user,
                new LinearLayout.LayoutParams(0, -2, 1f));

        card.addView(profileRow);

        container.profiles.getById(
                request.userId,
                new ProfileRepository.Callback<Profile>() {

                    @Override
                    public void success(Profile profile) {
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            String displayName = profile == null
                                    || profile.displayName == null
                                    ? ""
                                    : profile.displayName.trim();

                            if (displayName.isEmpty()) {
                                displayName = "مستخدم زاجل";
                            }

                            user.setText(displayName);

                            AvatarLoader.get(
                                    GroupJoinRequestsActivity.this)
                                    .bind(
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

                            user.setText("مستخدم زاجل");
                            initial.setText("؟");
                        });
                    }
                });

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        actions.setPadding(0, dp(12), 0, 0);

        TextView approve = actionText("قبول الطلب", accent);
        approve.setOnClickListener(v ->
                confirmReview(request, true));

        TextView reject = actionText("رفض الطلب", 0xFFB3261E);
        reject.setOnClickListener(v ->
                confirmReview(request, false));

        actions.addView(
                approve,
                new LinearLayout.LayoutParams(0, -2, 1f));

        actions.addView(
                reject,
                new LinearLayout.LayoutParams(0, -2, 1f));

        card.addView(actions);

        LinearLayout.LayoutParams params =
                new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(12);
        card.setLayoutParams(params);

        return card;
        }

    private void confirmReview(
            GroupRepository.JoinRequest request,
            boolean approve) {

        if (actionRunning) {
            return;
        }

        String title = approve ? "قبول طلب الانضمام" : "رفض طلب الانضمام";
        String message = approve
                ? "هل تريد قبول هذا المستخدم وإضافته إلى المجموعة والمحادثة؟"
                : "هل تريد رفض طلب الانضمام؟";

        new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(message)
                .setNegativeButton("إلغاء", null)
                .setPositiveButton(
                        approve ? "قبول" : "رفض",
                        (dialog, which) -> reviewRequest(request, approve))
                .show();
    }

    private void reviewRequest(
            GroupRepository.JoinRequest request,
            boolean approve) {

        if (actionRunning) {
            return;
        }

        actionRunning = true;
        setActionsEnabled(false);

        Toast.makeText(
                this,
                approve ? "جارٍ قبول الطلب..." : "جارٍ رفض الطلب...",
                Toast.LENGTH_SHORT).show();

        container.groups.reviewJoinRequest(
                request.id,
                approve,
                new GroupRepository.Callback<String>() {

                    @Override
                    public void success(String result) {
                        runOnUiThread(() -> {
                            actionRunning = false;
                            setActionsEnabled(true);

                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            Toast.makeText(
                                    GroupJoinRequestsActivity.this,
                                    approve
                                            ? "تم قبول طلب الانضمام."
                                            : "تم رفض طلب الانضمام.",
                                    Toast.LENGTH_LONG).show();

                            loadRequests();
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> {
                            actionRunning = false;
                            setActionsEnabled(true);

                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            new AlertDialog.Builder(
                                    GroupJoinRequestsActivity.this)
                                    .setTitle("تعذّر تنفيذ الطلب")
                                    .setMessage(errorMessage(error))
                                    .setPositiveButton("حسنًا", null)
                                    .show();
                        });
                    }
                });
    }

    private void setActionsEnabled(boolean enabled) {
        if (content == null) {
            return;
        }

        setEnabledRecursively(content, enabled);
        refreshView.setEnabled(enabled && !loading);
    }

    private void setEnabledRecursively(View view, boolean enabled) {
        view.setEnabled(enabled);

        if (view instanceof LinearLayout) {
            LinearLayout layout = (LinearLayout) view;

            for (int i = 0; i < layout.getChildCount(); i++) {
                setEnabledRecursively(layout.getChildAt(i), enabled);
            }
        }
    }

    private void showLoadError(Exception error) {
        content.removeAllViews();

        TextView title = text(
                "تعذّر تحميل طلبات الانضمام",
                17, ink, true);
        title.setGravity(Gravity.CENTER);
        content.addView(title);

        TextView details = text(
                errorMessage(error),
                13, muted, false);
        details.setGravity(Gravity.CENTER);
        details.setPadding(0, dp(12), 0, dp(18));
        content.addView(details);

        TextView retry = actionText("إعادة المحاولة", accent);
        retry.setGravity(Gravity.CENTER);
        retry.setOnClickListener(v -> loadRequests());
        content.addView(retry);
    }

    private void showInvalidGroup() {
        new AlertDialog.Builder(this)
                .setTitle("تعذّر فتح طلبات الانضمام")
                .setMessage(
                        "معرّف المجموعة غير صالح. ارجع إلى قائمة "
                                + "مجموعاتك وافتح المجموعة مرة أخرى.")
                .setPositiveButton(
                        "رجوع", (dialog, which) -> finish())
                .setOnCancelListener(dialog -> finish())
                .show();
    }

    private TextView actionText(String value, int color) {
        TextView view = text(value, 14, color, true);
        view.setGravity(Gravity.CENTER);
        view.setPadding(dp(8), dp(12), dp(8), dp(12));
        view.setBackground(round(background, dp(9)));
        return view;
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

    private String safe(String value) {
        if (value == null || value.trim().isEmpty()
                || "null".equalsIgnoreCase(value)) {
            return "غير متاح";
        }

        return value;
    }

    private String errorMessage(Exception error) {
        return "تعذر إتمام الطلب. تحقق من اتصالك وحاول مرة أخرى.";
    }

    private int dp(float value) {
        return (int) (
                value * getResources()
                        .getDisplayMetrics().density + 0.5f);
    }
                }
            

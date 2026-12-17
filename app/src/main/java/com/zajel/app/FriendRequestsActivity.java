package com.zajel.app;

import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.zajel.app.core.AppContainer;
import com.zajel.app.data.SupabaseFriendRequestRepository;
import com.zajel.app.domain.FriendRequest;
import com.zajel.app.ui.AvatarLoader;

import java.util.List;

public final class FriendRequestsActivity extends BaseActivity {

    private AppContainer container;

    private LinearLayout list;
    private TextView status;
    private Button refreshButton;

    private int ink;
    private int muted;
    private int accent;
    private int accentText;
    private int background;
    private int card;
    private int divider;
    private int input;

    private boolean loading;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);

        loadColors();

        container = ((ZajelApplication) getApplication())
                .container();

        render();
        loadRequests();
    }

    private void loadColors() {
        ink = getColor(R.color.zajel_ink);
        muted = getColor(R.color.zajel_muted);
        accent = getColor(R.color.zajel_accent);
        accentText = getColor(R.color.zajel_accent_text);
        background = getColor(R.color.zajel_background);
        card = getColor(R.color.zajel_card);
        divider = getColor(R.color.zajel_divider);
        input = getColor(R.color.zajel_input);
    }

    private void render() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(background);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(18), dp(18), dp(24));
        root.setBackgroundColor(background);

        scroll.addView(root, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        setContentView(scroll);

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        TextView back = text("‹", 32, ink, true);
        back.setGravity(Gravity.CENTER);
        header.addView(back, new LinearLayout.LayoutParams(
                dp(42), dp(48)
        ));
        back.setOnClickListener(v -> finish());

        TextView title = text("طلبات الصداقة", 24, ink, true);
        title.setPadding(dp(8), 0, 0, 0);

        header.addView(title, new LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1
        ));

        root.addView(header);

        refreshButton = button("تحديث الطلبات");
        refreshButton.setOnClickListener(v -> loadRequests());

        LinearLayout.LayoutParams refreshParams =
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        dp(48)
                );
        refreshParams.topMargin = dp(12);
        root.addView(refreshButton, refreshParams);

        View line = new View(this);
        line.setBackgroundColor(divider);

        LinearLayout.LayoutParams lineParams =
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        dp(1)
                );
        lineParams.topMargin = dp(14);
        lineParams.bottomMargin = dp(10);

        root.addView(line, lineParams);

        status = text(
                "جارٍ تحميل طلبات الصداقة...",
                14,
                muted,
                false
        );
        status.setGravity(Gravity.CENTER);
        status.setPadding(dp(8), dp(20), dp(8), dp(20));
        root.addView(status);

        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        root.addView(list);
    }

    private void loadRequests() {
        if (loading) {
            return;
        }

        loading = true;
        refreshButton.setEnabled(false);
        status.setVisibility(View.VISIBLE);
        status.setText("جارٍ تحميل طلبات الصداقة...");
        list.removeAllViews();

        container.friendRequests.listIncoming(
                new SupabaseFriendRequestRepository.Callback<
                        List<FriendRequest>>() {

                    @Override
                    public void success(List<FriendRequest> requests) {
                        runOnUiThread(() -> {
                            loading = false;

                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            refreshButton.setEnabled(true);
                            list.removeAllViews();

                            if (requests != null) {
                                for (FriendRequest request : requests) {
                                    if (request != null) {
                                        addRequest(request);
                                    }
                                }
                            }

                            if (list.getChildCount() == 0) {
                                status.setText(
                                        "لا توجد طلبات صداقة واردة حاليًا."
                                );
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

                            refreshButton.setEnabled(true);
                            status.setVisibility(View.VISIBLE);
                            status.setText(
                                    "تعذر تحميل الطلبات. تحقق من الاتصال "
                                            + "ثم اضغط تحديث."
                            );
                        });
                    }
                }
        );
    }

    private void addRequest(FriendRequest request) {
        LinearLayout item = new LinearLayout(this);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setPadding(dp(14), dp(14), dp(14), dp(14));
        item.setBackground(rounded(card, dp(14)));

        LinearLayout.LayoutParams itemParams =
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                );
        itemParams.bottomMargin = dp(10);

        // الصورة (أو أول حرف) بجانب الاسم والتاريخ.
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);

        FrameLayout avatarBox = new FrameLayout(this);
        avatarBox.setBackground(rounded(input, dp(26)));

        TextView initial = text("", 20, accent, true);
        initial.setGravity(Gravity.CENTER);
        avatarBox.addView(initial,
                new FrameLayout.LayoutParams(-1, -1));

        ImageView image = new ImageView(this);
        avatarBox.addView(image,
                new FrameLayout.LayoutParams(-1, -1));

        AvatarLoader.get(this).bind(
                image, initial, request.avatarUrl, request.senderName);

        top.addView(avatarBox,
                new LinearLayout.LayoutParams(dp(52), dp(52)));

        LinearLayout names = new LinearLayout(this);
        names.setOrientation(LinearLayout.VERTICAL);
        names.setPadding(dp(12), 0, 0, 0);

        names.addView(text(request.senderName, 17, ink, true));

        if (!request.createdAt.isEmpty()) {
            TextView date = text(request.createdAt, 12, muted, false);
            date.setPadding(0, dp(4), 0, 0);
            names.addView(date);
        }

        top.addView(names,
                new LinearLayout.LayoutParams(0, -2, 1f));
        item.addView(top);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        actions.setPadding(0, dp(12), 0, 0);

        Button accept = button("قبول");
        Button reject = button("رفض");

        actions.addView(accept,
                new LinearLayout.LayoutParams(0, dp(46), 1));

        LinearLayout.LayoutParams rejectParams =
                new LinearLayout.LayoutParams(0, dp(46), 1);
        rejectParams.setMargins(dp(8), 0, 0, 0);

        actions.addView(reject, rejectParams);

        item.addView(actions);
        list.addView(item, itemParams);

        accept.setOnClickListener(v ->
                respond(request, true, accept, reject));

        reject.setOnClickListener(v ->
                respond(request, false, accept, reject));
    }

    private void respond(
            FriendRequest request,
            boolean acceptRequest,
            Button accept,
            Button reject
    ) {
        if (request == null || loading) {
            return;
        }

        accept.setEnabled(false);
        reject.setEnabled(false);

        SupabaseFriendRequestRepository.Callback<Void> callback =
                new SupabaseFriendRequestRepository.Callback<Void>() {

                    @Override
                    public void success(Void result) {
                        runOnUiThread(() -> {
                            loading = false;

                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            loadRequests();
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> {
                            loading = false;

                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            accept.setEnabled(true);
                            reject.setEnabled(true);

                            status.setVisibility(View.VISIBLE);
                            status.setText(
                                    "تعذر تنفيذ العملية. تحقق من الاتصال "
                                            + "ثم حاول مجددًا."
                            );
                        });
                    }
                };

        loading = true;

        if (acceptRequest) {
            container.friendRequests.accept(request.id, callback);
        } else {
            container.friendRequests.reject(request.id, callback);
        }
    }

    private TextView text(
            String value,
            int size,
            int color,
            boolean bold
    ) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setGravity(Gravity.START);

        if (bold) {
            view.setTypeface(
                    Typeface.DEFAULT,
                    Typeface.BOLD
            );
        }

        return view;
    }

    private Button button(String label) {
        Button view = new Button(this);
        view.setText(label);
        view.setTextSize(14);
        view.setAllCaps(false);
        view.setMinHeight(dp(44));
        view.setPadding(dp(8), dp(4), dp(8), dp(4));
        view.setTextColor(accentText);
        view.setBackgroundTintList(
                android.content.res.ColorStateList.valueOf(accent)
        );
        return view;
    }

    private GradientDrawable rounded(int fillColor, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(fillColor);
        drawable.setCornerRadius(radius);
        drawable.setStroke(dp(1), divider);
        return drawable;
    }

    private int dp(float value) {
        return (int) (value * getResources()
                .getDisplayMetrics().density + 0.5f);
    }
                    }

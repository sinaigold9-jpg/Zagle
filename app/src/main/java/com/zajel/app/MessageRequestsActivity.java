package com.zajel.app;

import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.TextUtils;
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
import com.zajel.app.data.SupabaseMessageRequestRepository;
import com.zajel.app.domain.Conversation;
import com.zajel.app.domain.MessageRequest;
import com.zajel.app.ui.AvatarLoader;

import java.util.List;

/**
 * الرسائل من خارج الأصدقاء: رسائل وصلتك من أشخاص ليسوا ضمن أصدقائك.
 * لا تظهر في محادثاتك إلا بعد القبول.
 */
public final class MessageRequestsActivity extends BaseActivity {

    /** اسم الصفحة (يُستخدم أيضًا في القائمة الجانبية). */
    public static final String SCREEN_TITLE = "الرسائل من خارج الأصدقاء";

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
    private boolean busy;
    private boolean resumedBefore;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);

        loadColors();

        container = ((ZajelApplication) getApplication())
                .container();

        render();
        loadRequests();
    }

    @Override
    protected void onResume() {
        super.onResume();

        // عند الرجوع من المحادثة نحدّث القائمة.
        if (resumedBefore) {
            loadRequests();
        }

        resumedBefore = true;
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

        TextView title = text(SCREEN_TITLE, 22, ink, true);
        title.setPadding(dp(8), 0, 0, 0);

        header.addView(title, new LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1
        ));

        root.addView(header);

        TextView hint = text(
                "رسائل وصلتك من أشخاص ليسوا ضمن أصدقائك. "
                        + "لن تظهر في محادثاتك إلا بعد قبولها.",
                13,
                muted,
                false
        );
        hint.setPadding(dp(8), dp(8), dp(8), 0);
        root.addView(hint);

        refreshButton = button("تحديث");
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

        status = text("جارٍ التحميل...", 14, muted, false);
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
        status.setText("جارٍ التحميل...");
        list.removeAllViews();

        container.messageRequests.list(
                new SupabaseMessageRequestRepository.Callback<
                        List<MessageRequest>>() {

                    @Override
                    public void success(List<MessageRequest> requests) {
                        runOnUiThread(() -> {
                            loading = false;

                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            refreshButton.setEnabled(true);
                            list.removeAllViews();

                            if (requests != null) {
                                for (MessageRequest request : requests) {
                                    if (request != null) {
                                        addRequest(request);
                                    }
                                }
                            }

                            if (list.getChildCount() == 0) {
                                status.setText(
                                        "لا توجد رسائل من خارج "
                                                + "أصدقائك حاليًا."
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
                                    SupabaseMessageRequestRepository
                                            .describeError(error)
                            );
                        });
                    }
                }
        );
    }

    private void addRequest(MessageRequest request) {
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

        String when = shortDate(request.lastMessageAt.isEmpty()
                ? request.createdAt
                : request.lastMessageAt);

        if (!when.isEmpty()) {
            TextView date = text(when, 12, muted, false);
            date.setPadding(0, dp(4), 0, 0);
            names.addView(date);
        }

        top.addView(names,
                new LinearLayout.LayoutParams(0, -2, 1f));
        item.addView(top);

        // معاينة الرسالة.
        String preview = request.lastMessage.trim().isEmpty()
                ? "أرسل لك مرفقًا"
                : request.lastMessage.trim();

        TextView previewView = text(preview, 15, ink, false);
        previewView.setMaxLines(3);
        previewView.setEllipsize(TextUtils.TruncateAt.END);
        previewView.setPadding(dp(4), dp(12), dp(4), 0);
        item.addView(previewView);

        if (request.messageCount > 1) {
            TextView count = text(
                    "عدد الرسائل: " + request.messageCount,
                    12,
                    muted,
                    false
            );
            count.setPadding(dp(4), dp(6), dp(4), 0);
            item.addView(count);
        }

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        actions.setPadding(0, dp(12), 0, 0);

        Button accept = button("قبول وفتح المحادثة");
        Button decline = button("رفض");

        actions.addView(accept,
                new LinearLayout.LayoutParams(0, dp(46), 2));

        LinearLayout.LayoutParams declineParams =
                new LinearLayout.LayoutParams(0, dp(46), 1);
        declineParams.setMargins(dp(8), 0, 0, 0);
        actions.addView(decline, declineParams);

        item.addView(actions);
        list.addView(item, itemParams);

        accept.setOnClickListener(v ->
                accept(request, accept, decline));

        decline.setOnClickListener(v ->
                decline(request, accept, decline));
    }

    private void accept(
            MessageRequest request,
            Button accept,
            Button decline
    ) {
        if (busy) {
            return;
        }

        busy = true;
        accept.setEnabled(false);
        decline.setEnabled(false);

        container.messageRequests.accept(
                request.id,
                new SupabaseMessageRequestRepository.Callback<
                        Conversation>() {

                    @Override
                    public void success(Conversation conversation) {
                        runOnUiThread(() -> {
                            busy = false;

                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            String title =
                                    conversation.title == null
                                            || conversation.title
                                            .trim().isEmpty()
                                    ? request.senderName
                                    : conversation.title.trim();

                            Intent intent = new Intent(
                                    MessageRequestsActivity.this,
                                    ChatActivity.class
                            );
                            intent.putExtra(
                                    ChatActivity.EXTRA_CONVERSATION_ID,
                                    conversation.id
                            );
                            intent.putExtra(
                                    ChatActivity.EXTRA_CONVERSATION_TITLE,
                                    title
                            );

                            startActivity(intent);
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() ->
                                fail(error, accept, decline));
                    }
                }
        );
    }

    private void decline(
            MessageRequest request,
            Button accept,
            Button decline
    ) {
        if (busy) {
            return;
        }

        busy = true;
        accept.setEnabled(false);
        decline.setEnabled(false);

        container.messageRequests.decline(
                request.id,
                new SupabaseMessageRequestRepository.Callback<Void>() {

                    @Override
                    public void success(Void result) {
                        runOnUiThread(() -> {
                            busy = false;

                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            loadRequests();
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() ->
                                fail(error, accept, decline));
                    }
                }
        );
    }

    private void fail(
            Exception error,
            Button accept,
            Button decline
    ) {
        busy = false;

        if (isFinishing() || isDestroyed()) {
            return;
        }

        accept.setEnabled(true);
        decline.setEnabled(true);

        status.setVisibility(View.VISIBLE);
        status.setText(
                SupabaseMessageRequestRepository.describeError(error)
        );
    }

    /** 2026-12-18T11:15:00Z -> 2026-12-18 11:15 */
    private String shortDate(String iso) {
        if (iso == null || iso.length() < 16) {
            return iso == null ? "" : iso;
        }

        return iso.substring(0, 10) + " " + iso.substring(11, 16);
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
            view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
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

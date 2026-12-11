package com.zajel.app;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.content.Context;
import android.content.Intent;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.zajel.app.core.AppContainer;
import com.zajel.app.data.ExploreRepository;
import com.zajel.app.data.SupabaseFriendRequestRepository;
import com.zajel.app.domain.ExploreItem;
import com.zajel.app.domain.PublicAd;
import com.zajel.app.domain.PublicSuggestion;

import java.util.ArrayList;
import java.util.List;

public final class ExploreActivity extends Activity {

    private LinearLayout content;
    private LinearLayout resultsContainer;
    private EditText search;
    private TextView status;
    private AppContainer container;
    private Button findButton;

    private int dp(float value) {
        return (int) (value * getResources()
                .getDisplayMetrics().density + 0.5f);
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);

        container = ((ZajelApplication) getApplication()).container();

        if (container.auth.current() == null) {
            Intent intent = new Intent(this, AuthActivity.class);
            intent.addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK
                            | Intent.FLAG_ACTIVITY_CLEAR_TASK
            );
            startActivity(intent);
            finish();
            return;
        }

        render();
        loadPublicContent();
    }

    private void render() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);

        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(20), dp(24), dp(20), dp(24));
        content.setBackgroundColor(Color.rgb(247, 249, 252));

        scroll.addView(content, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        setContentView(scroll);

        TextView back = text("‹  رجوع", 17, Color.rgb(0, 115, 180), true);
        back.setPadding(0, 0, 0, dp(12));
        content.addView(back);
        back.setOnClickListener(v -> finish());

        TextView title = text(
                "استكشف", 28, Color.rgb(24, 45, 61), true);
        content.addView(title);

        TextView subtitle = text(
                "ابحث عن المستخدمين والمجموعات والغرف العامة",
                15,
                Color.rgb(91, 108, 121),
                false
        );
        subtitle.setPadding(0, dp(8), 0, dp(16));
        content.addView(subtitle);

        LinearLayout searchRow = new LinearLayout(this);
        searchRow.setOrientation(LinearLayout.HORIZONTAL);
        searchRow.setGravity(Gravity.CENTER_VERTICAL);
        content.addView(searchRow);

        search = new EditText(this);
        search.setHint("اسم المستخدم أو الاسم الظاهر");
        search.setTextSize(16);
        search.setSingleLine(true);
        search.setInputType(
                InputType.TYPE_CLASS_TEXT
                        | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        );
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        search.setPadding(dp(12), dp(8), dp(12), dp(8));
        search.setMinHeight(dp(52));

        LinearLayout.LayoutParams searchParams =
                new LinearLayout.LayoutParams(
                        0,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        1f
                );
        searchParams.setMargins(0, 0, dp(8), 0);
        searchRow.addView(search, searchParams);

        Button clearButton = new Button(this);
        clearButton.setText("مسح");
        clearButton.setAllCaps(false);
        searchRow.addView(clearButton);

        clearButton.setOnClickListener(v -> {
            search.setText("");
            resultsContainer.removeAllViews();
            status.setText("اكتب اسمًا للبحث عن مستخدم أو محتوى عام.");
            search.requestFocus();
        });

        findButton = new Button(this);
        findButton.setText("بحث");
        findButton.setAllCaps(false);

        LinearLayout.LayoutParams findParams =
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                );
        findParams.topMargin = dp(8);
        findParams.bottomMargin = dp(8);
        content.addView(findButton, findParams);

        findButton.setOnClickListener(v -> runSearch());

        search.setOnEditorActionListener((view, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                runSearch();
                return true;
            }
            return false;
        });

        status = text(
                "اكتب كلمة للبحث.",
                14,
                Color.rgb(91, 108, 121),
                false
        );
        status.setPadding(0, dp(8), 0, dp(8));
        content.addView(status);

        resultsContainer = new LinearLayout(this);
        resultsContainer.setOrientation(LinearLayout.VERTICAL);
        content.addView(resultsContainer);
    }

    private void loadPublicContent() {
        container.explore.suggestions(
                new ExploreRepository.Callback<List<PublicSuggestion>>() {
                    @Override
                    public void success(List<PublicSuggestion> rows) {
                        runOnUiThread(() -> {
                            if (!isFinishing() && !isDestroyed()) {
                                section("اقتراحات", rowsToText(rows));
                            }
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        // فشل الاقتراحات لا يعطل البحث.
                    }
                }
        );

        container.explore.publicAds(
                new ExploreRepository.Callback<List<PublicAd>>() {
                    @Override
                    public void success(List<PublicAd> rows) {
                        runOnUiThread(() -> {
                            if (!isFinishing() && !isDestroyed()) {
                                section("إعلانات عامة", adsToText(rows));
                            }
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        // فشل الإعلانات لا يعطل البحث.
                    }
                }
        );
    }

    private void runSearch() {
        String query = search.getText().toString().trim();

        if (query.isEmpty()) {
            status.setText("اكتب كلمة أو اسمًا للبحث أولًا.");
            search.requestFocus();
            return;
        }

        hideKeyboard();

        findButton.setEnabled(false);
        status.setText("جارٍ البحث...");
        resultsContainer.removeAllViews();

        container.explore.search(
                query,
                new ExploreRepository.Callback<List<ExploreItem>>() {
                    @Override
                    public void success(List<ExploreItem> rows) {
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            findButton.setEnabled(true);
                            resultsContainer.removeAllViews();

                            if (rows == null || rows.isEmpty()) {
                                status.setText(
                                        "لم يتم العثور على نتائج مطابقة."
                                );
                                return;
                            }

                            status.setText("عدد النتائج: " + rows.size());
                            addHeading("نتائج البحث");

                            for (ExploreItem item : rows) {
                                if (item == null) {
                                    continue;
                                }

                                if ("user".equalsIgnoreCase(item.type)) {
                                    addUserResult(item);
                                } else {
                                    addPublicResult(item);
                                }
                            }
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            findButton.setEnabled(true);
                            status.setText(
                                    "تعذر إكمال البحث. تحقق من الاتصال "
                                            + "وإعدادات قاعدة البيانات."
                            );
                        });
                    }
                }
        );
    }

    private void addUserResult(ExploreItem item) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(14), dp(14), dp(14), dp(14));
        card.setBackground(rounded(Color.WHITE, dp(14)));

        LinearLayout.LayoutParams cardParams =
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                );
        cardParams.bottomMargin = dp(10);

        TextView name = text(
                safe(item.title, "مستخدم زاجل"),
                17,
                Color.rgb(24, 45, 61),
                true
        );
        card.addView(name);

        if (item.description != null
                && !item.description.trim().isEmpty()) {
            TextView username = text(
                    item.description.trim(),
                    14,
                    Color.rgb(91, 108, 121),
                    false
            );
            username.setPadding(0, dp(4), 0, dp(8));
            card.addView(username);
        }

        TextView relationship = text(
                relationshipLabel(item.relationshipStatus),
                13,
                Color.rgb(91, 108, 121),
                false
        );
        relationship.setPadding(0, dp(4), 0, dp(8));
        card.addView(relationship);

        Button action = new Button(this);
        action.setAllCaps(false);
        card.addView(action, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(46)
        ));

        configureRelationshipAction(
                item,
                action,
                relationship
        );

        resultsContainer.addView(card, cardParams);
    }

    private void configureRelationshipAction(
            ExploreItem item,
            Button action,
            TextView relationship
    ) {
        String current = safe(item.relationshipStatus, "none");

        switch (current) {
            case "friend":
                action.setText("صديق بالفعل");
                action.setEnabled(false);
                break;

            case "request_sent":
                action.setText("تم إرسال طلب الصداقة");
                action.setEnabled(false);
                break;

            case "request_received":
                action.setText("عرض طلبات الصداقة");
                action.setOnClickListener(v -> {
                    startActivity(new Intent(
                            this,
                            FriendRequestsActivity.class
                    ));
                });
                break;

            default:
                action.setText("إضافة صديق");
                action.setOnClickListener(v ->
                        sendFriendRequest(item, action, relationship));
                break;
        }
    }

    private void sendFriendRequest(
            ExploreItem item,
            Button action,
            TextView relationship
    ) {
        if (item.ownerId == null || item.ownerId.trim().isEmpty()) {
            showRelationshipError(
                    action,
                    "معرّف المستخدم غير متاح."
            );
            return;
        }

        action.setEnabled(false);
        action.setText("جارٍ إرسال الطلب...");

        container.friendRequests.sendRequest(
                item.ownerId,
                new SupabaseFriendRequestRepository.Callback<String>() {
                    @Override
                    public void success(String result) {
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            String state = safe(result, "none");

                            relationship.setText(
                                    relationshipLabel(state)
                            );

                            switch (state) {
                                case "friend":
                                    action.setText("صديق بالفعل");
                                    action.setEnabled(false);
                                    break;

                                case "request_sent":
                                    action.setText(
                                            "تم إرسال طلب الصداقة"
                                    );
                                    action.setEnabled(false);
                                    break;

                                case "request_received":
                                    action.setText(
                                            "عرض طلبات الصداقة"
                                    );
                                    action.setEnabled(true);
                                    action.setOnClickListener(v ->
                                            startActivity(new Intent(
                                                    ExploreActivity.this,
                                                    FriendRequestsActivity.class
                                            ))
                                    );
                                    break;

                                default:
                                    action.setText("إضافة صديق");
                                    action.setEnabled(true);
                                    break;
                            }
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            action.setEnabled(true);
                            action.setText("إضافة صديق");

                            new android.app.AlertDialog.Builder(
                                    ExploreActivity.this
                            )
                                    .setTitle("تعذر إرسال الطلب")
                                    .setMessage(
                                            "لم يتم إرسال طلب الصداقة. "
                                                    + "تحقق من الاتصال "
                                                    + "وصلاحيات Supabase "
                                                    + "ثم حاول مجددًا."
                                    )
                                    .setPositiveButton("حسنًا", null)
                                    .show();
                        });
                    }
                }
        );
    }

    private String relationshipLabel(String state) {
        if (state == null) {
            return "لا توجد علاقة";
        }

        switch (state) {
            case "friend":
                return "أنتما صديقان";

            case "request_sent":
                return "طلب الصداقة مُرسل";

            case "request_received":
                return "أرسل إليك هذا المستخدم طلب صداقة";

            default:
                return "لستما صديقين بعد";
        }
    }

    private void addPublicResult(ExploreItem item) {
        String value = safe(item.type, "محتوى")
                + ": "
                + safe(item.title, "");

        if (item.description != null
                && !item.description.trim().isEmpty()) {
            value += "\n" + item.description.trim();
        }

        addSimpleCard(value);
    }

    private void addHeading(String heading) {
        TextView label = text(
                heading,
                20,
                Color.rgb(24, 45, 61),
                true
        );
        label.setPadding(0, dp(16), 0, dp(10));
        resultsContainer.addView(label);
    }

    private void section(String heading, List<String> values) {
        if (values == null || values.isEmpty()) {
            return;
        }

        addHeading(heading);

        for (String value : values) {
            addSimpleCard(value);
        }
    }

    private void addSimpleCard(String value) {
        TextView row = text(
                value,
                15,
                Color.rgb(40, 55, 68),
                false
        );
        row.setPadding(dp(14), dp(14), dp(14), dp(14));
        row.setBackground(rounded(Color.WHITE, dp(12)));

        LinearLayout.LayoutParams params =
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                );
        params.bottomMargin = dp(8);

        resultsContainer.addView(row, params);
    }

    private List<String> rowsToText(List<PublicSuggestion> rows) {
        List<String> out = new ArrayList<>();

        if (rows == null) {
            return out;
        }

        for (PublicSuggestion item : rows) {
            if (item == null) {
                continue;
            }

            String title = safe(item.title, "");
            String reason = safe(item.reason, "");

            out.add(title + (reason.isEmpty() ? "" : "\n" + reason));
        }

        return out;
    }

    private List<String> adsToText(List<PublicAd> rows) {
        List<String> out = new ArrayList<>();

        if (rows == null) {
            return out;
        }

        for (PublicAd item : rows) {
            if (item == null) {
                continue;
            }

            String title = safe(item.title, "");
            String body = safe(item.body, "");

            out.add(title + (body.isEmpty() ? "" : "\n" + body));
        }

        return out;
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
                    view.getTypeface(),
                    Typeface.BOLD
            );
        }

        return view;
    }

    private GradientDrawable rounded(int color, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(radius)
                    return drawable;
    }

    private String safe(String value, String fallback) {
        return value == null || value.trim().isEmpty()
                ? fallback
                : value.trim();
    }

    private void showRelationshipError(
            Button action,
            String message
    ) {
        action.setEnabled(true);
        action.setText("إضافة صديق");

        new android.app.AlertDialog.Builder(this)
                .setTitle("تعذر تنفيذ العملية")
                .setMessage(message)
                .setPositiveButton("حسنًا", null)
                .show();
    }

    private void hideKeyboard() {
        try {
            InputMethodManager manager =
                    (InputMethodManager) getSystemService(
                            Context.INPUT_METHOD_SERVICE
                    );

            if (manager != null) {
                manager.hideSoftInputFromWindow(
                        search.getWindowToken(),
                        0
                );
            }
        } catch (Exception ignored) {
            // لا يؤثر إخفاء لوحة المفاتيح في عملية البحث.
        }
    }
}

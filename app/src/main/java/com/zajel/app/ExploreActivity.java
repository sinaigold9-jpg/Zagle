package com.zajel.app;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.content.Context;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.zajel.app.core.AppContainer;
import com.zajel.app.data.ExploreRepository;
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
    public void onCreate(Bundle state) {
        super.onCreate(state);

        container = ((ZajelApplication) getApplication()).container();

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

        TextView title = new TextView(this);
        title.setText("استكشف");
        title.setTextSize(28);
        title.setTextColor(Color.rgb(24, 45, 61));
        title.setGravity(Gravity.CENTER_VERTICAL);
        title.setPadding(0, 0, 0, dp(8));
        content.addView(title);

        TextView subtitle = new TextView(this);
        subtitle.setText(
                "ابحث عن المستخدمين والمجموعات والغرف العامة"
        );
        subtitle.setTextSize(15);
        subtitle.setTextColor(Color.rgb(91, 108, 121));
        subtitle.setPadding(0, 0, 0, dp(16));
        content.addView(subtitle);

        LinearLayout searchRow = new LinearLayout(this);
        searchRow.setOrientation(LinearLayout.HORIZONTAL);
        searchRow.setGravity(Gravity.CENTER_VERTICAL);

        content.addView(searchRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        search = new EditText(this);
        search.setHint("اكتب ما تريد البحث عنه");
        search.setTextSize(16);
        search.setSingleLine(true);
        search.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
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
        searchRow.addView(clearButton, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        clearButton.setOnClickListener(v -> {
            search.setText("");
            search.requestFocus();
            status.setText("اكتب كلمة للبحث عن محتوى عام.");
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

        status = new TextView(this);
        status.setTextSize(14);
        status.setTextColor(Color.rgb(91, 108, 121));
        status.setPadding(0, dp(8), 0, dp(8));
        content.addView(status);

        resultsContainer = new LinearLayout(this);
        resultsContainer.setOrientation(LinearLayout.VERTICAL);

        content.addView(resultsContainer, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));
    }

    private void loadPublicContent() {
        container.explore.suggestions(
                new ExploreRepository.Callback<List<PublicSuggestion>>() {
                    @Override
                    public void success(List<PublicSuggestion> rows) {
                        runOnUiThread(() -> {
                            section(
                                    "اقتراحات",
                                    rowsToText(rows)
                            );
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        // لا تجعل فشل الاقتراحات يعطل البحث.
                    }
                }
        );

        container.explore.publicAds(
                new ExploreRepository.Callback<List<PublicAd>>() {
                    @Override
                    public void success(List<PublicAd> rows) {
                        runOnUiThread(() -> {
                            section(
                                    "إعلانات عامة",
                                    adsToText(rows)
                            );
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        // لا تجعل فشل الإعلانات يعطل البحث.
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
        status.setText("جارٍ البحث عن النتائج العامة...");
        resultsContainer.removeAllViews();

        container.explore.search(
                query,
                new ExploreRepository.Callback<List<ExploreItem>>() {
                    @Override
                    public void success(List<ExploreItem> rows) {
                        runOnUiThread(() -> {
                            findButton.setEnabled(true);
                            resultsContainer.removeAllViews();

                            if (rows == null || rows.isEmpty()) {
                                status.setText(
                                        "لم يتم العثور على نتائج عامة مطابقة."
                                );
                                return;
                            }

                            status.setText(
                                    "عدد النتائج: " + rows.size()
                            );

                            section(
                                    "نتائج البحث",
                                    itemsToText(rows)
                            );
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> {
                            findButton.setEnabled(true);
                            status.setText(
                                    "تعذر إكمال البحث. تحقق من الاتصال وحاول مرة أخرى."
                            );
                        });
                    }
                }
        );
    }

    private void section(String heading, List<String> values) {
        if (values == null || values.isEmpty()) {
            return;
        }

        TextView label = new TextView(this);
        label.setText(heading);
        label.setTextSize(20);
        label.setTextColor(Color.rgb(24, 45, 61));
        label.setPadding(0, dp(20), 0, dp(8));

        resultsContainer.addView(label);

        for (String value : values) {
            TextView row = new TextView(this);
            row.setText(value);
            row.setTextSize(16);
            row.setTextColor(Color.rgb(40, 55, 68));
            row.setPadding(dp(12), dp(12), dp(12), dp(12));
            row.setBackgroundColor(Color.WHITE);

            LinearLayout.LayoutParams rowParams =
                    new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT
                    );

            rowParams.bottomMargin = dp(8);
            resultsContainer.addView(row, rowParams);
        }
    }

    private List<String> itemsToText(List<ExploreItem> rows) {
        List<String> out = new ArrayList<>();

        if (rows == null) {
            return out;
        }

        for (ExploreItem item : rows) {
            String type = item.type == null ? "" : item.type;
            String title = item.title == null ? "" : item.title;
            String description = item.description == null
                    ? ""
                    : item.description;

            String value = title;

            if (!type.isEmpty()) {
                value = type + ": " + value;
            }

            if (!description.trim().isEmpty()) {
                value += "\n" + description;
            }

            out.add(value);
        }

        return out;
    }

    private List<String> rowsToText(List<PublicSuggestion> rows) {
        List<String> out = new ArrayList<>();

        if (rows == null) {
            return out;
        }

        for (PublicSuggestion item : rows) {
            String title = item.title == null ? "" : item.title;
            String reason = item.reason == null ? "" : item.reason;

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
            String title = item.title == null ? "" : item.title;
            String body = item.body == null ? "" : item.body;

            out.add(title + (body.isEmpty() ? "" : "\n" + body));
        }

        return out;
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
            // إخفاء لوحة المفاتيح ليس شرطًا لعمل البحث.
        }
    }
            }
            

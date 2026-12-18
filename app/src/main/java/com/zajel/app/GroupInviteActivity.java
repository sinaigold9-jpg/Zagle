package com.zajel.app;

import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.zajel.app.core.AppContainer;
import com.zajel.app.data.ExploreRepository;
import com.zajel.app.data.GroupRepository;
import com.zajel.app.domain.ExploreItem;
import com.zajel.app.domain.GroupMember;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public final class GroupInviteActivity extends BaseActivity {

    public static final String EXTRA_GROUP_ID =
            "com.zajel.app.GROUP_ID";

    public static final String EXTRA_GROUP_TITLE =
            "com.zajel.app.GROUP_TITLE";

    private AppContainer container;
    private LinearLayout usersList;
    private TextView status;
    private EditText searchInput;
    private Button confirmButton;
    private Button retryButton;

    private final Map<String, ExploreItem> users =
            new LinkedHashMap<>();

    private final Map<String, CheckBox> checkBoxes =
            new LinkedHashMap<>();

    private final Set<String> existingMemberIds =
            new LinkedHashSet<>();

    private String groupId;
    private String groupTitle;
    private String currentQuery = "";

    private int ink;
    private int muted;
    private int accent;
    private int background;
    private int surface;
    private int divider;

    private boolean loadingMembers;
    private boolean searching;
    private boolean submitting;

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
            showInvalidGroup();
            return;
        }

        groupId = groupId.trim();

        if (groupTitle == null || groupTitle.trim().isEmpty()) {
            groupTitle = "المجموعة";
        }

        buildScreen();
        loadExistingMembers();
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

        TextView back = text("رجوع", 14, accent, true);
        back.setPadding(dp(4), dp(10), dp(12), dp(10));
        back.setOnClickListener(v -> finish());
        header.addView(back);

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.addView(text("إضافة أعضاء", 18, ink, true));
        titles.addView(text(groupTitle, 12, muted, false));

        header.addView(
                titles,
                new LinearLayout.LayoutParams(0, -2, 1f));

        root.addView(header);
        root.addView(separator());

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(16), dp(16), dp(16));

        content.addView(text(
                "ابحث عن أي مستخدم واختر من تريد إضافته للمجموعة.",
                14, ink, false));

        searchInput = new EditText(this);
        searchInput.setSingleLine(true);
        searchInput.setTextSize(15);
        searchInput.setTextColor(ink);
        searchInput.setHintTextColor(muted);
        searchInput.setHint("الاسم أو اسم المستخدم");
        searchInput.setPadding(dp(14), dp(10), dp(14), dp(10));
        searchInput.setBackground(round(surface, dp(12)));

        LinearLayout.LayoutParams searchParams =
                new LinearLayout.LayoutParams(-1, -2);
        searchParams.topMargin = dp(14);
        searchParams.bottomMargin = dp(10);
        content.addView(searchInput, searchParams);

        status = text(
                "جارٍ تحميل أعضاء المجموعة...",
                14, muted, false);
        status.setGravity(Gravity.CENTER);
        status.setPadding(dp(8), dp(18), dp(8), dp(18));
        content.addView(status);

        retryButton = button("إعادة المحاولة");
        retryButton.setVisibility(View.GONE);
        retryButton.setOnClickListener(v -> loadExistingMembers());
        content.addView(retryButton);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(false);
        scroll.setVerticalScrollBarEnabled(false);

        usersList = new LinearLayout(this);
        usersList.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(usersList);

        content.addView(
                scroll,
                new LinearLayout.LayoutParams(-1, 0, 1f));

        confirmButton = button("إضافة الأعضاء المحددين");
        confirmButton.setEnabled(false);

        LinearLayout.LayoutParams buttonParams =
                new LinearLayout.LayoutParams(-1, -2);
        buttonParams.topMargin = dp(12);
        content.addView(confirmButton, buttonParams);

        root.addView(
                content,
                new LinearLayout.LayoutParams(-1, 0, 1f));

        setContentView(root);

        searchInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(
                    CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(
                    CharSequence s, int start, int before, int count) {
                currentQuery = s == null ? "" : s.toString().trim();
                searchUsers();
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });

        confirmButton.setOnClickListener(v -> confirmSelection());
    }

    private void loadExistingMembers() {
        if (loadingMembers || submitting
                || isFinishing() || isDestroyed()) {
            return;
        }

        loadingMembers = true;
        retryButton.setVisibility(View.GONE);
        status.setText("جارٍ تحميل أعضاء المجموعة...");
        status.setVisibility(View.VISIBLE);
        usersList.removeAllViews();
        users.clear();
        checkBoxes.clear();
        existingMemberIds.clear();
        updateConfirmButton();

        container.groups.members(
                groupId,
                new GroupRepository.Callback<List<GroupMember>>() {
                    @Override
                    public void success(List<GroupMember> rows) {
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            existingMemberIds.clear();

                            if (rows != null) {
                                for (GroupMember member : rows) {
                                    if (member == null
                                            || member.userId == null
                                            || member.userId.trim().isEmpty()) {
                                        continue;
                                    }

                                    existingMemberIds.add(
                                            member.userId.trim());
                                }
                            }

                            loadingMembers = false;
                            updateConfirmButton();

                            if (currentQuery.isEmpty()) {
                                showSearchPrompt();
                            } else {
                                searchUsers();
                            }
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            loadingMembers = false;
                            showLoadError(
                                    "تعذّر تحميل أعضاء المجموعة. أعد المحاولة.");
                        });
                    }
                });
    }

    private void searchUsers() {
        if (searchInput == null
                || usersList == null
                || loadingMembers
                || submitting
                || isFinishing()
                || isDestroyed()) {
            return;
        }

        String query = currentQuery.trim();

        if (query.isEmpty()) {
            searching = false;
            users.clear();
            checkBoxes.clear();
            usersList.removeAllViews();
            showSearchPrompt();
            updateConfirmButton();
            return;
        }

        searching = true;
        users.clear();
        checkBoxes.clear();
        usersList.removeAllViews();
        status.setText("جارٍ البحث...");
        status.setVisibility(View.VISIBLE);
        retryButton.setVisibility(View.GONE);
        updateConfirmButton();

        container.explore.search(
                query,
                new ExploreRepository.Callback<List<ExploreItem>>() {
                    @Override
                    public void success(List<ExploreItem> rows) {
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            if (!query.equals(currentQuery.trim())) {
                                return;
                            }

                            searching = false;
                            users.clear();
                            checkBoxes.clear();
                            usersList.removeAllViews();

                            if (rows != null) {
                                for (ExploreItem item : rows) {
                                    if (item == null
                                            || !"user".equalsIgnoreCase(item.type)
                                            || item.ownerId == null
                                            || item.ownerId.trim().isEmpty()) {
                                        continue;
                                    }

                                    String userId = item.ownerId.trim();

                                    if (existingMemberIds.contains(userId)) {
                                        continue;
                                    }

                                    users.put(userId, item);
                                }
                            }

                            renderUsers();
                            updateConfirmButton();
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            if (!query.equals(currentQuery.trim())) {
                                return;
                            }

                            searching = false;
                            showLoadError(
                                    "تعذّر البحث عن المستخدمين. أعد المحاولة.");
                        });
                    }
                });
    }

    private void showSearchPrompt() {
        status.setText("اكتب اسم المستخدم أو اسمه للبحث.");
        status.setVisibility(View.VISIBLE);
        retryButton.setVisibility(View.GONE);
        usersList.removeAllViews();
        users.clear();
        checkBoxes.clear();
        updateConfirmButton();
    }

    private void showLoadError(String message) {
        if (isFinishing() || isDestroyed()) {
            return;
        }

        searching = false;
        users.clear();
        checkBoxes.clear();
        usersList.removeAllViews();

        status.setText(message);
        status.setVisibility(View.VISIBLE);
        retryButton.setVisibility(View.VISIBLE);

        updateConfirmButton();

        Toast.makeText(
                this,
                message,
                Toast.LENGTH_SHORT).show();
    }

    private void renderUsers() {
        usersList.removeAllViews();
        checkBoxes.clear();

        if (users.isEmpty()) {
            status.setText(
                    "لا توجد نتائج جديدة. جرّب اسمًا آخر.");
            status.setVisibility(View.VISIBLE);
            retryButton.setVisibility(View.GONE);
            updateConfirmButton();
            return;
        }

        status.setVisibility(View.GONE);
        retryButton.setVisibility(View.GONE);

        for (Map.Entry<String, ExploreItem> entry : users.entrySet()) {
            String userId = entry.getKey();
            ExploreItem item = entry.getValue();

            CheckBox checkBox = new CheckBox(this);

            String displayName = item.title == null
                    || item.title.trim().isEmpty()
                    ? "مستخدم زاجل"
                    : item.title.trim();

            String username = item.description == null
                    ? ""
                    : item.description.trim();

            checkBox.setText(username.isEmpty()
                    ? displayName
                    : displayName + "\n" + username);

            checkBox.setTextColor(ink);
            checkBox.setTextSize(15);
            checkBox.setButtonTintList(
                    ColorStateList.valueOf(accent));
            checkBox.setPadding(dp(8), dp(10), dp(8), dp(10));
            checkBox.setTag(userId);

            checkBox.setOnCheckedChangeListener(
                    (button, checked) -> updateConfirmButton());

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(dp(10), dp(4), dp(10), dp(4));
            row.setBackground(round(surface, dp(12)));
            row.setTag(userId);
            row.addView(checkBox);

            LinearLayout.LayoutParams params =
                    new LinearLayout.LayoutParams(-1, -2);
            params.bottomMargin = dp(8);
            usersList.addView(row, params);

            checkBoxes.put(userId, checkBox);
        }

        updateConfirmButton();
    }
        private void updateConfirmButton() {
        if (confirmButton == null) {
            return;
        }

        int count = selectedCount();

        confirmButton.setEnabled(
                count > 0
                        && !loadingMembers
                        && !searching
                        && !submitting);

        if (submitting) {
            confirmButton.setText("جارٍ إضافة الأعضاء...");
        } else if (loadingMembers || searching) {
            confirmButton.setText("جارٍ تحميل البيانات...");
        } else if (count == 0) {
            confirmButton.setText("إضافة الأعضاء المحددين");
        } else {
            confirmButton.setText(
                    "إضافة الأعضاء المحددين (" + count + ")");
        }
    }

    private int selectedCount() {
        int count = 0;

        for (Map.Entry<String, CheckBox> entry
                : checkBoxes.entrySet()) {
            if (!existingMemberIds.contains(entry.getKey())
                    && entry.getValue().isChecked()) {
                count++;
            }
        }

        return count;
    }

    private void confirmSelection() {
        if (submitting || loadingMembers || searching) {
            return;
        }

        List<String> selectedIds = new ArrayList<>();

        for (Map.Entry<String, CheckBox> entry
                : checkBoxes.entrySet()) {
            if (entry.getValue().isChecked()
                    && !existingMemberIds.contains(entry.getKey())) {
                selectedIds.add(entry.getKey());
            }
        }

        if (selectedIds.isEmpty()) {
            Toast.makeText(
                    this,
                    "اختر مستخدمًا واحدًا على الأقل.",
                    Toast.LENGTH_SHORT).show();
            return;
        }

        submitting = true;
        retryButton.setVisibility(View.GONE);
        status.setVisibility(View.GONE);
        updateConfirmButton();

        addSelectedMember(selectedIds, 0, 0);
    }

    private void addSelectedMember(
            List<String> selectedIds,
            int index,
            int addedCount) {

        if (isFinishing() || isDestroyed()) {
            return;
        }

        if (index >= selectedIds.size()) {
            submitting = false;
            updateConfirmButton();

            Toast.makeText(
                    this,
                    "تمت إضافة " + addedCount + " عضوًا للمجموعة.",
                    Toast.LENGTH_LONG).show();

            setResult(RESULT_OK);
            finish();
            return;
        }

        String userId = selectedIds.get(index);

        container.groups.addMember(
                groupId,
                userId,
                "member",
                new GroupRepository.Callback<GroupMember>() {
                    @Override
                    public void success(GroupMember member) {
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            existingMemberIds.add(userId);
                            checkBoxes.remove(userId);
                            users.remove(userId);

                            for (int i = 0;
                                    i < usersList.getChildCount();
                                    i++) {
                                View row = usersList.getChildAt(i);

                                if (userId.equals(row.getTag())) {
                                    usersList.removeViewAt(i);
                                    break;
                                }
                            }

                            addSelectedMember(
                                    selectedIds,
                                    index + 1,
                                    addedCount + 1);
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            submitting = false;
                            updateConfirmButton();

                            String message;

                            if (addedCount > 0) {
                                message = "تمت إضافة "
                                        + addedCount
                                        + " عضوًا. تعذّرت إضافة بقية الأعضاء.";
                            } else {
                                message = "تعذّرت إضافة العضو. حاول مرة أخرى.";
                            }

                            status.setText(message);
                            status.setVisibility(View.VISIBLE);

                            Toast.makeText(
                                    GroupInviteActivity.this,
                                    message,
                                    Toast.LENGTH_LONG).show();
                        });
                    }
                });
    }

    private void showInvalidGroup() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setPadding(dp(24), dp(24), dp(24), dp(24));
        root.setBackgroundColor(background);

        root.addView(text(
                "تعذّر فتح صفحة إضافة الأعضاء.",
                16, ink, true));

        TextView back = text("رجوع", 15, accent, true);
        back.setGravity(Gravity.CENTER);
        back.setPadding(dp(20), dp(18), dp(20), dp(18));
        back.setOnClickListener(v -> finish());
        root.addView(back);

        setContentView(root);
    }

    private View separator() {
        View line = new View(this);
        line.setBackgroundColor(divider);
        line.setLayoutParams(
                new LinearLayout.LayoutParams(-1, dp(1)));
        return line;
    }

    private Button button(String label) {
        Button result = new Button(this);
        result.setText(label);
        result.setAllCaps(false);
        result.setTextColor(getColor(R.color.zajel_accent_text));
        result.setBackground(round(accent, dp(12)));
        return result;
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
                value * getResources().getDisplayMetrics().density
                        + 0.5f);
    }
            }

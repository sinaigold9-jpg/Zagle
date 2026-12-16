package com.zajel.app;

import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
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
import com.zajel.app.data.GroupRepository;
import com.zajel.app.data.SupabaseFriendRequestRepository;
import com.zajel.app.domain.Friend;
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
    private LinearLayout friendsList;
    private TextView status;
    private EditText searchInput;
    private Button confirmButton;
    private Button retryButton;

    private final Map<String, Friend> friends =
            new LinkedHashMap<>();

    private final Map<String, CheckBox> checkBoxes =
            new LinkedHashMap<>();

    private final Set<String> existingMemberIds =
            new LinkedHashSet<>();

    private String groupId;
    private String groupTitle;

    private int ink;
    private int muted;
    private int accent;
    private int background;
    private int surface;
    private int divider;

    private boolean loading;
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
        loadFriends();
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
                "اختر الأصدقاء الذين تريد إضافتهم إلى المجموعة.",
                14, ink, false));

        searchInput = new EditText(this);
        searchInput.setSingleLine(true);
        searchInput.setTextSize(15);
        searchInput.setTextColor(ink);
        searchInput.setHintTextColor(muted);
        searchInput.setHint("ابحث بالاسم أو اسم المستخدم");
        searchInput.setPadding(dp(14), dp(10), dp(14), dp(10));
        searchInput.setBackground(round(surface, dp(12)));

        LinearLayout.LayoutParams searchParams =
                new LinearLayout.LayoutParams(-1, -2);
        searchParams.topMargin = dp(14);
        searchParams.bottomMargin = dp(10);
        content.addView(searchInput, searchParams);

        status = text("جارٍ تحميل أعضاء المجموعة والأصدقاء...",
                14, muted, false);
        status.setGravity(Gravity.CENTER);
        status.setPadding(dp(8), dp(18), dp(8), dp(18));
        content.addView(status);

        retryButton = button("إعادة تحميل الأصدقاء");
        retryButton.setVisibility(View.GONE);
        retryButton.setOnClickListener(v -> loadFriends());
        content.addView(retryButton);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(false);
        scroll.setVerticalScrollBarEnabled(false);

        friendsList = new LinearLayout(this);
        friendsList.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(friendsList);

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

        searchInput.addTextChangedListener(
                new android.text.TextWatcher() {
                    @Override
                    public void beforeTextChanged(
                            CharSequence s,
                            int start,
                            int count,
                            int after) {
                    }

                    @Override
                    public void onTextChanged(
                            CharSequence s,
                            int start,
                            int before,
                            int count) {
                        filterFriends(s == null ? "" : s.toString());
                    }

                    @Override
                    public void afterTextChanged(
                            android.text.Editable s) {
                    }
                });

        confirmButton.setOnClickListener(v -> confirmSelection());
    }

    /**
     * تحميل أعضاء المجموعة أولًا حتى لا تظهر الأسماء
     * الموجودة بالفعل ضمن قائمة الإضافة.
     */
    private void loadFriends() {
        if (loading || submitting
                || isFinishing() || isDestroyed()) {
            return;
        }

        loading = true;
        retryButton.setVisibility(View.GONE);
        status.setText("جارٍ تحميل أعضاء المجموعة والأصدقاء...");
        status.setVisibility(View.VISIBLE);
        friendsList.removeAllViews();
        friends.clear();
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

                            loadFriendRows();
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> showLoadError(
                                "تعذّر تحميل أعضاء المجموعة. "
                                        + "تحقق من الاتصال ثم أعد المحاولة."));
                    }
                });
    }

    private void loadFriendRows() {
        if (isFinishing() || isDestroyed()) {
            return;
        }

        container.friendRequests.listFriends(
                new SupabaseFriendRequestRepository.Callback<List<Friend>>() {
                    @Override
                    public void success(List<Friend> rows) {
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            loading = false;
                            friends.clear();
                            checkBoxes.clear();
                            friendsList.removeAllViews();

                            if (rows != null) {
                                for (Friend friend : rows) {
                                    if (friend == null
                                            || friend.id == null
                                            || friend.id.trim().isEmpty()) {
                                        continue;
                                    }

                                    String userId = friend.id.trim();

                                    if (existingMemberIds.contains(userId)) {
                                        continue;
                                    }

                                    friends.put(userId, friend);
                                }
                            }

                            renderFriends();
                            updateConfirmButton();
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> showLoadError(
                                "تعذّر تحميل الأصدقاء. "
                                        + "تحقق من الاتصال ثم أعد المحاولة."));
                    }
                });
    }

    private void showLoadError(String message) {
        if (isFinishing() || isDestroyed()) {
            return;
        }

        loading = false;
        friends.clear();
        checkBoxes.clear();
        friendsList.removeAllViews();

        status.setText(message);
        status.setVisibility(View.VISIBLE);
        retryButton.setVisibility(View.VISIBLE);

        updateConfirmButton();

        Toast.makeText(
                this,
                message,
                Toast.LENGTH_LONG).show();
    }

    private void renderFriends() {
        friendsList.removeAllViews();
        checkBoxes.clear();

        if (friends.isEmpty()) {
            if (existingMemberIds.isEmpty()) {
                status.setText("لا يوجد أصدقاء متاحون للإضافة حاليًا.");
            } else {
                status.setText(
                        "لا توجد أصدقاء جدد للإضافة؛ "
                                + "الأصدقاء المتاحون أعضاء بالفعل "
                                + "أو لا توجد صداقات مقبولة أخرى.");
            }

            status.setVisibility(View.VISIBLE);
            retryButton.setVisibility(View.GONE);
            updateConfirmButton();
            return;
        }

        status.setVisibility(View.GONE);
        retryButton.setVisibility(View.GONE);

        for (Map.Entry<String, Friend> entry : friends.entrySet()) {
            String userId = entry.getKey();
            Friend friend = entry.getValue();

            CheckBox checkBox = new CheckBox(this);

            String displayName = friend.displayName == null
                    || friend.displayName.trim().isEmpty()
                    ? "مستخدم"
                    : friend.displayName.trim();

            String username = friend.username == null
                    ? ""
                    : friend.username.trim();

            checkBox.setText(username.isEmpty()
                    ? displayName
                    : displayName + "\n@" + username);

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
            friendsList.addView(row, params);

            checkBoxes.put(userId, checkBox);
        }

        filterFriends(searchInput.getText().toString());
        updateConfirmButton();
    }

    private void filterFriends(String query) {
        if (friendsList == null || searchInput == null) {
            return;
        }

        String needle = query == null
                ? ""
                : query.trim().toLowerCase(Locale.ROOT);

        for (int i = 0; i < friendsList.getChildCount(); i++) {
            View row = friendsList.getChildAt(i);
            Object tag = row.getTag();

            if (!(tag instanceof String)) {
                row.setVisibility(View.GONE);
                continue;
            }

            String userId = (String) tag;
            Friend friend = friends.get(userId);

            if (friend == null
                    || existingMemberIds.contains(userId)) {
                row.setVisibility(View.GONE);
                continue;
            }

            String name = friend.displayName == null
                    ? ""
                    : friend.displayName.toLowerCase(Locale.ROOT);

            String username = friend.username == null
                    ? ""
                    : friend.username.toLowerCase(Locale.ROOT);

            boolean matches = needle.isEmpty()
                    || name.contains(needle)
                    || username.contains(needle);

            row.setVisibility(matches ? View.VISIBLE : View.GONE);
        }
    }

    private void updateConfirmButton() {
        if (confirmButton == null) {
            return;
        }

        int count = selectedCount();

        confirmButton.setEnabled(
                count > 0 && !loading && !submitting);

        if (submitting) {
            confirmButton.setText("جارٍ إضافة الأعضاء...");
        } else if (loading) {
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

        for (Map.Entry<String, CheckBox> entry : checkBoxes.entrySet()) {
            if (!existingMemberIds.contains(entry.getKey())
                    && entry.getValue().isChecked()) {
                count++;
            }
        }

        return count;
    }

    private void confirmSelection() {
        if (submitting || loading) {
            return;
        }

        List<String> selectedIds = new ArrayList<>();

        for (Map.Entry<String, CheckBox> entry : checkBoxes.entrySet()) {
            if (entry.getValue().isChecked()
                    && !existingMemberIds.contains(entry.getKey())) {
                selectedIds.add(entry.getKey());
            }
        }

        if (selectedIds.isEmpty()) {
            Toast.makeText(
                    this,
                    "اختر صديقًا واحدًا على الأقل.",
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

            String message = "تمت إضافة "
                    + addedCount + " عضوًا إلى المجموعة.";

            Toast.makeText(
                    this,
                    message,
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

                            /*
                             * سجّل العضو الذي تمت إضافته حتى لا يُرسل
                             * طلب إضافته مرة أخرى عند حدوث خطأ لاحق.
                             */
                            existingMemberIds.add(userId);
                            checkBoxes.remove(userId);

                            for (int i = 0;
                                    i < friendsList.getChildCount();
                                    i++) {
                                View row = friendsList.getChildAt(i);

                                if (userId.equals(row.getTag())) {
                                    row.setVisibility(View.GONE);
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

                            String reason = error == null
                                    ? null
                                    : error.getMessage();

                            if (reason == null
                                    || reason.trim().isEmpty()) {
                                reason = "حدث خطأ غير معروف.";
                            }
                            
                            String message;

                            if (addedCount > 0) {
                                message = "تمت إضافة "
                                        + addedCount
                                        + " عضوًا بنجاح، ثم فشلت إضافة "
                                        + "العضو التالي. السبب: "
                                        + reason
                                        + "\nيمكنك مراجعة الاختيارات "
                                        + "وإعادة المحاولة.";
                            } else {
                                message = "تعذّرت إضافة العضو. السبب: "
                                        + reason;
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

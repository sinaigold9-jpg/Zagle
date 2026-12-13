package com.zajel.app;

import android.app.AlertDialog;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.zajel.app.core.AppContainer;
import com.zajel.app.data.CommunityRepository;
import com.zajel.app.domain.Community;

import java.util.List;

/** Native Community list; group/channel relations remain repository-backed. */
public final class CommunitiesActivity extends BaseActivity {

    private AppContainer container;
    private LinearLayout list;
    private TextView status;

    private int ink;
    private int muted;
    private int accent;
    private int accentText;
    private int background;

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);

        ink = getColor(R.color.zajel_ink);
        muted = getColor(R.color.zajel_muted);
        accent = getColor(R.color.zajel_accent);
        accentText = getColor(R.color.zajel_accent_text);
        background = getColor(R.color.zajel_background);

        container = ((ZajelApplication) getApplication()).container();

        render();
        load();
    }

    private void render() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(background);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(32), dp(20), dp(24));
        root.setBackgroundColor(background);

        scroll.addView(root);
        setContentView(scroll);

        TextView title = new TextView(this);
        title.setText("Communities");
        title.setTextSize(28);
        title.setTextColor(ink);
        root.addView(title);

        Button create = new Button(this);
        create.setText("Create community");
        create.setAllCaps(false);
        create.setTextColor(accentText);
        create.setBackgroundTintList(ColorStateList.valueOf(accent));
        root.addView(create);
        create.setOnClickListener(v -> createCommunity());

        status = new TextView(this);
        status.setTextColor(muted);
        status.setPadding(0, dp(12), 0, dp(8));
        root.addView(status);

        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        root.addView(list);
    }

    private void load() {
        status.setText("Loading communities…");
        list.removeAllViews();

        container.communities.myCommunities(
                new CommunityRepository.Callback<List<Community>>() {
                    @Override
                    public void success(List<Community> values) {
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            list.removeAllViews();

                            status.setText(values == null || values.isEmpty()
                                    ? "No communities"
                                    : "Your communities");

                            if (values != null) {
                                for (Community value : values) {
                                    addCommunity(value);
                                }
                            }
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() ->
                                status.setText("Unable to load communities"));
                    }
                });
    }

    private void addCommunity(Community community) {
        TextView item = new TextView(this);
        item.setText(community.title + "\n" + community.description);
        item.setTextSize(18);
        item.setTextColor(ink);
        item.setPadding(0, dp(16), 0, dp(16));
        list.addView(item);
    }

    private void createCommunity() {
        EditText input = new EditText(this);
        input.setHint("Community name");

        new AlertDialog.Builder(this)
                .setTitle("Create community")
                .setView(input)
                .setPositiveButton("Create", (dialog, which) -> {
                    String name = input.getText().toString().trim();

                    if (name.isEmpty()) {
                        status.setText("Enter a community name");
                        return;
                    }

                    container.communities.create(
                            name,
                            "",
                            new CommunityRepository.Callback<Community>() {
                                @Override
                                public void success(Community value) {
                                    runOnUiThread(() -> load());
                                }

                                @Override
                                public void error(Exception error) {
                                    runOnUiThread(() -> status.setText(
                                            "Community creation failed"));
                                }
                            });
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private int dp(float value) {
        return (int) (value * getResources()
                .getDisplayMetrics().density + 0.5f);
    }
    }

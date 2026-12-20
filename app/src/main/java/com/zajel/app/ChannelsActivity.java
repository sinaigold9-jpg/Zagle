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
import com.zajel.app.data.ChannelRepository;
import com.zajel.app.domain.Channel;
import com.zajel.app.domain.ChannelPost;

import java.util.List;

/** Native channel list and channel actions. External URL sharing is intentionally not used. */
public final class ChannelsActivity extends BaseActivity {

    public static final String EXTRA_OPEN_CREATE =
            "com.zajel.app.extra.OPEN_CHANNEL_CREATE";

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

        if (getIntent() != null
                && getIntent().getBooleanExtra(EXTRA_OPEN_CREATE, false)) {
            getWindow().getDecorView().post(this::createChannel);
        }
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
        title.setText("Channels");
        title.setTextSize(28);
        title.setTextColor(ink);
        root.addView(title);

        Button create = button("Create channel");
        root.addView(create);
        create.setOnClickListener(v -> createChannel());

        status = new TextView(this);
        status.setTextColor(muted);
        status.setPadding(0, dp(12), 0, dp(8));
        root.addView(status);

        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        root.addView(list);
    }

    private void load() {
        status.setText("Loading channels…");
        list.removeAllViews();

        container.channels.publicChannels(
                new ChannelRepository.Callback<List<Channel>>() {
                    @Override
                    public void success(List<Channel> values) {
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            list.removeAllViews();

                            status.setText(values == null || values.isEmpty()
                                    ? "No public channels"
                                    : "Public channels");

                            if (values != null) {
                                for (Channel value : values) {
                                    addChannel(value);
                                }
                            }
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() ->
                                status.setText("Unable to load channels"));
                    }
                });
    }

    private void addChannel(Channel channel) {
        Button item = button(channel.title);
        list.addView(item);
        item.setOnClickListener(v -> openChannel(channel));
    }

    private void createChannel() {
        EditText input = new EditText(this);
        input.setHint("Channel name");

        new AlertDialog.Builder(this)
                .setTitle("Create channel")
                .setView(input)
                .setPositiveButton("Create", (dialog, which) -> {
                    String name = input.getText().toString().trim();

                    if (name.isEmpty()) {
                        status.setText("Enter a channel name");
                        return;
                    }

                    container.channels.create(
                            name,
                            "",
                            false,
                            new ChannelRepository.Callback<Channel>() {
                                @Override
                                public void success(Channel value) {
                                    runOnUiThread(() -> load());
                                }

                                @Override
                                public void error(Exception error) {
                                    runOnUiThread(() -> status.setText(
                                            "Channel creation failed"));
                                }
                            });
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void openChannel(Channel channel) {
        EditText input = new EditText(this);
        input.setHint("Write a post");

        new AlertDialog.Builder(this)
                .setTitle(channel.title)
                .setView(input)
                .setPositiveButton("Publish", (d, w) ->
                        container.channels.publish(
                                channel.id,
                                input.getText().toString(),
                                postCallback()))
                .setNeutralButton("Follow", (d, w) ->
                        container.channels.follow(
                                channel.id,
                                followCallback()))
                .setNegativeButton("Close", null)
                .show();
    }

    private ChannelRepository.Callback<ChannelPost> postCallback() {
        return new ChannelRepository.Callback<ChannelPost>() {
            @Override
            public void success(ChannelPost value) {
                runOnUiThread(() -> status.setText("Post published"));
            }

            @Override
            public void error(Exception error) {
                runOnUiThread(() -> status.setText("Could not publish post"));
            }
        };
    }

    private ChannelRepository.Callback<Void> followCallback() {
        return new ChannelRepository.Callback<Void>() {
            @Override
            public void success(Void value) {
                runOnUiThread(() -> status.setText("Channel followed"));
            }

            @Override
            public void error(Exception error) {
                runOnUiThread(() -> status.setText("Could not follow channel"));
            }
        };
    }

    private Button button(String label) {
        Button view = new Button(this);
        view.setText(label);
        view.setAllCaps(false);
        view.setTextColor(accentText);
        view.setBackgroundTintList(ColorStateList.valueOf(accent));
        return view;
    }

    private int dp(float value) {
        return (int) (value * getResources()
                .getDisplayMetrics().density + 0.5f);
    }
                                   }

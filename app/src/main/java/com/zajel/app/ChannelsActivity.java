package com.zajel.app;

import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.zajel.app.core.AppContainer;
import com.zajel.app.data.ChannelRepository;
import com.zajel.app.data.ChatDirectory;
import com.zajel.app.domain.Channel;
import com.zajel.app.domain.ChannelPost;

import java.util.ArrayList;
import java.util.List;

public final class ChannelsActivity extends BaseActivity {

    private AppContainer container;
    private ChatDirectory directory;
    private LinearLayout list;
    private TextView status;

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);
        container = ((ZajelApplication) getApplication()).container();
        directory = new ChatDirectory(this);
        render();
        load();
    }

    private void render() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(getColor(R.color.zajel_background));

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(32), dp(20), dp(24));
        scroll.addView(root);
        setContentView(scroll);

        TextView title = new TextView(this);
        title.setText("القنوات");
        title.setTextSize(28);
        title.setTextColor(getColor(R.color.zajel_ink));
        root.addView(title);

        Button create = button("إنشاء قناة");
        create.setOnClickListener(v -> createChannel());
        root.addView(create);

        status = new TextView(this);
        status.setTextColor(getColor(R.color.zajel_muted));
        status.setPadding(0, dp(12), 0, dp(8));
        root.addView(status);

        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        root.addView(list);
    }

    private void load() {
        status.setText("جارٍ تحميل القنوات...");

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
                                    ? "لا توجد قنوات عامة"
                                    : "القنوات العامة");

                            if (values != null) {
                                for (Channel channel : values) {
                                    Button item = button(channel.title);
                                    item.setOnClickListener(
                                            v -> openChannel(channel));
                                    list.addView(item);
                                }
                            }
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        show("تعذر تحميل القنوات");
                    }
                });
    }

    private void openChannel(Channel channel) {
        directory.channelRole(channel.id,
                new ChatDirectory.Callback<String>() {
                    @Override
                    public void success(String role) {
                        if (!isFinishing() && !isDestroyed()) {
                            showOptions(channel, role);
                        }
                    }

                    @Override
                    public void error(Exception error) {
                        show("تعذر فتح خيارات القناة");
                    }
                });
    }

    private void showOptions(Channel channel, String role) {
        SharedPreferences prefs =
                getSharedPreferences("zajel_channel_mute", MODE_PRIVATE);
        boolean muted = prefs.getBoolean(channel.id, false);

        List<String> labels = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();

        if (role.isEmpty()) {
            labels.add("متابعة القناة");
            actions.add(() -> follow(channel));
        } else {
            if ("owner".equals(role) || "admin".equals(role)) {
                labels.add("نشر منشور");
                actions.add(() -> writePost(channel));
            }

            labels.add(muted ? "إلغاء الكتم" : "كتم");
            actions.add(() -> {
                prefs.edit().putBoolean(channel.id, !muted).apply();
                status.setText(muted ? "تم إلغاء الكتم" : "تم كتم القناة");
            });

            if (!"owner".equals(role)) {
                labels.add("مغادرة القناة");
                actions.add(() -> confirmLeave(channel));
            }
        }

        new AlertDialog.Builder(this)
                .setTitle(channel.title)
                .setItems(labels.toArray(new String[0]),
                        (d, which) -> actions.get(which).run())
                .setNegativeButton("إغلاق", null)
                .show();
    }

    private void follow(Channel channel) {
        container.channels.follow(channel.id,
                new ChannelRepository.Callback<Void>() {
                    @Override
                    public void success(Void value) {
                        show("تمت متابعة القناة");
                    }

                    @Override
                    public void error(Exception error) {
                        show("تعذرت متابعة القناة");
                    }
                });
    }

    private void confirmLeave(Channel channel) {
        new AlertDialog.Builder(this)
                .setTitle("مغادرة القناة")
                .setMessage("هل تريد مغادرة " + channel.title + "؟")
                .setNegativeButton("إلغاء", null)
                .setPositiveButton("مغادرة", (d, w) ->
                        directory.leaveChannel(channel.id,
                                new ChatDirectory.Callback<Void>() {
                                    @Override
                                    public void success(Void value) {
                                        show("غادرت القناة");
                                    }

                                    @Override
                                    public void error(Exception error) {
                                        show("تعذرت مغادرة القناة");
                                    }
                                }))
                .show();
    }

    private void writePost(Channel channel) {
        EditText input = new EditText(this);
        input.setHint("اكتب المنشور");

        new AlertDialog.Builder(this)
                .setTitle(channel.title)
                .setView(input)
                .setNegativeButton("إلغاء", null)
                .setPositiveButton("نشر", (d, w) -> {
                    String body = input.getText().toString().trim();

                    if (body.isEmpty()) {
                        return;
                    }

                    container.channels.publish(channel.id, body,
                            new ChannelRepository.Callback<ChannelPost>() {
                                @Override
                                public void success(ChannelPost value) {
                                    show("تم النشر");
                                }

                                @Override
                                public void error(Exception error) {
                                    show("تعذر النشر");
                                }
                            });
                })
                .show();
    }

    private void createChannel() {
        EditText input = new EditText(this);
        input.setHint("اسم القناة");

        new AlertDialog.Builder(this)
                .setTitle("إنشاء قناة")
                .setView(input)
                .setNegativeButton("إلغاء", null)
                .setPositiveButton("إنشاء", (d, w) -> {
                    String name = input.getText().toString().trim();

                    if (name.isEmpty()) {
                        status.setText("اكتب اسم القناة");
                        return;
                    }

                    container.channels.create(name, "", false,
                            new ChannelRepository.Callback<Channel>() {
                                @Override
                                public void success(Channel value) {
                                    runOnUiThread(() -> load());
                                }

                                @Override
                                public void error(Exception error) {
                                    show("تعذر إنشاء القناة");
                                }
                            });
                })
                .show();
    }

    private void show(String message) {
        runOnUiThread(() -> status.setText(message));
    }

    private Button button(String label) {
        Button view = new Button(this);
        view.setText(label);
        view.setAllCaps(false);
        view.setTextColor(getColor(R.color.zajel_accent_text));
        view.setBackgroundTintList(
                ColorStateList.valueOf(getColor(R.color.zajel_accent)));
        return view;
    }

    private int dp(float value) {
        return (int) (value
                * getResources().getDisplayMetrics().density + 0.5f);
    }
}

package com.zajel.app.ui;

import android.app.Activity;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.zajel.app.R;
import com.zajel.app.UserProfileActivity;
import com.zajel.app.data.ChatDirectory;
import android.content.Intent;
import com.zajel.app.GroupDetailsActivity;

import java.util.Map;
import java.util.function.Consumer;

/** رأس المحادثة: صورة الصديق واسمه، أو قائمة المجموعة. */
public final class ChatHeader {

    private final Activity activity;
    private final LinearLayout header;
    private final TextView title;
    private final View videoCall, voiceCall;
    private final String conversationId, groupId;
    private final Consumer<String> onPeerName;

    private FrameLayout avatar;
    private TextView initial;
    private ImageView image;
    private ImageButton dots;

    public ChatHeader(
            Activity activity, LinearLayout header, TextView title,
            View videoCall, View voiceCall, String conversationId,
            String groupId, Consumer<String> onPeerName) {
        this.activity = activity;
        this.header = header;
        this.title = title;
        this.videoCall = videoCall;
        this.voiceCall = voiceCall;
        this.conversationId = conversationId;
        this.groupId = groupId == null ? "" : groupId.trim();
        this.onPeerName = onPeerName;
    }

    public void attach() {
        build();

        ChatDirectory directory = new ChatDirectory(activity);
        apply(directory.cached().get(conversationId));

        directory.load(new ChatDirectory.Callback<
                Map<String, ChatDirectory.Entry>>() {
            @Override
            public void success(Map<String, ChatDirectory.Entry> rows) {
                if (alive()) {
                    apply(rows.get(conversationId));
                }
            }

            @Override
            public void error(Exception error) {
                // بدون معلومات: نعامل المحادثة كخاصة.
                if (alive() && groupId.isEmpty()
                        && directory.cached().get(conversationId) == null) {
                    showCalls(true);
                }
            }
        });
    }

    private void build() {
        avatar = new FrameLayout(activity);
        avatar.setBackground(ChatIcons.circle(
                activity.getColor(R.color.zajel_input)));

        initial = new TextView(activity);
        initial.setGravity(Gravity.CENTER);
        initial.setTextSize(17);
        initial.setTextColor(activity.getColor(R.color.zajel_accent));
        avatar.addView(initial, new FrameLayout.LayoutParams(-1, -1));

        image = new ImageView(activity);
        avatar.addView(image, new FrameLayout.LayoutParams(-1, -1));
        avatar.setContentDescription("الملف الشخصي");
        avatar.setVisibility(View.GONE);
        header.addView(avatar, header.indexOfChild(title),
                ChatIcons.box(activity, 40, 4));

        dots = ChatIcons.plain(activity, R.drawable.ic_more_vert,
                "خيارات المجموعة", activity.getColor(R.color.zajel_ink));
        dots.setVisibility(View.GONE);
        header.addView(dots, ChatIcons.box(activity, 40, 0));

        showCalls(false);
    }
   
private void apply(ChatDirectory.Entry entry) {
    boolean group = !groupId.isEmpty()
            || entry != null && entry.group;

    if (group) {
        showCalls(false);

        String id = !groupId.isEmpty()
                ? groupId
                : entry.groupId;

        String groupTitle = title.getText().toString().trim();

        if (groupTitle.isEmpty()) {
            groupTitle = "المجموعة";
        }

        avatar.setVisibility(View.VISIBLE);
        initial.setText(groupTitle.substring(
                0, Math.min(1, groupTitle.length())));
        image.setImageDrawable(null);
        avatar.setContentDescription("معلومات المجموعة");

        final String finalTitle = groupTitle;

        View.OnClickListener openGroup = v -> {
            Intent intent = new Intent(
                    activity, GroupDetailsActivity.class);

            intent.putExtra(
                    GroupDetailsActivity.EXTRA_GROUP_ID, id);

            intent.putExtra(
                    GroupDetailsActivity.EXTRA_GROUP_TITLE,
                    finalTitle);

            activity.startActivity(intent);
        };

        avatar.setOnClickListener(openGroup);
        title.setOnClickListener(openGroup);

        if (!id.isEmpty()) {
            dots.setVisibility(View.VISIBLE);
            dots.setOnClickListener(v -> new GroupMenu(
                    activity, dots, id, finalTitle).show());
        } else {
            dots.setVisibility(View.GONE);
        }

        return;
    }

    if (entry == null || entry.peerId.isEmpty()) {
        return;
    }

    String name = entry.peerName.isEmpty()
            ? "مستخدم زاجل" : entry.peerName;

    title.setText(name);
    onPeerName.accept(name);
    showCalls(true);
    avatar.setVisibility(View.VISIBLE);
    AvatarLoader.get(activity)
            .bind(image, initial, entry.peerAvatar, name);

    View.OnClickListener open = v -> activity.startActivity(
            UserProfileActivity.intent(activity, entry.peerId, name));

    avatar.setOnClickListener(open);
    title.setOnClickListener(open);
}
    

        if (entry == null || entry.peerId.isEmpty()) {
            return;
        }

        String name = entry.peerName.isEmpty()
                ? "مستخدم زاجل" : entry.peerName;

        title.setText(name);
        onPeerName.accept(name);
        showCalls(true);
        avatar.setVisibility(View.VISIBLE);
        AvatarLoader.get(activity)
                .bind(image, initial, entry.peerAvatar, name);

        View.OnClickListener open = v -> activity.startActivity(
                UserProfileActivity.intent(activity, entry.peerId, name));
        avatar.setOnClickListener(open);
        title.setOnClickListener(open);
    }

    private void showCalls(boolean show) {
        videoCall.setVisibility(show ? View.VISIBLE : View.GONE);
        voiceCall.setVisibility(show ? View.VISIBLE : View.GONE);
    }

    private boolean alive() {
        return !activity.isFinishing() && !activity.isDestroyed();
    }
}

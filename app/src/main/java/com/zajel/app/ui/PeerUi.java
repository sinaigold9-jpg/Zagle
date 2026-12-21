package com.zajel.app.ui;

import android.app.Activity;
import android.content.Intent;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.zajel.app.PeerProfileActivity;
import com.zajel.app.R;
import com.zajel.app.data.ChatRepository;
import com.zajel.app.domain.Conversation;

import java.util.List;

/** صورة الطرف الآخر في القائمة وأعلى الشات. */
public final class PeerUi {

    private PeerUi() { }

    public static void bindList(Activity activity, FrameLayout box,
                                TextView initial, Conversation c) {
        if (c.peerId.isEmpty()) {
            return;
        }

        ImageView image = new ImageView(activity);
        box.addView(image, new FrameLayout.LayoutParams(-1, -1));
        AvatarLoader.get(activity).bind(image, initial, c.peerAvatar, c.title);
        box.setOnClickListener(v -> open(activity, c));
    }

    public static void bindHeader(Activity activity, LinearLayout header,
                                  ChatRepository chats, String conversationId) {
        chats.conversations(new ChatRepository.Callback<List<Conversation>>() {
            @Override
            public void success(List<Conversation> rows) {
                activity.runOnUiThread(() -> {
                    for (Conversation c : rows) {
                        if (c.id.equals(conversationId) && !c.peerId.isEmpty()) {
                            add(activity, header, c);
                            return;
                        }
                    }
                });
            }

            @Override
            public void error(Exception error) {
                // يبقى العنوان دون صورة.
            }
        });
    }

    private static void add(Activity activity, LinearLayout header,
                            Conversation c) {
        if (activity.isFinishing() || activity.isDestroyed()) {
            return;
        }

        FrameLayout box = new FrameLayout(activity);
        TextView initial = new TextView(activity);
        initial.setGravity(Gravity.CENTER);
        initial.setTextSize(18);
        initial.setTextColor(activity.getColor(R.color.zajel_accent));
        box.addView(initial, new FrameLayout.LayoutParams(-1, -1));
        bindList(activity, box, initial, c);
        header.addView(box, 1, ChatIcons.box(activity, 40, 4));
    }

    private static void open(Activity activity, Conversation c) {
        activity.startActivity(
                new Intent(activity, PeerProfileActivity.class)
                        .putExtra(PeerProfileActivity.EXTRA_ID, c.peerId)
                        .putExtra(PeerProfileActivity.EXTRA_NAME, c.title)
                        .putExtra(PeerProfileActivity.EXTRA_AVATAR, c.peerAvatar));
    }
}

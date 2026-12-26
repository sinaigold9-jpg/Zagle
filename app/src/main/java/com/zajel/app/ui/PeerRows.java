package com.zajel.app.ui;

import android.content.Context;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import com.zajel.app.data.ChatDirectory;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** يضع اسم الصديق وصورته في قائمة المحادثات. */
public final class PeerRows {

    private static final long REFRESH_MS = 30_000L;

    private final Context context;
    private final ChatDirectory directory;
    private final List<Runnable> waiting = new ArrayList<>();

    private Map<String, ChatDirectory.Entry> entries;
    private long loadedAt;
    private boolean loading;

    public PeerRows(Context context) {
        this.context = context;
        this.directory = new ChatDirectory(context);
        this.entries = directory.cached();
    }

    public void bind(
            String conversationId, View row, FrameLayout avatarBox,
            TextView initial, TextView name, String preview) {
                ImageView image = null;

        for (int i = 0; i < avatarBox.getChildCount(); i++) {
            View child = avatarBox.getChildAt(i);

            if (child instanceof ImageView) {
                image = (ImageView) child;
                break;
            }
        }

        if (image == null) {
            image = new ImageView(context);
            avatarBox.addView(
                    image, new FrameLayout.LayoutParams(-1, -1));
        }

        final ImageView avatarImage = image;

        Runnable apply = () -> {
            ChatDirectory.Entry entry = entries.get(conversationId);

            if (entry == null || entry.group || entry.peerName.isEmpty()) {
                return;
            }

            name.setText(entry.peerName);
            row.setTag(entry.peerName + " " + preview);

            AvatarLoader.get(context).bind(
                    avatarImage, initial, entry.peerAvatar, entry.peerName);
        };

        apply.run();

        if (!loading
                && System.currentTimeMillis() - loadedAt < REFRESH_MS) {
            return;
        }

        waiting.add(apply);

        if (loading) {
            return;
        }

        loading = true;
        directory.load(new ChatDirectory.Callback<
                Map<String, ChatDirectory.Entry>>() {
            @Override
            public void success(Map<String, ChatDirectory.Entry> value) {
                entries = value;
                finish();
            }

            @Override
            public void error(Exception error) {
                finish();
            }
        });
    }

    private void finish() {
        loading = false;
        loadedAt = System.currentTimeMillis();

        for (Runnable apply : waiting) {
            apply.run();
        }

        waiting.clear();
    }
}

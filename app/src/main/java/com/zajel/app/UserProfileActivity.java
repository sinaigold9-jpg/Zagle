package com.zajel.app;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.zajel.app.data.ChatDirectory;
import com.zajel.app.ui.AvatarLoader;

/** الملف العام لمستخدم آخر. لا يعرض البريد أو الهاتف. */
public final class UserProfileActivity extends BaseActivity {

    private static final String EXTRA_ID = "com.zajel.app.user.ID";
    private static final String EXTRA_NAME = "com.zajel.app.user.NAME";

    private ImageView image;
    private TextView initial, name, username, bio;

    public static Intent intent(Context context, String userId, String name) {
        return new Intent(context, UserProfileActivity.class)
                .putExtra(EXTRA_ID, userId)
                .putExtra(EXTRA_NAME, name);
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);

        String userId = getIntent().getStringExtra(EXTRA_ID);

        if (userId == null || userId.isEmpty()) {
            finish();
            return;
        }

        build();
        String fallback = getIntent().getStringExtra(EXTRA_NAME);
        name.setText(fallback == null ? "مستخدم زاجل" : fallback);
ChatDirectory directory = new ChatDirectory(this);

ChatDirectory.PublicProfile cached =
        directory.cachedPublicProfile(userId);

if (cached != null) {
    if (!cached.name.isEmpty()) {
        name.setText(cached.name);
    }

    username.setText(cached.username.isEmpty()
            ? "" : "@" + cached.username);

    bio.setText(cached.bio);

    AvatarLoader.get(this).bind(
            image, initial, cached.avatar,
            name.getText().toString());
}
        
        directory.publicProfile(userId,
                new ChatDirectory.Callback<ChatDirectory.PublicProfile>() {
                    @Override
                    public void success(ChatDirectory.PublicProfile p) {
                        if (isFinishing() || isDestroyed()) {
                            return;
                        }

                        if (p == null) {
    directory.clearCachedPublicProfile(userId);

    name.setText("مستخدم زاجل");
    username.setText("");
    bio.setText("هذا الملف غير متاح.");

    image.setImageDrawable(null);
    initial.setText("م");

    return;
                        }

                        if (!p.name.isEmpty()) {
                            name.setText(p.name);
                        }

                        username.setText(p.username.isEmpty()
                                ? "" : "@" + p.username);
                        bio.setText(p.bio);
                        AvatarLoader.get(UserProfileActivity.this).bind(
                                image, initial, p.avatar,
                                name.getText().toString());
                    }

                    @Override
                    public void error(Exception error) {
                        if (!isFinishing() && !isDestroyed()) {
                            bio.setText("تعذر تحميل الملف الشخصي.");
                        }
                    }
                });
    }

    private void build() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setGravity(Gravity.CENTER_HORIZONTAL);
        page.setPadding(dp(20), dp(24), dp(20), dp(24));

        TextView back = text("رجوع", 16, R.color.zajel_accent);
        back.setPadding(0, dp(8), 0, dp(20));
        back.setOnClickListener(v -> finish());
        page.addView(back, new LinearLayout.LayoutParams(-1, -2));

        FrameLayout avatar = new FrameLayout(this);
        initial = text("", 44, R.color.zajel_accent);
        initial.setGravity(Gravity.CENTER);
        initial.setBackgroundColor(getColor(R.color.zajel_input));
        avatar.addView(initial, new FrameLayout.LayoutParams(-1, -1));
        image = new ImageView(this);
        avatar.addView(image, new FrameLayout.LayoutParams(-1, -1));
        page.addView(avatar, new LinearLayout.LayoutParams(dp(120), dp(120)));

        name = text("", 24, R.color.zajel_ink);
        username = text("", 15, R.color.zajel_muted);
        bio = text("", 15, R.color.zajel_muted);

        for (TextView view : new TextView[] {name, username, bio}) {
            view.setGravity(Gravity.CENTER);
            view.setPadding(0, dp(10), 0, 0);
            page.addView(view, new LinearLayout.LayoutParams(-1, -2));
        }

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(getColor(R.color.zajel_background));
        scroll.setFillViewport(true);
        scroll.addView(page);
        setContentView(scroll);
    }

    private TextView text(String value, float size, int colorId) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(getColor(colorId));
        return view;
    }

    private int dp(float value) {
        return (int) (value
                * getResources().getDisplayMetrics().density + 0.5f);
    }
}

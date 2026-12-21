package com.zajel.app;

import android.os.Bundle;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.zajel.app.core.SupabaseClient;
import com.zajel.app.data.SecureSessionStore;
import com.zajel.app.ui.AvatarLoader;

import org.json.JSONObject;

/** عرض الملف الشخصي للطرف الآخر. */
public final class PeerProfileActivity extends BaseActivity {

    public static final String EXTRA_ID = "peer_id";
    public static final String EXTRA_NAME = "peer_name";
    public static final String EXTRA_AVATAR = "peer_avatar";

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);

        String id = getIntent().getStringExtra(EXTRA_ID);
        String name = getIntent().getStringExtra(EXTRA_NAME);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setPadding(dp(24), dp(48), dp(24), dp(24));
        root.setBackgroundColor(getColor(R.color.zajel_background));

        FrameLayout box = new FrameLayout(this);
        TextView initial = text("", 44);
        ImageView image = new ImageView(this);
        box.addView(initial, new FrameLayout.LayoutParams(-1, -1));
        box.addView(image, new FrameLayout.LayoutParams(-1, -1));
        root.addView(box, new LinearLayout.LayoutParams(dp(120), dp(120)));
        AvatarLoader.get(this).bind(image, initial,
                getIntent().getStringExtra(EXTRA_AVATAR), name);

        root.addView(text(name, 24));
        TextView username = text("", 15);
        TextView bio = text("", 15);
        root.addView(username);
        root.addView(bio);
        setContentView(root);

        load(id, username, bio);
    }

    private void load(String id, TextView username, TextView bio) {
        new Thread(() -> {
            try {
                String token = new SecureSessionStore(this).read().accessToken;
                JSONObject row = new SupabaseClient(this).request("GET",
                        "/rest/v1/profiles?id=eq." + id
                                + "&select=username,bio&limit=1",
                        token, null)
                        .getJSONArray("rows").getJSONObject(0);

                runOnUiThread(() -> {
                    if (!row.isNull("username")) {
                        username.setText("@" + row.optString("username"));
                    }
                    if (!row.isNull("bio")) {
                        bio.setText(row.optString("bio"));
                    }
                });
            } catch (Exception ignored) {
                // الملف المخفي: يظهر الاسم والصورة فقط.
            }
        }).start();
    }

    private TextView text(String value, int size) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(getColor(R.color.zajel_ink));
        view.setGravity(Gravity.CENTER);
        view.setPadding(0, dp(12), 0, 0);
        return view;
    }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }
}

package com.zajel.app;

import android.app.Activity;
import android.content.Context;
import android.widget.ImageButton;
import android.widget.LinearLayout;

import com.zajel.app.core.ThemeManager;
import com.zajel.app.ui.ChatIcons;

/**
 * Base class for all screens.
 *
 * Applies the user's theme choice (system / light / dark)
 * before the Activity resolves its colors and styles, and
 * rebuilds the screen when the choice changes elsewhere.
 */
public abstract class BaseActivity extends Activity {

    private int appliedThemeMode = ThemeManager.MODE_SYSTEM;

    @Override
    protected void attachBaseContext(Context newBase) {
        appliedThemeMode = ThemeManager.getMode(newBase);
        super.attachBaseContext(ThemeManager.wrap(newBase));
    }

    @Override
    protected void onResume() {
        super.onResume();

        if (ThemeManager.getMode(this) != appliedThemeMode) {
            recreate();
        }
    }

    /** A consistent top-bar back button used by every navigable screen. */
    protected ImageButton createBackButton(int tint) {
        ImageButton back = ChatIcons.plain(
                this,
                R.drawable.ic_arrow_back,
                getString(R.string.content_description_back),
                tint);
        back.setOnClickListener(v -> finish());
        back.setScaleX(
                getResources().getConfiguration().getLayoutDirection()
                        == android.view.View.LAYOUT_DIRECTION_RTL
                        ? -1f
                        : 1f);

        int size = (int) (44 * getResources().getDisplayMetrics().density + 0.5f);
        back.setLayoutParams(new LinearLayout.LayoutParams(size, size));
        return back;
    }
}

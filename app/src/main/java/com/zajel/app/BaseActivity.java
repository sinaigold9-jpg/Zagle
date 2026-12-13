package com.zajel.app;

import android.app.Activity;
import android.content.Context;

import com.zajel.app.core.ThemeManager;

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
}

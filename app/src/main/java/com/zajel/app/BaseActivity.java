package com.zajel.app;

import android.app.Activity;
import android.content.Context;

import com.zajel.app.core.ThemeManager;

/**
 * Base class for all screens.
 *
 * Applies the user's theme choice (system / light / dark)
 * before the Activity resolves its colors and styles.
 */
public abstract class BaseActivity extends Activity {

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(ThemeManager.wrap(newBase));
    }
}

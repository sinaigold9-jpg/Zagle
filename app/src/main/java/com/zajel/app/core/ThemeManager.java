package com.zajel.app.core;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;

/**
 * Stores the user's theme choice and applies it to an Activity context.
 *
 * MODE_SYSTEM follows the phone's light/dark setting.
 * MODE_LIGHT and MODE_DARK force one of the two palettes
 * (res/values and res/values-night).
 *
 * Accent and button colors are defined once per palette in colors.xml,
 * so buttons keep their normal colors in every mode.
 */
public final class ThemeManager {

    public static final int MODE_SYSTEM = 0;
    public static final int MODE_LIGHT = 1;
    public static final int MODE_DARK = 2;

    private static final String PREFS_NAME = "zajel_theme";
    private static final String KEY_MODE = "mode";

    private ThemeManager() { }

    public static int getMode(Context context) {
        int mode = prefs(context).getInt(KEY_MODE, MODE_SYSTEM);

        if (mode != MODE_LIGHT && mode != MODE_DARK) {
            return MODE_SYSTEM;
        }

        return mode;
    }

    public static void setMode(Context context, int mode) {
        int safeMode = (mode == MODE_LIGHT || mode == MODE_DARK)
                ? mode
                : MODE_SYSTEM;

        prefs(context).edit().putInt(KEY_MODE, safeMode).apply();
    }

    /**
     * Call from BaseActivity.attachBaseContext().
     * Returns the same context when the mode follows the system.
     */
    public static Context wrap(Context base) {
        int mode = getMode(base);

        if (mode == MODE_SYSTEM) {
            return base;
        }

        Configuration configuration =
                new Configuration(base.getResources().getConfiguration());

        int night = mode == MODE_DARK
                ? Configuration.UI_MODE_NIGHT_YES
                : Configuration.UI_MODE_NIGHT_NO;

        configuration.uiMode =
                (configuration.uiMode & ~Configuration.UI_MODE_NIGHT_MASK)
                        | night;

        return base.createConfigurationContext(configuration);
    }

    public static String label(int mode) {
        switch (mode) {
            case MODE_LIGHT:
                return "فاتح";
            case MODE_DARK:
                return "داكن";
            default:
                return "حسب النظام";
        }
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(
                PREFS_NAME,
                Context.MODE_PRIVATE
        );
    }
                                  }

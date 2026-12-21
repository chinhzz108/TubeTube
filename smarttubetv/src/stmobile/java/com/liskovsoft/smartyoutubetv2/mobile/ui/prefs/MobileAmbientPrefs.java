package com.liskovsoft.smartyoutubetv2.mobile.ui.prefs;

import android.content.Context;

/** User preference for YouTube-style Ambient Mode glow under the portrait player. */
public final class MobileAmbientPrefs {
    private static final String PREFS = "mobile_player_prefs";
    private static final String KEY_ENABLED = "ambient_mode_enabled";

    private MobileAmbientPrefs() {}

    public static boolean isEnabled(Context context) {
        if (context == null) return true;
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getBoolean(KEY_ENABLED, true);
    }

    public static void setEnabled(Context context, boolean enabled) {
        if (context == null) return;
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_ENABLED, enabled)
                .apply();
    }
}

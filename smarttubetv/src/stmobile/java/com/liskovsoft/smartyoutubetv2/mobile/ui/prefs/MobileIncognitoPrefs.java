package com.liskovsoft.smartyoutubetv2.mobile.ui.prefs;

import android.content.Context;

import com.liskovsoft.smartyoutubetv2.common.app.models.playback.service.WatchProgressPolicy;

/**
 * 1-tap Incognito Mode preference. When active, TubeTube pauses local watch-progress saving,
 * remote YouTube watch-history reporting, and local/remote search-history saving.
 */
public final class MobileIncognitoPrefs {
    private static final String PREFS = "mobile_incognito_prefs";
    private static final String KEY_ENABLED = "incognito_enabled";

    private MobileIncognitoPrefs() {}

    public static boolean isEnabled(Context context) {
        if (context == null) {
            return WatchProgressPolicy.isIncognitoActive();
        }
        boolean enabled = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getBoolean(KEY_ENABLED, false);
        WatchProgressPolicy.setIncognitoActive(enabled);
        return enabled;
    }

    public static void setEnabled(Context context, boolean enabled) {
        WatchProgressPolicy.setIncognitoActive(enabled);
        if (context != null) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .edit()
                    .putBoolean(KEY_ENABLED, enabled)
                    .apply();
        }
    }

    public static void syncOnStartup(Context context) {
        if (context != null) {
            boolean enabled = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .getBoolean(KEY_ENABLED, false);
            WatchProgressPolicy.setIncognitoActive(enabled);
        }
    }
}

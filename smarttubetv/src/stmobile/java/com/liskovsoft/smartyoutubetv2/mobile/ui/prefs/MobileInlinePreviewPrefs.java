package com.liskovsoft.smartyoutubetv2.mobile.ui.prefs;

import android.content.Context;

import com.liskovsoft.smartyoutubetv2.mobile.ui.browse.InlinePreviewPolicy;

/** Persistence for inline muted feed preview mode (Off / Wi-Fi only [default] / Always). */
public final class MobileInlinePreviewPrefs {
    private static final String PREFS = "mobile_inline_preview_prefs";
    private static final String KEY_MODE = "preview_mode";

    private MobileInlinePreviewPrefs() {}

    public static int getMode(Context context) {
        if (context == null) {
            return InlinePreviewPolicy.MODE_WIFI_ONLY;
        }
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getInt(KEY_MODE, InlinePreviewPolicy.MODE_WIFI_ONLY);
    }

    public static void setMode(Context context, int mode) {
        if (context == null) return;
        int clamped = (mode == InlinePreviewPolicy.MODE_OFF || mode == InlinePreviewPolicy.MODE_ALWAYS)
                ? mode : InlinePreviewPolicy.MODE_WIFI_ONLY;
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putInt(KEY_MODE, clamped)
                .apply();
    }
}

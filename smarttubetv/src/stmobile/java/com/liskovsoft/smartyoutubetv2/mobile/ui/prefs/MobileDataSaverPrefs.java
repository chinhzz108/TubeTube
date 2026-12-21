package com.liskovsoft.smartyoutubetv2.mobile.ui.prefs;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkInfo;
import android.os.Build;

import com.liskovsoft.smartyoutubetv2.mobile.ui.playback.CellularDataSaverPolicy;

/**
 * Phone-only preference & live network helper for TubeTube's automatic 4G/5G Mobile Data Saver.
 * Defaults to {@code true} so cellular connections automatically avoid wasteful prefetching and
 * 1080p60 Auto streams while Wi-Fi keeps full speed and multi-minute Flash buffering.
 */
public final class MobileDataSaverPrefs {
    private static final String PREFS = "mobile_player_prefs";
    private static final String KEY_CELLULAR_DATA_SAVER = "cellular_data_saver_v1";

    private MobileDataSaverPrefs() {}

    public static boolean isEnabled(Context context) {
        if (context == null) {
            return true;
        }
        return context.getApplicationContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getBoolean(KEY_CELLULAR_DATA_SAVER, true);
    }

    public static void setEnabled(Context context, boolean enabled) {
        if (context == null) {
            return;
        }
        context.getApplicationContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_CELLULAR_DATA_SAVER, enabled)
                .apply();
    }

    /** Returns {@code [isWifi, isMetered]} for the currently active network. */
    public static boolean[] inspectActiveNetwork(Context context) {
        boolean isWifi = false;
        boolean isMetered = false;
        if (context == null) {
            return new boolean[]{false, false};
        }
        try {
            ConnectivityManager cm = (ConnectivityManager) context.getApplicationContext()
                    .getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm != null) {
                isMetered = cm.isActiveNetworkMetered();
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    Network active = cm.getActiveNetwork();
                    NetworkCapabilities caps = active != null ? cm.getNetworkCapabilities(active) : null;
                    if (caps != null) {
                        isWifi = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                                || caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET);
                        if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)) {
                            isMetered = false;
                        } else if (caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) {
                            isMetered = true;
                        }
                    }
                } else {
                    @SuppressWarnings("deprecation")
                    NetworkInfo ni = cm.getActiveNetworkInfo();
                    if (ni != null && ni.isConnected()) {
                        isWifi = ni.getType() == ConnectivityManager.TYPE_WIFI
                                || ni.getType() == ConnectivityManager.TYPE_ETHERNET;
                        if (ni.getType() == ConnectivityManager.TYPE_MOBILE) {
                            isMetered = true;
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return new boolean[]{isWifi, isMetered};
    }

    /** True when Data Saver is enabled AND the phone is currently on a metered / cellular network. */
    public static boolean isMeteredDataSaverActive(Context context) {
        if (!isEnabled(context)) {
            return false;
        }
        boolean[] net = inspectActiveNetwork(context);
        return CellularDataSaverPolicy.isDataSaverActive(true, net[0], net[1]);
    }

    /** True when Android's system-wide Background Data Saver restricts background network access. */
    public static boolean isSystemBackgroundDataRestricted(Context context) {
        if (context == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.N) {
            return false;
        }
        try {
            ConnectivityManager cm = (ConnectivityManager) context.getApplicationContext()
                    .getSystemService(Context.CONNECTIVITY_SERVICE);
            return cm != null && cm.isActiveNetworkMetered()
                    && cm.getRestrictBackgroundStatus() == ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean shouldPrefetchTabs(Context context) {
        boolean[] net = inspectActiveNetwork(context);
        return CellularDataSaverPolicy.shouldPrefetchTabs(isEnabled(context), net[0], net[1]);
    }

    public static boolean shouldFetchUncachedCardAvatars(Context context) {
        boolean[] net = inspectActiveNetwork(context);
        return CellularDataSaverPolicy.shouldFetchUncachedCardAvatars(isEnabled(context), net[0], net[1]);
    }

    public static boolean shouldLoadStoryboard(Context context) {
        boolean[] net = inspectActiveNetwork(context);
        return CellularDataSaverPolicy.shouldLoadStoryboard(isEnabled(context), net[0], net[1]);
    }
}

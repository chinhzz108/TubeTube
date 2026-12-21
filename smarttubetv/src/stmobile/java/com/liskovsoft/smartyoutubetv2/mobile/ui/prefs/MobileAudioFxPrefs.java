package com.liskovsoft.smartyoutubetv2.mobile.ui.prefs;

import android.content.Context;
import android.content.SharedPreferences;

import com.liskovsoft.smartyoutubetv2.mobile.ui.playback.AudioFxPolicy;

/** Persists Stable Volume and 5-band Equalizer settings across sessions. */
public final class MobileAudioFxPrefs {
    private static final String PREFS = "mobile_audio_fx_prefs";
    private static final String KEY_STABLE_VOLUME = "stable_volume_enabled";
    private static final String KEY_EQ_ENABLED = "eq_enabled";
    private static final String KEY_EQ_PRESET = "eq_preset";
    private static final String KEY_EQ_BAND_PREFIX = "eq_band_mb_";

    private MobileAudioFxPrefs() {}

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static boolean isStableVolumeEnabled(Context ctx) {
        return ctx != null && prefs(ctx).getBoolean(KEY_STABLE_VOLUME, false);
    }

    public static void setStableVolumeEnabled(Context ctx, boolean enabled) {
        if (ctx != null) {
            prefs(ctx).edit().putBoolean(KEY_STABLE_VOLUME, enabled).apply();
        }
    }

    public static boolean isEqEnabled(Context ctx) {
        return ctx != null && prefs(ctx).getBoolean(KEY_EQ_ENABLED, false);
    }

    public static void setEqEnabled(Context ctx, boolean enabled) {
        if (ctx != null) {
            prefs(ctx).edit().putBoolean(KEY_EQ_ENABLED, enabled).apply();
        }
    }

    public static int getEqPreset(Context ctx) {
        if (ctx == null) return AudioFxPolicy.PRESET_FLAT;
        return AudioFxPolicy.clampPreset(prefs(ctx).getInt(KEY_EQ_PRESET, AudioFxPolicy.PRESET_FLAT));
    }

    public static void setEqPreset(Context ctx, int presetIndex) {
        if (ctx == null) return;
        int clamped = AudioFxPolicy.clampPreset(presetIndex);
        SharedPreferences.Editor ed = prefs(ctx).edit().putInt(KEY_EQ_PRESET, clamped);
        if (clamped != AudioFxPolicy.PRESET_CUSTOM) {
            int[] levels = AudioFxPolicy.presetLevelsMb(clamped);
            for (int i = 0; i < levels.length; i++) {
                ed.putInt(KEY_EQ_BAND_PREFIX + i, levels[i]);
            }
        }
        ed.apply();
    }

    public static int[] getBandLevelsMb(Context ctx) {
        int[] out = new int[AudioFxPolicy.BAND_COUNT];
        if (ctx == null) return out;
        SharedPreferences sp = prefs(ctx);
        int preset = getEqPreset(ctx);
        int[] defaults = AudioFxPolicy.presetLevelsMb(preset);
        for (int i = 0; i < AudioFxPolicy.BAND_COUNT; i++) {
            out[i] = sp.getInt(KEY_EQ_BAND_PREFIX + i, defaults[i]);
        }
        return out;
    }

    public static void setCustomBandLevelMb(Context ctx, int bandIdx, int levelMb) {
        if (ctx == null || bandIdx < 0 || bandIdx >= AudioFxPolicy.BAND_COUNT) return;
        prefs(ctx).edit()
                .putInt(KEY_EQ_PRESET, AudioFxPolicy.PRESET_CUSTOM)
                .putInt(KEY_EQ_BAND_PREFIX + bandIdx, levelMb)
                .apply();
    }

    public static String eqSummaryLabel(Context ctx) {
        if (ctx == null || !isEqEnabled(ctx)) {
            return isVietnamese(ctx) ? "Tắt" : "Off";
        }
        return AudioFxPolicy.presetName(getEqPreset(ctx), isVietnamese(ctx));
    }

    public static boolean isVietnamese(Context ctx) {
        if (ctx == null) return false;
        java.util.Locale loc = ctx.getResources().getConfiguration().locale;
        return loc != null && "vi".equalsIgnoreCase(loc.getLanguage());
    }
}

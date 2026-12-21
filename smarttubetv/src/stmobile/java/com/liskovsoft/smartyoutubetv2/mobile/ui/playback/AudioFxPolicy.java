package com.liskovsoft.smartyoutubetv2.mobile.ui.playback;

import java.util.Arrays;

/**
 * Pure, unit-tested DSP configuration policy for Stable Volume (loudness normalization / dynamic
 * range compression) and the 5-band Audio Equalizer.
 */
public final class AudioFxPolicy {
    public static final int BAND_COUNT = 5;
    public static final int PRESET_FLAT = 0;
    public static final int PRESET_BASS_BOOST = 1;
    public static final int PRESET_VOCAL = 2;
    public static final int PRESET_POP = 3;
    public static final int PRESET_ROCK = 4;
    public static final int PRESET_CLASSICAL = 5;
    public static final int PRESET_ELECTRONIC = 6;
    public static final int PRESET_CUSTOM = 7;

    public static final String[] BAND_LABELS = { "60 Hz", "230 Hz", "910 Hz", "3.6 kHz", "14 kHz" };

    /** Stable Volume DynamicsProcessing parameters (YouTube-style vocal normalization + ceiling). */
    public static final float STABLE_PRE_GAIN_DB = 3.5f;
    public static final float STABLE_MBC_THRESHOLD_DB = -20.0f;
    public static final float STABLE_MBC_RATIO = 3.2f;
    public static final float STABLE_MBC_KNEE_DB = 6.0f;
    public static final float STABLE_MBC_ATTACK_MS = 8.0f;
    public static final float STABLE_MBC_RELEASE_MS = 120.0f;
    public static final float STABLE_LIMITER_THRESHOLD_DB = -1.5f;
    /** API 21–27 LoudnessEnhancer fallback gain (millibels: +2.8 dB). */
    public static final int STABLE_LEGACY_GAIN_MB = 280;

    private static final int[][] PRESET_BANDS_MB = {
            {    0,    0,    0,    0,    0 }, // Flat
            {  450,  300,    0,  100,  150 }, // Bass Boost
            { -150,  150,  400,  350,  100 }, // Vocal / Podcast
            { -100,  250,  350,  200, -100 }, // Pop
            {  350,  200, -100,  250,  400 }, // Rock
            {  300,  150, -100,  200,  300 }, // Classical
            {  400,  250,    0,  200,  400 }, // Electronic
            {    0,    0,    0,    0,    0 }  // Custom placeholder
    };

    private static final String[] PRESET_NAMES_EN = {
            "Flat", "Bass Boost", "Vocal / Podcast", "Pop", "Rock", "Classical", "Electronic", "Custom"
    };

    private static final String[] PRESET_NAMES_VI = {
            "Mặc định", "Tăng Bass", "Giọng nói / Podcast", "Pop", "Rock", "Cổ điển", "EDM", "Tùy chỉnh"
    };

    private AudioFxPolicy() {}

    public static int presetCount() {
        return PRESET_BANDS_MB.length;
    }

    public static String presetName(int presetIndex, boolean vietnamese) {
        int idx = clampPreset(presetIndex);
        return vietnamese ? PRESET_NAMES_VI[idx] : PRESET_NAMES_EN[idx];
    }

    public static int[] presetLevelsMb(int presetIndex) {
        int idx = clampPreset(presetIndex);
        return Arrays.copyOf(PRESET_BANDS_MB[idx], BAND_COUNT);
    }

    public static int clampPreset(int presetIndex) {
        if (presetIndex < 0 || presetIndex >= PRESET_BANDS_MB.length) {
            return PRESET_FLAT;
        }
        return presetIndex;
    }

    /**
     * Maps our 5 canonical EQ band levels (in millibels) onto a device Equalizer with an arbitrary
     * number of hardware bands ({@code deviceBandCount}) and clamps to {@code [minMb, maxMb]}.
     */
    public static short[] mapToDeviceBands(int[] fiveBandsMb, int deviceBandCount, short minMb, short maxMb) {
        if (deviceBandCount <= 0) {
            return new short[0];
        }
        int[] src = (fiveBandsMb != null && fiveBandsMb.length == BAND_COUNT)
                ? fiveBandsMb
                : PRESET_BANDS_MB[PRESET_FLAT];
        short[] out = new short[deviceBandCount];
        if (deviceBandCount == 1) {
            out[0] = clampMb(src[2], minMb, maxMb);
            return out;
        }
        for (int i = 0; i < deviceBandCount; i++) {
            float pos = (i * (float) (BAND_COUNT - 1)) / (float) (deviceBandCount - 1);
            int lo = (int) Math.floor(pos);
            int hi = Math.min(BAND_COUNT - 1, lo + 1);
            float frac = pos - lo;
            int interpolated = Math.round(src[lo] + (src[hi] - src[lo]) * frac);
            out[i] = clampMb(interpolated, minMb, maxMb);
        }
        return out;
    }

    public static short clampMb(int valueMb, short minMb, short maxMb) {
        if (valueMb < minMb) return minMb;
        if (valueMb > maxMb) return maxMb;
        return (short) valueMb;
    }

    /** Formats millibels as e.g. "+3.5 dB", "0.0 dB", "-2.0 dB". */
    public static String formatDb(int millibels) {
        float db = millibels / 100f;
        if (Math.abs(db) < 0.05f) {
            return "0.0 dB";
        }
        return String.format(java.util.Locale.ROOT, "%+.1f dB", db);
    }
}

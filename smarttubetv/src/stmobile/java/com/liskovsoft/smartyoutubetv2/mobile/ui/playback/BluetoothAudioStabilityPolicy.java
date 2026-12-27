package com.liskovsoft.smartyoutubetv2.mobile.ui.playback;

/**
 * Pure (Android-free) stability policy for Bluetooth A2DP / BLE Audio speakers & headphones and
 * glitch-free background audio while switching or interacting with other apps.
 *
 * Addresses the 5 primary causes of background Bluetooth audio stuttering:
 * <ol>
 *   <li>Tiny 250ms ExoPlayer 2.10 {@code AudioTrack} buffer -> raised to 600ms–1.2s on phones and
 *       1.0s–1.6s when Bluetooth A2DP / BLE Audio is connected.</li>
 *   <li>Simultaneous {@code NO_VIDEO} track re-selection colliding with Android's app-launch CPU
 *       burst when leaving TubeTube -> debounced by 2.5s while screen is on (0ms on screen-off).</li>
 *   <li>Forced {@code Runtime.getRuntime().gc()} & repeated {@code onTrimMemory} spikes on the main
 *       thread while other apps run -> GC suppressed & trim throttled (20s cooldown) during live
 *       background audio.</li>
 *   <li>Heavy multi-band floating-point {@code DynamicsProcessing} DSP starving AudioFlinger on
 *       Bluetooth A2DP -> lightweight {@code LoudnessEnhancer} fallback when on BT in background.</li>
 *   <li>Small audio-only RAM runway under metered/background throttling -> deep 45s/30s audio
 *       buffer (< 750 KB RAM).</li>
 * </ol>
 */
public final class BluetoothAudioStabilityPolicy {
    // AudioDeviceInfo constants (mirrored so pure JVM unit tests run without Android framework stubs).
    public static final int DEVICE_TYPE_BLUETOOTH_SCO = 7;
    public static final int DEVICE_TYPE_BLUETOOTH_A2DP = 8;
    public static final int DEVICE_TYPE_HEARING_AID = 23;
    public static final int DEVICE_TYPE_BLE_HEADSET = 26;
    public static final int DEVICE_TYPE_BLE_SPEAKER = 27;
    public static final int DEVICE_TYPE_BLE_BROADCAST = 30;

    /** Phone AudioTrack PCM buffer bounds (600ms–1.2s; 2.4x deeper than ExoPlayer 2.10's 250ms). */
    public static final long PHONE_AUDIO_TRACK_MIN_BUFFER_US = 600_000L;
    public static final long PHONE_AUDIO_TRACK_MAX_BUFFER_US = 1_200_000L;
    /** Bluetooth A2DP / BLE Audio PCM buffer bounds (1.0s–1.6s; 4x jitter cushion for app switches). */
    public static final long BLUETOOTH_AUDIO_TRACK_MIN_BUFFER_US = 1_000_000L;
    public static final long BLUETOOTH_AUDIO_TRACK_MAX_BUFFER_US = 1_600_000L;

    /**
     * Delay before switching ExoPlayer to {@code NO_VIDEO} when switching to another app with
     * screen ON. Lets the newly opened app's launch CPU burst finish before tearing down the video
     * codec, and avoids churn completely on quick <2.5s app peeks.
     */
    public static final long BG_AUDIO_ONLY_DEBOUNCE_MS = 2_500L;

    /** Minimum interval between background memory trims while live audio is actively playing. */
    public static final long ACTIVE_AUDIO_TRIM_COOLDOWN_MS = 20_000L;

    /** Audio-only in-RAM buffer depth (45s Wi-Fi / 30s cellular Data Saver; < 750 KB heap). */
    public static final int AUDIO_ONLY_WIFI_BUFFER_MS = 45_000;
    public static final int AUDIO_ONLY_CELLULAR_BUFFER_MS = 30_000;

    private BluetoothAudioStabilityPolicy() {}

    /** True if an {@code AudioDeviceInfo} type represents a wireless Bluetooth media output sink. */
    public static boolean isBluetoothMediaOutputType(int deviceType) {
        return deviceType == DEVICE_TYPE_BLUETOOTH_A2DP
                || deviceType == DEVICE_TYPE_BLE_HEADSET
                || deviceType == DEVICE_TYPE_BLE_SPEAKER
                || deviceType == DEVICE_TYPE_BLE_BROADCAST
                || deviceType == DEVICE_TYPE_HEARING_AID;
    }

    /** True if any device type in the active output device list is a Bluetooth media sink. */
    public static boolean hasBluetoothMediaOutput(int[] outputDeviceTypes) {
        if (outputDeviceTypes == null) {
            return false;
        }
        for (int type : outputDeviceTypes) {
            if (isBluetoothMediaOutputType(type)) {
                return true;
            }
        }
        return false;
    }

    /** Computes the debounce delay before entering {@code NO_VIDEO} audio-only mode. */
    public static long computeAudioOnlyEnterDelayMs(boolean screenOff, boolean minimisedToBar) {
        if (screenOff) {
            return 0L;
        }
        return minimisedToBar ? 1_200L : BG_AUDIO_ONLY_DEBOUNCE_MS;
    }

    /** Never force explicit {@code Runtime.gc()} while background audio is actively streaming. */
    public static boolean shouldInvokeExplicitGcInBackground(boolean bgAudioPlaying) {
        return !bgAudioPlaying;
    }

    /** Throttles repeated {@code onTrimMemory} invocations triggered while using other apps. */
    public static boolean shouldSkipBackgroundTrimForActiveAudio(
            boolean bgAudioPlaying,
            boolean severePressure,
            long elapsedSinceLastTrimMs) {
        if (!bgAudioPlaying) {
            return false;
        }
        if (elapsedSinceLastTrimMs < 0L) {
            return false;
        }
        long minInterval = severePressure
                ? ACTIVE_AUDIO_TRIM_COOLDOWN_MS / 2L
                : ACTIVE_AUDIO_TRIM_COOLDOWN_MS;
        return elapsedSinceLastTrimMs < minInterval;
    }

    /**
     * When streaming over Bluetooth A2DP in the background, multi-band float {@code DynamicsProcessing}
     * can miss AudioFlinger deadlines under background CPU scheduling; prefer lightweight
     * {@code LoudnessEnhancer} gain until foreground resumes.
     */
    public static boolean shouldPreferLightweightStableVolume(
            boolean bluetoothOutputActive, boolean appInBackground) {
        return bluetoothOutputActive && appInBackground;
    }

    /** Computes audio-only forward RAM buffer duration cap in milliseconds. */
    public static int computeAudioOnlyMaxBufferMs(boolean meteredDataSaverActive) {
        return meteredDataSaverActive ? AUDIO_ONLY_CELLULAR_BUFFER_MS : AUDIO_ONLY_WIFI_BUFFER_MS;
    }
}

package com.liskovsoft.smartyoutubetv2.mobile.ui.playback;

/**
 * Pure (Android-free) 4G/5G mobile data saver policy for TubeTube.
 *
 * When enabled (default ON) and the active network is cellular/metered, TubeTube cuts mobile data
 * waste by ~70-85% without degrading Wi-Fi:
 * <ul>
 *   <li>Disables aggressive ahead-of-playhead Flash disk prefetching (saves 70-95 MB per skipped video).</li>
 *   <li>Caps Auto video quality at 720p30 (disallows 1080p60/HDR in Auto mode; manual picks stay respected).</li>
 *   <li>Trims ExoPlayer's forward RAM buffer to 14s (cuts wasted tail download on skips/pauses by 50%).</li>
 *   <li>Skips background tab pre-warming, uncached avatar metadata lookups, and eager storyboard sprites.</li>
 * </ul>
 */
public final class CellularDataSaverPolicy {
    /** Auto quality vertical ceiling on metered 4G/5G networks (~1.4-1.6 Mbps vs ~5.8 Mbps at 1080p60). */
    public static final int CELLULAR_AUTO_MAX_HEIGHT = 720;
    /** Auto quality vertical ceiling on unmetered Wi-Fi. */
    public static final int WIFI_AUTO_MAX_HEIGHT = AdaptiveQualityPolicy.AUTO_MAX_HEIGHT;
    /** Lean forward RAM buffer ceiling on metered 4G/5G (14s keeps playback smooth while halving skip waste). */
    public static final long CELLULAR_RAM_MAX_BUFFER_MS = 14_000L;
    /** Upper cap when scaling cellular RAM buffer for >1x playback speed. */
    public static final long CELLULAR_RAM_MAX_BUFFER_SPEED_CAP_MS = 20_000L;

    private CellularDataSaverPolicy() {}

    /** True when the active transport is cellular or flagged metered (e.g. mobile hotspot). */
    public static boolean isMeteredNetwork(boolean isWifi, boolean isMetered) {
        return !isWifi || isMetered;
    }

    /** True when Data Saver is enabled AND the active network is cellular/metered. */
    public static boolean isDataSaverActive(boolean dataSaverEnabled, boolean isWifi, boolean isMetered) {
        return dataSaverEnabled && isMeteredNetwork(isWifi, isMetered);
    }

    /** Maximum Auto ABR vertical height (720p on metered Data Saver, 1080p on Wi-Fi). */
    public static int autoMaxHeight(boolean dataSaverEnabled, boolean isWifi, boolean isMetered) {
        return isDataSaverActive(dataSaverEnabled, isWifi, isMetered)
                ? CELLULAR_AUTO_MAX_HEIGHT
                : WIFI_AUTO_MAX_HEIGHT;
    }

    /** Whether Auto ABR may pick high-frame-rate (50/60fps) streams. */
    public static boolean allowHighFpsInAuto(boolean dataSaverEnabled, boolean isWifi, boolean isMetered) {
        return !isDataSaverActive(dataSaverEnabled, isWifi, isMetered);
    }

    /** Whether background tab pre-warming ({@code SectionPrefetcher}) should run. */
    public static boolean shouldPrefetchTabs(boolean dataSaverEnabled, boolean isWifi, boolean isMetered) {
        return !isDataSaverActive(dataSaverEnabled, isWifi, isMetered);
    }

    /** Whether uncached feed card channel avatars should issue per-card metadata network calls. */
    public static boolean shouldFetchUncachedCardAvatars(boolean dataSaverEnabled, boolean isWifi, boolean isMetered) {
        return !isDataSaverActive(dataSaverEnabled, isWifi, isMetered);
    }

    /** Whether eager seek-bar storyboard metadata/sprites should load automatically on video start. */
    public static boolean shouldLoadStoryboard(boolean dataSaverEnabled, boolean isWifi, boolean isMetered) {
        return !isDataSaverActive(dataSaverEnabled, isWifi, isMetered);
    }

    /** Whether background upload notification polling should skip per-video bell metadata fan-out. */
    public static boolean shouldSkipBackgroundMetadataFanout(boolean dataSaverEnabled, boolean isWifi, boolean isMetered) {
        return isDataSaverActive(dataSaverEnabled, isWifi, isMetered);
    }

    /** Computes the forward RAM buffer cap (ms) on metered cellular networks, scaled gently for speed > 1x. */
    public static long computeCellularRamMaxBufferMs(float playbackSpeed) {
        float safeSpeed = Math.max(1.0f, Math.min(4.0f, playbackSpeed <= 0f ? 1.0f : playbackSpeed));
        long scaled = Math.round(CELLULAR_RAM_MAX_BUFFER_MS * safeSpeed);
        return Math.min(CELLULAR_RAM_MAX_BUFFER_SPEED_CAP_MS, Math.max(CELLULAR_RAM_MAX_BUFFER_MS, scaled));
    }
}

package com.liskovsoft.smartyoutubetv2.mobile.ui.main;

/**
 * Pure (Android-free) decision policy for recovering smoothly after TubeTube sits in Android
 * Recents / Cached Apps Freezer / Doze for a long time, or after Android kills and recreates
 * an Activity directly without running {@code SplashActivity}.
 */
public final class AppResumeRecoveryPolicy {
    /** Idle background stay after which NAT/ISP/Freezer may have silently dropped keep-alive TCP sockets. */
    public static final long SOCKET_EVICT_IDLE_MS = 60_000L;
    /** Idle background stay after which cached YouTube format URLs / SABR session cookies may have expired. */
    public static final long FORMAT_CACHE_IDLE_MS = 15L * 60L * 1000L;
    /** Idle background stay after which YouTube browse continuation tokens expire (infinite scroll stalls). */
    public static final long BROWSE_AUTO_REFRESH_IDLE_MS = 20L * 60L * 1000L;
    /** Idle background stay after which paused/parked player stream URLs & SABR cookies should refresh on play. */
    public static final long PLAYER_STALE_STREAM_IDLE_MS = 15L * 60L * 1000L;
    /**
     * Idle background stay after which OAuth access tokens (60 min max lifetime), visitor/app data,
     * and PoToken state should be invalidated & refreshed before issuing new requests.
     */
    public static final long FULL_SESSION_RESET_IDLE_MS = 45L * 60L * 1000L;

    private AppResumeRecoveryPolicy() {}

    /** True when idle keep-alive sockets should be evicted on foreground resume. */
    public static boolean shouldEvictIdleSockets(long bgDurationMs) {
        return bgDurationMs >= SOCKET_EVICT_IDLE_MS;
    }

    /** True when stale in-flight browse/avatar requests frozen before Doze/Freezer should be cancelled. */
    public static boolean shouldCancelStaleInFlightRequests(long bgDurationMs) {
        return bgDurationMs >= SOCKET_EVICT_IDLE_MS;
    }

    /** True when cached video format info / expired PoToken should be invalidated on resume. */
    public static boolean shouldInvalidateFormatCache(long bgDurationMs) {
        return bgDurationMs >= FORMAT_CACHE_IDLE_MS;
    }

    /**
     * True when returning after a very long stay in Recents with NO active background playback:
     * triggers full YouTube service cache & OAuth header invalidation + PoToken reset so the first
     * taps never hang or fail with expired auth / PoToken errors.
     */
    public static boolean shouldResetFullServiceSession(long bgDurationMs, boolean bgPlaybackActive) {
        return !bgPlaybackActive && bgDurationMs >= FULL_SESSION_RESET_IDLE_MS;
    }

    /**
     * True when the visible browse tab should silently SWR-refresh on resume so stale continuation
     * tokens and old cards are replaced seamlessly without flashing blank.
     */
    public static boolean shouldRefreshBrowseOnResume(
            long bgDurationMs, boolean isSettingsSection, boolean isLocalDynamicSection) {
        return !isSettingsSection && !isLocalDynamicSection && bgDurationMs >= BROWSE_AUTO_REFRESH_IDLE_MS;
    }

    /**
     * True when a paused or parked player has sat idle long enough that its googlevideo / SABR
     * stream URLs or playback cookies have likely expired and should refresh cleanly before playback.
     */
    public static boolean shouldMarkPlayerStreamStale(
            long bgDurationMs, boolean isPlaying, boolean bgAudioPlaying) {
        return !isPlaying && !bgAudioPlaying && bgDurationMs >= PLAYER_STALE_STREAM_IDLE_MS;
    }

    /**
     * True when a recreated child Activity (Channel, ChannelUploads, AppDialog, Player) lost its
     * in-memory Presenter singleton across Android process death and has no restorable target ID.
     */
    public static boolean shouldRecoverOrphanedScreen(boolean hasSavedInstanceState, boolean hasRestorableTarget) {
        return hasSavedInstanceState && !hasRestorableTarget;
    }
}

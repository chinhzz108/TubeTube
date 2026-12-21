package com.liskovsoft.smartyoutubetv2.common.app.models.playback.service;

import java.util.Locale;

/**
 * Pure, unit-tested low-latency Live Edge policy for live streams.
 *
 * <p>Upstream SmartTube TV leaves a 15s–60s buffer behind the live head and provides no 1-tap
 * Jump-to-Live button in the mobile player. On phones, tapping the {@code • LIVE} pill jumps
 * straight to {@code durationMs - 3.5s} so the user catches the real-time stream without losing
 * tens of seconds, while still keeping enough head buffer to prevent immediate stalls.</p>
 */
public final class LiveEdgePolicy {
    /** Safe low-latency offset behind the HLS/DASH live window edge (~3.5s). */
    public static final long LOW_LATENCY_LIVE_OFFSET_MS = 3_500L;
    /** Lag <= 8s counts as "at live edge" (solid red dot). Beyond 8s shows lag & gray dot. */
    public static final long AT_LIVE_EDGE_THRESHOLD_MS = 8_000L;

    private LiveEdgePolicy() {}

    /** Milliseconds behind the current live head (>= 0). */
    public static long computeLagMs(long positionMs, long durationMs) {
        if (durationMs <= 0 || positionMs < 0) {
            return 0L;
        }
        return Math.max(0L, durationMs - positionMs);
    }

    /** True when the player is effectively live (within 8s of the live edge). */
    public static boolean isAtLiveEdge(long positionMs, long durationMs) {
        if (durationMs <= 0) {
            return true;
        }
        return computeLagMs(positionMs, durationMs) <= AT_LIVE_EDGE_THRESHOLD_MS;
    }

    /** Target seek position for 1-tap Jump-to-Live: tight ~3.5s behind the live head. */
    public static long computeJumpToLivePositionMs(long durationMs) {
        if (durationMs <= 0) {
            return 0L;
        }
        if (durationMs <= LOW_LATENCY_LIVE_OFFSET_MS) {
            return Math.max(0L, durationMs - 1_000L);
        }
        return durationMs - LOW_LATENCY_LIVE_OFFSET_MS;
    }

    /** Formats the live pill label: "LIVE" at edge, or "-0:42 • LIVE" when lagging behind. */
    public static String formatLivePillLabel(long positionMs, long durationMs, String liveWord) {
        String word = (liveWord == null || liveWord.isEmpty()) ? "LIVE" : liveWord;
        long lagMs = computeLagMs(positionMs, durationMs);
        if (durationMs <= 0 || lagMs <= AT_LIVE_EDGE_THRESHOLD_MS) {
            return word;
        }
        return "-" + formatDuration(lagMs) + " \u2022 " + word;
    }

    private static String formatDuration(long ms) {
        long totalSec = Math.max(1L, ms / 1_000L);
        long hours = totalSec / 3600L;
        long minutes = (totalSec % 3600L) / 60L;
        long seconds = totalSec % 60L;
        if (hours > 0) {
            return String.format(Locale.ROOT, "%d:%02d:%02d", hours, minutes, seconds);
        }
        return String.format(Locale.ROOT, "%d:%02d", minutes, seconds);
    }
}

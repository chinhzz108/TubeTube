package com.liskovsoft.smartyoutubetv2.common.app.models.playback.service;

/**
 * Pure, unit-tested watch-progress persistence and smart resume policy modeled on best practices
 * across YouTube, NewPipe, LibreTube, Grayjay, and SmartTube.
 *
 * <p>Disabled by default ({@link #isEnhancedResumeEnabled()} == {@code false}) so Android TV
 * keeps exact upstream SmartTube semantics; enabled on phones by {@code MobileApplication}.</p>
 */
public final class WatchProgressPolicy {
    /** Videos shorter than 30 seconds (ultra-short clips/memes) do not resume mid-clip. */
    public static final long MIN_RESUME_VIDEO_DURATION_MS = 30_000L;
    /** Minimum watched time before recording a fresh start-of-video resume point. */
    public static final long MIN_SAVE_POSITION_MS = 5_000L;
    /** Completion margin bounds: last 4% of video (clamped 5s..15s) counts as completed. */
    public static final long COMPLETION_MARGIN_MIN_MS = 5_000L;
    public static final long COMPLETION_MARGIN_MAX_MS = 15_000L;
    public static final double COMPLETION_MARGIN_RATIO = 0.04;
    /** Subtle context rewind on cold reopen past 15s so dialogue doesn't resume mid-word. */
    public static final long COLD_RESUME_REWIND_THRESHOLD_MS = 15_000L;
    public static final long COLD_RESUME_REWIND_MS = 2_000L;
    /** Lightweight local checkpoint interval while playing (zero network traffic). */
    public static final long LOCAL_CHECKPOINT_INTERVAL_MS = 15_000L;
    /** YouTube server watch-history sync interval while playing (gentle on 4G/5G). */
    public static final long REMOTE_HISTORY_SYNC_INTERVAL_MS = 90_000L;
    /** Debounced local disk persist delay during continuous playback (flushed sync on pause/stop). */
    public static final long ENHANCED_PERSIST_DELAY_MS = 3_000L;
    /** Minimum cross-device YouTube percentWatched to honor when no local state exists. */
    public static final float MIN_REMOTE_PERCENT_TO_RESUME = 2.0f;
    /** Remote completion threshold (>= 96% watched on another device). */
    public static final float REMOTE_COMPLETED_PERCENT = 96.0f;
    /** Only allow remote completion to override an older local state after 10 minutes. */
    public static final long REMOTE_COMPLETION_OVERRIDE_AGE_MS = 10 * 60 * 1_000L;
    /** High-RAM phone LRU capacity (keeps weeks of resume timestamps across ~500 videos). */
    public static final int ENHANCED_HIGH_RAM_STATE_MAX_SIZE = 500;

    private static volatile boolean sEnhancedResumeEnabled = false;
    private static volatile boolean sIncognitoActive = false;

    public enum SaveAction {
        /** Do not modify existing saved state (invalid duration, Shorts, or pre-restore race). */
        IGNORE,
        /** Clear/reset existing saved state back to 0:00 (user explicitly rewound to start). */
        SAVE_RESET,
        /** Persist exact in-progress playback position. */
        SAVE_IN_PROGRESS,
        /** Mark video as completed (100%) so next open starts fresh at 0:00. */
        SAVE_COMPLETED
    }

    private WatchProgressPolicy() {}

    public static void setEnhancedResumeEnabled(boolean enabled) {
        sEnhancedResumeEnabled = enabled;
    }

    public static boolean isEnhancedResumeEnabled() {
        return sEnhancedResumeEnabled;
    }

    /** Phone 1-tap Incognito Mode flag (always false on TV). */
    public static void setIncognitoActive(boolean active) {
        sIncognitoActive = active;
    }

    public static boolean isIncognitoActive() {
        return sIncognitoActive;
    }

    /** Minimum watched threshold before saving an initial resume point for a video of {@code durationMs}. */
    public static long computeMinSavePositionMs(long durationMs) {
        if (durationMs <= 0) {
            return MIN_SAVE_POSITION_MS;
        }
        return Math.min(MIN_SAVE_POSITION_MS, Math.max(2_000L, durationMs / 20L));
    }

    /**
     * Near-end completion margin:
     * <ul>
     *   <li>30s–59s videos: 8% clamped to [3s, 5s]</li>
     *   <li>>= 60s videos: 4% clamped to [5s, 15s]</li>
     * </ul>
     */
    public static long computeCompletionMarginMs(long durationMs) {
        if (durationMs <= 0) {
            return 0L;
        }
        if (durationMs < 60_000L) {
            long raw = Math.round(durationMs * 0.08);
            return Math.max(3_000L, Math.min(5_000L, raw));
        }
        long raw = Math.round(durationMs * COMPLETION_MARGIN_RATIO);
        return Math.max(COMPLETION_MARGIN_MIN_MS, Math.min(COMPLETION_MARGIN_MAX_MS, raw));
    }

    /** True when {@code positionMs} sits within the outro/completion margin of {@code durationMs}. */
    public static boolean isNearEnd(long positionMs, long durationMs) {
        if (durationMs <= 0 || positionMs < 0) {
            return false;
        }
        return (durationMs - positionMs) <= computeCompletionMarginMs(durationMs);
    }

    /**
     * Classifies how a playback position snapshot should update local persistence.
     *
     * <p>Critically guards against the {@code onMetadata()} race: before {@code restorePosition()}
     * has executed for the current video, a near-zero player position never overwrites an existing
     * saved resume timestamp.</p>
     */
    public static SaveAction classifySave(long positionMs,
                                          long durationMs,
                                          boolean isLive,
                                          boolean isShorts,
                                          boolean positionRestored,
                                          boolean hasExistingState) {
        if (durationMs <= 0 || positionMs < 0 || isShorts) {
            return SaveAction.IGNORE;
        }
        if (isLive) {
            if (durationMs <= 30_000L) {
                return SaveAction.IGNORE;
            }
            return (durationMs - positionMs) <= 1_000L
                    ? SaveAction.SAVE_COMPLETED
                    : SaveAction.SAVE_IN_PROGRESS;
        }

        long minSaveMs = computeMinSavePositionMs(durationMs);
        // Pre-restore race guard: onMetadata() or early onPause() can fire while ExoPlayer is
        // still at 0:00 before restorePosition() seeks. Never clobber an existing resume point!
        if (!positionRestored && hasExistingState && positionMs < minSaveMs) {
            return SaveAction.IGNORE;
        }

        if (isNearEnd(positionMs, durationMs)) {
            return SaveAction.SAVE_COMPLETED;
        }

        if (durationMs < MIN_RESUME_VIDEO_DURATION_MS) {
            return SaveAction.IGNORE;
        }

        if (positionMs < minSaveMs) {
            return hasExistingState ? SaveAction.SAVE_RESET : SaveAction.IGNORE;
        }

        return SaveAction.SAVE_IN_PROGRESS;
    }

    /**
     * Decides whether a previously saved state should be cleared when opening a video.
     * Replaces upstream's 6-minute music-video wipe with the 30-second minimum duration rule
     * and the smart near-end completion margin.
     */
    public static boolean shouldResetOnOpen(long statePosMs,
                                            long stateDurationMs,
                                            boolean isShorts,
                                            boolean isLive,
                                            boolean rememberLive,
                                            boolean isFullLive,
                                            boolean isSameVideo,
                                            boolean rememberShortVideos) {
        if (isSameVideo) {
            return false;
        }
        if (isShorts) {
            return true;
        }
        if (isLive && !(rememberLive && isFullLive)) {
            return true;
        }
        if (stateDurationMs <= 0) {
            return false;
        }
        if (!rememberShortVideos && stateDurationMs < MIN_RESUME_VIDEO_DURATION_MS) {
            return true;
        }
        return isNearEnd(statePosMs, stateDurationMs);
    }

    /**
     * Resolves the exact millisecond timestamp to seek to on video load by reconciling local
     * {@link VideoStateService} state with YouTube's cross-device {@code startTimeSeconds} and
     * {@code percentWatched}.
     *
     * <p>Guarantees:
     * <ul>
     *   <li>Fresh local progress is never clobbered by stale lower YouTube server percentages
     *       after an app restart.</li>
     *   <li>Cross-device progress works even when {@code Video.durationMs == -1} by computing
     *       from ExoPlayer's real {@code playerDurationMs}.</li>
     *   <li>Cold reopens past 15s apply a subtle 2s context rewind; same-session reloads
     *       (rotation / network recovery) resume at the exact millisecond.</li>
     * </ul>
     * </p>
     */
    public static long resolveResumePositionMs(long localPosMs,
                                               long localDurationMs,
                                               long localSavedAtMs,
                                               int remoteStartTimeSeconds,
                                               float remotePercentWatched,
                                               long playerDurationMs,
                                               boolean isShorts,
                                               boolean isLive,
                                               boolean isSameSessionReload,
                                               long nowMs) {
        if (isShorts || isLive) {
            return 0L;
        }

        long effectiveDuration = playerDurationMs > 0 ? playerDurationMs : localDurationMs;
        if (effectiveDuration <= 0) {
            if (localPosMs > 0) {
                return applyColdRewind(localPosMs, isSameSessionReload);
            }
            if (remoteStartTimeSeconds > 0) {
                return applyColdRewind(remoteStartTimeSeconds * 1_000L, isSameSessionReload);
            }
            return 0L;
        }

        if (!isSameSessionReload && effectiveDuration < MIN_RESUME_VIDEO_DURATION_MS) {
            return 0L;
        }

        boolean localCompleted = localDurationMs > 0 && localPosMs > 0
                && isNearEnd(localPosMs, effectiveDuration);
        boolean localInProgress = localPosMs > 0 && localPosMs < effectiveDuration
                && (isSameSessionReload
                    ? (effectiveDuration - localPosMs) > 1_000L
                    : !isNearEnd(localPosMs, effectiveDuration));

        if (localInProgress) {
            // Respect cross-device completion ONLY when the local state is significantly older.
            boolean remoteCompletedOnAnotherDevice = !isSameSessionReload
                    && remotePercentWatched >= REMOTE_COMPLETED_PERCENT
                    && localSavedAtMs > 0
                    && nowMs > localSavedAtMs
                    && (nowMs - localSavedAtMs) >= REMOTE_COMPLETION_OVERRIDE_AGE_MS;
            if (remoteCompletedOnAnotherDevice) {
                return 0L;
            }
            long clamped = Math.min(localPosMs, Math.max(0L, effectiveDuration - 1_000L));
            return applyColdRewind(clamped, isSameSessionReload);
        }

        // If the user just finished the video locally, don't jump back to a stale remote midpoint.
        if (localCompleted && localSavedAtMs > 0
                && nowMs >= localSavedAtMs
                && (nowMs - localSavedAtMs) < REMOTE_COMPLETION_OVERRIDE_AGE_MS) {
            return 0L;
        }

        // Fallback to YouTube cross-device progress when no local in-progress state exists.
        if (remoteStartTimeSeconds > 0) {
            long remoteMs = remoteStartTimeSeconds * 1_000L;
            if (remoteMs < effectiveDuration && !isNearEnd(remoteMs, effectiveDuration)) {
                return applyColdRewind(remoteMs, isSameSessionReload);
            }
        }

        if (remotePercentWatched >= MIN_REMOTE_PERCENT_TO_RESUME
                && remotePercentWatched < REMOTE_COMPLETED_PERCENT) {
            long remoteMs = Math.round(effectiveDuration * (remotePercentWatched / 100.0));
            if (remoteMs >= computeMinSavePositionMs(effectiveDuration)
                    && !isNearEnd(remoteMs, effectiveDuration)) {
                return applyColdRewind(remoteMs, isSameSessionReload);
            }
        }

        return 0L;
    }

    /**
     * Resolves the red progress-bar percentage shown on video cards (Home, Channel, Search,
     * History, Up-Next), prioritizing accurate local watch progress over stale/zero feed values.
     */
    public static float resolveCardWatchedPercent(float videoPercentWatched,
                                                  long localPosMs,
                                                  long localDurationMs,
                                                  boolean isShorts) {
        if (isShorts) {
            return 0f;
        }
        if (localDurationMs > 0 && localPosMs > 0) {
            if (isNearEnd(localPosMs, localDurationMs)) {
                return 100f;
            }
            return Math.min(100f, (localPosMs * 100f) / localDurationMs);
        }
        if (localDurationMs > 0 && localPosMs == 0) {
            // Explicitly reset/unwatched locally
            return 0f;
        }
        return videoPercentWatched > 0f ? Math.min(100f, videoPercentWatched) : 0f;
    }

    /** True when the remote YouTube history sync should run during periodic playback checkpoints. */
    public static boolean shouldSyncRemoteHistory(long lastSyncMs, long nowMs) {
        return lastSyncMs <= 0 || (nowMs - lastSyncMs) >= REMOTE_HISTORY_SYNC_INTERVAL_MS;
    }

    private static long applyColdRewind(long targetMs, boolean isSameSessionReload) {
        if (!isSameSessionReload && targetMs >= COLD_RESUME_REWIND_THRESHOLD_MS) {
            return Math.max(0L, targetMs - COLD_RESUME_REWIND_MS);
        }
        return Math.max(0L, targetMs);
    }
}

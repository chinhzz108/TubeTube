package com.liskovsoft.smartyoutubetv2.mobile.ui.playback;

import androidx.annotation.Nullable;

/**
 * Pure JVM policy detecting silent {@code STATE_READY} playback freezes (where ExoPlayer reports
 * {@code playWhenReady == true && isPlaying() == true} yet the media position stops advancing due
 * to a stalled AudioTrack HAL, wedged MediaCodec output surface, or zero-sample SABR chunk).
 *
 * <p>Escalation is strictly bounded per video:
 * <ol>
 *   <li>After {@value #FREEZE_NUDGE_THRESHOLD_MS} ms with &lt; 150 ms of position progress, issue a
 *       lightweight {@link Action#NUDGE_SEEK} at the current position to flush the decoder/audio clock.</li>
 *   <li>If still frozen {@value #FREEZE_RESTART_THRESHOLD_MS} ms later, escalate to
 *       {@link Action#RESTART_ENGINE} (rebuilding ExoPlayer, codecs, and stream cleanly at the
 *       current position), capped at {@value #MAX_RECOVERIES_PER_VIDEO} restarts per video.</li>
 *   <li>Once playback advances cleanly by &ge; 2 s from the stalled position, reset recovery budget.</li>
 * </ol>
 */
public final class PlaybackProgressWatchdogPolicy {
    public static final long FREEZE_NUDGE_THRESHOLD_MS = 6_000L;
    public static final long FREEZE_RESTART_THRESHOLD_MS = 4_000L;
    public static final long MIN_PROGRESS_DELTA_MS = 150L;
    public static final long HEALTHY_ADVANCE_RESET_MS = 2_000L;
    public static final long NEAR_END_GUARD_MS = 1_000L;
    public static final int MAX_RECOVERIES_PER_VIDEO = 3;

    public enum Action {
        NONE,
        NUDGE_SEEK,
        RESTART_ENGINE
    }

    @Nullable
    private String mVideoId;
    private long mLastPositionMs = -1L;
    private long mFrozenSinceMs = -1L;
    private long mLastRecoveredPositionMs = -1L;
    private boolean mNudgeSent;
    private int mRecoveryCount;

    public void reset() {
        mVideoId = null;
        mLastPositionMs = -1L;
        mFrozenSinceMs = -1L;
        mLastRecoveredPositionMs = -1L;
        mNudgeSent = false;
        mRecoveryCount = 0;
    }

    public void onVideoChanged(@Nullable String videoId) {
        if (mVideoId == null ? videoId == null : mVideoId.equals(videoId)) {
            return;
        }
        reset();
        mVideoId = videoId;
    }

    public int getRecoveryCount() {
        return mRecoveryCount;
    }

    public Action evaluate(
            long nowMs,
            @Nullable String videoId,
            boolean engineInitialized,
            boolean playWhenReady,
            boolean isPlaying,
            boolean userSeeking,
            boolean backgroundAudioOnly,
            boolean isLive,
            long positionMs,
            long durationMs) {
        if (mVideoId == null ? videoId != null : !mVideoId.equals(videoId)) {
            reset();
            mVideoId = videoId;
        }

        if (!engineInitialized || !playWhenReady || !isPlaying
                || userSeeking || backgroundAudioOnly || positionMs < 0L) {
            clearTransientFreeze();
            return Action.NONE;
        }

        if (!isLive && durationMs > NEAR_END_GUARD_MS && positionMs >= durationMs - NEAR_END_GUARD_MS) {
            clearTransientFreeze();
            return Action.NONE;
        }

        if (mLastPositionMs < 0L || Math.abs(positionMs - mLastPositionMs) >= MIN_PROGRESS_DELTA_MS) {
            mLastPositionMs = positionMs;
            mFrozenSinceMs = nowMs;
            mNudgeSent = false;
            if (mRecoveryCount > 0 && mLastRecoveredPositionMs >= 0L
                    && Math.abs(positionMs - mLastRecoveredPositionMs) >= HEALTHY_ADVANCE_RESET_MS) {
                mRecoveryCount = 0;
                mLastRecoveredPositionMs = -1L;
            }
            return Action.NONE;
        }

        if (mRecoveryCount >= MAX_RECOVERIES_PER_VIDEO) {
            return Action.NONE;
        }

        if (mFrozenSinceMs < 0L) {
            mFrozenSinceMs = nowMs;
            return Action.NONE;
        }

        long frozenMs = nowMs - mFrozenSinceMs;
        if (!mNudgeSent && frozenMs >= FREEZE_NUDGE_THRESHOLD_MS) {
            mNudgeSent = true;
            mFrozenSinceMs = nowMs;
            return Action.NUDGE_SEEK;
        }
        if (mNudgeSent && frozenMs >= FREEZE_RESTART_THRESHOLD_MS) {
            mNudgeSent = false;
            mFrozenSinceMs = nowMs;
            mRecoveryCount++;
            mLastRecoveredPositionMs = positionMs;
            return Action.RESTART_ENGINE;
        }
        return Action.NONE;
    }

    private void clearTransientFreeze() {
        mLastPositionMs = -1L;
        mFrozenSinceMs = -1L;
        mNudgeSent = false;
    }
}

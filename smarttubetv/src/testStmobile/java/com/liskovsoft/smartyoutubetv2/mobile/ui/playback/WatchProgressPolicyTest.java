package com.liskovsoft.smartyoutubetv2.mobile.ui.playback;

import com.liskovsoft.smartyoutubetv2.common.app.models.playback.service.WatchProgressPolicy;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.service.WatchProgressPolicy.SaveAction;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class WatchProgressPolicyTest {

    @Test
    public void completionMarginScalesSmoothlyByDuration() {
        // 40s clip -> 8% = 3.2s
        assertEquals(3_200L, WatchProgressPolicy.computeCompletionMarginMs(40_000L));
        // 1 min -> 4% = 2.4s clamped to 5s
        assertEquals(5_000L, WatchProgressPolicy.computeCompletionMarginMs(60_000L));
        // 5 min -> 4% = 12s
        assertEquals(12_000L, WatchProgressPolicy.computeCompletionMarginMs(5 * 60_000L));
        // 20 min -> 4% = 48s clamped to 15s
        assertEquals(15_000L, WatchProgressPolicy.computeCompletionMarginMs(20 * 60_000L));
        // 2 hours -> clamped to 15s
        assertEquals(15_000L, WatchProgressPolicy.computeCompletionMarginMs(120 * 60_000L));
    }

    @Test
    public void classifySaveGuardsAgainstPreRestoreMetadataZeroOverwrite() {
        // onMetadata() fires while player is still at 0:00 before restorePosition() has run
        SaveAction action = WatchProgressPolicy.classifySave(
                0L, 15 * 60_000L, false, false, false, true);
        assertEquals(SaveAction.IGNORE, action);

        // Once restorePosition() has already run, an explicit rewind to 0:00 resets cleanly
        SaveAction reset = WatchProgressPolicy.classifySave(
                1_000L, 15 * 60_000L, false, false, true, true);
        assertEquals(SaveAction.SAVE_RESET, reset);
    }

    @Test
    public void classifySaveHandlesShortAccidentalTapsInProgressAndNearEnd() {
        // 2s accidental tap on unwatched 10m video -> ignored
        assertEquals(SaveAction.IGNORE, WatchProgressPolicy.classifySave(
                2_000L, 10 * 60_000L, false, false, true, false));

        // 2m30s inside a 4m video (previously wiped by 6-minute TV threshold!) -> saved!
        assertEquals(SaveAction.SAVE_IN_PROGRESS, WatchProgressPolicy.classifySave(
                150_000L, 4 * 60_000L, false, false, true, false));

        // 19:50 / 20:00 (10s remaining <= 15s margin) -> marked completed
        assertEquals(SaveAction.SAVE_COMPLETED, WatchProgressPolicy.classifySave(
                19 * 60_000L + 50_000L, 20 * 60_000L, false, false, true, true));

        // Ultra-short 20s clip: ignored mid-clip, completed at end
        assertEquals(SaveAction.IGNORE, WatchProgressPolicy.classifySave(
                10_000L, 20_000L, false, false, true, false));
        assertEquals(SaveAction.SAVE_COMPLETED, WatchProgressPolicy.classifySave(
                18_000L, 20_000L, false, false, true, false));

        // Shorts & unknown duration -> always ignored
        assertEquals(SaveAction.IGNORE, WatchProgressPolicy.classifySave(
                15_000L, 45_000L, false, true, true, false));
        assertEquals(SaveAction.IGNORE, WatchProgressPolicy.classifySave(
                15_000L, 0L, false, false, true, false));
    }

    @Test
    public void shouldResetOnOpenKeepsVideosUnderSixMinutesAndResetsCompleted() {
        // 3-minute video paused at 1:20 must NOT be reset!
        assertFalse(WatchProgressPolicy.shouldResetOnOpen(
                80_000L, 180_000L, false, false, true, false, false, false));

        // 20-minute video stopped at 19:50 (inside 15s completion margin) MUST reset to 0:00
        assertTrue(WatchProgressPolicy.shouldResetOnOpen(
                19 * 60_000L + 50_000L, 20 * 60_000L, false, false, true, false, false, true));

        // Same-video engine reload / rotation never resets
        assertFalse(WatchProgressPolicy.shouldResetOnOpen(
                19 * 60_000L + 50_000L, 20 * 60_000L, false, false, true, false, true, true));

        // Shorts always reset
        assertTrue(WatchProgressPolicy.shouldResetOnOpen(
                20_000L, 45_000L, true, false, true, false, false, true));
    }

    @Test
    public void resolveResumeAppliesContextRewindOnColdReopenAndExactOnReload() {
        long now = 1_700_000_000_000L;
        long duration = 10 * 60_000L;
        long saved = 4 * 60_000L + 12_000L; // 4:12

        // Cold reopen past 15s -> 4:10 (-2s natural dialogue context)
        assertEquals(saved - 2_000L, WatchProgressPolicy.resolveResumePositionMs(
                saved, duration, now - 60_000L, 0, -1f, duration, false, false, false, now));

        // Cold reopen before 15s (e.g. 0:10) -> exact 0:10
        assertEquals(10_000L, WatchProgressPolicy.resolveResumePositionMs(
                10_000L, duration, now - 60_000L, 0, -1f, duration, false, false, false, now));

        // Same-session reload / rotation -> exact millisecond, 0 rewind
        assertEquals(saved, WatchProgressPolicy.resolveResumePositionMs(
                saved, duration, now - 5_000L, 0, -1f, duration, false, false, true, now));
    }

    @Test
    public void resolveResumeProtectsLocalProgressFromStaleServerPercentAfterRestart() {
        long now = 1_700_000_000_000L;
        long duration = 20 * 60_000L;
        long localPos = 14 * 60_000L; // 70% watched locally

        // YouTube server feed still shows stale 15% (3:00): local 14:00 MUST win!
        assertEquals(localPos - 2_000L, WatchProgressPolicy.resolveResumePositionMs(
                localPos, duration, now - 30 * 60_000L, 0, 15f, duration, false, false, false, now));

        // Server says >= 96% completed AND local state is > 10m old -> respect remote completion (0:00)
        assertEquals(0L, WatchProgressPolicy.resolveResumePositionMs(
                localPos, duration, now - 15 * 60_000L, 0, 98f, duration, false, false, false, now));

        // Server says >= 96% completed BUT local state was saved 2m ago -> local still wins
        assertEquals(localPos - 2_000L, WatchProgressPolicy.resolveResumePositionMs(
                localPos, duration, now - 2 * 60_000L, 0, 98f, duration, false, false, false, now));
    }

    @Test
    public void resolveResumeFallsBackToCrossDeviceRemoteProgressUsingRealPlayerDuration() {
        long now = 1_700_000_000_000L;
        long playerDuration = 20 * 60_000L; // 1,200,000 ms

        // No local state, remote percentWatched = 5% (60s) -> resumes at 58s (previously ignored <= 10%!)
        assertEquals(58_000L, WatchProgressPolicy.resolveResumePositionMs(
                0L, 0L, 0L, 0, 5f, playerDuration, false, false, false, now));

        // No local state, remote startTimeSeconds = 180s -> resumes at 178s
        assertEquals(178_000L, WatchProgressPolicy.resolveResumePositionMs(
                0L, 0L, 0L, 180, 0f, playerDuration, false, false, false, now));

        // Recently completed locally -> does NOT jump back to stale remote 50%
        assertEquals(0L, WatchProgressPolicy.resolveResumePositionMs(
                playerDuration, playerDuration, now - 60_000L, 0, 50f, playerDuration, false, false, false, now));
    }

    @Test
    public void resolveCardWatchedPercentPrioritizesAccurateLocalProgress() {
        // Local 45% overrides cached 0% (RustFeedCache) and stale server 10%
        assertEquals(45f, WatchProgressPolicy.resolveCardWatchedPercent(
                0f, 45_000L, 100_000L, false), 0.1f);
        assertEquals(45f, WatchProgressPolicy.resolveCardWatchedPercent(
                10f, 45_000L, 100_000L, false), 0.1f);

        // Near-end local state shows 100% bar
        assertEquals(100f, WatchProgressPolicy.resolveCardWatchedPercent(
                10f, 96_000L, 100_000L, false), 0.1f);

        // Unwatched locally falls back to server progress
        assertEquals(30f, WatchProgressPolicy.resolveCardWatchedPercent(
                30f, -1L, -1L, false), 0.1f);

        // Shorts never show watched bar
        assertEquals(0f, WatchProgressPolicy.resolveCardWatchedPercent(
                50f, 20_000L, 40_000L, true), 0.01f);
    }

    @Test
    public void remoteHistorySyncThrottlesToNinetySeconds() {
        long t0 = 1_000_000L;
        assertTrue(WatchProgressPolicy.shouldSyncRemoteHistory(0L, t0));
        assertFalse(WatchProgressPolicy.shouldSyncRemoteHistory(t0, t0 + 30_000L));
        assertFalse(WatchProgressPolicy.shouldSyncRemoteHistory(t0, t0 + 89_999L));
        assertTrue(WatchProgressPolicy.shouldSyncRemoteHistory(t0, t0 + 90_000L));
    }
}

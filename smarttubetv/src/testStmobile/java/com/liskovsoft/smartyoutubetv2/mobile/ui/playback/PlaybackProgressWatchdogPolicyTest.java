package com.liskovsoft.smartyoutubetv2.mobile.ui.playback;

import static org.junit.Assert.assertEquals;

import com.liskovsoft.smartyoutubetv2.mobile.ui.playback.PlaybackProgressWatchdogPolicy.Action;

import org.junit.Test;

/**
 * Pure JVM tests for {@link PlaybackProgressWatchdogPolicy}, ensuring silent {@code STATE_READY}
 * freezes escalate cleanly from a lightweight self-nudge seek to a bounded engine restart without
 * false positives during pauses, seeks, background audio, or normal playback.
 */
public class PlaybackProgressWatchdogPolicyTest {

    @Test
    public void normalAdvancingPlaybackNeverTriggersRecovery() {
        PlaybackProgressWatchdogPolicy watchdog = new PlaybackProgressWatchdogPolicy();
        long t = 1_000L;
        for (int i = 0; i < 30; i++) {
            Action a = watchdog.evaluate(
                    t + i * 1_000L, "vid1", true, true, true, false, false, false,
                    10_000L + i * 1_000L, 120_000L);
            assertEquals(Action.NONE, a);
        }
        assertEquals(0, watchdog.getRecoveryCount());
    }

    @Test
    public void frozenStateReadyEscalatesFromNudgeToBoundedRestartAndResetsOnProgress() {
        PlaybackProgressWatchdogPolicy watchdog = new PlaybackProgressWatchdogPolicy();
        // Baseline sample at t=1_000ms, pos=45_000ms
        assertEquals(Action.NONE, watchdog.evaluate(1_000L, "vid1", true, true, true, false, false, false, 45_000L, 300_000L));
        // Still frozen at 5s (< 6s threshold) -> NONE
        assertEquals(Action.NONE, watchdog.evaluate(6_000L, "vid1", true, true, true, false, false, false, 45_000L, 300_000L));
        // Frozen 6s -> NUDGE_SEEK
        assertEquals(Action.NUDGE_SEEK, watchdog.evaluate(7_000L, "vid1", true, true, true, false, false, false, 45_000L, 300_000L));
        // Still frozen 3s after nudge (< 4s) -> NONE
        assertEquals(Action.NONE, watchdog.evaluate(10_000L, "vid1", true, true, true, false, false, false, 45_000L, 300_000L));
        // Still frozen 4s after nudge -> RESTART_ENGINE (recovery #1)
        assertEquals(Action.RESTART_ENGINE, watchdog.evaluate(11_000L, "vid1", true, true, true, false, false, false, 45_000L, 300_000L));
        assertEquals(1, watchdog.getRecoveryCount());

        // Playback resumes and advances >= 2s past 45_000ms -> resets recovery budget to 0!
        assertEquals(Action.NONE, watchdog.evaluate(13_000L, "vid1", true, true, true, false, false, false, 47_500L, 300_000L));
        assertEquals(0, watchdog.getRecoveryCount());
    }

    @Test
    public void respectsMaxRecoveriesPerVideoAndResetsOnNewVideo() {
        PlaybackProgressWatchdogPolicy watchdog = new PlaybackProgressWatchdogPolicy();
        long t = 0L;
        watchdog.evaluate(t, "vidA", true, true, true, false, false, false, 30_000L, 180_000L);

        for (int attempt = 1; attempt <= PlaybackProgressWatchdogPolicy.MAX_RECOVERIES_PER_VIDEO; attempt++) {
            t += PlaybackProgressWatchdogPolicy.FREEZE_NUDGE_THRESHOLD_MS;
            assertEquals(Action.NUDGE_SEEK, watchdog.evaluate(t, "vidA", true, true, true, false, false, false, 30_000L, 180_000L));
            t += PlaybackProgressWatchdogPolicy.FREEZE_RESTART_THRESHOLD_MS;
            assertEquals(Action.RESTART_ENGINE, watchdog.evaluate(t, "vidA", true, true, true, false, false, false, 30_000L, 180_000L));
            assertEquals(attempt, watchdog.getRecoveryCount());
        }

        // Further stalls on same stuck video stay silent (no endless restart loop)
        t += 20_000L;
        assertEquals(Action.NONE, watchdog.evaluate(t, "vidA", true, true, true, false, false, false, 30_000L, 180_000L));

        // Switching to a new video resets recovery budget cleanly
        t += 1_000L;
        assertEquals(Action.NONE, watchdog.evaluate(t, "vidB", true, true, true, false, false, false, 5_000L, 180_000L));
        assertEquals(0, watchdog.getRecoveryCount());
        t += PlaybackProgressWatchdogPolicy.FREEZE_NUDGE_THRESHOLD_MS;
        assertEquals(Action.NUDGE_SEEK, watchdog.evaluate(t, "vidB", true, true, true, false, false, false, 5_000L, 180_000L));
    }

    @Test
    public void ignoresPausedSeekingBackgroundAndNearEndStates() {
        PlaybackProgressWatchdogPolicy watchdog = new PlaybackProgressWatchdogPolicy();
        // Paused
        watchdog.evaluate(0L, "vid1", true, false, false, false, false, false, 20_000L, 120_000L);
        assertEquals(Action.NONE, watchdog.evaluate(15_000L, "vid1", true, false, false, false, false, false, 20_000L, 120_000L));

        // User dragging seekbar
        watchdog.evaluate(20_000L, "vid1", true, true, true, true, false, false, 20_000L, 120_000L);
        assertEquals(Action.NONE, watchdog.evaluate(35_000L, "vid1", true, true, true, true, false, false, 20_000L, 120_000L));

        // Background audio-only mode
        watchdog.evaluate(40_000L, "vid1", true, true, true, false, true, false, 20_000L, 120_000L);
        assertEquals(Action.NONE, watchdog.evaluate(55_000L, "vid1", true, true, true, false, true, false, 20_000L, 120_000L));

        // Near EOF on VOD (within 1s of duration)
        watchdog.evaluate(60_000L, "vid1", true, true, true, false, false, false, 119_500L, 120_000L);
        assertEquals(Action.NONE, watchdog.evaluate(75_000L, "vid1", true, true, true, false, false, false, 119_500L, 120_000L));
    }
}

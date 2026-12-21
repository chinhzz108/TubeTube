package com.liskovsoft.smartyoutubetv2.mobile.ui.main;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * Regression tests for long-multitasking & process-death recovery policies in
 * {@link MobileApplication} and {@link AppResumeRecoveryPolicy}.
 */
public class MobileApplicationResumePolicyTest {

    @Test
    public void evictsStaleIdleSocketsOnlyAfterMeaningfulBackgroundStay() {
        assertFalse(MobileApplication.shouldEvictIdleSocketsOnResume(0L));
        assertFalse(MobileApplication.shouldEvictIdleSocketsOnResume(30_000L));
        assertFalse(MobileApplication.shouldEvictIdleSocketsOnResume(
                MobileApplication.LONG_BACKGROUND_SOCKET_EVICT_MS - 1L));
        assertTrue(MobileApplication.shouldEvictIdleSocketsOnResume(
                MobileApplication.LONG_BACKGROUND_SOCKET_EVICT_MS));
        assertTrue(MobileApplication.shouldEvictIdleSocketsOnResume(15L * 60L * 1000L));
        assertTrue(AppResumeRecoveryPolicy.shouldCancelStaleInFlightRequests(
                AppResumeRecoveryPolicy.SOCKET_EVICT_IDLE_MS));
        assertFalse(AppResumeRecoveryPolicy.shouldCancelStaleInFlightRequests(10_000L));
    }

    @Test
    public void invalidatesStaleFormatCacheAfterLongMultitaskIdle() {
        assertFalse(MobileApplication.shouldInvalidateFormatCacheOnResume(5L * 60L * 1000L));
        assertFalse(MobileApplication.shouldInvalidateFormatCacheOnResume(
                MobileApplication.STALE_FORMAT_CACHE_IDLE_MS - 1L));
        assertTrue(MobileApplication.shouldInvalidateFormatCacheOnResume(
                MobileApplication.STALE_FORMAT_CACHE_IDLE_MS));
        assertTrue(MobileApplication.shouldInvalidateFormatCacheOnResume(3L * 60L * 60L * 1000L));
    }

    @Test
    public void fullSessionResetRespectsActiveBackgroundPlayback() {
        long oneHour = 60L * 60L * 1000L;
        assertFalse(AppResumeRecoveryPolicy.shouldResetFullServiceSession(
                AppResumeRecoveryPolicy.FULL_SESSION_RESET_IDLE_MS - 1L, false));
        assertTrue(AppResumeRecoveryPolicy.shouldResetFullServiceSession(
                AppResumeRecoveryPolicy.FULL_SESSION_RESET_IDLE_MS, false));
        assertTrue(AppResumeRecoveryPolicy.shouldResetFullServiceSession(oneHour, false));
        // Never disrupt active background MP3 playback!
        assertFalse(AppResumeRecoveryPolicy.shouldResetFullServiceSession(oneHour, true));
    }

    @Test
    public void browseRefreshAndStalePlayerStreamRecoveryGateProperly() {
        long thirtyMin = 30L * 60L * 1000L;
        assertFalse(AppResumeRecoveryPolicy.shouldRefreshBrowseOnResume(10L * 60L * 1000L, false, false));
        assertTrue(AppResumeRecoveryPolicy.shouldRefreshBrowseOnResume(thirtyMin, false, false));
        assertFalse(AppResumeRecoveryPolicy.shouldRefreshBrowseOnResume(thirtyMin, true, false));
        assertFalse(AppResumeRecoveryPolicy.shouldRefreshBrowseOnResume(thirtyMin, false, true));

        assertFalse(AppResumeRecoveryPolicy.shouldMarkPlayerStreamStale(5L * 60L * 1000L, false, false));
        assertTrue(AppResumeRecoveryPolicy.shouldMarkPlayerStreamStale(thirtyMin, false, false));
        assertFalse(AppResumeRecoveryPolicy.shouldMarkPlayerStreamStale(thirtyMin, true, false));
        assertFalse(AppResumeRecoveryPolicy.shouldMarkPlayerStreamStale(thirtyMin, false, true));
    }

    @Test
    public void orphanedChildScreensRecoverOnlyAfterProcessDeathWithoutTarget() {
        assertFalse(AppResumeRecoveryPolicy.shouldRecoverOrphanedScreen(false, false));
        assertFalse(AppResumeRecoveryPolicy.shouldRecoverOrphanedScreen(false, true));
        assertFalse(AppResumeRecoveryPolicy.shouldRecoverOrphanedScreen(true, true));
        assertTrue(AppResumeRecoveryPolicy.shouldRecoverOrphanedScreen(true, false));
    }
}

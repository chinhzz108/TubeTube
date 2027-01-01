package com.liskovsoft.smartyoutubetv2.mobile.ui.channel;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** Pure JVM invariants for TubeTube's fast channel opening & caching policy. */
public class ChannelFastLoadPolicyTest {

    @Test
    public void cacheTtlAndHeaderCompletenessWorkCleanly() {
        long now = 1_000_000L;
        assertTrue(ChannelFastLoadPolicy.isL1Fresh(now - 60_000L, now));
        assertFalse(ChannelFastLoadPolicy.isL1Fresh(now - ChannelFastLoadPolicy.L1_TTL_MS - 1L, now));
        assertFalse(ChannelFastLoadPolicy.isL1Fresh(0L, now));

        assertTrue(ChannelFastLoadPolicy.isL2Usable(10 * 60_000L));
        assertFalse(ChannelFastLoadPolicy.isL2Usable(ChannelFastLoadPolicy.L2_SWR_MAX_AGE_MS + 1L));
        assertFalse(ChannelFastLoadPolicy.isL2Usable(-1L));

        assertTrue(ChannelFastLoadPolicy.isHeaderFresh(now - 5 * 60_000L, now));
        assertFalse(ChannelFastLoadPolicy.isHeaderFresh(now - ChannelFastLoadPolicy.HEADER_TTL_MS - 1L, now));

        assertTrue(ChannelFastLoadPolicy.hasCompleteHeader(true, true, true));
        assertFalse(ChannelFastLoadPolicy.hasCompleteHeader(true, false, true));
        assertFalse(ChannelFastLoadPolicy.hasCompleteHeader(true, true, false));
        assertFalse(ChannelFastLoadPolicy.hasCompleteHeader(false, true, true));
    }

    @Test
    public void sortOptionsAreDeferredStrictlyUntilVideosTabIsSelected() {
        assertFalse(ChannelFastLoadPolicy.shouldFetchSortOptionsNow(ChannelTabsPolicy.TAB_HOME, false, true));
        assertFalse(ChannelFastLoadPolicy.shouldFetchSortOptionsNow(ChannelTabsPolicy.TAB_SHORTS, false, true));
        assertFalse(ChannelFastLoadPolicy.shouldFetchSortOptionsNow(ChannelTabsPolicy.TAB_PLAYLISTS, false, true));
        assertTrue(ChannelFastLoadPolicy.shouldFetchSortOptionsNow(ChannelTabsPolicy.TAB_VIDEOS, false, true));
        assertFalse(ChannelFastLoadPolicy.shouldFetchSortOptionsNow(ChannelTabsPolicy.TAB_VIDEOS, true, true));
        assertFalse(ChannelFastLoadPolicy.shouldFetchSortOptionsNow(ChannelTabsPolicy.TAB_VIDEOS, false, false));
    }

    @Test
    public void lazyTabFetchUnblocksPostsImmediatelyAndOtherTabsAfterFirstBatch() {
        // Community Posts never come from getChannelObserve -> fetch immediately at T=0ms!
        assertTrue(ChannelFastLoadPolicy.canStartLazyTabFetch(
                ChannelTabsPolicy.TAB_POSTS, false, false, false, false, false));

        // Videos / Live / Playlists wait until batch #1 lands (NOT the full trailing while-loop!).
        assertFalse(ChannelFastLoadPolicy.canStartLazyTabFetch(
                ChannelTabsPolicy.TAB_VIDEOS, false, false, false, false, false));
        assertTrue(ChannelFastLoadPolicy.canStartLazyTabFetch(
                ChannelTabsPolicy.TAB_VIDEOS, false, true, false, false, false));
        assertTrue(ChannelFastLoadPolicy.canStartLazyTabFetch(
                ChannelTabsPolicy.TAB_PLAYLISTS, true, false, false, false, false));

        // Already populated, fetched, loading, or Home/Search tabs never re-fetch.
        assertFalse(ChannelFastLoadPolicy.canStartLazyTabFetch(
                ChannelTabsPolicy.TAB_VIDEOS, true, true, true, false, false));
        assertFalse(ChannelFastLoadPolicy.canStartLazyTabFetch(
                ChannelTabsPolicy.TAB_VIDEOS, true, true, false, true, false));
        assertFalse(ChannelFastLoadPolicy.canStartLazyTabFetch(
                ChannelTabsPolicy.TAB_VIDEOS, true, true, false, false, true));
        assertFalse(ChannelFastLoadPolicy.canStartLazyTabFetch(
                ChannelTabsPolicy.TAB_HOME, true, true, false, false, false));
    }

    @Test
    public void ttfcKeyIsAccountIsolatedAndFilesystemSafe() {
        assertEquals("chan_acct_1a2b_UC_abc-123",
                ChannelFastLoadPolicy.ttfcKey("acct_1a2b", "UC_abc-123"));
        assertEquals("chan_guest_UC_x_y",
                ChannelFastLoadPolicy.ttfcKey(null, "UC/x:y"));
    }
}

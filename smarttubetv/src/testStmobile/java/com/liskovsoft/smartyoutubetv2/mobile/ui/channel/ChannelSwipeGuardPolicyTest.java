package com.liskovsoft.smartyoutubetv2.mobile.ui.channel;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * Unit tests for {@link ChannelSwipeGuardPolicy} verifying that scrolling horizontal shelves on
 * Channel Home never accidentally swipes ViewPager2 over to the Videos tab, diagonal vertical
 * scrolling stays locked vertically, and intentional flat horizontal swipes outside shelves work.
 */
public class ChannelSwipeGuardPolicyTest {
    private static final float SLOP = 24f;

    @Test
    public void horizontalDragOnChannelHomeShelfLocksShelfAndNeverLeaksToVideosTab() {
        // Below slop -> undecided (keep parent disallowed until direction resolves)
        assertEquals(ChannelSwipeGuardPolicy.ACTION_UNDECIDED,
                ChannelSwipeGuardPolicy.classifyShelfDrag(10f, 8f, SLOP, true));
        // Horizontal or slightly diagonal horizontal drag on shelf -> LOCK_SHELF
        assertEquals(ChannelSwipeGuardPolicy.ACTION_LOCK_SHELF,
                ChannelSwipeGuardPolicy.classifyShelfDrag(-45f, 12f, SLOP, true));
        assertEquals(ChannelSwipeGuardPolicy.ACTION_LOCK_SHELF,
                ChannelSwipeGuardPolicy.classifyShelfDrag(-32f, 30f, SLOP, true));
        // Clearly vertical drag -> release to vertical page RecyclerView / AppBarLayout
        assertEquals(ChannelSwipeGuardPolicy.ACTION_RELEASE_VERTICAL,
                ChannelSwipeGuardPolicy.classifyShelfDrag(10f, -60f, SLOP, true));
        // Non-scrollable shelf releases immediately
        assertEquals(ChannelSwipeGuardPolicy.ACTION_RELEASE_VERTICAL,
                ChannelSwipeGuardPolicy.classifyShelfDrag(-45f, 0f, SLOP, false));
    }

    @Test
    public void pagerBlocksShelfDragsAndDiagonalScrollsWhileAllowingIntentionalFlatTabSwipes() {
        // Any drag starting inside a scrollable horizontal shelf NEVER pages to Videos tab
        assertFalse(ChannelSwipeGuardPolicy.shouldAllowPagerHorizontalSwipe(-120f, 0f, SLOP, true));
        assertFalse(ChannelSwipeGuardPolicy.shouldAllowPagerHorizontalSwipe(120f, 5f, SLOP, true));

        // Diagonal thumb scroll outside a shelf must NOT switch tabs
        assertFalse(ChannelSwipeGuardPolicy.shouldAllowPagerHorizontalSwipe(-45f, -35f, SLOP, false));
        assertFalse(ChannelSwipeGuardPolicy.shouldAllowPagerHorizontalSwipe(-30f, 0f, SLOP, false));

        // Clear, flat horizontal swipe outside shelves switches Channel tabs smoothly
        assertTrue(ChannelSwipeGuardPolicy.shouldAllowPagerHorizontalSwipe(-65f, 10f, SLOP, false));
        assertTrue(ChannelSwipeGuardPolicy.shouldAllowPagerHorizontalSwipe(70f, -15f, SLOP, false));

        // Vertical scroll lock
        assertTrue(ChannelSwipeGuardPolicy.shouldLockVerticalScroll(14f, -45f, SLOP));
        assertFalse(ChannelSwipeGuardPolicy.shouldLockVerticalScroll(-65f, 10f, SLOP));
    }

    @Test
    public void pullToRefreshReleasesOnlyWhenAtTopAndPullingStraightDown() {
        assertTrue(ChannelSwipeGuardPolicy.shouldReleaseForPullToRefresh(8f, 40f, SLOP, false));
        assertFalse(ChannelSwipeGuardPolicy.shouldReleaseForPullToRefresh(8f, 40f, SLOP, true));
        assertFalse(ChannelSwipeGuardPolicy.shouldReleaseForPullToRefresh(35f, 40f, SLOP, false));
        assertFalse(ChannelSwipeGuardPolicy.shouldReleaseForPullToRefresh(0f, -40f, SLOP, false));
    }
}

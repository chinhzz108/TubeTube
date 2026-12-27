package com.liskovsoft.smartyoutubetv2.mobile.ui.channel;

/**
 * Pure (Android-free) gesture-disambiguation policy for the Channel screen's {@code ViewPager2}
 * and nested horizontal video shelves ({@code ShelfAdapter}).
 *
 * Prevents two common mobile UX annoyances:
 * <ol>
 *   <li>Scrolling a horizontal video shelf on the Channel Home tab accidentally swiping the outer
 *       {@code ViewPager2} over to the Videos tab (even when flicking past the shelf's edges).</li>
 *   <li>Scrolling vertically with a slightly diagonal thumb angle accidentally triggering a
 *       horizontal tab switch on any Channel tab.</li>
 * </ol>
 */
public final class ChannelSwipeGuardPolicy {
    public static final int ACTION_UNDECIDED = 0;
    public static final int ACTION_LOCK_SHELF = 1;
    public static final int ACTION_RELEASE_VERTICAL = 2;

    /** Vertical-to-horizontal dominance ratio needed before a shelf yields to vertical scroll. */
    static final float SHELF_VERTICAL_DOMINANCE = 1.15f;
    /** Horizontal distance multiplier over touchSlop before ViewPager2 may start paging. */
    static final float PAGER_HORIZONTAL_SLOP_MULTIPLIER = 1.6f;
    /** Horizontal-to-vertical dominance ratio required for an intentional tab swipe. */
    static final float PAGER_HORIZONTAL_DOMINANCE = 1.85f;
    /** Downward pull ratio needed at the top of a tab to yield to SwipeRefreshLayout. */
    static final float REFRESH_DOWN_DOMINANCE = 1.25f;

    private ChannelSwipeGuardPolicy() {}

    /**
     * Classifies a touch drag that started inside a horizontal video shelf ({@code shelf_list}).
     * Once classified as {@link #ACTION_LOCK_SHELF}, callers keep parent interception disallowed
     * for the entire touch sequence so horizontal shelf flicks never jump to the Videos tab.
     */
    public static int classifyShelfDrag(
            float dx, float dy, float touchSlop, boolean canScrollHorizontally) {
        if (!canScrollHorizontally) {
            return ACTION_RELEASE_VERTICAL;
        }
        float safeSlop = Math.max(1f, touchSlop);
        float adx = Math.abs(dx);
        float ady = Math.abs(dy);
        if (adx < safeSlop && ady < safeSlop) {
            return ACTION_UNDECIDED;
        }
        if (ady > adx * SHELF_VERTICAL_DOMINANCE) {
            return ACTION_RELEASE_VERTICAL;
        }
        return ACTION_LOCK_SHELF;
    }

    /**
     * Returns {@code true} only when a drag outside a scrollable horizontal shelf is an
     * unmistakable, flat horizontal swipe intended to switch Channel tabs via {@code ViewPager2}.
     */
    public static boolean shouldAllowPagerHorizontalSwipe(
            float dx, float dy, float touchSlop, boolean startedInsideScrollableShelf) {
        if (startedInsideScrollableShelf) {
            return false;
        }
        float safeSlop = Math.max(1f, touchSlop);
        float adx = Math.abs(dx);
        float ady = Math.abs(dy);
        return adx > safeSlop * PAGER_HORIZONTAL_SLOP_MULTIPLIER
                && adx > ady * PAGER_HORIZONTAL_DOMINANCE;
    }

    /**
     * Returns {@code true} when a vertical drag is clearly vertical scrolling and should stay
     * locked away from {@code ViewPager2} horizontal paging.
     */
    public static boolean shouldLockVerticalScroll(float dx, float dy, float touchSlop) {
        float safeSlop = Math.max(1f, touchSlop);
        float adx = Math.abs(dx);
        float ady = Math.abs(dy);
        return ady > safeSlop && ady > adx * 1.1f;
    }

    /**
     * Returns {@code true} when the user is pulling straight down at the top of a tab so
     * {@code TouchSmoothSwipeRefreshLayout} can trigger pull-to-refresh smoothly.
     */
    public static boolean shouldReleaseForPullToRefresh(
            float dx, float dy, float touchSlop, boolean canScrollUp) {
        if (canScrollUp) {
            return false;
        }
        float safeSlop = Math.max(1f, touchSlop);
        return dy > safeSlop && dy > Math.abs(dx) * REFRESH_DOWN_DOMINANCE;
    }
}

package com.liskovsoft.smartyoutubetv2.mobile.ui.browse;

import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup;

/**
 * Pure (Android-free) mapping policy for TubeTube's 5-tab Bottom Navigation Bar and top
 * Quick-Section Pill Strip.
 *
 * <ul>
 *   <li><b>Shorts enabled ({@code hideShorts == false}, standard build):</b>
 *       {@code [Home, Shorts, Subscriptions, History, Settings]} — Library is replaced by History
 *       in slot 3, while Playlists stays accessible from the top quick-section pill strip.</li>
 *   <li><b>Shorts hidden ({@code hideShorts == true}, personal noShorts build):</b>
 *       {@code [Home, History, Subscriptions, Library/Playlists, Settings]} — avoids duplicating
 *       History across slots 1 and 3.</li>
 * </ul>
 */
public final class BrowseBottomNavPolicy {
    public static final int TAB_HOME = 0;
    public static final int TAB_SECOND = 1;
    public static final int TAB_SUBSCRIPTIONS = 2;
    public static final int TAB_FOURTH = 3;
    public static final int TAB_SETTINGS = 4;

    private BrowseBottomNavPolicy() {}

    /** True when slot 3 (formerly Library) should display & navigate to History instead of Library. */
    public static boolean usesHistoryOnFourthTab(boolean hideShorts) {
        return !hideShorts;
    }

    /** Returns the {@link MediaGroup} section ID bound to bottom-nav slot {@code tabIdx}. */
    public static int sectionIdForTab(int tabIdx, boolean hideShorts) {
        switch (tabIdx) {
            case TAB_HOME:
                return MediaGroup.TYPE_HOME;
            case TAB_SECOND:
                return hideShorts ? MediaGroup.TYPE_HISTORY : MediaGroup.TYPE_SHORTS;
            case TAB_SUBSCRIPTIONS:
                return MediaGroup.TYPE_SUBSCRIPTIONS;
            case TAB_FOURTH:
                return hideShorts ? MediaGroup.TYPE_USER_PLAYLISTS : MediaGroup.TYPE_HISTORY;
            case TAB_SETTINGS:
                return MediaGroup.TYPE_SETTINGS;
            default:
                return MediaGroup.TYPE_HOME;
        }
    }

    /** True when bottom-nav slot {@code tabIdx} should render selected for {@code currentSectionId}. */
    public static boolean isTabSelected(int tabIdx, int currentSectionId, boolean hideShorts) {
        int tabId = sectionIdForTab(tabIdx, hideShorts);
        if (tabId == currentSectionId) {
            return true;
        }
        return tabId == MediaGroup.TYPE_USER_PLAYLISTS
                && currentSectionId == MediaGroup.TYPE_PLAYBACK_QUEUE;
    }

    /**
     * True when {@code sectionId} should be omitted from the top Quick-Section Pill Strip to avoid
     * duplicating tabs that already have a dedicated Bottom Navigation Bar or top-bar slot.
     */
    public static boolean shouldHideSectionPill(int sectionId, boolean hideShorts) {
        if (sectionId == MediaGroup.TYPE_HOME
                || sectionId == MediaGroup.TYPE_NOTIFICATIONS
                || sectionId == MediaGroup.TYPE_SHORTS
                || sectionId == MediaGroup.TYPE_SUBSCRIPTIONS
                || sectionId == MediaGroup.TYPE_HISTORY) {
            return true;
        }
        return hideShorts && sectionId == MediaGroup.TYPE_USER_PLAYLISTS;
    }
}

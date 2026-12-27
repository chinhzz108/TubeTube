package com.liskovsoft.smartyoutubetv2.mobile.ui.browse;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup;

import org.junit.Test;

public class BrowseBottomNavPolicyTest {

    @Test
    public void shortsEnabledReplacesLibraryWithHistoryOnFourthTab() {
        boolean hideShorts = false;
        assertTrue(BrowseBottomNavPolicy.usesHistoryOnFourthTab(hideShorts));
        assertEquals(MediaGroup.TYPE_HOME, BrowseBottomNavPolicy.sectionIdForTab(0, hideShorts));
        assertEquals(MediaGroup.TYPE_SHORTS, BrowseBottomNavPolicy.sectionIdForTab(1, hideShorts));
        assertEquals(MediaGroup.TYPE_SUBSCRIPTIONS, BrowseBottomNavPolicy.sectionIdForTab(2, hideShorts));
        assertEquals(MediaGroup.TYPE_HISTORY, BrowseBottomNavPolicy.sectionIdForTab(3, hideShorts));
        assertEquals(MediaGroup.TYPE_SETTINGS, BrowseBottomNavPolicy.sectionIdForTab(4, hideShorts));

        assertTrue(BrowseBottomNavPolicy.isTabSelected(3, MediaGroup.TYPE_HISTORY, hideShorts));
        assertFalse(BrowseBottomNavPolicy.isTabSelected(3, MediaGroup.TYPE_USER_PLAYLISTS, hideShorts));
        assertFalse(BrowseBottomNavPolicy.isTabSelected(1, MediaGroup.TYPE_HISTORY, hideShorts));

        // Top pill strip hides Home/Notifications/History/Shorts/Subscriptions (already in nav/top bar)
        // and keeps Playlists accessible right up front.
        assertTrue(BrowseBottomNavPolicy.shouldHideSectionPill(MediaGroup.TYPE_HOME, hideShorts));
        assertTrue(BrowseBottomNavPolicy.shouldHideSectionPill(MediaGroup.TYPE_NOTIFICATIONS, hideShorts));
        assertTrue(BrowseBottomNavPolicy.shouldHideSectionPill(MediaGroup.TYPE_HISTORY, hideShorts));
        assertTrue(BrowseBottomNavPolicy.shouldHideSectionPill(MediaGroup.TYPE_SHORTS, hideShorts));
        assertTrue(BrowseBottomNavPolicy.shouldHideSectionPill(MediaGroup.TYPE_SUBSCRIPTIONS, hideShorts));
        assertFalse(BrowseBottomNavPolicy.shouldHideSectionPill(MediaGroup.TYPE_USER_PLAYLISTS, hideShorts));
        assertFalse(BrowseBottomNavPolicy.shouldHideSectionPill(MediaGroup.TYPE_MUSIC, hideShorts));
    }

    @Test
    public void shortsHiddenKeepsHistoryOnSecondTabAndLibraryOnFourthTabWithoutDuplication() {
        boolean hideShorts = true;
        assertFalse(BrowseBottomNavPolicy.usesHistoryOnFourthTab(hideShorts));
        assertEquals(MediaGroup.TYPE_HOME, BrowseBottomNavPolicy.sectionIdForTab(0, hideShorts));
        assertEquals(MediaGroup.TYPE_HISTORY, BrowseBottomNavPolicy.sectionIdForTab(1, hideShorts));
        assertEquals(MediaGroup.TYPE_SUBSCRIPTIONS, BrowseBottomNavPolicy.sectionIdForTab(2, hideShorts));
        assertEquals(MediaGroup.TYPE_USER_PLAYLISTS, BrowseBottomNavPolicy.sectionIdForTab(3, hideShorts));
        assertEquals(MediaGroup.TYPE_SETTINGS, BrowseBottomNavPolicy.sectionIdForTab(4, hideShorts));

        assertTrue(BrowseBottomNavPolicy.isTabSelected(1, MediaGroup.TYPE_HISTORY, hideShorts));
        assertTrue(BrowseBottomNavPolicy.isTabSelected(3, MediaGroup.TYPE_USER_PLAYLISTS, hideShorts));
        assertTrue(BrowseBottomNavPolicy.isTabSelected(3, MediaGroup.TYPE_PLAYBACK_QUEUE, hideShorts));
        assertFalse(BrowseBottomNavPolicy.isTabSelected(3, MediaGroup.TYPE_HISTORY, hideShorts));

        // Both History and Playlists live in the bottom bar when Shorts is hidden.
        assertTrue(BrowseBottomNavPolicy.shouldHideSectionPill(MediaGroup.TYPE_HISTORY, hideShorts));
        assertTrue(BrowseBottomNavPolicy.shouldHideSectionPill(MediaGroup.TYPE_USER_PLAYLISTS, hideShorts));
        assertFalse(BrowseBottomNavPolicy.shouldHideSectionPill(MediaGroup.TYPE_MUSIC, hideShorts));
    }
}

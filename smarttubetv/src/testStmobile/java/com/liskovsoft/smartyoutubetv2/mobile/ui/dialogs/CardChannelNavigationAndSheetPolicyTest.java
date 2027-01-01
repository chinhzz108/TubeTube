package com.liskovsoft.smartyoutubetv2.mobile.ui.dialogs;

import com.liskovsoft.smartyoutubetv2.mobile.ui.browse.CardChannelNavigationPolicy;
import com.liskovsoft.smartyoutubetv2.mobile.ui.dialogs.VideoActionsSheetPolicy.ActionId;
import com.liskovsoft.smartyoutubetv2.mobile.ui.dialogs.VideoActionsSheetPolicy.ContextInfo;

import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/** Pure JVM tests for channel-logo navigation and in-place 3-dot BottomSheet actions. */
public class CardChannelNavigationAndSheetPolicyTest {

    @Test
    public void channelLogoNavigationResolvesDirectCachedAndFallbackVideoId() {
        assertEquals("UC123", CardChannelNavigationPolicy.resolveImmediateChannelId("UC123", "UC999"));
        assertEquals("UC999", CardChannelNavigationPolicy.resolveImmediateChannelId(null, "UC999"));
        assertEquals("UC999", CardChannelNavigationPolicy.resolveImmediateChannelId("   ", "UC999"));
        // Author fallback keys ("a:Name") must not be treated as real YouTube channel IDs.
        assertNull(CardChannelNavigationPolicy.resolveImmediateChannelId(null, "a:SomeChannel"));
        assertNull(CardChannelNavigationPolicy.resolveImmediateChannelId(null, null));

        // Cards without pre-populated channelId still open via videoId metadata resolution!
        assertTrue(CardChannelNavigationPolicy.canOpenChannel("dQw4w9WgXcQ", null, false, false));
        assertTrue(CardChannelNavigationPolicy.canOpenChannel(null, "UC123", false, false));
        assertTrue(CardChannelNavigationPolicy.canOpenChannel(null, null, true, false));
        assertFalse(CardChannelNavigationPolicy.canOpenChannel("dQw4w9WgXcQ", "UC123", false, true));
        assertFalse(CardChannelNavigationPolicy.canOpenChannel(null, null, false, false));
    }

    @Test
    public void homeVideoSheetIncludesOpenChannelAndInPlaceQuickActions() {
        List<ActionId> actions = VideoActionsSheetPolicy.buildActions(new ContextInfo(
                true, false, false, false,
                true, false, false, true,
                true, false, true));
        assertEquals(ActionId.OPEN_CHANNEL, actions.get(0));
        assertTrue(actions.contains(ActionId.SAVE_WATCH_LATER));
        assertTrue(actions.contains(ActionId.SAVE_TO_PLAYLIST));
        assertTrue(actions.contains(ActionId.PLAY_NEXT));
        assertTrue(actions.contains(ActionId.ADD_TO_QUEUE));
        assertTrue(actions.contains(ActionId.DOWNLOAD_OFFLINE));
        assertTrue(actions.contains(ActionId.SHARE));
        assertTrue(actions.contains(ActionId.NOT_INTERESTED));
        assertEquals(ActionId.MORE_OPTIONS, actions.get(actions.size() - 1));
    }

    @Test
    public void channelScreenAndLiveStreamHideRedundantAndUnsupportedActions() {
        List<ActionId> actions = VideoActionsSheetPolicy.buildActions(new ContextInfo(
                true, false, true, false,
                true, true, false, false,
                true, false, true));
        assertFalse(actions.contains(ActionId.OPEN_CHANNEL));
        assertFalse(actions.contains(ActionId.DOWNLOAD_OFFLINE));
        assertFalse(actions.contains(ActionId.NOT_INTERESTED));
        assertTrue(actions.contains(ActionId.SAVE_WATCH_LATER));
        assertTrue(actions.contains(ActionId.SHARE));
    }

    @Test
    public void historyCardShowsRemoveFromHistoryInsteadOfNotInterested() {
        List<ActionId> actions = VideoActionsSheetPolicy.buildActions(new ContextInfo(
                true, false, false, false,
                true, false, true, true,
                true, false, true));
        assertTrue(actions.contains(ActionId.REMOVE_FROM_HISTORY));
        assertFalse(actions.contains(ActionId.NOT_INTERESTED));
    }

    @Test
    public void playlistCardShowsDownloadPlaylistAndShareOnly() {
        List<ActionId> actions = VideoActionsSheetPolicy.buildActions(new ContextInfo(
                false, true, false, true,
                false, false, false, false,
                true, true, true));
        assertTrue(actions.contains(ActionId.DOWNLOAD_PLAYLIST));
        assertTrue(actions.contains(ActionId.SHARE));
        assertFalse(actions.contains(ActionId.OPEN_CHANNEL));
        assertFalse(actions.contains(ActionId.SAVE_WATCH_LATER));
        assertFalse(actions.contains(ActionId.DOWNLOAD_OFFLINE));
    }

    @Test
    public void shareUrlBuildsCleanVideoAndPlaylistLinks() {
        assertEquals("https://youtu.be/abc123", VideoActionsSheetPolicy.shareUrl("abc123", "PL999"));
        assertEquals("https://www.youtube.com/playlist?list=PL999", VideoActionsSheetPolicy.shareUrl(null, "PL999"));
        assertNull(VideoActionsSheetPolicy.shareUrl("  ", ""));
    }
}

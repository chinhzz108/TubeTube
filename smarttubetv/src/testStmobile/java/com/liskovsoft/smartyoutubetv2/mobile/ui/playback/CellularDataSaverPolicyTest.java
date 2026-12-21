package com.liskovsoft.smartyoutubetv2.mobile.ui.playback;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class CellularDataSaverPolicyTest {

    @Test
    public void wifiUnmeteredStaysFullSpeedWhileMeteredAndCellularEngageDataSaver() {
        // Unmetered Wi-Fi: Data Saver does NOT restrict anything
        assertFalse(CellularDataSaverPolicy.isMeteredNetwork(true, false));
        assertFalse(CellularDataSaverPolicy.isDataSaverActive(true, true, false));
        assertEquals(1080, CellularDataSaverPolicy.autoMaxHeight(true, true, false));
        assertTrue(CellularDataSaverPolicy.allowHighFpsInAuto(true, true, false));
        assertTrue(CellularDataSaverPolicy.shouldPrefetchTabs(true, true, false));
        assertTrue(CellularDataSaverPolicy.shouldFetchUncachedCardAvatars(true, true, false));
        assertTrue(CellularDataSaverPolicy.shouldLoadStoryboard(true, true, false));
        assertFalse(CellularDataSaverPolicy.shouldSkipBackgroundMetadataFanout(true, true, false));

        // 4G/5G cellular with Data Saver ON: all heavy background & >720p30 Auto sinks are gated
        assertTrue(CellularDataSaverPolicy.isMeteredNetwork(false, true));
        assertTrue(CellularDataSaverPolicy.isDataSaverActive(true, false, true));
        assertEquals(720, CellularDataSaverPolicy.autoMaxHeight(true, false, true));
        assertFalse(CellularDataSaverPolicy.allowHighFpsInAuto(true, false, true));
        assertFalse(CellularDataSaverPolicy.shouldPrefetchTabs(true, false, true));
        assertFalse(CellularDataSaverPolicy.shouldFetchUncachedCardAvatars(true, false, true));
        assertFalse(CellularDataSaverPolicy.shouldLoadStoryboard(true, false, true));
        assertTrue(CellularDataSaverPolicy.shouldSkipBackgroundMetadataFanout(true, false, true));

        // Metered Wi-Fi hotspot also engages Data Saver
        assertTrue(CellularDataSaverPolicy.isDataSaverActive(true, true, true));
        assertEquals(720, CellularDataSaverPolicy.autoMaxHeight(true, true, true));

        // User explicitly turns Data Saver OFF: cellular gets full capabilities back
        assertFalse(CellularDataSaverPolicy.isDataSaverActive(false, false, true));
        assertEquals(1080, CellularDataSaverPolicy.autoMaxHeight(false, false, true));
        assertTrue(CellularDataSaverPolicy.allowHighFpsInAuto(false, false, true));
        assertTrue(CellularDataSaverPolicy.shouldPrefetchTabs(false, false, true));
        assertTrue(CellularDataSaverPolicy.shouldFetchUncachedCardAvatars(false, false, true));
        assertTrue(CellularDataSaverPolicy.shouldLoadStoryboard(false, false, true));
    }

    @Test
    public void cellularRamCapScalesGentlyWithPlaybackSpeed() {
        assertEquals(14_000L, CellularDataSaverPolicy.computeCellularRamMaxBufferMs(1.0f));
        assertEquals(14_000L, CellularDataSaverPolicy.computeCellularRamMaxBufferMs(0.5f));
        assertEquals(17_500L, CellularDataSaverPolicy.computeCellularRamMaxBufferMs(1.25f));
        assertEquals(20_000L, CellularDataSaverPolicy.computeCellularRamMaxBufferMs(2.0f));
        assertEquals(20_000L, CellularDataSaverPolicy.computeCellularRamMaxBufferMs(3.0f));
    }
}

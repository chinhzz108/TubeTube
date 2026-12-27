package com.liskovsoft.smartyoutubetv2.mobile.ui.browse;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

public class MobileSettingsPolicyTest {

    @Test
    public void classifiesUpstreamSectionsIntoDropAdvancedAndTopLevel() {
        Set<String> dropped = new HashSet<>(Arrays.asList("remote control", "auto frame rate", "dearrow", "about"));
        Set<String> advanced = new HashSet<>(Arrays.asList("general", "main ui", "player", "search", "backup & restore"));

        assertEquals(MobileSettingsPolicy.SectionPlacement.DROP,
                MobileSettingsPolicy.classifyUpstreamSection("Remote control", dropped, advanced));
        assertEquals(MobileSettingsPolicy.SectionPlacement.DROP,
                MobileSettingsPolicy.classifyUpstreamSection("  Auto Frame Rate ", dropped, advanced));
        assertEquals(MobileSettingsPolicy.SectionPlacement.DROP,
                MobileSettingsPolicy.classifyUpstreamSection("", dropped, advanced));
        assertEquals(MobileSettingsPolicy.SectionPlacement.ADVANCED,
                MobileSettingsPolicy.classifyUpstreamSection("General", dropped, advanced));
        assertEquals(MobileSettingsPolicy.SectionPlacement.ADVANCED,
                MobileSettingsPolicy.classifyUpstreamSection("Player", dropped, advanced));
        assertEquals(MobileSettingsPolicy.SectionPlacement.TOP_LEVEL,
                MobileSettingsPolicy.classifyUpstreamSection("Accounts", dropped, advanced));
        assertEquals(MobileSettingsPolicy.SectionPlacement.TOP_LEVEL,
                MobileSettingsPolicy.classifyUpstreamSection("Subtitles", dropped, advanced));
    }

    @Test
    public void hidesTvOnlyCategoriesAndCompositeOptions() {
        Set<String> hiddenCats = new HashSet<>(Arrays.asList("key remapping", "screen dimming", "color scheme"));
        Set<String> hiddenOpts = new HashSet<>(Arrays.asList(
                "oculus quest fix", "player exit shortcut", "search exit shortcut"));

        assertTrue(MobileSettingsPolicy.shouldHideCategory("Key remapping", hiddenCats));
        assertTrue(MobileSettingsPolicy.shouldHideCategory("  SCREEN DIMMING  ", hiddenCats));
        assertFalse(MobileSettingsPolicy.shouldHideCategory("Background playback", hiddenCats));

        assertTrue(MobileSettingsPolicy.shouldHideOption("Oculus Quest fix", hiddenOpts));
        assertTrue(MobileSettingsPolicy.shouldHideOption("Player exit shortcut: Double back", hiddenOpts));
        assertTrue(MobileSettingsPolicy.shouldHideOption("search exit shortcut: double back", hiddenOpts));
        assertFalse(MobileSettingsPolicy.shouldHideOption("Auto-play next", hiddenOpts));
        assertFalse(MobileSettingsPolicy.shouldHideOption(null, hiddenOpts));
    }
}

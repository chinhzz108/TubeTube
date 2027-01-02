package com.liskovsoft.smartyoutubetv2.mobile.ui.base;

import com.liskovsoft.smartyoutubetv2.mobile.ui.prefs.MobileDecorPrefs;

import org.junit.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

/** Pure JVM unit tests for TubeTube's multi-stop Aurora Prism palette & motion policies. */
public class KakashiPaletteEngineTest {

    @Test
    public void allEightAccentPacksHaveDistinctMultiStopPalettes() {
        Set<String> ids = new HashSet<>();
        for (MobileDecorPrefs.AccentPack pack : MobileDecorPrefs.AccentPack.values()) {
            assertTrue("Duplicate pack id: " + pack.id, ids.add(pack.id));
            assertNotEquals("Primary & secondary should create a true gradient for " + pack.id,
                    pack.accentColor, pack.accentSecondary);
            assertNotEquals("Primary & tertiary should be distinct for " + pack.id,
                    pack.accentColor, pack.accentTertiary);
            assertTrue("Banner drawable missing for " + pack.id, pack.bannerResId != 0);
            assertTrue("Pill drawable missing for " + pack.id, pack.pillResId != 0);
        }
        assertEquals(8, ids.size());
    }

    @Test
    public void withAlphaAndBlendColorsClampCleanly() {
        assertEquals(0x0038BDF8, KakashiPaletteEngine.withAlpha(0xFF38BDF8, -20));
        assertEquals(0x8038BDF8, KakashiPaletteEngine.withAlpha(0xFF38BDF8, 128));
        assertEquals(0xFF38BDF8, KakashiPaletteEngine.withAlpha(0xFF38BDF8, 999));

        assertEquals(0xFF000000, KakashiPaletteEngine.blendColors(0xFF000000, 0xFFFFFFFF, -1f));
        assertEquals(0xFFFFFFFF, KakashiPaletteEngine.blendColors(0xFF000000, 0xFFFFFFFF, 2f));
        assertEquals(0xFF808080, KakashiPaletteEngine.blendColors(0xFF000000, 0xFFFFFFFF, 0.5f));
    }

    @Test
    public void contrastHelperPicksReadableTextColorAcrossLightAndDarkGradients() {
        // Bright Neon Prism / Hokage Gold gradients -> dark obsidian text for high contrast
        assertEquals(KakashiPaletteEngine.COLOR_ON_LIGHT,
                KakashiPaletteEngine.bestOnGradientTextColor(0xFF00F5D4, 0xFFFACC15));
        assertEquals(KakashiPaletteEngine.COLOR_ON_LIGHT,
                KakashiPaletteEngine.bestOnGradientTextColor(0xFFFBBF24, 0xFF34D399));

        // Deep crimson / deep indigo gradients -> pure white text for high contrast
        assertEquals(KakashiPaletteEngine.COLOR_ON_DARK,
                KakashiPaletteEngine.bestOnGradientTextColor(0xFFB91C1C, 0xFF4C1D95));
        assertEquals(KakashiPaletteEngine.COLOR_ON_DARK,
                KakashiPaletteEngine.bestOnGradientTextColor(0xFF7C3AED, 0xFF1D4ED8));
    }

    @Test
    public void motionPoliciesRespectUserLevelAndSystemReducedMotion() {
        assertTrue(KakashiPaletteEngine.shouldAnimateContinuous(MobileDecorPrefs.MotionLevel.VIBRANT, true));
        assertTrue(KakashiPaletteEngine.shouldAnimateVibrant(MobileDecorPrefs.MotionLevel.VIBRANT, true));

        assertTrue(KakashiPaletteEngine.shouldAnimateContinuous(MobileDecorPrefs.MotionLevel.SUBTLE, true));
        assertFalse(KakashiPaletteEngine.shouldAnimateVibrant(MobileDecorPrefs.MotionLevel.SUBTLE, true));

        assertFalse(KakashiPaletteEngine.shouldAnimateContinuous(MobileDecorPrefs.MotionLevel.OFF, true));
        assertFalse(KakashiPaletteEngine.shouldAnimateVibrant(MobileDecorPrefs.MotionLevel.OFF, true));

        // System animator scale == 0 (reduced motion) MUST suppress all continuous & burst motion
        assertFalse(KakashiPaletteEngine.shouldAnimateContinuous(MobileDecorPrefs.MotionLevel.VIBRANT, false));
        assertFalse(KakashiPaletteEngine.shouldAnimateVibrant(MobileDecorPrefs.MotionLevel.VIBRANT, false));
    }

    @Test
    public void liveBadgeDetectionMatchesEnglishAndVietnameseWithoutFalsePositives() {
        assertTrue(KakashiPaletteEngine.isLiveBadgeText("LIVE"));
        assertTrue(KakashiPaletteEngine.isLiveBadgeText(" live "));
        assertTrue(KakashiPaletteEngine.isLiveBadgeText("TRỰC TIẾP"));
        assertTrue(KakashiPaletteEngine.isLiveBadgeText("LIVE NOW"));
        assertFalse(KakashiPaletteEngine.isLiveBadgeText("12:34"));
        assertFalse(KakashiPaletteEngine.isLiveBadgeText("1:02:45"));
        assertFalse(KakashiPaletteEngine.isLiveBadgeText(""));
        assertFalse(KakashiPaletteEngine.isLiveBadgeText(null));
    }

    @Test
    public void orbWaveRemainsBoundedWithinUnitInterval() {
        for (int i = 0; i < 64; i++) {
            float rad = (float) (i * Math.PI / 16.0);
            float w = KakashiPaletteEngine.computeOrbWave(rad, 1.5f, 0.7f);
            assertTrue("Orb wave out of [-1, 1]: " + w, w >= -1.0001f && w <= 1.0001f);
        }
    }
}

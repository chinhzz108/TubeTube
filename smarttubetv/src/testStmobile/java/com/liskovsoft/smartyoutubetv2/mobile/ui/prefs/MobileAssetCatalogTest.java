package com.liskovsoft.smartyoutubetv2.mobile.ui.prefs;

import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup;

import org.junit.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

/** Pure JVM invariants for TubeTube's 100-Asset Kakashi Visual Pack. */
public class MobileAssetCatalogTest {

    @Test
    public void manifestContainsExactlyOneHundredUniqueAssetKeys() {
        assertEquals(100, MobileAssetCatalog.TOTAL_ASSET_COUNT);
        assertEquals(100, MobileAssetCatalog.ALL_100_ASSET_KEYS.length);

        Set<String> unique = new HashSet<>();
        for (String key : MobileAssetCatalog.ALL_100_ASSET_KEYS) {
            assertTrue("Asset key must start with tt_asset_: " + key, key != null && key.startsWith("tt_asset_"));
            assertTrue("Duplicate asset key: " + key, unique.add(key));
        }
        assertEquals(100, unique.size());
    }

    @Test
    public void allEntriesMatchesManifestOneToOne() {
        MobileAssetCatalog.AssetEntry[] entries = MobileAssetCatalog.allEntries();
        assertEquals(100, entries.length);
        Set<String> seenKeys = new HashSet<>();
        for (int i = 0; i < entries.length; i++) {
            MobileAssetCatalog.AssetEntry e = entries[i];
            assertEquals(MobileAssetCatalog.ALL_100_ASSET_KEYS[i], e.key);
            assertTrue(seenKeys.add(e.key));
            assertTrue("Empty label for " + e.key, e.label != null && !e.label.isEmpty());
            assertTrue("Empty group for " + e.key, e.group != null && !e.group.isEmpty());
        }
    }

    @Test
    public void accentPacksAndHeaderMotifsResolveCleanly() {
        assertEquals(8, MobileDecorPrefs.AccentPack.values().length);
        assertEquals(3, MobileDecorPrefs.MotionLevel.values().length);
        assertEquals(13, MobileDecorPrefs.HeaderMotif.values().length);

        for (MobileDecorPrefs.AccentPack pack : MobileDecorPrefs.AccentPack.values()) {
            assertEquals(pack, MobileDecorPrefs.AccentPack.fromId(pack.id));
            assertEquals(pack, MobileDecorPrefs.AccentPack.fromId(pack.name()));
            assertTrue(!pack.displayName(false).isEmpty());
            assertTrue(!pack.displayName(true).isEmpty());
            int[] stops = pack.paletteStops();
            assertEquals(3, stops.length);
            for (int stop : stops) {
                assertEquals("Palette stop must be opaque ARGB", 0xFF, (stop >>> 24) & 0xFF);
            }
        }
        assertEquals(MobileDecorPrefs.AccentPack.PRISM, MobileDecorPrefs.AccentPack.fromId(null));
        assertEquals(MobileDecorPrefs.AccentPack.PRISM, MobileDecorPrefs.AccentPack.fromId("unknown"));

        for (MobileDecorPrefs.MotionLevel level : MobileDecorPrefs.MotionLevel.values()) {
            assertEquals(level, MobileDecorPrefs.MotionLevel.fromId(level.id));
            assertEquals(level, MobileDecorPrefs.MotionLevel.fromId(level.name()));
            assertTrue(!level.displayName(false).isEmpty());
            assertTrue(!level.displayName(true).isEmpty());
        }
        assertEquals(MobileDecorPrefs.MotionLevel.VIBRANT, MobileDecorPrefs.MotionLevel.fromId(null));
        assertEquals(MobileDecorPrefs.MotionLevel.VIBRANT, MobileDecorPrefs.MotionLevel.fromId("invalid"));

        for (MobileDecorPrefs.HeaderMotif motif : MobileDecorPrefs.HeaderMotif.values()) {
            assertEquals(motif, MobileDecorPrefs.HeaderMotif.fromId(motif.id));
            assertEquals(motif, MobileDecorPrefs.HeaderMotif.fromId(motif.name()));
            assertTrue(!motif.displayName(false).isEmpty());
            assertTrue(!motif.displayName(true).isEmpty());
        }
        assertEquals(MobileDecorPrefs.HeaderMotif.CHIDORI_BOLT, MobileDecorPrefs.HeaderMotif.fromId(null));
        assertEquals(0, MobileDecorPrefs.HeaderMotif.NONE.drawableResId);
    }

    @Test
    public void shelfAccentBarsCycleCleanlyAcrossNegativeZeroAndPositiveIndices() {
        int b0 = MobileAssetCatalog.shelfBarForIndex(0);
        int b1 = MobileAssetCatalog.shelfBarForIndex(1);
        int b2 = MobileAssetCatalog.shelfBarForIndex(2);
        int b3 = MobileAssetCatalog.shelfBarForIndex(3);
        assertEquals(b0, MobileAssetCatalog.shelfBarForIndex(4));
        assertEquals(b3, MobileAssetCatalog.shelfBarForIndex(-1));
        assertNotEquals(b0, b1);
        assertNotEquals(b1, b2);
        assertNotEquals(b2, b3);
    }

    @Test
    public void categoryIconMapsKnownSectionsAndReturnsZeroForUnknown() {
        assertNotEquals(0, MobileAssetCatalog.categoryIconForSection(MediaGroup.TYPE_MUSIC));
        assertNotEquals(0, MobileAssetCatalog.categoryIconForSection(MediaGroup.TYPE_GAMING));
        assertNotEquals(0, MobileAssetCatalog.categoryIconForSection(MediaGroup.TYPE_LIVE));
        assertNotEquals(0, MobileAssetCatalog.categoryIconForSection(MediaGroup.TYPE_NEWS));
        assertNotEquals(0, MobileAssetCatalog.categoryIconForSection(MediaGroup.TYPE_USER_PLAYLISTS));
        assertEquals(0, MobileAssetCatalog.categoryIconForSection(-99999));
    }
}

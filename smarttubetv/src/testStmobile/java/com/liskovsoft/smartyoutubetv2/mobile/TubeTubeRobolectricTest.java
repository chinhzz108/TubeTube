package com.liskovsoft.smartyoutubetv2.mobile;

import android.app.Application;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;

import com.liskovsoft.smartyoutubetv2.mobile.offline.OfflineStore;
import com.liskovsoft.smartyoutubetv2.mobile.offline.SavedVideo;
import com.liskovsoft.smartyoutubetv2.mobile.ui.base.AnimatedGradientBorderDrawable;
import com.liskovsoft.smartyoutubetv2.mobile.ui.base.AuroraHeaderView;
import com.liskovsoft.smartyoutubetv2.mobile.ui.base.MiniEqualizerView;
import com.liskovsoft.smartyoutubetv2.mobile.ui.base.TextLinks;
import com.liskovsoft.smartyoutubetv2.mobile.ui.playback.ModernSeekBar;
import com.liskovsoft.smartyoutubetv2.mobile.ui.prefs.MobileAssetCatalog;
import com.liskovsoft.smartyoutubetv2.mobile.ui.prefs.MobileDecorPrefs;
import com.liskovsoft.smartyoutubetv2.mobile.ui.prefs.MobileNotificationPrefs;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;

import androidx.core.content.ContextCompat;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;
import java.util.Arrays;
import java.util.LinkedHashSet;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * Fast, emulator-free Android integration tests powered by Robolectric.
 *
 * Verifies the real merged {@code stmobile} AndroidManifest (Gaming Sidebar / Freeform windowing,
 * stripped TV shortcut launchers), {@link MobileNotificationPrefs} account-epoch isolation,
 * {@link OfflineStore} persistence invariants, and {@link TextLinks} host routing — all in ~2s
 * inside CI without booting a heavy local emulator.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
@GraphicsMode(GraphicsMode.Mode.LEGACY)
public class TubeTubeRobolectricTest {

    private static final String[] STRIPPED_TV_LAUNCHERS = new String[] {
            "com.liskovsoft.smartyoutubetv2.tv.launchers.HomeLauncherActivity",
            "com.liskovsoft.smartyoutubetv2.tv.launchers.NewsLauncherActivity",
            "com.liskovsoft.smartyoutubetv2.tv.launchers.MusicLauncherActivity",
            "com.liskovsoft.smartyoutubetv2.tv.launchers.GamesLauncherActivity",
            "com.liskovsoft.smartyoutubetv2.tv.launchers.ChannelsLauncherActivity",
            "com.liskovsoft.smartyoutubetv2.tv.launchers.SubscriptionsLauncherActivity",
            "com.liskovsoft.smartyoutubetv2.tv.launchers.HistoryLauncherActivity",
            "com.liskovsoft.smartyoutubetv2.tv.launchers.PlaylistsLauncherActivity",
            "com.liskovsoft.smartyoutubetv2.tv.launchers.SearchLauncherActivity"
    };

    @Test
    public void splashActivitySupportsGamingSidebarFreeformWithoutTaskSplit() throws Exception {
        Application app = RuntimeEnvironment.getApplication();
        PackageManager pm = app.getPackageManager();

        ActivityInfo splash = pm.getActivityInfo(
                new ComponentName(app, "com.liskovsoft.smartyoutubetv2.tv.ui.main.SplashActivity"), 0);
        // Must NOT be singleInstance (which forces MobileBrowseActivity into a separate fullscreen task).
        assertEquals("SplashActivity must use singleTop to keep Freeform/Gaming Sidebar task",
                ActivityInfo.LAUNCH_SINGLE_TOP, splash.launchMode);
        assertEquals("SplashActivity must leave orientation unspecified for landscape Gaming Sidebars",
                ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, splash.screenOrientation);
        assertTrue((splash.configChanges & ActivityInfo.CONFIG_SCREEN_SIZE) != 0);
        assertTrue((splash.configChanges & ActivityInfo.CONFIG_SMALLEST_SCREEN_SIZE) != 0);
        assertTrue((splash.configChanges & ActivityInfo.CONFIG_ORIENTATION) != 0);
        assertTrue((splash.configChanges & ActivityInfo.CONFIG_DENSITY) != 0);

        ActivityInfo browse = pm.getActivityInfo(
                new ComponentName(app, "com.liskovsoft.smartyoutubetv2.mobile.ui.browse.MobileBrowseActivity"), 0);
        assertEquals(ActivityInfo.LAUNCH_SINGLE_TOP, browse.launchMode);
        assertTrue((browse.configChanges & ActivityInfo.CONFIG_DENSITY) != 0);

        ActivityInfo channel = pm.getActivityInfo(
                new ComponentName(app, "com.liskovsoft.smartyoutubetv2.mobile.ui.channel.MobileChannelActivity"), 0);
        assertEquals(ActivityInfo.LAUNCH_SINGLE_TOP, channel.launchMode);
        assertTrue((channel.configChanges & ActivityInfo.CONFIG_DENSITY) != 0);

        ActivityInfo player = pm.getActivityInfo(
                new ComponentName(app, "com.liskovsoft.smartyoutubetv2.mobile.ui.playback.MobilePlaybackActivity"), 0);
        assertEquals(ActivityInfo.LAUNCH_SINGLE_TOP, player.launchMode);
        assertTrue((player.configChanges & ActivityInfo.CONFIG_DENSITY) != 0);
    }

    @Test
    public void tvShortcutLauncherActivitiesAreStrippedFromMobileManifest() {
        Application app = RuntimeEnvironment.getApplication();
        PackageManager pm = app.getPackageManager();
        for (String cls : STRIPPED_TV_LAUNCHERS) {
            try {
                pm.getActivityInfo(new ComponentName(app, cls), 0);
                fail("TV launcher activity should be removed from stmobile manifest: " + cls);
            } catch (PackageManager.NameNotFoundException expected) {
                // Expected
            }
        }
    }

    @Test
    public void notificationPrefsClearBumpsAccountEpochAndClearsSeenIds() {
        Application app = RuntimeEnvironment.getApplication();
        long epoch0 = MobileNotificationPrefs.currentAccountEpoch();
        MobileNotificationPrefs.saveSeenIds(app, Arrays.asList("vid_alpha_1", "vid_beta_2"), null);

        LinkedHashSet<String> seen = MobileNotificationPrefs.getSeenIds(app);
        assertTrue(seen.contains("vid_alpha_1"));
        assertTrue(seen.contains("vid_beta_2"));

        MobileNotificationPrefs.clearSeenIds(app);
        assertTrue("Clearing seen IDs on account switch must increment account epoch",
                MobileNotificationPrefs.currentAccountEpoch() > epoch0);
        assertTrue(MobileNotificationPrefs.getSeenIds(app).isEmpty());
    }

    @Test
    public void notificationPrefsMigratesLegacyAllSubscriptionsToBellOnlyAndTracksExplicitChannelBell() {
        Application app = RuntimeEnvironment.getApplication();
        // Simulate legacy install where tapping "Turn on" left enabled=true, bell_only=false
        app.getSharedPreferences("mobile_notification_prefs", Application.MODE_PRIVATE)
                .edit()
                .clear()
                .putBoolean("enabled", true)
                .putBoolean("bell_only", false)
                .commit();

        // One-time migration MUST tighten legacy installs to MODE_BELL_ONLY automatically
        assertEquals(MobileNotificationPrefs.MODE_BELL_ONLY, MobileNotificationPrefs.getMode(app));
        assertTrue(MobileNotificationPrefs.isEnabled(app));
        assertTrue(MobileNotificationPrefs.isBellOnly(app));

        // Explicit per-channel Bell state tracking
        assertNull(MobileNotificationPrefs.getExplicitChannelBellState(app, "UC_TEST_1"));
        MobileNotificationPrefs.setExplicitChannelBellState(app, "UC_TEST_1", true);
        assertEquals(Boolean.TRUE, MobileNotificationPrefs.getExplicitChannelBellState(app, "UC_TEST_1"));
        MobileNotificationPrefs.setExplicitChannelBellState(app, "UC_TEST_1", false);
        assertEquals(Boolean.FALSE, MobileNotificationPrefs.getExplicitChannelBellState(app, "UC_TEST_1"));

        // Account clear resets explicit per-channel overrides
        MobileNotificationPrefs.clearSeenIds(app);
        assertNull(MobileNotificationPrefs.getExplicitChannelBellState(app, "UC_TEST_1"));
    }

    @Test
    public void textLinksPinsOnlyHandledYoutubeHostsAndRoutesSubdomainsExternally() {
        Application app = RuntimeEnvironment.getApplication();

        TextLinks.openUrl(app, "https://youtu.be/dQw4w9WgXcQ");
        Intent internal1 = Shadows.shadowOf(app).getNextStartedActivity();
        assertNotNull(internal1);
        assertEquals(app.getPackageName(), internal1.getPackage());

        TextLinks.openUrl(app, "https://m.youtube.com/watch?v=dQw4w9WgXcQ");
        Intent internal2 = Shadows.shadowOf(app).getNextStartedActivity();
        assertNotNull(internal2);
        assertEquals(app.getPackageName(), internal2.getPackage());

        // Subdomains NOT in SplashActivity's <intent-filter> must open externally instead of failing.
        TextLinks.openUrl(app, "https://music.youtube.com/watch?v=dQw4w9WgXcQ");
        Intent externalMusic = Shadows.shadowOf(app).getNextStartedActivity();
        assertNotNull(externalMusic);
        assertNull(externalMusic.getPackage());
        assertTrue(externalMusic.hasCategory(Intent.CATEGORY_BROWSABLE));

        TextLinks.openUrl(app, "https://studio.youtube.com/channel/UC123");
        Intent externalStudio = Shadows.shadowOf(app).getNextStartedActivity();
        assertNotNull(externalStudio);
        assertNull(externalStudio.getPackage());
        assertTrue(externalStudio.hasCategory(Intent.CATEGORY_BROWSABLE));
    }

    @Test
    public void offlineStoreRespectsPauseAndDeleteInvariants() throws Exception {
        Application app = RuntimeEnvironment.getApplication();
        File root = new File(app.getCacheDir(), "offline_robo_test_" + System.nanoTime());
        OfflineStore store = new OfflineStore(root);
        try {
            SavedVideo v = new SavedVideo();
            v.videoId = "dQw4w9WgXcQ";
            v.title = "Test Video";
            v.author = "TubeTube";
            v.state = SavedVideo.DOWNLOADING;
            v.createdAt = 123456789L;
            store.put(v);

            SavedVideo loaded = store.get("dQw4w9WgXcQ");
            assertNotNull(loaded);
            assertEquals("Test Video", loaded.title);

            assertTrue(store.updateStateIfNotDone("dQw4w9WgXcQ", SavedVideo.PAUSED, null));
            // Worker must not clobber PAUSED state via putIfExistsAndNotPaused
            v.state = SavedVideo.DOWNLOADING;
            assertFalse(store.putIfExistsAndNotPaused(v));
            assertEquals(SavedVideo.PAUSED, store.get("dQw4w9WgXcQ").state);

            store.delete("dQw4w9WgXcQ");
            assertNull(store.get("dQw4w9WgXcQ"));
            assertFalse(store.putIfExistsAndNotPaused(v));
        } finally {
            store.deleteAll();
            //noinspection ResultOfMethodCallIgnored
            root.delete();
        }
    }

    @Test
    public void allOneHundredAssetsResolveAndInflateAndDecorPrefsPersist() {
        Application app = RuntimeEnvironment.getApplication();
        MobileAssetCatalog.AssetEntry[] entries = MobileAssetCatalog.allEntries();
        assertEquals(100, entries.length);

        LinkedHashSet<Integer> resIds = new LinkedHashSet<>();
        for (MobileAssetCatalog.AssetEntry entry : entries) {
            assertTrue("Missing R.drawable for " + entry.key, entry.drawableResId != 0);
            assertTrue("Duplicate R.drawable for " + entry.key, resIds.add(entry.drawableResId));
            assertNotNull("Failed to inflate drawable " + entry.key,
                    ContextCompat.getDrawable(app, entry.drawableResId));
        }
        assertEquals(100, resIds.size());

        MobileDecorPrefs.setAccentPack(app, MobileDecorPrefs.AccentPack.SHARINGAN);
        MobileDecorPrefs.setMotionLevel(app, MobileDecorPrefs.MotionLevel.SUBTLE);
        MobileDecorPrefs.setHeaderMotif(app, MobileDecorPrefs.HeaderMotif.ANBU);
        assertEquals(MobileDecorPrefs.AccentPack.SHARINGAN, MobileDecorPrefs.getAccentPack(app));
        assertEquals(MobileDecorPrefs.MotionLevel.SUBTLE, MobileDecorPrefs.getMotionLevel(app));
        assertEquals(MobileDecorPrefs.HeaderMotif.ANBU, MobileDecorPrefs.getHeaderMotif(app));

        // Every AccentPack's multi-stop banner & pill drawable must inflate cleanly.
        for (MobileDecorPrefs.AccentPack pack : MobileDecorPrefs.AccentPack.values()) {
            assertNotNull("Failed to inflate banner for " + pack.id,
                    ContextCompat.getDrawable(app, pack.bannerResId));
            assertNotNull("Failed to inflate pill for " + pack.id,
                    ContextCompat.getDrawable(app, pack.pillResId));
        }
    }

    @Test
    public void auroraMotionViewsRenderCleanlyAndStopAnimatorsWhenPaused() {
        Application app = RuntimeEnvironment.getApplication();
        Bitmap bmp = Bitmap.createBitmap(240, 96, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bmp);

        // 1. AuroraHeaderView draws cleanly across all packs & respects pause/OFF
        AuroraHeaderView aurora = new AuroraHeaderView(app);
        aurora.measure(
                View.MeasureSpec.makeMeasureSpec(240, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(96, View.MeasureSpec.EXACTLY));
        aurora.layout(0, 0, 240, 96);
        aurora.applyDecor(MobileDecorPrefs.AccentPack.PRISM, MobileDecorPrefs.MotionLevel.VIBRANT);
        aurora.draw(canvas);
        aurora.setPaused(true);
        assertFalse("AuroraHeaderView must not animate while paused", aurora.isAnimating());
        aurora.applyDecor(MobileDecorPrefs.AccentPack.AURORA, MobileDecorPrefs.MotionLevel.OFF);
        aurora.draw(canvas);
        assertFalse("AuroraHeaderView must not animate when MotionLevel is OFF", aurora.isAnimating());

        // 2. AnimatedGradientBorderDrawable draws both rounded-pill and circular modes & stops cleanly
        AnimatedGradientBorderDrawable border = new AnimatedGradientBorderDrawable(
                16f, 2f, 0xCC101826, 40, false);
        border.setBounds(0, 0, 240, 60);
        border.setPalette(MobileDecorPrefs.AccentPack.PRISM, MobileDecorPrefs.MotionLevel.VIBRANT);
        border.start();
        border.draw(canvas);
        border.stop();
        assertFalse("AnimatedGradientBorderDrawable must stop when stop() is called", border.isRunning());

        // 3. MiniEqualizerView renders active & idle states and stops cleanly when paused
        MiniEqualizerView eq = new MiniEqualizerView(app);
        eq.measure(
                View.MeasureSpec.makeMeasureSpec(32, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(24, View.MeasureSpec.EXACTLY));
        eq.layout(0, 0, 32, 24);
        eq.setPalette(MobileDecorPrefs.AccentPack.AURORA, MobileDecorPrefs.MotionLevel.VIBRANT);
        eq.setPlaying(true);
        eq.draw(canvas);
        eq.setPlaying(false);
        assertFalse("MiniEqualizerView must stop animating when paused", eq.isAnimating());
        eq.draw(canvas);

        // 4. ModernSeekBar draws 3-stop neon gradient progress + cached radial halo without error
        ModernSeekBar seek = new ModernSeekBar(app);
        seek.setMax(1000);
        seek.setProgress(420);
        seek.setSecondaryProgress(780);
        seek.measure(
                View.MeasureSpec.makeMeasureSpec(240, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(48, View.MeasureSpec.EXACTLY));
        seek.layout(0, 0, 240, 48);
        seek.refreshDecorTheme();
        seek.draw(canvas);

        bmp.recycle();
    }
}

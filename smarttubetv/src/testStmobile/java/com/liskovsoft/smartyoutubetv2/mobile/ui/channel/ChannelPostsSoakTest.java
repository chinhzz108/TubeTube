package com.liskovsoft.smartyoutubetv2.mobile.ui.channel;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;

import com.liskovsoft.smartyoutubetv2.mobile.ui.playback.MobileAudioFxController;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;
import org.robolectric.annotation.GraphicsMode;

import java.util.ArrayList;
import java.util.List;

/**
 * Robolectric long-session soak tests for Android-backed adapters and controllers:
 * - {@link ChannelPostsAdapter} deduplication and strict {@link ChannelPostsAdapter#MAX_POSTS} memory cap.
 * - {@link MobileAudioFxController} repeated session transitions, reset-to-zero, and stale detach safety.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
@GraphicsMode(GraphicsMode.Mode.LEGACY)
public class ChannelPostsSoakTest {

    @Test
    public void channelPostsAdapterDeduplicatesAndEnforcesMaxPostsCap() {
        ChannelPostsAdapter adapter = new ChannelPostsAdapter();
        for (int page = 0; page < 30; page++) {
            List<ChannelCommunityParser.CommunityPost> batch = new ArrayList<>();
            for (int i = 0; i < 20; i++) {
                // Intentional overlap across pages to verify dedup
                String id = "post_" + (page * 15 + i);
                batch.add(new ChannelCommunityParser.CommunityPost(
                        id, "Author", "", "1d ago", "Body " + id, "", "", "10", "2"));
            }
            adapter.setPosts(batch, page > 0);
            assertTrue("Adapter grew past MAX_POSTS: " + adapter.getItemCount(),
                    adapter.getItemCount() <= ChannelPostsAdapter.MAX_POSTS);
        }
        assertEquals(ChannelPostsAdapter.MAX_POSTS, adapter.getItemCount());

        // Resetting clears both list and dedup set so new channel loads cleanly
        adapter.clear();
        assertEquals(0, adapter.getItemCount());
        List<ChannelCommunityParser.CommunityPost> fresh = new ArrayList<>();
        fresh.add(new ChannelCommunityParser.CommunityPost(
                "post_0", "Author", "", "1d ago", "Reloaded", "", "", "1", "0"));
        adapter.setPosts(fresh, false);
        assertEquals(1, adapter.getItemCount());
    }

    @Test
    public void audioFxControllerSurvivesHundredSessionCyclesAndResetToZero() {
        Application app = RuntimeEnvironment.getApplication();
        MobileAudioFxController fx = MobileAudioFxController.instance(app);
        for (int cycle = 1; cycle <= 100; cycle++) {
            fx.onAudioSessionId(cycle);
            assertTrue(fx.hasActiveSession());
            fx.applyCurrentSettings();
            if (cycle % 10 == 0) {
                // AudioTrack reset emits AUDIO_SESSION_ID_UNSET (0)
                fx.onAudioSessionId(0);
                assertFalse(fx.hasActiveSession());
            }
        }
        fx.onDetachPlayer(null);
        assertFalse(fx.hasActiveSession());
    }
}

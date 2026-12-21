package com.liskovsoft.smartyoutubetv2.mobile.ui.playback;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.liskovsoft.smartyoutubetv2.common.app.models.playback.service.LiveEdgePolicy;

import org.junit.Test;

/** Unit tests for Low-Latency Live Jump, Share-at-Timestamp URLs, and Ambient Mode color extraction. */
public class LiveEdgeAndSharePolicyTest {

    @Test
    public void liveEdgePolicyComputesLowLatencyJumpAndBehindLabel() {
        long dur = 3_600_000L; // 1 hour live DVR window
        long jump = LiveEdgePolicy.computeJumpToLivePositionMs(dur);
        assertEquals(dur - LiveEdgePolicy.LOW_LATENCY_LIVE_OFFSET_MS, jump);

        assertTrue(LiveEdgePolicy.isAtLiveEdge(dur - 4_000L, dur));
        assertFalse(LiveEdgePolicy.isAtLiveEdge(dur - 45_000L, dur));
        assertEquals("TRỰC TIẾP", LiveEdgePolicy.formatLivePillLabel(dur - 3_500L, dur, "TRỰC TIẾP"));
        assertEquals("-0:45 · TRỰC TIẾP", LiveEdgePolicy.formatLivePillLabel(dur - 45_000L, dur, "TRỰC TIẾP"));
        assertEquals("-1:02:05 · LIVE", LiveEdgePolicy.formatLivePillLabel(dur - 3_725_000L, dur, "LIVE"));
    }

    @Test
    public void shareUrlPolicyHandlesTimestampCheckboxAndFormatting() {
        assertEquals("https://youtu.be/dQw4w9WgXcQ",
                ShareUrlPolicy.buildShareUrl("dQw4w9WgXcQ", 83_000L, false));
        assertEquals("https://youtu.be/dQw4w9WgXcQ?t=83",
                ShareUrlPolicy.buildShareUrl("dQw4w9WgXcQ", 83_000L, true));
        assertEquals("https://youtu.be/dQw4w9WgXcQ",
                ShareUrlPolicy.buildShareUrl("dQw4w9WgXcQ", 500L, true));
        assertEquals("1:23", ShareUrlPolicy.formatTimestamp(83_000L));
        assertEquals("1:05:09", ShareUrlPolicy.formatTimestamp(3_909_000L));
    }

    @Test
    public void ambientColorPolicyIgnoresBlackBarsAndClampsBrightColors() {
        assertEquals(AmbientColorPolicy.DEFAULT_FALLBACK_COLOR,
                AmbientColorPolicy.extractAmbientColor(new int[0]));
        int[] letterboxedBlue = new int[64];
        for (int i = 0; i < 32; i++) letterboxedBlue[i] = 0xFF000000;
        for (int i = 32; i < 64; i++) letterboxedBlue[i] = 0xFF1E90FF;
        int col = AmbientColorPolicy.extractAmbientColor(letterboxedBlue);
        int r = (col >> 16) & 0xFF;
        int g = (col >> 8) & 0xFF;
        int b = col & 0xFF;
        assertTrue(b > r && b > g);

        int mid = AmbientColorPolicy.lerpColor(0xFF000000, 0xFF64C8FF, 0.5f);
        assertEquals(0x32, (mid >> 16) & 0xFF);
        assertEquals(0x64, (mid >> 8) & 0xFF);
    }
}

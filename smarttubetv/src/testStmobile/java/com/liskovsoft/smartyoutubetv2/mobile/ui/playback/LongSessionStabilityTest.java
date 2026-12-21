package com.liskovsoft.smartyoutubetv2.mobile.ui.playback;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.liskovsoft.smartyoutubetv2.common.app.models.playback.service.LiveEdgePolicy;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.service.WatchProgressPolicy;
import com.liskovsoft.smartyoutubetv2.mobile.ui.main.AppResumeRecoveryPolicy;

import org.junit.Test;

import java.nio.charset.Charset;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Multi-hour long-session soak and regression tests covering high-churn live chat buffers,
 * 3-hour transcript prepacking & Unicode highlight safety, 10,000-frame ambient color extraction,
 * zero-copy live-chat token scanning, and 24-hour idle/multitasking recovery invariants.
 */
public class LongSessionStabilityTest {
    private static final Charset UTF_8 = Charset.forName("UTF-8");

    @Test
    public void liveChatBufferStaysStrictlyBoundedAcrossEightHourStream() {
        LiveChatBuffer buf = new LiveChatBuffer(MobileLiveChat.MAX_MESSAGES);
        // Simulate 50,000 incoming messages (~2 msgs/sec for ~7 hours) with periodic duplicates
        for (int i = 0; i < 50_000; i++) {
            LiveChatMessage msg = new LiveChatMessage("id_" + i, "User" + (i % 50), "Message #" + i, null);
            int dropped = buf.add(msg);
            assertTrue(dropped == 0 || dropped == 1);
            assertTrue("Buffer grew past cap: " + buf.size(), buf.size() <= MobileLiveChat.MAX_MESSAGES);
            // Duplicate of latest message must be ignored cleanly
            assertEquals(LiveChatBuffer.IGNORED, buf.add(msg));
        }
        assertEquals(MobileLiveChat.MAX_MESSAGES, buf.size());
        assertEquals("id_49999", buf.get(buf.size() - 1).id);
        assertEquals("id_" + (50_000 - MobileLiveChat.MAX_MESSAGES), buf.get(0).id);
        buf.clear();
        assertEquals(0, buf.size());
    }

    @Test
    public void transcriptHighlightHandlesExpandingUnicodeWithoutCrashOrHang() {
        // Turkish capital dotted 'İ' (U+0130) expands to 2 chars ("i\u0307") under toLowerCase(ROOT).
        // Previously caused IndexOutOfBoundsException or an infinite loop freezing the UI thread!
        String expanding = "\u0130\u0130\u0130\u0130\u0130 rust \u0130 test";
        int[] ranges = MobileTranscriptSheet.computeHighlightRanges(expanding, "test");
        assertEquals(2, ranges.length);
        assertTrue(ranges[0] >= 0 && ranges[1] <= expanding.length() && ranges[0] < ranges[1]);
        assertEquals("test", expanding.substring(ranges[0], ranges[1]));

        // Normal ASCII/Vietnamese multi-match highlighting
        String text = "Rust nhanh và rust nhẹ nhàng";
        int[] multi = MobileTranscriptSheet.computeHighlightRanges(text, "rust");
        assertEquals(4, multi.length);
        assertEquals(0, multi[0]);
        assertEquals(4, multi[1]);
        assertEquals("rust", text.substring(multi[2], multi[3]));

        // Edge cases: empty inputs must return empty safely
        assertEquals(0, MobileTranscriptSheet.computeHighlightRanges("", "a").length);
        assertEquals(0, MobileTranscriptSheet.computeHighlightRanges("abc", "").length);
    }

    @Test
    public void threeHourTranscriptPrepackedSearchAndBinaryLookupSoak() {
        StringBuilder vtt = new StringBuilder(180_000);
        vtt.append("WEBVTT\n\n");
        for (int i = 0; i < 2_500; i++) {
            int secTotal = i * 4;
            int h = secTotal / 3600;
            int m = (secTotal % 3600) / 60;
            int s = secTotal % 60;
            vtt.append(String.format(Locale.ROOT, "%02d:%02d:%02d.000 --> %02d:%02d:%02d.500\n", h, m, s, h, m, s));
            vtt.append("Chương ").append(i).append(" hướng dẫn lập trình Android ổn định\n\n");
        }
        List<TranscriptParser.Cue> cues = TranscriptParser.parseBytes(vtt.toString().getBytes(UTF_8));
        assertEquals(2_500, cues.size());
        byte[] prepacked = TranscriptParser.packCuesForSearch(cues);
        assertTrue(prepacked.length > 4);

        // Simulate 50 rapid keystroke filter passes reusing the same prepacked buffer
        for (int k = 0; k < 50; k++) {
            List<TranscriptParser.Cue> hits = TranscriptParser.filterPrepacked(cues, prepacked, "lap trinh 2499");
            assertEquals(1, hits.size());
            assertTrue(hits.get(0).text.contains("2499"));
        }
        // Binary search accuracy at hour 2+
        int active = TranscriptParser.findActiveIndex(cues, 2_000L * 4_000L + 100L);
        assertEquals(2_000, active);
    }

    @Test
    public void liveChatSenderByteExtractorFindsParamsInLargePayloadsWithoutOverflow() {
        StringBuilder big = new StringBuilder(130_000);
        big.append("{\"padding\":\"");
        for (int i = 0; i < 4_000; i++) {
            big.append("0123456789abcdef0123456789abcdef");
        }
        big.append("\",\"sendLiveChatMessageEndpoint\":{\"params\":\"CHAT_PARAM_OK_999\"}}");
        String extracted = MobileLiveChatSender.extractSendParamsFromBytes(big.toString().getBytes(UTF_8));
        assertEquals("CHAT_PARAM_OK_999", extracted);
        assertNull(MobileLiveChatSender.extractSendParamsFromBytes("{\"unrelated\":true}".getBytes(UTF_8)));
        assertNull(MobileLiveChatSender.extractSendParamsFromBytes(null));
        MobileLiveChatSender.trimMemory();
    }

    @Test
    public void ambientColorExtractionStaysCinemaSafeAcrossTenThousandFrames() {
        int[] pixels = new int[16 * 9];
        for (int f = 0; f < 10_000; f++) {
            int r = (f * 37) & 0xFF;
            int g = (f * 73) & 0xFF;
            int b = (f * 113) & 0xFF;
            int argb = 0xFF000000 | (r << 16) | (g << 8) | b;
            Arrays.fill(pixels, argb);
            int glow = AmbientColorPolicy.extractAmbientColor(pixels);
            assertEquals(0xFF, (glow >>> 24) & 0xFF);
            float rf = ((glow >> 16) & 0xFF) / 255f;
            float gf = ((glow >> 8) & 0xFF) / 255f;
            float bf = (glow & 0xFF) / 255f;
            float lum = 0.2126f * rf + 0.7152f * gf + 0.0722f * bf;
            assertTrue("Unsafe ambient luminance " + lum + " at frame " + f, lum <= 0.61f);
            int lerped = AmbientColorPolicy.lerpColor(glow, AmbientColorPolicy.DEFAULT_FALLBACK_COLOR, 0.5f);
            assertEquals(0xFF, (lerped >>> 24) & 0xFF);
        }
    }

    @Test
    public void twentyFourHourIdleRecoveryAndTwelveHourLivestreamInvariants() {
        // 1. Progressive Recents / Doze background durations from 30s -> 24h
        assertFalse(AppResumeRecoveryPolicy.shouldEvictIdleSockets(30_000L));
        assertTrue(AppResumeRecoveryPolicy.shouldEvictIdleSockets(90_000L));
        assertFalse(AppResumeRecoveryPolicy.shouldInvalidateFormatCache(10 * 60_000L));
        assertTrue(AppResumeRecoveryPolicy.shouldInvalidateFormatCache(16 * 60_000L));
        assertTrue(AppResumeRecoveryPolicy.shouldRefreshBrowseOnResume(25 * 60_000L, false, false));
        assertFalse(AppResumeRecoveryPolicy.shouldRefreshBrowseOnResume(25 * 60_000L, true, false));
        assertTrue(AppResumeRecoveryPolicy.shouldResetFullServiceSession(6 * 3_600_000L, false));
        // Active background audio playback must NEVER trigger destructive full session reset
        assertFalse(AppResumeRecoveryPolicy.shouldResetFullServiceSession(6 * 3_600_000L, true));
        assertTrue(AppResumeRecoveryPolicy.shouldMarkPlayerStreamStale(2 * 3_600_000L, false, false));
        assertFalse(AppResumeRecoveryPolicy.shouldMarkPlayerStreamStale(2 * 3_600_000L, false, true));

        // 2. 12-hour livestream DVR window growth: Jump-to-Live stays low-latency & non-negative
        for (long hour = 1; hour <= 12; hour++) {
            long durMs = hour * 3_600_000L;
            long target = LiveEdgePolicy.computeJumpToLivePositionMs(durMs);
            assertTrue(target > 0L && target < durMs);
            assertTrue(LiveEdgePolicy.isAtLiveEdge(target, durMs));
            String behind = LiveEdgePolicy.formatLivePillLabel(durMs - 95_000L, durMs, "LIVE");
            assertNotNull(behind);
            assertTrue(behind.startsWith("-1:35"));
        }

        // 3. Multi-hour watch progress resume checkpoints stay stable across a 4-hour video
        long fourHours = 4L * 3_600_000L;
        for (long pos = 15_000L; pos < fourHours - 60_000L; pos += 10L * 60_000L) {
            WatchProgressPolicy.SaveAction action = WatchProgressPolicy.classifySave(
                    pos, fourHours, false, false, true, true);
            assertEquals(WatchProgressPolicy.SaveAction.SAVE_IN_PROGRESS, action);
            // Cold reopen applies 2s dialogue context rewind past 15s
            long coldResumed = WatchProgressPolicy.resolveResumePositionMs(
                    pos, fourHours, 1_000L, 0, 0f, fourHours, false, false, false, 2_000L);
            assertEquals(pos - WatchProgressPolicy.COLD_RESUME_REWIND_MS, coldResumed);
            // Same-session reload (rotation / stall recovery) resumes at the exact millisecond
            long sameSessionResumed = WatchProgressPolicy.resolveResumePositionMs(
                    pos, fourHours, 1_000L, 0, 0f, fourHours, false, false, true, 2_000L);
            assertEquals(pos, sameSessionResumed);
        }
    }
}

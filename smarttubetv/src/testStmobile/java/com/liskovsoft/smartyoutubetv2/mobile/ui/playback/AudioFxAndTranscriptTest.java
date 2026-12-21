package com.liskovsoft.smartyoutubetv2.mobile.ui.playback;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.liskovsoft.smartyoutubetv2.mobile.ui.dialogs.CommentSortPolicy;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Unit tests for AudioFX Equalizer/Stable Volume, TranscriptParser, and CommentSortPolicy/Queue. */
public class AudioFxAndTranscriptTest {

    @Test
    public void audioFxPolicyMapsPresetsAndInterpolatesHardwareBands() {
        int[] bass = AudioFxPolicy.presetLevelsMb(AudioFxPolicy.PRESET_BASS_BOOST);
        assertEquals(AudioFxPolicy.BAND_COUNT, bass.length);
        assertTrue(bass[0] > bass[4]);

        short[] mapped10 = AudioFxPolicy.mapToDeviceBands(bass, 10, (short) -1000, (short) 1000);
        assertEquals(10, mapped10.length);
        assertEquals(bass[0], mapped10[0]);
        assertEquals(bass[4], mapped10[9]);

        assertEquals("+4.5 dB", AudioFxPolicy.formatDb(450));
        assertEquals("-2.0 dB", AudioFxPolicy.formatDb(-200));
        assertEquals("0.0 dB", AudioFxPolicy.formatDb(0));
    }

    @Test
    public void transcriptParserHandlesAllFormatsAndVietnameseSearch() {
        String xml = "<transcript><text start=\"1.5\" dur=\"2.0\">Xin chào &amp;#39;bạn&amp;#39;</text>"
                + "<text start=\"10.0\" dur=\"3.0\">Học lập trình Rust</text></transcript>";
        List<TranscriptParser.Cue> cues = TranscriptParser.parse(xml);
        assertEquals(2, cues.size());
        assertEquals(1500L, cues.get(0).startMs);
        assertEquals("Xin chào 'bạn'", cues.get(0).text);
        assertEquals(0, TranscriptParser.findActiveIndex(cues, 2000L));
        assertEquals(1, TranscriptParser.findActiveIndex(cues, 11000L));

        List<TranscriptParser.Cue> hits = TranscriptParser.filterByQuery(cues, "lap trinh");
        assertEquals(1, hits.size());
        assertEquals("Học lập trình Rust", hits.get(0).text);

        String vtt = "WEBVTT\n\n00:01:02.500 --> 00:01:05.000\n<b>First</b> line\n";
        List<TranscriptParser.Cue> vttCues = TranscriptParser.parse(vtt);
        assertEquals(1, vttCues.size());
        assertEquals(62_500L, vttCues.get(0).startMs);
        assertEquals("First line", vttCues.get(0).text);

        String json3 = "{\"events\":[{\"tStartMs\":5000,\"segs\":[{\"utf8\":\"Hello \"},{\"utf8\":\"world\"}]}]}";
        List<TranscriptParser.Cue> jCues = TranscriptParser.parse(json3);
        assertEquals(1, jCues.size());
        assertEquals("Hello world", jCues.get(0).text);
    }

    @Test
    public void commentSortPolicyExtractsTokensBadgesAndTracksQueueMove() {
        String next = "{\"sortFilterSubMenuRenderer\":{\"subMenuItems\":["
                + "{\"continuationCommand\":{\"token\":\"TOP_1\"}},"
                + "{\"continuationCommand\":{\"token\":\"NEW_2\"}}]}}";
        String[] tokens = CommentSortPolicy.extractSortTokens(next);
        assertEquals("TOP_1", tokens[0]);
        assertEquals("NEW_2", tokens[1]);

        CommentSortPolicy.RichBadge b1 = CommentSortPolicy.detectBadges("{\"pinnedCommentBadge\":{},\"creatorHeart\":{}}");
        assertTrue(b1.pinned);
        assertTrue(b1.hearted);
        CommentSortPolicy.RichBadge b2 = CommentSortPolicy.detectBadges("{\"text\":\"plain\"}");
        assertFalse(b2.pinned);
        assertFalse(b2.hearted);

        List<String> q = new ArrayList<>(Arrays.asList("A", "B", "C", "D"));
        int cur = CommentSortPolicy.moveAndTrackCurrent(q, 1, 3, 0); // move D before A, current B shifts 1 -> 2
        assertEquals(Arrays.asList("D", "A", "B", "C"), q);
        assertEquals(2, cur);
        int cur2 = CommentSortPolicy.moveAndTrackCurrent(q, cur, 2, 0); // move active B to top
        assertEquals(0, cur2);
    }
}

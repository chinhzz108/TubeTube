package com.liskovsoft.smartyoutubetv2.mobile.ui.browse;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.service.WatchProgressPolicy;
import com.liskovsoft.smartyoutubetv2.mobile.ui.channel.ChannelCommunityParser;

import org.junit.Test;

import java.nio.charset.Charset;
import java.util.Arrays;
import java.util.List;

/** Unit tests for Inline Previews, History Filter, Community Posts parser, and Incognito flag. */
public class BrowseAndCommunityPoliciesTest {

    @Test
    public void inlinePreviewPolicyRespectsWifiAndDataSaver() {
        assertFalse(InlinePreviewPolicy.shouldAutoPreview(InlinePreviewPolicy.MODE_OFF, false, false, true, false, false));
        assertTrue(InlinePreviewPolicy.shouldAutoPreview(InlinePreviewPolicy.MODE_WIFI_ONLY, false, false, true, false, false));
        assertFalse(InlinePreviewPolicy.shouldAutoPreview(InlinePreviewPolicy.MODE_WIFI_ONLY, true, false, true, false, false));
        assertFalse(InlinePreviewPolicy.shouldAutoPreview(InlinePreviewPolicy.MODE_WIFI_ONLY, false, true, true, false, false));
        assertTrue(InlinePreviewPolicy.shouldAutoPreview(InlinePreviewPolicy.MODE_ALWAYS, true, false, true, false, false));
        assertFalse(InlinePreviewPolicy.shouldAutoPreview(InlinePreviewPolicy.MODE_ALWAYS, true, true, true, false, false));
        assertFalse(InlinePreviewPolicy.shouldAutoPreview(InlinePreviewPolicy.MODE_ALWAYS, false, false, false, false, false));
        assertFalse(InlinePreviewPolicy.shouldAutoPreview(InlinePreviewPolicy.MODE_ALWAYS, false, false, true, true, false));
    }

    @Test
    public void historyFilterMatchesVietnameseTitlesAndChannelsWithoutDiacritics() {
        Video v1 = new Video();
        v1.title = "Nhạc Lofi Chill Đêm Khuya";
        v1.author = "Lofi Studio";
        Video v2 = new Video();
        v2.title = "Hướng dẫn lập trình Rust";
        v2.author = "Tech Việt";

        List<Video> hits = HistoryFilterPolicy.filter(Arrays.asList(v1, v2), "nhac khuya");
        assertEquals(1, hits.size());
        assertEquals(v1, hits.get(0));

        List<Video> authorHits = HistoryFilterPolicy.filter(Arrays.asList(v1, v2), "tech viet");
        assertEquals(1, authorHits.size());
        assertEquals(v2, authorHits.get(0));
    }

    @Test
    public void communityParserExtractsPostsPollsImagesAndNextToken() {
        String sample = "{\"items\":[{\"backstagePostRenderer\":{"
                + "\"postId\":\"P1\","
                + "\"authorText\":{\"runs\":[{\"text\":\"Kakashi Dev\"}]},"
                + "\"authorThumbnail\":{\"thumbnails\":[{\"url\":\"//yt3.ggpht.com/a.jpg\"}]},"
                + "\"publishedTimeText\":{\"runs\":[{\"text\":\"2 hours ago\"}]},"
                + "\"contentText\":{\"runs\":[{\"text\":\"Bản cập nhật mới đã lên sóng!\"}]},"
                + "\"voteCount\":{\"simpleText\":\"999\"},"
                + "\"backstageAttachment\":{\"pollRenderer\":{\"choices\":[{\"text\":{\"runs\":[{\"text\":\"Có\"}]}},{\"text\":{\"runs\":[{\"text\":\"Không\"}]}}],\"totalVotes\":{\"simpleText\":\"1.5K votes\"}}}"
                + "}},{\"continuationItemRenderer\":{\"continuationEndpoint\":{\"continuationCommand\":{\"token\":\"NEXT_POSTS\"}}}}]}";
        ChannelCommunityParser.ParsedPage page = ChannelCommunityParser.parseBytes(
                sample.getBytes(Charset.forName("UTF-8")));
        assertEquals("NEXT_POSTS", page.nextToken);
        assertEquals(1, page.posts.size());
        ChannelCommunityParser.CommunityPost p = page.posts.get(0);
        assertEquals("P1", p.postId);
        assertEquals("Kakashi Dev", p.author);
        assertEquals("https://yt3.ggpht.com/a.jpg", p.avatarUrl);
        assertEquals("Bản cập nhật mới đã lên sóng!", p.content);
        assertEquals("999", p.likeCount);
        assertTrue(p.pollText.contains("• Có"));
        assertTrue(p.pollText.contains("1.5K votes"));
    }

    @Test
    public void incognitoFlagDefaultsFalseAndTogglesCleanly() {
        try {
            WatchProgressPolicy.setIncognitoActive(false);
            assertFalse(WatchProgressPolicy.isIncognitoActive());
            WatchProgressPolicy.setIncognitoActive(true);
            assertTrue(WatchProgressPolicy.isIncognitoActive());
        } finally {
            WatchProgressPolicy.setIncognitoActive(false);
        }
    }
}

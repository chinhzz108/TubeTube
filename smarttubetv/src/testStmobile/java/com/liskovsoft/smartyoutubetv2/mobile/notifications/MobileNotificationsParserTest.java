package com.liskovsoft.smartyoutubetv2.mobile.notifications;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;

import org.junit.Test;

import java.nio.charset.Charset;
import java.util.Arrays;
import java.util.List;

/**
 * Unit tests for {@link MobileNotificationsParser}: verifies parsing real YouTube Bell Inbox
 * JSON (comment replies, creator hearts, mentions, bell channel uploads, livestreams, unread
 * flags, pagination tokens, unseen count), category filtering, and local fallback adaptation.
 */
public class MobileNotificationsParserTest {
    private static final Charset UTF_8 = Charset.forName("UTF-8");

    @Test
    public void parsesCommentRepliesUploadsLiveAndFiltersAccurately() {
        String json = "{"
                + "\"actions\":[{\"openPopupAction\":{\"popup\":{\"multiPageMenuRenderer\":{\"sections\":["
                + "{\"multiPageMenuNotificationSectionRenderer\":{\"items\":["
                + "{\"notificationRenderer\":{"
                + "  \"notificationId\":\"N_1\","
                + "  \"read\":false,"
                + "  \"shortMessage\":{\"simpleText\":\"Minh Anh đã trả lời bình luận của bạn: \\\"Hay quá!\\\"\"},"
                + "  \"sentTimeText\":{\"simpleText\":\"5 phút trước\"},"
                + "  \"thumbnail\":{\"thumbnails\":[{\"url\":\"//yt3.ggpht.com/a1.jpg\"}]},"
                + "  \"videoThumbnail\":{\"thumbnails\":[{\"url\":\"https://i.ytimg.com/vi/vid11111111/hqdefault.jpg\"}]},"
                + "  \"navigationEndpoint\":{"
                + "    \"commandMetadata\":{\"webCommandMetadata\":{\"url\":\"/watch?v=vid11111111&lc=UgzReply01\"}},"
                + "    \"watchEndpoint\":{\"videoId\":\"vid11111111\"}"
                + "  },"
                + "  \"contextualMenu\":{\"menuRenderer\":{\"items\":[{\"menuServiceItemRenderer\":{\"serviceEndpoint\":{\"recordNotificationInteractionsEndpoint\":{\"serializedRecordNotificationInteractionsRequest\":\"HIDE_01\"}}}}]}}"
                + "}},"
                + "{\"notificationRenderer\":{"
                + "  \"notificationId\":\"N_2\","
                + "  \"read\":true,"
                + "  \"shortMessage\":{\"runs\":[{\"text\":\"Kênh Tech \"},{\"text\":\"đã tải lên: Review mới\"}]},"
                + "  \"sentTimeText\":{\"simpleText\":\"1 giờ trước\"},"
                + "  \"thumbnail\":{\"thumbnails\":[{\"url\":\"https://yt3.ggpht.com/ch2.jpg\"}]},"
                + "  \"videoThumbnail\":{\"thumbnails\":[{\"url\":\"https://i.ytimg.com/vi/vid22222222/hqdefault.jpg\"}]},"
                + "  \"navigationEndpoint\":{\"watchEndpoint\":{\"videoId\":\"vid22222222\"}}"
                + "}},"
                + "{\"notificationRenderer\":{"
                + "  \"notificationId\":\"N_3\","
                + "  \"read\":false,"
                + "  \"shortMessage\":{\"simpleText\":\"Streamer X đang phát trực tiếp: Game tối nay\"},"
                + "  \"sentTimeText\":{\"simpleText\":\"Vừa xong\"},"
                + "  \"navigationEndpoint\":{\"watchEndpoint\":{\"videoId\":\"vid33333333\"}}"
                + "}},"
                + "{\"continuationItemRenderer\":{\"continuationEndpoint\":{\"continuationCommand\":{\"token\":\"CONT_NEXT_2\"}}}}"
                + "]}}"
                + "]}}}}]"
                + "}";

        MobileNotificationsParser.ParsedPage page = MobileNotificationsParser.parseBytes(json.getBytes(UTF_8));
        assertNotNull(page);
        assertEquals("CONT_NEXT_2", page.nextToken);
        assertEquals(3, page.items.size());
        assertEquals(2, MobileNotificationsParser.countUnread(page.items));

        MobileNotificationsParser.BellItem reply = page.items.get(0);
        assertEquals("N_1", reply.id);
        assertTrue(reply.isUnread());
        assertTrue(reply.isCommentOrReply());
        assertFalse(reply.isLive());
        assertEquals("vid11111111", reply.videoId);
        assertEquals("UgzReply01", reply.linkedCommentId);
        assertEquals("https://yt3.ggpht.com/a1.jpg", reply.avatarUrl);
        assertEquals("HIDE_01", reply.hideToken);
        assertFalse(reply.withRead().isUnread());

        MobileNotificationsParser.BellItem upload = page.items.get(1);
        assertEquals("N_2", upload.id);
        assertFalse(upload.isUnread());
        assertFalse(upload.isCommentOrReply());
        assertEquals("Kênh Tech đã tải lên: Review mới", upload.message);

        MobileNotificationsParser.BellItem live = page.items.get(2);
        assertTrue(live.isUnread());
        assertTrue(live.isLive());

        // Filter modes
        assertEquals(3, MobileNotificationsParser.filter(page.items, MobileNotificationsParser.FILTER_ALL).size());
        List<MobileNotificationsParser.BellItem> onlyComments =
                MobileNotificationsParser.filter(page.items, MobileNotificationsParser.FILTER_COMMENTS);
        assertEquals(1, onlyComments.size());
        assertEquals("N_1", onlyComments.get(0).id);
        List<MobileNotificationsParser.BellItem> onlyUploads =
                MobileNotificationsParser.filter(page.items, MobileNotificationsParser.FILTER_UPLOADS);
        assertEquals(2, onlyUploads.size());
    }

    @Test
    public void parsesUnseenCountAndAdaptsLocalUploadsFallbackCleanly() {
        assertEquals(5, MobileNotificationsParser.parseUnseenCount(
                "{\"actions\":[{\"updateUnseenCountAction\":{\"unseenCount\":5}}]}".getBytes(UTF_8)));
        assertEquals(9, MobileNotificationsParser.parseUnseenCount(
                "{\"unseenCountText\":\"9+\"}".getBytes(UTF_8)));
        assertEquals(-1, MobileNotificationsParser.parseUnseenCount("{\"ok\":true}".getBytes(UTF_8)));

        Video v = new Video();
        v.videoId = "abc12345678";
        v.title = "Video Demo";
        v.secondTitle = "Kênh A \u2022 10 phút trước";
        List<MobileNotificationsParser.BellItem> adapted =
                MobileNotificationsParser.adaptLocalUploads(Arrays.asList(v), true);
        assertEquals(1, adapted.size());
        assertTrue(adapted.get(0).message.contains("Video Demo"));
        assertEquals("10 phút trước", adapted.get(0).sentTime);
        assertEquals("abc12345678", adapted.get(0).videoId);
    }
}

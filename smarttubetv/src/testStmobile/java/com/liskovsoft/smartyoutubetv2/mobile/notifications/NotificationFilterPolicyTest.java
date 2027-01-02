package com.liskovsoft.smartyoutubetv2.mobile.notifications;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.liskovsoft.smartyoutubetv2.mobile.ui.prefs.MobileNotificationPrefs;

import org.junit.Test;

import java.nio.charset.Charset;

/**
 * Unit tests for {@link NotificationFilterPolicy} and spam/Shorts flagging in
 * {@link MobileNotificationsParser}, ensuring merely subscribing to a channel (without enabling
 * the bell) or receiving YouTube algorithmic recommendations never spams push notifications.
 */
public class NotificationFilterPolicyTest {
    private static final Charset UTF_8 = Charset.forName("UTF-8");

    private static MobileNotificationsParser.BellItem item(
            String id, String msg, String sentTime, String videoId, int flags) {
        return new MobileNotificationsParser.BellItem(
                id, msg, sentTime, "", "", videoId, "", "UC_TEST", "", flags);
    }

    @Test
    public void bellOnlyModeBlocksNonBellSubscriptionsRecommendedSpamShortsAndStaleItems() {
        MobileNotificationsParser.BellItem normalUpload = item(
                "U1", "Kênh A đã tải lên: Video mới", "5 phút trước", "vid11111111",
                MobileNotificationsParser.FLAG_UNREAD);
        MobileNotificationsParser.BellItem commentReply = item(
                "C1", "Minh đã trả lời bình luận của bạn", "2 phút trước", "vid22222222",
                MobileNotificationsParser.FLAG_UNREAD | MobileNotificationsParser.FLAG_COMMENT);
        MobileNotificationsParser.BellItem recommended = item(
                "R1", "Đề xuất cho bạn: Video hot hôm nay", "10 phút trước", "vid33333333",
                MobileNotificationsParser.FLAG_UNREAD | MobileNotificationsParser.FLAG_RECOMMENDED);
        MobileNotificationsParser.BellItem shorts = item(
                "S1", "Kênh B đã tải lên #shorts", "3 phút trước", "vid44444444",
                MobileNotificationsParser.FLAG_UNREAD | MobileNotificationsParser.FLAG_SHORTS);
        MobileNotificationsParser.BellItem stale = item(
                "O1", "Kênh C đã tải lên: Video cũ", "3 ngày trước", "vid55555555",
                MobileNotificationsParser.FLAG_UNREAD);

        int bellOnly = MobileNotificationPrefs.MODE_BELL_ONLY;
        // Subscribed channel WITHOUT bell on "All" -> MUST NOT push!
        assertFalse(NotificationFilterPolicy.shouldPushBellItem(bellOnly, normalUpload, Boolean.FALSE));
        assertFalse(NotificationFilterPolicy.shouldPushBellItem(bellOnly, normalUpload, null));
        // Explicitly belled channel -> pushes cleanly!
        assertTrue(NotificationFilterPolicy.shouldPushBellItem(bellOnly, normalUpload, Boolean.TRUE));
        // Comment replies always push in Bell-Only mode regardless of channel bell state
        assertTrue(NotificationFilterPolicy.shouldPushBellItem(bellOnly, commentReply, Boolean.FALSE));
        // Recommended spam, Shorts, and stale (>1 day old) items NEVER push even if bell=All
        assertFalse(NotificationFilterPolicy.shouldPushBellItem(bellOnly, recommended, Boolean.TRUE));
        assertFalse(NotificationFilterPolicy.shouldPushBellItem(bellOnly, shorts, Boolean.TRUE));
        assertFalse(NotificationFilterPolicy.shouldPushBellItem(bellOnly, stale, Boolean.TRUE));

        // Comments-Only mode blocks ALL upload pushes, allows only comment replies
        int commentsOnly = MobileNotificationPrefs.MODE_COMMENTS_ONLY;
        assertFalse(NotificationFilterPolicy.shouldPushBellItem(commentsOnly, normalUpload, Boolean.TRUE));
        assertTrue(NotificationFilterPolicy.shouldPushBellItem(commentsOnly, commentReply, Boolean.FALSE));

        // Off mode blocks everything
        assertFalse(NotificationFilterPolicy.shouldPushBellItem(MobileNotificationPrefs.MODE_OFF, commentReply, Boolean.TRUE));
    }

    @Test
    public void resolveBellIsAllDefendsAgainstMediaServiceCoreLikeCountFalsePositive() {
        // Explicit user choice in TubeTube always wins
        assertTrue(NotificationFilterPolicy.resolveBellIsAll(Boolean.TRUE, 1, false, true, false, false));
        assertFalse(NotificationFilterPolicy.resolveBellIsAll(Boolean.FALSE, -1, true, false, false, false));

        // Channel in MediaServiceCore group 1001 with likeCount == -1 -> explicitly belled in app
        assertTrue(NotificationFilterPolicy.resolveBellIsAll(null, -1, true, false, false, false));

        // Channel in MediaServiceCore group 1001 with likeCount >= 1 (merely liked a video!)
        // MUST return false even though NotificationStateImplWrapper falsely sets state0Selected=true!
        assertFalse(NotificationFilterPolicy.resolveBellIsAll(null, 1, true, false, false, false));
        assertFalse(NotificationFilterPolicy.resolveBellIsAll(null, 6, true, false, false, false));

        // Channel NOT in local group 1001: server states are authoritative
        // Personalized selected (default when user clicks Subscribe) -> false
        assertFalse(NotificationFilterPolicy.resolveBellIsAll(null, Integer.MIN_VALUE, false, true, false, false));
        // None selected -> false
        assertFalse(NotificationFilterPolicy.resolveBellIsAll(null, Integer.MIN_VALUE, false, false, true, true));
        // Server All (flipped state2 to true after reading state0) -> true
        assertTrue(NotificationFilterPolicy.resolveBellIsAll(null, Integer.MIN_VALUE, false, false, false, true));
    }

    @Test
    public void parserDetectsRecommendedSpamAndShortsInJavaFallback() {
        String json = "{"
                + "\"items\":["
                + "{\"notificationRenderer\":{"
                + "  \"notificationId\":\"REC1\","
                + "  \"read\":false,"
                + "  \"shortMessage\":{\"simpleText\":\"Vì bạn đã xem kênh này: Video gợi ý\"},"
                + "  \"sentTimeText\":{\"simpleText\":\"15 phút trước\"},"
                + "  \"navigationEndpoint\":{\"watchEndpoint\":{\"videoId\":\"rec11111111\"}}"
                + "}},"
                + "{\"notificationRenderer\":{"
                + "  \"notificationId\":\"SH1\","
                + "  \"read\":false,"
                + "  \"shortMessage\":{\"simpleText\":\"Kênh X đã tải lên: Clip ngắn\"},"
                + "  \"sentTimeText\":{\"simpleText\":\"5 phút trước\"},"
                + "  \"navigationEndpoint\":{\"reelWatchEndpoint\":{\"videoId\":\"sh111111111\"}}"
                + "}}"
                + "]}";
        MobileNotificationsParser.ParsedPage page = MobileNotificationsParser.parseBytes(json.getBytes(UTF_8));
        assertTrue(page.items.get(0).isRecommendedOrSpam());
        assertFalse(NotificationFilterPolicy.shouldShowInInbox(
                MobileNotificationPrefs.MODE_BELL_ONLY, page.items.get(0), false));
        assertTrue(page.items.get(1).isShorts());
        assertFalse(NotificationFilterPolicy.shouldShowInInbox(
                MobileNotificationPrefs.MODE_BELL_ONLY, page.items.get(1), true));
    }
}

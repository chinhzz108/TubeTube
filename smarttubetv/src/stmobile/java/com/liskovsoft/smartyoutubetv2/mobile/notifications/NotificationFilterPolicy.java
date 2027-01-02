package com.liskovsoft.smartyoutubetv2.mobile.notifications;

import androidx.annotation.Nullable;

import com.liskovsoft.smartyoutubetv2.mobile.nativecore.TubeTubeRustBridge;
import com.liskovsoft.smartyoutubetv2.mobile.ui.prefs.MobileNotificationPrefs;

/**
 * Pure JVM policy deciding which YouTube Bell Inbox items and subscription fallback uploads are
 * worthy of pushing to the Android status bar or displaying in the in-app Notifications tab.
 *
 * <p>Prevents notification spam from:
 * <ul>
 *   <li>Channels the user merely subscribed to without turning on the bell ("All").</li>
 *   <li>YouTube algorithmic "Recommended / For you / Trending / Community post" alerts.</li>
 *   <li>Shorts upload pushes and stale backlog items older than ~24 hours.</li>
 *   <li>Burst floods after waking from Doze / reconnecting (capped at {@value #MAX_PUSH_PER_POLL}).</li>
 * </ul>
 */
public final class NotificationFilterPolicy {
    /** Hard cap on how many push notifications can be posted in a single 30-min poll cycle. */
    public static final int MAX_PUSH_PER_POLL = 3;

    /** Hard cap on metadata lookups per poll cycle when verifying Bell="All" status. */
    public static final int MAX_BELL_CHECKS_PER_POLL = 8;

    private NotificationFilterPolicy() {}

    /**
     * Evaluates whether a real YouTube Bell Inbox item should trigger an Android push notification
     * under the user's selected {@code mode}.
     *
     * @param mode            one of {@link MobileNotificationPrefs#MODE_OFF}, {@code MODE_BELL_ONLY},
     *                        {@code MODE_COMMENTS_ONLY}, {@code MODE_ALL_SUBSCRIPTIONS}.
     * @param item            parsed Bell notification item.
     * @param channelBellAll  {@code Boolean.TRUE} if the item's channel has its bell explicitly on
     *                        "All", {@code Boolean.FALSE} if Personalized/None/unsubscribed, or
     *                        {@code null} if unknown (only consulted for non-comment items in
     *                        {@code MODE_BELL_ONLY}).
     */
    public static boolean shouldPushBellItem(
            int mode,
            @Nullable MobileNotificationsParser.BellItem item,
            @Nullable Boolean channelBellAll) {
        if (mode == MobileNotificationPrefs.MODE_OFF || item == null || !item.isUnread()) {
            return false;
        }
        if (isStaleForPush(item.sentTime)) {
            return false;
        }
        if (item.isCommentOrReply()) {
            return true;
        }
        if (mode == MobileNotificationPrefs.MODE_COMMENTS_ONLY) {
            return false;
        }
        // Never push algorithmic "Recommended / For you / Trending / Community post" or Shorts spam.
        if (item.isRecommendedOrSpam() || item.isShorts()) {
            return false;
        }
        if (item.videoId.isEmpty()) {
            return false;
        }
        if (mode == MobileNotificationPrefs.MODE_BELL_ONLY) {
            // Strict bell-only: only push uploads/livestreams when channel bell is confirmed "All".
            return Boolean.TRUE.equals(channelBellAll);
        }
        // MODE_ALL_SUBSCRIPTIONS (explicit user opt-in)
        return true;
    }

    /**
     * Decides whether a Bell Inbox item should be shown inside the in-app Notifications tab.
     * Hides algorithmic recommended/spam items in Bell-Only and Comments-Only modes, and hides
     * Shorts items whenever {@code hideShorts} is enabled.
     */
    public static boolean shouldShowInInbox(
            int mode,
            @Nullable MobileNotificationsParser.BellItem item,
            boolean hideShorts) {
        if (item == null) {
            return false;
        }
        if (hideShorts && item.isShorts()) {
            return false;
        }
        if (item.isCommentOrReply()) {
            return true;
        }
        if (mode == MobileNotificationPrefs.MODE_COMMENTS_ONLY) {
            return false;
        }
        if (item.isRecommendedOrSpam() && mode != MobileNotificationPrefs.MODE_ALL_SUBSCRIPTIONS) {
            return false;
        }
        return true;
    }

    /**
     * Returns {@code true} if the notification's relative timestamp indicates it is old backlog
     * (&ge; 1 day old) and should NOT fire a noisy push notification on the status bar.
     */
    public static boolean isStaleForPush(@Nullable String sentTime) {
        if (sentTime == null || sentTime.isEmpty()) {
            return false;
        }
        String f = TubeTubeRustBridge.foldText(sentTime);
        return containsWordOrToken(f, "ngay")
                || containsWordOrToken(f, "tuan")
                || containsWordOrToken(f, "thang")
                || containsWordOrToken(f, "nam")
                || containsWordOrToken(f, "day")
                || containsWordOrToken(f, "days")
                || containsWordOrToken(f, "week")
                || containsWordOrToken(f, "weeks")
                || containsWordOrToken(f, "month")
                || containsWordOrToken(f, "months")
                || containsWordOrToken(f, "year")
                || containsWordOrToken(f, "years");
    }

    /**
     * Pure-Java / Rust-aligned heuristic matching YouTube's non-bell algorithmic / promotional /
     * community-post spam notifications in both Vietnamese and English.
     */
    public static boolean isRecommendedOrSpamMessage(@Nullable String foldedAsciiMessage) {
        if (foldedAsciiMessage == null || foldedAsciiMessage.isEmpty()) {
            return false;
        }
        return foldedAsciiMessage.contains("de xuat")
                || foldedAsciiMessage.contains("danh cho ban")
                || foldedAsciiMessage.contains("vi ban da xem")
                || foldedAsciiMessage.contains("co the ban thich")
                || foldedAsciiMessage.contains("goi y cho ban")
                || foldedAsciiMessage.contains("thinh hanh")
                || foldedAsciiMessage.contains("kham pha")
                || foldedAsciiMessage.contains("ban da bo lo")
                || foldedAsciiMessage.contains("tong hop")
                || foldedAsciiMessage.contains("bai dang")
                || foldedAsciiMessage.contains("cong dong")
                || foldedAsciiMessage.contains("da chia se bai dang")
                || foldedAsciiMessage.contains("recommended")
                || foldedAsciiMessage.contains("for you")
                || foldedAsciiMessage.contains("because you watched")
                || foldedAsciiMessage.contains("you might like")
                || foldedAsciiMessage.contains("suggested for you")
                || foldedAsciiMessage.contains("trending")
                || foldedAsciiMessage.contains("you missed")
                || foldedAsciiMessage.contains("popular now")
                || foldedAsciiMessage.contains("shared a post")
                || foldedAsciiMessage.contains("community post")
                || foldedAsciiMessage.contains("digest");
    }

    /**
     * Evaluates whether a channel's bell is genuinely set to "All" while defending against
     * upstream MediaServiceCore's {@code NotificationStorage.setLike()} quirk (which inserts a
     * channel into group {@code 1001} with {@code likeCount >= 1} after liking just 1 video and
     * causes {@code NotificationStateImplWrapper} to falsely claim Bell="All").
     *
     * @param explicitUserPref   explicit per-channel choice recorded in TubeTube ({@code true}=All,
     *                           {@code false}=Personalized/None/unsubscribed, {@code null}=unknown)
     * @param storageLikeCount   {@code ItemGroup.Item.getLikeCount()} in MediaServiceCore group
     *                           {@code "1001"}, or {@link Integer#MIN_VALUE} if not present
     * @param state0Selected     result of {@code states.get(0).isSelected()} (only trusted when
     *                           {@code storageLikeCount == Integer.MIN_VALUE})
     * @param state1Selected     result of {@code states.get(1).isSelected()} (Personalized)
     * @param state2SelectedBefore result of {@code states.get(2).isSelected()} BEFORE querying state 0
     * @param state2SelectedAfter  result of {@code states.get(2).isSelected()} AFTER querying state 0
     */
    public static boolean resolveBellIsAll(
            @Nullable Boolean explicitUserPref,
            int storageLikeCount,
            boolean state0Selected,
            boolean state1Selected,
            boolean state2SelectedBefore,
            boolean state2SelectedAfter) {
        if (explicitUserPref != null) {
            return explicitUserPref;
        }
        if (storageLikeCount == -1) {
            // Explicitly set to Bell="All" inside SmartTube/TubeTube (NotificationStorage.addChannel).
            return true;
        }
        if (storageLikeCount >= 0) {
            // Entry exists ONLY because the user liked >=1 video on this channel (NOT because they
            // enabled the bell!). NotificationStateImplWrapper falsely returns true for index 0 here.
            return false;
        }
        // Channel is not in local NotificationStorage at all: YouTube server state is authoritative.
        if (state1Selected || state2SelectedBefore) {
            return false;
        }
        return state0Selected || state2SelectedAfter;
    }

    private static boolean containsWordOrToken(String text, String token) {
        int idx = text.indexOf(token);
        while (idx >= 0) {
            boolean leftOk = idx == 0 || !Character.isLetter(text.charAt(idx - 1));
            int end = idx + token.length();
            boolean rightOk = end == text.length() || !Character.isLetter(text.charAt(end));
            if (leftOk && rightOk) {
                return true;
            }
            idx = text.indexOf(token, idx + 1);
        }
        return false;
    }
}

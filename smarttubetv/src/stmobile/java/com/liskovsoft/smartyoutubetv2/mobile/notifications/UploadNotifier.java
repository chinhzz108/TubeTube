package com.liskovsoft.smartyoutubetv2.mobile.notifications;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.text.TextUtils;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;

import com.liskovsoft.mediaserviceinterfaces.data.MediaItem;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.liskovsoft.smartyoutubetv2.tv.ui.main.SplashActivity;

import java.util.ArrayList;
import java.util.List;

/**
 * Posts status-bar / lock-screen notifications for new subscription uploads (Part 2 — push).
 *
 * New uploads are bundled under an Android notification group: one child per video (tap opens
 * that video) plus a group summary. stmobile-only; reuses the same {@link NotificationChannel} /
 * {@link NotificationCompat} primitives as {@code common}'s notification code, but lives in the
 * flavor so shared code stays untouched.
 *
 * Tapping a child routes through {@link SplashActivity} with a {@code watch?v=} VIEW intent — the
 * existing external-intent path ({@code SplashPresenter} → {@code IntentExtractor.extractVideoId})
 * opens the video in the phone player, so no new routing code is needed.
 */
public final class UploadNotifier {
    private static final String CHANNEL_ID = "uploads";
    private static final String GROUP_KEY = "com.liskovsoft.smartyoutubetv2.mobile.UPLOADS";
    /** Fixed id for the group-summary notification (kept clear of any per-video id). */
    private static final int SUMMARY_ID = 1;
    private static final int MAX_CHILDREN_PER_BATCH = NotificationFilterPolicy.MAX_PUSH_PER_POLL;

    private UploadNotifier() {}

    /** Clears only TubeTube's upload/bell notifications (never touches media playback or download notifications). */
    public static void cancelUploadNotifications(Context context) {
        if (context == null) {
            return;
        }
        try {
            NotificationManagerCompat compat = NotificationManagerCompat.from(context);
            compat.cancel(SUMMARY_ID);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
                if (nm != null) {
                    android.service.notification.StatusBarNotification[] active = nm.getActiveNotifications();
                    if (active != null) {
                        for (android.service.notification.StatusBarNotification sbn : active) {
                            Notification n = sbn.getNotification();
                            if (n == null) continue;
                            boolean sameChannel = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                                    && CHANNEL_ID.equals(n.getChannelId());
                            boolean sameGroup = GROUP_KEY.equals(n.getGroup());
                            if (sameChannel || sameGroup || sbn.getId() == SUMMARY_ID) {
                                nm.cancel(sbn.getTag(), sbn.getId());
                            }
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
        }
    }

    /** Post grouped notifications for real YouTube Bell Inbox items (comment replies, mentions, bell uploads). */
    public static void notifyBellItems(Context context, List<MobileNotificationsParser.BellItem> items) {
        if (context == null || items == null || items.isEmpty()) {
            return;
        }
        ensureChannel(context);
        NotificationManagerCompat manager = NotificationManagerCompat.from(context);

        List<MobileNotificationsParser.BellItem> valid = new ArrayList<>();
        List<CharSequence> lines = new ArrayList<>();
        for (MobileNotificationsParser.BellItem item : items) {
            if (item == null || TextUtils.isEmpty(item.message)) {
                continue;
            }
            valid.add(item);
            lines.add(item.message);
            if (valid.size() >= MAX_CHILDREN_PER_BATCH) {
                break;
            }
        }
        int posted = valid.size();
        if (posted == 0) {
            return;
        }

        boolean postChildren = Build.VERSION.SDK_INT >= Build.VERSION_CODES.N || posted == 1;
        if (postChildren) {
            for (MobileNotificationsParser.BellItem item : valid) {
                String title = item.isCommentOrReply()
                        ? context.getString(R.string.mobile_notif_push_comment_title)
                        : (item.isLive()
                                ? context.getString(R.string.mobile_notif_type_live)
                                : context.getString(R.string.mobile_uploads_new_video));
                int id = notificationId(item.id);
                PendingIntent pi = !TextUtils.isEmpty(item.videoId)
                        ? (item.isCommentOrReply()
                                ? commentVideoIntent(context, item.videoId, id)
                                : videoIntent(context, item.videoId, id))
                        : appIntent(context);
                NotificationCompat.Builder b = new NotificationCompat.Builder(context, CHANNEL_ID)
                        .setSmallIcon(R.drawable.ic_notification_small)
                        .setContentTitle(title)
                        .setContentText(item.message)
                        .setStyle(new NotificationCompat.BigTextStyle().bigText(item.message))
                        .setOnlyAlertOnce(true)
                        .setAutoCancel(true)
                        .setContentIntent(pi);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && posted > 1) {
                    // Only the single summary alerts — prevents repeated dings when 2-3 alerts arrive together.
                    b.setGroup(GROUP_KEY)
                            .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_SUMMARY);
                }
                safeNotify(manager, id, b.build());
            }
        }

        if (posted > 1) {
            NotificationCompat.InboxStyle style = new NotificationCompat.InboxStyle();
            for (CharSequence line : lines) {
                style.addLine(line);
            }
            NotificationCompat.Builder summary = new NotificationCompat.Builder(context, CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_notification_small)
                    .setContentTitle(context.getString(R.string.header_notifications))
                    .setContentText(context.getResources().getQuantityString(R.plurals.mobile_uploads_summary_text, posted, posted))
                    .setStyle(style)
                    .setOnlyAlertOnce(true)
                    .setAutoCancel(true)
                    .setContentIntent(appIntent(context));
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                summary.setGroup(GROUP_KEY)
                        .setGroupSummary(true)
                        .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_SUMMARY);
            }
            safeNotify(manager, SUMMARY_ID, summary.build());
        }
    }

    /** Post a grouped notification for {@code newItems}. No-op on empty input. */
    public static void notifyNewUploads(Context context, List<MediaItem> newItems) {
        if (newItems == null || newItems.isEmpty()) {
            return;
        }

        ensureChannel(context);
        NotificationManagerCompat manager = NotificationManagerCompat.from(context);

        List<MediaItem> valid = new ArrayList<>();
        List<CharSequence> lines = new ArrayList<>();
        for (MediaItem item : newItems) {
            if (item == null || TextUtils.isEmpty(item.getVideoId())) {
                continue;
            }
            valid.add(item);
            String title = !TextUtils.isEmpty(item.getTitle())
                    ? item.getTitle() : context.getString(R.string.mobile_uploads_new_video);
            CharSequence channel = item.getSecondTitle() != null ? item.getSecondTitle() : item.getAuthor();
            lines.add(TextUtils.isEmpty(channel) ? title : title + " — " + channel);
            if (valid.size() >= MAX_CHILDREN_PER_BATCH) {
                break;
            }
        }

        int posted = valid.size();
        if (posted == 0) {
            return;
        }

        // Handheld bundled notification groups require API 24+: on API 17-23 post a single child
        // when posted==1, or ONLY the InboxStyle summary when posted>1 (avoids duplicate alerts).
        boolean postChildren = Build.VERSION.SDK_INT >= Build.VERSION_CODES.N || posted == 1;
        if (postChildren) {
            for (MediaItem item : valid) {
                String videoId = item.getVideoId();
                String title = !TextUtils.isEmpty(item.getTitle())
                        ? item.getTitle() : context.getString(R.string.mobile_uploads_new_video);
                CharSequence channel = item.getSecondTitle() != null ? item.getSecondTitle() : item.getAuthor();

                int id = notificationId(videoId);
                NotificationCompat.Builder b = new NotificationCompat.Builder(context, CHANNEL_ID)
                        .setSmallIcon(R.drawable.ic_notification_small)
                        .setContentTitle(title)
                        .setContentText(channel)
                        .setOnlyAlertOnce(true)
                        .setAutoCancel(true)
                        .setContentIntent(videoIntent(context, videoId, id));
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && posted > 1) {
                    b.setGroup(GROUP_KEY)
                            .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_SUMMARY);
                }
                safeNotify(manager, id, b.build());
            }
        }

        if (posted > 1) {
            NotificationCompat.InboxStyle style = new NotificationCompat.InboxStyle();
            for (CharSequence line : lines) {
                style.addLine(line);
            }

            NotificationCompat.Builder summary = new NotificationCompat.Builder(context, CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_notification_small)
                    .setContentTitle(context.getString(R.string.mobile_uploads_summary_title))
                    .setContentText(context.getResources().getQuantityString(R.plurals.mobile_uploads_summary_text, posted, posted))
                    .setStyle(style)
                    .setOnlyAlertOnce(true)
                    .setAutoCancel(true)
                    .setContentIntent(appIntent(context));
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                summary.setGroup(GROUP_KEY)
                        .setGroupSummary(true)
                        .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_SUMMARY);
            }
            safeNotify(manager, SUMMARY_ID, summary.build());
        }
    }

    private static void ensureChannel(Context context) {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    context.getString(R.string.mobile_notifications_channel_name),
                    NotificationManager.IMPORTANCE_DEFAULT);
            NotificationManager manager = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
            if (manager != null) {
                manager.createNotificationChannel(channel);
            }
        }
    }

    /** Tap on a comment-reply notification → open the video and auto-open Comments sheet. */
    private static PendingIntent commentVideoIntent(Context context, String videoId, int requestCode) {
        Intent intent = new Intent(context, NotificationOpenActivity.class)
                .putExtra(NotificationOpenActivity.EXTRA_VIDEO_ID, videoId)
                .putExtra(NotificationOpenActivity.EXTRA_OPEN_COMMENTS, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        return PendingIntent.getActivity(context, requestCode, intent, pendingFlags());
    }

    /** Tap → open this specific video through the existing Splash external-intent path. */
    private static PendingIntent videoIntent(Context context, String videoId, int requestCode) {
        Intent intent = new Intent(context, SplashActivity.class)
                .setAction(Intent.ACTION_VIEW)
                .setData(Uri.parse("https://www.youtube.com/watch?v=" + videoId))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        return PendingIntent.getActivity(context, requestCode, intent, pendingFlags());
    }

    /** Tap on the summary → just open the app. */
    private static PendingIntent appIntent(Context context) {
        Intent intent = new Intent(context, SplashActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        return PendingIntent.getActivity(context, SUMMARY_ID, intent, pendingFlags());
    }

    private static int pendingFlags() {
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) {
            flags |= PendingIntent.FLAG_IMMUTABLE;
        }
        return flags;
    }

    /** Stable, non-negative per-video id that never collides with {@link #SUMMARY_ID}. */
    private static int notificationId(String videoId) {
        int id = videoId.hashCode() & 0x7fffffff;
        return id == SUMMARY_ID ? id + 1 : id;
    }

    private static void safeNotify(NotificationManagerCompat manager, int id, Notification notification) {
        try {
            // On Android 13+ this silently does nothing without POST_NOTIFICATIONS — guarded, not crashing.
            manager.notify(id, notification);
        } catch (SecurityException e) {
            e.printStackTrace();
        }
    }
}

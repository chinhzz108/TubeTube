package com.liskovsoft.smartyoutubetv2.mobile.notifications;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.work.Constraints;
import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.PeriodicWorkRequest;
import androidx.work.WorkManager;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import com.liskovsoft.mediaserviceinterfaces.ChannelGroupService;
import com.liskovsoft.mediaserviceinterfaces.ContentService;
import com.liskovsoft.mediaserviceinterfaces.MediaItemService;
import com.liskovsoft.mediaserviceinterfaces.ServiceManager;
import com.liskovsoft.mediaserviceinterfaces.data.ItemGroup;
import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup;
import com.liskovsoft.mediaserviceinterfaces.data.MediaItem;
import com.liskovsoft.mediaserviceinterfaces.data.MediaItemMetadata;
import com.liskovsoft.mediaserviceinterfaces.data.NotificationState;
import com.liskovsoft.sharedutils.mylogger.Log;
import com.liskovsoft.sharedutils.prefs.GlobalPreferences;
import com.liskovsoft.sharedutils.rx.RxHelper;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.mobile.ui.prefs.MobileDataSaverPrefs;
import com.liskovsoft.smartyoutubetv2.mobile.ui.prefs.MobileNotificationPrefs;
import com.liskovsoft.youtubeapi.service.YouTubeServiceManager;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import io.reactivex.disposables.Disposable;

/**
 * Periodic background poll that turns new subscription uploads into push notifications (Part 2).
 *
 * Reads {@code ContentService.getSubscriptionsObserve()} — the subscriptions video feed, which
 * has a built-in RSS-over-all-subscribed-channels fallback, so it survives the broken notifications
 * inbox endpoint and needs no notification-bell setup. New video ids (vs {@link MobileNotificationPrefs}'s
 * seen set) are posted via {@link UploadNotifier}. On the first-ever run the feed is seeded silently
 * so the existing backlog isn't dumped as alerts. Shorts never alert, upcoming videos alert once
 * they're out, and optionally only channels with the bell on "All" alert.
 *
 * stmobile-only; calls the YouTube service layer directly (smarttubetv already depends on
 * {@code :youtubeapi} / {@code :mediaserviceinterfaces}), so shared {@code common} stays untouched.
 */
public class NotificationPollWorker extends Worker {
    private static final String TAG = NotificationPollWorker.class.getSimpleName();
    private static final String LEGACY_WORK_NAME = "stmobile_upload_notifications";
    private static final String WORK_NAME = "stmobile_upload_notifications_v2";
    private static final long REPEAT_MINUTES = 30; // Balance freshness vs cellular background data usage
    private static final long FETCH_TIMEOUT_SECONDS = 60;
    /** How much of the current feed to put in the Notifications tab on the first run, so it isn't empty. */
    private static final int SEED_HISTORY_COUNT = 30;

    public NotificationPollWorker(@NonNull Context context, @NonNull WorkerParameters params) {
        super(context, params);
    }

    /** Enqueue the periodic poll if the feature is enabled; cancel it otherwise. Idempotent. */
    public static void schedule(Context context) {
        if (context == null) {
            return;
        }
        try {
            WorkManager wm = WorkManager.getInstance(context);
            wm.cancelUniqueWork(LEGACY_WORK_NAME);
            if (!MobileNotificationPrefs.isEnabled(context)) {
                wm.cancelUniqueWork(WORK_NAME);
                return;
            }
            Constraints constraints = new Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build();
            wm.enqueueUniquePeriodicWork(
                    WORK_NAME,
                    ExistingPeriodicWorkPolicy.KEEP, // don't reset the timer on every app start
                    new PeriodicWorkRequest.Builder(NotificationPollWorker.class, REPEAT_MINUTES, TimeUnit.MINUTES)
                            .setConstraints(constraints)
                            .addTag(WORK_NAME)
                            .build());
        } catch (IllegalStateException e) {
            // Direct-boot / uninitialized WorkManager on affected Android 9 ROMs (matches SafeWorkManager).
            Log.e(TAG, "Unable to schedule upload poll: %s", e.getMessage());
        }
    }

    public static void cancel(Context context) {
        if (context == null) {
            return;
        }
        try {
            WorkManager wm = WorkManager.getInstance(context);
            wm.cancelUniqueWork(LEGACY_WORK_NAME);
            wm.cancelUniqueWork(WORK_NAME);
        } catch (IllegalStateException e) {
            Log.e(TAG, "Unable to cancel upload poll: %s", e.getMessage());
        }
    }

    private static final String NOTIFICATION_STORAGE_GROUP_ID = "1001";

    @NonNull
    @Override
    public Result doWork() {
        Context context = getApplicationContext();
        GlobalPreferences.instance(context);

        int mode = MobileNotificationPrefs.getMode(context);
        if (mode == MobileNotificationPrefs.MODE_OFF) {
            return Result.success();
        }
        if (MobileDataSaverPrefs.isSystemBackgroundDataRestricted(context)) {
            Log.d(TAG, "System Background Data Saver active - deferring upload poll");
            return Result.success();
        }

        ServiceManager service = YouTubeServiceManager.instance();
        if (service.getSignInService() == null || !service.getSignInService().isSigned()) {
            Log.d(TAG, "Not signed in - skipping upload poll");
            return Result.success();
        }

        final long accountEpoch = MobileNotificationPrefs.currentAccountEpoch();
        try {
            // 1. Check real YouTube Bell Notifications inbox (comment replies, hearts, mentions,
            //    and Bell="All" uploads; filters out recommended/personalized/non-bell spam).
            if (pollYouTubeBellInbox(context, service, mode, accountEpoch)) {
                return Result.success();
            }

            // In Comments-Only mode, never fall back to polling subscription uploads.
            if (mode == MobileNotificationPrefs.MODE_COMMENTS_ONLY) {
                return Result.success();
            }

            // 2. Fallback (only if YouTube Bell API failed): poll the Subscriptions feed.
            MediaGroup group = fetchSubscriptions(service.getContentService());
            if (accountEpoch != MobileNotificationPrefs.currentAccountEpoch()) {
                Log.d(TAG, "Account switched during upload poll - discarding stale feed");
                return Result.success();
            }
            List<MediaItem> items = group != null ? group.getMediaItems() : null;
            int count = items != null ? items.size() : 0;
            Log.d(TAG, "Subscriptions feed returned %d item(s)", count);

            if (items == null || items.isEmpty()) {
                return Result.success();
            }

            // Collect current ids (preserve feed order = newest first).
            List<String> currentIds = new ArrayList<>();
            for (MediaItem item : items) {
                if (item.getVideoId() != null) {
                    currentIds.add(item.getVideoId());
                }
            }

            LinkedHashSet<String> seen = MobileNotificationPrefs.getSeenIds(context);

            // Only seed local upload history when user explicitly chose "All subscriptions".
            // In Bell-Only mode, never dump non-bell subscriptions into the Bell tab!
            if (mode == MobileNotificationPrefs.MODE_ALL_SUBSCRIPTIONS && !MobileNotificationPrefs.hasHistory(context)) {
                List<MediaItem> seedItems = new ArrayList<>();
                for (MediaItem item : items) {
                    if (item != null && item.getVideoId() != null && !item.isShorts() && !item.isUpcoming()) {
                        seedItems.add(item);
                        if (seedItems.size() >= SEED_HISTORY_COUNT) {
                            break;
                        }
                    }
                }
                MobileNotificationPrefs.addToHistory(context, toVideos(seedItems), false);
            }

            if (seen.isEmpty()) {
                // First run: record the current state without alerting on the backlog.
                for (MediaItem item : items) {
                    if (item.isUpcoming()) {
                        currentIds.remove(item.getVideoId());
                    }
                }
                MobileNotificationPrefs.saveSeenIds(context, currentIds, null);
                Log.d(TAG, "First run - seeded %d id(s), no notifications", currentIds.size());
                return Result.success();
            }

            List<MediaItem> newItems = new ArrayList<>();
            boolean bellOnly = (mode == MobileNotificationPrefs.MODE_BELL_ONLY);
            boolean meteredSaver = MobileDataSaverPrefs.isMeteredDataSaverActive(context);
            Map<String, Boolean> bellCache = new HashMap<>();
            int bellChecksPerformed = 0;

            for (MediaItem item : items) {
                String videoId = item.getVideoId();
                if (videoId == null || seen.contains(videoId)) {
                    continue;
                }

                if (item.isUpcoming()) {
                    currentIds.remove(videoId); // alert later, when it's out
                } else if (!item.isShorts()) {
                    if (newItems.size() >= NotificationFilterPolicy.MAX_PUSH_PER_POLL) {
                        // Already reached per-poll push cap; mark remaining items seen so no burst later.
                        continue;
                    }
                    if (bellOnly) {
                        if (meteredSaver || bellChecksPerformed >= NotificationFilterPolicy.MAX_BELL_CHECKS_PER_POLL) {
                            // Do NOT accumulate unseen backlog on metered 4G/5G or huge feeds.
                            continue;
                        }
                        Boolean wanted = isBellOnAll(context, service, videoId, item.getChannelId(), item.getAuthor(), bellCache);
                        bellChecksPerformed++;
                        if (Boolean.TRUE.equals(wanted)) {
                            newItems.add(item);
                        }
                    } else {
                        newItems.add(item);
                    }
                }
            }

            if (accountEpoch != MobileNotificationPrefs.currentAccountEpoch()) {
                Log.d(TAG, "Account switched before persisting upload poll - discarding");
                return Result.success();
            }

            if (!newItems.isEmpty()) {
                Log.d(TAG, "Posting %d new upload notification(s)", newItems.size());
                UploadNotifier.notifyNewUploads(context, newItems);
                MobileNotificationPrefs.addToHistory(context, toVideos(newItems));
            }

            // Persist: newest current ids first, then previously-seen, capped.
            MobileNotificationPrefs.saveSeenIds(context, currentIds, seen);

            return Result.success();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            Log.d(TAG, "Upload poll interrupted");
            return Result.success();
        } catch (Exception e) {
            Log.e(TAG, "Upload poll failed: %s", e.getMessage());
            e.printStackTrace();
            return Result.success(); // periodic; just try again next cycle
        }
    }

    /**
     * Polls YouTube's real Bell Notifications inbox (comment replies, mentions, creator hearts,
     * and bell channel uploads). Strictly filters out YouTube's algorithmic recommended/suggested
     * spam, Shorts pushes, stale backlog items, and (in Bell-Only mode) uploads from channels
     * whose bell is NOT explicitly on "All".
     */
    private boolean pollYouTubeBellInbox(Context context, ServiceManager service, int mode, long accountEpoch) {
        try {
            MobileNotificationsLoader.InboxResult inbox = MobileNotificationsLoader.fetchInboxSync(
                    context, null, MobileNotificationsLoader.isVietnamese(context));
            if (!inbox.fromYouTubeBell) {
                return false;
            }
            if (accountEpoch != MobileNotificationPrefs.currentAccountEpoch()) {
                return true;
            }
            if (inbox.items.isEmpty()) {
                // Valid empty Bell inbox from YouTube: mark seeded and do NOT fall back to Subscriptions!
                MobileNotificationPrefs.setBellSeeded(context, true);
                return true;
            }
            LinkedHashSet<String> seen = MobileNotificationPrefs.getBellSeenIds(context);
            List<String> currentKeys = new ArrayList<>(inbox.items.size());
            for (MobileNotificationsParser.BellItem item : inbox.items) {
                currentKeys.add("bell:" + item.id);
            }
            if (!MobileNotificationPrefs.isBellSeeded(context) || seen.isEmpty()) {
                MobileNotificationPrefs.saveBellSeenIds(context, currentKeys, null);
                MobileNotificationPrefs.setBellSeeded(context, true);
                Log.d(TAG, "Bell inbox first run - seeded %d notification(s)", currentKeys.size());
                return true;
            }

            List<MobileNotificationsParser.BellItem> fresh = new ArrayList<>();
            Map<String, Boolean> bellCache = new HashMap<>();
            boolean meteredSaver = MobileDataSaverPrefs.isMeteredDataSaverActive(context);
            int bellChecksPerformed = 0;

            for (MobileNotificationsParser.BellItem item : inbox.items) {
                if (fresh.size() >= NotificationFilterPolicy.MAX_PUSH_PER_POLL) {
                    break;
                }
                String key = "bell:" + item.id;
                if (seen.contains(key) || !item.isUnread()) {
                    continue;
                }
                Boolean channelBellAll = null;
                if (mode == MobileNotificationPrefs.MODE_BELL_ONLY
                        && !item.isCommentOrReply()
                        && !item.isRecommendedOrSpam()
                        && !item.isShorts()
                        && !item.videoId.isEmpty()
                        && !NotificationFilterPolicy.isStaleForPush(item.sentTime)) {
                    // Check local explicit preference first (zero network); only query metadata on unmetered
                    // network within strict per-poll cap to distinguish Bell="All" from "Personalized".
                    Boolean explicit = !item.channelId.isEmpty()
                            ? MobileNotificationPrefs.getExplicitChannelBellState(context, item.channelId)
                            : null;
                    if (explicit != null) {
                        channelBellAll = explicit;
                    } else if (!meteredSaver && bellChecksPerformed < NotificationFilterPolicy.MAX_BELL_CHECKS_PER_POLL) {
                        channelBellAll = isBellOnAll(context, service, item.videoId, item.channelId, null, bellCache);
                        bellChecksPerformed++;
                    } else {
                        // On metered data saver, check local NotificationStorage only (zero network).
                        int likeCount = getNotificationStorageLikeCount(service, item.channelId);
                        channelBellAll = (likeCount == -1);
                    }
                }
                if (NotificationFilterPolicy.shouldPushBellItem(mode, item, channelBellAll)) {
                    fresh.add(item);
                }
            }
            if (accountEpoch != MobileNotificationPrefs.currentAccountEpoch()) {
                return true;
            }
            if (!fresh.isEmpty()) {
                Log.d(TAG, "Posting %d filtered YouTube Bell notification(s)", fresh.size());
                UploadNotifier.notifyBellItems(context, fresh);
                MobileNotificationPrefs.markHasUnread(context);
            }
            MobileNotificationPrefs.saveBellSeenIds(context, currentKeys, seen);
            return true;
        } catch (Throwable t) {
            Log.d(TAG, "Bell inbox poll fallback to subscriptions: %s", t.getMessage());
            return false;
        }
    }

    /**
     * Checks whether the channel's bell is genuinely set to "All", defending against upstream
     * MediaServiceCore's {@code NotificationStorage.setLike()} quirk (which inserts liked channels
     * with {@code likeCount >= 1} into group {@code 1001} and falsely makes index 0 look selected).
     */
    private static Boolean isBellOnAll(
            Context context,
            ServiceManager service,
            String videoId,
            String channelId,
            String authorFallback,
            Map<String, Boolean> cache) {
        String cacheKey = (channelId != null && !channelId.isEmpty()) ? channelId : authorFallback;
        if (cacheKey != null) {
            Boolean cached = cache.get(cacheKey);
            if (cached != null) {
                return cached;
            }
        }

        if (channelId != null && !channelId.isEmpty()) {
            Boolean explicit = MobileNotificationPrefs.getExplicitChannelBellState(context, channelId);
            if (explicit != null) {
                if (cacheKey != null) cache.put(cacheKey, explicit);
                return explicit;
            }
        }

        Boolean result = null;
        try {
            MediaItemService itemService = service.getMediaItemService();
            MediaItemMetadata metadata = itemService != null ? itemService.getMetadata(videoId) : null;
            if (metadata == null) {
                return null;
            }
            String resolvedChannelId = (channelId != null && !channelId.isEmpty())
                    ? channelId : metadata.getChannelId();
            if (resolvedChannelId != null && !resolvedChannelId.isEmpty()) {
                Boolean explicit = MobileNotificationPrefs.getExplicitChannelBellState(context, resolvedChannelId);
                if (explicit != null) {
                    if (cacheKey != null) cache.put(cacheKey, explicit);
                    cache.put(resolvedChannelId, explicit);
                    return explicit;
                }
            }
            int storageLikeCount = getNotificationStorageLikeCount(service, resolvedChannelId);
            result = evaluateNotificationStates(metadata.getNotificationStates(), storageLikeCount);
            if (resolvedChannelId != null && !resolvedChannelId.isEmpty()) {
                cache.put(resolvedChannelId, result);
            }
        } catch (Exception e) {
            Log.e(TAG, "Bell check failed: %s", e.getMessage());
            return null;
        }

        if (cacheKey != null) {
            cache.put(cacheKey, result);
        }

        return result;
    }

    private static int getNotificationStorageLikeCount(ServiceManager service, String channelId) {
        if (service == null || channelId == null || channelId.isEmpty()) {
            return Integer.MIN_VALUE;
        }
        try {
            ChannelGroupService cgs = service.getChannelGroupService();
            ItemGroup notifGroup = cgs != null ? cgs.findChannelGroupById(NOTIFICATION_STORAGE_GROUP_ID) : null;
            ItemGroup.Item entry = notifGroup != null ? notifGroup.findItem(channelId) : null;
            return entry != null ? entry.getLikeCount() : Integer.MIN_VALUE;
        } catch (Throwable ignored) {
            return Integer.MIN_VALUE;
        }
    }

    /**
     * Evaluates the 3 YouTube notification states [All, Personalized, None] carefully preserving
     * call order (reading states 1 and 2 before 0) while rejecting like-count false positives.
     */
    private static boolean evaluateNotificationStates(List<NotificationState> states, int storageLikeCount) {
        if (storageLikeCount == -1) {
            return true;
        }
        if (storageLikeCount >= 0) {
            return false;
        }
        if (states == null || states.size() != 3
                || states.get(0) == null || states.get(1) == null || states.get(2) == null) {
            return false;
        }
        boolean s1 = states.get(1).isSelected();
        boolean s2Before = states.get(2).isSelected();
        boolean s0 = !s1 && !s2Before && states.get(0).isSelected();
        boolean s2After = !s1 && !s2Before && states.get(2).isSelected();
        return NotificationFilterPolicy.resolveBellIsAll(null, storageLikeCount, s0, s1, s2Before, s2After);
    }

    private static List<Video> toVideos(List<MediaItem> items) {
        List<Video> result = new ArrayList<>();
        for (MediaItem item : items) {
            if (item.getVideoId() != null) {
                result.add(Video.from(item));
            }
        }
        return result;
    }

    /**
     * Read the subscriptions feed synchronously. The RxHelper observables do network on an IO
     * scheduler and deliver on the main thread, so we block this worker thread on a latch rather
     * than {@code blockingFirst()} (which would fight the main-thread {@code observeOn}).
     */
    private MediaGroup fetchSubscriptions(ContentService contentService) throws InterruptedException {
        final CountDownLatch latch = new CountDownLatch(1);
        final AtomicReference<MediaGroup> result = new AtomicReference<>();

        Disposable action = RxHelper.execute(
                contentService.getSubscriptionsObserve(),
                result::set,
                error -> latch.countDown(),
                latch::countDown);

        try {
            boolean completed = latch.await(FETCH_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            if (!completed && action != null && !action.isDisposed()) {
                action.dispose();
            }
        } finally {
            if (action != null && !action.isDisposed()) {
                action.dispose();
            }
        }

        return result.get();
    }
}

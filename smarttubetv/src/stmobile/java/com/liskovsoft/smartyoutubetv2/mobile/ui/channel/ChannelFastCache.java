package com.liskovsoft.smartyoutubetv2.mobile.ui.channel;

import android.content.Context;
import android.text.TextUtils;
import android.util.LruCache;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.liskovsoft.mediaserviceinterfaces.data.MediaItemMetadata;
import com.liskovsoft.mediaserviceinterfaces.data.NotificationState;
import com.liskovsoft.mediaserviceinterfaces.oauth.Account;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.VideoGroup;
import com.liskovsoft.smartyoutubetv2.common.misc.MediaServiceManager;
import com.liskovsoft.smartyoutubetv2.mobile.nativecore.RustFeedCache;
import com.liskovsoft.smartyoutubetv2.mobile.nativecore.TubeTubeRustBridge;
import com.liskovsoft.smartyoutubetv2.mobile.ui.prefs.MobileCardAvatarPrefs;

import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.List;

/**
 * High-speed, account-isolated cache for TubeTube's Channel screen:
 * <ul>
 *   <li><b>videoId → channelId</b> hot LRU (512 entries): turns any previously seen card or
 *       played video into a 0ms direct channelId lookup.</li>
 *   <li><b>ChannelHeaderInfo</b> LRU (64 channels): remembers name, avatar URL, subscriber count,
 *       subscription state, and bell notification states captured from {@code ChannelAvatarLoader}
 *       or {@code MobilePlaybackFragment} so opening a channel renders its full header at T=0ms
 *       and skips the redundant secondary WatchNext metadata HTTP request.</li>
 *   <li><b>Channel Shelves L1 (12 hot channels, 5 min TTL) + L2 Rust TTFC Disk SWR (30 min)</b>:
 *       eliminates blank spinner waits when revisiting channels.</li>
 * </ul>
 */
public final class ChannelFastCache {
    private static final Charset UTF_8 = Charset.forName("UTF-8");

    public static final class HeaderInfo {
        public final String channelId;
        @Nullable public final String name;
        @Nullable public final String avatarUrl;
        @Nullable public final String subscriberCount;
        public final boolean subscriptionKnown;
        public final boolean subscribed;
        @Nullable public final List<NotificationState> notificationStates;
        public final long savedAtMs;

        public HeaderInfo(String channelId,
                          @Nullable String name,
                          @Nullable String avatarUrl,
                          @Nullable String subscriberCount,
                          boolean subscriptionKnown,
                          boolean subscribed,
                          @Nullable List<NotificationState> notificationStates,
                          long savedAtMs) {
            this.channelId = channelId;
            this.name = name;
            this.avatarUrl = avatarUrl;
            this.subscriberCount = subscriberCount;
            this.subscriptionKnown = subscriptionKnown;
            this.subscribed = subscribed;
            this.notificationStates = notificationStates != null ? new ArrayList<>(notificationStates) : null;
            this.savedAtMs = savedAtMs;
        }

        public boolean isComplete() {
            return ChannelFastLoadPolicy.hasCompleteHeader(
                    !TextUtils.isEmpty(avatarUrl),
                    !TextUtils.isEmpty(subscriberCount),
                    subscriptionKnown);
        }
    }

    public static final class ChannelSnapshot {
        public final String channelId;
        public final List<VideoGroup> groups;
        public final long savedAtMs;

        ChannelSnapshot(String channelId, List<VideoGroup> groups, long savedAtMs) {
            this.channelId = channelId;
            this.groups = groups;
            this.savedAtMs = savedAtMs;
        }
    }

    private static final LruCache<String, String> sVideoToChannel = new LruCache<>(512);
    private static final LruCache<String, HeaderInfo> sHeaders = new LruCache<>(64);
    private static final LruCache<String, ChannelSnapshot> sL1Channels = new LruCache<>(12);

    private ChannelFastCache() {}

    /** Account-scoped hash tag matching MobileBrowseFragment's cache isolation. */
    @NonNull
    public static String accountTag() {
        Account acc = MediaServiceManager.instance().getSelectedAccount();
        if (acc == null) {
            return "guest";
        }
        String identity = acc.getId()
                + "\0" + (acc.getEmail() != null ? acc.getEmail() : "")
                + "\0" + (acc.getName() != null ? acc.getName() : "");
        byte[] bytes = identity.getBytes(UTF_8);
        long hash = 0xcbf29ce484222325L;
        for (byte b : bytes) {
            hash ^= (b & 0xffL);
            hash *= 0x100000001b3L;
        }
        return "acct_" + Long.toHexString(hash);
    }

    private static String scopedKey(String acctTag, String channelId) {
        return acctTag + ":" + channelId;
    }

    /** Records videoId→channelId + full channel header metadata from any WatchNext response. */
    public static void rememberMetadata(@Nullable Context ctx,
                                        @Nullable String videoId,
                                        @Nullable MediaItemMetadata metadata) {
        if (metadata == null) {
            return;
        }
        String channelId = metadata.getChannelId();
        if (TextUtils.isEmpty(channelId)) {
            return;
        }
        if (!TextUtils.isEmpty(videoId)) {
            sVideoToChannel.put(videoId, channelId);
        }
        String author = metadata.getAuthor();
        String avatarUrl = metadata.getAuthorImageUrl();
        if (ctx != null) {
            if (!TextUtils.isEmpty(author)) {
                MobileCardAvatarPrefs.putUrl(ctx, "id_a:" + author, channelId);
                if (!TextUtils.isEmpty(avatarUrl)) {
                    MobileCardAvatarPrefs.putUrl(ctx, "a:" + author, avatarUrl);
                }
            }
            if (!TextUtils.isEmpty(avatarUrl)) {
                MobileCardAvatarPrefs.putUrl(ctx, channelId, avatarUrl);
            }
        }
        String key = scopedKey(accountTag(), channelId);
        HeaderInfo prev = sHeaders.get(key);
        String mergedName = !TextUtils.isEmpty(author) ? author : (prev != null ? prev.name : null);
        String mergedAvatar = !TextUtils.isEmpty(avatarUrl) ? avatarUrl : (prev != null ? prev.avatarUrl : null);
        String mergedSubs = !TextUtils.isEmpty(metadata.getSubscriberCount())
                ? metadata.getSubscriberCount() : (prev != null ? prev.subscriberCount : null);
        List<NotificationState> mergedStates = metadata.getNotificationStates();
        if ((mergedStates == null || mergedStates.isEmpty()) && prev != null) {
            mergedStates = prev.notificationStates;
        }
        sHeaders.put(key, new HeaderInfo(
                channelId, mergedName, mergedAvatar, mergedSubs,
                true, metadata.isSubscribed(), mergedStates, System.currentTimeMillis()));
    }

    /** Updates cached subscription toggle immediately when the user taps Subscribe / Subscribed. */
    public static void updateSubscribed(@Nullable String channelId, boolean subscribed) {
        if (TextUtils.isEmpty(channelId)) return;
        String key = scopedKey(accountTag(), channelId);
        HeaderInfo prev = sHeaders.get(key);
        if (prev != null) {
            sHeaders.put(key, new HeaderInfo(
                    channelId, prev.name, prev.avatarUrl, prev.subscriberCount,
                    true, subscribed, prev.notificationStates, System.currentTimeMillis()));
        }
    }

    /** Looks up a previously resolved channelId by videoId in O(1) RAM. */
    @Nullable
    public static String channelIdForVideo(@Nullable String videoId) {
        return !TextUtils.isEmpty(videoId) ? sVideoToChannel.get(videoId) : null;
    }

    /** Returns fresh cached channel header info if available for the active account. */
    @Nullable
    public static HeaderInfo getFreshHeader(@Nullable String channelId) {
        if (TextUtils.isEmpty(channelId)) return null;
        HeaderInfo info = sHeaders.get(scopedKey(accountTag(), channelId));
        if (info == null) return null;
        return ChannelFastLoadPolicy.isHeaderFresh(info.savedAtMs, System.currentTimeMillis()) ? info : null;
    }

    /** Returns fresh L1 RAM channel groups if available (0-2ms reopen). */
    @Nullable
    public static ChannelSnapshot getFreshL1(@Nullable String channelId) {
        if (TextUtils.isEmpty(channelId)) return null;
        String key = scopedKey(accountTag(), channelId);
        ChannelSnapshot snap = sL1Channels.get(key);
        if (snap == null || snap.groups == null || snap.groups.isEmpty()) {
            return null;
        }
        if (ChannelFastLoadPolicy.isL1Fresh(snap.savedAtMs, System.currentTimeMillis())) {
            return snap;
        }
        sL1Channels.remove(key);
        return null;
    }

    /** Stores live channel groups in both L1 RAM and L2 Rust TTFC disk cache. */
    public static void putChannel(@Nullable Context ctx,
                                  @Nullable String channelId,
                                  @Nullable List<VideoGroup> groups) {
        if (TextUtils.isEmpty(channelId) || groups == null || groups.isEmpty()) {
            return;
        }
        String acct = accountTag();
        long now = System.currentTimeMillis();
        List<VideoGroup> copy = new ArrayList<>(groups);
        sL1Channels.put(scopedKey(acct, channelId), new ChannelSnapshot(channelId, copy, now));
        if (ctx != null) {
            long fp = TubeTubeRustBridge.feedFingerprintGroups(copy);
            RustFeedCache.saveShelvesUnifiedAsync(
                    ctx.getApplicationContext(),
                    null,
                    ChannelFastLoadPolicy.ttfcKey(acct, channelId),
                    copy, fp, now);
        }
    }

    /** Loads L2 Rust TTFC cached channel shelves for instant SWR cold-open rendering (<5ms). */
    public static void loadL2Async(@Nullable Context ctx,
                                   @Nullable String channelId,
                                   @NonNull RustFeedCache.ShelvesCallback callback) {
        if (ctx == null || TextUtils.isEmpty(channelId)) {
            callback.onLoaded(null, -1L, 0L);
            return;
        }
        String ttfcKey = ChannelFastLoadPolicy.ttfcKey(accountTag(), channelId);
        RustFeedCache.loadShelvesAsync(ctx.getApplicationContext(), ttfcKey, (shelves, ageMs, decodeUs) -> {
            if (shelves != null && !shelves.isEmpty() && ChannelFastLoadPolicy.isL2Usable(ageMs)) {
                callback.onLoaded(shelves, ageMs, decodeUs);
            } else {
                callback.onLoaded(null, ageMs, decodeUs);
            }
        });
    }

    /** Invalidates L1 cache for one channel (e.g. on manual pull-to-refresh). */
    public static void invalidateChannel(@Nullable String channelId) {
        if (TextUtils.isEmpty(channelId)) return;
        sL1Channels.remove(scopedKey(accountTag(), channelId));
    }

    /** Clears hot RAM caches under memory trim or account change. */
    public static void clearMemory() {
        sL1Channels.evictAll();
        sHeaders.evictAll();
    }
}

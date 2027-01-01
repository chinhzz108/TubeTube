package com.liskovsoft.smartyoutubetv2.mobile.ui.channel;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.liskovsoft.mediaserviceinterfaces.ContentService;
import com.liskovsoft.mediaserviceinterfaces.MediaItemService;
import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup;
import com.liskovsoft.mediaserviceinterfaces.data.MediaItemMetadata;
import com.liskovsoft.sharedutils.rx.RxHelper;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.VideoGroup;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.ChannelPresenter;
import com.liskovsoft.smartyoutubetv2.common.app.views.ChannelView;
import com.liskovsoft.smartyoutubetv2.common.app.views.ViewManager;
import com.liskovsoft.smartyoutubetv2.common.misc.MediaServiceManager;
import com.liskovsoft.smartyoutubetv2.mobile.ui.browse.ChannelAvatarLoader;
import com.liskovsoft.smartyoutubetv2.mobile.ui.browse.VideoCardMetaPolicy;
import com.liskovsoft.youtubeapi.service.YouTubeServiceManager;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import io.reactivex.disposables.Disposable;

/**
 * T=0ms Parallel Channel Fast-Open Coordinator.
 *
 * Eliminates the 3–8 second stall of upstream {@link ChannelPresenter#openChannel(Video)}:
 * <ol>
 *   <li>Launches {@link MobileChannelActivity} <b>immediately at T=0ms</b> (never freezes on Home
 *       waiting for a 300 KB WatchNext lookup).</li>
 *   <li>Starts network prefetching (channel shelves directly if {@code channelId} is known, or
 *       1-shot metadata → channelId + full header → shelves if only {@code videoId} is known)
 *       <b>in parallel with Activity creation &amp; ViewPager2 inflation</b>.</li>
 *   <li>Replays any batches that already arrived before the Fragment finished {@code onViewCreated},
 *       avoiding duplicate network calls while delivering progressive first-paint on batch #1.</li>
 * </ol>
 */
public final class ChannelFastLoader {
    public interface Listener {
        void onChannelResolved(@NonNull String channelId, @Nullable ChannelFastCache.HeaderInfo header);
        void onBatch(@NonNull List<VideoGroup> batch, boolean isFirstBatch);
        void onComplete(boolean hadError);
    }

    public static final class Session {
        public final int id;
        @Nullable public volatile String channelId;
        @Nullable public final Video sourceVideo;
        @Nullable public final String authorHint;
        @Nullable public final String avatarUrlHint;
        public final boolean hitFreshL1;
        @Nullable public final List<VideoGroup> l1Groups;

        private final List<List<VideoGroup>> mBufferedBatches = new ArrayList<>();
        @Nullable private ChannelFastCache.HeaderInfo mResolvedHeader;
        private boolean mChannelResolved;
        private boolean mFinished;
        private boolean mHadError;
        private boolean mFirstBatchDelivered;
        @Nullable private Listener mListener;
        @Nullable private Disposable mMetadataDisposable;
        @Nullable private Disposable mChannelDisposable;
        private boolean mCancelled;

        Session(int id,
                @Nullable String channelId,
                @Nullable Video sourceVideo,
                @Nullable String authorHint,
                @Nullable String avatarUrlHint,
                @Nullable List<VideoGroup> l1Groups) {
            this.id = id;
            this.channelId = channelId;
            this.sourceVideo = sourceVideo;
            this.authorHint = authorHint;
            this.avatarUrlHint = avatarUrlHint;
            this.hitFreshL1 = l1Groups != null && !l1Groups.isEmpty();
            this.l1Groups = l1Groups;
            this.mChannelResolved = !TextUtils.isEmpty(channelId);
        }

        public void attach(@NonNull Listener listener) {
            mListener = listener;
            if (mCancelled) return;
            if (mChannelResolved && !TextUtils.isEmpty(channelId)) {
                listener.onChannelResolved(channelId, mResolvedHeader);
            }
            if (hitFreshL1 && l1Groups != null) {
                listener.onBatch(l1Groups, true);
                listener.onComplete(false);
                return;
            }
            for (List<VideoGroup> batch : mBufferedBatches) {
                boolean first = !mFirstBatchDelivered;
                mFirstBatchDelivered = true;
                listener.onBatch(batch, first);
            }
            mBufferedBatches.clear();
            if (mFinished) {
                listener.onComplete(mHadError);
            }
        }

        public void detach(@Nullable Listener listener) {
            if (mListener == listener) {
                mListener = null;
            }
        }

        public void cancel() {
            mCancelled = true;
            mListener = null;
            RxHelper.disposeActions(mMetadataDisposable, mChannelDisposable);
            mMetadataDisposable = null;
            mChannelDisposable = null;
        }

        private void emitResolved(String resolvedId, @Nullable ChannelFastCache.HeaderInfo header) {
            if (mCancelled) return;
            channelId = resolvedId;
            mResolvedHeader = header;
            mChannelResolved = true;
            if (mListener != null) {
                mListener.onChannelResolved(resolvedId, header);
            }
        }

        private void emitBatch(List<VideoGroup> batch) {
            if (mCancelled || batch.isEmpty()) return;
            if (mListener != null) {
                boolean first = !mFirstBatchDelivered;
                mFirstBatchDelivered = true;
                mListener.onBatch(batch, first);
            } else if (mBufferedBatches.size() < ChannelFastLoadPolicy.MAX_PREFETCH_BATCHES) {
                mBufferedBatches.add(batch);
            }
        }

        private void emitComplete(boolean hadError) {
            if (mCancelled) return;
            mFinished = true;
            mHadError = hadError;
            if (mListener != null) {
                mListener.onComplete(hadError);
            }
        }
    }

    private static final AtomicInteger sGen = new AtomicInteger(1);
    private static final Handler sMain = new Handler(Looper.getMainLooper());
    @Nullable private static volatile Session sPendingSession;

    private ChannelFastLoader() {}

    /**
     * Fast-opens a channel directly by known {@code channelId} (0ms Activity launch + T=0ms prefetch).
     */
    public static void openChannelById(@NonNull Context context,
                                       @NonNull String channelId,
                                       @Nullable String authorHint,
                                       @Nullable String avatarUrlHint) {
        if (TextUtils.isEmpty(channelId)) return;
        Video stub = new Video();
        stub.channelId = channelId;
        stub.title = authorHint;
        stub.author = authorHint;
        openChannel(context, stub, channelId, avatarUrlHint);
    }

    /**
     * Fast-opens a channel from any video card, notification item, or player channel row.
     * Launches {@link MobileChannelActivity} immediately at T=0ms while resolving/prefetching in parallel.
     */
    public static void openChannel(@NonNull Context context,
                                   @NonNull Video video,
                                   @Nullable String immediateChannelId,
                                   @Nullable String avatarKey) {
        final Context appCtx = context.getApplicationContext();

        // 1. Resolve author & cached avatar URL immediately for T=0ms header rendering.
        String authorHint = resolveAuthorHint(video);
        String resolvedId = !TextUtils.isEmpty(immediateChannelId) ? immediateChannelId : video.channelId;
        if (TextUtils.isEmpty(resolvedId) && !TextUtils.isEmpty(video.videoId)) {
            resolvedId = ChannelFastCache.channelIdForVideo(video.videoId);
        }
        if (TextUtils.isEmpty(resolvedId) && !TextUtils.isEmpty(avatarKey)) {
            resolvedId = ChannelAvatarLoader.lookupChannelId(appCtx, avatarKey);
        }
        if (TextUtils.isEmpty(resolvedId) && !TextUtils.isEmpty(authorHint)) {
            resolvedId = ChannelAvatarLoader.lookupChannelId(appCtx, "a:" + authorHint);
        }

        // Special playlist-as-channel fallback (e.g. YouTube Music mixes).
        if (video.isPlaylistAsChannel()) {
            MediaServiceManager.chooseChannelPresenter(context, video);
            return;
        }

        String avatarUrlHint = null;
        if (!TextUtils.isEmpty(resolvedId)) {
            ChannelFastCache.HeaderInfo cachedHeader = ChannelFastCache.getFreshHeader(resolvedId);
            if (cachedHeader != null) {
                avatarUrlHint = cachedHeader.avatarUrl;
                if (TextUtils.isEmpty(authorHint)) {
                    authorHint = cachedHeader.name;
                }
            }
            if (TextUtils.isEmpty(avatarUrlHint)) {
                avatarUrlHint = ChannelAvatarLoader.peekUrl(appCtx, resolvedId);
            }
        }
        if (TextUtils.isEmpty(avatarUrlHint) && !TextUtils.isEmpty(avatarKey)) {
            avatarUrlHint = ChannelAvatarLoader.peekUrl(appCtx, avatarKey);
        }
        if (TextUtils.isEmpty(avatarUrlHint) && !TextUtils.isEmpty(authorHint)) {
            avatarUrlHint = ChannelAvatarLoader.peekUrl(appCtx, "a:" + authorHint);
        }

        // 2. Sync ChannelPresenter identity so Search/Pagination/Restore stay 100% consistent.
        ChannelPresenter presenter = ChannelPresenter.instance(context);
        if (!TextUtils.isEmpty(resolvedId)) {
            presenter.setChannel(null);
            presenter.setChannelId(resolvedId);
        } else {
            presenter.setChannel(video);
            presenter.setChannelId(null);
        }

        // 3. Cancel any previous stale pending session and start T=0ms parallel prefetch.
        Session prev = sPendingSession;
        if (prev != null) {
            prev.cancel();
        }
        Session session = startSession(appCtx, resolvedId, video, authorHint, avatarUrlHint, false);
        sPendingSession = session;

        // 4. Launch MobileChannelActivity IMMEDIATELY (0ms delay!).
        ViewManager.instance(context).startView(ChannelView.class);
    }

    /** Starts a fresh network session (used both by T=0ms openChannel and pull-to-refresh). */
    @NonNull
    public static Session startRefreshSession(@NonNull Context context,
                                              @NonNull String channelId,
                                              @Nullable String authorHint,
                                              @Nullable String avatarUrlHint) {
        ChannelFastCache.invalidateChannel(channelId);
        return startSession(context.getApplicationContext(), channelId, null, authorHint, avatarUrlHint, true);
    }

    /** Consumes the pending launch session (called by MobileChannelFragment onCreate/onNewIntent). */
    @Nullable
    public static Session takePendingSession() {
        Session s = sPendingSession;
        sPendingSession = null;
        return s;
    }

    private static Session startSession(@NonNull Context appCtx,
                                        @Nullable String resolvedId,
                                        @Nullable Video sourceVideo,
                                        @Nullable String authorHint,
                                        @Nullable String avatarUrlHint,
                                        boolean forceNetwork) {
        int id = sGen.incrementAndGet();
        List<VideoGroup> l1 = null;
        if (!forceNetwork && !TextUtils.isEmpty(resolvedId)) {
            ChannelFastCache.ChannelSnapshot snap = ChannelFastCache.getFreshL1(resolvedId);
            if (snap != null) {
                l1 = snap.groups;
            }
        }
        Session session = new Session(id, resolvedId, sourceVideo, authorHint, avatarUrlHint, l1);
        if (session.hitFreshL1) {
            session.mResolvedHeader = ChannelFastCache.getFreshHeader(resolvedId);
            return session;
        }
        if (!TextUtils.isEmpty(resolvedId)) {
            session.mResolvedHeader = ChannelFastCache.getFreshHeader(resolvedId);
            startChannelNetworkFetch(appCtx, session, resolvedId);
        } else if (sourceVideo != null && !TextUtils.isEmpty(sourceVideo.videoId)) {
            resolveMetadataThenFetch(appCtx, session, sourceVideo);
        } else {
            // Rare fallback: no channelId and no videoId -> let upstream handle it.
            sMain.post(() -> session.emitComplete(true));
        }
        return session;
    }

    private static void resolveMetadataThenFetch(@NonNull Context appCtx,
                                                 @NonNull Session session,
                                                 @NonNull Video video) {
        MediaItemService itemService = YouTubeServiceManager.instance().getMediaItemService();
        if (itemService == null) {
            sMain.post(() -> session.emitComplete(true));
            return;
        }
        session.mMetadataDisposable = RxHelper.execute(
                video.mediaItem != null
                        ? itemService.getMetadataObserve(video.mediaItem)
                        : itemService.getMetadataObserve(video.videoId, video.getPlaylistId(),
                                video.playlistIndex, video.playlistParams),
                (MediaItemMetadata metadata) -> {
                    if (session.mCancelled) return;
                    String cid = metadata != null ? metadata.getChannelId() : null;
                    if (TextUtils.isEmpty(cid)) {
                        session.emitComplete(true);
                        return;
                    }
                    video.channelId = cid;
                    ChannelFastCache.rememberMetadata(appCtx, video.videoId, metadata);
                    ChannelFastCache.HeaderInfo header = ChannelFastCache.getFreshHeader(cid);
                    ChannelPresenter.instance(appCtx).setChannelId(cid);
                    session.emitResolved(cid, header);

                    // Check if we already have L1 cache for this newly resolved channelId!
                    ChannelFastCache.ChannelSnapshot snap = ChannelFastCache.getFreshL1(cid);
                    if (snap != null && !snap.groups.isEmpty()) {
                        session.emitBatch(snap.groups);
                        session.emitComplete(false);
                        return;
                    }
                    startChannelNetworkFetch(appCtx, session, cid);
                },
                error -> session.emitComplete(true));
    }

    private static void startChannelNetworkFetch(@NonNull Context appCtx,
                                                 @NonNull Session session,
                                                 @NonNull String channelId) {
        ContentService contentService = YouTubeServiceManager.instance().getContentService();
        if (contentService == null) {
            sMain.post(() -> session.emitComplete(true));
            return;
        }
        final List<VideoGroup> collected = new ArrayList<>();
        session.mChannelDisposable = RxHelper.execute(
                contentService.getChannelObserve(channelId),
                (List<MediaGroup> mediaGroups) -> {
                    if (session.mCancelled || mediaGroups == null) return;
                    List<VideoGroup> converted = new ArrayList<>(mediaGroups.size());
                    for (MediaGroup mg : mediaGroups) {
                        if (mg == null || mg.isEmpty()) continue;
                        VideoGroup vg = VideoGroup.from(mg);
                        if (vg != null && !vg.isEmpty()) {
                            converted.add(vg);
                            collected.add(vg);
                        }
                    }
                    if (!converted.isEmpty()) {
                        session.emitBatch(converted);
                    }
                },
                error -> {
                    if (!collected.isEmpty()) {
                        ChannelFastCache.putChannel(appCtx, channelId, collected);
                    }
                    session.emitComplete(collected.isEmpty());
                },
                () -> {
                    if (!collected.isEmpty()) {
                        ChannelFastCache.putChannel(appCtx, channelId, collected);
                    }
                    session.emitComplete(false);
                });
    }

    @Nullable
    private static String resolveAuthorHint(@NonNull Video video) {
        String fallbackDate = video.publishedDate != null ? video.publishedDate
                : (video.mediaItem != null ? video.mediaItem.getProductionDate() : null);
        VideoCardMetaPolicy.CardMeta meta = VideoCardMetaPolicy.resolve(
                video.author, video.getSecondTitle(), fallbackDate, false);
        if (!TextUtils.isEmpty(meta.channel)) {
            return meta.channel;
        }
        return !TextUtils.isEmpty(video.author) ? video.author : null;
    }
}

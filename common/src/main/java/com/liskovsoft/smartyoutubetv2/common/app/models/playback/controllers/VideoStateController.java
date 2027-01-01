package com.liskovsoft.smartyoutubetv2.common.app.models.playback.controllers;

import android.text.TextUtils;

import com.liskovsoft.mediaserviceinterfaces.data.MediaItemMetadata;
import com.liskovsoft.sharedutils.helpers.Helpers;
import com.liskovsoft.sharedutils.mylogger.Log;
import com.liskovsoft.smartyoutubetv2.common.R;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Playlist;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.BasePlayerController;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.manager.PlayerUI;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.service.LiveEdgePolicy;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.service.VideoStateService.State;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.service.WatchProgressPolicy;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.AppDialogPresenter;
import com.liskovsoft.smartyoutubetv2.common.exoplayer.selector.FormatItem;
import com.liskovsoft.smartyoutubetv2.common.misc.MediaServiceManager;
import com.liskovsoft.smartyoutubetv2.common.misc.ScreensaverManager;
import com.liskovsoft.smartyoutubetv2.common.prefs.GeneralData;
import com.liskovsoft.smartyoutubetv2.common.utils.AppDialogUtil;
import com.liskovsoft.smartyoutubetv2.common.utils.Utils;
import com.liskovsoft.youtubeapi.service.internal.MediaServiceData;

import javax.annotation.Nullable;

public class VideoStateController extends BasePlayerController {
    private static final String TAG = VideoStateController.class.getSimpleName();
    private static final long MUSIC_VIDEO_MAX_DURATION_MS = 6 * 60 * 1000;
    private static final long NEAR_LIVE_EDGE_MS = 60_000;
    private static final long DEFAULT_LIVE_BUFFER_MS = 60_000; // Minimum issues
    private static final long OFFICIAL_LIVE_BUFFER_MS = 15_000; // Official app buffer
    private static final long LIVE_BUFFER_MS = OFFICIAL_LIVE_BUFFER_MS;
    private static final long SHORT_LIVE_BUFFER_MS = 0; // Note, on buffer lower than the 60sec you'll notice segment skip
    private static final long BEGIN_THRESHOLD_MS = 10_000;
    private static final long EMBED_THRESHOLD_MS = 30_000;
    private static final int HISTORY_UPDATE_INTERVAL_MINUTES = 3; // Sync history every x minutes
    private boolean mIsPlayEnabled;
    private boolean mIsPlayBlocked;
    private int mTickleCount;
    private boolean mIncognito;
    private final Runnable mUpdateHistory = this::saveState;
    private final Runnable mDebouncedRemoteHistory = this::syncRemoteHistoryOnly;
    private final Runnable mLocalCheckpoint = this::runLocalCheckpoint;
    private long mNewVideoTimeMs;
    private String mActiveVideoId;
    private String mPositionRestoredVideoId;
    private boolean mIsSameSessionReload;
    private long mLastRestoredPosMs;
    private long mLastRestoreAtMs;
    private long mLastRemoteHistorySyncMs;
    @Nullable
    private Boolean mRestoreLiveEdge;
    private long mSleepTimerStartMs;

    @Override
    public void onInit() {
        mSleepTimerStartMs = System.currentTimeMillis();
    }

    /**
     * Fired after user clicked on video in browse activity<br/>
     * or video is opened from the intent
     */
    @Override
    public void onNewVideo(Video item) {
        if (item == null) {
            return;
        }

        Utils.removeCallbacks(mUpdateHistory);
        Utils.removeCallbacks(mDebouncedRemoteHistory);
        Utils.removeCallbacks(mLocalCheckpoint);

        boolean sameVideo = item.equals(getVideo());
        // Ensure that we aren't running on presenter init stage
        if (getPlayer() != null && getPlayer().containsMedia()) {
            // NOTE: even for the same videos it's good to save state (switch from embed, video reload etc)
            // Reset auto-save history timer
            mTickleCount = 0;
            // Save state of the previous video.
            // In case video opened from phone and other stuff.
            saveState();
            if (WatchProgressPolicy.isEnhancedResumeEnabled() && getStateService() != null) {
                getStateService().persistNowSync();
            }
        }

        if (!sameVideo) {
            mNewVideoTimeMs = System.currentTimeMillis();
            mLastRemoteHistorySyncMs = 0L;
        }
        mIsSameSessionReload = sameVideo;
        mActiveVideoId = item.videoId;
        mPositionRestoredVideoId = null;
        mLastRestoredPosMs = 0L;
        mLastRestoreAtMs = 0L;

        setPlayEnabled(true); // video just added

        getPlayerData().setTempVideoFormat(null);

        enableIncognitoIfNeeded(item);

        // Don't do reset on videoLoaded state because this will influences minimized music videos.
        resetPositionIfNeeded(item);
        resetGlobalSpeedIfNeeded();
    }

    @Override
    public boolean onPreviousClicked() {
        // Seek to the start on prev
        if (getPlayer() != null && getPlayer().getPositionMs() > BEGIN_THRESHOLD_MS) {
            mLastRestoreAtMs = 0L;
            saveState(); // in case the user wants to go to previous video
            getPlayer().setPositionMs(100);
            mRestoreLiveEdge = false;
            return true;
        }

        // Pass to others handlers
        return false;
    }

    @Override
    public boolean onNextClicked() {
        // Seek to the actual live position on next
        if (trySeekToLiveEdge()) {
            return true;
        }

        setPlayEnabled(true);

        saveState();

        clearStateOfNextVideo();

        return false;
    }

    @Override
    public void onSuggestionItemClicked(Video item) {
        setPlayEnabled(true); // autoplay video from suggestions

        saveState();
    }

    @Override
    public void onEngineInitialized() {
        // Reset auto-save history timer
        mTickleCount = 0;

        mSleepTimerStartMs = System.currentTimeMillis();
        Video current = getVideo();
        if (current != null && current.videoId != null && TextUtils.equals(mActiveVideoId, current.videoId)) {
            mIsSameSessionReload = true;
            mPositionRestoredVideoId = null;
        }
    }

    @Override
    public void onEngineReleased() {
        Utils.removeCallbacks(mUpdateHistory);
        Utils.removeCallbacks(mDebouncedRemoteHistory);
        Utils.removeCallbacks(mLocalCheckpoint);
        if (getPlayer() == null) {
            return;
        }

        // Save previous state
        if (getPlayer().containsMedia()) {
            setPlayEnabled(getPlayer().getPlayWhenReady());
            saveState();
            if (WatchProgressPolicy.isEnhancedResumeEnabled() && getStateService() != null) {
                getStateService().persistNowSync();
            }
        }
    }

    @Override
    public void onViewPaused() {
        if (WatchProgressPolicy.isEnhancedResumeEnabled()) {
            flushStateNow();
        }
    }

    /**
     * Immediately persists current playback position locally (synchronously to disk) and triggers
     * a YouTube server history ping when due. Safe to call from {@code onPause}, {@code onStop},
     * {@code onAppEnteredBackground}, and {@code MiniPlayerBar.close}.
     */
    public void flushStateNow() {
        if (isMutedEmbed() || getPlayer() == null || !getPlayer().containsMedia()) {
            return;
        }
        savePosition(-1L);
        if (getStateService() != null) {
            getStateService().persistNowSync();
        }
        if (!isBeginEmbed()) {
            updateHistory();
            syncWithPlaylists();
        }
    }

    @Override
    public boolean onKeyDown(int keyCode) {
        mSleepTimerStartMs = System.currentTimeMillis();

        // Remove error msg if needed
        if (getPlayer() != null && getPlayerData().getSleepTimerHours() > 0) {
            getPlayer().setVideo(getVideo());
        }

        return false;
    }

    @Override
    public void onTickle() {
        if (getPlayer() == null || !getPlayer().isEngineInitialized()) {
            return;
        }

        if (WatchProgressPolicy.isEnhancedResumeEnabled()) {
            if (getPlayer().isPlaying()) {
                runLocalCheckpoint();
            }
        } else if (++mTickleCount > HISTORY_UPDATE_INTERVAL_MINUTES && getPlayer().isPlaying()) {
            mTickleCount = 0;
            saveState();
        }

        checkSleepTimer();
    }

    private void checkSleepTimer() {
        if (getPlayer() == null) {
            return;
        }

        float sleepHours = getPlayerData().getSleepTimerHours();
        if (sleepHours > 0 && System.currentTimeMillis() - mSleepTimerStartMs > sleepHours * 60 * 60 * 1_000) {
            getPlayer().setPlayWhenReady(false);
            getPlayer().setTitle(getContext().getString(R.string.player_sleep_timer)
                    + " (" + getContext().getResources().getQuantityString(R.plurals.hours, (int) sleepHours, Helpers.toString(sleepHours)) + ")");
            getPlayer().showOverlay(true);
            Helpers.enableScreensaver(getActivity());
        }
    }

    @Override
    public void onMetadata(MediaItemMetadata metadata) {
        // Channel info should be loaded at this point
        if (getVideo() != null && !getVideo().isRemote) {
            restoreSubtitleFormat();
        }

        // Need to contain channel id
        restoreSpeedAndPositionIfNeeded();

        // NOTE: needed for the restore after oom crash?
        saveState(); // start watching?
    }

    @Override
    public void onSeekPositionChanged(long positionMs) {
        mLastRestoreAtMs = 0L;
        mRestoreLiveEdge = false;
        if (WatchProgressPolicy.isEnhancedResumeEnabled()) {
            if (!isMutedEmbed()) {
                savePosition(positionMs);
            }
            Utils.removeCallbacks(mDebouncedRemoteHistory);
            Utils.postDelayed(mDebouncedRemoteHistory, 2_000);
            return;
        }
        // Debounce history/state writes across rapid double-taps and scrubbing so seeks never
        // contend with main-thread state serialization or redundant history network pings.
        Utils.removeCallbacks(mUpdateHistory);
        Utils.postDelayed(mUpdateHistory, 2_000);
    }

    @Override
    public void onEngineError(int type, int rendererIndex, Throwable error) {
        if (getPlayer() == null) {
            return;
        }

        // Oops. Error happens while playing (network lost etc).
        if (getPlayer().getPositionMs() > 1_000) {
            saveState();
        }
    }

    @Override
    public void onVideoLoaded(Video item) {
        // Actual video that match currently loaded one.
        //mVideo = item;

        // Restore formats again.
        // Maybe this could help with Shield format problem.
        // NOTE: produce multi thread exception:
        // Attempt to read from field 'java.util.TreeMap$TreeMapEntry java.util.TreeMap$TreeMapEntry.left' on a null object reference (TrackSelectorManager.java:181)
        //restoreFormats();

        // In this state video length is not undefined.
        restoreState();
    }

    @Override
    public void onPlay() {
        setPlayEnabled(true);
        showHideScreensaver(false);
        // throttle seeking calls
        Utils.removeCallbacks(mUpdateHistory);
        Utils.removeCallbacks(mDebouncedRemoteHistory);

        if (WatchProgressPolicy.isEnhancedResumeEnabled()) {
            scheduleLocalCheckpoint();
        }

        if (shouldRestoreLiveEdge()) {
            trySeekToLiveEdge();
        }
    }

    @Override
    public void onPause() {
        setPlayEnabled(false);
        showHideScreensaver(true);
        Utils.removeCallbacks(mLocalCheckpoint);
        if (WatchProgressPolicy.isEnhancedResumeEnabled()) {
            if (!isMutedEmbed()) {
                savePosition(-1L);
                if (getStateService() != null) {
                    getStateService().persistNowSync();
                }
            }
            Utils.removeCallbacks(mDebouncedRemoteHistory);
            Utils.postDelayed(mDebouncedRemoteHistory, 2_000);
            return;
        }
        // throttle seeking calls
        Utils.postDelayed(mUpdateHistory, 10_000);
    }

    @Override
    public void onTrackSelected(FormatItem track) {
        //if (!getPlayer().isInPIPMode()) {
        //    if (track.getType() == FormatItem.TYPE_VIDEO) {
        //        if (getPlayerData().getFormat(FormatItem.TYPE_VIDEO).isPreset()) {
        //            mTempVideoFormat = track;
        //        } else {
        //            mTempVideoFormat = null;
        //            getPlayerData().setFormat(track);
        //        }
        //    } else {
        //        getPlayerData().setFormat(track);
        //    }
        //}

        //if (!getPlayer().isInPIPMode()) {
        //    if (track.getType() == FormatItem.TYPE_VIDEO) {
        //        mTempVideoFormat = getPlayerData().getFormat(FormatItem.TYPE_VIDEO).isPreset() ? track : null;
        //    }
        //}
    }

    @Override
    public void onPlayEnd() {
        Utils.removeCallbacks(mLocalCheckpoint);
        saveState();
        if (WatchProgressPolicy.isEnhancedResumeEnabled() && getStateService() != null) {
            getStateService().persistNowSync();
        }

        // Don't enable screensaver here, or you'll brake 'screen off' logic.
        showHideScreensaver(true);
    }

    @Override
    public void onBuffering() {
        // Restore speed on LIVE end or after seek
        restoreSpeedAndPositionIfNeeded();

        // Live stream starts to buffer after the end
        showHideScreensaver(true);

        initRestoreLiveEdge();
    }

    @Override
    public void onSourceChanged(Video item) {
        // At this stage video isn't loaded yet. So format switch isn't take any resources.
        restoreFormats();
    }

    @Override
    public void onSpeedChanged(float speed) {
        if (getVideo() == null
                || com.liskovsoft.smartyoutubetv2.common.exoplayer.other.PlaybackBufferHooks.sTransientSpeedActive) {
            return;
        }

        getPlayerData().setSpeed(getVideo().channelId, speed);
    }

    @Override
    public void onButtonClicked(int buttonId, int buttonState) {
        if (buttonId == R.id.action_video_speed) {
            onSpeedClicked(buttonState == PlayerUI.BUTTON_ON);
        }
    }

    @Override
    public void onButtonLongClicked(int buttonId, int buttonState) {
        if (buttonId == R.id.action_video_speed) {
            onSpeedLongClicked(buttonState == PlayerUI.BUTTON_ON);
        }
    }

    private void onSpeedClicked(boolean enabled) {
        if (getPlayer() == null || getVideo() == null) {
            return;
        }

        fitVideoIntoDialog();

        float lastSpeed = getPlayerData().getSpeed(getVideo().channelId);
        if (Helpers.floatEquals(lastSpeed, 1.0f)) {
            lastSpeed = getPlayerData().getLastSpeed();
        }
        State state = getStateService().getByVideoId(getVideo() != null ? getVideo().videoId : null);
        if (state != null && getPlayerData().isSpeedPerVideoEnabled()) {
            lastSpeed = !Helpers.floatEquals(1.0f, state.speed) ? state.speed : lastSpeed;
            getStateService().save(new State(state.video, state.positionMs, state.durationMs, enabled ? 1.0f : lastSpeed));
        }

        if (Helpers.floatEquals(lastSpeed, 1.0f) || getPlayerTweaksData().isSpeedButtonOldBehaviorEnabled()) {
            onSpeedLongClicked(enabled);
        } else {
            getPlayer().setSpeed(enabled ? 1.0f : lastSpeed);
        }
    }

    private void onSpeedLongClicked(boolean enabled) {
        fitVideoIntoDialog();

        AppDialogPresenter settingsPresenter = AppDialogPresenter.instance(getContext());

        // suppose live stream if buffering near the end
        // boolean isStream = Math.abs(player.getDuration() - player.getCurrentPosition()) < 10_000;
        settingsPresenter.appendCategory(AppDialogUtil.createSpeedListCategory(getContext(), getPlayer()));

        settingsPresenter.showDialog(getContext().getString(R.string.video_speed), () -> {
            State state = getStateService().getByVideoId(getVideo() != null ? getVideo().videoId : null);
            if (state != null && getPlayerData().isSpeedPerVideoEnabled()) {
                getStateService().save(new State(state.video, state.positionMs, state.durationMs, getPlayerData().getSpeed(getVideo().channelId)));
            }
        });
    }

    @Override
    public void onFinish() {
        Utils.removeCallbacks(mUpdateHistory);
        Utils.removeCallbacks(mDebouncedRemoteHistory);
        Utils.removeCallbacks(mLocalCheckpoint);
        mIncognito = false;
    }

    private void clearStateOfNextVideo() {
        if (getVideo() != null && getVideo().nextMediaItem != null) {
            resetPosition(Video.from(getVideo().nextMediaItem));
        }
    }

    /**
     * Reset position of currently opened music and live videos.
     */
    private void resetPositionIfNeeded(Video item) {
        if (getStateService() == null || item == null) {
            return;
        }

        if (item.fromCrashRestorer) {
            item.fromCrashRestorer = false;
            return;
        }

        State state = getStateService().getByVideoId(item.videoId);
        // Don't reset if doing switch from the embed to the fullscreen one
        boolean sameVideo = item.equals(getVideo());

        if (WatchProgressPolicy.isEnhancedResumeEnabled()) {
            boolean shouldReset = WatchProgressPolicy.shouldResetOnOpen(
                    state != null ? state.positionMs : 0L,
                    state != null ? state.durationMs : 0L,
                    item.isShorts,
                    item.isLive,
                    getPlayerTweaksData().isRememberPositionOfLiveVideosEnabled(),
                    item.isFullLive(),
                    sameVideo,
                    getPlayerTweaksData().isRememberPositionOfShortVideosEnabled());
            if (shouldReset) {
                resetPosition(item);
            }
            return;
        }

        // Reset position of music videos
        boolean isShort = state != null && state.durationMs < MUSIC_VIDEO_MAX_DURATION_MS
                && !getPlayerTweaksData().isRememberPositionOfShortVideosEnabled();
        boolean isVideoEnded = state != null && state.durationMs - state.positionMs < 3_000;
        boolean isLive = item.isLive;

        if (getPlayerTweaksData().isRememberPositionOfLiveVideosEnabled() && item.isFullLive()) {
            isLive = false;
        }

        if (sameVideo) {
            isShort = false;
        }

        if (isShort || isVideoEnded || isLive) {
            resetPosition(item);
        }
    }

    private void resetGlobalSpeedIfNeeded() {
        if (!getPlayerData().isAllSpeedEnabled()) {
            getPlayerData().setSpeed(1.0f);
        }
    }

    private void resetPosition(Video video) {
        if (video == null) {
            return;
        }

        video.markNotViewed();
        State state = getStateService().getByVideoId(video.videoId);

        if (state != null) {
            if (getPlayerData().isSpeedPerVideoEnabled()) {
                getStateService().save(new State(video, 0, state.durationMs, state.speed));
            } else {
                getStateService().removeByVideoId(video.videoId);
            }
        }
    }

    private void enableIncognitoIfNeeded(Video item) {
        if (item == null) {
            return;
        }

        // Enable incognito per session
        // Reset to default when player finished
        if (item.incognito) {
            mIncognito = true;
            item.incognito = false;
        }
    }

    private void restoreVideoFormat() {
        if (getPlayer() == null) {
            return;
        }

        if (getPlayerData().getTempVideoFormat() != null) {
            getPlayer().setFormat(getPlayerData().getTempVideoFormat());
        } else {
            getPlayer().setFormat(getPlayerData().getFormat(FormatItem.TYPE_VIDEO));
        }
    }

    private void restoreAudioFormat() {
        if (getPlayer() == null) {
            return;
        }

        getPlayer().setFormat(getPlayerData().getFormat(FormatItem.TYPE_AUDIO));
    }

    private void restoreSubtitleFormat() {
        if (getPlayer() == null) {
            return;
        }

        FormatItem result = getPlayerData().getFormat(FormatItem.TYPE_SUBTITLE);

        if (getPlayerData().isSubtitlesPerChannelEnabled()) {
            Video video = getPlayer().getVideo();
            if (video != null) {
                result = getPlayerData().isSubtitlesPerChannelEnabled(video.channelId)
                        ? getPlayerData().getLastSubtitleFormat() : FormatItem.SUBTITLE_NONE;
            }
        }

        getPlayer().setFormat(result);
    }

    private void scheduleLocalCheckpoint() {
        Utils.removeCallbacks(mLocalCheckpoint);
        Utils.postDelayed(mLocalCheckpoint, WatchProgressPolicy.LOCAL_CHECKPOINT_INTERVAL_MS);
    }

    private void runLocalCheckpoint() {
        if (!WatchProgressPolicy.isEnhancedResumeEnabled()
                || getPlayer() == null || !getPlayer().isEngineInitialized()) {
            return;
        }
        if (getPlayer().isPlaying() && !isMutedEmbed()) {
            savePosition(-1L);
            long now = System.currentTimeMillis();
            if (!isBeginEmbed() && WatchProgressPolicy.shouldSyncRemoteHistory(mLastRemoteHistorySyncMs, now)) {
                updateHistory();
                syncWithPlaylists();
            }
            scheduleLocalCheckpoint();
        }
    }

    private void syncRemoteHistoryOnly() {
        if (isMutedEmbed() || isBeginEmbed()) {
            return;
        }
        updateHistory();
        syncWithPlaylists();
    }

    private void saveState() {
        // Skip mini player, but don't save for the previews (mute enabled)
        if (isMutedEmbed()) {
            return;
        }

        savePosition(-1L);

        if (!isBeginEmbed()) {
            updateHistory();
            syncWithPlaylists();
        }
    }

    private void restoreState() {
        if (getPlayer() == null) {
            return;
        }

        restorePosition();
        restorePendingPosition();
        // Player thinks that subs not enabled if I enable it too early (e.g. on source change event).
        //restoreSubtitleFormat();

        restoreVolume();
        restorePitch();
    }

    //private void persistState() {
    //    // Skip mini player, but don't save for the previews (mute enabled)
    //    if (isMutedEmbed() || isBeginEmbed()) {
    //        return;
    //    }
    //
    //    getStateService().persistState();
    //}

    private void savePosition(long explicitPositionMs) {
        if (WatchProgressPolicy.isIncognitoActive()) {
            return;
        }
        Video video = getVideo();

        if (video == null || getPlayer() == null || !getPlayer().containsMedia()) {
            return;
        }

        // Exceptional cases:
        // 1) Track is ended
        // 2) Pause on end enabled
        // 3) Watching live stream in real time
        long durationMs = getPlayer().getDurationMs();
        if (durationMs <= 0) {
            // Player is still buffering / duration unknown: never overwrite saved resume state as fully viewed.
            return;
        }
        long positionMs = explicitPositionMs >= 0L ? explicitPositionMs : getPlayer().getPositionMs();

        if (WatchProgressPolicy.isEnhancedResumeEnabled()) {
            State existing = getStateService().getByVideoId(video.videoId);
            boolean positionRestored = TextUtils.equals(mPositionRestoredVideoId, video.videoId);
            // Extra settle guard right after async seekTo() in restorePosition() so an early
            // onMetadata() callback cannot overwrite a restored timestamp with 0:00.
            long minSaveMs = WatchProgressPolicy.computeMinSavePositionMs(durationMs);
            if (mLastRestoreAtMs > 0L
                    && (System.currentTimeMillis() - mLastRestoreAtMs) < 1_500L
                    && mLastRestoredPosMs >= minSaveMs
                    && positionMs < minSaveMs) {
                return;
            }
            WatchProgressPolicy.SaveAction action = WatchProgressPolicy.classifySave(
                    positionMs,
                    durationMs,
                    video.isLive,
                    video.isShorts,
                    positionRestored,
                    existing != null && existing.positionMs > 0L);
            switch (action) {
                case IGNORE:
                    return;
                case SAVE_RESET:
                    resetPosition(video);
                    Playlist.instance().sync(video);
                    return;
                case SAVE_COMPLETED:
                    getStateService().save(new State(video, durationMs, durationMs, getPlayer().getSpeed()));
                    video.markFullyViewed();
                    Playlist.instance().sync(video);
                    return;
                case SAVE_IN_PROGRESS:
                    State state = new State(video, positionMs, durationMs, getPlayer().getSpeed());
                    getStateService().save(state);
                    video.sync(state);
                    Playlist.instance().sync(video);
                    return;
            }
        }

        long remainsMs = durationMs - positionMs;
        boolean isPositionActual = remainsMs > 1_000;
        boolean isLiveBroken = video.isLive && durationMs <= 30_000; // live without a history
        if (isPositionActual && !isLiveBroken) { // partially viewed
            State state = new State(video, positionMs, durationMs, getPlayer().getSpeed());
            getStateService().save(state);
            // Sync video. You could safely use it later to restore state.
            video.sync(state);
        } else { // fully viewed
            // Mark video as fully viewed. This could help to restore proper progress marker on the video card later.
            getStateService().save(new State(video, durationMs, durationMs, getPlayer().getSpeed()));
            video.markFullyViewed();
        }

        Playlist.instance().sync(video);
    }

    private void restorePosition() {
        Video item = getVideo();

        if (getPlayer() == null || item == null) {
            return;
        }

        State state = getStateService().getByVideoId(item.videoId);

        if (WatchProgressPolicy.isEnhancedResumeEnabled()) {
            long playerDurationMs = getPlayer().getDurationMs();
            long targetPosMs = 0L;
            if (item.isLive) {
                if (state == null || state.durationMs - state.positionMs < Math.max(NEAR_LIVE_EDGE_MS, getLiveThresholdMs())) {
                    targetPosMs = Math.max(0L, playerDurationMs - getLiveBufferMs());
                } else {
                    targetPosMs = state.positionMs;
                }
            } else {
                targetPosMs = WatchProgressPolicy.resolveResumePositionMs(
                        state != null ? state.positionMs : 0L,
                        state != null ? state.durationMs : 0L,
                        state != null ? state.timestamp : 0L,
                        item.startTimeSeconds,
                        item.percentWatched,
                        playerDurationMs,
                        item.isShorts,
                        item.isLive,
                        mIsSameSessionReload,
                        System.currentTimeMillis());
            }

            mPositionRestoredVideoId = item.videoId;
            mIsSameSessionReload = false;
            if (targetPosMs > 0L) {
                mLastRestoredPosMs = targetPosMs;
                mLastRestoreAtMs = System.currentTimeMillis();
                getPlayer().setPositionMs(targetPosMs);
            } else {
                mLastRestoredPosMs = 0L;
                mLastRestoreAtMs = 0L;
            }

            if (!mIsPlayBlocked) {
                boolean playEnabled = isPlayEnabled();
                getPlayer().setPlayWhenReady(playEnabled);
                if (!getPlayer().isOverlayShown()) {
                    getPlayer().showOverlay(!playEnabled);
                }
            }
            return;
        }

        boolean stateIsOutdated = isStateOutdated(state, item);
        if (stateIsOutdated) { // check that the user logged in
            // Web state is buggy on short videos (e.g. video clips)
            boolean isLongVideo = getPlayer().getDurationMs() > MUSIC_VIDEO_MAX_DURATION_MS;
            if (isLongVideo) {
                state = new State(item, item.getPositionMs());
            }
        }

        // Set actual position for live videos with uncommon length
        if (item.isLive && (state == null || state.durationMs - state.positionMs < Math.max(NEAR_LIVE_EDGE_MS, getLiveThresholdMs()))) {
            // Add buffer. Should I take into account segment offset???
            state = new State(item, getPlayer().getDurationMs() - getLiveBufferMs());
        }

        // Do I need to check that item isn't live? (state != null && !item.isLive)
        if (state != null) {
            getPlayer().setPositionMs(state.positionMs);
        }

        if (!mIsPlayBlocked) {
            boolean playEnabled = isPlayEnabled();
            getPlayer().setPlayWhenReady(playEnabled);
            if (!getPlayer().isOverlayShown()) {
                getPlayer().showOverlay(!playEnabled);
            }
        }
    }

    private void updateHistory() {
        Video video = getVideo();

        if (video == null || mIncognito || WatchProgressPolicy.isIncognitoActive()
                || getPlayer() == null || !getPlayer().containsMedia()
                || (video.isRemote && getRemoteControlData().isRemoteHistoryDisabled())
                || getGeneralData().getHistoryState() == GeneralData.HISTORY_DISABLED) {
            return;
        }

        if (WatchProgressPolicy.isEnhancedResumeEnabled()) {
            // Avoid sending YouTube server a bogus 3-second history ping before restorePosition() seeks.
            if (!TextUtils.equals(mPositionRestoredVideoId, video.videoId)
                    && getPlayer().getPositionMs() < WatchProgressPolicy.MIN_SAVE_POSITION_MS) {
                State existing = getStateService().getByVideoId(video.videoId);
                if (existing != null && existing.positionMs >= WatchProgressPolicy.MIN_SAVE_POSITION_MS) {
                    return;
                }
            }
            mLastRemoteHistorySyncMs = System.currentTimeMillis();
        }

        MediaServiceManager.instance().updateHistory(video, Math.max(getPlayer().getPositionMs(), 3_000)); // 0 == fully watched
    }

    /**
     * Restore position from description time code
     */
    private void restorePendingPosition() {
        if (getPlayer() == null || getVideo() == null) {
            return;
        }

        Video item = getVideo();

        if (item.pendingPosMs > 0) {
            getPlayer().setPositionMs(item.pendingPosMs);
            item.pendingPosMs = 0;
        }
    }

    private long mLastLiveEndSeekMs;

    private void restoreSpeedAndPositionIfNeeded() {
        if (getPlayer() == null || getVideo() == null) {
            return;
        }

        Video item = getVideo();

        boolean liveEnd = isLiveEnd();

        // Position (cooldown avoids rapid live-edge seek-buffer-seek oscillation)
        if (liveEnd) {
            long now = System.currentTimeMillis();
            if (now - mLastLiveEndSeekMs >= 5_000L) {
                mLastLiveEndSeekMs = now;
                getPlayer().setPositionMs(getPlayer().getDurationMs() - getLiveBufferMs());
            }
        }

        // Speed (do not fight temporary press-and-hold 2x speed while active)
        if (com.liskovsoft.smartyoutubetv2.common.exoplayer.other.PlaybackBufferHooks.sTransientSpeedActive) {
            return;
        }
        if (liveEnd || isMusicVideo()) {
            getPlayer().setSpeed(1.0f);
        } else {
            State state = getStateService().getByVideoId(item.videoId);
            float speed = getPlayerData().getSpeed(item.channelId);
            getPlayer().setSpeed(
                    state != null && getPlayerData().isSpeedPerVideoEnabled() ? state.speed :
                            getPlayerData().isAllSpeedEnabled() || item.channelId != null ? speed : 1.0f
            );
        }
    }

    public void blockPlay(boolean block) {
        mIsPlayBlocked = block;
    }

    public boolean isPlayEnabled() {
        return mIsPlayEnabled;
    }

    public void setPlayEnabled(boolean isPlayEnabled) {
        Log.d(TAG, "setPlayEnabled %s", isPlayEnabled);
        mIsPlayEnabled = isPlayEnabled;
    }

    private void restoreVolume() {
        if (getVideo() == null || getPlayer() == null) {
            return;
        }

        float newVolume = getPlayerData().getPlayerVolume();

        if (getPlayerTweaksData().isPlayerAutoVolumeEnabled()) {
            //newVolume *= getVideo().volume;
            //newVolume = getVideo().volume;
            if (newVolume < 1f) {
                newVolume *= getVideo().volume;
            } else {
                newVolume = getVideo().volume;
            }
        }

        if (getVideo().isShorts) {
            newVolume /= 2;
        }

        getPlayer().setVolume(newVolume);
    }

    private void restorePitch() {
        if (getPlayer() == null) {
            return;
        }

        getPlayer().setPitch(getPlayerData().getPitch());
    }

    private void restoreFormats() {
        restoreVideoFormat();
        restoreAudioFormat();
        // We don't know yet do we really need a subs.
        // NOTE: Some subs can hang the app.
        restoreSubtitleFormat();
    }

    private void showHideScreensaver(boolean show) {
        ScreensaverManager screensaverManager = getScreensaverManager();

        // Card previews shouldn't keep the screen on
        if (screensaverManager == null || isEmbedMuted()) {
            return;
        }

        if (show) {
            screensaverManager.enableChecked();
        } else {
            screensaverManager.disableChecked();
        }
    }

    private boolean isMusicVideo() {
        if (getVideo() == null) {
            return false;
        }

        Video item = getVideo();
        return item.belongsToMusic();
    }

    //private void setPositionMs(long positionMs) {
    //    boolean samePositions = Math.abs(positionMs - getPlayer().getPositionMs()) < BEGIN_THRESHOLD_MS;
    //    if (!samePositions) {
    //        getPlayer().setPositionMs(positionMs);
    //    }
    //}

    private boolean isStateOutdated(State state, Video item) {
        if (state == null) {
            return true;
        }

        // Web live position is broken. Ignore it.
        if (item.isLive || item.getPositionMs() <= 0) {
            return false;
        }

        float posPercents1 = state.positionMs * 100f / state.durationMs;
        float posPercents2 = item.getPositionMs() * 100f / item.getDurationMs();

        return (posPercents2 != 0 && Math.abs(posPercents1 - posPercents2) > 3) && state.timestamp < item.timestamp;
    }

    private void syncWithPlaylists() {
        Video video = getVideo();

        if (video == null) {
            return;
        }

        if (getMediaServiceData().isContentHidden(MediaServiceData.CONTENT_WATCHED_WATCH_LATER) && video.percentWatched > 95) { // remove fully watched
            MediaServiceManager.instance().removeFromWatchLaterPlaylist(video);
        }

        if (getGeneralData().isHideWatchedFromNotificationsEnabled()) { // remove any watched length
            MediaServiceManager.instance().hideNotification(video);
        }
    }

    private boolean isLiveEnd() {
        if (getPlayer() == null || getVideo() == null || !getVideo().isLive) {
            return false;
        }

        return getPlayer().getDurationMs() - getPlayer().getPositionMs() <= 1_000;
    }

    private long getLiveThresholdMs() {
        if (WatchProgressPolicy.isEnhancedResumeEnabled()) {
            return LiveEdgePolicy.AT_LIVE_EDGE_THRESHOLD_MS;
        }
        return getLiveBufferMs() + 5_000;
    }

    private long getLiveBufferMs() {
        if (WatchProgressPolicy.isEnhancedResumeEnabled()) {
            return LiveEdgePolicy.LOW_LATENCY_LIVE_OFFSET_MS;
        }
        return getPlayerTweaksData().isBufferOnStreamsDisabled() ? SHORT_LIVE_BUFFER_MS : LIVE_BUFFER_MS;
    }

    private boolean isMutedEmbed() {
        return isEmbedPlayer() && getPlayer() != null && Helpers.floatEquals(getPlayer().getVolume(), 0);
    }

    private boolean isBeginEmbed() {
        return isEmbedPlayer() && System.currentTimeMillis() - mNewVideoTimeMs <= EMBED_THRESHOLD_MS &&
                getPlayer() != null && getPlayer().getPositionMs() < getPlayer().getDurationMs();
    }

    private boolean trySeekToLiveEdge() {
        if (getPlayer() != null && isBehindLiveEdge()) {
            getPlayer().setPositionMs(getPlayer().getDurationMs() - getLiveBufferMs());
            mRestoreLiveEdge = getPlayerTweaksData().isLiveEdgeEnabled();
            return true;
        } else {
            return false;
        }
    }

    private boolean shouldRestoreLiveEdge() {
        return mRestoreLiveEdge != null && mRestoreLiveEdge && isBehindLiveEdge();
    }

    private void initRestoreLiveEdge() {
        if (mRestoreLiveEdge == null) {
            mRestoreLiveEdge = getPlayerTweaksData().isLiveEdgeEnabled() && isNearLiveEdge();
        }
    }

    private boolean isBehindLiveEdge() {
        return getVideo() != null && getPlayer() != null && getVideo().isLive && (getPlayer().getDurationMs() - getPlayer().getPositionMs() > getLiveThresholdMs());
    }

    private boolean isNearLiveEdge() {
        return getVideo() != null && getPlayer() != null && getVideo().isLive && (getPlayer().getDurationMs() - getPlayer().getPositionMs() < Math.max(NEAR_LIVE_EDGE_MS, getLiveThresholdMs()));
    }
}

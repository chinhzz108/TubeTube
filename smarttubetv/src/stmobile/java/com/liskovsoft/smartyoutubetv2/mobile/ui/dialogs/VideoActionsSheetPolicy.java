package com.liskovsoft.smartyoutubetv2.mobile.ui.dialogs;

import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Pure JVM policy determining which compact quick actions appear in the phone-native
 * {@link MobileVideoActionsSheet} bottom sheet when tapping the 3-dot overflow button.
 */
public final class VideoActionsSheetPolicy {
    public enum ActionId {
        OPEN_CHANNEL,
        SAVE_WATCH_LATER,
        SAVE_TO_PLAYLIST,
        PLAY_NEXT,
        ADD_TO_QUEUE,
        DOWNLOAD_OFFLINE,
        DOWNLOAD_PLAYLIST,
        SHARE,
        REMOVE_FROM_HISTORY,
        NOT_INTERESTED,
        MORE_OPTIONS
    }

    public static final class ContextInfo {
        public final boolean hasVideoId;
        public final boolean hasPlaylistId;
        public final boolean isLive;
        public final boolean isPlaylistCard;
        public final boolean canOpenChannel;
        public final boolean inSameChannel;
        public final boolean isHistory;
        public final boolean hasNotInterestedToken;
        public final boolean offlineSupported;
        public final boolean hasDownloadPlaylistHandler;
        public final boolean hasFallbackMore;

        public ContextInfo(boolean hasVideoId,
                           boolean hasPlaylistId,
                           boolean isLive,
                           boolean isPlaylistCard,
                           boolean canOpenChannel,
                           boolean inSameChannel,
                           boolean isHistory,
                           boolean hasNotInterestedToken,
                           boolean offlineSupported,
                           boolean hasDownloadPlaylistHandler,
                           boolean hasFallbackMore) {
            this.hasVideoId = hasVideoId;
            this.hasPlaylistId = hasPlaylistId;
            this.isLive = isLive;
            this.isPlaylistCard = isPlaylistCard;
            this.canOpenChannel = canOpenChannel;
            this.inSameChannel = inSameChannel;
            this.isHistory = isHistory;
            this.hasNotInterestedToken = hasNotInterestedToken;
            this.offlineSupported = offlineSupported;
            this.hasDownloadPlaylistHandler = hasDownloadPlaylistHandler;
            this.hasFallbackMore = hasFallbackMore;
        }
    }

    private VideoActionsSheetPolicy() {}

    public static List<ActionId> buildActions(ContextInfo info) {
        List<ActionId> out = new ArrayList<>();
        if (info == null) {
            return out;
        }
        if (info.canOpenChannel && !info.inSameChannel && !info.isPlaylistCard) {
            out.add(ActionId.OPEN_CHANNEL);
        }
        if (info.hasVideoId && !info.isPlaylistCard) {
            out.add(ActionId.SAVE_WATCH_LATER);
            out.add(ActionId.SAVE_TO_PLAYLIST);
            out.add(ActionId.PLAY_NEXT);
            out.add(ActionId.ADD_TO_QUEUE);
        }
        if (info.offlineSupported) {
            if (info.isPlaylistCard && info.hasDownloadPlaylistHandler) {
                out.add(ActionId.DOWNLOAD_PLAYLIST);
            } else if (info.hasVideoId && !info.isLive && !info.isPlaylistCard) {
                out.add(ActionId.DOWNLOAD_OFFLINE);
            }
        }
        if (info.hasVideoId || info.hasPlaylistId) {
            out.add(ActionId.SHARE);
        }
        if (info.isHistory) {
            out.add(ActionId.REMOVE_FROM_HISTORY);
        } else if (info.hasNotInterestedToken && !info.isPlaylistCard) {
            out.add(ActionId.NOT_INTERESTED);
        }
        if (info.hasFallbackMore) {
            out.add(ActionId.MORE_OPTIONS);
        }
        return out;
    }

    /** Builds a clean shareable YouTube URL for a video or playlist card. */
    @Nullable
    public static String shareUrl(@Nullable String videoId, @Nullable String playlistId) {
        if (videoId != null && !videoId.trim().isEmpty()) {
            return "https://youtu.be/" + videoId.trim();
        }
        if (playlistId != null && !playlistId.trim().isEmpty()) {
            return "https://www.youtube.com/playlist?list=" + playlistId.trim();
        }
        return null;
    }
}

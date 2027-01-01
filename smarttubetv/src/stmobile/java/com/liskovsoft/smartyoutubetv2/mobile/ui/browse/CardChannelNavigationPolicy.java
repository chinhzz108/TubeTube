package com.liskovsoft.smartyoutubetv2.mobile.ui.browse;

import androidx.annotation.Nullable;

/**
 * Pure JVM policy governing tapping a channel avatar/logo on video cards across Home, Search,
 * Subscriptions, History, Channel Uploads, and Notifications.
 */
public final class CardChannelNavigationPolicy {
    private CardChannelNavigationPolicy() {}

    /**
     * Resolves an immediately available YouTube channel ID (no network round-trip required).
     * Prefers the card's own {@code channelId}, then any cached mapping from {@code ChannelAvatarLoader}.
     */
    @Nullable
    public static String resolveImmediateChannelId(@Nullable String videoChannelId,
                                                   @Nullable String cachedAvatarChannelId) {
        if (videoChannelId != null && !videoChannelId.trim().isEmpty()) {
            return videoChannelId.trim();
        }
        if (cachedAvatarChannelId != null && !cachedAvatarChannelId.trim().isEmpty()
                && !cachedAvatarChannelId.startsWith("a:")) {
            return cachedAvatarChannelId.trim();
        }
        return null;
    }

    /**
     * True when tapping the channel logo can navigate to a channel page — either immediately via
     * {@code channelId} or via {@code ChannelPresenter.openChannel(Video)} metadata resolution.
     */
    public static boolean canOpenChannel(@Nullable String videoId,
                                         @Nullable String channelId,
                                         boolean belongsToChannelUploads,
                                         boolean isPlaylistAsChannel) {
        if (isPlaylistAsChannel) {
            return false;
        }
        return (channelId != null && !channelId.trim().isEmpty())
                || (videoId != null && !videoId.trim().isEmpty())
                || belongsToChannelUploads;
    }
}

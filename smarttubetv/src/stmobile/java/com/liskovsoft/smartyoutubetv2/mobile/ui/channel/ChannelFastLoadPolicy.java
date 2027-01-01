package com.liskovsoft.smartyoutubetv2.mobile.ui.channel;

/**
 * Pure JVM latency & caching policy for TubeTube's fast channel opening pipeline.
 */
public final class ChannelFastLoadPolicy {
    /** Hot RAM L1 cache TTL (5 minutes) — revisiting a channel renders in 0-2ms with zero network. */
    public static final long L1_TTL_MS = 5L * 60L * 1000L;
    /** Rust TTFC disk L2 SWR cache max age (30 minutes) — cold revisit renders in <5ms while refreshing. */
    public static final long L2_SWR_MAX_AGE_MS = 30L * 60L * 1000L;
    /** Cached channel header metadata TTL (15 minutes) to skip duplicate WatchNext metadata fetches. */
    public static final long HEADER_TTL_MS = 15L * 60L * 1000L;
    /** Max buffered batches per in-flight T=0ms prefetch session. */
    public static final int MAX_PREFETCH_BATCHES = 8;

    private ChannelFastLoadPolicy() {}

    public static boolean isL1Fresh(long savedAtMs, long nowMs) {
        long age = nowMs - savedAtMs;
        return savedAtMs > 0L && age >= 0L && age <= L1_TTL_MS;
    }

    public static boolean isL2Usable(long ageMs) {
        return ageMs >= 0L && ageMs <= L2_SWR_MAX_AGE_MS;
    }

    public static boolean isHeaderFresh(long savedAtMs, long nowMs) {
        long age = nowMs - savedAtMs;
        return savedAtMs > 0L && age >= 0L && age <= HEADER_TTL_MS;
    }

    /**
     * True when the channel header already has complete metadata (avatar + subscriber count +
     * subscription state resolved), allowing {@code MobileChannelFragment} to skip its redundant
     * secondary {@code getMetadataObserve} WatchNext round-trip (~300 KB JSON).
     */
    public static boolean hasCompleteHeader(boolean hasAvatar, boolean hasSubs, boolean subscriptionKnown) {
        return hasAvatar && subscriptionKnown && hasSubs;
    }

    /**
     * True when sort chips (Latest / Popular / Oldest) should be fetched. Deferred strictly until
     * the Videos tab is actually selected so the initial Channel Home load has zero extra HTTP contention.
     */
    public static boolean shouldFetchSortOptionsNow(int activeTabType, boolean alreadyRequested, boolean hasChannelId) {
        return hasChannelId && !alreadyRequested && activeTabType == ChannelTabsPolicy.TAB_VIDEOS;
    }

    /**
     * True when selecting a lazy tab may start its network request immediately instead of blocking
     * on the full multi-page Home continuation loop.
     */
    public static boolean canStartLazyTabFetch(int tabType,
                                               boolean initialLoadFinished,
                                               boolean firstBatchReceived,
                                               boolean hasTabContent,
                                               boolean alreadyFetched,
                                               boolean currentlyLoading) {
        if (tabType == ChannelTabsPolicy.TAB_HOME || tabType == ChannelTabsPolicy.TAB_SEARCH) {
            return false;
        }
        if (hasTabContent || alreadyFetched || currentlyLoading) {
            return false;
        }
        // Community Posts are never included in getChannelObserve() -> always fetch immediately!
        if (tabType == ChannelTabsPolicy.TAB_POSTS) {
            return true;
        }
        // Once the first channel batch has landed (or initial load finished), let user-selected
        // tabs fetch immediately instead of waiting on trailing Home playlist shelves.
        return initialLoadFinished || firstBatchReceived;
    }

    /** Builds a deterministic, filesystem-safe Rust TTFC disk cache key isolated per account. */
    public static String ttfcKey(String accountTag, String channelId) {
        String acct = sanitizeKeyPart(accountTag != null && !accountTag.isEmpty() ? accountTag : "guest");
        String chan = sanitizeKeyPart(channelId != null ? channelId : "");
        return "chan_" + acct + "_" + chan;
    }

    private static String sanitizeKeyPart(String raw) {
        StringBuilder sb = new StringBuilder(raw.length());
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')
                    || (c >= '0' && c <= '9') || c == '_' || c == '-') {
                sb.append(c);
            } else {
                sb.append('_');
            }
        }
        return sb.toString();
    }
}

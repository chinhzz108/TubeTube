package com.liskovsoft.smartyoutubetv2.mobile.ui.browse;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class VideoCardMetaPolicyTest {

    @Test
    public void standardEnglishHomeCardSplitsChannelViewsAndDate() {
        VideoCardMetaPolicy.CardMeta meta = VideoCardMetaPolicy.resolve(
                null,
                "Fireship \u2022 196K views \u2022 2 days ago",
                null,
                false);
        assertEquals("Fireship", meta.channel);
        assertEquals("196K views", meta.views);
        assertEquals("2 days ago", meta.publishedDate);
        assertEquals("196K views \u2022 2 days ago", meta.statsLine);
    }

    @Test
    public void vietnameseHomeCardStripsBidiAndSplitsMiddleDot() {
        VideoCardMetaPolicy.CardMeta meta = VideoCardMetaPolicy.resolve(
                "M\u1edbi", // badge leaked into MediaItem.getAuthor()
                "\u202AMixiGaming\u202C \u2022 \u202A1,2 Tr l\u01b0\u1ee3t xem \u00B7 2 ng\u00e0y tr\u01b0\u1edbc\u202C",
                null,
                false);
        assertEquals("MixiGaming", meta.channel);
        assertEquals("1,2 Tr l\u01b0\u1ee3t xem", meta.views);
        assertEquals("2 ng\u00e0y tr\u01b0\u1edbc", meta.publishedDate);
        assertEquals("1,2 Tr l\u01b0\u1ee3t xem \u2022 2 ng\u00e0y tr\u01b0\u1edbc", meta.statsLine);
    }

    @Test
    public void channelVideosTabOmittingAuthorStillShowsViewsAndPublishDate() {
        VideoCardMetaPolicy.CardMeta meta = VideoCardMetaPolicy.resolve(
                null,
                "196 N l\u01b0\u1ee3t xem \u2022 2 ng\u00e0y tr\u01b0\u1edbc",
                null,
                true);
        assertNull(meta.channel);
        assertEquals("196 N l\u01b0\u1ee3t xem", meta.views);
        assertEquals("2 ng\u00e0y tr\u01b0\u1edbc", meta.publishedDate);
        assertEquals("196 N l\u01b0\u1ee3t xem \u2022 2 ng\u00e0y tr\u01b0\u1edbc", meta.statsLine);
    }

    @Test
    public void channelVideoWithBadgeAuthorAndSingleDateNeverDropsDate() {
        VideoCardMetaPolicy.CardMeta meta = VideoCardMetaPolicy.resolve(
                "M\u1edbi",
                "2 ng\u00e0y tr\u01b0\u1edbc",
                null,
                true);
        assertNull(meta.channel);
        assertNull(meta.views);
        assertEquals("2 ng\u00e0y tr\u01b0\u1edbc", meta.publishedDate);
        assertEquals("2 ng\u00e0y tr\u01b0\u1edbc", meta.statsLine);
    }

    @Test
    public void fourPartSubtitlesWithLeadingOrTrailingBadgesPreserveViewsAndDate() {
        VideoCardMetaPolicy.CardMeta trailing = VideoCardMetaPolicy.resolve(
                null,
                "VTV24 \u2022 85 N l\u01b0\u1ee3t xem \u2022 5 gi\u1edd tr\u01b0\u1edbc \u2022 M\u1edbi",
                null,
                false);
        assertEquals("VTV24", trailing.channel);
        assertEquals("85 N l\u01b0\u1ee3t xem", trailing.views);
        assertEquals("5 gi\u1edd tr\u01b0\u1edbc", trailing.publishedDate);
        assertEquals("85 N l\u01b0\u1ee3t xem \u2022 5 gi\u1edd tr\u01b0\u1edbc", trailing.statsLine);

        VideoCardMetaPolicy.CardMeta leading = VideoCardMetaPolicy.resolve(
                "4K",
                "4K \u2022 Sony Music \u2022 12M views \u2022 3 weeks ago",
                null,
                false);
        assertEquals("Sony Music", leading.channel);
        assertEquals("12M views", leading.views);
        assertEquals("3 weeks ago", leading.publishedDate);
        assertEquals("12M views \u2022 3 weeks ago", leading.statsLine);
    }

    @Test
    public void reversedMetadataOrderDateBeforeViewsResolvesCleanly() {
        VideoCardMetaPolicy.CardMeta en = VideoCardMetaPolicy.resolve(
                "Veritasium",
                "Veritasium \u2022 Apr 15, 2026 \u2022 1.2M views",
                null,
                false);
        assertEquals("Veritasium", en.channel);
        assertEquals("1.2M views", en.views);
        assertEquals("Apr 15, 2026", en.publishedDate);
        assertEquals("1.2M views \u2022 Apr 15, 2026", en.statsLine);

        VideoCardMetaPolicy.CardMeta vi = VideoCardMetaPolicy.resolve(
                "Ph\u00ea Phim",
                "Ph\u00ea Phim \u2022 15 thg 4, 2026 \u2022 500 N l\u01b0\u1ee3t xem",
                null,
                false);
        assertEquals("Ph\u00ea Phim", vi.channel);
        assertEquals("500 N l\u01b0\u1ee3t xem", vi.views);
        assertEquals("15 thg 4, 2026", vi.publishedDate);
    }

    @Test
    public void spaceJoinedTileViewsAndDateSplitsWithBullet() {
        VideoCardMetaPolicy.CardMeta vi = VideoCardMetaPolicy.resolve(
                null,
                "MixiGaming \u2022 1,2 Tr l\u01b0\u1ee3t xem 3 tu\u1ea7n tr\u01b0\u1edbc",
                null,
                false);
        assertEquals("MixiGaming", vi.channel);
        assertEquals("1,2 Tr l\u01b0\u1ee3t xem", vi.views);
        assertEquals("3 tu\u1ea7n tr\u01b0\u1edbc", vi.publishedDate);
        assertEquals("1,2 Tr l\u01b0\u1ee3t xem \u2022 3 tu\u1ea7n tr\u01b0\u1edbc", vi.statsLine);

        VideoCardMetaPolicy.CardMeta en = VideoCardMetaPolicy.resolve(
                null,
                "196K views 2 days ago",
                null,
                true);
        assertNull(en.channel);
        assertEquals("196K views", en.views);
        assertEquals("2 days ago", en.publishedDate);
        assertEquals("196K views \u2022 2 days ago", en.statsLine);
    }

    @Test
    public void fallbackProductionDateAppendsOnlyWhenMissing() {
        VideoCardMetaPolicy.CardMeta added = VideoCardMetaPolicy.resolve(
                "VTV24",
                "VTV24 \u2022 240 N l\u01b0\u1ee3t xem",
                "2 ng\u00e0y tr\u01b0\u1edbc",
                false);
        assertEquals("2 ng\u00e0y tr\u01b0\u1edbc", added.publishedDate);
        assertEquals("240 N l\u01b0\u1ee3t xem \u2022 2 ng\u00e0y tr\u01b0\u1edbc", added.statsLine);

        VideoCardMetaPolicy.CardMeta noDup = VideoCardMetaPolicy.resolve(
                "VTV24",
                "VTV24 \u2022 240 N l\u01b0\u1ee3t xem \u2022 2 ng\u00e0y tr\u01b0\u1edbc",
                "2 ng\u00e0y tr\u01b0\u1edbc",
                false);
        assertEquals("240 N l\u01b0\u1ee3t xem \u2022 2 ng\u00e0y tr\u01b0\u1edbc", noDup.statsLine);
    }

    @Test
    public void digitStartingChannelNameOnHomeIsPreserved() {
        VideoCardMetaPolicy.CardMeta meta = VideoCardMetaPolicy.resolve(
                null,
                "24h Tin T\u1ee9c \u2022 40 N l\u01b0\u1ee3t xem \u2022 1 gi\u1edd tr\u01b0\u1edbc",
                null,
                false);
        assertEquals("24h Tin T\u1ee9c", meta.channel);
        assertEquals("40 N l\u01b0\u1ee3t xem \u2022 1 gi\u1edd tr\u01b0\u1edbc", meta.statsLine);
    }

    @Test
    public void channelHomeFeaturedGuestCreatorPreservesGuestChannel() {
        VideoCardMetaPolicy.CardMeta meta = VideoCardMetaPolicy.resolve(
                null,
                "Guest Creator \u2022 500K views \u2022 2 days ago",
                null,
                true);
        assertEquals("Guest Creator", meta.channel);
        assertEquals("500K views \u2022 2 days ago", meta.statsLine);
    }

    @Test
    public void liveStreamsAndBadgesClassifiedCorrectly() {
        assertTrue(VideoCardMetaPolicy.isBadgeToken("4K"));
        assertTrue(VideoCardMetaPolicy.isBadgeToken("M\u1edbi"));
        assertTrue(VideoCardMetaPolicy.isBadgeToken("CC"));
        assertFalse(VideoCardMetaPolicy.isBadgeToken("MixiGaming"));

        VideoCardMetaPolicy.CardMeta live = VideoCardMetaPolicy.resolve(
                null,
                "VTV24 \u2022 2,5 N ng\u01b0\u1eddi \u0111ang xem \u2022 LIVE",
                null,
                false);
        assertEquals("VTV24", live.channel);
        assertEquals("2,5 N ng\u01b0\u1eddi \u0111ang xem", live.views);
        assertEquals("2,5 N ng\u01b0\u1eddi \u0111ang xem", live.statsLine);

        VideoCardMetaPolicy.CardMeta streamed = VideoCardMetaPolicy.resolve(
                null,
                "Channel \u2022 10K views \u2022 \u0110\u00e3 ph\u00e1t tr\u1ef1c ti\u1ebfp 3 gi\u1edd tr\u01b0\u1edbc",
                null,
                false);
        assertEquals("\u0110\u00e3 ph\u00e1t tr\u1ef1c ti\u1ebfp 3 gi\u1edd tr\u01b0\u1edbc", streamed.publishedDate);
    }

    @Test
    public void lockupFullSubtitleInRawAuthorExtractsCleanChannelName() {
        assertEquals("MixiGaming",
                VideoCardMetaPolicy.extractCleanAuthorCandidate(
                        "MixiGaming \u2022 1,2 Tr l\u01b0\u1ee3t xem \u2022 2 ng\u00e0y tr\u01b0\u1edbc"));
        assertNull(VideoCardMetaPolicy.extractCleanAuthorCandidate("@mixigaming"));
        assertNull(VideoCardMetaPolicy.extractCleanAuthorCandidate("4K"));
    }
}

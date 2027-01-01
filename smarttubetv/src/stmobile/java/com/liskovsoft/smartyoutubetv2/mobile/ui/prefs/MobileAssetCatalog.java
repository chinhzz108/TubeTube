package com.liskovsoft.smartyoutubetv2.mobile.ui.prefs;

import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup;
import com.liskovsoft.smartyoutubetv2.tv.R;

/**
 * Registry and UI lookup policy for TubeTube's optimized 100-Asset Kakashi Visual Pack
 * (`tt_asset_*`, 100 pure vector & gradient XML drawables, ~5.5 KB DEFLATE-compressed in APK).
 */
public final class MobileAssetCatalog {
    public static final int TOTAL_ASSET_COUNT = 100;

    public static final class AssetEntry {
        public final String key;
        public final int drawableResId;
        public final String label;
        public final String group;

        public AssetEntry(String key, int drawableResId, String label, String group) {
            this.key = key;
            this.drawableResId = drawableResId;
            this.label = label;
            this.group = group;
        }
    }

    private static final int[] SHELF_ACCENT_BARS = {
            R.drawable.tt_asset_deco_shelf_bar_cyan,
            R.drawable.tt_asset_deco_shelf_bar_violet,
            R.drawable.tt_asset_deco_shelf_bar_emerald,
            R.drawable.tt_asset_deco_shelf_bar_crimson
    };

    /** Pure string manifest of all 100 assets for JVM unit test verification. */
    public static final String[] ALL_100_ASSET_KEYS = {
            // A. 12 Themes
            "tt_asset_theme_chidori_banner", "tt_asset_theme_chidori_pill",
            "tt_asset_theme_sharingan_banner", "tt_asset_theme_sharingan_pill",
            "tt_asset_theme_sakura_banner", "tt_asset_theme_sakura_pill",
            "tt_asset_theme_konoha_banner", "tt_asset_theme_konoha_pill",
            "tt_asset_theme_hokage_banner", "tt_asset_theme_hokage_pill",
            "tt_asset_theme_kamui_banner", "tt_asset_theme_kamui_pill",
            // B. 16 Settings squircle badges
            "tt_asset_badge_account", "tt_asset_badge_theme", "tt_asset_badge_decor",
            "tt_asset_badge_playback", "tt_asset_badge_equalizer", "tt_asset_badge_subtitles",
            "tt_asset_badge_notifications", "tt_asset_badge_datasaver", "tt_asset_badge_shorts",
            "tt_asset_badge_incognito", "tt_asset_badge_offline", "tt_asset_badge_advanced",
            "tt_asset_badge_update", "tt_asset_badge_about", "tt_asset_badge_watch_later",
            "tt_asset_badge_liked",
            // C. 14 Category icons
            "tt_asset_cat_watch_later", "tt_asset_cat_playlists", "tt_asset_cat_liked",
            "tt_asset_cat_music", "tt_asset_cat_gaming", "tt_asset_cat_live",
            "tt_asset_cat_sports", "tt_asset_cat_news", "tt_asset_cat_channels",
            "tt_asset_cat_kids", "tt_asset_cat_trending", "tt_asset_cat_movies",
            "tt_asset_cat_podcasts", "tt_asset_cat_my_videos",
            // D. 12 Empty-state & hero illustrations
            "tt_asset_illus_empty_notifications", "tt_asset_illus_empty_history",
            "tt_asset_illus_empty_playlists", "tt_asset_illus_empty_subscriptions",
            "tt_asset_illus_empty_offline", "tt_asset_illus_empty_search",
            "tt_asset_illus_offline_network", "tt_asset_illus_channel_empty",
            "tt_asset_illus_signin_welcome", "tt_asset_illus_about_hero",
            "tt_asset_illus_incognito", "tt_asset_illus_update_rocket",
            // E. 12 Decorative surfaces & dividers
            "tt_asset_deco_shelf_bar_cyan", "tt_asset_deco_shelf_bar_crimson",
            "tt_asset_deco_shelf_bar_emerald", "tt_asset_deco_shelf_bar_violet",
            "tt_asset_deco_divider_glow", "tt_asset_deco_card_surface",
            "tt_asset_deco_hero_card", "tt_asset_deco_toolbar_accent",
            "tt_asset_deco_avatar_ring", "tt_asset_deco_chip_watch_later",
            "tt_asset_deco_chip_liked", "tt_asset_deco_chip_active_glow",
            // F. 12 Kakashi / Ninja motifs
            "tt_asset_motif_chidori_bolt", "tt_asset_motif_sharingan_ring",
            "tt_asset_motif_shuriken_star", "tt_asset_motif_kunai_badge",
            "tt_asset_motif_konoha_swirl", "tt_asset_motif_anbu_crest",
            "tt_asset_motif_kamui_spiral", "tt_asset_motif_sakura_petal",
            "tt_asset_motif_wave_pattern", "tt_asset_motif_cloud_crimson",
            "tt_asset_motif_headband_plate", "tt_asset_motif_sparkle_burst",
            // G. 12 Player & audio duotone badges/icons
            "tt_asset_player_badge_4k", "tt_asset_player_badge_hd",
            "tt_asset_player_badge_live", "tt_asset_player_badge_audio",
            "tt_asset_player_ic_eq", "tt_asset_player_ic_ambient",
            "tt_asset_player_ic_bluetooth", "tt_asset_player_ic_speed",
            "tt_asset_player_ic_sleep", "tt_asset_player_ic_transcript",
            "tt_asset_player_ic_chapters", "tt_asset_player_ic_queue",
            // H. 10 Notification & reaction badges
            "tt_asset_notif_reply", "tt_asset_notif_heart",
            "tt_asset_notif_mention", "tt_asset_notif_upload",
            "tt_asset_notif_live", "tt_asset_notif_premiere",
            "tt_asset_notif_pinned", "tt_asset_notif_community",
            "tt_asset_notif_milestone", "tt_asset_notif_verified"
    };

    private MobileAssetCatalog() {}

    /** Cycles through 4 luminous gradient vertical bars for Home & Channel shelves. */
    public static int shelfBarForIndex(int position) {
        int len = SHELF_ACCENT_BARS.length;
        int idx = ((position % len) + len) % len;
        return SHELF_ACCENT_BARS[idx];
    }

    /** Maps a Browse section ID to its colorful category vector icon, or 0 if generic. */
    public static int categoryIconForSection(int sectionId) {
        switch (sectionId) {
            case MediaGroup.TYPE_USER_PLAYLISTS:
            case MediaGroup.TYPE_PLAYBACK_QUEUE:
                return R.drawable.tt_asset_cat_playlists;
            case MediaGroup.TYPE_MUSIC:
                return R.drawable.tt_asset_cat_music;
            case MediaGroup.TYPE_GAMING:
                return R.drawable.tt_asset_cat_gaming;
            case MediaGroup.TYPE_LIVE:
                return R.drawable.tt_asset_cat_live;
            case MediaGroup.TYPE_SPORTS:
                return R.drawable.tt_asset_cat_sports;
            case MediaGroup.TYPE_NEWS:
                return R.drawable.tt_asset_cat_news;
            case MediaGroup.TYPE_CHANNEL_UPLOADS:
                return R.drawable.tt_asset_cat_channels;
            case MediaGroup.TYPE_KIDS_HOME:
                return R.drawable.tt_asset_cat_kids;
            case MediaGroup.TYPE_TRENDING:
                return R.drawable.tt_asset_cat_trending;
            case MediaGroup.TYPE_MOVIES:
                return R.drawable.tt_asset_cat_movies;
            case MediaGroup.TYPE_MY_VIDEOS:
                return R.drawable.tt_asset_cat_my_videos;
            default:
                return 0;
        }
    }

    /** Builds the live gallery catalog referencing every single one of the 100 generated drawables. */
    public static AssetEntry[] allEntries() {
        return new AssetEntry[] {
                // A. 12 Themes
                new AssetEntry("tt_asset_theme_chidori_banner", R.drawable.tt_asset_theme_chidori_banner, "Chidori Banner", "Theme"),
                new AssetEntry("tt_asset_theme_chidori_pill", R.drawable.tt_asset_theme_chidori_pill, "Chidori Pill", "Theme"),
                new AssetEntry("tt_asset_theme_sharingan_banner", R.drawable.tt_asset_theme_sharingan_banner, "Sharingan Banner", "Theme"),
                new AssetEntry("tt_asset_theme_sharingan_pill", R.drawable.tt_asset_theme_sharingan_pill, "Sharingan Pill", "Theme"),
                new AssetEntry("tt_asset_theme_sakura_banner", R.drawable.tt_asset_theme_sakura_banner, "Sakura Banner", "Theme"),
                new AssetEntry("tt_asset_theme_sakura_pill", R.drawable.tt_asset_theme_sakura_pill, "Sakura Pill", "Theme"),
                new AssetEntry("tt_asset_theme_konoha_banner", R.drawable.tt_asset_theme_konoha_banner, "Konoha Banner", "Theme"),
                new AssetEntry("tt_asset_theme_konoha_pill", R.drawable.tt_asset_theme_konoha_pill, "Konoha Pill", "Theme"),
                new AssetEntry("tt_asset_theme_hokage_banner", R.drawable.tt_asset_theme_hokage_banner, "Hokage Banner", "Theme"),
                new AssetEntry("tt_asset_theme_hokage_pill", R.drawable.tt_asset_theme_hokage_pill, "Hokage Pill", "Theme"),
                new AssetEntry("tt_asset_theme_kamui_banner", R.drawable.tt_asset_theme_kamui_banner, "Kamui Banner", "Theme"),
                new AssetEntry("tt_asset_theme_kamui_pill", R.drawable.tt_asset_theme_kamui_pill, "Kamui Pill", "Theme"),
                // B. 16 Badges
                new AssetEntry("tt_asset_badge_account", R.drawable.tt_asset_badge_account, "Account", "Badge"),
                new AssetEntry("tt_asset_badge_theme", R.drawable.tt_asset_badge_theme, "Theme", "Badge"),
                new AssetEntry("tt_asset_badge_decor", R.drawable.tt_asset_badge_decor, "Decor", "Badge"),
                new AssetEntry("tt_asset_badge_playback", R.drawable.tt_asset_badge_playback, "Playback", "Badge"),
                new AssetEntry("tt_asset_badge_equalizer", R.drawable.tt_asset_badge_equalizer, "Equalizer", "Badge"),
                new AssetEntry("tt_asset_badge_subtitles", R.drawable.tt_asset_badge_subtitles, "Subtitles", "Badge"),
                new AssetEntry("tt_asset_badge_notifications", R.drawable.tt_asset_badge_notifications, "Alerts", "Badge"),
                new AssetEntry("tt_asset_badge_datasaver", R.drawable.tt_asset_badge_datasaver, "Data Saver", "Badge"),
                new AssetEntry("tt_asset_badge_shorts", R.drawable.tt_asset_badge_shorts, "Shorts", "Badge"),
                new AssetEntry("tt_asset_badge_incognito", R.drawable.tt_asset_badge_incognito, "Incognito", "Badge"),
                new AssetEntry("tt_asset_badge_offline", R.drawable.tt_asset_badge_offline, "Offline", "Badge"),
                new AssetEntry("tt_asset_badge_advanced", R.drawable.tt_asset_badge_advanced, "Advanced", "Badge"),
                new AssetEntry("tt_asset_badge_update", R.drawable.tt_asset_badge_update, "Update", "Badge"),
                new AssetEntry("tt_asset_badge_about", R.drawable.tt_asset_badge_about, "About", "Badge"),
                new AssetEntry("tt_asset_badge_watch_later", R.drawable.tt_asset_badge_watch_later, "Watch Later", "Badge"),
                new AssetEntry("tt_asset_badge_liked", R.drawable.tt_asset_badge_liked, "Liked", "Badge"),
                // C. 14 Category Icons
                new AssetEntry("tt_asset_cat_watch_later", R.drawable.tt_asset_cat_watch_later, "Watch Later", "Category"),
                new AssetEntry("tt_asset_cat_playlists", R.drawable.tt_asset_cat_playlists, "Playlists", "Category"),
                new AssetEntry("tt_asset_cat_liked", R.drawable.tt_asset_cat_liked, "Liked", "Category"),
                new AssetEntry("tt_asset_cat_music", R.drawable.tt_asset_cat_music, "Music", "Category"),
                new AssetEntry("tt_asset_cat_gaming", R.drawable.tt_asset_cat_gaming, "Gaming", "Category"),
                new AssetEntry("tt_asset_cat_live", R.drawable.tt_asset_cat_live, "Live", "Category"),
                new AssetEntry("tt_asset_cat_sports", R.drawable.tt_asset_cat_sports, "Sports", "Category"),
                new AssetEntry("tt_asset_cat_news", R.drawable.tt_asset_cat_news, "News", "Category"),
                new AssetEntry("tt_asset_cat_channels", R.drawable.tt_asset_cat_channels, "Channels", "Category"),
                new AssetEntry("tt_asset_cat_kids", R.drawable.tt_asset_cat_kids, "Kids", "Category"),
                new AssetEntry("tt_asset_cat_trending", R.drawable.tt_asset_cat_trending, "Trending", "Category"),
                new AssetEntry("tt_asset_cat_movies", R.drawable.tt_asset_cat_movies, "Movies", "Category"),
                new AssetEntry("tt_asset_cat_podcasts", R.drawable.tt_asset_cat_podcasts, "Podcasts", "Category"),
                new AssetEntry("tt_asset_cat_my_videos", R.drawable.tt_asset_cat_my_videos, "My Videos", "Category"),
                // D. 12 Illustrations
                new AssetEntry("tt_asset_illus_empty_notifications", R.drawable.tt_asset_illus_empty_notifications, "Bell Empty", "Art"),
                new AssetEntry("tt_asset_illus_empty_history", R.drawable.tt_asset_illus_empty_history, "History Empty", "Art"),
                new AssetEntry("tt_asset_illus_empty_playlists", R.drawable.tt_asset_illus_empty_playlists, "Playlists Art", "Art"),
                new AssetEntry("tt_asset_illus_empty_subscriptions", R.drawable.tt_asset_illus_empty_subscriptions, "Subs Art", "Art"),
                new AssetEntry("tt_asset_illus_empty_offline", R.drawable.tt_asset_illus_empty_offline, "Offline Art", "Art"),
                new AssetEntry("tt_asset_illus_empty_search", R.drawable.tt_asset_illus_empty_search, "Search Art", "Art"),
                new AssetEntry("tt_asset_illus_offline_network", R.drawable.tt_asset_illus_offline_network, "No Net Art", "Art"),
                new AssetEntry("tt_asset_illus_channel_empty", R.drawable.tt_asset_illus_channel_empty, "Channel Art", "Art"),
                new AssetEntry("tt_asset_illus_signin_welcome", R.drawable.tt_asset_illus_signin_welcome, "Sign-In Art", "Art"),
                new AssetEntry("tt_asset_illus_about_hero", R.drawable.tt_asset_illus_about_hero, "Kakashi Hero", "Art"),
                new AssetEntry("tt_asset_illus_incognito", R.drawable.tt_asset_illus_incognito, "Incognito Art", "Art"),
                new AssetEntry("tt_asset_illus_update_rocket", R.drawable.tt_asset_illus_update_rocket, "Rocket Update", "Art"),
                // E. 12 Decorative Surfaces
                new AssetEntry("tt_asset_deco_shelf_bar_cyan", R.drawable.tt_asset_deco_shelf_bar_cyan, "Bar Cyan", "Decor"),
                new AssetEntry("tt_asset_deco_shelf_bar_crimson", R.drawable.tt_asset_deco_shelf_bar_crimson, "Bar Crimson", "Decor"),
                new AssetEntry("tt_asset_deco_shelf_bar_emerald", R.drawable.tt_asset_deco_shelf_bar_emerald, "Bar Emerald", "Decor"),
                new AssetEntry("tt_asset_deco_shelf_bar_violet", R.drawable.tt_asset_deco_shelf_bar_violet, "Bar Violet", "Decor"),
                new AssetEntry("tt_asset_deco_divider_glow", R.drawable.tt_asset_deco_divider_glow, "Glow Divider", "Decor"),
                new AssetEntry("tt_asset_deco_card_surface", R.drawable.tt_asset_deco_card_surface, "Card Surface", "Decor"),
                new AssetEntry("tt_asset_deco_hero_card", R.drawable.tt_asset_deco_hero_card, "Hero Card", "Decor"),
                new AssetEntry("tt_asset_deco_toolbar_accent", R.drawable.tt_asset_deco_toolbar_accent, "Toolbar Sheen", "Decor"),
                new AssetEntry("tt_asset_deco_avatar_ring", R.drawable.tt_asset_deco_avatar_ring, "Avatar Ring", "Decor"),
                new AssetEntry("tt_asset_deco_chip_watch_later", R.drawable.tt_asset_deco_chip_watch_later, "WL Chip", "Decor"),
                new AssetEntry("tt_asset_deco_chip_liked", R.drawable.tt_asset_deco_chip_liked, "Liked Chip", "Decor"),
                new AssetEntry("tt_asset_deco_chip_active_glow", R.drawable.tt_asset_deco_chip_active_glow, "Active Glow", "Decor"),
                // F. 12 Kakashi / Ninja Motifs
                new AssetEntry("tt_asset_motif_chidori_bolt", R.drawable.tt_asset_motif_chidori_bolt, "Chidori Bolt", "Motif"),
                new AssetEntry("tt_asset_motif_sharingan_ring", R.drawable.tt_asset_motif_sharingan_ring, "Sharingan", "Motif"),
                new AssetEntry("tt_asset_motif_shuriken_star", R.drawable.tt_asset_motif_shuriken_star, "Shuriken", "Motif"),
                new AssetEntry("tt_asset_motif_kunai_badge", R.drawable.tt_asset_motif_kunai_badge, "Kunai", "Motif"),
                new AssetEntry("tt_asset_motif_konoha_swirl", R.drawable.tt_asset_motif_konoha_swirl, "Konoha Leaf", "Motif"),
                new AssetEntry("tt_asset_motif_anbu_crest", R.drawable.tt_asset_motif_anbu_crest, "ANBU Mask", "Motif"),
                new AssetEntry("tt_asset_motif_kamui_spiral", R.drawable.tt_asset_motif_kamui_spiral, "Kamui Vortex", "Motif"),
                new AssetEntry("tt_asset_motif_sakura_petal", R.drawable.tt_asset_motif_sakura_petal, "Sakura", "Motif"),
                new AssetEntry("tt_asset_motif_wave_pattern", R.drawable.tt_asset_motif_wave_pattern, "Seigaiha Wave", "Motif"),
                new AssetEntry("tt_asset_motif_cloud_crimson", R.drawable.tt_asset_motif_cloud_crimson, "Crimson Cloud", "Motif"),
                new AssetEntry("tt_asset_motif_headband_plate", R.drawable.tt_asset_motif_headband_plate, "Headband", "Motif"),
                new AssetEntry("tt_asset_motif_sparkle_burst", R.drawable.tt_asset_motif_sparkle_burst, "Sparkle", "Motif"),
                // G. 12 Player & Audio Icons
                new AssetEntry("tt_asset_player_badge_4k", R.drawable.tt_asset_player_badge_4k, "4K Badge", "Player"),
                new AssetEntry("tt_asset_player_badge_hd", R.drawable.tt_asset_player_badge_hd, "HD Badge", "Player"),
                new AssetEntry("tt_asset_player_badge_live", R.drawable.tt_asset_player_badge_live, "LIVE Badge", "Player"),
                new AssetEntry("tt_asset_player_badge_audio", R.drawable.tt_asset_player_badge_audio, "Audio Badge", "Player"),
                new AssetEntry("tt_asset_player_ic_eq", R.drawable.tt_asset_player_ic_eq, "Equalizer", "Player"),
                new AssetEntry("tt_asset_player_ic_ambient", R.drawable.tt_asset_player_ic_ambient, "Ambient", "Player"),
                new AssetEntry("tt_asset_player_ic_bluetooth", R.drawable.tt_asset_player_ic_bluetooth, "Bluetooth", "Player"),
                new AssetEntry("tt_asset_player_ic_speed", R.drawable.tt_asset_player_ic_speed, "Speed", "Player"),
                new AssetEntry("tt_asset_player_ic_sleep", R.drawable.tt_asset_player_ic_sleep, "Sleep Timer", "Player"),
                new AssetEntry("tt_asset_player_ic_transcript", R.drawable.tt_asset_player_ic_transcript, "Transcript", "Player"),
                new AssetEntry("tt_asset_player_ic_chapters", R.drawable.tt_asset_player_ic_chapters, "Chapters", "Player"),
                new AssetEntry("tt_asset_player_ic_queue", R.drawable.tt_asset_player_ic_queue, "Queue", "Player"),
                // H. 10 Notification Badges
                new AssetEntry("tt_asset_notif_reply", R.drawable.tt_asset_notif_reply, "Reply", "Notif"),
                new AssetEntry("tt_asset_notif_heart", R.drawable.tt_asset_notif_heart, "Heart", "Notif"),
                new AssetEntry("tt_asset_notif_mention", R.drawable.tt_asset_notif_mention, "Mention", "Notif"),
                new AssetEntry("tt_asset_notif_upload", R.drawable.tt_asset_notif_upload, "Upload", "Notif"),
                new AssetEntry("tt_asset_notif_live", R.drawable.tt_asset_notif_live, "Live Alert", "Notif"),
                new AssetEntry("tt_asset_notif_premiere", R.drawable.tt_asset_notif_premiere, "Premiere", "Notif"),
                new AssetEntry("tt_asset_notif_pinned", R.drawable.tt_asset_notif_pinned, "Pinned", "Notif"),
                new AssetEntry("tt_asset_notif_community", R.drawable.tt_asset_notif_community, "Community", "Notif"),
                new AssetEntry("tt_asset_notif_milestone", R.drawable.tt_asset_notif_milestone, "Milestone", "Notif"),
                new AssetEntry("tt_asset_notif_verified", R.drawable.tt_asset_notif_verified, "Verified", "Notif")
        };
    }
}

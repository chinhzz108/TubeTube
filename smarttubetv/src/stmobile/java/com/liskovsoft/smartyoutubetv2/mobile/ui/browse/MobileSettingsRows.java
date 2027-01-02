package com.liskovsoft.smartyoutubetv2.mobile.ui.browse;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import com.liskovsoft.smartyoutubetv2.common.app.models.data.SettingsItem;
import com.liskovsoft.smartyoutubetv2.mobile.notifications.MobileNotificationsLoader;
import com.liskovsoft.smartyoutubetv2.mobile.notifications.NotificationPollWorker;
import com.liskovsoft.smartyoutubetv2.mobile.offline.MobileOfflineActivity;
import com.liskovsoft.smartyoutubetv2.mobile.offline.OfflineDialogs;
import com.liskovsoft.smartyoutubetv2.mobile.offline.OfflineSupport;
import com.liskovsoft.smartyoutubetv2.mobile.stats.StatsDialogs;
import com.liskovsoft.smartyoutubetv2.mobile.stats.StatsReporter;
import com.liskovsoft.smartyoutubetv2.mobile.ui.about.MobileAboutActivity;
import com.liskovsoft.smartyoutubetv2.mobile.ui.dialogs.MobileAppDialogAdapter;
import com.liskovsoft.smartyoutubetv2.mobile.ui.playback.MobileAudioFxDialog;
import com.liskovsoft.smartyoutubetv2.mobile.ui.playback.SingleVideoDiskCache;
import com.liskovsoft.smartyoutubetv2.mobile.ui.prefs.MobileAmbientPrefs;
import com.liskovsoft.smartyoutubetv2.mobile.ui.prefs.MobileCardAvatarPrefs;
import com.liskovsoft.smartyoutubetv2.mobile.ui.prefs.MobileDataSaverPrefs;
import com.liskovsoft.smartyoutubetv2.mobile.ui.prefs.MobileDecorPrefs;
import com.liskovsoft.smartyoutubetv2.mobile.ui.prefs.MobileIncognitoPrefs;
import com.liskovsoft.smartyoutubetv2.mobile.ui.prefs.MobileInlinePreviewPrefs;
import com.liskovsoft.smartyoutubetv2.mobile.ui.prefs.MobileNotificationPrefs;
import com.liskovsoft.smartyoutubetv2.mobile.ui.prefs.MobilePlayerStylePrefs;
import com.liskovsoft.smartyoutubetv2.mobile.ui.prefs.MobileShortsPrefs;
import com.liskovsoft.smartyoutubetv2.mobile.ui.prefs.MobileThemePrefs;
import com.liskovsoft.smartyoutubetv2.mobile.update.MobileUpdateFlow;
import com.liskovsoft.smartyoutubetv2.mobile.update.ReleaseNotes;
import com.liskovsoft.smartyoutubetv2.tv.BuildConfig;
import com.liskovsoft.smartyoutubetv2.tv.R;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Decluttered, phone-native Settings list for TubeTube.
 *
 * Keeps only high-utility everyday rows on the main Settings screen (~12 rows with live value
 * subtitles), drops TV-only sections (Remote control TV receiver, HDMI Auto Frame Rate, DeArrow,
 * legacy TV About), and tucks power-user options inside a single <b>Advanced</b> dialog.
 */
public final class MobileSettingsRows {
    private static final int REQ_POST_NOTIFICATIONS = 4712;
    private static volatile boolean sThemeChanged;

    /** Bundled result holding display rows, live subtitles, icon badges, and all searchable items. */
    static final class BuiltSettings {
        final List<SettingsItem> items;
        final Map<SettingsItem, String> subtitles;
        final Map<SettingsItem, Integer> badges;
        final List<SettingsItem> allSearchItems;
        final Set<SettingsItem> scannable;

        BuiltSettings(List<SettingsItem> items,
                      Map<SettingsItem, String> subtitles,
                      Map<SettingsItem, Integer> badges,
                      List<SettingsItem> allSearchItems,
                      Set<SettingsItem> scannable) {
            this.items = items;
            this.subtitles = subtitles;
            this.badges = badges;
            this.allSearchItems = allSearchItems;
            this.scannable = scannable;
        }
    }

    private MobileSettingsRows() {}

    /** True once after Theme or Hide Shorts changed so Home recreates on resume. */
    static boolean consumeThemeChanged() {
        boolean changed = sThemeChanged;
        sThemeChanged = false;
        return changed;
    }

    /** Registers localized TV-only category/option filters on {@link MobileAppDialogAdapter}. */
    public static void registerPhoneDialogFilters(Context ctx) {
        if (ctx == null) return;
        Set<String> hiddenCats = new HashSet<>();
        int[] catRes = {
                R.string.key_remapping,
                R.string.screen_dimming,
                R.string.color_scheme,
                R.string.scale_ui,
                R.string.video_grid_scale,
                R.string.various_buttons,
                R.string.card_preview,
                R.string.cards_style,
                R.string.card_text_scroll_factor,
                R.string.player_buttons,
                R.string.player_ok_button_behavior,
                R.string.player_pixel_ratio,
                R.string.app_exit_shortcut,
                R.string.time_format
        };
        for (int id : catRes) {
            addNormalized(hiddenCats, safeString(ctx, id));
        }

        Set<String> hiddenOpts = new HashSet<>();
        int[] optRes = {
                R.string.oculus_quest_fix,
                R.string.amlogic_fix,
                R.string.sony_frame_drop_fix,
                R.string.amazon_frame_drop_fix,
                R.string.disable_screensaver,
                R.string.multi_profiles,
                R.string.disable_ok_long_press,
                R.string.player_exit_shortcut,
                R.string.search_exit_shortcut,
                R.string.return_to_launcher,
                R.string.focus_on_search_results,
                R.string.keyboard_auto_show,
                R.string.keyboard_fix,
                R.string.suggestions_horizontally_scrolled,
                R.string.dont_resize_video_to_fit_dialog,
                R.string.place_chat_left,
                R.string.place_comments_left,
                R.string.player_disable_suggestions,
                R.string.player_number_key_seek,
                R.string.player_speed_button_old_behavior,
                R.string.player_global_focus,
                R.string.player_ui_on_next,
                R.string.player_ui_animations,
                R.string.player_button_long_click,
                R.string.keep_finished_activities,
                R.string.disable_channels_service,
                R.string.hide_settings_section,
                R.string.app_corner_clock,
                R.string.player_corner_clock,
                R.string.player_corner_ending_time,
                R.string.channels_old_look,
                R.string.pinned_channel_rows,
                R.string.channels_filter,
                R.string.channel_search_bar,
                R.string.channels_auto_load,
                R.string.fullscreen_mode,
                R.string.hide_shorts_everywhere,
                R.string.hide_shorts,
                R.string.hide_shorts_from_search,
                R.string.hide_shorts_from_home,
                R.string.hide_shorts_channel,
                R.string.hide_shorts_from_history,
                R.string.hide_shorts_from_trending
        };
        for (int id : optRes) {
            addNormalized(hiddenOpts, safeString(ctx, id));
        }
        MobileAppDialogAdapter.setPhoneFilters(hiddenCats, hiddenOpts);
    }

    static List<SettingsItem> build(Activity context, List<SettingsItem> upstreamItems) {
        return buildStructured(context, upstreamItems).items;
    }

    static BuiltSettings buildStructured(@Nullable Activity context, @Nullable List<SettingsItem> upstreamItems) {
        List<SettingsItem> items = new ArrayList<>();
        Map<SettingsItem, String> subtitles = new IdentityHashMap<>();
        Map<SettingsItem, Integer> badges = new IdentityHashMap<>();
        List<SettingsItem> allSearch = new ArrayList<>();
        Set<SettingsItem> scannable = new HashSet<>();

        if (context == null) {
            if (upstreamItems != null) {
                items.addAll(upstreamItems);
                allSearch.addAll(upstreamItems);
            }
            return new BuiltSettings(items, subtitles, badges, allSearch, scannable);
        }

        registerPhoneDialogFilters(context);

        Set<String> droppedTitles = new HashSet<>();
        addNormalized(droppedTitles, safeString(context, R.string.settings_remote_control));
        addNormalized(droppedTitles, safeString(context, R.string.auto_frame_rate));
        addNormalized(droppedTitles, safeString(context, R.string.dearrow_provider));
        addNormalized(droppedTitles, safeString(context, R.string.settings_about));

        Set<String> advancedTitles = new HashSet<>();
        addNormalized(advancedTitles, safeString(context, R.string.settings_language_country));
        addNormalized(advancedTitles, safeString(context, R.string.settings_general));
        addNormalized(advancedTitles, safeString(context, R.string.settings_main_ui));
        addNormalized(advancedTitles, safeString(context, R.string.settings_player));
        addNormalized(advancedTitles, safeString(context, R.string.settings_search));
        addNormalized(advancedTitles, safeString(context, R.string.content_block_provider));
        addNormalized(advancedTitles, safeString(context, R.string.app_backup_restore));

        String accountsTitle = safeString(context, R.string.settings_accounts);
        List<SettingsItem> topUpstream = new ArrayList<>();
        List<SettingsItem> advancedUpstream = new ArrayList<>();
        if (upstreamItems != null) {
            for (SettingsItem item : upstreamItems) {
                if (item == null || item.title == null) continue;
                MobileSettingsPolicy.SectionPlacement placement =
                        MobileSettingsPolicy.classifyUpstreamSection(item.title, droppedTitles, advancedTitles);
                if (placement == MobileSettingsPolicy.SectionPlacement.TOP_LEVEL) {
                    topUpstream.add(item);
                    if (!accountsTitle.equals(item.title)) {
                        scannable.add(item);
                    }
                } else if (placement == MobileSettingsPolicy.SectionPlacement.ADVANCED) {
                    advancedUpstream.add(item);
                    scannable.add(item);
                }
            }
        }

        // 1. Account
        for (SettingsItem item : topUpstream) {
            if (accountsTitle.equals(item.title)) {
                addRow(items, allSearch, item, null, R.drawable.tt_asset_badge_account, subtitles, badges);
            }
        }

        // 2. Theme (System / Light / Dark + AMOLED Pure Black)
        addRow(items, allSearch,
                new SettingsItem(context.getString(R.string.mobile_theme_title),
                        () -> showThemePicker(context), R.drawable.settings_theme),
                themeSummary(context), R.drawable.tt_asset_badge_theme, subtitles, badges);

        // 2b. Decor & 100-Asset Pack (Color Accent Themes + Kakashi Motifs + Live 100-Asset Gallery)
        addRow(items, allSearch,
                new SettingsItem(context.getString(R.string.mobile_decor_title),
                        () -> MobileAssetGalleryDialog.show(context, () -> notifySettingsChanged(context)),
                        R.drawable.tt_asset_motif_sparkle_burst),
                decorSummary(context), R.drawable.tt_asset_badge_decor, subtitles, badges);

        // 3. Playback controls (Player style, Swipe gestures, Hold 2x, Mini-player)
        List<SettingsItem> playbackSubItems = buildPlaybackSubItems(context);
        addRow(items, allSearch,
                new SettingsItem(context.getString(R.string.mobile_settings_playback_group),
                        () -> showSubmenu(context, context.getString(R.string.mobile_settings_playback_group),
                                playbackSubItems),
                        R.drawable.settings_player_style),
                playbackSummary(context), R.drawable.tt_asset_badge_playback, subtitles, badges);
        allSearch.addAll(playbackSubItems);

        // 4. Audio Equalizer
        addRow(items, allSearch,
                new SettingsItem(context.getString(R.string.mobile_equalizer_title),
                        () -> MobileAudioFxDialog.show(context, null), R.drawable.settings_player_style),
                null, R.drawable.tt_asset_badge_equalizer, subtitles, badges);

        // 5. Subtitles (and any other kept top-level upstream items)
        for (SettingsItem item : topUpstream) {
            if (!accountsTitle.equals(item.title)) {
                addRow(items, allSearch, item, null, R.drawable.tt_asset_badge_subtitles, subtitles, badges);
            }
        }

        // 6. Notifications
        addRow(items, allSearch,
                new SettingsItem(context.getString(R.string.mobile_notifications_title),
                        () -> showNotificationsToggle(context), R.drawable.settings_notifications),
                notificationsSummary(context), R.drawable.tt_asset_badge_notifications, subtitles, badges);

        // 7. Data saver (4G/5G)
        addRow(items, allSearch,
                new SettingsItem(context.getString(R.string.mobile_data_saver_title),
                        () -> showDataSaverToggle(context), R.drawable.settings_player_style),
                onOffSummary(context, MobileDataSaverPrefs.isEnabled(context)),
                R.drawable.tt_asset_badge_datasaver, subtitles, badges);

        // 8. Hide Shorts
        addRow(items, allSearch,
                new SettingsItem(context.getString(R.string.mobile_hide_shorts_title),
                        () -> showHideShortsToggle(context), R.drawable.ic_shorts_nav_shorts),
                onOffSummary(context, MobileShortsPrefs.isHidden(context)),
                R.drawable.tt_asset_badge_shorts, subtitles, badges);

        // 9. Incognito
        addRow(items, allSearch,
                new SettingsItem(context.getString(R.string.mobile_incognito_title),
                        () -> showIncognitoToggle(context), R.drawable.browse_title_account),
                onOffSummary(context, MobileIncognitoPrefs.isEnabled(context)),
                R.drawable.tt_asset_badge_incognito, subtitles, badges);

        // 10. Offline saved videos
        if (OfflineSupport.isSupported()) {
            addRow(items, allSearch,
                    new SettingsItem(context.getString(R.string.mobile_offline_drawer_entry),
                            () -> context.startActivity(new Intent(context, MobileOfflineActivity.class)),
                            R.drawable.ic_modern_save),
                    null, R.drawable.tt_asset_badge_offline, subtitles, badges);
        }

        // 11. Advanced (power-user settings tucked cleanly out of sight)
        List<SettingsItem> advancedItems = buildAdvancedSubItems(context, advancedUpstream);
        addRow(items, allSearch,
                new SettingsItem(context.getString(R.string.mobile_settings_advanced_group),
                        () -> showSubmenu(context, context.getString(R.string.mobile_settings_advanced_group),
                                advancedItems),
                        R.drawable.ic_modern_settings),
                context.getString(R.string.mobile_settings_advanced_summary),
                R.drawable.tt_asset_badge_advanced, subtitles, badges);
        allSearch.addAll(advancedItems);

        // 12. Check for updates & About
        addRow(items, allSearch,
                new SettingsItem(context.getString(R.string.mobile_settings_check_updates,
                        ReleaseNotes.displayTag(BuildConfig.VERSION_NAME)),
                        () -> MobileUpdateFlow.checkInteractive(context, null),
                        R.drawable.ic_settings_update),
                null, R.drawable.tt_asset_badge_update, subtitles, badges);
        addRow(items, allSearch,
                new SettingsItem(context.getString(R.string.mobile_about_drawer_entry),
                        () -> context.startActivity(new Intent(context, MobileAboutActivity.class)),
                        R.drawable.ic_brand_logo),
                null, R.drawable.tt_asset_badge_about, subtitles, badges);

        return new BuiltSettings(items, subtitles, badges, allSearch, scannable);
    }

    private static List<SettingsItem> buildPlaybackSubItems(Activity context) {
        List<SettingsItem> list = new ArrayList<>();
        list.add(new SettingsItem(
                context.getString(R.string.mobile_player_style_title),
                () -> showPlayerStylePicker(context),
                R.drawable.settings_player_style));
        list.add(new SettingsItem(
                context.getString(R.string.mobile_swipe_gestures_title),
                () -> showSwipeGesturesToggle(context),
                R.drawable.settings_swipe_gestures));
        list.add(new SettingsItem(
                context.getString(R.string.mobile_hold_speed_title),
                () -> showHoldSpeedToggle(context),
                R.drawable.settings_swipe_gestures));
        list.add(new SettingsItem(
                context.getString(R.string.mobile_mini_player_title),
                () -> showMiniPlayerToggle(context),
                R.drawable.settings_player_style));
        return list;
    }

    private static List<SettingsItem> buildAdvancedSubItems(Activity context, List<SettingsItem> upstreamAdvanced) {
        List<SettingsItem> list = new ArrayList<>();
        list.add(new SettingsItem(
                context.getString(R.string.mobile_ambient_mode_title),
                () -> showAmbientModeToggle(context),
                R.drawable.settings_theme));
        list.add(new SettingsItem(
                context.getString(R.string.mobile_inline_preview_title),
                () -> showInlinePreviewPicker(context),
                R.drawable.settings_player_style));
        list.add(new SettingsItem(
                context.getString(R.string.mobile_card_avatars_title),
                () -> showCardAvatarsToggle(context),
                R.drawable.settings_player_style));
        if (StatsReporter.isConfigured(context)) {
            list.add(new SettingsItem(
                    context.getString(R.string.mobile_stats_title),
                    () -> StatsDialogs.showSettingsPicker(context),
                    R.drawable.settings_stats));
        }
        list.addAll(upstreamAdvanced);
        return list;
    }

    private static void showSubmenu(Activity context, String title, List<SettingsItem> subItems) {
        if (context.isFinishing() || subItems.isEmpty()) return;
        CharSequence[] labels = new CharSequence[subItems.size()];
        for (int i = 0; i < subItems.size(); i++) {
            labels[i] = subItems.get(i).title;
        }
        OfflineDialogs.builder(context)
                .setTitle(title)
                .setItems(labels, (d, which) -> {
                    if (which >= 0 && which < subItems.size() && subItems.get(which).onClick != null) {
                        subItems.get(which).onClick.run();
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private static void addRow(List<SettingsItem> items, List<SettingsItem> allSearch,
                               SettingsItem item, @Nullable String subtitle, int badgeResId,
                               Map<SettingsItem, String> subtitles,
                               Map<SettingsItem, Integer> badges) {
        items.add(item);
        allSearch.add(item);
        if (subtitle != null && !subtitle.isEmpty()) {
            subtitles.put(item, subtitle);
        }
        if (badgeResId > 0) {
            badges.put(item, badgeResId);
        }
    }

    private static String decorSummary(Context ctx) {
        boolean vi = MobileNotificationsLoader.isVietnamese(ctx);
        MobileDecorPrefs.AccentPack pack = MobileDecorPrefs.getAccentPack(ctx);
        MobileDecorPrefs.MotionLevel motion = MobileDecorPrefs.getMotionLevel(ctx);
        MobileDecorPrefs.HeaderMotif motif = MobileDecorPrefs.getHeaderMotif(ctx);
        return pack.displayName(vi) + " · " + motion.displayName(vi) + " · " + motif.displayName(vi);
    }

    private static String themeSummary(Context ctx) {
        MobileThemePrefs.Mode mode = MobileThemePrefs.getMode(ctx);
        String base;
        if (mode == MobileThemePrefs.Mode.LIGHT) {
            base = ctx.getString(R.string.mobile_theme_option_light);
        } else if (mode == MobileThemePrefs.Mode.DARK) {
            base = ctx.getString(R.string.mobile_theme_option_dark);
        } else {
            base = ctx.getString(R.string.mobile_theme_option_system);
        }
        if (mode != MobileThemePrefs.Mode.LIGHT && MobileThemePrefs.isPureBlack(ctx)) {
            return base + " · AMOLED";
        }
        return base;
    }

    private static String playbackSummary(Context ctx) {
        MobilePlayerStylePrefs.Style s = MobilePlayerStylePrefs.getStyle(ctx);
        String styleLabel = s == MobilePlayerStylePrefs.Style.CLASSIC
                ? ctx.getString(R.string.mobile_player_style_classic)
                : (s == MobilePlayerStylePrefs.Style.TAP_TO_PAUSE
                        ? ctx.getString(R.string.mobile_player_style_tap_to_pause)
                        : ctx.getString(R.string.mobile_player_style_modern));
        int colon = styleLabel.indexOf(':');
        return colon > 0 ? styleLabel.substring(0, colon) : styleLabel;
    }

    private static String notificationsSummary(Context ctx) {
        switch (MobileNotificationPrefs.getMode(ctx)) {
            case MobileNotificationPrefs.MODE_BELL_ONLY:
                return ctx.getString(R.string.mobile_notifications_option_bell);
            case MobileNotificationPrefs.MODE_COMMENTS_ONLY:
                return ctx.getString(R.string.mobile_notifications_option_comments);
            case MobileNotificationPrefs.MODE_ALL_SUBSCRIPTIONS:
                return ctx.getString(R.string.mobile_notifications_option_all);
            case MobileNotificationPrefs.MODE_OFF:
            default:
                return ctx.getString(R.string.mobile_notifications_option_off);
        }
    }

    private static String onOffSummary(Context ctx, boolean on) {
        return ctx.getString(on ? R.string.mobile_notifications_option_on : R.string.mobile_notifications_option_off);
    }

    private static void showThemePicker(Activity context) {
        MobileThemePrefs.Mode[] modes = MobileThemePrefs.Mode.values();
        boolean pureBlack = MobileThemePrefs.isPureBlack(context);
        String[] labels = {
                context.getString(R.string.mobile_theme_option_system),
                context.getString(R.string.mobile_theme_option_light),
                context.getString(R.string.mobile_theme_option_dark),
                context.getString(R.string.mobile_theme_option_dark) + " (AMOLED)"
        };
        MobileThemePrefs.Mode current = MobileThemePrefs.getMode(context);
        int checked = current == MobileThemePrefs.Mode.LIGHT ? 1
                : (current == MobileThemePrefs.Mode.DARK ? (pureBlack ? 3 : 2) : 0);
        OfflineDialogs.builder(context)
                .setTitle(R.string.mobile_theme_title)
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    dialog.dismiss();
                    MobileThemePrefs.Mode nextMode = which == 1 ? MobileThemePrefs.Mode.LIGHT
                            : (which >= 2 ? MobileThemePrefs.Mode.DARK : modes[0]);
                    boolean nextBlack = which == 3;
                    if (nextMode == current && nextBlack == pureBlack) {
                        return;
                    }
                    MobileThemePrefs.setMode(context, nextMode);
                    MobileThemePrefs.setPureBlack(context, nextBlack);
                    sThemeChanged = true;
                    context.recreate();
                })
                .show();
    }

    private static void showPlayerStylePicker(Activity context) {
        MobilePlayerStylePrefs.Style[] styles = MobilePlayerStylePrefs.Style.values();
        String[] labels = {
                context.getString(R.string.mobile_player_style_classic),
                context.getString(R.string.mobile_player_style_modern),
                context.getString(R.string.mobile_player_style_tap_to_pause),
        };
        int checked = MobilePlayerStylePrefs.getStyle(context).ordinal();
        OfflineDialogs.builder(context)
                .setTitle(R.string.mobile_player_style_title)
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    MobilePlayerStylePrefs.setStyle(context, styles[which]);
                    dialog.dismiss();
                    notifySettingsChanged(context);
                })
                .show();
    }

    private static void showSwipeGesturesToggle(Activity context) {
        String[] labels = {
                context.getString(R.string.mobile_swipe_gestures_on),
                context.getString(R.string.mobile_swipe_gestures_volume_only),
                context.getString(R.string.mobile_swipe_gestures_off),
        };
        int checked = !MobilePlayerStylePrefs.isSwipeGesturesEnabled(context) ? 2
                : MobilePlayerStylePrefs.isBrightnessSwipeEnabled(context) ? 0 : 1;
        OfflineDialogs.builder(context)
                .setTitle(R.string.mobile_swipe_gestures_title)
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    MobilePlayerStylePrefs.setSwipeGesturesEnabled(context, which != 2);
                    if (which != 2) {
                        MobilePlayerStylePrefs.setBrightnessSwipeEnabled(context, which == 0);
                    }
                    dialog.dismiss();
                })
                .show();
    }

    private static void showHoldSpeedToggle(Activity context) {
        String[] labels = {
                context.getString(R.string.mobile_hold_speed_on),
                context.getString(R.string.mobile_hold_speed_off),
        };
        int checked = MobilePlayerStylePrefs.isHoldSpeedEnabled(context) ? 0 : 1;
        OfflineDialogs.builder(context)
                .setTitle(R.string.mobile_hold_speed_title)
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    MobilePlayerStylePrefs.setHoldSpeedEnabled(context, which == 0);
                    dialog.dismiss();
                })
                .show();
    }

    private static void showMiniPlayerToggle(Activity context) {
        String[] labels = {
                context.getString(R.string.mobile_mini_player_on),
                context.getString(R.string.mobile_mini_player_off),
        };
        int checked = MobilePlayerStylePrefs.isMiniPlayerEnabled(context) ? 0 : 1;
        OfflineDialogs.builder(context)
                .setTitle(R.string.mobile_mini_player_title)
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    MobilePlayerStylePrefs.setMiniPlayerEnabled(context, which == 0);
                    dialog.dismiss();
                })
                .show();
    }

    private static void showNotificationsToggle(Activity context) {
        final int[] modes = {
                MobileNotificationPrefs.MODE_BELL_ONLY,
                MobileNotificationPrefs.MODE_COMMENTS_ONLY,
                MobileNotificationPrefs.MODE_ALL_SUBSCRIPTIONS,
                MobileNotificationPrefs.MODE_OFF,
        };
        String[] labels = {
                context.getString(R.string.mobile_notifications_option_bell),
                context.getString(R.string.mobile_notifications_option_comments),
                context.getString(R.string.mobile_notifications_option_all),
                context.getString(R.string.mobile_notifications_option_off),
        };
        int prevMode = MobileNotificationPrefs.getMode(context);
        int checked = 3;
        for (int i = 0; i < modes.length; i++) {
            if (modes[i] == prevMode) {
                checked = i;
                break;
            }
        }
        OfflineDialogs.builder(context)
                .setTitle(R.string.mobile_notifications_title)
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    int nextMode = (which >= 0 && which < modes.length) ? modes[which] : MobileNotificationPrefs.MODE_OFF;
                    boolean turnOn = nextMode != MobileNotificationPrefs.MODE_OFF;
                    dialog.dismiss();
                    MobileNotificationPrefs.setMode(context, nextMode);
                    MobileNotificationPrefs.setPrompted(context);
                    NotificationPollWorker.schedule(context);
                    if (!turnOn) {
                        com.liskovsoft.smartyoutubetv2.mobile.notifications.UploadNotifier.cancelUploadNotifications(context);
                    } else if (prevMode == MobileNotificationPrefs.MODE_OFF) {
                        requestPostNotificationsPermission(context);
                    }
                    notifySettingsChanged(context);
                })
                .show();
    }

    private static void showCardAvatarsToggle(Activity context) {
        String[] labels = {
                context.getString(R.string.mobile_notifications_option_on),
                context.getString(R.string.mobile_notifications_option_off),
        };
        int checked = MobileCardAvatarPrefs.isEnabled(context) ? 0 : 1;
        OfflineDialogs.builder(context)
                .setTitle(R.string.mobile_card_avatars_title)
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    MobileCardAvatarPrefs.setEnabled(context, which == 0);
                    dialog.dismiss();
                })
                .show();
    }

    private static void showHideShortsToggle(Activity context) {
        String[] labels = {
                context.getString(R.string.mobile_hide_shorts_on),
                context.getString(R.string.mobile_hide_shorts_off),
        };
        boolean current = MobileShortsPrefs.isHidden(context);
        OfflineDialogs.builder(context)
                .setTitle(R.string.mobile_hide_shorts_title)
                .setSingleChoiceItems(labels, current ? 0 : 1, (dialog, which) -> {
                    boolean hide = which == 0;
                    dialog.dismiss();
                    if (hide != current) {
                        MobileShortsPrefs.setHidden(context, hide);
                        sThemeChanged = true;
                        notifySettingsChanged(context);
                    }
                })
                .show();
    }

    private static void showDataSaverToggle(Activity context) {
        String[] labels = {
                context.getString(R.string.mobile_data_saver_on),
                context.getString(R.string.mobile_data_saver_off),
        };
        boolean current = MobileDataSaverPrefs.isEnabled(context);
        OfflineDialogs.builder(context)
                .setTitle(R.string.mobile_data_saver_title)
                .setSingleChoiceItems(labels, current ? 0 : 1, (dialog, which) -> {
                    boolean enable = which == 0;
                    dialog.dismiss();
                    if (enable != current) {
                        MobileDataSaverPrefs.setEnabled(context, enable);
                        boolean[] net = MobileDataSaverPrefs.inspectActiveNetwork(context);
                        SingleVideoDiskCache.onNetworkMeteredChanged(net[0], net[1], enable);
                        notifySettingsChanged(context);
                    }
                })
                .show();
    }

    private static void showAmbientModeToggle(Activity context) {
        String[] labels = {
                context.getString(R.string.mobile_notifications_option_on),
                context.getString(R.string.mobile_notifications_option_off),
        };
        int checked = MobileAmbientPrefs.isEnabled(context) ? 0 : 1;
        OfflineDialogs.builder(context)
                .setTitle(R.string.mobile_ambient_mode_title)
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    MobileAmbientPrefs.setEnabled(context, which == 0);
                    dialog.dismiss();
                })
                .show();
    }

    private static void showInlinePreviewPicker(Activity context) {
        String[] labels = {
                context.getString(R.string.mobile_inline_preview_wifi),
                context.getString(R.string.mobile_inline_preview_always),
                context.getString(R.string.mobile_inline_preview_off),
        };
        int cur = MobileInlinePreviewPrefs.getMode(context);
        int checked = cur == InlinePreviewPolicy.MODE_WIFI_ONLY ? 0
                : (cur == InlinePreviewPolicy.MODE_ALWAYS ? 1 : 2);
        OfflineDialogs.builder(context)
                .setTitle(R.string.mobile_inline_preview_title)
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    int mode = which == 0 ? InlinePreviewPolicy.MODE_WIFI_ONLY
                            : (which == 1 ? InlinePreviewPolicy.MODE_ALWAYS : InlinePreviewPolicy.MODE_OFF);
                    MobileInlinePreviewPrefs.setMode(context, mode);
                    dialog.dismiss();
                })
                .show();
    }

    private static void showIncognitoToggle(Activity context) {
        String[] labels = {
                context.getString(R.string.mobile_incognito_turn_on),
                context.getString(R.string.mobile_incognito_turn_off),
        };
        boolean current = MobileIncognitoPrefs.isEnabled(context);
        OfflineDialogs.builder(context)
                .setTitle(R.string.mobile_incognito_title)
                .setSingleChoiceItems(labels, current ? 0 : 1, (dialog, which) -> {
                    boolean next = which == 0;
                    MobileIncognitoPrefs.setEnabled(context, next);
                    dialog.dismiss();
                    Toast.makeText(context,
                            next ? R.string.mobile_incognito_enabled_toast : R.string.mobile_incognito_disabled_toast,
                            Toast.LENGTH_SHORT).show();
                    notifySettingsChanged(context);
                })
                .show();
    }

    private static void notifySettingsChanged(Activity context) {
        if (context instanceof MobileSettingsActivity) {
            ((MobileSettingsActivity) context).reloadSettingsRows();
        }
    }

    private static void requestPostNotificationsPermission(Activity activity) {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(activity,
                Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(
                    activity, new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_POST_NOTIFICATIONS);
        }
    }

    private static String safeString(Context ctx, int resId) {
        try {
            return ctx.getString(resId);
        } catch (RuntimeException e) {
            return "";
        }
    }

    private static void addNormalized(Set<String> target, String value) {
        String norm = MobileSettingsPolicy.normalize(value);
        if (!norm.isEmpty()) {
            target.add(norm);
        }
    }
}

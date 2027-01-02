package com.liskovsoft.smartyoutubetv2.mobile.ui.dialogs;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.widget.ImageViewCompat;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.DecodeFormat;
import com.bumptech.glide.request.RequestOptions;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.liskovsoft.mediaserviceinterfaces.MediaItemService;
import com.liskovsoft.sharedutils.rx.RxHelper;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Playlist;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.mobile.offline.OfflineDownloads;
import com.liskovsoft.smartyoutubetv2.mobile.offline.OfflineSupport;
import com.liskovsoft.smartyoutubetv2.mobile.ui.base.KakashiMotion;
import com.liskovsoft.smartyoutubetv2.mobile.ui.base.KakashiPaletteEngine;
import com.liskovsoft.smartyoutubetv2.mobile.ui.browse.CardChannelNavigationPolicy;
import com.liskovsoft.smartyoutubetv2.mobile.ui.browse.VideoCardAdapter;
import com.liskovsoft.smartyoutubetv2.mobile.ui.browse.VideoCardMetaPolicy;
import com.liskovsoft.smartyoutubetv2.mobile.ui.prefs.MobileDecorPrefs;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.liskovsoft.youtubeapi.service.YouTubeServiceManager;

import java.util.List;

/**
 * YouTube-style in-place Bottom Sheet for a video card's 3-dot overflow button (and long-press).
 *
 * Appears directly over the current screen with smooth drag-down dismissal — never launches a
 * jarring full-screen TV dialog Activity or interrupts a playing video — while still offering a
 * compact "More options…" escape hatch at the bottom for power-user TV actions.
 */
public final class MobileVideoActionsSheet {
    public static final class Options {
        public boolean inSameChannel;
        public boolean isHistory;
        @Nullable public Runnable onRemoveFromHistory;
        @Nullable public Runnable onDownloadPlaylist;
        @Nullable public Runnable onRemoved;
        @Nullable public Runnable onQueueChanged;
        @Nullable public Runnable onFallbackMore;
    }

    private MobileVideoActionsSheet() {}

    public static void show(@Nullable Activity activity,
                            @Nullable Video video,
                            @Nullable Options opts) {
        if (activity == null || video == null || activity.isFinishing()
                || (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN_MR1 && activity.isDestroyed())) {
            return;
        }
        Options o = opts != null ? opts : new Options();
        boolean isPlaylistCard = VideoCardAdapter.styleOf(video) == VideoCardAdapter.STYLE_PLAYLIST;
        boolean canOpenChannel = CardChannelNavigationPolicy.canOpenChannel(
                video.videoId, video.channelId, video.belongsToChannelUploads(), video.isPlaylistAsChannel());
        boolean hasNotInterestedToken = video.mediaItem != null
                && (!TextUtils.isEmpty(video.mediaItem.getFeedbackToken())
                || video.mediaItem.getFeedbackEndpoint() != null);

        VideoActionsSheetPolicy.ContextInfo info = new VideoActionsSheetPolicy.ContextInfo(
                !TextUtils.isEmpty(video.videoId),
                !TextUtils.isEmpty(video.playlistId),
                video.isLive,
                isPlaylistCard,
                canOpenChannel,
                o.inSameChannel,
                o.isHistory && o.onRemoveFromHistory != null,
                hasNotInterestedToken,
                OfflineSupport.isSupported(),
                o.onDownloadPlaylist != null,
                o.onFallbackMore != null);

        List<VideoActionsSheetPolicy.ActionId> actions = VideoActionsSheetPolicy.buildActions(info);
        if (actions.isEmpty()) {
            if (o.onFallbackMore != null) {
                o.onFallbackMore.run();
            }
            return;
        }

        final float d = activity.getResources().getDisplayMetrics().density;
        final BottomSheetDialog sheet = new BottomSheetDialog(activity);

        LinearLayout container = new LinearLayout(activity);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setBackgroundResource(R.drawable.mobile_sheet_bg);
        container.setPadding(0, Math.round(10 * d), 0, Math.round(14 * d));

        // 1. Drag handle pill
        View handle = new View(activity);
        GradientDrawable handleBg = new GradientDrawable();
        handleBg.setShape(GradientDrawable.RECTANGLE);
        handleBg.setCornerRadius(3 * d);
        handleBg.setColor(ContextCompat.getColor(activity, R.color.mobile_text_secondary));
        handleBg.setAlpha(110);
        handle.setBackground(handleBg);
        LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(Math.round(38 * d), Math.round(4 * d));
        hLp.gravity = Gravity.CENTER_HORIZONTAL;
        hLp.bottomMargin = Math.round(10 * d);
        container.addView(handle, hLp);

        // 2. Compact video header (thumbnail + title + author)
        String resolvedAuthor = resolveAuthor(video);
        LinearLayout header = new LinearLayout(activity);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(Math.round(16 * d), Math.round(2 * d), Math.round(16 * d), Math.round(10 * d));

        if (!TextUtils.isEmpty(video.getCardImageUrl())) {
            ImageView thumb = new ImageView(activity);
            thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
            thumb.setBackgroundColor(ContextCompat.getColor(activity, R.color.mobile_thumbnail_placeholder));
            KakashiMotion.clipRounded(thumb, 8f);
            int tw = Math.round(64 * d);
            int th = Math.round(36 * d);
            LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(tw, th);
            tLp.rightMargin = Math.round(12 * d);
            header.addView(thumb, tLp);
            Glide.with(activity)
                    .load(video.getCardImageUrl())
                    .apply(new RequestOptions()
                            .format(DecodeFormat.PREFER_RGB_565)
                            .override(tw, th)
                            .centerCrop()
                            .dontAnimate())
                    .into(thumb);
        }

        LinearLayout textCol = new LinearLayout(activity);
        textCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        header.addView(textCol, colLp);

        TextView titleView = new TextView(activity);
        titleView.setText(video.getTitle() != null ? video.getTitle() : "");
        titleView.setTextColor(ContextCompat.getColor(activity, R.color.mobile_text_primary));
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        titleView.setTypeface(null, Typeface.BOLD);
        titleView.setMaxLines(2);
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        textCol.addView(titleView);

        if (!TextUtils.isEmpty(resolvedAuthor)) {
            TextView authorView = new TextView(activity);
            authorView.setText(resolvedAuthor);
            authorView.setTextColor(ContextCompat.getColor(activity, R.color.mobile_text_secondary));
            authorView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            authorView.setSingleLine(true);
            authorView.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams aLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            aLp.topMargin = Math.round(2 * d);
            textCol.addView(authorView, aLp);
        }
        container.addView(header);

        // 3. Active Aurora Prism theme gradient strip
        View accentLine = new View(activity);
        accentLine.setBackground(KakashiPaletteEngine.createGradientBarDrawable(
                MobileDecorPrefs.getAccentPack(activity)));
        LinearLayout.LayoutParams lineLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.round(2 * d));
        lineLp.bottomMargin = Math.round(6 * d);
        container.addView(accentLine, lineLp);

        // 4. Scrollable action rows
        ScrollView scroll = new ScrollView(activity);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        LinearLayout rows = new LinearLayout(activity);
        rows.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(rows);

        int textPrimary = ContextCompat.getColor(activity, R.color.mobile_text_primary);
        int textSecondary = ContextCompat.getColor(activity, R.color.mobile_text_secondary);

        for (VideoActionsSheetPolicy.ActionId action : actions) {
            addActionRow(activity, rows, action, video, resolvedAuthor, o, sheet, d, textPrimary, textSecondary);
        }

        container.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        sheet.setContentView(container);
        sheet.setOnShowListener(dialog -> {
            FrameLayout bottomSheet = sheet.findViewById(com.google.android.material.R.id.design_bottom_sheet);
            if (bottomSheet != null) {
                bottomSheet.setBackground(new ColorDrawable(Color.TRANSPARENT));
                BottomSheetBehavior<FrameLayout> behavior = BottomSheetBehavior.from(bottomSheet);
                behavior.setSkipCollapsed(true);
                behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
            }
        });
        sheet.show();
    }

    private static void addActionRow(@NonNull Activity activity,
                                     @NonNull LinearLayout rows,
                                     @NonNull VideoActionsSheetPolicy.ActionId action,
                                     @NonNull Video video,
                                     @Nullable String resolvedAuthor,
                                     @NonNull Options o,
                                     @NonNull BottomSheetDialog sheet,
                                     float d,
                                     int textPrimary,
                                     int textSecondary) {
        String label;
        int iconRes;
        boolean tintMonochrome = false;
        int labelColor = textPrimary;

        switch (action) {
            case OPEN_CHANNEL:
                label = !TextUtils.isEmpty(resolvedAuthor)
                        ? activity.getString(R.string.mobile_action_open_channel_named, resolvedAuthor)
                        : activity.getString(R.string.open_channel);
                iconRes = R.drawable.tt_asset_cat_channels;
                break;
            case SAVE_WATCH_LATER:
                label = activity.getString(R.string.mobile_action_save_watch_later);
                iconRes = R.drawable.tt_asset_cat_watch_later;
                break;
            case SAVE_TO_PLAYLIST:
                label = activity.getString(R.string.mobile_action_save_playlist);
                iconRes = R.drawable.tt_asset_cat_playlists;
                break;
            case PLAY_NEXT:
                label = activity.getString(R.string.mobile_action_play_next);
                iconRes = R.drawable.tt_asset_player_ic_queue;
                break;
            case ADD_TO_QUEUE:
                label = activity.getString(R.string.mobile_action_add_queue);
                iconRes = R.drawable.tt_asset_player_ic_queue;
                break;
            case DOWNLOAD_OFFLINE:
                label = activity.getString(R.string.mobile_offline_player_row);
                iconRes = R.drawable.ic_modern_save;
                tintMonochrome = true;
                break;
            case DOWNLOAD_PLAYLIST:
                label = activity.getString(R.string.mobile_offline_download_playlist);
                iconRes = R.drawable.ic_modern_save;
                tintMonochrome = true;
                break;
            case SHARE:
                label = activity.getString(R.string.mobile_player_share);
                iconRes = R.drawable.ic_modern_share;
                tintMonochrome = true;
                break;
            case REMOVE_FROM_HISTORY:
                label = activity.getString(R.string.mobile_history_remove_item);
                iconRes = android.R.drawable.ic_menu_delete;
                tintMonochrome = true;
                labelColor = 0xFFF87171;
                break;
            case NOT_INTERESTED:
                label = activity.getString(R.string.mobile_action_not_interested);
                iconRes = android.R.drawable.ic_menu_close_clear_cancel;
                tintMonochrome = true;
                break;
            case MORE_OPTIONS:
            default:
                label = activity.getString(R.string.mobile_action_more_options);
                iconRes = R.drawable.ic_modern_more;
                tintMonochrome = true;
                labelColor = textSecondary;
                break;
        }

        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(Math.round(50 * d));
        row.setPadding(Math.round(18 * d), Math.round(10 * d), Math.round(18 * d), Math.round(10 * d));
        TypedValue ripple = new TypedValue();
        if (activity.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, ripple, true)) {
            row.setBackgroundResource(ripple.resourceId);
        }

        ImageView icon = new ImageView(activity);
        icon.setImageResource(iconRes);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        if (tintMonochrome) {
            ImageViewCompat.setImageTintList(icon, ColorStateList.valueOf(labelColor));
        }
        LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(Math.round(22 * d), Math.round(22 * d));
        iLp.rightMargin = Math.round(16 * d);
        row.addView(icon, iLp);

        TextView text = new TextView(activity);
        text.setText(label);
        text.setTextColor(labelColor);
        text.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        text.setSingleLine(true);
        text.setEllipsize(TextUtils.TruncateAt.END);
        row.addView(text, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        row.setOnClickListener(v -> {
            KakashiMotion.hapticTick(v);
            sheet.dismiss();
            executeAction(activity, action, video, resolvedAuthor, o);
        });
        rows.addView(row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private static void executeAction(@NonNull Activity activity,
                                      @NonNull VideoActionsSheetPolicy.ActionId action,
                                      @NonNull Video video,
                                      @Nullable String resolvedAuthor,
                                      @NonNull Options o) {
        Context appCtx = activity.getApplicationContext();
        switch (action) {
            case OPEN_CHANNEL: {
                String key = !TextUtils.isEmpty(video.channelId) ? video.channelId
                        : (!TextUtils.isEmpty(resolvedAuthor) ? "a:" + resolvedAuthor : null);
                VideoCardAdapter.openChannelFromCard(activity, video, key);
                break;
            }
            case SAVE_WATCH_LATER:
                MobilePlaylistManager.addToWatchLater(activity, video);
                break;
            case SAVE_TO_PLAYLIST:
                MobilePlaylistManager.showAddVideoToPlaylistDialog(activity, video);
                break;
            case PLAY_NEXT:
                video.fromQueue = true;
                Playlist.instance().next(video);
                if (o.onQueueChanged != null) o.onQueueChanged.run();
                Toast.makeText(appCtx, R.string.mobile_action_play_next_toast, Toast.LENGTH_SHORT).show();
                break;
            case ADD_TO_QUEUE:
                video.fromQueue = true;
                Playlist.instance().add(video);
                if (o.onQueueChanged != null) o.onQueueChanged.run();
                Toast.makeText(appCtx, R.string.mobile_action_added_queue_toast, Toast.LENGTH_SHORT).show();
                break;
            case DOWNLOAD_OFFLINE:
                OfflineDownloads.saveWithNotice(activity, video.videoId, video.title,
                        !TextUtils.isEmpty(resolvedAuthor) ? resolvedAuthor : video.author);
                break;
            case DOWNLOAD_PLAYLIST:
                if (o.onDownloadPlaylist != null) {
                    o.onDownloadPlaylist.run();
                }
                break;
            case SHARE:
                shareVideo(activity, video);
                break;
            case REMOVE_FROM_HISTORY:
                if (o.onRemoveFromHistory != null) {
                    o.onRemoveFromHistory.run();
                }
                break;
            case NOT_INTERESTED:
                markNotInterested(appCtx, video, o.onRemoved);
                break;
            case MORE_OPTIONS:
                if (o.onFallbackMore != null) {
                    o.onFallbackMore.run();
                }
                break;
            default:
                break;
        }
    }

    private static void shareVideo(@NonNull Activity activity, @NonNull Video video) {
        String url = VideoActionsSheetPolicy.shareUrl(video.videoId, video.playlistId);
        if (TextUtils.isEmpty(url)) return;
        String text = !TextUtils.isEmpty(video.getTitle())
                ? video.getTitle() + "\n" + url
                : url;
        Intent send = new Intent(Intent.ACTION_SEND)
                .setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, text);
        try {
            activity.startActivity(Intent.createChooser(send, activity.getString(R.string.mobile_player_share)));
        } catch (Exception ignored) {
        }
    }

    private static void markNotInterested(@NonNull Context appCtx,
                                          @NonNull Video video,
                                          @Nullable Runnable onRemoved) {
        MediaItemService svc = YouTubeServiceManager.instance().getMediaItemService();
        if (svc != null && video.mediaItem != null) {
            String token = video.mediaItem.getFeedbackToken();
            if (!TextUtils.isEmpty(token)) {
                RxHelper.execute(svc.markAsNotInterestedObserve(token));
            } else if (video.mediaItem.getFeedbackEndpoint() != null) {
                RxHelper.execute(
                        svc.getFeedbackTokensObserve(video.mediaItem.getFeedbackEndpoint()),
                        tokens -> {
                            if (tokens != null && !tokens.isEmpty() && !TextUtils.isEmpty(tokens.get(0))) {
                                RxHelper.execute(svc.markAsNotInterestedObserve(tokens.get(0)));
                            }
                        },
                        err -> {});
            }
        }
        if (onRemoved != null) {
            onRemoved.run();
        }
        Toast.makeText(appCtx, R.string.mobile_action_hidden_toast, Toast.LENGTH_SHORT).show();
    }

    @Nullable
    private static String resolveAuthor(@NonNull Video video) {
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

package com.liskovsoft.smartyoutubetv2.mobile.ui.playback;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.ContextWrapper;
import android.net.Uri;
import android.os.Build;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.liskovsoft.sharedutils.mylogger.Log;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.manager.PlayerUI;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.AppDialogPresenter;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.PlaybackPresenter;
import com.liskovsoft.smartyoutubetv2.common.app.views.PlaybackView;
import com.liskovsoft.smartyoutubetv2.common.utils.AppDialogUtil;
import com.liskovsoft.smartyoutubetv2.common.utils.Utils;
import com.liskovsoft.smartyoutubetv2.mobile.offline.OfflineDialogs;
import com.liskovsoft.smartyoutubetv2.tv.R;

/**
 * YouTube-style Share sheet with a 1-tap "Start at m:ss" timestamp checkbox, live URL preview,
 * Copy Link button, Android System Share chooser, and QR/Embed shortcut.
 */
final class MobileShareDialog {
    private static final String TAG = MobileShareDialog.class.getSimpleName();

    private MobileShareDialog() {
    }

    private static boolean isContextAlive(Context context) {
        Context c = context;
        while (c instanceof ContextWrapper) {
            if (c instanceof Activity) {
                Activity a = (Activity) c;
                if (a.isFinishing()) return false;
                return Build.VERSION.SDK_INT < Build.VERSION_CODES.JELLY_BEAN_MR1 || !a.isDestroyed();
            }
            c = ((ContextWrapper) c).getBaseContext();
        }
        return c != null;
    }

    static void show(Context context) {
        if (!isContextAlive(context)) {
            return;
        }
        PlaybackPresenter presenter = PlaybackPresenter.instance(context);
        Video video = presenter.getVideo();

        if (video == null || video.videoId == null) {
            presenter.onButtonClicked(R.id.action_share, PlayerUI.BUTTON_OFF);
            return;
        }

        PlaybackView view = presenter.getView();
        final int positionSec = video.isLive ? 0
                : Math.max(0, Utils.toSec(view != null ? view.getPositionMs() : video.getPositionMs()));
        final boolean[] includeTimestamp = { false };

        float density = context.getResources().getDisplayMetrics().density;
        int padH = Math.round(22 * density);
        int padV = Math.round(12 * density);

        LinearLayout container = new LinearLayout(context);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(padH, padV, padH, Math.round(6 * density));

        TextView urlPreview = new TextView(context);
        urlPreview.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        urlPreview.setTextColor(androidx.core.content.ContextCompat.getColor(context, R.color.brand_accent));
        urlPreview.setPadding(Math.round(12 * density), Math.round(10 * density),
                Math.round(12 * density), Math.round(10 * density));
        urlPreview.setBackgroundResource(R.drawable.bg_mobile_panel_pill);
        urlPreview.setSingleLine(true);
        urlPreview.setText(ShareUrlPolicy.buildShareUrl(video.videoId, positionSec, false));
        container.addView(urlPreview);

        if (positionSec > 0) {
            CheckBox tsCheck = new CheckBox(context);
            tsCheck.setText(context.getString(
                    R.string.mobile_share_start_at_checkbox,
                    ShareUrlPolicy.formatTimestamp(positionSec)));
            tsCheck.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            tsCheck.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams cbLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            cbLp.topMargin = Math.round(12 * density);
            tsCheck.setLayoutParams(cbLp);
            tsCheck.setOnCheckedChangeListener((btn, checked) -> {
                includeTimestamp[0] = checked;
                urlPreview.setText(ShareUrlPolicy.buildShareUrl(video.videoId, positionSec, checked));
            });
            container.addView(tsCheck);
        }

        // Secondary link to copy quickly by tapping the URL pill directly too
        urlPreview.setOnClickListener(v -> copyUrl(context,
                ShareUrlPolicy.buildShareUrl(video.videoId, positionSec, includeTimestamp[0])));

        OfflineDialogs.builder(context)
                .setTitle(video.getTitle() != null ? video.getTitle() : context.getString(R.string.mobile_player_share))
                .setView(container)
                .setPositiveButton(R.string.mobile_share_action, (d, w) -> {
                    String url = ShareUrlPolicy.buildShareUrl(video.videoId, positionSec, includeTimestamp[0]);
                    share(context, Uri.parse(url));
                })
                .setNeutralButton(R.string.mobile_share_copy_link, (d, w) -> {
                    String url = ShareUrlPolicy.buildShareUrl(video.videoId, positionSec, includeTimestamp[0]);
                    copyUrl(context, url);
                })
                .setNegativeButton(R.string.mobile_share_more_options, (d, w) -> {
                    int sec = includeTimestamp[0] ? positionSec : 0;
                    AppDialogPresenter dialog = AppDialogPresenter.instance(context);
                    AppDialogUtil.appendShareQRLinkDialogItem(context, dialog, video, sec);
                    AppDialogUtil.appendShareEmbedLinkDialogItem(context, dialog, video, sec);
                    dialog.showDialog(video.getTitle());
                })
                .show();
    }

    private static void copyUrl(Context context, String url) {
        ClipboardManager cm = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText("YouTube link", url));
            Toast.makeText(context, R.string.mobile_share_copied, Toast.LENGTH_SHORT).show();
        }
    }

    private static void share(Context context, Uri url) {
        Log.d(TAG, "Sharing %s", url);
        Utils.showMultiChooser(context, url);
    }
}

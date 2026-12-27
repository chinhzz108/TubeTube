package com.liskovsoft.smartyoutubetv2.mobile.notifications;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;

import com.liskovsoft.smartyoutubetv2.mobile.ui.playback.MobilePlaybackFragment;
import com.liskovsoft.smartyoutubetv2.tv.ui.main.SplashActivity;

/**
 * Lightweight trampoline-free Activity for opening comment-reply push notifications straight
 * into the video's Comments sheet without modifying shared TV {@link SplashActivity}.
 */
public class NotificationOpenActivity extends Activity {
    public static final String EXTRA_VIDEO_ID = "tt_notif_video_id";
    public static final String EXTRA_OPEN_COMMENTS = "tt_notif_open_comments";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Intent in = getIntent();
        String videoId = in != null ? in.getStringExtra(EXTRA_VIDEO_ID) : null;
        boolean openComments = in != null && in.getBooleanExtra(EXTRA_OPEN_COMMENTS, false);
        if (!TextUtils.isEmpty(videoId)) {
            if (openComments) {
                MobilePlaybackFragment.requestOpenCommentsOnce(videoId);
            }
            Intent splash = new Intent(this, SplashActivity.class)
                    .setAction(Intent.ACTION_VIEW)
                    .setData(Uri.parse("https://www.youtube.com/watch?v=" + videoId))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            startActivity(splash);
        } else {
            startActivity(new Intent(this, SplashActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP));
        }
        finish();
    }
}

package com.liskovsoft.smartyoutubetv2.mobile.ui.playback;

import java.util.Locale;

/** Pure share URL & timestamp formatter backing the 1-tap "Start at m:ss" Share dialog. */
public final class ShareUrlPolicy {
    private ShareUrlPolicy() {}

    public static String buildShareUrl(String videoId, int positionSec, boolean includeTimestamp) {
        if (videoId == null || videoId.trim().isEmpty()) {
            return "";
        }
        String base = "https://youtu.be/" + videoId.trim();
        if (includeTimestamp && positionSec > 0) {
            return base + "?t=" + positionSec;
        }
        return base;
    }

    public static String formatTimestamp(int totalSec) {
        int clamped = Math.max(0, totalSec);
        int hours = clamped / 3600;
        int minutes = (clamped % 3600) / 60;
        int seconds = clamped % 60;
        return hours > 0
                ? String.format(Locale.ROOT, "%d:%02d:%02d", hours, minutes, seconds)
                : String.format(Locale.ROOT, "%d:%02d", minutes, seconds);
    }
}

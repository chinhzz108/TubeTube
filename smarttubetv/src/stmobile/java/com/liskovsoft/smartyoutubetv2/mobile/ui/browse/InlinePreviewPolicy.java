package com.liskovsoft.smartyoutubetv2.mobile.ui.browse;

/**
 * Pure, unit-tested policy governing inline muted animated feed previews on Home/Channel scroll.
 * Respects Wi-Fi-only default and Mobile Data Saver so 4G/5G plans are never wasted.
 */
public final class InlinePreviewPolicy {
    public static final int MODE_OFF = 0;
    public static final int MODE_WIFI_ONLY = 1;
    public static final int MODE_ALWAYS = 2;

    private InlinePreviewPolicy() {}

    /**
     * Returns true when a resting feed card may load its muted animated moving thumbnail.
     */
    public static boolean shouldAutoPreview(int mode,
                                            boolean onCellular,
                                            boolean dataSaverActive,
                                            boolean hasPreviewUrl,
                                            boolean isShorts,
                                            boolean isLive) {
        if (!hasPreviewUrl || isShorts || isLive) {
            return false;
        }
        if (mode == MODE_OFF) {
            return false;
        }
        if (mode == MODE_WIFI_ONLY) {
            return !onCellular && !dataSaverActive;
        }
        // MODE_ALWAYS: still obey explicit Data Saver on cellular so 4G/5G stays protected
        return !(onCellular && dataSaverActive);
    }
}

package com.liskovsoft.smartyoutubetv2.common.exoplayer.other;

import android.content.Context;
import androidx.annotation.Nullable;

import com.google.android.exoplayer2.LoadControl;
import com.google.android.exoplayer2.upstream.DataSource;
import com.liskovsoft.mediaserviceinterfaces.data.MediaItemFormatInfo;

/**
 * Opt-in extension hooks allowing flavor-specific builds (such as phone {@code stmobile})
 * to supply a custom low-RAM {@link LoadControl}, wrap DASH media {@link DataSource.Factory}
 * with single-video flash disk caching, and observe media source openings without altering
 * upstream TV playback behavior (all hooks default to {@code null}).
 */
public final class PlaybackBufferHooks {
    public interface LoadControlFactory {
        @Nullable
        LoadControl create(Context context, int bufferType);
    }

    public interface MediaDataSourceDecorator {
        DataSource.Factory decorate(Context context, DataSource.Factory upstream);
    }

    public interface MediaSourceListener {
        void onDashOpened(@Nullable MediaItemFormatInfo formatInfo);
        void onSabrOpened(@Nullable MediaItemFormatInfo formatInfo);
        void onOtherOpened(@Nullable String sourceTag);
        void onPlayerReleased();
    }

    public interface SeekListener {
        void onExoSeek(long positionMs);
    }

    @Nullable
    public static volatile LoadControlFactory sLoadControlFactory;

    @Nullable
    public static volatile MediaDataSourceDecorator sMediaDataSourceDecorator;

    @Nullable
    public static volatile MediaSourceListener sMediaSourceListener;

    @Nullable
    public static volatile SeekListener sSeekListener;

    /** True while phone HoldSpeed (press-and-hold 2x) is active; suppresses PlayerData persistence and onBuffering speed resets. */
    public static volatile boolean sTransientSpeedActive = false;

    /** Opt-in mobile media timeouts & shorter NAT-safe idle socket keep-alive (TV default: false). */
    public static volatile boolean sUseFastMediaTimeouts = false;

    /** Opt-in mobile exact seek parameters with TextureView instead of CLOSEST_SYNC (TV default: false). */
    public static volatile boolean sDisableClosestSyncForTextureView = false;

    /** Opt-in mobile native MediaCodec.setOutputSurface() on API 23+ instead of full codec recreation (TV default: false). */
    public static volatile boolean sUseNativeSetOutputSurfaceOnApi23Plus = false;

    private PlaybackBufferHooks() {}
}

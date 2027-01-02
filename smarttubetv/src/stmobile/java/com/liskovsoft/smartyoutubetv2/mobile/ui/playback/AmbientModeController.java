package com.liskovsoft.smartyoutubetv2.mobile.ui.playback;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.Nullable;

import com.liskovsoft.smartyoutubetv2.mobile.ui.base.KakashiPaletteEngine;
import com.liskovsoft.smartyoutubetv2.mobile.ui.prefs.MobileAmbientPrefs;
import com.liskovsoft.smartyoutubetv2.mobile.ui.prefs.MobileDecorPrefs;

/**
 * Low-overhead Ambient Mode glow behind the portrait player metadata panel.
 * Reuses a single 16x9 Bitmap + 144-int pixel buffer sampled every 1.8s only while visible and
 * playing in portrait mode — zero frame jank, zero GC thrash, auto-paused in background/landscape.
 */
final class AmbientModeController {
    private static final int SAMPLE_W = 16;
    private static final int SAMPLE_H = 9;
    private static final long SAMPLE_INTERVAL_MS = 2_200L;
    private static final long TRANSITION_MS = 850L;
    private static final int MIN_CHANNEL_DELTA = 6;

    interface Host {
        @Nullable Context getContext();
        @Nullable View getPlayerRootView();
        boolean isPortraitPlayingVisible();
    }

    private final Host mHost;
    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private final int[] mPixels = new int[SAMPLE_W * SAMPLE_H];
    private final int[] mGradientColors = new int[3];
    private java.lang.ref.WeakReference<TextureView> mCachedTextureView;
    private Bitmap mSampleBitmap;
    private View mGlowView;
    private GradientDrawable mGradient;
    private ValueAnimator mAnimator;
    private int mCurrentColor = AmbientColorPolicy.DEFAULT_FALLBACK_COLOR;
    private boolean mAppliedOnce;
    private boolean mRunning;

    private final Runnable mTick = new Runnable() {
        @Override
        public void run() {
            if (!mRunning) return;
            sampleOnce();
            if (mRunning) {
                mHandler.postDelayed(this, SAMPLE_INTERVAL_MS);
            }
        }
    };

    AmbientModeController(Host host) {
        mHost = host;
    }

    void attach(@Nullable View glowView) {
        mGlowView = glowView;
        if (mGlowView != null) {
            mGradient = new GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[] { 0x00000000, 0x00000000 });
            mGlowView.setBackground(mGradient);
            refreshVisibility();
        }
    }

    void start() {
        refreshVisibility();
        Context ctx = mHost.getContext();
        if (mGlowView == null || ctx == null || !MobileAmbientPrefs.isEnabled(ctx)) {
            stop();
            return;
        }
        if (mRunning) return;
        mRunning = true;
        mHandler.removeCallbacks(mTick);
        mHandler.postDelayed(mTick, 350L);
    }

    void stop() {
        mRunning = false;
        mHandler.removeCallbacks(mTick);
        if (mAnimator != null) {
            mAnimator.cancel();
            mAnimator = null;
        }
    }

    void refreshVisibility() {
        if (mGlowView == null) return;
        Context ctx = mHost.getContext();
        boolean on = ctx != null && MobileAmbientPrefs.isEnabled(ctx);
        mGlowView.setVisibility(on ? View.VISIBLE : View.GONE);
        if (!on) {
            stop();
        }
    }

    void destroy() {
        stop();
        if (mSampleBitmap != null && !mSampleBitmap.isRecycled()) {
            mSampleBitmap.recycle();
        }
        mSampleBitmap = null;
        mCachedTextureView = null;
        mGlowView = null;
        mGradient = null;
        mAppliedOnce = false;
    }

    private void sampleOnce() {
        Context ctx = mHost.getContext();
        if (mGlowView == null || !mGlowView.isShown() || ctx == null
                || !MobileAmbientPrefs.isEnabled(ctx)
                || !mHost.isPortraitPlayingVisible()) {
            return;
        }
        TextureView tv = resolveTextureView();
        if (tv == null || !tv.isAvailable() || !tv.isAttachedToWindow()
                || tv.getWidth() <= 0 || tv.getHeight() <= 0) {
            return;
        }
        if (mSampleBitmap == null || mSampleBitmap.isRecycled()) {
            mSampleBitmap = Bitmap.createBitmap(SAMPLE_W, SAMPLE_H, Bitmap.Config.ARGB_8888);
        }
        try {
            Bitmap frame = tv.getBitmap(mSampleBitmap);
            if (frame == null) return;
            frame.getPixels(mPixels, 0, SAMPLE_W, 0, 0, SAMPLE_W, SAMPLE_H);
            int target = AmbientColorPolicy.extractAmbientColor(mPixels);
            animateToColor(target, isDarkTheme(ctx));
        } catch (Throwable ignored) {
            // TextureView surface can detach mid-frame during orientation flip
        }
    }

    @Nullable
    private TextureView resolveTextureView() {
        TextureView cached = mCachedTextureView != null ? mCachedTextureView.get() : null;
        if (cached != null && cached.isAttachedToWindow()) {
            return cached;
        }
        TextureView found = findTextureView(mHost.getPlayerRootView());
        mCachedTextureView = found != null ? new java.lang.ref.WeakReference<>(found) : null;
        return found;
    }

    private static boolean isNoticeableColorDelta(int c1, int c2) {
        int dr = Math.abs(((c1 >> 16) & 0xFF) - ((c2 >> 16) & 0xFF));
        int dg = Math.abs(((c1 >> 8) & 0xFF) - ((c2 >> 8) & 0xFF));
        int db = Math.abs((c1 & 0xFF) - (c2 & 0xFF));
        return dr > MIN_CHANNEL_DELTA || dg > MIN_CHANNEL_DELTA || db > MIN_CHANNEL_DELTA;
    }

    private void animateToColor(int targetColor, boolean darkTheme) {
        if (!mRunning || mGradient == null || mGlowView == null) return;
        final int from = mCurrentColor;
        final int topAlpha = darkTheme ? 132 : 54;
        final int midAlpha = darkTheme ? 54 : 20;
        if (!mAppliedOnce) {
            mAppliedOnce = true;
            mCurrentColor = targetColor;
            applyGradient(targetColor, topAlpha, midAlpha);
            return;
        }
        if (from == targetColor || !isNoticeableColorDelta(from, targetColor)) {
            return;
        }
        if (mAnimator != null) {
            mAnimator.cancel();
        }
        mAnimator = ValueAnimator.ofFloat(0f, 1f);
        mAnimator.setDuration(TRANSITION_MS);
        mAnimator.addUpdateListener(anim -> {
            if (!mRunning || mGradient == null || mGlowView == null) {
                anim.cancel();
                return;
            }
            float f = (float) anim.getAnimatedValue();
            int c = AmbientColorPolicy.lerpColor(from, targetColor, f);
            mCurrentColor = c;
            applyGradient(c, topAlpha, midAlpha);
        });
        mAnimator.start();
    }

    private void applyGradient(int rgb, int topAlpha, int midAlpha) {
        if (mGradient == null) return;
        Context ctx = mHost.getContext();
        int midRgb = ctx != null
                ? KakashiPaletteEngine.blendColors(rgb, MobileDecorPrefs.getAccentPack(ctx).accentSecondary, 0.22f)
                : rgb;
        mGradientColors[0] = AmbientColorPolicy.withAlpha(rgb, topAlpha);
        mGradientColors[1] = AmbientColorPolicy.withAlpha(midRgb, midAlpha);
        mGradientColors[2] = 0x00000000;
        mGradient.setColors(mGradientColors);
        if (mGlowView != null) {
            mGlowView.invalidate();
        }
    }

    private static boolean isDarkTheme(Context ctx) {
        int mode = ctx.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return mode == Configuration.UI_MODE_NIGHT_YES;
    }

    @Nullable
    private static TextureView findTextureView(@Nullable View root) {
        if (root == null) return null;
        if (root instanceof TextureView) return (TextureView) root;
        if (root instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) root;
            for (int i = 0; i < vg.getChildCount(); i++) {
                TextureView found = findTextureView(vg.getChildAt(i));
                if (found != null) return found;
            }
        }
        return null;
    }
}

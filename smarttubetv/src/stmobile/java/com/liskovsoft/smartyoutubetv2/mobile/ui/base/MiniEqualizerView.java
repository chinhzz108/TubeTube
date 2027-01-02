package com.liskovsoft.smartyoutubetv2.mobile.ui.base;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.LinearInterpolator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.liskovsoft.smartyoutubetv2.mobile.ui.prefs.MobileDecorPrefs;

/**
 * Compact 4-bar colorful theme-gradient audio visualizer embedded in the floating Mini-Player.
 * Dances with smooth harmonic sine waves while playback is active, settles cleanly when paused,
 * and auto-stops its animator whenever hidden or detached.
 */
public class MiniEqualizerView extends View {
    private static final int BAR_COUNT = 4;
    private static final float[] BAR_FREQ = { 1.0f, 1.35f, 0.85f, 1.55f };
    private static final float[] BAR_PHASE = { 0.0f, 1.4f, 2.7f, 4.1f };
    private static final float[] IDLE_HEIGHTS = { 0.28f, 0.48f, 0.34f, 0.24f };
    private static final long CYCLE_MS = 1_400L;

    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mBarRect = new RectF();
    private MobileDecorPrefs.AccentPack mPack = MobileDecorPrefs.AccentPack.PRISM;
    private MobileDecorPrefs.MotionLevel mMotionLevel = MobileDecorPrefs.MotionLevel.VIBRANT;
    private boolean mPlaying;
    private boolean mAttached;
    private float mPhase;
    private ValueAnimator mAnimator;

    public MiniEqualizerView(Context context) {
        this(context, null);
    }

    public MiniEqualizerView(Context context, @Nullable AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public MiniEqualizerView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        if (!isInEditMode()) {
            mPack = MobileDecorPrefs.getAccentPack(context);
            mMotionLevel = MobileDecorPrefs.getMotionLevel(context);
        }
    }

    public void setPalette(@NonNull MobileDecorPrefs.AccentPack pack,
                           @NonNull MobileDecorPrefs.MotionLevel level) {
        mPack = pack;
        mMotionLevel = level;
        rebuildShader(getHeight());
        syncAnimator();
        invalidate();
    }

    public void setPlaying(boolean playing) {
        if (mPlaying != playing) {
            mPlaying = playing;
            syncAnimator();
            invalidate();
        }
    }

    public boolean isAnimating() {
        return mAnimator != null && mAnimator.isRunning();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        rebuildShader(h);
    }

    private void rebuildShader(int h) {
        if (h <= 0) return;
        mPaint.setShader(new LinearGradient(
                0f, h, 0f, 0f,
                new int[] { mPack.accentColor, mPack.accentSecondary, mPack.accentTertiary },
                null,
                Shader.TileMode.CLAMP));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;
        if (mPaint.getShader() == null) {
            rebuildShader(h);
        }

        float gap = w * 0.12f;
        float barW = (w - gap * (BAR_COUNT - 1)) / BAR_COUNT;
        float radius = barW * 0.5f;
        float angle = mPhase * (float) (Math.PI * 2.0);
        boolean activeWave = mPlaying && isAnimating();

        for (int i = 0; i < BAR_COUNT; i++) {
            float fraction;
            if (activeWave) {
                float wave = 0.5f + 0.5f * (float) Math.sin(angle * BAR_FREQ[i] + BAR_PHASE[i]);
                fraction = 0.22f + 0.76f * wave;
            } else if (mPlaying) {
                fraction = Math.min(0.9f, IDLE_HEIGHTS[i] + 0.26f);
            } else {
                fraction = 0.22f;
            }
            float barH = Math.max(barW, h * fraction);
            float left = i * (barW + gap);
            mBarRect.set(left, h - barH, left + barW, h);
            canvas.drawRoundRect(mBarRect, radius, radius, mPaint);
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        mAttached = true;
        syncAnimator();
    }

    @Override
    protected void onDetachedFromWindow() {
        mAttached = false;
        stopAnimator();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onVisibilityChanged(@NonNull View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        syncAnimator();
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        syncAnimator();
    }

    private void syncAnimator() {
        boolean shouldRun = mAttached
                && mPlaying
                && getVisibility() == VISIBLE
                && getWindowVisibility() == VISIBLE
                && KakashiPaletteEngine.shouldAnimateContinuous(
                        mMotionLevel, KakashiPaletteEngine.areSystemAnimatorsEnabled());
        if (!shouldRun) {
            stopAnimator();
            return;
        }
        if (mAnimator != null && mAnimator.isRunning()) {
            return;
        }
        mAnimator = ValueAnimator.ofFloat(mPhase, mPhase + 1f);
        mAnimator.setDuration(CYCLE_MS);
        mAnimator.setRepeatCount(ValueAnimator.INFINITE);
        mAnimator.setRepeatMode(ValueAnimator.RESTART);
        mAnimator.setInterpolator(new LinearInterpolator());
        mAnimator.addUpdateListener(anim -> {
            float val = (float) anim.getAnimatedValue();
            mPhase = val - (float) Math.floor(val);
            invalidate();
        });
        mAnimator.start();
    }

    private void stopAnimator() {
        if (mAnimator != null) {
            mAnimator.cancel();
            mAnimator = null;
        }
    }
}

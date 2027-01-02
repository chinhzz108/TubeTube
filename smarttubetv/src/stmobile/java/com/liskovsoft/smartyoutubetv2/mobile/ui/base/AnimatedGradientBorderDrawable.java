package com.liskovsoft.smartyoutubetv2.mobile.ui.base;

import android.animation.ValueAnimator;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.graphics.drawable.Drawable;
import android.view.animation.LinearInterpolator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.liskovsoft.smartyoutubetv2.mobile.ui.prefs.MobileDecorPrefs;

/**
 * Liquid-glass rounded capsule or circular drawable with a smoothly rotating multi-stop
 * {@link SweepGradient} neon rim. Zero per-frame allocations (reuses {@link Matrix} +
 * {@link SweepGradient}). Auto-stops cleanly when hidden, paused, or when motion is reduced.
 */
public final class AnimatedGradientBorderDrawable extends Drawable {
    private static final long DEFAULT_ROTATION_MS = 4_800L;

    private final Paint mFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mTintWashPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mBoundsF = new RectF();
    private final Matrix mRotateMatrix = new Matrix();

    private final float mCornerRadiusPx;
    private final float mStrokeWidthPx;
    private final boolean mCircle;
    private final int mBaseFillColor;
    private final int mTintWashAlpha;

    private MobileDecorPrefs.AccentPack mPack = MobileDecorPrefs.AccentPack.PRISM;
    private MobileDecorPrefs.MotionLevel mMotionLevel = MobileDecorPrefs.MotionLevel.VIBRANT;
    private SweepGradient mSweepShader;
    private LinearGradient mTintShader;
    private float mAngleDeg;
    private ValueAnimator mAnimator;
    private boolean mStarted;

    public AnimatedGradientBorderDrawable(float cornerRadiusPx,
                                          float strokeWidthPx,
                                          int baseFillColor,
                                          int tintWashAlpha,
                                          boolean circle) {
        mCornerRadiusPx = cornerRadiusPx;
        mStrokeWidthPx = strokeWidthPx;
        mBaseFillColor = baseFillColor;
        mTintWashAlpha = Math.max(0, Math.min(255, tintWashAlpha));
        mCircle = circle;

        mFillPaint.setStyle(Paint.Style.FILL);
        mFillPaint.setColor(baseFillColor);
        mTintWashPaint.setStyle(Paint.Style.FILL);
        mStrokePaint.setStyle(Paint.Style.STROKE);
        mStrokePaint.setStrokeWidth(strokeWidthPx);
    }

    public void setPalette(@NonNull MobileDecorPrefs.AccentPack pack,
                           @NonNull MobileDecorPrefs.MotionLevel motionLevel) {
        mPack = pack;
        mMotionLevel = motionLevel;
        rebuildShaders(getBounds());
        if (mStarted) {
            syncAnimator();
        }
        invalidateSelf();
    }

    public void start() {
        mStarted = true;
        syncAnimator();
    }

    public void stop() {
        mStarted = false;
        stopAnimator();
    }

    public boolean isRunning() {
        return mAnimator != null && mAnimator.isRunning();
    }

    @Override
    protected void onBoundsChange(@NonNull Rect bounds) {
        super.onBoundsChange(bounds);
        rebuildShaders(bounds);
    }

    private void rebuildShaders(Rect bounds) {
        int w = bounds.width();
        int h = bounds.height();
        if (w <= 0 || h <= 0) {
            mSweepShader = null;
            mTintShader = null;
            return;
        }
        float cx = bounds.exactCenterX();
        float cy = bounds.exactCenterY();
        int[] ringColors = new int[] {
                mPack.accentColor,
                mPack.accentSecondary,
                mPack.accentTertiary,
                KakashiPaletteEngine.withAlpha(mPack.accentColor, 180),
                mPack.accentColor
        };
        mSweepShader = new SweepGradient(cx, cy, ringColors, null);
        mStrokePaint.setShader(mSweepShader);

        if (mTintWashAlpha > 0) {
            mTintShader = new LinearGradient(
                    bounds.left, bounds.top, bounds.right, bounds.bottom,
                    new int[] {
                            KakashiPaletteEngine.withAlpha(mPack.accentColor, mTintWashAlpha),
                            KakashiPaletteEngine.withAlpha(mPack.accentSecondary, mTintWashAlpha),
                            KakashiPaletteEngine.withAlpha(mPack.accentTertiary, Math.max(0, mTintWashAlpha - 12))
                    },
                    null,
                    Shader.TileMode.CLAMP);
            mTintWashPaint.setShader(mTintShader);
        } else {
            mTintShader = null;
            mTintWashPaint.setShader(null);
        }
    }

    @Override
    public void draw(@NonNull Canvas canvas) {
        Rect b = getBounds();
        if (b.isEmpty()) return;
        float halfStroke = mStrokeWidthPx * 0.5f;
        mBoundsF.set(b.left + halfStroke, b.top + halfStroke,
                b.right - halfStroke, b.bottom - halfStroke);
        float radius = mCircle
                ? Math.min(mBoundsF.width(), mBoundsF.height()) * 0.5f
                : mCornerRadiusPx;

        if ((mBaseFillColor >>> 24) > 0) {
            canvas.drawRoundRect(mBoundsF, radius, radius, mFillPaint);
        }
        if (mTintShader != null) {
            canvas.drawRoundRect(mBoundsF, radius, radius, mTintWashPaint);
        }
        if (mSweepShader != null) {
            mRotateMatrix.setRotate(mAngleDeg, b.exactCenterX(), b.exactCenterY());
            mSweepShader.setLocalMatrix(mRotateMatrix);
            canvas.drawRoundRect(mBoundsF, radius, radius, mStrokePaint);
        }
    }

    @Override
    public boolean setVisible(boolean visible, boolean restart) {
        boolean changed = super.setVisible(visible, restart);
        if (!visible) {
            stopAnimator();
        } else if (mStarted) {
            syncAnimator();
        }
        return changed;
    }

    private void syncAnimator() {
        boolean canRun = mStarted
                && isVisible()
                && KakashiPaletteEngine.shouldAnimateVibrant(
                        mMotionLevel, KakashiPaletteEngine.areSystemAnimatorsEnabled());
        if (!canRun) {
            stopAnimator();
            return;
        }
        if (mAnimator != null && mAnimator.isRunning()) {
            return;
        }
        stopAnimator();
        mAnimator = ValueAnimator.ofFloat(mAngleDeg, mAngleDeg + 360f);
        mAnimator.setDuration(DEFAULT_ROTATION_MS);
        mAnimator.setRepeatCount(ValueAnimator.INFINITE);
        mAnimator.setRepeatMode(ValueAnimator.RESTART);
        mAnimator.setInterpolator(new LinearInterpolator());
        mAnimator.addUpdateListener(anim -> {
            mAngleDeg = ((float) anim.getAnimatedValue()) % 360f;
            invalidateSelf();
        });
        mAnimator.start();
    }

    private void stopAnimator() {
        if (mAnimator != null) {
            mAnimator.cancel();
            mAnimator = null;
        }
    }

    @Override
    public void setAlpha(int alpha) {
        mFillPaint.setAlpha(alpha);
        mStrokePaint.setAlpha(alpha);
        invalidateSelf();
    }

    @Override
    public void setColorFilter(@Nullable ColorFilter colorFilter) {
        mStrokePaint.setColorFilter(colorFilter);
        invalidateSelf();
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}

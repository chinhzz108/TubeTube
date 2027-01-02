package com.liskovsoft.smartyoutubetv2.mobile.ui.base;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.LinearInterpolator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.liskovsoft.smartyoutubetv2.mobile.ui.prefs.MobileDecorPrefs;

/**
 * Living 3-orb Aurora Mesh Gradient backdrop for Home and Channel headers.
 * Inspired by HypnoticCanvas / composemeshgradient / Dribbble liquid-glass headers:
 * - Pre-allocates 3 RadialGradient shaders + 3 Matrix instances once in {@link #onSizeChanged}
 *   (zero per-frame heap allocations!).
 * - Smoothly drifts color orbs along harmonic Lissajous trajectories at silky 60fps.
 * - Auto-pauses immediately when detached, hidden, backgrounded, or when MotionLevel is OFF.
 */
public class AuroraHeaderView extends View {
    private static final long VIBRANT_CYCLE_MS = 9_600L;
    private static final long SUBTLE_CYCLE_MS = 18_000L;
    private static final float TWO_PI = (float) (Math.PI * 2.0);

    private final Paint mBasePaint = new Paint();
    private final Paint mOrbPaint1 = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mOrbPaint2 = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mOrbPaint3 = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mBottomWashPaint = new Paint();
    private final Matrix mMat1 = new Matrix();
    private final Matrix mMat2 = new Matrix();
    private final Matrix mMat3 = new Matrix();

    private RadialGradient mShader1;
    private RadialGradient mShader2;
    private RadialGradient mShader3;

    private MobileDecorPrefs.AccentPack mPack = MobileDecorPrefs.AccentPack.PRISM;
    private MobileDecorPrefs.MotionLevel mMotionLevel = MobileDecorPrefs.MotionLevel.VIBRANT;
    private boolean mDarkTheme = true;
    private boolean mPaused;
    private boolean mAttached;
    private float mPhase;
    private ValueAnimator mAnimator;

    public AuroraHeaderView(Context context) {
        this(context, null);
    }

    public AuroraHeaderView(Context context, @Nullable AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public AuroraHeaderView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        setWillNotDraw(false);
        if (!isInEditMode()) {
            mDarkTheme = KakashiPaletteEngine.isDarkTheme(context);
            mPack = MobileDecorPrefs.getAccentPack(context);
            mMotionLevel = MobileDecorPrefs.getMotionLevel(context);
        }
    }

    /** Updates the active palette and motion intensity live without recreating the view. */
    public void applyDecor(@NonNull MobileDecorPrefs.AccentPack pack,
                           @NonNull MobileDecorPrefs.MotionLevel motionLevel) {
        mDarkTheme = KakashiPaletteEngine.isDarkTheme(getContext());
        boolean paletteChanged = mPack != pack;
        boolean motionChanged = mMotionLevel != motionLevel;
        mPack = pack;
        mMotionLevel = motionLevel;
        if (paletteChanged || motionChanged || mShader1 == null) {
            rebuildShaders(getWidth(), getHeight());
        }
        syncAnimationState();
        invalidate();
    }

    /** Explicitly pauses or resumes drift (e.g. from Fragment onPause/onResume). */
    public void setPaused(boolean paused) {
        if (mPaused != paused) {
            mPaused = paused;
            syncAnimationState();
        }
    }

    public boolean isAnimating() {
        return mAnimator != null && mAnimator.isRunning();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        rebuildShaders(w, h);
    }

    private void rebuildShaders(int w, int h) {
        if (w <= 0 || h <= 0) {
            mShader1 = null;
            mShader2 = null;
            mShader3 = null;
            return;
        }
        int baseColor = mDarkTheme ? 0xFF0B0F15 : 0xFFF1F5F9;
        mBasePaint.setColor(baseColor);

        boolean subtle = mMotionLevel == MobileDecorPrefs.MotionLevel.SUBTLE;
        int alpha1 = mDarkTheme ? (subtle ? 72 : 112) : (subtle ? 48 : 76);
        int alpha2 = mDarkTheme ? (subtle ? 64 : 102) : (subtle ? 44 : 68);
        int alpha3 = mDarkTheme ? (subtle ? 56 : 90) : (subtle ? 40 : 62);

        float radius = Math.max(w * 0.48f, h * 1.15f);
        mShader1 = new RadialGradient(0f, 0f, radius,
                new int[] {
                        KakashiPaletteEngine.withAlpha(mPack.accentColor, alpha1),
                        KakashiPaletteEngine.withAlpha(mPack.accentColor, alpha1 / 3),
                        0x00000000
                },
                new float[] { 0f, 0.55f, 1f },
                Shader.TileMode.CLAMP);
        mShader2 = new RadialGradient(0f, 0f, radius * 0.95f,
                new int[] {
                        KakashiPaletteEngine.withAlpha(mPack.accentSecondary, alpha2),
                        KakashiPaletteEngine.withAlpha(mPack.accentSecondary, alpha2 / 3),
                        0x00000000
                },
                new float[] { 0f, 0.55f, 1f },
                Shader.TileMode.CLAMP);
        mShader3 = new RadialGradient(0f, 0f, radius * 0.88f,
                new int[] {
                        KakashiPaletteEngine.withAlpha(mPack.accentTertiary, alpha3),
                        KakashiPaletteEngine.withAlpha(mPack.accentTertiary, alpha3 / 3),
                        0x00000000
                },
                new float[] { 0f, 0.55f, 1f },
                Shader.TileMode.CLAMP);

        mOrbPaint1.setShader(mShader1);
        mOrbPaint2.setShader(mShader2);
        mOrbPaint3.setShader(mShader3);

        // Soft bottom fade back into page background so the aurora never has a hard seam.
        mBottomWashPaint.setShader(new LinearGradient(
                0f, h * 0.55f, 0f, h,
                0x00000000, KakashiPaletteEngine.withAlpha(baseColor, 220),
                Shader.TileMode.CLAMP));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;
        if (mShader1 == null) {
            rebuildShaders(w, h);
        }

        canvas.drawRect(0f, 0f, w, h, mBasePaint);
        if (mShader1 == null || mShader2 == null || mShader3 == null) return;

        float angle = mPhase * TWO_PI;

        float x1 = w * (0.20f + 0.16f * KakashiPaletteEngine.computeOrbWave(angle, 1f, 0f));
        float y1 = h * (0.28f + 0.22f * KakashiPaletteEngine.computeOrbWave(angle, 1f, 1.3f));
        mMat1.setTranslate(x1, y1);
        mShader1.setLocalMatrix(mMat1);
        canvas.drawRect(0f, 0f, w, h, mOrbPaint1);

        float x2 = w * (0.55f + 0.20f * KakashiPaletteEngine.computeOrbWave(angle, 1f, 2.2f));
        float y2 = h * (0.62f + 0.20f * KakashiPaletteEngine.computeOrbWave(angle, 2f, 0.5f));
        mMat2.setTranslate(x2, y2);
        mShader2.setLocalMatrix(mMat2);
        canvas.drawRect(0f, 0f, w, h, mOrbPaint2);

        float x3 = w * (0.84f + 0.14f * KakashiPaletteEngine.computeOrbWave(angle, 1f, 4.1f));
        float y3 = h * (0.34f + 0.24f * KakashiPaletteEngine.computeOrbWave(angle, 1f, 2.8f));
        mMat3.setTranslate(x3, y3);
        mShader3.setLocalMatrix(mMat3);
        canvas.drawRect(0f, 0f, w, h, mOrbPaint3);

        canvas.drawRect(0f, h * 0.55f, w, h, mBottomWashPaint);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        mAttached = true;
        syncAnimationState();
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
        syncAnimationState();
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        syncAnimationState();
    }

    private void syncAnimationState() {
        boolean shouldRun = mAttached
                && !mPaused
                && getVisibility() == VISIBLE
                && getWindowVisibility() == VISIBLE
                && KakashiPaletteEngine.shouldAnimateContinuous(
                        mMotionLevel, KakashiPaletteEngine.areSystemAnimatorsEnabled());
        if (!shouldRun) {
            stopAnimator();
            return;
        }
        long targetDur = mMotionLevel == MobileDecorPrefs.MotionLevel.SUBTLE
                ? SUBTLE_CYCLE_MS : VIBRANT_CYCLE_MS;
        if (mAnimator != null && mAnimator.isRunning() && mAnimator.getDuration() == targetDur) {
            return;
        }
        stopAnimator();
        mAnimator = ValueAnimator.ofFloat(mPhase, mPhase + 1f);
        mAnimator.setDuration(targetDur);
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

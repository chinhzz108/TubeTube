package com.liskovsoft.smartyoutubetv2.mobile.ui.base;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.liskovsoft.smartyoutubetv2.mobile.ui.prefs.MobileDecorPrefs;

/**
 * Celebratory 14-particle chromatic spark burst + expanding shockwave ring that erupts briefly
 * from any tapped control (Like, Subscribe, Save, Accent Pack switch), then self-detaches after
 * 460ms with zero permanent view hierarchy cost. Uses window-local coordinates so it aligns 100%
 * accurately inside Freeform / Gaming Sidebar floating windows.
 */
public final class SparkBurstOverlay extends View {
    private static final int PARTICLE_COUNT = 14;
    private static final long DURATION_MS = 460L;

    private final Paint mDotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mRingPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float mOriginX;
    private final float mOriginY;
    private final float mMaxRadiusPx;
    private final float mDensity;
    private final int[] mPalette;
    private final float[] mAngles = new float[PARTICLE_COUNT];
    private final float[] mSpeedScale = new float[PARTICLE_COUNT];
    private final float[] mSizeScale = new float[PARTICLE_COUNT];
    private float mProgress;
    private ValueAnimator mAnimator;

    private SparkBurstOverlay(@NonNull Context context,
                              float originX,
                              float originY,
                              @NonNull MobileDecorPrefs.AccentPack pack) {
        super(context);
        mOriginX = originX;
        mOriginY = originY;
        mDensity = context.getResources().getDisplayMetrics().density;
        mMaxRadiusPx = 46f * mDensity;
        mPalette = new int[] {
                pack.accentColor,
                pack.accentSecondary,
                pack.accentTertiary,
                0xFFFFFFFF
        };
        mRingPaint.setStyle(Paint.Style.STROKE);
        mRingPaint.setStrokeWidth(2.2f * mDensity);

        for (int i = 0; i < PARTICLE_COUNT; i++) {
            float baseAngle = (float) (i * (Math.PI * 2.0 / PARTICLE_COUNT));
            float jitter = ((i % 3) - 1) * 0.14f;
            mAngles[i] = baseAngle + jitter;
            mSpeedScale[i] = (i % 2 == 0) ? 1.0f : 0.68f;
            mSizeScale[i] = (i % 3 == 0) ? 3.8f : (i % 2 == 0 ? 2.8f : 2.1f);
        }
        setClickable(false);
        setFocusable(false);
    }

    /** Fires a chromatic burst centered on {@code anchor} when Vibrant motion is active. */
    public static void burstFrom(@Nullable View anchor, @Nullable MobileDecorPrefs.AccentPack pack) {
        if (anchor == null || !anchor.isAttachedToWindow()) {
            return;
        }
        Context ctx = anchor.getContext();
        if (ctx == null) return;
        MobileDecorPrefs.MotionLevel level = MobileDecorPrefs.getMotionLevel(ctx);
        if (!KakashiPaletteEngine.shouldAnimateVibrant(
                level, KakashiPaletteEngine.areSystemAnimatorsEnabled())) {
            return;
        }
        Activity activity = findActivity(ctx);
        if (activity == null || activity.isFinishing() || activity.getWindow() == null) {
            return;
        }
        View decor = activity.getWindow().getDecorView();
        if (!(decor instanceof ViewGroup)) {
            return;
        }
        ViewGroup root = (ViewGroup) decor;
        int[] anchorLoc = new int[2];
        int[] rootLoc = new int[2];
        // Window-local coordinates keep alignment 1:1 in Freeform / Gaming Sidebar floating windows.
        anchor.getLocationInWindow(anchorLoc);
        root.getLocationInWindow(rootLoc);
        float cx = (anchorLoc[0] - rootLoc[0]) + anchor.getWidth() * 0.5f;
        float cy = (anchorLoc[1] - rootLoc[1]) + anchor.getHeight() * 0.5f;
        MobileDecorPrefs.AccentPack resolved = pack != null ? pack : MobileDecorPrefs.getAccentPack(ctx);

        SparkBurstOverlay overlay = new SparkBurstOverlay(activity, cx, cy, resolved);
        root.addView(overlay, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        overlay.playAndRemove(root);
    }

    private void playAndRemove(@NonNull ViewGroup parent) {
        mAnimator = ValueAnimator.ofFloat(0f, 1f);
        mAnimator.setDuration(DURATION_MS);
        mAnimator.setInterpolator(new DecelerateInterpolator(1.8f));
        mAnimator.addUpdateListener(anim -> {
            mProgress = (float) anim.getAnimatedValue();
            invalidate();
        });
        mAnimator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                parent.removeView(SparkBurstOverlay.this);
            }

            @Override
            public void onAnimationCancel(Animator animation) {
                parent.removeView(SparkBurstOverlay.this);
            }
        });
        mAnimator.start();
    }

    @Override
    protected void onDetachedFromWindow() {
        if (mAnimator != null) {
            mAnimator.cancel();
            mAnimator = null;
        }
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float t = mProgress;
        float fade = Math.max(0f, 1f - t * t);
        int ringAlpha = Math.round(fade * 190f);
        if (ringAlpha > 0) {
            mRingPaint.setColor(KakashiPaletteEngine.withAlpha(mPalette[0], ringAlpha));
            mRingPaint.setStrokeWidth(Math.max(0.8f, (1f - t * 0.65f) * 2.4f * mDensity));
            float ringR = (8f * mDensity) + t * mMaxRadiusPx * 0.78f;
            canvas.drawCircle(mOriginX, mOriginY, ringR, mRingPaint);
        }

        int dotAlpha = Math.round(fade * 255f);
        if (dotAlpha <= 0) return;

        for (int i = 0; i < PARTICLE_COUNT; i++) {
            float dist = t * mMaxRadiusPx * mSpeedScale[i];
            float x = mOriginX + (float) Math.cos(mAngles[i]) * dist;
            float y = mOriginY + (float) Math.sin(mAngles[i]) * dist - (t * t * 6f * mDensity);
            float dotR = Math.max(0.9f, mSizeScale[i] * mDensity * (1f - t * 0.58f));
            mDotPaint.setColor(KakashiPaletteEngine.withAlpha(mPalette[i % mPalette.length], dotAlpha));
            canvas.drawCircle(x, y, dotR, mDotPaint);
        }
    }

    @Nullable
    private static Activity findActivity(@Nullable Context ctx) {
        Context cur = ctx;
        while (cur instanceof ContextWrapper) {
            if (cur instanceof Activity) {
                return (Activity) cur;
            }
            cur = ((ContextWrapper) cur).getBaseContext();
        }
        return null;
    }
}

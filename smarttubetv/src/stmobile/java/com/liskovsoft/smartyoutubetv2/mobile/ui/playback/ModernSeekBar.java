package com.liskovsoft.smartyoutubetv2.mobile.ui.playback;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.widget.SeekBar;

import com.liskovsoft.smartyoutubetv2.common.app.models.playback.ui.SeekBarSegment;
import com.liskovsoft.smartyoutubetv2.mobile.ui.base.KakashiMotion;
import com.liskovsoft.smartyoutubetv2.mobile.ui.base.KakashiPaletteEngine;
import com.liskovsoft.smartyoutubetv2.mobile.ui.prefs.MobileDecorPrefs;

import java.util.ArrayList;
import java.util.List;

/**
 * Kakashi Aurora Modern player seek bar: vibrant 3-stop theme-reactive neon gradient progress,
 * glowing radial halo around the thumb while scrubbing, SponsorBlock & chapter marks, and
 * smooth animated track thickening for confident one-handed precision.
 */
public class ModernSeekBar extends SeekBar {
    private static final float MIN_MARK_DP = 4f;
    private static final int TRACK_COLOR = 0x3DE8EEF5;
    private static final int BUFFERED_COLOR = 0x8CE8EEF5;

    private final List<Mark> mMarks = new ArrayList<>();
    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mProgressPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mHaloPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix mHaloMatrix = new Matrix();
    private final RectF mRect = new RectF();
    private final float mDensity;
    private final float mMinMarkPx;
    private final float mNormalTrackPx;
    private final float mActiveTrackPx;
    private MobileDecorPrefs.AccentPack mPack = MobileDecorPrefs.AccentPack.PRISM;
    private RadialGradient mHaloShader;
    private float mShaderWidth = -1f;
    private float mScrubFraction;
    private boolean mScrubbing;
    private ValueAnimator mScrubAnimator;

    private static final class Mark {
        final float start;
        final float end;
        final int color;

        Mark(float start, float end, int color) {
            this.start = start;
            this.end = end;
            this.color = color;
        }
    }

    public ModernSeekBar(Context context) {
        this(context, null);
    }

    public ModernSeekBar(Context context, AttributeSet attrs) {
        this(context, attrs, android.R.attr.seekBarStyle);
    }

    public ModernSeekBar(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        mDensity = context.getResources().getDisplayMetrics().density;
        mMinMarkPx = MIN_MARK_DP * mDensity;
        mNormalTrackPx = 3.5f * mDensity;
        mActiveTrackPx = 6.5f * mDensity;
        if (!isInEditMode()) {
            mPack = MobileDecorPrefs.getAccentPack(context);
        }
        mProgressPaint.setColor(mPack.accentColor);
    }

    /** Re-reads the active theme pack so live palette switches reflect immediately on the seek bar. */
    public void refreshDecorTheme() {
        Context ctx = getContext();
        if (ctx == null) return;
        MobileDecorPrefs.AccentPack latest = MobileDecorPrefs.getAccentPack(ctx);
        if (latest != mPack) {
            mPack = latest;
            mShaderWidth = -1f;
            mHaloShader = null;
            mProgressPaint.setColor(mPack.accentColor);
            invalidate();
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (!isEnabled()) {
            if (mScrubbing) {
                setScrubbing(false);
            }
            return false;
        }
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                setScrubbing(true);
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                setScrubbing(false);
                break;
            default:
                break;
        }
        return super.onTouchEvent(event);
    }

    private void setScrubbing(boolean scrubbing) {
        if (mScrubbing == scrubbing) return;
        mScrubbing = scrubbing;
        if (mScrubAnimator != null) {
            mScrubAnimator.cancel();
            mScrubAnimator = null;
        }
        float target = scrubbing ? 1f : 0f;
        if (!KakashiPaletteEngine.areSystemAnimatorsEnabled()) {
            mScrubFraction = target;
            invalidate();
            return;
        }
        mScrubAnimator = ValueAnimator.ofFloat(mScrubFraction, target);
        mScrubAnimator.setDuration(140L);
        mScrubAnimator.setInterpolator(KakashiMotion.FAST_OUT_SLOW_IN);
        mScrubAnimator.addUpdateListener(anim -> {
            mScrubFraction = (float) anim.getAnimatedValue();
            invalidate();
        });
        mScrubAnimator.start();
    }

    @Override
    protected void onDetachedFromWindow() {
        if (mScrubAnimator != null) {
            mScrubAnimator.cancel();
            mScrubAnimator = null;
        }
        super.onDetachedFromWindow();
    }

    public void addSegments(List<SeekBarSegment> segments) {
        if (segments == null) {
            mMarks.clear();
        } else {
            for (SeekBarSegment segment : segments) {
                if (segment == null
                        || !(segment.startProgress >= 0f && segment.startProgress < 1f && segment.endProgress >= 0f)) {
                    continue;
                }
                float s = segment.startProgress;
                float e = Math.min(segment.endProgress, 1f);
                if (!containsMark(s, e, segment.color)) {
                    mMarks.add(new Mark(s, e, segment.color));
                }
            }
        }
        invalidate();
    }

    /** Removes only SponsorBlock range marks (end > start), keeping chapter boundary ticks intact. */
    public void clearRangeSegments() {
        boolean removed = false;
        for (int i = mMarks.size() - 1; i >= 0; i--) {
            Mark m = mMarks.get(i);
            if (m.end - m.start > 0.0005f) {
                mMarks.remove(i);
                removed = true;
            }
        }
        if (removed) {
            invalidate();
        }
    }

    private boolean containsMark(float start, float end, int color) {
        for (int i = 0, n = mMarks.size(); i < n; i++) {
            Mark m = mMarks.get(i);
            if (m.color == color && Math.abs(m.start - start) < 0.0005f && Math.abs(m.end - end) < 0.0005f) {
                return true;
            }
        }
        return false;
    }

    public boolean hasSegments() {
        return !mMarks.isEmpty();
    }

    /**
     * Computes the overflow-safe SeekBar secondary progress representing how far ahead ExoPlayer
     * has preloaded/buffered the current video. Always clamped to [playedProgress..max] when valid.
     */
    public static int computeBufferedProgress(long positionMs, long bufferedPositionMs, long durationMs, int max) {
        if (durationMs <= 0L || max <= 0) {
            return 0;
        }
        long clampedPos = Math.max(0L, Math.min(positionMs, durationMs));
        long clampedBuf = bufferedPositionMs > 0L
                ? Math.max(clampedPos, Math.min(bufferedPositionMs, durationMs))
                : clampedPos;
        if (clampedBuf <= 0L) {
            return 0;
        }
        long scaled = (clampedBuf * (long) max) / durationMs;
        return (int) Math.max(0L, Math.min((long) max, scaled));
    }

    private void ensureProgressShader(float left, float right) {
        float width = right - left;
        if (width <= 0f || Math.abs(width - mShaderWidth) < 0.5f) {
            return;
        }
        mShaderWidth = width;
        mProgressPaint.setShader(new LinearGradient(
                left, 0f, right, 0f,
                new int[] { mPack.accentColor, mPack.accentSecondary, mPack.accentTertiary },
                new float[] { 0f, 0.58f, 1f },
                Shader.TileMode.CLAMP));
    }

    @Override
    protected synchronized void onDraw(Canvas canvas) {
        float trackWidth = getWidth() - getPaddingLeft() - getPaddingRight();
        if (trackWidth <= 0f) {
            return;
        }
        float trackHeight = mNormalTrackPx + (mActiveTrackPx - mNormalTrackPx) * mScrubFraction;
        float left = getPaddingLeft();
        float right = left + trackWidth;
        float centerY = getPaddingTop() + (getHeight() - getPaddingTop() - getPaddingBottom()) * 0.5f;
        float top = centerY - trackHeight * 0.5f;
        float bottom = top + trackHeight;
        int max = Math.max(getMax(), 1);
        int clampedProgress = Math.min(Math.max(getProgress(), 0), max);
        int clampedBuffered = Math.min(Math.max(getSecondaryProgress(), clampedProgress), max);
        float progressX = left + trackWidth * clampedProgress / max;
        float bufferedX = left + trackWidth * clampedBuffered / max;
        float radius = trackHeight * 0.5f;

        // 1. Base unbuffered track
        mPaint.setColor(TRACK_COLOR);
        mRect.set(left, top, right, bottom);
        canvas.drawRoundRect(mRect, radius, radius, mPaint);

        // 2. YouTube-style preloaded/buffered region ahead of playback head
        if (bufferedX > left) {
            mPaint.setColor(BUFFERED_COLOR);
            mRect.set(left, top, bufferedX, bottom);
            canvas.drawRoundRect(mRect, radius, radius, mPaint);
        }

        // 3. Vibrant 3-stop Aurora/Neon gradient played progress fill
        if (progressX > left) {
            ensureProgressShader(left, right);
            mRect.set(left, top, progressX, bottom);
            canvas.drawRoundRect(mRect, radius, radius, mProgressPaint);
        }

        for (int i = 0, n = mMarks.size(); i < n; i++) {
            Mark mark = mMarks.get(i);
            float startX = Math.min(left + mark.start * trackWidth, Math.max(left, right - mMinMarkPx));
            float endX = Math.min(right, Math.max(left + mark.end * trackWidth, startX + mMinMarkPx));
            mPaint.setColor(mark.color);
            canvas.drawRect(startX, top, endX, bottom, mPaint);
        }

        // 4. Soft neon radial halo around the thumb (zero allocations per frame via cached shader+Matrix)
        float haloRadius = (9f + 7f * mScrubFraction) * mDensity;
        int haloAlpha = Math.round(72f + 108f * mScrubFraction);
        if (mHaloShader == null) {
            mHaloShader = new RadialGradient(
                    0f, 0f, 1f,
                    mPack.accentColor,
                    0x00000000,
                    Shader.TileMode.CLAMP);
            mHaloPaint.setShader(mHaloShader);
        }
        mHaloMatrix.setScale(haloRadius, haloRadius);
        mHaloMatrix.postTranslate(progressX, centerY);
        mHaloShader.setLocalMatrix(mHaloMatrix);
        mHaloPaint.setAlpha(haloAlpha);
        canvas.drawCircle(progressX, centerY, haloRadius, mHaloPaint);

        drawThumb(canvas);
    }

    private void drawThumb(Canvas canvas) {
        Drawable thumb = getThumb();
        if (thumb != null) {
            int saveCount = canvas.save();
            canvas.translate(getPaddingLeft() - getThumbOffset(), getPaddingTop());
            thumb.draw(canvas);
            canvas.restoreToCount(saveCount);
        }
    }
}

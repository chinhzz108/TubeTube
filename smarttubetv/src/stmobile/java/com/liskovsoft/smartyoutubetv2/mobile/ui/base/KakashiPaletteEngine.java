package com.liskovsoft.smartyoutubetv2.mobile.ui.base;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.LinearGradient;
import android.graphics.Shader;
import android.graphics.drawable.ClipDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.os.Build;
import android.view.Gravity;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.liskovsoft.smartyoutubetv2.mobile.ui.prefs.MobileDecorPrefs;

import java.util.Locale;

/**
 * Multi-stop Aurora/Prism palette builder and pure-JVM visual policy helpers for TubeTube.
 * Generates theme-synchronized gradient pills, subscribe CTAs, progress bars, shimmering brand
 * title shaders, and WCAG-safe contrasting text colors across both Dark and Light modes.
 */
public final class KakashiPaletteEngine {
    public static final int COLOR_ON_LIGHT = 0xFF06131C;
    public static final int COLOR_ON_DARK = 0xFFFFFFFF;

    private KakashiPaletteEngine() {}

    /** Applies alpha (0..255) to an ARGB color without modifying RGB channels. */
    public static int withAlpha(int argb, int alpha) {
        int a = Math.max(0, Math.min(255, alpha));
        return (a << 24) | (argb & 0x00FFFFFF);
    }

    /** Linearly blends two ARGB colors by {@code fraction} in [0..1]. */
    public static int blendColors(int from, int to, float fraction) {
        float t = Math.max(0f, Math.min(1f, fraction));
        int a1 = (from >>> 24) & 0xFF;
        int r1 = (from >> 16) & 0xFF;
        int g1 = (from >> 8) & 0xFF;
        int b1 = from & 0xFF;
        int a2 = (to >>> 24) & 0xFF;
        int r2 = (to >> 16) & 0xFF;
        int g2 = (to >> 8) & 0xFF;
        int b2 = to & 0xFF;
        int a = Math.round(a1 + (a2 - a1) * t);
        int r = Math.round(r1 + (r2 - r1) * t);
        int g = Math.round(g1 + (g2 - g1) * t);
        int b = Math.round(b1 + (b2 - b1) * t);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    /** Computes WCAG relative luminance in [0..1] for an opaque RGB color. */
    public static double relativeLuminance(int rgb) {
        double r = linearizeChannel(((rgb >> 16) & 0xFF) / 255.0);
        double g = linearizeChannel(((rgb >> 8) & 0xFF) / 255.0);
        double b = linearizeChannel((rgb & 0xFF) / 255.0);
        return 0.2126 * r + 0.7152 * g + 0.0722 * b;
    }

    private static double linearizeChannel(double c) {
        return c <= 0.03928 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
    }

    /** Picks dark obsidian or pure white text for optimal legibility over a 2-stop gradient pill. */
    public static int bestOnGradientTextColor(int startColor, int endColor) {
        int mid = blendColors(startColor, endColor, 0.5f);
        return relativeLuminance(mid) > 0.36 ? COLOR_ON_LIGHT : COLOR_ON_DARK;
    }

    /** Pure policy check: whether continuous ambient animations (aurora drift, equalizer, border glow) may run. */
    public static boolean shouldAnimateContinuous(@NonNull MobileDecorPrefs.MotionLevel level,
                                                  boolean systemAnimatorsEnabled) {
        return systemAnimatorsEnabled && level != MobileDecorPrefs.MotionLevel.OFF;
    }

    /** Pure policy check: whether full expressive effects (spark bursts, rotating sweep rims, card glide) may run. */
    public static boolean shouldAnimateVibrant(@NonNull MobileDecorPrefs.MotionLevel level,
                                               boolean systemAnimatorsEnabled) {
        return systemAnimatorsEnabled && level == MobileDecorPrefs.MotionLevel.VIBRANT;
    }

    /** Computes harmonic Lissajous orb offset normalized in [-1..1] for smooth organic aurora drift. */
    public static float computeOrbWave(float phaseRadians, float freqMultiplier, float phaseOffset) {
        return (float) Math.sin(phaseRadians * freqMultiplier + phaseOffset);
    }

    /** Returns true when a video card badge denotes an active LIVE broadcast (EN/VI). */
    public static boolean isLiveBadgeText(@Nullable String badge) {
        if (badge == null) return false;
        String t = badge.trim().toUpperCase(Locale.ROOT);
        return "LIVE".equals(t) || "TRỰC TIẾP".equals(t) || "TRUC TIEP".equals(t)
                || t.startsWith("LIVE ") || t.contains("• LIVE");
    }

    public static boolean isDarkTheme(@Nullable Context ctx) {
        if (ctx == null) return true;
        int mode = ctx.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return mode == Configuration.UI_MODE_NIGHT_YES;
    }

    public static boolean areSystemAnimatorsEnabled() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            return ValueAnimator.areAnimatorsEnabled();
        }
        return true;
    }

    /** Builds a vibrant 2-stop gradient selected pill (for quick-section & filter chips). */
    @NonNull
    public static GradientDrawable createSelectedPillDrawable(@NonNull MobileDecorPrefs.AccentPack pack,
                                                              float density) {
        GradientDrawable d = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[] { pack.accentColor, pack.accentSecondary });
        d.setCornerRadius(18f * density);
        d.setStroke(Math.max(1, Math.round(1f * density)), withAlpha(0xFFFFFFFF, 72));
        return d;
    }

    /** Builds a sleek frosted idle chip tinted subtly by the active theme pack. */
    @NonNull
    public static GradientDrawable createIdleChipDrawable(@NonNull MobileDecorPrefs.AccentPack pack,
                                                          boolean darkTheme,
                                                          float density) {
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(18f * density);
        int baseFill = darkTheme
                ? blendColors(0xFF17202C, pack.accentColor, 0.08f)
                : blendColors(0xFFE6ECF4, pack.accentColor, 0.07f);
        int stroke = darkTheme
                ? withAlpha(pack.accentColor, 72)
                : withAlpha(pack.accentColor, 90);
        d.setColor(baseFill);
        d.setStroke(Math.max(1, Math.round(1f * density)), stroke);
        return d;
    }

    /** Builds a 3-stop horizontal gradient accent strip for toolbars & dialogs. */
    @NonNull
    public static GradientDrawable createGradientBarDrawable(@NonNull MobileDecorPrefs.AccentPack pack) {
        return new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                new int[] { pack.accentColor, pack.accentSecondary, pack.accentTertiary });
    }

    /** Builds a high-energy gradient CTA pill for the Subscribe button. */
    @NonNull
    public static GradientDrawable createSubscribeCtaDrawable(@NonNull MobileDecorPrefs.AccentPack pack,
                                                              float density) {
        GradientDrawable d = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                new int[] { pack.accentColor, pack.accentSecondary });
        d.setCornerRadius(20f * density);
        return d;
    }

    /** Builds a vibrant 3-stop progress drawable for the Mini-Player bar (with buffered track). */
    @NonNull
    public static LayerDrawable createMiniProgressDrawable(@NonNull MobileDecorPrefs.AccentPack pack,
                                                           boolean darkTheme) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(darkTheme ? 0x33FFFFFF : 0x260F172A);

        GradientDrawable secShape = new GradientDrawable();
        secShape.setColor(darkTheme ? 0x66E8EEF5 : 0x4D0F172A);
        ClipDrawable sec = new ClipDrawable(secShape, Gravity.START, ClipDrawable.HORIZONTAL);

        GradientDrawable progShape = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                new int[] { pack.accentColor, pack.accentSecondary, pack.accentTertiary });
        ClipDrawable prog = new ClipDrawable(progShape, Gravity.START, ClipDrawable.HORIZONTAL);

        LayerDrawable ld = new LayerDrawable(new Drawable[] { bg, sec, prog });
        ld.setId(0, android.R.id.background);
        ld.setId(1, android.R.id.secondaryProgress);
        ld.setId(2, android.R.id.progress);
        return ld;
    }

    /**
     * Paints a TextView with a crisp horizontal 3-stop theme gradient shader (e.g. brand wordmark).
     * Automatically falls back to vibrant readable text in Light Mode so contrast never drops.
     */
    public static void applyGradientText(@Nullable TextView tv,
                                         @NonNull MobileDecorPrefs.AccentPack pack,
                                         boolean darkTheme) {
        if (tv == null) return;
        CharSequence text = tv.getText();
        float width = text != null && text.length() > 0
                ? Math.max(tv.getPaint().measureText(text, 0, text.length()), 120f)
                : 220f;
        int c0 = darkTheme ? blendColors(pack.accentColor, 0xFFFFFFFF, 0.25f)
                : blendColors(pack.accentColor, 0xFF0F172A, 0.35f);
        int c1 = darkTheme ? blendColors(pack.accentSecondary, 0xFFFFFFFF, 0.15f)
                : blendColors(pack.accentSecondary, 0xFF0F172A, 0.32f);
        int c2 = darkTheme ? blendColors(pack.accentTertiary, 0xFFFFFFFF, 0.20f)
                : blendColors(pack.accentTertiary, 0xFF0F172A, 0.35f);
        LinearGradient shader = new LinearGradient(
                0f, 0f, width, 0f,
                new int[] { c0, c1, c2 },
                new float[] { 0f, 0.55f, 1f },
                Shader.TileMode.CLAMP);
        tv.getPaint().setShader(shader);
        tv.invalidate();
    }

    /** Clears any gradient shader previously applied by {@link #applyGradientText}. */
    public static void clearGradientText(@Nullable TextView tv) {
        if (tv == null) return;
        if (tv.getPaint().getShader() != null) {
            tv.getPaint().setShader(null);
            tv.invalidate();
        }
    }
}

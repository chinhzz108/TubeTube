package com.liskovsoft.smartyoutubetv2.mobile.ui.playback;

import com.liskovsoft.smartyoutubetv2.mobile.nativecore.TubeTubeRustBridge;

/**
 * Dominant ambient RGB color extraction & smooth interpolation engine for YouTube-style Ambient Mode.
 * Executes natively in Rust ({@code tubetube_core::ambient}) over raw ARGB pixels on Android with
 * zero per-frame allocations, and keeps an identical pure-Java fallback for host JVM unit tests.
 */
public final class AmbientColorPolicy {
    public static final int DEFAULT_FALLBACK_COLOR = 0xFF1A2634;

    private AmbientColorPolicy() {}

    /** Computes a tasteful dominant ambient accent color from ARGB pixels. */
    public static int extractAmbientColor(int[] pixels) {
        if (pixels == null || pixels.length == 0) {
            return DEFAULT_FALLBACK_COLOR;
        }
        if (TubeTubeRustBridge.isNativeLoaded()) {
            int nativeColor = TubeTubeRustBridge.extractAmbientColor(pixels);
            if (nativeColor != 0) {
                return nativeColor;
            }
        }
        long rSum = 0L;
        long gSum = 0L;
        long bSum = 0L;
        long weightSum = 0L;

        for (int px : pixels) {
            int r = (px >> 16) & 0xFF;
            int g = (px >> 8) & 0xFF;
            int b = px & 0xFF;
            int max = Math.max(r, Math.max(g, b));
            int min = Math.min(r, Math.min(g, b));
            // Skip near-black letterbox pixels and pure blown-out white pixels
            if (max < 24 || min > 235) {
                continue;
            }
            int chroma = max - min;
            // Weight more colorful pixels higher so the glow captures the scene's mood
            long w = 1L + (chroma / 16L);
            rSum += r * w;
            gSum += g * w;
            bSum += b * w;
            weightSum += w;
        }

        if (weightSum == 0L) {
            return DEFAULT_FALLBACK_COLOR;
        }

        int avgR = (int) (rSum / weightSum);
        int avgG = (int) (gSum / weightSum);
        int avgB = (int) (bSum / weightSum);
        return normalizeForGlow(avgR, avgG, avgB);
    }

    /** Gently saturates and clamps RGB into a rich, cinema-safe luminance range. */
    public static int normalizeForGlow(int r, int g, int b) {
        float rf = r / 255f;
        float gf = g / 255f;
        float bf = b / 255f;
        float max = Math.max(rf, Math.max(gf, bf));
        float min = Math.min(rf, Math.min(gf, bf));
        float l = (max + min) * 0.5f;

        // Boost chroma slightly (1.2x) around luminance
        float boost = 1.2f;
        rf = clamp01(l + (rf - l) * boost);
        gf = clamp01(l + (gf - l) * boost);
        bf = clamp01(l + (bf - l) * boost);

        // Clamp overall brightness to [0.22, 0.58] so glow is visible yet never washes out white text
        float lum = 0.2126f * rf + 0.7152f * gf + 0.0722f * bf;
        if (lum > 0.58f && lum > 0.001f) {
            float scale = 0.58f / lum;
            rf *= scale;
            gf *= scale;
            bf *= scale;
        } else if (lum < 0.22f && lum > 0.001f) {
            float scale = Math.min(2.0f, 0.22f / lum);
            rf = clamp01(rf * scale);
            gf = clamp01(gf * scale);
            bf = clamp01(bf * scale);
        }

        int ri = Math.round(rf * 255f);
        int gi = Math.round(gf * 255f);
        int bi = Math.round(bf * 255f);
        return (0xFF << 24) | (ri << 16) | (gi << 8) | bi;
    }

    /** Linearly interpolates two opaque ARGB colors. */
    public static int lerpColor(int from, int to, float fraction) {
        float t = clamp01(fraction);
        int r1 = (from >> 16) & 0xFF;
        int g1 = (from >> 8) & 0xFF;
        int b1 = from & 0xFF;
        int r2 = (to >> 16) & 0xFF;
        int g2 = (to >> 8) & 0xFF;
        int b2 = to & 0xFF;
        int r = Math.round(r1 + (r2 - r1) * t);
        int g = Math.round(g1 + (g2 - g1) * t);
        int b = Math.round(b1 + (b2 - b1) * t);
        return (0xFF << 24) | (r << 16) | (g << 8) | b;
    }

    /** Applies alpha (0..255) to an RGB color. */
    public static int withAlpha(int rgb, int alpha) {
        int a = Math.max(0, Math.min(255, alpha));
        return (a << 24) | (rgb & 0x00FFFFFF);
    }

    private static float clamp01(float v) {
        return Math.max(0f, Math.min(1f, v));
    }
}

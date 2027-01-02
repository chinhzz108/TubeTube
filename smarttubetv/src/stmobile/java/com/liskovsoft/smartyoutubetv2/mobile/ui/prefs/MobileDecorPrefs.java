package com.liskovsoft.smartyoutubetv2.mobile.ui.prefs;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.liskovsoft.smartyoutubetv2.tv.R;

/**
 * Persists user-chosen TubeTube visual decoration and live-motion preferences:
 * - 8 vibrant 3-stop Aurora/Neon Color Accent Packs (Neon Prism, Aurora Cyber, Chidori,
 *   Sharingan, Sakura, Konoha, Hokage, Kamui)
 * - 3 Motion Levels (Vibrant live aurora/borders/sparks, Subtle, Off)
 * - 12 Kakashi / Ninja Header Motifs (plus Off)
 */
public final class MobileDecorPrefs {
    private static final String PREFS = "mobile_decor_prefs";
    private static final String KEY_ACCENT = "accent_pack";
    private static final String KEY_MOTIF = "header_motif";
    private static final String KEY_MOTION = "motion_level";

    public enum AccentPack {
        PRISM("prism", "Neon Prism", "Lăng kính Cầu vồng",
                0xFF00F5D4, 0xFFEC4899, 0xFFFACC15,
                R.drawable.tt_theme_prism_banner, R.drawable.tt_theme_prism_pill),
        AURORA("aurora", "Aurora Cyber", "Cực quang Cyber",
                0xFF34D399, 0xFF38BDF8, 0xFFA855F7,
                R.drawable.tt_theme_aurora_banner, R.drawable.tt_theme_aurora_pill),
        CHIDORI("chidori", "Chidori Cyan", "Chidori Xanh điện",
                0xFF38BDF8, 0xFF818CF8, 0xFFF43F5E,
                R.drawable.tt_asset_theme_chidori_banner, R.drawable.tt_asset_theme_chidori_pill),
        SHARINGAN("sharingan", "Sharingan Crimson", "Sharingan Đỏ rực",
                0xFFFB7185, 0xFFF43F5E, 0xFFF59E0B,
                R.drawable.tt_asset_theme_sharingan_banner, R.drawable.tt_asset_theme_sharingan_pill),
        SAKURA("sakura", "Sakura Neon", "Sakura Hồng Neon",
                0xFFF472B6, 0xFFC084FC, 0xFF38BDF8,
                R.drawable.tt_asset_theme_sakura_banner, R.drawable.tt_asset_theme_sakura_pill),
        KONOHA("konoha", "Konoha Emerald", "Konoha Ngọc lục bảo",
                0xFF34D399, 0xFF10B981, 0xFFFACC15,
                R.drawable.tt_asset_theme_konoha_banner, R.drawable.tt_asset_theme_konoha_pill),
        HOKAGE("hokage", "Hokage Sunset", "Hokage Hoàng hôn",
                0xFFFBBF24, 0xFFF97316, 0xFFF43F5E,
                R.drawable.tt_asset_theme_hokage_banner, R.drawable.tt_asset_theme_hokage_pill),
        KAMUI("kamui", "Kamui Violet", "Kamui Tím huyền ảo",
                0xFFC084FC, 0xFFA855F7, 0xFF22D3EE,
                R.drawable.tt_asset_theme_kamui_banner, R.drawable.tt_asset_theme_kamui_pill);

        public final String id;
        public final String labelEn;
        public final String labelVi;
        public final int accentColor;
        public final int accentSecondary;
        public final int accentTertiary;
        public final int bannerResId;
        public final int pillResId;

        AccentPack(String id, String labelEn, String labelVi,
                   int accentColor, int accentSecondary, int accentTertiary,
                   int bannerResId, int pillResId) {
            this.id = id;
            this.labelEn = labelEn;
            this.labelVi = labelVi;
            this.accentColor = accentColor;
            this.accentSecondary = accentSecondary;
            this.accentTertiary = accentTertiary;
            this.bannerResId = bannerResId;
            this.pillResId = pillResId;
        }

        public String displayName(boolean vi) {
            return vi ? labelVi : labelEn;
        }

        /** Returns the 3 coordinated neon-aurora stops for gradients, orbs, and particles. */
        @NonNull
        public int[] paletteStops() {
            return new int[] { accentColor, accentSecondary, accentTertiary };
        }

        public static AccentPack fromId(@Nullable String raw) {
            if (raw != null) {
                for (AccentPack p : values()) {
                    if (p.id.equalsIgnoreCase(raw) || p.name().equalsIgnoreCase(raw)) {
                        return p;
                    }
                }
            }
            return PRISM;
        }
    }

    public enum MotionLevel {
        VIBRANT("vibrant", "Vibrant", "Rực rỡ"),
        SUBTLE("subtle", "Subtle", "Nhẹ nhàng"),
        OFF("off", "Off", "Tắt hiệu ứng");

        public final String id;
        public final String labelEn;
        public final String labelVi;

        MotionLevel(String id, String labelEn, String labelVi) {
            this.id = id;
            this.labelEn = labelEn;
            this.labelVi = labelVi;
        }

        public String displayName(boolean vi) {
            return vi ? labelVi : labelEn;
        }

        public static MotionLevel fromId(@Nullable String raw) {
            if (raw != null) {
                for (MotionLevel m : values()) {
                    if (m.id.equalsIgnoreCase(raw) || m.name().equalsIgnoreCase(raw)) {
                        return m;
                    }
                }
            }
            return VIBRANT;
        }
    }

    public enum HeaderMotif {
        CHIDORI_BOLT("chidori_bolt", "Chidori Bolt", "Tia sét Chidori", R.drawable.tt_asset_motif_chidori_bolt),
        SHARINGAN("sharingan", "Sharingan", "Sharingan", R.drawable.tt_asset_motif_sharingan_ring),
        SHURIKEN("shuriken", "Shuriken", "Phi tiêu Shuriken", R.drawable.tt_asset_motif_shuriken_star),
        KUNAI("kunai", "Kunai", "Dao Kunai", R.drawable.tt_asset_motif_kunai_badge),
        KONOHA("konoha", "Konoha Leaf", "Lá Konoha", R.drawable.tt_asset_motif_konoha_swirl),
        ANBU("anbu", "ANBU Mask", "Mặt nạ ANBU", R.drawable.tt_asset_motif_anbu_crest),
        KAMUI("kamui", "Kamui Vortex", "Xoáy Kamui", R.drawable.tt_asset_motif_kamui_spiral),
        SAKURA("sakura", "Sakura Blossom", "Hoa anh đào", R.drawable.tt_asset_motif_sakura_petal),
        WAVE("wave", "Seigaiha Wave", "Sóng Nhật Bản", R.drawable.tt_asset_motif_wave_pattern),
        CLOUD("cloud", "Crimson Cloud", "Mây đỏ", R.drawable.tt_asset_motif_cloud_crimson),
        HEADBAND("headband", "Headband Plate", "Băng trán Ninja", R.drawable.tt_asset_motif_headband_plate),
        SPARKLE("sparkle", "Neon Sparkle", "Sao lấp lánh", R.drawable.tt_asset_motif_sparkle_burst),
        NONE("none", "None (Minimal)", "Tắt (Tối giản)", 0);

        public final String id;
        public final String labelEn;
        public final String labelVi;
        public final int drawableResId;

        HeaderMotif(String id, String labelEn, String labelVi, int drawableResId) {
            this.id = id;
            this.labelEn = labelEn;
            this.labelVi = labelVi;
            this.drawableResId = drawableResId;
        }

        public String displayName(boolean vi) {
            return vi ? labelVi : labelEn;
        }

        public static HeaderMotif fromId(@Nullable String raw) {
            if (raw != null) {
                for (HeaderMotif m : values()) {
                    if (m.id.equalsIgnoreCase(raw) || m.name().equalsIgnoreCase(raw)) {
                        return m;
                    }
                }
            }
            return CHIDORI_BOLT;
        }
    }

    private MobileDecorPrefs() {}

    @NonNull
    public static AccentPack getAccentPack(@Nullable Context ctx) {
        if (ctx == null) return AccentPack.PRISM;
        return AccentPack.fromId(prefs(ctx).getString(KEY_ACCENT, AccentPack.PRISM.id));
    }

    public static void setAccentPack(@Nullable Context ctx, @NonNull AccentPack pack) {
        if (ctx == null) return;
        prefs(ctx).edit().putString(KEY_ACCENT, pack.id).apply();
    }

    @NonNull
    public static MotionLevel getMotionLevel(@Nullable Context ctx) {
        if (ctx == null) return MotionLevel.VIBRANT;
        return MotionLevel.fromId(prefs(ctx).getString(KEY_MOTION, MotionLevel.VIBRANT.id));
    }

    public static void setMotionLevel(@Nullable Context ctx, @NonNull MotionLevel level) {
        if (ctx == null) return;
        prefs(ctx).edit().putString(KEY_MOTION, level.id).apply();
    }

    @NonNull
    public static HeaderMotif getHeaderMotif(@Nullable Context ctx) {
        if (ctx == null) return HeaderMotif.CHIDORI_BOLT;
        return HeaderMotif.fromId(prefs(ctx).getString(KEY_MOTIF, HeaderMotif.CHIDORI_BOLT.id));
    }

    public static void setHeaderMotif(@Nullable Context ctx, @NonNull HeaderMotif motif) {
        if (ctx == null) return;
        prefs(ctx).edit().putString(KEY_MOTIF, motif.id).apply();
    }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}

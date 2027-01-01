package com.liskovsoft.smartyoutubetv2.mobile.ui.prefs;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.liskovsoft.smartyoutubetv2.tv.R;

/**
 * Persists user-chosen TubeTube visual decoration preferences:
 * - 6 vibrant Kakashi Color Accent Packs (Chidori Cyan, Sharingan Crimson, Sakura Neon,
 *   Konoha Emerald, Hokage Sunset, Kamui Violet)
 * - 12 Kakashi / Ninja Header Motifs (plus Off)
 */
public final class MobileDecorPrefs {
    private static final String PREFS = "mobile_decor_prefs";
    private static final String KEY_ACCENT = "accent_pack";
    private static final String KEY_MOTIF = "header_motif";

    public enum AccentPack {
        CHIDORI("chidori", "Chidori Cyan", "Chidori Xanh điện", 0xFF38BDF8,
                R.drawable.tt_asset_theme_chidori_banner, R.drawable.tt_asset_theme_chidori_pill),
        SHARINGAN("sharingan", "Sharingan Crimson", "Sharingan Đỏ rực", 0xFFF43F5E,
                R.drawable.tt_asset_theme_sharingan_banner, R.drawable.tt_asset_theme_sharingan_pill),
        SAKURA("sakura", "Sakura Neon", "Sakura Hồng Neon", 0xFFEC4899,
                R.drawable.tt_asset_theme_sakura_banner, R.drawable.tt_asset_theme_sakura_pill),
        KONOHA("konoha", "Konoha Emerald", "Konoha Ngọc lục bảo", 0xFF10B981,
                R.drawable.tt_asset_theme_konoha_banner, R.drawable.tt_asset_theme_konoha_pill),
        HOKAGE("hokage", "Hokage Sunset", "Hokage Hoàng hôn", 0xFFF59E0B,
                R.drawable.tt_asset_theme_hokage_banner, R.drawable.tt_asset_theme_hokage_pill),
        KAMUI("kamui", "Kamui Violet", "Kamui Tím huyền ảo", 0xFFA855F7,
                R.drawable.tt_asset_theme_kamui_banner, R.drawable.tt_asset_theme_kamui_pill);

        public final String id;
        public final String labelEn;
        public final String labelVi;
        public final int accentColor;
        public final int bannerResId;
        public final int pillResId;

        AccentPack(String id, String labelEn, String labelVi, int accentColor,
                   int bannerResId, int pillResId) {
            this.id = id;
            this.labelEn = labelEn;
            this.labelVi = labelVi;
            this.accentColor = accentColor;
            this.bannerResId = bannerResId;
            this.pillResId = pillResId;
        }

        public String displayName(boolean vi) {
            return vi ? labelVi : labelEn;
        }

        public static AccentPack fromId(@Nullable String raw) {
            if (raw != null) {
                for (AccentPack p : values()) {
                    if (p.id.equalsIgnoreCase(raw) || p.name().equalsIgnoreCase(raw)) {
                        return p;
                    }
                }
            }
            return CHIDORI;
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
        if (ctx == null) return AccentPack.CHIDORI;
        return AccentPack.fromId(prefs(ctx).getString(KEY_ACCENT, AccentPack.CHIDORI.id));
    }

    public static void setAccentPack(@Nullable Context ctx, @NonNull AccentPack pack) {
        if (ctx == null) return;
        prefs(ctx).edit().putString(KEY_ACCENT, pack.id).apply();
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

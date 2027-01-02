package com.liskovsoft.smartyoutubetv2.mobile.ui.browse;

import android.app.Activity;
import android.content.Context;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.liskovsoft.smartyoutubetv2.mobile.notifications.MobileNotificationsLoader;
import com.liskovsoft.smartyoutubetv2.mobile.offline.OfflineDialogs;
import com.liskovsoft.smartyoutubetv2.mobile.ui.base.AnimatedGradientBorderDrawable;
import com.liskovsoft.smartyoutubetv2.mobile.ui.base.AuroraHeaderView;
import com.liskovsoft.smartyoutubetv2.mobile.ui.base.KakashiMotion;
import com.liskovsoft.smartyoutubetv2.mobile.ui.base.KakashiPaletteEngine;
import com.liskovsoft.smartyoutubetv2.mobile.ui.base.MiniEqualizerView;
import com.liskovsoft.smartyoutubetv2.mobile.ui.base.SparkBurstOverlay;
import com.liskovsoft.smartyoutubetv2.mobile.ui.prefs.MobileAssetCatalog;
import com.liskovsoft.smartyoutubetv2.mobile.ui.prefs.MobileDecorPrefs;
import com.liskovsoft.smartyoutubetv2.tv.R;

/**
 * Interactive Color, Live Motion & 100-Asset Studio opened from the Top Bar emblem or Settings:
 * - Live Aurora + Rotating Neon Border + Equalizer preview banner
 * - Pick any of 8 multi-stop Aurora/Neon Color Packs (Neon Prism, Aurora Cyber, Chidori,
 *   Sharingan, Sakura, Konoha, Hokage, Kamui) with celebratory spark bursts
 * - Choose Live Motion level (Vibrant / Subtle / Off)
 * - Pick any of 12 Kakashi / Ninja Header Motifs (or Off)
 * - Browse all 100 optimized vector/gradient assets live in a 4-column visual grid
 */
final class MobileAssetGalleryDialog {
    private MobileAssetGalleryDialog() {}

    static void show(@NonNull Activity activity, @Nullable Runnable onApplied) {
        if (activity.isFinishing()) return;
        final boolean vi = MobileNotificationsLoader.isVietnamese(activity);
        final float d = activity.getResources().getDisplayMetrics().density;
        final boolean dark = KakashiPaletteEngine.isDarkTheme(activity);

        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(Math.round(14 * d), Math.round(8 * d), Math.round(14 * d), Math.round(6 * d));

        // 0. Live Aurora + Neon Rim + Equalizer Preview Card
        FrameLayout previewCard = new FrameLayout(activity);
        LinearLayout.LayoutParams prevLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.round(68 * d));
        prevLp.bottomMargin = Math.round(8 * d);
        KakashiMotion.clipRounded(previewCard, 16f);

        AuroraHeaderView previewAurora = new AuroraHeaderView(activity);
        previewCard.addView(previewAurora, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        View previewRim = new View(activity);
        AnimatedGradientBorderDrawable previewBorder = new AnimatedGradientBorderDrawable(
                16f * d, 1.8f * d, 0x00000000, 0, false);
        previewRim.setBackground(previewBorder);
        previewCard.addView(previewRim, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout previewRow = new LinearLayout(activity);
        previewRow.setOrientation(LinearLayout.HORIZONTAL);
        previewRow.setGravity(Gravity.CENTER_VERTICAL);
        previewRow.setPadding(Math.round(14 * d), 0, Math.round(14 * d), 0);

        ImageView previewMotif = new ImageView(activity);
        previewMotif.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams pmLp = new LinearLayout.LayoutParams(Math.round(28 * d), Math.round(28 * d));
        pmLp.rightMargin = Math.round(10 * d);
        previewRow.addView(previewMotif, pmLp);

        LinearLayout previewTextCol = new LinearLayout(activity);
        previewTextCol.setOrientation(LinearLayout.VERTICAL);
        TextView previewTitle = new TextView(activity);
        previewTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f);
        previewTitle.setTypeface(null, Typeface.BOLD);
        previewTitle.setSingleLine(true);
        previewTextCol.addView(previewTitle);

        TextView previewSubtitle = new TextView(activity);
        previewSubtitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        previewSubtitle.setTextColor(ContextCompat.getColor(activity, R.color.mobile_text_secondary));
        previewSubtitle.setSingleLine(true);
        previewTextCol.addView(previewSubtitle);

        previewRow.addView(previewTextCol, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        MiniEqualizerView previewEq = new MiniEqualizerView(activity);
        previewEq.setPlaying(true);
        previewRow.addView(previewEq, new LinearLayout.LayoutParams(Math.round(22 * d), Math.round(18 * d)));

        previewCard.addView(previewRow, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(previewCard, prevLp);

        // 1. Aurora Color Accent Pack picker
        root.addView(sectionHeader(activity, activity.getString(R.string.mobile_decor_accent_label), d));
        HorizontalScrollView accentScroll = new HorizontalScrollView(activity);
        accentScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout accentRow = new LinearLayout(activity);
        accentRow.setOrientation(LinearLayout.HORIZONTAL);
        accentRow.setPadding(0, Math.round(4 * d), 0, Math.round(6 * d));
        accentScroll.addView(accentRow);
        root.addView(accentScroll);

        // 2. Live Motion Level picker
        root.addView(sectionHeader(activity, activity.getString(R.string.mobile_decor_motion_label), d));
        HorizontalScrollView motionScroll = new HorizontalScrollView(activity);
        motionScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout motionRow = new LinearLayout(activity);
        motionRow.setOrientation(LinearLayout.HORIZONTAL);
        motionRow.setPadding(0, Math.round(4 * d), 0, Math.round(6 * d));
        motionScroll.addView(motionRow);
        root.addView(motionScroll);

        // 3. Header Motif picker
        root.addView(sectionHeader(activity, activity.getString(R.string.mobile_decor_motif_label), d));
        HorizontalScrollView motifScroll = new HorizontalScrollView(activity);
        motifScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout motifRow = new LinearLayout(activity);
        motifRow.setOrientation(LinearLayout.HORIZONTAL);
        motifRow.setPadding(0, Math.round(4 * d), 0, Math.round(6 * d));
        motifScroll.addView(motifRow);
        root.addView(motifScroll);

        Runnable[] refreshPickers = new Runnable[1];
        refreshPickers[0] = () -> {
            MobileDecorPrefs.AccentPack pack = MobileDecorPrefs.getAccentPack(activity);
            MobileDecorPrefs.MotionLevel motion = MobileDecorPrefs.getMotionLevel(activity);
            MobileDecorPrefs.HeaderMotif motif = MobileDecorPrefs.getHeaderMotif(activity);

            previewAurora.applyDecor(pack, motion);
            previewBorder.setPalette(pack, motion);
            previewBorder.start();
            previewEq.setPalette(pack, motion);
            previewEq.setPlaying(motion != MobileDecorPrefs.MotionLevel.OFF);
            previewTitle.setText("TubeTube · " + pack.displayName(vi));
            KakashiPaletteEngine.applyGradientText(previewTitle, pack, dark);
            previewSubtitle.setText(motion.displayName(vi) + " · " + motif.displayName(vi));
            if (motif.drawableResId != 0) {
                previewMotif.setImageResource(motif.drawableResId);
                previewMotif.setVisibility(View.VISIBLE);
            } else {
                previewMotif.setVisibility(View.GONE);
            }

            populateAccentRow(activity, accentRow, vi, dark, d, () -> {
                refreshPickers[0].run();
                if (onApplied != null) onApplied.run();
            });
            populateMotionRow(activity, motionRow, vi, dark, d, () -> {
                refreshPickers[0].run();
                if (onApplied != null) onApplied.run();
            });
            populateMotifRow(activity, motifRow, vi, dark, d, () -> {
                refreshPickers[0].run();
                if (onApplied != null) onApplied.run();
            });
        };
        refreshPickers[0].run();

        // 4. 100-Asset Showcase Grid
        root.addView(sectionHeader(activity,
                activity.getString(R.string.mobile_decor_gallery_label, MobileAssetCatalog.TOTAL_ASSET_COUNT), d));

        RecyclerView grid = new RecyclerView(activity);
        grid.setLayoutManager(new GridLayoutManager(activity, 4));
        grid.setHasFixedSize(true);
        MobileAssetCatalog.AssetEntry[] entries = MobileAssetCatalog.allEntries();
        grid.setAdapter(new AssetGridAdapter(entries, d, entry -> {
            for (MobileDecorPrefs.AccentPack pack : MobileDecorPrefs.AccentPack.values()) {
                if (entry.key.contains("_" + pack.id + "_")) {
                    MobileDecorPrefs.setAccentPack(activity, pack);
                    refreshPickers[0].run();
                    if (onApplied != null) onApplied.run();
                    Toast.makeText(activity, pack.displayName(vi), Toast.LENGTH_SHORT).show();
                    return;
                }
            }
            for (MobileDecorPrefs.HeaderMotif motif : MobileDecorPrefs.HeaderMotif.values()) {
                if (motif.drawableResId != 0 && motif.drawableResId == entry.drawableResId) {
                    MobileDecorPrefs.setHeaderMotif(activity, motif);
                    refreshPickers[0].run();
                    if (onApplied != null) onApplied.run();
                    Toast.makeText(activity, motif.displayName(vi), Toast.LENGTH_SHORT).show();
                    return;
                }
            }
            Toast.makeText(activity, entry.label + " · " + entry.group, Toast.LENGTH_SHORT).show();
        }));
        LinearLayout.LayoutParams gridLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.round(230 * d));
        gridLp.topMargin = Math.round(4 * d);
        root.addView(grid, gridLp);

        androidx.appcompat.app.AlertDialog dialog = OfflineDialogs.builder(activity)
                .setTitle(R.string.mobile_decor_title)
                .setView(root)
                .setPositiveButton(android.R.string.ok, null)
                .create();
        dialog.setOnDismissListener(d1 -> {
            previewAurora.setPaused(true);
            previewBorder.stop();
            previewEq.setPlaying(false);
        });
        dialog.show();
    }

    private static void populateAccentRow(Activity activity, LinearLayout row, boolean vi, boolean dark,
                                          float d, Runnable onPicked) {
        row.removeAllViews();
        MobileDecorPrefs.AccentPack current = MobileDecorPrefs.getAccentPack(activity);
        int textPrimary = ContextCompat.getColor(activity, R.color.mobile_text_primary);
        for (MobileDecorPrefs.AccentPack pack : MobileDecorPrefs.AccentPack.values()) {
            boolean selected = pack == current;
            LinearLayout chip = new LinearLayout(activity);
            chip.setOrientation(LinearLayout.HORIZONTAL);
            chip.setGravity(Gravity.CENTER_VERTICAL);
            chip.setBackground(selected
                    ? KakashiPaletteEngine.createSelectedPillDrawable(pack, d)
                    : KakashiPaletteEngine.createIdleChipDrawable(pack, dark, d));
            chip.setPadding(Math.round(10 * d), Math.round(7 * d), Math.round(12 * d), Math.round(7 * d));

            View swatch = new View(activity);
            swatch.setBackground(KakashiPaletteEngine.createGradientBarDrawable(pack));
            KakashiMotion.clipRounded(swatch, 7f);
            LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(Math.round(18 * d), Math.round(14 * d));
            sLp.rightMargin = Math.round(7 * d);
            chip.addView(swatch, sLp);

            TextView label = new TextView(activity);
            label.setText(pack.displayName(vi));
            label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            label.setTextColor(selected
                    ? KakashiPaletteEngine.bestOnGradientTextColor(pack.accentColor, pack.accentSecondary)
                    : textPrimary);
            label.setTypeface(null, selected ? Typeface.BOLD : Typeface.NORMAL);
            chip.addView(label);

            chip.setOnClickListener(v -> {
                KakashiMotion.hapticTick(v);
                KakashiMotion.popBounce(v);
                MobileDecorPrefs.setAccentPack(activity, pack);
                SparkBurstOverlay.burstFrom(v, pack);
                onPicked.run();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = Math.round(8 * d);
            row.addView(chip, lp);
        }
    }

    private static void populateMotionRow(Activity activity, LinearLayout row, boolean vi, boolean dark,
                                          float d, Runnable onPicked) {
        row.removeAllViews();
        MobileDecorPrefs.MotionLevel current = MobileDecorPrefs.getMotionLevel(activity);
        MobileDecorPrefs.AccentPack activePack = MobileDecorPrefs.getAccentPack(activity);
        int textPrimary = ContextCompat.getColor(activity, R.color.mobile_text_primary);
        int activeText = KakashiPaletteEngine.bestOnGradientTextColor(
                activePack.accentColor, activePack.accentSecondary);
        for (MobileDecorPrefs.MotionLevel level : MobileDecorPrefs.MotionLevel.values()) {
            boolean selected = level == current;
            TextView chip = new TextView(activity);
            chip.setText(level.displayName(vi));
            chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            chip.setTypeface(null, selected ? Typeface.BOLD : Typeface.NORMAL);
            chip.setTextColor(selected ? activeText : textPrimary);
            chip.setBackground(selected
                    ? KakashiPaletteEngine.createSelectedPillDrawable(activePack, d)
                    : KakashiPaletteEngine.createIdleChipDrawable(activePack, dark, d));
            chip.setPadding(Math.round(13 * d), Math.round(7 * d), Math.round(13 * d), Math.round(7 * d));
            chip.setOnClickListener(v -> {
                KakashiMotion.hapticTick(v);
                KakashiMotion.popBounce(v);
                MobileDecorPrefs.setMotionLevel(activity, level);
                if (level == MobileDecorPrefs.MotionLevel.VIBRANT) {
                    SparkBurstOverlay.burstFrom(v, activePack);
                }
                onPicked.run();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = Math.round(8 * d);
            row.addView(chip, lp);
        }
    }

    private static void populateMotifRow(Activity activity, LinearLayout row, boolean vi, boolean dark,
                                         float d, Runnable onPicked) {
        row.removeAllViews();
        MobileDecorPrefs.HeaderMotif current = MobileDecorPrefs.getHeaderMotif(activity);
        MobileDecorPrefs.AccentPack activePack = MobileDecorPrefs.getAccentPack(activity);
        int textPrimary = ContextCompat.getColor(activity, R.color.mobile_text_primary);
        int activeText = KakashiPaletteEngine.bestOnGradientTextColor(
                activePack.accentColor, activePack.accentSecondary);
        for (MobileDecorPrefs.HeaderMotif motif : MobileDecorPrefs.HeaderMotif.values()) {
            boolean selected = motif == current;
            LinearLayout chip = new LinearLayout(activity);
            chip.setOrientation(LinearLayout.HORIZONTAL);
            chip.setGravity(Gravity.CENTER_VERTICAL);
            chip.setBackground(selected
                    ? KakashiPaletteEngine.createSelectedPillDrawable(activePack, d)
                    : KakashiPaletteEngine.createIdleChipDrawable(activePack, dark, d));
            chip.setPadding(Math.round(9 * d), Math.round(6 * d), Math.round(11 * d), Math.round(6 * d));

            if (motif.drawableResId != 0) {
                ImageView iv = new ImageView(activity);
                iv.setImageResource(motif.drawableResId);
                LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(Math.round(18 * d), Math.round(18 * d));
                iLp.rightMargin = Math.round(6 * d);
                chip.addView(iv, iLp);
            }
            TextView label = new TextView(activity);
            label.setText(motif.displayName(vi));
            label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            label.setTextColor(selected ? activeText : textPrimary);
            label.setTypeface(null, selected ? Typeface.BOLD : Typeface.NORMAL);
            chip.addView(label);

            chip.setOnClickListener(v -> {
                KakashiMotion.hapticTick(v);
                KakashiMotion.popBounce(v);
                MobileDecorPrefs.setHeaderMotif(activity, motif);
                onPicked.run();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = Math.round(8 * d);
            row.addView(chip, lp);
        }
    }

    private static TextView sectionHeader(Context ctx, String text, float d) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        tv.setTypeface(null, Typeface.BOLD);
        tv.setTextColor(ContextCompat.getColor(ctx, R.color.mobile_text_secondary));
        tv.setPadding(Math.round(2 * d), Math.round(5 * d), 0, Math.round(2 * d));
        return tv;
    }

    private interface OnAssetTap {
        void onTap(MobileAssetCatalog.AssetEntry entry);
    }

    private static final class AssetGridAdapter extends RecyclerView.Adapter<AssetGridAdapter.Holder> {
        private final MobileAssetCatalog.AssetEntry[] mEntries;
        private final float mDensity;
        private final OnAssetTap mOnTap;

        AssetGridAdapter(MobileAssetCatalog.AssetEntry[] entries, float density, OnAssetTap onTap) {
            mEntries = entries;
            mDensity = density;
            mOnTap = onTap;
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            Context ctx = parent.getContext();
            LinearLayout cell = new LinearLayout(ctx);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(Gravity.CENTER);
            cell.setBackgroundResource(R.drawable.tt_asset_deco_card_surface);
            int pad = Math.round(6 * mDensity);
            cell.setPadding(pad, pad, pad, pad);
            RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, Math.round(74 * mDensity));
            int m = Math.round(3 * mDensity);
            lp.setMargins(m, m, m, m);
            cell.setLayoutParams(lp);

            ImageView icon = new ImageView(ctx);
            icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
            LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(
                    Math.round(36 * mDensity), Math.round(36 * mDensity));
            cell.addView(icon, iLp);

            TextView label = new TextView(ctx);
            label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f);
            label.setSingleLine(true);
            label.setGravity(Gravity.CENTER);
            label.setTextColor(ContextCompat.getColor(ctx, R.color.mobile_text_secondary));
            LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tLp.topMargin = Math.round(4 * mDensity);
            cell.addView(label, tLp);
            return new Holder(cell, icon, label);
        }

        @Override
        public void onBindViewHolder(@NonNull Holder h, int position) {
            MobileAssetCatalog.AssetEntry e = mEntries[position];
            h.icon.setImageResource(e.drawableResId);
            h.label.setText(e.label);
            h.itemView.setOnClickListener(v -> {
                KakashiMotion.popBounce(v);
                mOnTap.onTap(e);
            });
        }

        @Override
        public int getItemCount() {
            return mEntries.length;
        }

        static final class Holder extends RecyclerView.ViewHolder {
            final ImageView icon;
            final TextView label;

            Holder(View itemView, ImageView icon, TextView label) {
                super(itemView);
                this.icon = icon;
                this.label = label;
            }
        }
    }
}

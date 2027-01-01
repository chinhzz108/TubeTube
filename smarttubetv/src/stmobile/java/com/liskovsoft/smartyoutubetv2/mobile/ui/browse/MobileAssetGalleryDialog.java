package com.liskovsoft.smartyoutubetv2.mobile.ui.browse;

import android.app.Activity;
import android.content.Context;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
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
import com.liskovsoft.smartyoutubetv2.mobile.ui.prefs.MobileAssetCatalog;
import com.liskovsoft.smartyoutubetv2.mobile.ui.prefs.MobileDecorPrefs;
import com.liskovsoft.smartyoutubetv2.tv.R;

/**
 * Interactive Decoration & 100-Asset Pack studio opened from Settings:
 * - Pick any of the 6 vibrant Color Accent Packs (Chidori, Sharingan, Sakura, Konoha, Hokage, Kamui)
 * - Pick any of the 12 Kakashi / Ninja Header Motifs (or Off)
 * - Browse all 100 optimized vector/gradient assets live in a 4-column visual grid
 */
final class MobileAssetGalleryDialog {
    private MobileAssetGalleryDialog() {}

    static void show(@NonNull Activity activity, @Nullable Runnable onApplied) {
        if (activity.isFinishing()) return;
        final boolean vi = MobileNotificationsLoader.isVietnamese(activity);
        final float d = activity.getResources().getDisplayMetrics().density;

        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(Math.round(14 * d), Math.round(10 * d), Math.round(14 * d), Math.round(6 * d));

        // 1. Color Accent Pack picker
        TextView colorHeader = sectionHeader(activity,
                activity.getString(R.string.mobile_decor_accent_label), d);
        root.addView(colorHeader);

        HorizontalScrollView accentScroll = new HorizontalScrollView(activity);
        accentScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout accentRow = new LinearLayout(activity);
        accentRow.setOrientation(LinearLayout.HORIZONTAL);
        accentRow.setPadding(0, Math.round(4 * d), 0, Math.round(8 * d));
        accentScroll.addView(accentRow);
        root.addView(accentScroll);

        // 2. Header Motif picker
        TextView motifHeader = sectionHeader(activity,
                activity.getString(R.string.mobile_decor_motif_label), d);
        root.addView(motifHeader);

        HorizontalScrollView motifScroll = new HorizontalScrollView(activity);
        motifScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout motifRow = new LinearLayout(activity);
        motifRow.setOrientation(LinearLayout.HORIZONTAL);
        motifRow.setPadding(0, Math.round(4 * d), 0, Math.round(8 * d));
        motifScroll.addView(motifRow);
        root.addView(motifScroll);

        Runnable[] refreshPickers = new Runnable[1];
        refreshPickers[0] = () -> {
            populateAccentRow(activity, accentRow, vi, d, () -> {
                refreshPickers[0].run();
                if (onApplied != null) onApplied.run();
            });
            populateMotifRow(activity, motifRow, vi, d, () -> {
                refreshPickers[0].run();
                if (onApplied != null) onApplied.run();
            });
        };
        refreshPickers[0].run();

        // 3. 100-Asset Showcase Grid
        TextView gridHeader = sectionHeader(activity,
                activity.getString(R.string.mobile_decor_gallery_label, MobileAssetCatalog.TOTAL_ASSET_COUNT), d);
        root.addView(gridHeader);

        RecyclerView grid = new RecyclerView(activity);
        grid.setLayoutManager(new GridLayoutManager(activity, 4));
        grid.setHasFixedSize(true);
        MobileAssetCatalog.AssetEntry[] entries = MobileAssetCatalog.allEntries();
        grid.setAdapter(new AssetGridAdapter(entries, d, entry -> {
            // Tapping any Theme or Motif asset directly equips it!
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
                ViewGroup.LayoutParams.MATCH_PARENT, Math.round(280 * d));
        gridLp.topMargin = Math.round(4 * d);
        root.addView(grid, gridLp);

        OfflineDialogs.builder(activity)
                .setTitle(R.string.mobile_decor_title)
                .setView(root)
                .setPositiveButton(android.R.string.ok, null)
                .show();
    }

    private static void populateAccentRow(Activity activity, LinearLayout row, boolean vi, float d,
                                          Runnable onPicked) {
        row.removeAllViews();
        MobileDecorPrefs.AccentPack current = MobileDecorPrefs.getAccentPack(activity);
        int textPrimary = ContextCompat.getColor(activity, R.color.mobile_text_primary);
        for (MobileDecorPrefs.AccentPack pack : MobileDecorPrefs.AccentPack.values()) {
            boolean selected = pack == current;
            LinearLayout chip = new LinearLayout(activity);
            chip.setOrientation(LinearLayout.HORIZONTAL);
            chip.setGravity(Gravity.CENTER_VERTICAL);
            chip.setBackgroundResource(selected ? pack.pillResId : R.drawable.bg_sort_chip);
            chip.setPadding(Math.round(10 * d), Math.round(7 * d), Math.round(12 * d), Math.round(7 * d));

            View swatch = new View(activity);
            swatch.setBackgroundResource(pack.bannerResId);
            LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(Math.round(14 * d), Math.round(14 * d));
            sLp.rightMargin = Math.round(7 * d);
            chip.addView(swatch, sLp);

            TextView label = new TextView(activity);
            label.setText(pack.displayName(vi));
            label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            label.setTextColor(selected ? pack.accentColor : textPrimary);
            label.setTypeface(null, selected ? Typeface.BOLD : Typeface.NORMAL);
            chip.addView(label);

            chip.setOnClickListener(v -> {
                MobileDecorPrefs.setAccentPack(activity, pack);
                onPicked.run();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = Math.round(8 * d);
            row.addView(chip, lp);
        }
    }

    private static void populateMotifRow(Activity activity, LinearLayout row, boolean vi, float d,
                                         Runnable onPicked) {
        row.removeAllViews();
        MobileDecorPrefs.HeaderMotif current = MobileDecorPrefs.getHeaderMotif(activity);
        MobileDecorPrefs.AccentPack activePack = MobileDecorPrefs.getAccentPack(activity);
        int textPrimary = ContextCompat.getColor(activity, R.color.mobile_text_primary);
        for (MobileDecorPrefs.HeaderMotif motif : MobileDecorPrefs.HeaderMotif.values()) {
            boolean selected = motif == current;
            LinearLayout chip = new LinearLayout(activity);
            chip.setOrientation(LinearLayout.HORIZONTAL);
            chip.setGravity(Gravity.CENTER_VERTICAL);
            chip.setBackgroundResource(selected ? activePack.pillResId : R.drawable.bg_sort_chip);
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
            label.setTextColor(selected ? activePack.accentColor : textPrimary);
            label.setTypeface(null, selected ? Typeface.BOLD : Typeface.NORMAL);
            chip.addView(label);

            chip.setOnClickListener(v -> {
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
        tv.setPadding(Math.round(2 * d), Math.round(6 * d), 0, Math.round(2 * d));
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
            h.itemView.setOnClickListener(v -> mOnTap.onTap(e));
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

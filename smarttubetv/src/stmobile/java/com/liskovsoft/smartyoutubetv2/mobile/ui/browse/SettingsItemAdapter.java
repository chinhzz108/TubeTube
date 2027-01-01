package com.liskovsoft.smartyoutubetv2.mobile.ui.browse;

import android.content.res.ColorStateList;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.widget.ImageViewCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.liskovsoft.smartyoutubetv2.common.app.models.data.SettingsItem;
import com.liskovsoft.smartyoutubetv2.tv.R;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Vertical list of settings entries with optional live current-value subtitles. Keeps shared
 * {@code common/} {@link SettingsItem} untouched by tracking subtitles in an {@link IdentityHashMap}.
 */
class SettingsItemAdapter extends RecyclerView.Adapter<SettingsItemAdapter.ViewHolder> {
    private final List<SettingsItem> mItems = new ArrayList<>();
    private final Map<SettingsItem, String> mSubtitles = new IdentityHashMap<>();
    private final Map<SettingsItem, Integer> mBadges = new IdentityHashMap<>();

    SettingsItemAdapter(List<SettingsItem> items) {
        this(items, null, null);
    }

    SettingsItemAdapter(List<SettingsItem> items, @Nullable Map<SettingsItem, String> subtitles) {
        this(items, subtitles, null);
    }

    SettingsItemAdapter(List<SettingsItem> items,
                        @Nullable Map<SettingsItem, String> subtitles,
                        @Nullable Map<SettingsItem, Integer> badges) {
        replaceAll(items, subtitles, badges);
    }

    void replaceAll(@Nullable List<SettingsItem> items, @Nullable Map<SettingsItem, String> subtitles) {
        replaceAll(items, subtitles, null);
    }

    void replaceAll(@Nullable List<SettingsItem> items,
                    @Nullable Map<SettingsItem, String> subtitles,
                    @Nullable Map<SettingsItem, Integer> badges) {
        mItems.clear();
        mSubtitles.clear();
        mBadges.clear();
        if (items != null) {
            mItems.addAll(items);
        }
        if (subtitles != null) {
            mSubtitles.putAll(subtitles);
        }
        if (badges != null) {
            mBadges.putAll(badges);
        }
        notifyDataSetChanged();
    }

    @Override
    public int getItemCount() {
        return mItems.size();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.mobile_settings_item, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        SettingsItem item = mItems.get(position);
        holder.title.setText(item.title);
        String sub = mSubtitles.get(item);
        if (holder.subtitle != null) {
            if (!TextUtils.isEmpty(sub)) {
                holder.subtitle.setText(sub);
                holder.subtitle.setVisibility(View.VISIBLE);
            } else {
                holder.subtitle.setVisibility(View.GONE);
            }
        }
        Integer badgeRes = mBadges.get(item);
        boolean hasBadge = holder.iconBadge != null && badgeRes != null && badgeRes > 0;
        if (item.imageResId > 0) {
            if (holder.iconBadge != null) {
                holder.iconBadge.setVisibility(View.VISIBLE);
                if (hasBadge) {
                    holder.iconBadge.setBackgroundResource(badgeRes);
                } else {
                    holder.iconBadge.setBackgroundResource(R.drawable.tt_asset_badge_advanced);
                }
            }
            if (item.imageResId == R.drawable.ic_brand_logo
                    || item.imageResId == R.drawable.tt_asset_motif_sparkle_burst) {
                ImageViewCompat.setImageTintList(holder.icon, null);
            } else if (holder.iconBadge != null) {
                ImageViewCompat.setImageTintList(holder.icon, ColorStateList.valueOf(0xFFFFFFFF));
            } else {
                ImageViewCompat.setImageTintList(holder.icon, ColorStateList.valueOf(
                        ContextCompat.getColor(holder.icon.getContext(), R.color.mobile_text_primary)));
            }
            holder.icon.setImageResource(item.imageResId);
            holder.icon.setVisibility(View.VISIBLE);
        } else {
            if (holder.iconBadge != null) {
                holder.iconBadge.setVisibility(View.GONE);
            }
            holder.icon.setVisibility(View.GONE);
        }
        holder.itemView.setOnClickListener(v -> {
            if (item.onClick != null) {
                item.onClick.run();
            }
        });
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        final View iconBadge;
        final ImageView icon;
        final TextView title;
        final TextView subtitle;

        ViewHolder(View itemView) {
            super(itemView);
            iconBadge = itemView.findViewById(R.id.settings_icon_badge);
            icon = itemView.findViewById(R.id.settings_icon);
            title = itemView.findViewById(R.id.settings_title);
            subtitle = itemView.findViewById(R.id.settings_subtitle);
        }
    }
}

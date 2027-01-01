package com.liskovsoft.smartyoutubetv2.mobile.notifications;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.DecodeFormat;
import com.bumptech.glide.request.RequestOptions;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.ChannelPresenter;
import com.liskovsoft.smartyoutubetv2.mobile.ui.base.KakashiMotion;
import com.liskovsoft.smartyoutubetv2.mobile.ui.browse.VideoCardAdapter;
import com.liskovsoft.smartyoutubetv2.tv.R;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Authentic YouTube Bell Notification Inbox list adapter.
 *
 * Each row shows:
 * <ul>
 *   <li>Unread Kakashi Chidori cyan dot ({@code #38BDF8}) on unread items</li>
 *   <li>Circular 44dp channel / commenter avatar with corner type badge (💬 reply/comment, 🔴 live, 🔔 upload)</li>
 *   <li>Notification message (bold when unread) + relative timestamp + category label</li>
 *   <li>Rounded 88×50dp 16:9 video preview thumbnail on the right</li>
 * </ul>
 */
public final class MobileNotificationsAdapter extends RecyclerView.Adapter<MobileNotificationsAdapter.Holder> {
    public interface OnNotificationAction {
        void onAction(@NonNull MobileNotificationsParser.BellItem item, int adapterPosition);
    }

    private final List<MobileNotificationsParser.BellItem> mAllItems = new ArrayList<>();
    private final List<MobileNotificationsParser.BellItem> mVisibleItems = new ArrayList<>();
    private final Set<String> mSeenIds = new HashSet<>();
    private int mFilterMode = MobileNotificationsParser.FILTER_ALL;
    private final OnNotificationAction mClick;
    private final OnNotificationAction mLongClick;
    private RequestOptions mAvatarOpts;
    private RequestOptions mThumbOpts;

    public MobileNotificationsAdapter(@NonNull OnNotificationAction click,
                                      @NonNull OnNotificationAction longClick) {
        mClick = click;
        mLongClick = longClick;
    }

    private static boolean isContextAlive(Context context) {
        Context c = context;
        while (c instanceof ContextWrapper) {
            if (c instanceof Activity) {
                Activity a = (Activity) c;
                if (a.isFinishing()) return false;
                return Build.VERSION.SDK_INT < Build.VERSION_CODES.JELLY_BEAN_MR1 || !a.isDestroyed();
            }
            c = ((ContextWrapper) c).getBaseContext();
        }
        return c != null;
    }

    public void setItems(List<MobileNotificationsParser.BellItem> items, boolean append) {
        if (!append) {
            mAllItems.clear();
            mSeenIds.clear();
        }
        if (items != null) {
            for (MobileNotificationsParser.BellItem item : items) {
                if (item == null || mAllItems.size() >= MobileNotificationsParser.MAX_NOTIFICATIONS) {
                    break;
                }
                if (mSeenIds.add(item.id)) {
                    mAllItems.add(item);
                }
            }
        }
        applyFilter();
    }

    public void setFilterMode(int filterMode) {
        if (mFilterMode == filterMode) return;
        mFilterMode = filterMode;
        applyFilter();
    }

    public int getFilterMode() {
        return mFilterMode;
    }

    public void markItemRead(@NonNull String id) {
        boolean changed = false;
        for (int i = 0; i < mAllItems.size(); i++) {
            MobileNotificationsParser.BellItem cur = mAllItems.get(i);
            if (cur.id.equals(id) && cur.isUnread()) {
                mAllItems.set(i, cur.withRead());
                changed = true;
                break;
            }
        }
        if (changed) {
            applyFilter();
        }
    }

    public void removeItem(@NonNull String id) {
        boolean removed = false;
        for (int i = 0; i < mAllItems.size(); i++) {
            if (mAllItems.get(i).id.equals(id)) {
                mAllItems.remove(i);
                mSeenIds.remove(id);
                removed = true;
                break;
            }
        }
        if (removed) {
            applyFilter();
        }
    }

    public void clear() {
        mAllItems.clear();
        mVisibleItems.clear();
        mSeenIds.clear();
        notifyDataSetChanged();
    }

    public int getTotalItemCount() {
        return mAllItems.size();
    }

    @Override
    public int getItemCount() {
        return mVisibleItems.size();
    }

    private void applyFilter() {
        mVisibleItems.clear();
        mVisibleItems.addAll(MobileNotificationsParser.filter(mAllItems, mFilterMode));
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        Context ctx = parent.getContext();
        float d = ctx.getResources().getDisplayMetrics().density;
        if (mAvatarOpts == null) {
            int av = Math.round(44 * d);
            int tw = Math.round(92 * d);
            int th = Math.round(52 * d);
            mAvatarOpts = new RequestOptions().circleCrop().override(av, av).dontAnimate();
            mThumbOpts = new RequestOptions()
                    .format(DecodeFormat.PREFER_RGB_565)
                    .override(tw, th)
                    .centerCrop()
                    .dontAnimate();
        }

        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.TOP);
        row.setLayoutParams(new RecyclerView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        row.setPadding(Math.round(8 * d), Math.round(12 * d), Math.round(14 * d), Math.round(12 * d));
        TypedValue ripple = new TypedValue();
        if (ctx.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, ripple, true)) {
            row.setBackgroundResource(ripple.resourceId);
        }

        // Unread indicator dot (6dp)
        View unreadDot = new View(ctx);
        LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(Math.round(6 * d), Math.round(6 * d));
        dotLp.topMargin = Math.round(19 * d);
        dotLp.rightMargin = Math.round(6 * d);
        unreadDot.setLayoutParams(dotLp);
        GradientDrawable dotBg = new GradientDrawable();
        dotBg.setShape(GradientDrawable.OVAL);
        dotBg.setColor(0xFF38BDF8);
        unreadDot.setBackground(dotBg);
        row.addView(unreadDot);

        // Avatar + corner type badge
        FrameLayout avatarWrap = new FrameLayout(ctx);
        int avPx = Math.round(44 * d);
        LinearLayout.LayoutParams avWrapLp = new LinearLayout.LayoutParams(avPx, avPx);
        avWrapLp.rightMargin = Math.round(12 * d);
        avatarWrap.setLayoutParams(avWrapLp);

        ImageView avatar = new ImageView(ctx);
        avatar.setLayoutParams(new FrameLayout.LayoutParams(avPx, avPx));
        avatar.setScaleType(ImageView.ScaleType.CENTER_CROP);
        avatar.setBackgroundResource(R.drawable.avatar_circle_bg);
        avatarWrap.addView(avatar);

        ImageView badge = new ImageView(ctx);
        int bSize = Math.round(20 * d);
        FrameLayout.LayoutParams bLp = new FrameLayout.LayoutParams(bSize, bSize);
        bLp.gravity = Gravity.BOTTOM | Gravity.END;
        badge.setLayoutParams(bLp);
        badge.setScaleType(ImageView.ScaleType.FIT_CENTER);
        avatarWrap.addView(badge);
        row.addView(avatarWrap);

        // Center text column: message + meta row (tag + time)
        LinearLayout textCol = new LinearLayout(ctx);
        textCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        colLp.rightMargin = Math.round(10 * d);
        textCol.setLayoutParams(colLp);

        TextView message = new TextView(ctx);
        message.setTextColor(ContextCompat.getColor(ctx, R.color.mobile_text_primary));
        message.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        message.setMaxLines(3);
        message.setEllipsize(TextUtils.TruncateAt.END);
        message.setLineSpacing(Math.round(2 * d), 1f);
        textCol.addView(message);

        TextView meta = new TextView(ctx);
        meta.setTextColor(ContextCompat.getColor(ctx, R.color.mobile_text_secondary));
        meta.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        meta.setSingleLine(true);
        meta.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams metaLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        metaLp.topMargin = Math.round(4 * d);
        meta.setLayoutParams(metaLp);
        textCol.addView(meta);
        row.addView(textCol);

        // Right-hand 16:9 video preview thumbnail
        ImageView thumb = new ImageView(ctx);
        LinearLayout.LayoutParams thLp = new LinearLayout.LayoutParams(Math.round(92 * d), Math.round(52 * d));
        thumb.setLayoutParams(thLp);
        thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
        thumb.setBackgroundColor(0xFF1E293B);
        KakashiMotion.clipRounded(thumb, 8f);
        row.addView(thumb);

        return new Holder(row, unreadDot, avatar, badge, message, meta, thumb);
    }

    @Override
    public void onBindViewHolder(@NonNull Holder h, int position) {
        MobileNotificationsParser.BellItem item = mVisibleItems.get(position);
        Context ctx = h.itemView.getContext();
        boolean alive = isContextAlive(ctx);

        h.unreadDot.setVisibility(item.isUnread() ? View.VISIBLE : View.INVISIBLE);
        h.message.setText(item.message);
        h.message.setTypeface(null, item.isUnread() ? Typeface.BOLD : Typeface.NORMAL);

        String tag;
        if (item.isCommentOrReply()) {
            h.badge.setImageResource(item.isHeartOrMention()
                    ? R.drawable.tt_asset_notif_heart : R.drawable.tt_asset_notif_reply);
            tag = ctx.getString(R.string.mobile_notif_type_comment);
        } else if (item.isLive()) {
            h.badge.setImageResource(R.drawable.tt_asset_notif_live);
            tag = ctx.getString(R.string.mobile_notif_type_live);
        } else {
            h.badge.setImageResource(R.drawable.tt_asset_notif_upload);
            tag = ctx.getString(R.string.mobile_notif_type_upload);
        }

        if (!TextUtils.isEmpty(item.sentTime)) {
            h.meta.setText(tag + " · " + item.sentTime);
        } else {
            h.meta.setText(tag);
        }

        if (alive && !TextUtils.isEmpty(item.avatarUrl)) {
            Glide.with(ctx).load(item.avatarUrl).apply(mAvatarOpts)
                    .placeholder(R.drawable.ic_nav_notifications).into(h.avatar);
        } else {
            if (alive) Glide.with(ctx).clear(h.avatar);
            h.avatar.setImageResource(R.drawable.ic_nav_notifications);
            h.avatar.setPadding(16, 16, 16, 16);
        }
        if (!TextUtils.isEmpty(item.avatarUrl)) {
            h.avatar.setPadding(0, 0, 0, 0);
        }

        String thumbUrl = item.videoThumbUrl;
        if (TextUtils.isEmpty(thumbUrl) && !TextUtils.isEmpty(item.videoId)) {
            thumbUrl = "https://i.ytimg.com/vi/" + item.videoId + "/mqdefault.jpg";
        }
        if (alive && !TextUtils.isEmpty(thumbUrl)) {
            h.thumb.setVisibility(View.VISIBLE);
            Glide.with(ctx).load(thumbUrl).apply(mThumbOpts).into(h.thumb);
        } else {
            if (alive) Glide.with(ctx).clear(h.thumb);
            h.thumb.setVisibility(View.GONE);
        }

        h.avatar.setOnClickListener(v -> {
            int pos = h.getAdapterPosition();
            if (pos < 0 || pos >= mVisibleItems.size()) return;
            MobileNotificationsParser.BellItem target = mVisibleItems.get(pos);
            KakashiMotion.hapticTick(v);
            if (!TextUtils.isEmpty(target.channelId)) {
                ChannelPresenter cp = ChannelPresenter.instance(ctx);
                cp.setChannel(null);
                cp.openChannel(target.channelId);
            } else if (!TextUtils.isEmpty(target.videoId)) {
                Video stub = new Video();
                stub.videoId = target.videoId;
                VideoCardAdapter.openChannelFromCard(ctx, stub, null);
            } else {
                mClick.onAction(target, pos);
            }
        });
        h.itemView.setOnClickListener(v -> {
            int pos = h.getAdapterPosition();
            if (pos >= 0 && pos < mVisibleItems.size()) {
                mClick.onAction(mVisibleItems.get(pos), pos);
            }
        });
        h.itemView.setOnLongClickListener(v -> {
            int pos = h.getAdapterPosition();
            if (pos >= 0 && pos < mVisibleItems.size()) {
                mLongClick.onAction(mVisibleItems.get(pos), pos);
                return true;
            }
            return false;
        });
    }

    @Override
    public void onViewRecycled(@NonNull Holder holder) {
        super.onViewRecycled(holder);
        Context ctx = holder.itemView.getContext();
        if (isContextAlive(ctx)) {
            Glide.with(ctx).clear(holder.avatar);
            Glide.with(ctx).clear(holder.thumb);
        }
    }

    static final class Holder extends RecyclerView.ViewHolder {
        final View unreadDot;
        final ImageView avatar;
        final ImageView badge;
        final TextView message;
        final TextView meta;
        final ImageView thumb;

        Holder(View root, View unreadDot, ImageView avatar, ImageView badge,
               TextView message, TextView meta, ImageView thumb) {
            super(root);
            this.unreadDot = unreadDot;
            this.avatar = avatar;
            this.badge = badge;
            this.message = message;
            this.meta = meta;
            this.thumb = thumb;
        }
    }
}

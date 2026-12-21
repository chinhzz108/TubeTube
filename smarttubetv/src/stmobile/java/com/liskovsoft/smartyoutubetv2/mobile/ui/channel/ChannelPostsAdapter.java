package com.liskovsoft.smartyoutubetv2.mobile.ui.channel;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.Typeface;
import android.os.Build;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.DecodeFormat;
import com.bumptech.glide.request.RequestOptions;
import com.liskovsoft.smartyoutubetv2.mobile.ui.base.KakashiMotion;
import com.liskovsoft.smartyoutubetv2.tv.R;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Renders YouTube Channel Community Posts (text, images, polls, likes & comment counts). */
final class ChannelPostsAdapter extends RecyclerView.Adapter<ChannelPostsAdapter.Holder> {
    static final int MAX_POSTS = 200;

    private final List<ChannelCommunityParser.CommunityPost> mItems = new ArrayList<>();
    private final Set<String> mSeenIds = new HashSet<>();
    private RequestOptions mAvatarOpts;
    private RequestOptions mImageOpts;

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

    void setPosts(List<ChannelCommunityParser.CommunityPost> posts, boolean append) {
        if (!append) {
            mItems.clear();
            mSeenIds.clear();
        }
        if (posts != null) {
            for (ChannelCommunityParser.CommunityPost p : posts) {
                if (p == null || mItems.size() >= MAX_POSTS) break;
                if (!TextUtils.isEmpty(p.postId) && !mSeenIds.add(p.postId)) {
                    continue;
                }
                mItems.add(p);
            }
        }
        notifyDataSetChanged();
    }

    void clear() {
        mItems.clear();
        mSeenIds.clear();
        notifyDataSetChanged();
    }

    @Override
    public int getItemCount() {
        return mItems.size();
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        Context ctx = parent.getContext();
        float d = ctx.getResources().getDisplayMetrics().density;
        if (mAvatarOpts == null) {
            int av = Math.round(36 * d);
            int screenW = ctx.getResources().getDisplayMetrics().widthPixels;
            int maxImgW = Math.max(320, Math.min(screenW, Math.round(640 * d)));
            int maxImgH = Math.max(240, Math.round(280 * d));
            mAvatarOpts = new RequestOptions().circleCrop().override(av, av).dontAnimate();
            mImageOpts = new RequestOptions()
                    .format(DecodeFormat.PREFER_RGB_565)
                    .override(maxImgW, maxImgH)
                    .centerInside()
                    .dontAnimate();
        }

        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        RecyclerView.LayoutParams cardLp = new RecyclerView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cardLp.setMargins(Math.round(12 * d), Math.round(6 * d), Math.round(12 * d), Math.round(6 * d));
        card.setLayoutParams(cardLp);
        card.setBackgroundResource(R.drawable.bg_mobile_panel_pill);
        card.setPadding(Math.round(14 * d), Math.round(12 * d), Math.round(14 * d), Math.round(12 * d));

        // Header: avatar + author + date
        LinearLayout header = new LinearLayout(ctx);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        ImageView avatar = new ImageView(ctx);
        avatar.setLayoutParams(new LinearLayout.LayoutParams(Math.round(34 * d), Math.round(34 * d)));
        header.addView(avatar);

        LinearLayout metaCol = new LinearLayout(ctx);
        metaCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams metaLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        metaLp.leftMargin = Math.round(10 * d);
        metaCol.setLayoutParams(metaLp);

        TextView author = new TextView(ctx);
        author.setTextColor(ContextCompat.getColor(ctx, R.color.mobile_text_primary));
        author.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        author.setTypeface(null, Typeface.BOLD);
        metaCol.addView(author);

        TextView time = new TextView(ctx);
        time.setTextColor(ContextCompat.getColor(ctx, R.color.mobile_text_secondary));
        time.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        metaCol.addView(time);

        header.addView(metaCol);
        card.addView(header);

        // Post body text
        TextView body = new TextView(ctx);
        body.setTextColor(ContextCompat.getColor(ctx, R.color.mobile_text_primary));
        body.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        body.setLineSpacing(Math.round(3 * d), 1f);
        LinearLayout.LayoutParams bodyLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bodyLp.topMargin = Math.round(10 * d);
        body.setLayoutParams(bodyLp);
        card.addView(body);

        // Optional poll choices block
        TextView poll = new TextView(ctx);
        poll.setTextColor(0xFF38BDF8);
        poll.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        poll.setLineSpacing(Math.round(4 * d), 1f);
        poll.setPadding(Math.round(12 * d), Math.round(10 * d), Math.round(12 * d), Math.round(10 * d));
        poll.setBackgroundColor(0x1A38BDF8);
        LinearLayout.LayoutParams pollLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pollLp.topMargin = Math.round(8 * d);
        poll.setLayoutParams(pollLp);
        card.addView(poll);

        // Optional attachment image
        ImageView image = new ImageView(ctx);
        image.setScaleType(ImageView.ScaleType.CENTER_CROP);
        image.setAdjustViewBounds(true);
        LinearLayout.LayoutParams imgLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        imgLp.topMargin = Math.round(10 * d);
        image.setLayoutParams(imgLp);
        image.setMaxHeight(Math.round(280 * d));
        KakashiMotion.clipRounded(image, 12f);
        card.addView(image);

        // Footer: likes · comments
        TextView footer = new TextView(ctx);
        footer.setTextColor(ContextCompat.getColor(ctx, R.color.mobile_text_secondary));
        footer.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        LinearLayout.LayoutParams fLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        fLp.topMargin = Math.round(10 * d);
        footer.setLayoutParams(fLp);
        card.addView(footer);

        return new Holder(card, avatar, author, time, body, poll, image, footer);
    }

    @Override
    public void onBindViewHolder(@NonNull Holder h, int position) {
        ChannelCommunityParser.CommunityPost post = mItems.get(position);
        h.author.setText(post.author);
        h.time.setText(post.publishedTime);

        if (!TextUtils.isEmpty(post.content)) {
            h.body.setText(post.content);
            h.body.setVisibility(View.VISIBLE);
        } else {
            h.body.setVisibility(View.GONE);
        }

        if (!TextUtils.isEmpty(post.pollText)) {
            h.poll.setText(post.pollText);
            h.poll.setVisibility(View.VISIBLE);
        } else {
            h.poll.setVisibility(View.GONE);
        }

        Context ctx = h.itemView.getContext();
        boolean alive = isContextAlive(ctx);
        if (!TextUtils.isEmpty(post.avatarUrl) && alive) {
            Glide.with(ctx).load(post.avatarUrl).apply(mAvatarOpts).into(h.avatar);
            h.avatar.setVisibility(View.VISIBLE);
        } else {
            if (alive) Glide.with(ctx).clear(h.avatar);
            else h.avatar.setImageDrawable(null);
            h.avatar.setVisibility(View.GONE);
        }

        if (!TextUtils.isEmpty(post.imageUrl) && alive) {
            Glide.with(ctx).load(post.imageUrl).apply(mImageOpts).into(h.image);
            h.image.setVisibility(View.VISIBLE);
        } else {
            if (alive) Glide.with(ctx).clear(h.image);
            else h.image.setImageDrawable(null);
            h.image.setVisibility(View.GONE);
        }

        StringBuilder fb = new StringBuilder();
        if (!TextUtils.isEmpty(post.likeCount)) {
            fb.append("👍 ").append(post.likeCount);
        }
        if (!TextUtils.isEmpty(post.commentCount)) {
            if (fb.length() > 0) fb.append("   ·   ");
            fb.append("💬 ").append(post.commentCount);
        }
        h.footer.setText(fb.toString());
        h.footer.setVisibility(fb.length() > 0 ? View.VISIBLE : View.GONE);
    }

    @Override
    public void onViewRecycled(@NonNull Holder h) {
        super.onViewRecycled(h);
        Context ctx = h.itemView.getContext();
        if (isContextAlive(ctx)) {
            Glide.with(ctx).clear(h.avatar);
            Glide.with(ctx).clear(h.image);
        } else {
            h.avatar.setImageDrawable(null);
            h.image.setImageDrawable(null);
        }
    }

    static final class Holder extends RecyclerView.ViewHolder {
        final ImageView avatar;
        final TextView author;
        final TextView time;
        final TextView body;
        final TextView poll;
        final ImageView image;
        final TextView footer;

        Holder(View root, ImageView avatar, TextView author, TextView time,
               TextView body, TextView poll, ImageView image, TextView footer) {
            super(root);
            this.avatar = avatar;
            this.author = author;
            this.time = time;
            this.body = body;
            this.poll = poll;
            this.image = image;
            this.footer = footer;
        }
    }
}

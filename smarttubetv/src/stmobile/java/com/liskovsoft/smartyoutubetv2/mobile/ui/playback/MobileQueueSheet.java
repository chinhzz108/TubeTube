package com.liskovsoft.smartyoutubetv2.mobile.ui.playback;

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
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.DecodeFormat;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Playlist;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.PlaybackPresenter;
import com.liskovsoft.smartyoutubetv2.mobile.offline.OfflineDialogs;
import com.liskovsoft.smartyoutubetv2.mobile.ui.dialogs.MobilePlaylistManager;
import com.liskovsoft.smartyoutubetv2.tv.R;

import java.util.ArrayList;
import java.util.List;

/**
 * Interactive Up Next Queue manager: drag up/down to reorder live in {@link Playlist}, swipe
 * left/right to remove, tap to play immediately, clear upcoming queue, or save the entire queue
 * as a new YouTube playlist.
 */
public final class MobileQueueSheet {
    private MobileQueueSheet() {}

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

    public static void show(@NonNull Context context) {
        if (!isContextAlive(context)) {
            return;
        }
        final Playlist playlist = Playlist.instance();
        final List<Video> items = new ArrayList<>(playlist.getAll());
        final float d = context.getResources().getDisplayMetrics().density;

        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(Math.round(14 * d), Math.round(8 * d), Math.round(14 * d), Math.round(6 * d));

        TextView hint = new TextView(context);
        hint.setText(items.isEmpty() ? R.string.mobile_queue_empty : R.string.mobile_queue_drag_hint);
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        hint.setTextColor(0xFF94A3B8);
        hint.setPadding(Math.round(4 * d), 0, Math.round(4 * d), Math.round(8 * d));
        root.addView(hint);

        RecyclerView rv = new RecyclerView(context);
        rv.setLayoutManager(new LinearLayoutManager(context));
        LinearLayout.LayoutParams rvLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                items.isEmpty() ? Math.round(64 * d) : Math.round(360 * d));
        rv.setLayoutParams(rvLp);
        root.addView(rv);

        final AlertDialog[] dialogRef = new AlertDialog[1];
        QueueAdapter adapter = new QueueAdapter(items, playlist.getCurrent(), video -> {
            if (dialogRef[0] != null) dialogRef[0].dismiss();
            video.fromQueue = true;
            PlaybackPresenter.instance(context).openVideo(video);
        });
        rv.setAdapter(adapter);

        ItemTouchHelper touchHelper = new ItemTouchHelper(new ItemTouchHelper.SimpleCallback(
                ItemTouchHelper.UP | ItemTouchHelper.DOWN,
                ItemTouchHelper.LEFT | ItemTouchHelper.RIGHT) {
            @Override
            public boolean onMove(@NonNull RecyclerView recyclerView,
                                  @NonNull RecyclerView.ViewHolder viewHolder,
                                  @NonNull RecyclerView.ViewHolder target) {
                int from = viewHolder.getAdapterPosition();
                int to = target.getAdapterPosition();
                if (from < 0 || to < 0) return false;
                if (playlist.move(from, to)) {
                    Video moved = items.remove(from);
                    items.add(to, moved);
                    adapter.notifyItemMoved(from, to);
                    return true;
                }
                return false;
            }

            @Override
            public void onSwiped(@NonNull RecyclerView.ViewHolder viewHolder, int direction) {
                int pos = viewHolder.getAdapterPosition();
                if (pos < 0 || pos >= items.size()) return;
                Video removed = items.remove(pos);
                playlist.remove(removed);
                adapter.notifyItemRemoved(pos);
                if (items.isEmpty()) {
                    hint.setText(R.string.mobile_queue_empty);
                }
            }
        });
        touchHelper.attachToRecyclerView(rv);

        AlertDialog dialog = OfflineDialogs.builder(context)
                .setTitle(context.getString(R.string.mobile_queue_title, items.size()))
                .setView(root)
                .setPositiveButton(R.string.mobile_queue_save_playlist, (d1, w1) -> {
                    MobilePlaylistManager.promptSaveQueueAsPlaylist(context, new ArrayList<>(playlist.getAll()));
                })
                .setNeutralButton(R.string.mobile_queue_clear, (d1, w1) -> {
                    playlist.removeAllAfterCurrent();
                    Toast.makeText(context, R.string.mobile_queue_clear, Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .create();
        dialogRef[0] = dialog;
        dialog.show();
    }

    private static final class QueueAdapter extends RecyclerView.Adapter<QueueAdapter.Holder> {
        interface OnPick { void onPick(Video video); }

        private final List<Video> mItems;
        private final Video mCurrent;
        private final OnPick mPick;

        QueueAdapter(List<Video> items, Video current, OnPick pick) {
            mItems = items;
            mCurrent = current;
            mPick = pick;
        }

        @Override public int getItemCount() { return mItems.size(); }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            Context ctx = parent.getContext();
            float d = ctx.getResources().getDisplayMetrics().density;

            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setLayoutParams(new RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            row.setPadding(Math.round(6 * d), Math.round(7 * d), Math.round(6 * d), Math.round(7 * d));

            TextView handle = new TextView(ctx);
            handle.setText("≡");
            handle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
            handle.setTextColor(androidx.core.content.ContextCompat.getColor(ctx, R.color.mobile_text_secondary));
            handle.setPadding(Math.round(4 * d), 0, Math.round(10 * d), 0);
            row.addView(handle);

            ImageView thumb = new ImageView(ctx);
            thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
            thumb.setBackgroundColor(androidx.core.content.ContextCompat.getColor(ctx, R.color.mobile_thumbnail_placeholder));
            LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(Math.round(80 * d), Math.round(45 * d));
            tLp.rightMargin = Math.round(10 * d);
            thumb.setLayoutParams(tLp);
            row.addView(thumb);

            LinearLayout textCol = new LinearLayout(ctx);
            textCol.setOrientation(LinearLayout.VERTICAL);
            textCol.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            TextView title = new TextView(ctx);
            title.setMaxLines(2);
            title.setEllipsize(TextUtils.TruncateAt.END);
            title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            textCol.addView(title);

            TextView author = new TextView(ctx);
            author.setMaxLines(1);
            author.setEllipsize(TextUtils.TruncateAt.END);
            author.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            author.setTextColor(androidx.core.content.ContextCompat.getColor(ctx, R.color.mobile_text_secondary));
            textCol.addView(author);

            row.addView(textCol);
            return new Holder(row, thumb, title, author);
        }

        @Override
        public void onBindViewHolder(@NonNull Holder h, int position) {
            Video v = mItems.get(position);
            boolean active = mCurrent != null && mCurrent.equals(v);
            android.content.Context ctx = h.title.getContext();
            int accent = androidx.core.content.ContextCompat.getColor(ctx, R.color.brand_accent);
            int primary = androidx.core.content.ContextCompat.getColor(ctx, R.color.mobile_text_primary);
            h.title.setText(v.getTitle() != null ? v.getTitle() : "");
            h.title.setTypeface(null, active ? Typeface.BOLD : Typeface.NORMAL);
            h.title.setTextColor(active ? accent : primary);
            h.author.setText(v.getAuthor() != null ? v.getAuthor() : "");
            h.itemView.setBackgroundColor(active ? 0x2238BDF8 : 0x00000000);
            if (!TextUtils.isEmpty(v.getCardImageUrl()) && isContextAlive(h.thumb.getContext())) {
                Glide.with(h.thumb.getContext())
                        .load(v.getCardImageUrl())
                        .format(DecodeFormat.PREFER_RGB_565)
                        .centerCrop()
                        .dontAnimate()
                        .into(h.thumb);
            } else {
                h.thumb.setImageDrawable(null);
            }
            h.itemView.setOnClickListener(view -> mPick.onPick(v));
        }

        @Override
        public void onViewRecycled(@NonNull Holder h) {
            super.onViewRecycled(h);
            if (isContextAlive(h.thumb.getContext())) {
                Glide.with(h.thumb.getContext()).clear(h.thumb);
            } else {
                h.thumb.setImageDrawable(null);
            }
        }

        static final class Holder extends RecyclerView.ViewHolder {
            final ImageView thumb;
            final TextView title;
            final TextView author;

            Holder(View root, ImageView thumb, TextView title, TextView author) {
                super(root);
                this.thumb = thumb;
                this.title = title;
                this.author = author;
            }
        }
    }
}

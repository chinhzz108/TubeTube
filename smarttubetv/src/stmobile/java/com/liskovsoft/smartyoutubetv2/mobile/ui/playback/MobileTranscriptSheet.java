package com.liskovsoft.smartyoutubetv2.mobile.ui.playback;

import android.content.Context;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.liskovsoft.mediaserviceinterfaces.MediaItemService;
import com.liskovsoft.mediaserviceinterfaces.data.MediaItemFormatInfo;
import com.liskovsoft.mediaserviceinterfaces.data.MediaSubtitle;
import com.liskovsoft.sharedutils.okhttp.OkHttpManager;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.PlaybackPresenter;
import com.liskovsoft.smartyoutubetv2.common.app.views.PlaybackView;
import com.liskovsoft.smartyoutubetv2.mobile.offline.OfflineDialogs;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.liskovsoft.youtubeapi.service.YouTubeServiceManager;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * Interactive searchable transcript dialog: loads the current video's YouTube caption tracks,
 * highlights the line being spoken right now, filters instantaneously by keyword, lets users
 * switch caption languages, and 1-tap jumps ExoPlayer directly to any line's timestamp.
 */
public final class MobileTranscriptSheet {
    private static final ExecutorService sIo = Executors.newSingleThreadExecutor();
    private static final Handler sMain = new Handler(Looper.getMainLooper());

    public interface OnSeek {
        void onSeek(long positionMs);
    }

    private MobileTranscriptSheet() {}

    public static void show(Context context, @Nullable Video video, long currentPosMs, OnSeek onSeek) {
        if (context == null || video == null || TextUtils.isEmpty(video.videoId)) {
            return;
        }
        final float d = context.getResources().getDisplayMetrics().density;

        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(Math.round(14 * d), Math.round(10 * d), Math.round(14 * d), Math.round(8 * d));

        // Top controls: search box + optional language pill
        LinearLayout topRow = new LinearLayout(context);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        EditText searchInput = new EditText(context);
        searchInput.setHint(R.string.mobile_transcript_search_hint);
        searchInput.setSingleLine(true);
        searchInput.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        searchInput.setPadding(Math.round(12 * d), Math.round(8 * d), Math.round(12 * d), Math.round(8 * d));
        searchInput.setBackgroundResource(R.drawable.bg_kakashi_search_pill);
        LinearLayout.LayoutParams searchLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        searchInput.setLayoutParams(searchLp);
        topRow.addView(searchInput);

        TextView langPill = new TextView(context);
        langPill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        langPill.setTextColor(0xFF38BDF8);
        langPill.setTypeface(null, Typeface.BOLD);
        langPill.setBackgroundResource(R.drawable.bg_mobile_panel_pill);
        langPill.setPadding(Math.round(10 * d), Math.round(8 * d), Math.round(10 * d), Math.round(8 * d));
        LinearLayout.LayoutParams langLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        langLp.leftMargin = Math.round(8 * d);
        langPill.setLayoutParams(langLp);
        langPill.setVisibility(View.GONE);
        topRow.addView(langPill);
        root.addView(topRow);

        ProgressBar progress = new ProgressBar(context);
        LinearLayout.LayoutParams progLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        progLp.gravity = Gravity.CENTER_HORIZONTAL;
        progLp.topMargin = Math.round(24 * d);
        progLp.bottomMargin = Math.round(24 * d);
        progress.setLayoutParams(progLp);
        root.addView(progress);

        TextView status = new TextView(context);
        status.setText(R.string.mobile_transcript_loading);
        status.setGravity(Gravity.CENTER);
        status.setPadding(Math.round(16 * d), Math.round(16 * d), Math.round(16 * d), Math.round(16 * d));
        status.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        root.addView(status);

        RecyclerView rv = new RecyclerView(context);
        LinearLayoutManager lm = new LinearLayoutManager(context);
        rv.setLayoutManager(lm);
        LinearLayout.LayoutParams rvLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Math.round(380 * d));
        rvLp.topMargin = Math.round(8 * d);
        rv.setLayoutParams(rvLp);
        rv.setVisibility(View.GONE);
        root.addView(rv);

        final List<TranscriptParser.Cue> allCues = new ArrayList<>();
        final List<MediaSubtitle> tracks = new ArrayList<>();
        final int[] selectedTrackIdx = { 0 };
        final boolean[] dismissed = { false };

        CueAdapter adapter = new CueAdapter(cue -> {
            if (onSeek != null) {
                onSeek.onSeek(cue.startMs);
            } else {
                PlaybackView player = PlaybackPresenter.instance(context).getPlayer();
                if (player != null) {
                    player.setPositionMs(cue.startMs);
                    player.setPlayWhenReady(true);
                }
            }
        });
        rv.setAdapter(adapter);

        AlertDialog dialog = OfflineDialogs.builder(context)
                .setTitle(R.string.mobile_transcript_title)
                .setView(root)
                .setPositiveButton(android.R.string.ok, null)
                .create();
        dialog.setOnDismissListener(d1 -> dismissed[0] = true);
        dialog.show();

        Runnable applyFilter = () -> {
            String q = searchInput.getText() != null ? searchInput.getText().toString() : "";
            List<TranscriptParser.Cue> filtered = TranscriptParser.filterByQuery(allCues, q);
            int activeIdx = q.trim().isEmpty() ? TranscriptParser.findActiveIndex(filtered, currentPosMs) : -1;
            adapter.submit(filtered, q.trim(), activeIdx);
            if (filtered.isEmpty() && !allCues.isEmpty()) {
                status.setText(R.string.mobile_transcript_no_matches);
                status.setVisibility(View.VISIBLE);
                rv.setVisibility(View.GONE);
            } else if (!filtered.isEmpty()) {
                status.setVisibility(View.GONE);
                rv.setVisibility(View.VISIBLE);
                if (activeIdx >= 0) {
                    lm.scrollToPositionWithOffset(Math.max(0, activeIdx - 2), Math.round(24 * d));
                }
            }
        };

        searchInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) { applyFilter.run(); }
        });

        final Runnable[] loadTrackRef = new Runnable[1];
        loadTrackRef[0] = () -> {
            if (selectedTrackIdx[0] < 0 || selectedTrackIdx[0] >= tracks.size()) return;
            MediaSubtitle track = tracks.get(selectedTrackIdx[0]);
            progress.setVisibility(View.VISIBLE);
            status.setText(R.string.mobile_transcript_loading);
            status.setVisibility(View.VISIBLE);
            rv.setVisibility(View.GONE);
            String label = !TextUtils.isEmpty(track.getName()) ? track.getName()
                    : (!TextUtils.isEmpty(track.getLanguageCode()) ? track.getLanguageCode() : "CC");
            langPill.setText(label + (tracks.size() > 1 ? " ▾" : ""));
            langPill.setVisibility(View.VISIBLE);

            final String baseUrl = track.getBaseUrl();
            sIo.execute(() -> {
                List<TranscriptParser.Cue> parsed = fetchAndParseTrack(baseUrl);
                sMain.post(() -> {
                    if (dismissed[0]) return;
                    progress.setVisibility(View.GONE);
                    allCues.clear();
                    allCues.addAll(parsed);
                    if (allCues.isEmpty()) {
                        status.setText(R.string.mobile_transcript_empty);
                        status.setVisibility(View.VISIBLE);
                        rv.setVisibility(View.GONE);
                    } else {
                        applyFilter.run();
                    }
                });
            });
        };

        langPill.setOnClickListener(v -> {
            if (tracks.size() <= 1) return;
            CharSequence[] labels = new CharSequence[tracks.size()];
            for (int i = 0; i < tracks.size(); i++) {
                MediaSubtitle t = tracks.get(i);
                labels[i] = !TextUtils.isEmpty(t.getName()) ? t.getName()
                        : (!TextUtils.isEmpty(t.getLanguageCode()) ? t.getLanguageCode() : ("Track " + (i + 1)));
            }
            OfflineDialogs.builder(context)
                    .setTitle(R.string.subtitle_category_title)
                    .setSingleChoiceItems(labels, selectedTrackIdx[0], (d2, which) -> {
                        d2.dismiss();
                        selectedTrackIdx[0] = which;
                        loadTrackRef[0].run();
                    })
                    .show();
        });

        final String videoId = video.videoId;
        final String deviceLang = Locale.getDefault().getLanguage();
        sIo.execute(() -> {
            List<MediaSubtitle> found = new ArrayList<>();
            try {
                MediaItemService svc = YouTubeServiceManager.instance().getMediaItemService();
                MediaItemFormatInfo info = svc != null ? svc.getFormatInfo(videoId) : null;
                if (info != null && info.getSubtitles() != null) {
                    for (MediaSubtitle sub : info.getSubtitles()) {
                        if (sub != null && !TextUtils.isEmpty(sub.getBaseUrl())) {
                            found.add(sub);
                        }
                    }
                }
            } catch (Throwable ignored) {}

            int bestIdx = chooseBestTrackIndex(found, deviceLang);
            sMain.post(() -> {
                if (dismissed[0]) return;
                if (found.isEmpty()) {
                    progress.setVisibility(View.GONE);
                    status.setText(R.string.mobile_transcript_empty);
                    status.setVisibility(View.VISIBLE);
                    return;
                }
                tracks.clear();
                tracks.addAll(found);
                selectedTrackIdx[0] = bestIdx;
                loadTrackRef[0].run();
            });
        });
    }

    private static int chooseBestTrackIndex(List<MediaSubtitle> tracks, String deviceLang) {
        if (tracks.isEmpty()) return 0;
        if (!TextUtils.isEmpty(deviceLang)) {
            for (int i = 0; i < tracks.size(); i++) {
                String code = tracks.get(i).getLanguageCode();
                if (code != null && code.toLowerCase(Locale.ROOT).startsWith(deviceLang.toLowerCase(Locale.ROOT))) {
                    return i;
                }
            }
        }
        for (int i = 0; i < tracks.size(); i++) {
            String code = tracks.get(i).getLanguageCode();
            if (code != null && code.toLowerCase(Locale.ROOT).startsWith("en")) {
                return i;
            }
        }
        return 0;
    }

    private static List<TranscriptParser.Cue> fetchAndParseTrack(@Nullable String url) {
        if (TextUtils.isEmpty(url)) return new ArrayList<>();
        try {
            OkHttpClient client = OkHttpManager.instance().getClient();
            Request req = new Request.Builder().url(url).get().build();
            try (Response resp = client.newCall(req).execute()) {
                ResponseBody body = resp.body();
                if (resp.isSuccessful() && body != null) {
                    return TranscriptParser.parse(body.string());
                }
            }
        } catch (Throwable ignored) {}
        return new ArrayList<>();
    }

    private static final class CueAdapter extends RecyclerView.Adapter<CueAdapter.Holder> {
        interface OnCueClick { void onCue(TranscriptParser.Cue cue); }

        private final OnCueClick mClick;
        private final List<TranscriptParser.Cue> mItems = new ArrayList<>();
        private String mQuery = "";
        private int mActiveIdx = -1;

        CueAdapter(OnCueClick click) { mClick = click; }

        void submit(List<TranscriptParser.Cue> items, String query, int activeIdx) {
            mItems.clear();
            mItems.addAll(items);
            mQuery = query != null ? query.toLowerCase(Locale.ROOT) : "";
            mActiveIdx = activeIdx;
            notifyDataSetChanged();
        }

        @Override public int getItemCount() { return mItems.size(); }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            Context ctx = parent.getContext();
            float d = ctx.getResources().getDisplayMetrics().density;
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setLayoutParams(new RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            row.setPadding(Math.round(8 * d), Math.round(9 * d), Math.round(8 * d), Math.round(9 * d));

            TextView ts = new TextView(ctx);
            ts.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            ts.setTypeface(null, Typeface.BOLD);
            ts.setTextColor(0xFF38BDF8);
            ts.setBackgroundResource(R.drawable.bg_mobile_panel_pill);
            ts.setPadding(Math.round(8 * d), Math.round(3 * d), Math.round(8 * d), Math.round(3 * d));
            LinearLayout.LayoutParams tsLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            tsLp.rightMargin = Math.round(10 * d);
            ts.setLayoutParams(tsLp);
            row.addView(ts);

            TextView txt = new TextView(ctx);
            txt.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            txt.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            row.addView(txt);

            return new Holder(row, ts, txt);
        }

        @Override
        public void onBindViewHolder(@NonNull Holder h, int position) {
            TranscriptParser.Cue cue = mItems.get(position);
            h.time.setText(TranscriptParser.formatTime(cue.startMs));
            if (!mQuery.isEmpty()) {
                SpannableString ss = new SpannableString(cue.text);
                String lower = cue.text.toLowerCase(Locale.ROOT);
                int from = 0;
                int hit;
                while ((hit = lower.indexOf(mQuery, from)) >= 0) {
                    int end = Math.min(ss.length(), hit + mQuery.length());
                    ss.setSpan(new ForegroundColorSpan(0xFF38BDF8), hit, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    ss.setSpan(new StyleSpan(Typeface.BOLD), hit, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    from = end;
                }
                h.text.setText(ss);
            } else {
                h.text.setText(cue.text);
            }
            boolean active = position == mActiveIdx;
            h.itemView.setBackgroundColor(active ? 0x2638BDF8 : 0x00000000);
            h.text.setTypeface(null, active ? Typeface.BOLD : Typeface.NORMAL);
            h.itemView.setOnClickListener(v -> {
                mActiveIdx = h.getAdapterPosition();
                notifyDataSetChanged();
                mClick.onCue(cue);
            });
        }

        static final class Holder extends RecyclerView.ViewHolder {
            final TextView time;
            final TextView text;
            Holder(View root, TextView time, TextView text) {
                super(root);
                this.time = time;
                this.text = text;
            }
        }
    }
}

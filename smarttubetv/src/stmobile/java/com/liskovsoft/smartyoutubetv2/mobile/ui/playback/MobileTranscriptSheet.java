package com.liskovsoft.smartyoutubetv2.mobile.ui.playback;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.Typeface;
import android.os.Build;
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

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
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
    private static final int MAX_CAPTION_BYTES = 4 * 1024 * 1024;
    private static final long SEARCH_DEBOUNCE_MS = 90L;
    private static final ExecutorService sIo = Executors.newSingleThreadExecutor();
    private static volatile Handler sMain;

    private static Handler mainHandler() {
        Handler h = sMain;
        if (h == null) {
            h = new Handler(Looper.getMainLooper());
            sMain = h;
        }
        return h;
    }

    public interface OnSeek {
        void onSeek(long positionMs);
    }

    private MobileTranscriptSheet() {}

    private static boolean isContextAlive(@Nullable Context context) {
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

    public static void show(Context context, @Nullable Video video, long currentPosMs, OnSeek onSeek) {
        if (!isContextAlive(context) || video == null || TextUtils.isEmpty(video.videoId)) {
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
        final byte[][] packedCues = new byte[1][];
        final List<MediaSubtitle> tracks = new ArrayList<>();
        final int[] selectedTrackIdx = { 0 };
        final int[] loadGen = { 0 };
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

        Runnable applyFilter = () -> {
            if (dismissed[0] || !isContextAlive(context)) return;
            String q = searchInput.getText() != null ? searchInput.getText().toString() : "";
            List<TranscriptParser.Cue> filtered = TranscriptParser.filterPrepacked(allCues, packedCues[0], q);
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

        AlertDialog dialog = OfflineDialogs.builder(context)
                .setTitle(R.string.mobile_transcript_title)
                .setView(root)
                .setPositiveButton(android.R.string.ok, null)
                .create();
        dialog.setOnDismissListener(d1 -> {
            dismissed[0] = true;
            loadGen[0]++;
            mainHandler().removeCallbacks(applyFilter);
        });
        dialog.show();

        searchInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                mainHandler().removeCallbacks(applyFilter);
                mainHandler().postDelayed(applyFilter, SEARCH_DEBOUNCE_MS);
            }
        });

        final Runnable[] loadTrackRef = new Runnable[1];
        loadTrackRef[0] = () -> {
            if (dismissed[0] || !isContextAlive(context)) return;
            if (selectedTrackIdx[0] < 0 || selectedTrackIdx[0] >= tracks.size()) return;
            final int gen = ++loadGen[0];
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
                byte[] packed = TranscriptParser.packCuesForSearch(parsed);
                mainHandler().post(() -> {
                    if (dismissed[0] || gen != loadGen[0] || !isContextAlive(context)) return;
                    progress.setVisibility(View.GONE);
                    allCues.clear();
                    allCues.addAll(parsed);
                    packedCues[0] = packed;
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
            if (tracks.size() <= 1 || !isContextAlive(context)) return;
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
        final int initGen = loadGen[0];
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
            mainHandler().post(() -> {
                if (dismissed[0] || initGen != loadGen[0] || !isContextAlive(context)) return;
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
                    byte[] raw = readBoundedBytes(body.byteStream(), MAX_CAPTION_BYTES);
                    return TranscriptParser.parseBytes(raw);
                }
            }
        } catch (Throwable ignored) {}
        return new ArrayList<>();
    }

    private static byte[] readBoundedBytes(InputStream is, int maxBytes) throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream(8192);
        byte[] buf = new byte[8192];
        int total = 0;
        int n;
        while ((n = is.read(buf)) > 0) {
            int keep = Math.min(n, maxBytes - total);
            if (keep > 0) {
                bos.write(buf, 0, keep);
                total += keep;
            }
            if (total >= maxBytes) break;
        }
        return bos.toByteArray();
    }

    /**
     * Safe case-insensitive highlight range finder that cannot crash or hang even when
     * {@code String.toLowerCase()} changes string length (e.g. Turkish U+0130 'İ' -> "i\u0307").
     * Returns flat {@code [start0, end0, start1, end1, ...]} ranges clamped strictly inside {@code text}.
     */
    static int[] computeHighlightRanges(@NonNull String text, @NonNull String queryLower) {
        if (text.isEmpty() || queryLower.isEmpty()) {
            return new int[0];
        }
        String lower = text.toLowerCase(Locale.ROOT);
        int textLen = text.length();
        int qLen = queryLower.length();
        // If case-folding changed length, fall back to safe char-by-char regionMatches (zero index drift).
        if (lower.length() != textLen) {
            List<Integer> ranges = new ArrayList<>();
            int from = 0;
            while (from + qLen <= textLen) {
                if (text.regionMatches(true, from, queryLower, 0, qLen)) {
                    ranges.add(from);
                    ranges.add(from + qLen);
                    from += qLen;
                } else {
                    from++;
                }
            }
            int[] out = new int[ranges.size()];
            for (int i = 0; i < out.length; i++) out[i] = ranges.get(i);
            return out;
        }
        List<Integer> ranges = new ArrayList<>();
        int from = 0;
        int hit;
        while (from < textLen && (hit = lower.indexOf(queryLower, from)) >= 0) {
            int end = Math.min(textLen, hit + qLen);
            if (end <= hit) break;
            ranges.add(hit);
            ranges.add(end);
            from = end;
        }
        int[] out = new int[ranges.size()];
        for (int i = 0; i < out.length; i++) out[i] = ranges.get(i);
        return out;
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
                int[] ranges = computeHighlightRanges(cue.text, mQuery);
                if (ranges.length >= 2) {
                    SpannableString ss = new SpannableString(cue.text);
                    for (int i = 0; i + 1 < ranges.length; i += 2) {
                        ss.setSpan(new ForegroundColorSpan(0xFF38BDF8), ranges[i], ranges[i + 1], Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                        ss.setSpan(new StyleSpan(Typeface.BOLD), ranges[i], ranges[i + 1], Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    }
                    h.text.setText(ss);
                } else {
                    h.text.setText(cue.text);
                }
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

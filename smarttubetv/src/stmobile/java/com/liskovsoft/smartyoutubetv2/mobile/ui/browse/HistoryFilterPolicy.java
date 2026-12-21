package com.liskovsoft.smartyoutubetv2.mobile.ui.browse;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.mobile.nativecore.TubeTubeRustBridge;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Vietnamese-diacritic-insensitive Watch History search filter backed by TubeTube's SWAR/NEON
 * Rust core ({@code TubeTubeRustBridge.filterFoldedIndices}), matching across both video title
 * and channel name.
 */
public final class HistoryFilterPolicy {
    private HistoryFilterPolicy() {}

    @NonNull
    public static List<Video> filter(@Nullable List<Video> videos, @Nullable String query) {
        if (videos == null || videos.isEmpty()) {
            return Collections.emptyList();
        }
        String trimmed = query == null ? "" : query.trim();
        if (trimmed.isEmpty()) {
            return new ArrayList<>(videos);
        }
        List<String> haystacks = new ArrayList<>(videos.size());
        for (Video v : videos) {
            if (v == null) {
                haystacks.add("");
            } else {
                String title = v.getTitle() != null ? v.getTitle() : "";
                String author = v.getAuthor() != null ? v.getAuthor() : "";
                haystacks.add(title + " " + author);
            }
        }
        int[] kept = TubeTubeRustBridge.filterFoldedIndices(
                TubeTubeRustBridge.packTextsForBatch(haystacks), trimmed);
        List<Video> out = new ArrayList<>(kept.length);
        for (int idx : kept) {
            if (idx >= 0 && idx < videos.size()) {
                out.add(videos.get(idx));
            }
        }
        return out;
    }
}

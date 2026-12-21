package com.liskovsoft.smartyoutubetv2.mobile.ui.dialogs;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.liskovsoft.smartyoutubetv2.mobile.nativecore.TubeTubeRustBridge;

import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Helper for YouTube comment sort modes (Top / Newest) and rich badge parsing (Pinned + Creator Heart).
 * Uses TubeTube's zero-DOM Rust parser ({@code tubetube_core::community_json}) on Android, with an
 * identical pure-Java fallback for host JVM unit tests.
 */
public final class CommentSortPolicy {
    private static final Charset UTF_8 = Charset.forName("UTF-8");
    public static final int SORT_TOP = 0;
    public static final int SORT_NEWEST = 1;

    public static final class RichBadge {
        public final boolean pinned;
        public final boolean hearted;

        public RichBadge(boolean pinned, boolean hearted) {
            this.pinned = pinned;
            this.hearted = hearted;
        }
    }

    private static final Pattern SORT_TOKEN_PATTERN = Pattern.compile(
            "\"subMenuItems\"\\s*:\\s*\\[(.*?)\\]", Pattern.DOTALL);
    private static final Pattern CONTINUATION_TOKEN = Pattern.compile(
            "\"token\"\\s*:\\s*\"([^\"]+)\"");

    private CommentSortPolicy() {}

    /** Fast zero-DOM UTF-8 byte overload backed directly by Rust on Android. */
    @NonNull
    public static String[] extractSortTokensBytes(@Nullable byte[] nextJsonBytes) {
        if (nextJsonBytes == null || nextJsonBytes.length == 0) {
            return new String[] { null, null };
        }
        if (TubeTubeRustBridge.isNativeLoaded()) {
            String[] nativeTokens = TubeTubeRustBridge.extractCommentSortTokens(nextJsonBytes);
            if (nativeTokens != null && nativeTokens.length >= 2) {
                return nativeTokens;
            }
        }
        return extractSortTokens(new String(nextJsonBytes, UTF_8));
    }

    /**
     * Extracts {@code [topToken, newestToken]} from YouTube's {@code sortFilterSubMenuRenderer}
     * JSON snippet. Returns a 2-element array where either entry may be null if unavailable.
     */
    @NonNull
    public static String[] extractSortTokens(@Nullable String nextJson) {
        String[] result = new String[] { null, null };
        if (nextJson == null || nextJson.isEmpty()) {
            return result;
        }
        if (TubeTubeRustBridge.isNativeLoaded()) {
            String[] nativeTokens = TubeTubeRustBridge.extractCommentSortTokens(nextJson.getBytes(UTF_8));
            if (nativeTokens != null && nativeTokens.length >= 2) {
                return nativeTokens;
            }
        }
        int menuIdx = nextJson.indexOf("sortFilterSubMenuRenderer");
        if (menuIdx < 0) {
            return result;
        }
        String slice = nextJson.substring(menuIdx, Math.min(nextJson.length(), menuIdx + 12_000));
        Matcher sm = SORT_TOKEN_PATTERN.matcher(slice);
        if (!sm.find()) {
            return result;
        }
        String items = sm.group(1);
        List<String> tokens = new ArrayList<>(2);
        Matcher tm = CONTINUATION_TOKEN.matcher(items);
        while (tm.find() && tokens.size() < 2) {
            String tok = tm.group(1);
            if (!tok.isEmpty() && !tokens.contains(tok)) {
                tokens.add(tok);
            }
        }
        if (tokens.size() >= 1) result[0] = tokens.get(0);
        if (tokens.size() >= 2) result[1] = tokens.get(1);
        return result;
    }

    /**
     * Detects whether a comment renderer/payload JSON block marks the comment as pinned and/or
     * hearted by the channel creator.
     */
    @NonNull
    public static RichBadge detectBadges(@Nullable String commentJsonBlock) {
        if (commentJsonBlock == null || commentJsonBlock.isEmpty()) {
            return new RichBadge(false, false);
        }
        boolean pinned = commentJsonBlock.contains("pinnedCommentBadge")
                || commentJsonBlock.contains("pinnedText");
        boolean hearted = commentJsonBlock.contains("creatorHeart")
                || commentJsonBlock.contains("\"isHearted\":true")
                || commentJsonBlock.contains("\"hearted\":true")
                || commentJsonBlock.contains("HEART_CHECKED");
        return new RichBadge(pinned, hearted);
    }

    /**
     * Pure queue move logic (mirrors {@code Playlist.move}): relocates item from {@code from} to
     * {@code to} and computes the updated {@code currentIndex}.
     */
    public static <T> int moveAndTrackCurrent(@NonNull List<T> list, int currentIndex, int from, int to) {
        int size = list.size();
        if (from < 0 || from >= size || to < 0 || to >= size || from == to) {
            return currentIndex;
        }
        if (from < to) {
            for (int i = from; i < to; i++) {
                Collections.swap(list, i, i + 1);
            }
        } else {
            for (int i = from; i > to; i--) {
                Collections.swap(list, i, i - 1);
            }
        }
        if (currentIndex == from) {
            return to;
        }
        if (from < currentIndex && to >= currentIndex) {
            return currentIndex - 1;
        }
        if (from > currentIndex && to <= currentIndex) {
            return currentIndex + 1;
        }
        return currentIndex;
    }
}

package com.liskovsoft.smartyoutubetv2.mobile.ui.channel;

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
 * Decoder for YouTube Channel Community Posts (`/youtubei/v1/browse`).
 * Runs natively in zero-DOM Rust (`tubetube_core::community_json`, `TTCP` v1) on Android,
 * with a pure-Java fallback for host JVM unit tests.
 */
public final class ChannelCommunityParser {
    private static final Charset UTF_8 = Charset.forName("UTF-8");

    public static final class CommunityPost {
        @NonNull public final String postId;
        @NonNull public final String author;
        @NonNull public final String avatarUrl;
        @NonNull public final String publishedTime;
        @NonNull public final String content;
        @NonNull public final String imageUrl;
        @NonNull public final String pollText;
        @NonNull public final String likeCount;
        @NonNull public final String commentCount;

        public CommunityPost(@NonNull String postId,
                             @NonNull String author,
                             @NonNull String avatarUrl,
                             @NonNull String publishedTime,
                             @NonNull String content,
                             @NonNull String imageUrl,
                             @NonNull String pollText,
                             @NonNull String likeCount,
                             @NonNull String commentCount) {
            this.postId = postId;
            this.author = author;
            this.avatarUrl = avatarUrl;
            this.publishedTime = publishedTime;
            this.content = content;
            this.imageUrl = imageUrl;
            this.pollText = pollText;
            this.likeCount = likeCount;
            this.commentCount = commentCount;
        }
    }

    public static final class ParsedPage {
        @NonNull public final List<CommunityPost> posts;
        @Nullable public final String nextToken;

        public ParsedPage(@NonNull List<CommunityPost> posts, @Nullable String nextToken) {
            this.posts = posts;
            this.nextToken = nextToken;
        }
    }

    private static final Pattern POST_ID_PAT = Pattern.compile("\"postId\"\\s*:\\s*\"([^\"]+)\"");
    private static final Pattern TEXT_RUN_PAT = Pattern.compile("\"text\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"");
    private static final Pattern SIMPLE_TEXT_PAT = Pattern.compile("\"simpleText\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"");
    private static final Pattern URL_PAT = Pattern.compile("\"url\"\\s*:\\s*\"([^\"]+)\"");
    private static final Pattern CONT_TOKEN_PAT = Pattern.compile("\"continuationItemRenderer\".*?\"token\"\\s*:\\s*\"([^\"]+)\"", Pattern.DOTALL);

    private ChannelCommunityParser() {}

    @NonNull
    public static ParsedPage parseBytes(@Nullable byte[] utf8Json) {
        if (utf8Json == null || utf8Json.length == 0) {
            return new ParsedPage(Collections.emptyList(), null);
        }
        if (TubeTubeRustBridge.isNativeLoaded()) {
            byte[] flat = TubeTubeRustBridge.parseCommunityPostsJson(utf8Json);
            ParsedPage nativePage = decodeTtcpFlat(flat);
            if (nativePage != null) {
                return nativePage;
            }
        }
        return parseJavaFallback(new String(utf8Json, UTF_8));
    }

    /** Decodes Rust zero-DOM `TTCP` v1 binary buffer with zero JSONObject allocations. */
    @Nullable
    public static ParsedPage decodeTtcpFlat(@Nullable byte[] flat) {
        if (flat == null || flat.length < 13
                || flat[0] != 'T' || flat[1] != 'T' || flat[2] != 'C' || flat[3] != 'P'
                || flat[4] != 1) {
            return null;
        }
        int[] pos = new int[] { 5 };
        String nextToken = readString(flat, pos);
        if (nextToken != null && nextToken.isEmpty()) nextToken = null;
        if (pos[0] + 4 > flat.length) return null;
        int count = readIntLE(flat, pos[0]);
        pos[0] += 4;
        if (count < 0 || count > 5_000) return null;

        List<CommunityPost> posts = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            String postId = readString(flat, pos);
            String author = readString(flat, pos);
            String avatar = readString(flat, pos);
            String time = readString(flat, pos);
            String content = readString(flat, pos);
            String image = readString(flat, pos);
            String poll = readString(flat, pos);
            String likes = readString(flat, pos);
            String comments = readString(flat, pos);
            if (postId == null || author == null || avatar == null || time == null
                    || content == null || image == null || poll == null
                    || likes == null || comments == null) {
                break;
            }
            posts.add(new CommunityPost(postId, author, avatar, time, content, image, poll, likes, comments));
        }
        return new ParsedPage(posts, nextToken);
    }

    /** Lightweight pure-Java fallback used only on host JVM unit tests when native .so isn't loaded. */
    @NonNull
    static ParsedPage parseJavaFallback(@Nullable String json) {
        if (json == null || json.isEmpty()) {
            return new ParsedPage(Collections.emptyList(), null);
        }
        List<CommunityPost> posts = new ArrayList<>();
        int searchFrom = 0;
        while (true) {
            int idx = json.indexOf("\"backstagePostRenderer\"", searchFrom);
            if (idx < 0) break;
            int brace = json.indexOf('{', idx);
            if (brace < 0) break;
            int end = findMatchingBrace(json, brace);
            if (end <= brace) break;
            String block = json.substring(brace, end + 1);
            String postId = firstGroup(POST_ID_PAT, block);
            String author = extractObjectText(block, "authorText");
            String time = extractObjectText(block, "publishedTimeText");
            String content = extractObjectText(block, "contentText");
            String likes = extractObjectText(block, "voteCount");
            String avatar = normalizeUrl(lastUrlInObject(block, "authorThumbnail"));
            String image = normalizeUrl(lastUrlInObject(block, "backstageImageRenderer"));
            String poll = extractPollFallback(block);
            String comments = extractObjectText(block, "replyButton");
            if (!content.isEmpty() || !image.isEmpty() || !poll.isEmpty()) {
                posts.add(new CommunityPost(postId, author, avatar, time, content, image, poll, likes, comments));
            }
            searchFrom = end + 1;
        }
        String nextToken = null;
        Matcher cm = CONT_TOKEN_PAT.matcher(json);
        if (cm.find()) {
            nextToken = cm.group(1);
        }
        return new ParsedPage(posts, nextToken);
    }

    private static String extractPollFallback(String block) {
        int idx = block.indexOf("\"pollRenderer\"");
        if (idx < 0) return "";
        int brace = block.indexOf('{', idx);
        int end = brace >= 0 ? findMatchingBrace(block, brace) : -1;
        if (end <= brace) return "";
        String pollBlock = block.substring(brace, end + 1);
        StringBuilder sb = new StringBuilder();
        int cIdx = pollBlock.indexOf("\"choices\"");
        if (cIdx >= 0) {
            int arrEnd = pollBlock.indexOf(']', cIdx);
            if (arrEnd > cIdx) {
                Matcher m = TEXT_RUN_PAT.matcher(pollBlock.substring(cIdx, arrEnd));
                while (m.find()) {
                    if (sb.length() > 0) sb.append('\n');
                    sb.append("• ").append(unescapeBasic(m.group(1)));
                }
            }
        }
        String votes = extractObjectText(pollBlock, "totalVotes");
        if (!votes.isEmpty()) {
            if (sb.length() > 0) sb.append('\n');
            sb.append(votes);
        }
        return sb.toString();
    }

    private static String extractObjectText(String block, String key) {
        int idx = block.indexOf("\"" + key + "\"");
        if (idx < 0) return "";
        int brace = block.indexOf('{', idx);
        int end = brace >= 0 ? findMatchingBrace(block, brace) : -1;
        if (end <= brace) return "";
        String sub = block.substring(brace, end + 1);
        Matcher sm = SIMPLE_TEXT_PAT.matcher(sub);
        if (sm.find()) {
            return unescapeBasic(sm.group(1));
        }
        StringBuilder sb = new StringBuilder();
        Matcher rm = TEXT_RUN_PAT.matcher(sub);
        while (rm.find()) {
            sb.append(unescapeBasic(rm.group(1)));
        }
        return sb.toString();
    }

    private static String lastUrlInObject(String block, String key) {
        int idx = block.indexOf("\"" + key + "\"");
        if (idx < 0) return "";
        int brace = block.indexOf('{', idx);
        int end = brace >= 0 ? findMatchingBrace(block, brace) : -1;
        if (end <= brace) return "";
        String sub = block.substring(brace, end + 1);
        String best = "";
        Matcher m = URL_PAT.matcher(sub);
        while (m.find()) {
            best = m.group(1);
        }
        return best;
    }

    private static int findMatchingBrace(String s, int openIdx) {
        int depth = 0;
        boolean inStr = false;
        for (int i = openIdx; i < s.length(); i++) {
            char c = s.charAt(i);
            if (inStr) {
                if (c == '\\') i++;
                else if (c == '"') inStr = false;
            } else if (c == '"') {
                inStr = true;
            } else if (c == '{') {
                depth++;
            } else if (c == '}') {
                depth--;
                if (depth == 0) return i;
            }
        }
        return -1;
    }

    private static String firstGroup(Pattern p, String s) {
        Matcher m = p.matcher(s);
        return m.find() ? unescapeBasic(m.group(1)) : "";
    }

    private static String normalizeUrl(String url) {
        if (url == null || url.isEmpty()) return "";
        return url.startsWith("//") ? "https:" + url : url;
    }

    private static String unescapeBasic(String s) {
        return s.replace("\\n", "\n").replace("\\\"", "\"").replace("\\\\", "\\");
    }

    @Nullable
    private static String readString(byte[] b, int[] pos) {
        if (pos[0] + 4 > b.length) return null;
        int len = readIntLE(b, pos[0]);
        pos[0] += 4;
        if (len < 0 || pos[0] + len > b.length) return null;
        String s = len == 0 ? "" : new String(b, pos[0], len, UTF_8);
        pos[0] += len;
        return s;
    }

    private static int readIntLE(byte[] b, int o) {
        return (b[o] & 0xFF)
                | ((b[o + 1] & 0xFF) << 8)
                | ((b[o + 2] & 0xFF) << 16)
                | ((b[o + 3] & 0xFF) << 24);
    }
}

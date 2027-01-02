package com.liskovsoft.smartyoutubetv2.mobile.notifications;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.mobile.nativecore.TubeTubeRustBridge;

import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Decoder & filter for YouTube Bell Notifications (`/youtubei/v1/browse` `FEnotifications_inbox`
 * and `/youtubei/v1/notification/get_notification_menu`).
 *
 * Runs natively in zero-DOM Rust (`tubetube_core::notifications_json`, wire format `TTNF` v1)
 * on Android with an identical pure-Java fallback for host JVM unit tests.
 */
public final class MobileNotificationsParser {
    private static final Charset UTF_8 = Charset.forName("UTF-8");

    public static final int FLAG_UNREAD = 1;
    public static final int FLAG_COMMENT = 2;
    public static final int FLAG_LIVE = 4;
    public static final int FLAG_HEART_OR_MENTION = 8;
    public static final int FLAG_RECOMMENDED = 16;
    public static final int FLAG_SHORTS = 32;

    public static final int FILTER_ALL = 0;
    public static final int FILTER_COMMENTS = 1;
    public static final int FILTER_UPLOADS = 2;

    public static final int MAX_NOTIFICATIONS = 200;

    public static final class BellItem {
        @NonNull public final String id;
        @NonNull public final String message;
        @NonNull public final String sentTime;
        @NonNull public final String avatarUrl;
        @NonNull public final String videoThumbUrl;
        @NonNull public final String videoId;
        @NonNull public final String linkedCommentId;
        @NonNull public final String channelId;
        @NonNull public final String hideToken;
        public final int flags;

        public BellItem(@NonNull String id,
                        @NonNull String message,
                        @NonNull String sentTime,
                        @NonNull String avatarUrl,
                        @NonNull String videoThumbUrl,
                        @NonNull String videoId,
                        @NonNull String linkedCommentId,
                        @NonNull String channelId,
                        @NonNull String hideToken,
                        int flags) {
            this.id = id;
            this.message = message;
            this.sentTime = sentTime;
            this.avatarUrl = avatarUrl;
            this.videoThumbUrl = videoThumbUrl;
            this.videoId = videoId;
            this.linkedCommentId = linkedCommentId;
            this.channelId = channelId;
            this.hideToken = hideToken;
            this.flags = flags;
        }

        public boolean isUnread() {
            return (flags & FLAG_UNREAD) != 0;
        }

        public boolean isCommentOrReply() {
            return (flags & FLAG_COMMENT) != 0;
        }

        public boolean isLive() {
            return (flags & FLAG_LIVE) != 0;
        }

        public boolean isHeartOrMention() {
            return (flags & FLAG_HEART_OR_MENTION) != 0;
        }

        public boolean isRecommendedOrSpam() {
            return (flags & FLAG_RECOMMENDED) != 0;
        }

        public boolean isShorts() {
            return (flags & FLAG_SHORTS) != 0;
        }

        public BellItem withRead() {
            if (!isUnread()) return this;
            return new BellItem(id, message, sentTime, avatarUrl, videoThumbUrl,
                    videoId, linkedCommentId, channelId, hideToken, flags & ~FLAG_UNREAD);
        }
    }

    public static final class ParsedPage {
        @NonNull public final List<BellItem> items;
        @Nullable public final String nextToken;
        @Nullable public final String markSeenToken;

        public ParsedPage(@NonNull List<BellItem> items,
                          @Nullable String nextToken,
                          @Nullable String markSeenToken) {
            this.items = items;
            this.nextToken = nextToken;
            this.markSeenToken = markSeenToken;
        }
    }

    /** Lazy holder so Android never compiles fallback regexes while Rust core is loaded. */
    private static final class FallbackPatterns {
        static final Pattern NOTIF_ID = Pattern.compile("\"notificationId\"\\s*:\\s*\"([^\"]+)\"");
        static final Pattern READ_BOOL = Pattern.compile("\"read\"\\s*:\\s*(true|false)");
        static final Pattern SIMPLE_TEXT = Pattern.compile("\"simpleText\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"");
        static final Pattern RUN_TEXT = Pattern.compile("\"text\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"");
        static final Pattern URL = Pattern.compile("\"url\"\\s*:\\s*\"([^\"]+)\"");
        static final Pattern VIDEO_ID = Pattern.compile("\"videoId\"\\s*:\\s*\"([^\"]+)\"");
        static final Pattern LINKED_COMMENT = Pattern.compile("\"(?:linkedCommentId|commentId)\"\\s*:\\s*\"([^\"]+)\"");
        static final Pattern BROWSE_UC = Pattern.compile("\"browseId\"\\s*:\\s*\"(UC[^\"]+)\"");
        static final Pattern HIDE_TOKEN = Pattern.compile("\"serializedRecordNotificationInteractionsRequest\"\\s*:\\s*\"([^\"]+)\"");
        static final Pattern CONT_TOKEN = Pattern.compile("\"(?:continuationItemRenderer|nextContinuationData)\".*?\"(?:token|continuation)\"\\s*:\\s*\"([^\"]+)\"", Pattern.DOTALL);
        static final Pattern UNSEEN_INT = Pattern.compile("\"unseenCount\"\\s*:\\s*(\\d+)");
        static final Pattern UNSEEN_TEXT = Pattern.compile("\"unseenCountText\"\\s*:\\s*\"([^\"]+)\"");
    }

    private MobileNotificationsParser() {}

    @NonNull
    public static ParsedPage parseBytes(@Nullable byte[] utf8Json) {
        if (utf8Json == null || utf8Json.length == 0) {
            return new ParsedPage(Collections.emptyList(), null, null);
        }
        if (TubeTubeRustBridge.isNativeLoaded()) {
            byte[] flat = TubeTubeRustBridge.parseNotificationsJson(utf8Json);
            ParsedPage nativePage = decodeTtnfFlat(flat);
            if (nativePage != null) {
                return nativePage;
            }
        }
        return parseJavaFallback(new String(utf8Json, UTF_8));
    }

    public static int parseUnseenCount(@Nullable byte[] utf8Json) {
        if (utf8Json == null || utf8Json.length == 0) {
            return -1;
        }
        if (TubeTubeRustBridge.isNativeLoaded()) {
            return TubeTubeRustBridge.parseUnseenNotificationCount(utf8Json);
        }
        String raw = new String(utf8Json, UTF_8);
        Matcher m = FallbackPatterns.UNSEEN_INT.matcher(raw);
        if (m.find()) {
            try {
                return Math.max(0, Math.min(999, Integer.parseInt(m.group(1))));
            } catch (NumberFormatException ignored) {
            }
        }
        Matcher mt = FallbackPatterns.UNSEEN_TEXT.matcher(raw);
        if (mt.find()) {
            String digits = mt.group(1).replaceAll("[^0-9]", "");
            if (!digits.isEmpty()) {
                try {
                    return Math.max(0, Math.min(999, Integer.parseInt(digits)));
                } catch (NumberFormatException ignored) {
                }
            }
        }
        return -1;
    }

    /** Filters Bell notification items by tab chip: All / Comments & Replies / New Videos. */
    @NonNull
    public static List<BellItem> filter(@Nullable List<BellItem> items, int filterMode) {
        if (items == null || items.isEmpty()) {
            return Collections.emptyList();
        }
        if (filterMode == FILTER_ALL) {
            return new ArrayList<>(items);
        }
        List<BellItem> out = new ArrayList<>();
        for (BellItem item : items) {
            if (item == null) continue;
            if (filterMode == FILTER_COMMENTS && item.isCommentOrReply()) {
                out.add(item);
            } else if (filterMode == FILTER_UPLOADS && !item.isCommentOrReply()) {
                out.add(item);
            }
        }
        return out;
    }

    /** Adapts locally polled subscription upload videos into YouTube-bell notification items (fallback). */
    @NonNull
    public static List<BellItem> adaptLocalUploads(@Nullable List<Video> videos, boolean vietnamese) {
        if (videos == null || videos.isEmpty()) {
            return Collections.emptyList();
        }
        List<BellItem> out = new ArrayList<>(videos.size());
        Set<String> seen = new HashSet<>();
        for (Video v : videos) {
            if (v == null || v.videoId == null || !seen.add(v.videoId)) {
                continue;
            }
            String title = v.getTitle() != null ? v.getTitle() : "";
            String author = v.getAuthor() != null ? v.getAuthor() : "";
            String sentTime = "";
            if (v.secondTitle != null) {
                String st = v.secondTitle.toString();
                int bullet = st.lastIndexOf('\u2022');
                if (bullet >= 0 && bullet + 1 < st.length()) {
                    sentTime = st.substring(bullet + 1).trim();
                } else if (author.isEmpty()) {
                    sentTime = st;
                }
            }
            String msg;
            if (!author.isEmpty() && !title.isEmpty()) {
                msg = vietnamese
                        ? (author + " đã tải lên: " + title)
                        : (author + " uploaded: " + title);
            } else {
                msg = !title.isEmpty() ? title : author;
            }
            String thumb = v.cardImageUrl != null ? v.cardImageUrl
                    : ("https://i.ytimg.com/vi/" + v.videoId + "/mqdefault.jpg");
            int flags = v.isLive ? FLAG_LIVE : 0;
            out.add(new BellItem(
                    "local_" + v.videoId,
                    msg,
                    sentTime,
                    "",
                    thumb,
                    v.videoId,
                    "",
                    v.channelId != null ? v.channelId : "",
                    "",
                    flags));
        }
        return out;
    }

    /** Counts how many items in the list are marked unread. */
    public static int countUnread(@Nullable List<BellItem> items) {
        if (items == null || items.isEmpty()) return 0;
        int n = 0;
        for (BellItem it : items) {
            if (it != null && it.isUnread()) n++;
        }
        return n;
    }

    @Nullable
    public static ParsedPage decodeTtnfFlat(@Nullable byte[] flat) {
        if (flat == null || flat.length < 17
                || flat[0] != 'T' || flat[1] != 'T' || flat[2] != 'N' || flat[3] != 'F' || flat[4] != 1) {
            return null;
        }
        int[] pos = { 5 };
        String nextTok = readStr(flat, pos);
        String markSeenTok = readStr(flat, pos);
        if (pos[0] + 4 > flat.length) {
            return null;
        }
        int count = readIntLE(flat, pos[0]);
        pos[0] += 4;
        if (count < 0 || count > MAX_NOTIFICATIONS) {
            return null;
        }
        List<BellItem> items = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            if (pos[0] + 1 > flat.length) break;
            int flags = flat[pos[0]++] & 0xFF;
            String id = readStr(flat, pos);
            String msg = readStr(flat, pos);
            String sentTime = readStr(flat, pos);
            String avatarUrl = readStr(flat, pos);
            String thumbUrl = readStr(flat, pos);
            String videoId = readStr(flat, pos);
            String commentId = readStr(flat, pos);
            String channelId = readStr(flat, pos);
            String hideToken = readStr(flat, pos);
            items.add(new BellItem(id, msg, sentTime, avatarUrl, thumbUrl,
                    videoId, commentId, channelId, hideToken, flags));
        }
        return new ParsedPage(
                items,
                nextTok.isEmpty() ? null : nextTok,
                markSeenTok.isEmpty() ? null : markSeenTok);
    }

    private static String readStr(byte[] b, int[] pos) {
        if (pos[0] + 4 > b.length) return "";
        int len = readIntLE(b, pos[0]);
        pos[0] += 4;
        if (len <= 0 || pos[0] + len > b.length) {
            if (len > 0) pos[0] = b.length;
            return "";
        }
        String s = new String(b, pos[0], len, UTF_8);
        pos[0] += len;
        return s;
    }

    private static int readIntLE(byte[] b, int o) {
        return (b[o] & 0xFF)
                | ((b[o + 1] & 0xFF) << 8)
                | ((b[o + 2] & 0xFF) << 16)
                | ((b[o + 3] & 0xFF) << 24);
    }

    @NonNull
    private static ParsedPage parseJavaFallback(@NonNull String raw) {
        List<BellItem> items = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        String marker = "\"notificationRenderer\"";
        int search = 0;
        while (items.size() < MAX_NOTIFICATIONS) {
            int idx = raw.indexOf(marker, search);
            if (idx < 0) break;
            int objStart = raw.indexOf('{', idx + marker.length());
            if (objStart < 0) break;
            int objEnd = findMatchingBrace(raw, objStart);
            if (objEnd <= objStart) {
                search = objStart + 1;
                continue;
            }
            search = objEnd + 1;
            String block = raw.substring(objStart, objEnd + 1);
            BellItem item = parseRendererFallback(block);
            if (item != null && seen.add(item.id)) {
                items.add(item);
            }
        }
        String nextToken = null;
        Matcher cm = FallbackPatterns.CONT_TOKEN.matcher(raw);
        if (cm.find()) {
            nextToken = cm.group(1);
        }
        return new ParsedPage(items, nextToken, null);
    }

    @Nullable
    private static BellItem parseRendererFallback(@NonNull String block) {
        String id = firstGroup(FallbackPatterns.NOTIF_ID, block);
        String msg = extractTextSection(block, "\"shortMessage\"");
        String sentTime = extractTextSection(block, "\"sentTimeText\"");
        String avatar = normalizeUrl(extractLastUrlSection(block, "\"thumbnail\""));
        String thumb = normalizeUrl(extractLastUrlSection(block, "\"videoThumbnail\""));
        String navBlock = extractObjectSection(block, "\"navigationEndpoint\"");
        String videoId = firstGroup(FallbackPatterns.VIDEO_ID, navBlock);
        String linkedComment = firstGroup(FallbackPatterns.LINKED_COMMENT, navBlock);
        String channelId = firstGroup(FallbackPatterns.BROWSE_UC, navBlock);
        String navUrl = firstGroup(FallbackPatterns.URL, navBlock);
        if (videoId.isEmpty() && !navUrl.isEmpty()) {
            videoId = extractQueryParam(navUrl, "v=");
        }
        if (linkedComment.isEmpty() && !navUrl.isEmpty()) {
            linkedComment = extractQueryParam(navUrl, "lc=");
        }
        String hideToken = firstGroup(FallbackPatterns.HIDE_TOKEN, block);
        if (msg.isEmpty() && videoId.isEmpty() && channelId.isEmpty()) {
            return null;
        }
        if (id.isEmpty()) {
            id = "n_" + Integer.toHexString(block.hashCode());
        }
        int flags = 0;
        Matcher rm = FallbackPatterns.READ_BOOL.matcher(block);
        if (rm.find() && "false".equals(rm.group(1))) {
            flags |= FLAG_UNREAD;
        }
        if (!linkedComment.isEmpty()) {
            flags |= FLAG_COMMENT;
        }
        String folded = TubeTubeRustBridge.foldText(msg);
        if (folded.contains("replied") || folded.contains("commented") || folded.contains("comment")
                || folded.contains("mentioned") || folded.contains("hearted") || folded.contains("liked your")
                || folded.contains("tra loi") || folded.contains("binh luan") || folded.contains("nhac den")
                || folded.contains("tha tim") || folded.contains("thich binh luan") || folded.contains("nhan xet")) {
            flags |= FLAG_COMMENT;
        }
        if (folded.contains("hearted") || folded.contains("mentioned")
                || folded.contains("tha tim") || folded.contains("nhac den")) {
            flags |= FLAG_HEART_OR_MENTION;
        }
        if (folded.contains("is live") || folded.contains("live now") || folded.contains("streaming")
                || folded.contains("premiere") || folded.contains("dang phat truc tiep")
                || folded.contains("phat truc tiep") || folded.contains("cong chieu")) {
            flags |= FLAG_LIVE;
        }
        if (navBlock.contains("\"reelWatchEndpoint\"") || navUrl.contains("/shorts/")
                || folded.contains("#shorts") || folded.contains("video ngan")) {
            flags |= FLAG_SHORTS;
        }
        if ((flags & FLAG_COMMENT) == 0 && NotificationFilterPolicy.isRecommendedOrSpamMessage(folded)) {
            flags |= FLAG_RECOMMENDED;
        }
        return new BellItem(id, msg, sentTime, avatar, thumb, videoId, linkedComment, channelId, hideToken, flags);
    }

    private static String extractTextSection(String src, String key) {
        String sub = extractObjectSection(src, key);
        if (sub.isEmpty()) return "";
        Matcher simple = FallbackPatterns.SIMPLE_TEXT.matcher(sub);
        if (simple.find()) {
            return unescapeJson(simple.group(1));
        }
        StringBuilder sb = new StringBuilder();
        Matcher runs = FallbackPatterns.RUN_TEXT.matcher(sub);
        while (runs.find()) {
            sb.append(unescapeJson(runs.group(1)));
        }
        return sb.toString();
    }

    private static String extractLastUrlSection(String src, String key) {
        String sub = extractObjectSection(src, key);
        if (sub.isEmpty()) return "";
        String last = "";
        Matcher m = FallbackPatterns.URL.matcher(sub);
        while (m.find()) {
            last = m.group(1);
        }
        return last;
    }

    private static String extractObjectSection(String src, String key) {
        int idx = src.indexOf(key);
        if (idx < 0) return "";
        int start = src.indexOf('{', idx + key.length());
        if (start < 0) return "";
        int end = findMatchingBrace(src, start);
        return end > start ? src.substring(start, end + 1) : "";
    }

    private static int findMatchingBrace(String s, int openIdx) {
        int depth = 0;
        boolean inStr = false;
        boolean esc = false;
        for (int i = openIdx; i < s.length(); i++) {
            char c = s.charAt(i);
            if (inStr) {
                if (esc) {
                    esc = false;
                } else if (c == '\\') {
                    esc = true;
                } else if (c == '"') {
                    inStr = false;
                }
            } else {
                if (c == '"') inStr = true;
                else if (c == '{') depth++;
                else if (c == '}') {
                    depth--;
                    if (depth == 0) return i;
                }
            }
        }
        return -1;
    }

    private static String firstGroup(Pattern p, String s) {
        if (s.isEmpty()) return "";
        Matcher m = p.matcher(s);
        return m.find() ? unescapeJson(m.group(1)) : "";
    }

    private static String extractQueryParam(String url, String keyEq) {
        int idx = url.indexOf(keyEq);
        while (idx >= 0) {
            if (idx == 0 || url.charAt(idx - 1) == '?' || url.charAt(idx - 1) == '&') {
                int start = idx + keyEq.length();
                int end = start;
                while (end < url.length() && url.charAt(end) != '&' && url.charAt(end) != '#') {
                    end++;
                }
                return url.substring(start, end);
            }
            idx = url.indexOf(keyEq, idx + 1);
        }
        return "";
    }

    private static String normalizeUrl(String url) {
        if (url == null) return "";
        return url.startsWith("//") ? "https:" + url : url;
    }

    private static String unescapeJson(String s) {
        if (s == null || s.indexOf('\\') < 0) return s != null ? s : "";
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length()) {
                char n = s.charAt(++i);
                switch (n) {
                    case '"': sb.append('"'); break;
                    case '\\': sb.append('\\'); break;
                    case '/': sb.append('/'); break;
                    case 'n': sb.append('\n'); break;
                    case 'r': sb.append('\r'); break;
                    case 't': sb.append('\t'); break;
                    case 'u':
                        if (i + 4 < s.length()) {
                            try {
                                sb.append((char) Integer.parseInt(s.substring(i + 1, i + 5), 16));
                                i += 4;
                            } catch (NumberFormatException ignored) {
                                sb.append('u');
                            }
                        }
                        break;
                    default: sb.append(n); break;
                }
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }
}

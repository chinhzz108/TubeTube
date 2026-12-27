package com.liskovsoft.smartyoutubetv2.mobile.ui.dialogs;

import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.liskovsoft.mediaserviceinterfaces.data.CommentItem;
import com.liskovsoft.sharedutils.okhttp.OkHttpManager;
import com.liskovsoft.smartyoutubetv2.mobile.nativecore.TubeTubeRustBridge;
import com.liskovsoft.youtubeapi.common.helpers.PostDataHelper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * Fetches YouTube comments sorted by Top or Newest via InnerTube {@code /youtubei/v1/next} and
 * extracts rich Pinned + Creator Heart badges for {@link MobileCommentsAdapter}.
 */
public final class MobileCommentsLoader {
    private static final String TAG = "MobileCommentsLoader";
    private static final Charset UTF_8 = Charset.forName("UTF-8");
    private static final int MAX_RESPONSE_BYTES = 6 * 1024 * 1024;
    private static final String URL_NEXT = "https://www.youtube.com/youtubei/v1/next?prettyPrint=false";
    private static final MediaType JSON = MediaType.parse("application/json; charset=utf-8");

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

    public static final class LoadedPage {
        @NonNull public final List<CommentItem> items;
        @NonNull public final Map<String, CommentSortPolicy.RichBadge> badges;
        @Nullable public final String nextToken;
        @Nullable public final String topToken;
        @Nullable public final String newestToken;

        LoadedPage(@NonNull List<CommentItem> items,
                   @NonNull Map<String, CommentSortPolicy.RichBadge> badges,
                   @Nullable String nextToken,
                   @Nullable String topToken,
                   @Nullable String newestToken) {
            this.items = items;
            this.badges = badges;
            this.nextToken = nextToken;
            this.topToken = topToken;
            this.newestToken = newestToken;
        }
    }

    public interface PageCallback {
        void onLoaded(@NonNull LoadedPage page);
        void onError(@NonNull String message);
    }

    public interface BadgesCallback {
        void onBadges(@NonNull Map<String, CommentSortPolicy.RichBadge> badges,
                      @Nullable String topToken,
                      @Nullable String newestToken);
    }

    private MobileCommentsLoader() {}

    /** Fetches sort tokens (Top / Newest) and rich Pinned/Heart badges for the first page. */
    public static void fetchSortTokensAndBadges(@NonNull String videoId, @NonNull BadgesCallback cb) {
        sIo.execute(() -> {
            try {
                byte[] nextBytes = executeNextBytes("\"videoId\":\"" + MobileCommentComposer.escapeJson(videoId) + "\"");
                String[] sortTokens = CommentSortPolicy.extractSortTokensBytes(nextBytes);
                Map<String, CommentSortPolicy.RichBadge> badges = new HashMap<>();
                if (sortTokens[0] != null) {
                    byte[] pageBytes = executeNextBytes("\"continuation\":\"" + MobileCommentComposer.escapeJson(sortTokens[0]) + "\"");
                    LoadedPage page = parseCommentsPageBytes(pageBytes, sortTokens[0], sortTokens[1]);
                    badges.putAll(page.badges);
                }
                final String topTok = sortTokens[0];
                final String newestTok = sortTokens[1];
                mainHandler().post(() -> cb.onBadges(badges, topTok, newestTok));
            } catch (Throwable t) {
                Log.d(TAG, "fetchSortTokensAndBadges skipped: " + t.getMessage());
            }
        });
    }

    /** Loads a page of comments using a sort or pagination continuation token. */
    public static void loadByToken(@NonNull String continuationToken,
                                   @Nullable String topToken,
                                   @Nullable String newestToken,
                                   @NonNull PageCallback cb) {
        sIo.execute(() -> {
            try {
                byte[] rawBytes = executeNextBytes("\"continuation\":\"" + MobileCommentComposer.escapeJson(continuationToken) + "\"");
                LoadedPage page = parseCommentsPageBytes(rawBytes, topToken, newestToken);
                mainHandler().post(() -> cb.onLoaded(page));
            } catch (Throwable t) {
                Log.w(TAG, "loadByToken failed: " + t.getMessage());
                mainHandler().post(() -> cb.onError(t.getMessage() != null ? t.getMessage() : "Error"));
            }
        });
    }

    @Nullable
    private static byte[] executeNextBytes(String innerFields) throws Exception {
        String bodyJson = PostDataHelper.createQueryWeb(innerFields);
        Request req = new Request.Builder()
                .url(URL_NEXT)
                .header("Content-Type", "application/json")
                .post(RequestBody.create(JSON, bodyJson))
                .build();
        OkHttpClient client = OkHttpManager.instance().getClient();
        try (Response resp = client.newCall(req).execute()) {
            ResponseBody body = resp.body();
            if (resp.isSuccessful() && body != null) {
                return readBoundedBytes(body.byteStream(), MAX_RESPONSE_BYTES);
            }
        }
        return null;
    }

    private static byte[] readBoundedBytes(InputStream is, int maxBytes) throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream(16384);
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

    @NonNull
    private static LoadedPage parseCommentsPageBytes(@Nullable byte[] rawBytes,
                                                     @Nullable String topToken,
                                                     @Nullable String newestToken) {
        if (rawBytes == null || rawBytes.length == 0) {
            return new LoadedPage(new ArrayList<>(), new HashMap<>(), null, topToken, newestToken);
        }
        if (TubeTubeRustBridge.isNativeLoaded()) {
            byte[] flat = TubeTubeRustBridge.parseCommentsPageJson(rawBytes);
            LoadedPage nativePage = decodeTtcmFlat(flat, topToken, newestToken);
            if (nativePage != null) {
                return nativePage;
            }
        }
        return parseCommentsPage(new String(rawBytes, UTF_8), topToken, newestToken);
    }

    /** Decodes Rust zero-DOM `TTCM` v1 binary response into items + badges with zero JSONObject GC. */
    @Nullable
    static LoadedPage decodeTtcmFlat(@Nullable byte[] flat,
                                     @Nullable String topToken,
                                     @Nullable String newestToken) {
        if (flat == null || flat.length < 13
                || flat[0] != 'T' || flat[1] != 'T' || flat[2] != 'C' || flat[3] != 'M'
                || flat[4] != 1) {
            return null;
        }
        int[] pos = new int[]{5};
        String nextToken = readString(flat, pos);
        if (nextToken != null && nextToken.isEmpty()) nextToken = null;
        if (pos[0] + 4 > flat.length) return null;
        int count = readIntLE(flat, pos[0]);
        pos[0] += 4;
        if (count < 0 || count > 20_000) return null;

        List<CommentItem> items = new ArrayList<>(count);
        Map<String, CommentSortPolicy.RichBadge> badges = new HashMap<>();
        for (int i = 0; i < count; i++) {
            if (pos[0] >= flat.length) break;
            int flags = flat[pos[0]++] & 0xFF;
            String id = readString(flat, pos);
            String msg = readString(flat, pos);
            String author = readString(flat, pos);
            String photo = readString(flat, pos);
            String date = readString(flat, pos);
            String likes = readString(flat, pos);
            String replies = readString(flat, pos);
            if (id == null || msg == null || author == null || photo == null
                    || date == null || likes == null || replies == null) {
                break;
            }
            ParsedComment pc = new ParsedComment(id, msg, author, photo, date, likes, replies);
            items.add(pc);
            if (flags != 0 && !id.isEmpty()) {
                mergeBadge(badges, id, new CommentSortPolicy.RichBadge((flags & 1) != 0, (flags & 2) != 0));
            }
        }
        if (pos[0] + 4 <= flat.length) {
            int extraCount = readIntLE(flat, pos[0]);
            pos[0] += 4;
            for (int i = 0; i < extraCount && pos[0] < flat.length; i++) {
                String id = readString(flat, pos);
                if (id == null || pos[0] >= flat.length) break;
                int flags = flat[pos[0]++] & 0xFF;
                if (flags != 0 && !id.isEmpty()) {
                    mergeBadge(badges, id, new CommentSortPolicy.RichBadge((flags & 1) != 0, (flags & 2) != 0));
                }
            }
        }
        return new LoadedPage(items, badges, nextToken, topToken, newestToken);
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

    @NonNull
    private static LoadedPage parseCommentsPage(@Nullable String raw,
                                                @Nullable String topToken,
                                                @Nullable String newestToken) {
        List<CommentItem> items = new ArrayList<>();
        Map<String, CommentSortPolicy.RichBadge> badges = new HashMap<>();
        String nextToken = null;
        if (TextUtils.isEmpty(raw)) {
            return new LoadedPage(items, badges, null, topToken, newestToken);
        }
        try {
            JSONObject root = new JSONObject(raw);
            // 1. Modern YouTube frameworkUpdates -> entityBatchUpdate -> mutations -> commentEntityPayload
            Map<String, CommentItem> payloadByKey = new HashMap<>();
            Map<String, CommentSortPolicy.RichBadge> toolbarBadgesByKey = new HashMap<>();
            JSONObject fu = root.optJSONObject("frameworkUpdates");
            JSONObject ebu = fu != null ? fu.optJSONObject("entityBatchUpdate") : null;
            JSONArray mutations = ebu != null ? ebu.optJSONArray("mutations") : null;
            if (mutations != null) {
                for (int i = 0; i < mutations.length(); i++) {
                    JSONObject mut = mutations.optJSONObject(i);
                    if (mut == null) continue;
                    String entityKey = mut.optString("entityKey", "");
                    JSONObject payload = mut.optJSONObject("payload");
                    if (payload == null) continue;
                    JSONObject cep = payload.optJSONObject("commentEntityPayload");
                    if (cep != null) {
                        ParsedComment pc = parseEntityPayload(cep);
                        if (pc != null) {
                            payloadByKey.put(entityKey, pc);
                            String toolbarKey = cep.optString("toolbar", "");
                            CommentSortPolicy.RichBadge b = CommentSortPolicy.detectBadges(cep.toString());
                            if (b.pinned || b.hearted) {
                                badges.put(pc.getId(), b);
                            }
                            if (!toolbarKey.isEmpty() && toolbarBadgesByKey.containsKey(toolbarKey)) {
                                mergeBadge(badges, pc.getId(), toolbarBadgesByKey.get(toolbarKey));
                            }
                        }
                    }
                    JSONObject toolbar = payload.optJSONObject("engagementToolbarStateEntityPayload");
                    if (toolbar != null) {
                        CommentSortPolicy.RichBadge b = CommentSortPolicy.detectBadges(toolbar.toString());
                        if (b.hearted) {
                            toolbarBadgesByKey.put(entityKey, b);
                        }
                    }
                }
            }

            // 2. Walk onResponseReceivedEndpoints to preserve exact server order + pinned badges + nextToken
            JSONArray endpoints = root.optJSONArray("onResponseReceivedEndpoints");
            if (endpoints != null) {
                for (int i = 0; i < endpoints.length(); i++) {
                    JSONObject ep = endpoints.optJSONObject(i);
                    if (ep == null) continue;
                    JSONObject action = ep.optJSONObject("reloadContinuationItemsCommand");
                    if (action == null) action = ep.optJSONObject("appendContinuationItemsAction");
                    if (action == null) continue;
                    JSONArray contItems = action.optJSONArray("continuationItems");
                    if (contItems == null) continue;
                    for (int j = 0; j < contItems.length(); j++) {
                        JSONObject ci = contItems.optJSONObject(j);
                        if (ci == null) continue;
                        JSONObject ctr = ci.optJSONObject("commentThreadRenderer");
                        if (ctr != null) {
                            String ctrStr = ctr.toString();
                            CommentSortPolicy.RichBadge ctrBadge = CommentSortPolicy.detectBadges(ctrStr);
                            JSONObject cvm = ctr.optJSONObject("commentViewModel");
                            if (cvm != null) {
                                JSONObject inner = cvm.optJSONObject("commentViewModel");
                                if (inner != null) {
                                    String key = inner.optString("commentKey", "");
                                    String cid = inner.optString("commentId", "");
                                    String toolbarKey = inner.optString("toolbarStateKey", "");
                                    CommentItem item = payloadByKey.get(key);
                                    if (item != null) {
                                        items.add(item);
                                        if (ctrBadge.pinned || ctrBadge.hearted) {
                                            mergeBadge(badges, item.getId(), ctrBadge);
                                        }
                                        if (!toolbarKey.isEmpty() && toolbarBadgesByKey.containsKey(toolbarKey)) {
                                            mergeBadge(badges, item.getId(), toolbarBadgesByKey.get(toolbarKey));
                                        }
                                    } else if (!cid.isEmpty() && (ctrBadge.pinned || ctrBadge.hearted)) {
                                        mergeBadge(badges, cid, ctrBadge);
                                    }
                                }
                            } else {
                                // Legacy commentRenderer format
                                JSONObject commentWrap = ctr.optJSONObject("comment");
                                JSONObject cr = commentWrap != null ? commentWrap.optJSONObject("commentRenderer") : null;
                                if (cr != null) {
                                    ParsedComment pc = parseLegacyRenderer(cr);
                                    if (pc != null) {
                                        items.add(pc);
                                        CommentSortPolicy.RichBadge b = CommentSortPolicy.detectBadges(cr.toString());
                                        if (b.pinned || b.hearted || ctrBadge.pinned || ctrBadge.hearted) {
                                            mergeBadge(badges, pc.getId(), new CommentSortPolicy.RichBadge(
                                                    b.pinned || ctrBadge.pinned, b.hearted || ctrBadge.hearted));
                                        }
                                    }
                                }
                            }
                        }
                        JSONObject contItem = ci.optJSONObject("continuationItemRenderer");
                        if (contItem != null) {
                            JSONObject ep2 = contItem.optJSONObject("continuationEndpoint");
                            JSONObject cmd = ep2 != null ? ep2.optJSONObject("continuationCommand") : null;
                            String tok = cmd != null ? cmd.optString("token", null) : null;
                            if (!TextUtils.isEmpty(tok)) {
                                nextToken = tok;
                            }
                        }
                    }
                }
            }
        } catch (Throwable t) {
            Log.d(TAG, "parseCommentsPage partial: " + t.getMessage());
        }
        return new LoadedPage(items, badges, nextToken, topToken, newestToken);
    }

    private static void mergeBadge(Map<String, CommentSortPolicy.RichBadge> map,
                                   @Nullable String id,
                                   @Nullable CommentSortPolicy.RichBadge add) {
        if (TextUtils.isEmpty(id) || add == null || (!add.pinned && !add.hearted)) return;
        CommentSortPolicy.RichBadge prev = map.get(id);
        if (prev == null) {
            map.put(id, add);
        } else {
            map.put(id, new CommentSortPolicy.RichBadge(prev.pinned || add.pinned, prev.hearted || add.hearted));
        }
    }

    @Nullable
    private static ParsedComment parseEntityPayload(JSONObject cep) {
        JSONObject props = cep.optJSONObject("properties");
        JSONObject author = cep.optJSONObject("author");
        JSONObject toolbar = cep.optJSONObject("toolbar");
        if (props == null) return null;
        String id = props.optString("commentId", "");
        JSONObject content = props.optJSONObject("content");
        String text = content != null ? content.optString("content", "") : "";
        String date = props.optString("publishedTime", "");
        String authorName = author != null ? author.optString("displayName", "") : "";
        String avatar = author != null ? author.optString("avatarThumbnailUrl", "") : "";
        String likes = toolbar != null ? toolbar.optString("likeCountNotliked", "") : "";
        String replies = toolbar != null ? toolbar.optString("replyCount", "") : "";
        if (TextUtils.isEmpty(text) && TextUtils.isEmpty(authorName)) return null;
        return new ParsedComment(id, text, authorName, avatar, date, likes, replies);
    }

    @Nullable
    private static ParsedComment parseLegacyRenderer(JSONObject cr) {
        String id = cr.optString("commentId", "");
        String text = extractText(cr.optJSONObject("contentText"));
        String authorName = extractText(cr.optJSONObject("authorText"));
        String date = extractText(cr.optJSONObject("publishedTimeText"));
        String likes = extractText(cr.optJSONObject("voteCount"));
        String avatar = "";
        JSONObject thumb = cr.optJSONObject("authorThumbnail");
        JSONArray thumbs = thumb != null ? thumb.optJSONArray("thumbnails") : null;
        if (thumbs != null && thumbs.length() > 0) {
            JSONObject t0 = thumbs.optJSONObject(thumbs.length() - 1);
            if (t0 != null) avatar = t0.optString("url", "");
        }
        if (TextUtils.isEmpty(text) && TextUtils.isEmpty(authorName)) return null;
        return new ParsedComment(id, text, authorName, avatar, date, likes, "");
    }

    private static String extractText(@Nullable JSONObject obj) {
        if (obj == null) return "";
        String simple = obj.optString("simpleText", "");
        if (!simple.isEmpty()) return simple;
        JSONArray runs = obj.optJSONArray("runs");
        if (runs == null) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < runs.length(); i++) {
            JSONObject r = runs.optJSONObject(i);
            if (r != null) sb.append(r.optString("text", ""));
        }
        return sb.toString();
    }

    private static final class ParsedComment implements CommentItem {
        private final String mId;
        private final String mMessage;
        private final String mAuthorName;
        private final String mAuthorPhoto;
        private final String mPublishedDate;
        private final String mLikeCount;
        private final String mReplyCount;

        ParsedComment(String id, String message, String authorName, String authorPhoto,
                      String publishedDate, String likeCount, String replyCount) {
            mId = id;
            mMessage = message;
            mAuthorName = authorName;
            mAuthorPhoto = authorPhoto;
            mPublishedDate = publishedDate;
            mLikeCount = likeCount;
            mReplyCount = replyCount;
        }

        @Override public String getId() { return mId; }
        @Override public String getMessage() { return mMessage; }
        @Override public String getAuthorName() { return mAuthorName; }
        @Override public String getAuthorPhoto() { return mAuthorPhoto; }
        @Override public String getPublishedDate() { return mPublishedDate; }
        @Override public String getNestedCommentsKey() { return null; }
        @Override public boolean isLiked() { return false; }
        @Override public String getLikeCount() { return mLikeCount; }
        @Override public String getReplyCount() { return mReplyCount; }
        @Override public boolean isEmpty() { return true; }
    }
}

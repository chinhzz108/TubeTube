package com.liskovsoft.smartyoutubetv2.mobile.ui.playback;

import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.liskovsoft.mediaserviceinterfaces.oauth.Account;
import com.liskovsoft.sharedutils.okhttp.OkHttpManager;
import com.liskovsoft.smartyoutubetv2.mobile.nativecore.TubeTubeRustBridge;
import com.liskovsoft.smartyoutubetv2.mobile.ui.dialogs.MobileCommentComposer;
import com.liskovsoft.youtubeapi.common.helpers.PostDataHelper;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * Authenticated YouTube Live Chat message sender via InnerTube `/youtubei/v1/live_chat/send_message`.
 * Reuses {@link MobileCommentComposer}'s cached OAuth Bearer token + automatic 401 refresh and
 * extracts `sendLiveChatMessageEndpoint.params` via TubeTube's zero-DOM Rust scanner.
 */
public final class MobileLiveChatSender {
    private static final String TAG = "LiveChatSender";
    private static final Charset UTF_8 = Charset.forName("UTF-8");
    private static final int MAX_RESPONSE_BYTES = 4 * 1024 * 1024;
    private static final String URL_NEXT = "https://www.youtube.com/youtubei/v1/next?prettyPrint=false";
    private static final String URL_GET_CHAT = "https://www.youtube.com/youtubei/v1/live_chat/get_live_chat?prettyPrint=false";
    private static final String URL_SEND_CHAT = "https://www.youtube.com/youtubei/v1/live_chat/send_message?prettyPrint=false";
    private static final MediaType JSON = MediaType.parse("application/json; charset=utf-8");

    private static final ExecutorService sIo = Executors.newSingleThreadExecutor();
    private static volatile Handler sMain;
    private static final Map<String, String> sSendParamsCache = new ConcurrentHashMap<>();
    private static final AtomicInteger sMsgSeq = new AtomicInteger(1);

    private static Handler mainHandler() {
        Handler h = sMain;
        if (h == null) {
            h = new Handler(Looper.getMainLooper());
            sMain = h;
        }
        return h;
    }

    interface Callback {
        void onSent(@NonNull LiveChatMessage optimistic);
        void onError(@NonNull String message, boolean needSignIn);
    }

    private MobileLiveChatSender() {}

    /** Releases cached stream send-params under background memory trim or account change. */
    public static void trimMemory() {
        sSendParamsCache.clear();
    }

    static void send(@NonNull String videoId, @NonNull String rawText, @NonNull Callback cb) {
        final String text = rawText.trim();
        if (TextUtils.isEmpty(text)) {
            return;
        }
        if (!MobileCommentComposer.isSignedIn()) {
            cb.onError("Sign in to send live chat messages", true);
            return;
        }
        final Account account = MobileCommentComposer.getCurrentAccount();
        sIo.execute(() -> {
            try {
                String auth = MobileCommentComposer.obtainAuthHeaderForActiveAccount(false);
                if (TextUtils.isEmpty(auth)) {
                    mainHandler().post(() -> cb.onError("Session expired. Sign in again.", true));
                    return;
                }
                String pageId = MobileCommentComposer.getActivePageId();
                String cacheKey = buildCacheKey(account, pageId, videoId);
                String sendParams = resolveSendParams(cacheKey, videoId, auth, pageId);
                if (TextUtils.isEmpty(sendParams)) {
                    mainHandler().post(() -> cb.onError("Live chat sending is unavailable on this stream.", false));
                    return;
                }
                int code = postMessage(sendParams, text, auth, pageId, false);
                if (code == 401) {
                    sSendParamsCache.remove(cacheKey);
                    String fresh = MobileCommentComposer.obtainAuthHeaderForActiveAccount(true);
                    if (!TextUtils.isEmpty(fresh)) {
                        auth = fresh;
                        String refreshed = resolveSendParams(cacheKey, videoId, auth, pageId);
                        if (!TextUtils.isEmpty(refreshed)) {
                            sendParams = refreshed;
                        }
                        code = postMessage(sendParams, text, auth, pageId, false);
                    }
                }
                if (code == 400 || code == 403) {
                    sSendParamsCache.remove(cacheKey);
                    String refreshed = resolveSendParams(cacheKey, videoId, auth, pageId);
                    if (!TextUtils.isEmpty(refreshed)) {
                        sendParams = refreshed;
                    }
                    int alt = postMessage(sendParams, text, auth, pageId, true);
                    if (alt >= 200 && alt < 300) {
                        code = alt;
                    }
                }
                if (code >= 200 && code < 300) {
                    String author = account != null && !TextUtils.isEmpty(account.getName())
                            ? account.getName() : "You";
                    String avatar = account != null ? account.getAvatarImageUrl() : null;
                    LiveChatMessage msg = new LiveChatMessage(
                            "local_chat_" + System.currentTimeMillis() + "_" + sMsgSeq.incrementAndGet(),
                            author, text, avatar);
                    mainHandler().post(() -> cb.onSent(msg));
                } else {
                    final int http = code;
                    mainHandler().post(() -> cb.onError("Failed to send message (HTTP " + http + ")", http == 401));
                }
            } catch (Throwable t) {
                Log.w(TAG, "send failed: " + t.getMessage());
                mainHandler().post(() -> cb.onError("Couldn't send chat message.", false));
            }
        });
    }

    private static String buildCacheKey(@Nullable Account account, @Nullable String pageId, String videoId) {
        String accName = account != null && account.getName() != null ? account.getName() : "";
        return accName + "|" + (pageId != null ? pageId : "") + "|" + videoId;
    }

    @Nullable
    private static String resolveSendParams(String cacheKey, String videoId, String auth, @Nullable String pageId) {
        String cached = sSendParamsCache.get(cacheKey);
        if (!TextUtils.isEmpty(cached)) {
            return cached;
        }
        try {
            byte[] nextBytes = executeAuthed(URL_NEXT,
                    PostDataHelper.createQueryWeb("\"videoId\":\"" + escapeJson(videoId) + "\""),
                    auth, pageId);
            if (nextBytes == null || nextBytes.length == 0) {
                return null;
            }
            String direct = extractSendParamsFromBytes(nextBytes);
            if (!TextUtils.isEmpty(direct)) {
                cacheParams(cacheKey, direct);
                return direct;
            }
            String chatCont = extractLiveChatContinuation(nextBytes);
            if (!TextUtils.isEmpty(chatCont)) {
                byte[] chatBytes = executeAuthed(URL_GET_CHAT,
                        PostDataHelper.createQueryWeb("\"continuation\":\"" + escapeJson(chatCont) + "\""),
                        auth, pageId);
                if (chatBytes != null && chatBytes.length > 0) {
                    String p = extractSendParamsFromBytes(chatBytes);
                    if (!TextUtils.isEmpty(p)) {
                        cacheParams(cacheKey, p);
                        return p;
                    }
                }
            }
        } catch (Throwable t) {
            Log.d(TAG, "resolveSendParams error: " + t.getMessage());
        }
        return null;
    }

    private static void cacheParams(String cacheKey, String params) {
        if (sSendParamsCache.size() >= 32) {
            sSendParamsCache.clear();
        }
        sSendParamsCache.put(cacheKey, params);
    }

    /** Extracts `sendLiveChatMessageEndpoint.params` cleanly without allocating a full UTF-16 JSON String. */
    @Nullable
    static String extractSendParamsFromBytes(@Nullable byte[] rawBytes) {
        if (rawBytes == null || rawBytes.length == 0) {
            return null;
        }
        int idx = indexOfAscii(rawBytes, "sendLiveChatMessageEndpoint");
        if (idx < 0) {
            return null;
        }
        int len = Math.min(rawBytes.length - idx, 1_024);
        if (TubeTubeRustBridge.isNativeLoaded()) {
            byte[] slice = new byte[len];
            System.arraycopy(rawBytes, idx, slice, 0, len);
            String nativeVal = TubeTubeRustBridge.extractJsonStringField(slice, "params");
            if (!TextUtils.isEmpty(nativeVal)) {
                return nativeVal;
            }
        }
        return extractSimpleString(new String(rawBytes, idx, len, UTF_8), "params");
    }

    @Nullable
    private static String extractLiveChatContinuation(@NonNull byte[] nextBytes) {
        int idx = indexOfAscii(nextBytes, "liveChatRenderer");
        if (idx < 0) {
            return null;
        }
        int len = Math.min(nextBytes.length - idx, 4_096);
        if (TubeTubeRustBridge.isNativeLoaded()) {
            byte[] slice = new byte[len];
            System.arraycopy(nextBytes, idx, slice, 0, len);
            String nativeVal = TubeTubeRustBridge.extractJsonStringField(slice, "continuation");
            if (!TextUtils.isEmpty(nativeVal)) {
                return nativeVal;
            }
        }
        return extractSimpleString(new String(nextBytes, idx, len, UTF_8), "continuation");
    }

    private static int indexOfAscii(byte[] hay, String needle) {
        int nLen = needle.length();
        if (hay == null || hay.length < nLen) return -1;
        byte first = (byte) needle.charAt(0);
        int limit = hay.length - nLen;
        for (int i = 0; i <= limit; i++) {
            if (hay[i] == first) {
                boolean match = true;
                for (int j = 1; j < nLen; j++) {
                    if (hay[i + j] != (byte) needle.charAt(j)) {
                        match = false;
                        break;
                    }
                }
                if (match) return i;
            }
        }
        return -1;
    }

    @Nullable
    private static String extractSimpleString(String s, String key) {
        String needle = "\"" + key + "\"";
        int k = s.indexOf(needle);
        if (k < 0) return null;
        int colon = s.indexOf(':', k + needle.length());
        if (colon < 0) return null;
        int q1 = s.indexOf('"', colon + 1);
        if (q1 < 0) return null;
        int q2 = s.indexOf('"', q1 + 1);
        return q2 > q1 ? s.substring(q1 + 1, q2) : null;
    }

    private static int postMessage(String params, String text, String auth, @Nullable String pageId,
                                   boolean useAndroidContext) throws Exception {
        String clientMsgId = "tt_" + System.currentTimeMillis() + "_" + sMsgSeq.incrementAndGet();
        String inner = "\"params\":\"" + escapeJson(params)
                + "\",\"clientMessageId\":\"" + clientMsgId
                + "\",\"richMessage\":{\"textSegments\":[{\"text\":\"" + escapeJson(text) + "\"}]}";
        String body = useAndroidContext
                ? PostDataHelper.createQueryAndroid(inner)
                : PostDataHelper.createQueryWeb(inner);
        Request.Builder rb = new Request.Builder()
                .url(URL_SEND_CHAT)
                .header("Content-Type", "application/json")
                .header("Authorization", auth)
                .post(RequestBody.create(JSON, body));
        if (!TextUtils.isEmpty(pageId)) {
            rb.header("X-Goog-Pageid", pageId);
        }
        OkHttpClient client = OkHttpManager.instance().getClient();
        try (Response resp = client.newCall(rb.build()).execute()) {
            return resp.code();
        }
    }

    @Nullable
    private static byte[] executeAuthed(String url, String bodyJson, String auth, @Nullable String pageId) throws Exception {
        Request.Builder rb = new Request.Builder()
                .url(url)
                .header("Content-Type", "application/json")
                .header("Authorization", auth)
                .post(RequestBody.create(JSON, bodyJson));
        if (!TextUtils.isEmpty(pageId)) {
            rb.header("X-Goog-Pageid", pageId);
        }
        OkHttpClient client = OkHttpManager.instance().getClient();
        try (Response resp = client.newCall(rb.build()).execute()) {
            ResponseBody body = resp.body();
            if (!resp.isSuccessful() || body == null) {
                return null;
            }
            return readBoundedBytes(body.byteStream(), MAX_RESPONSE_BYTES);
        }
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
            if (total >= maxBytes) {
                break;
            }
        }
        return bos.toByteArray();
    }

    private static String escapeJson(String input) {
        if (input == null) return "";
        StringBuilder sb = new StringBuilder(input.length() + 16);
        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            switch (c) {
                case '"': sb.append("\\\""); break;
                case '\\': sb.append("\\\\"); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                case '\t': sb.append("\\t"); break;
                default: sb.append(c); break;
            }
        }
        return sb.toString();
    }
}

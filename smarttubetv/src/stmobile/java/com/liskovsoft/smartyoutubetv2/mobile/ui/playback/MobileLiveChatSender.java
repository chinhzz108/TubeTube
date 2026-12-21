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
final class MobileLiveChatSender {
    private static final String TAG = "LiveChatSender";
    private static final Charset UTF_8 = Charset.forName("UTF-8");
    private static final String URL_NEXT = "https://www.youtube.com/youtubei/v1/next?prettyPrint=false";
    private static final String URL_GET_CHAT = "https://www.youtube.com/youtubei/v1/live_chat/get_live_chat?prettyPrint=false";
    private static final String URL_SEND_CHAT = "https://www.youtube.com/youtubei/v1/live_chat/send_message?prettyPrint=false";
    private static final MediaType JSON = MediaType.parse("application/json; charset=utf-8");

    private static final ExecutorService sIo = Executors.newSingleThreadExecutor();
    private static final Handler sMain = new Handler(Looper.getMainLooper());
    private static final Map<String, String> sSendParamsCache = new ConcurrentHashMap<>();
    private static final AtomicInteger sMsgSeq = new AtomicInteger(1);

    interface Callback {
        void onSent(@NonNull LiveChatMessage optimistic);
        void onError(@NonNull String message, boolean needSignIn);
    }

    private MobileLiveChatSender() {}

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
                    sMain.post(() -> cb.onError("Session expired. Sign in again.", true));
                    return;
                }
                String pageId = MobileCommentComposer.getActivePageId();
                String sendParams = resolveSendParams(videoId, auth, pageId);
                if (TextUtils.isEmpty(sendParams)) {
                    sMain.post(() -> cb.onError("Live chat sending is unavailable on this stream.", false));
                    return;
                }
                int code = postMessage(sendParams, text, auth, pageId, false);
                if (code == 401) {
                    String fresh = MobileCommentComposer.obtainAuthHeaderForActiveAccount(true);
                    if (!TextUtils.isEmpty(fresh)) {
                        auth = fresh;
                        code = postMessage(sendParams, text, auth, pageId, false);
                    }
                }
                if (code == 400 || code == 403) {
                    sSendParamsCache.remove(videoId);
                    String refreshed = resolveSendParams(videoId, auth, pageId);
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
                    sMain.post(() -> cb.onSent(msg));
                } else {
                    final int http = code;
                    sMain.post(() -> cb.onError("Failed to send message (HTTP " + http + ")", http == 401));
                }
            } catch (Throwable t) {
                Log.w(TAG, "send failed: " + t.getMessage());
                sMain.post(() -> cb.onError("Couldn't send chat message.", false));
            }
        });
    }

    @Nullable
    private static String resolveSendParams(String videoId, String auth, @Nullable String pageId) {
        String cached = sSendParamsCache.get(videoId);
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
                cacheParams(videoId, direct);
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
                        cacheParams(videoId, p);
                        return p;
                    }
                }
            }
        } catch (Throwable t) {
            Log.d(TAG, "resolveSendParams error: " + t.getMessage());
        }
        return null;
    }

    private static void cacheParams(String videoId, String params) {
        if (sSendParamsCache.size() >= 32) {
            sSendParamsCache.clear();
        }
        sSendParamsCache.put(videoId, params);
    }

    /** Extracts `sendLiveChatMessageEndpoint.params` cleanly without full JSON DOM parsing. */
    @Nullable
    static String extractSendParamsFromBytes(@Nullable byte[] rawBytes) {
        if (rawBytes == null || rawBytes.length == 0) {
            return null;
        }
        String s = new String(rawBytes, UTF_8);
        int idx = s.indexOf("sendLiveChatMessageEndpoint");
        if (idx < 0) {
            return null;
        }
        String slice = s.substring(idx, Math.min(s.length(), idx + 1_024));
        if (TubeTubeRustBridge.isNativeLoaded()) {
            String nativeVal = TubeTubeRustBridge.extractJsonStringField(slice.getBytes(UTF_8), "params");
            if (!TextUtils.isEmpty(nativeVal)) {
                return nativeVal;
            }
        }
        return extractSimpleString(slice, "params");
    }

    @Nullable
    private static String extractLiveChatContinuation(@NonNull byte[] nextBytes) {
        String s = new String(nextBytes, UTF_8);
        int idx = s.indexOf("liveChatRenderer");
        if (idx < 0) {
            return null;
        }
        String slice = s.substring(idx, Math.min(s.length(), idx + 4_096));
        if (TubeTubeRustBridge.isNativeLoaded()) {
            String nativeVal = TubeTubeRustBridge.extractJsonStringField(slice.getBytes(UTF_8), "continuation");
            if (!TextUtils.isEmpty(nativeVal)) {
                return nativeVal;
            }
        }
        return extractSimpleString(slice, "continuation");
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
            return resp.isSuccessful() && body != null ? body.bytes() : null;
        }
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

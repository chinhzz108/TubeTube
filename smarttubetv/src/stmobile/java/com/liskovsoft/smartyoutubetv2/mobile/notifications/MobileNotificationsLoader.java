package com.liskovsoft.smartyoutubetv2.mobile.notifications;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.liskovsoft.sharedutils.okhttp.OkHttpManager;
import com.liskovsoft.smartyoutubetv2.mobile.ui.dialogs.MobileCommentComposer;
import com.liskovsoft.smartyoutubetv2.mobile.ui.prefs.MobileNotificationPrefs;
import com.liskovsoft.youtubeapi.common.helpers.PostDataHelper;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * Authenticated YouTube Bell Notifications inbox loader.
 *
 * Fetches real YouTube notifications (new uploads from bell channels, comment replies, comment
 * likes/hearts, mentions, live alerts) using TubeTube's OAuth Bearer token + Brand Account
 * {@code X-Goog-Pageid} with automatic 401 refresh and a resilient 3-endpoint InnerTube cascade:
 * <ol>
 *   <li>{@code /youtubei/v1/browse} ({@code browseId: "FEnotifications_inbox"}, ANDROID client)</li>
 *   <li>{@code /youtubei/v1/notification/get_notification_menu} (WEB client)</li>
 *   <li>{@code /youtubei/v1/notification/get_notification_menu} (ANDROID client)</li>
 * </ol>
 * Decodes all payloads in zero-DOM native Rust ({@link MobileNotificationsParser}) and falls back
 * smoothly to locally polled subscription uploads formatted as Bell notifications if offline or
 * if an OAuth scope restricts the inbox endpoint.
 */
public final class MobileNotificationsLoader {
    private static final String TAG = "TubeTubeBellInbox";
    private static final int MAX_RESPONSE_BYTES = 6 * 1024 * 1024;
    private static final String URL_BROWSE = "https://www.youtube.com/youtubei/v1/browse?prettyPrint=false";
    private static final String URL_NOTIF_MENU = "https://www.youtube.com/youtubei/v1/notification/get_notification_menu?prettyPrint=false";
    private static final String URL_UNSEEN_COUNT = "https://www.youtube.com/youtubei/v1/notification/get_unseen_count?prettyPrint=false";
    private static final String URL_RECORD_INTERACTION = "https://www.youtube.com/youtubei/v1/notification/record_interactions?prettyPrint=false";
    private static final MediaType JSON = MediaType.parse("application/json; charset=utf-8");

    private static final ExecutorService sIo = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "TubeTube-BellInbox");
        t.setDaemon(true);
        return t;
    });
    private static volatile Handler sMain;

    private static Handler mainHandler() {
        Handler h = sMain;
        if (h == null) {
            h = new Handler(Looper.getMainLooper());
            sMain = h;
        }
        return h;
    }

    public static final class InboxResult {
        @NonNull public final List<MobileNotificationsParser.BellItem> items;
        @Nullable public final String nextToken;
        @Nullable public final String markSeenToken;
        public final boolean fromYouTubeBell;

        InboxResult(@NonNull List<MobileNotificationsParser.BellItem> items,
                    @Nullable String nextToken,
                    @Nullable String markSeenToken,
                    boolean fromYouTubeBell) {
            this.items = items;
            this.nextToken = nextToken;
            this.markSeenToken = markSeenToken;
            this.fromYouTubeBell = fromYouTubeBell;
        }
    }

    public interface InboxCallback {
        void onLoaded(@NonNull InboxResult result);
    }

    public interface UnseenCallback {
        void onUnseenCount(int unseenCount);
    }

    private MobileNotificationsLoader() {}

    /** Loads the authenticated YouTube Bell Notifications inbox asynchronously (or next page). */
    public static void loadInboxAsync(@NonNull Context context,
                                      @Nullable String continuationToken,
                                      @NonNull InboxCallback cb) {
        final Context app = context.getApplicationContext();
        final boolean vietnamese = isVietnamese(app);
        sIo.execute(() -> {
            InboxResult result = fetchInboxSync(app, continuationToken, vietnamese);
            mainHandler().post(() -> cb.onLoaded(result));
        });
    }

    /** Synchronous inbox fetch (for WorkManager background poll and worker threads). */
    @NonNull
    public static InboxResult fetchInboxSync(@NonNull Context app,
                                             @Nullable String continuationToken,
                                             boolean vietnamese) {
        if (MobileCommentComposer.isSignedIn()) {
            try {
                String auth = MobileCommentComposer.obtainAuthHeaderForActiveAccount(false);
                String pageId = MobileCommentComposer.getActivePageId();
                if (!TextUtils.isEmpty(auth)) {
                    MobileNotificationsParser.ParsedPage page = executeCascade(continuationToken, auth, pageId);
                    if (page != null) {
                        // Even an empty HTTP 200 Bell inbox is authoritative (the user simply has
                        // 0 Bell notifications): never dump non-bell Subscriptions over an empty inbox!
                        return new InboxResult(page.items, page.nextToken, page.markSeenToken, true);
                    }
                }
            } catch (Throwable t) {
                Log.w(TAG, "YouTube Bell inbox fetch error: " + t.getMessage());
            }
        }
        // Fallback: only adapt local polled uploads when the user explicitly opted into
        // "All subscriptions" mode (never flood Bell-Only / Comments-Only users with non-bell videos).
        if (TextUtils.isEmpty(continuationToken)
                && MobileNotificationPrefs.getMode(app) == MobileNotificationPrefs.MODE_ALL_SUBSCRIPTIONS) {
            List<MobileNotificationsParser.BellItem> adapted =
                    MobileNotificationsParser.adaptLocalUploads(MobileNotificationPrefs.getHistory(app), vietnamese);
            return new InboxResult(adapted, null, null, false);
        }
        return new InboxResult(Collections.emptyList(), null, null, false);
    }

    /** Queries `/youtubei/v1/notification/get_unseen_count` for the real top-bar Bell unread badge. */
    public static void fetchUnseenCountAsync(@NonNull UnseenCallback cb) {
        if (!MobileCommentComposer.isSignedIn()) {
            mainHandler().post(() -> cb.onUnseenCount(-1));
            return;
        }
        sIo.execute(() -> {
            int count = -1;
            try {
                String auth = MobileCommentComposer.obtainAuthHeaderForActiveAccount(false);
                String pageId = MobileCommentComposer.getActivePageId();
                if (!TextUtils.isEmpty(auth)) {
                    HttpBytes resp = postAuthed(URL_UNSEEN_COUNT, PostDataHelper.createQueryAndroid(""), auth, pageId);
                    if (resp.code == 401) {
                        String fresh = MobileCommentComposer.obtainAuthHeaderForActiveAccount(true);
                        if (!TextUtils.isEmpty(fresh)) {
                            auth = fresh;
                            resp = postAuthed(URL_UNSEEN_COUNT, PostDataHelper.createQueryAndroid(""), auth, pageId);
                        }
                    }
                    if (resp.ok && resp.bytes != null) {
                        count = MobileNotificationsParser.parseUnseenCount(resp.bytes);
                    }
                    if (count < 0) {
                        HttpBytes webResp = postAuthed(URL_UNSEEN_COUNT, PostDataHelper.createQueryWeb(""), auth, pageId);
                        if (webResp.ok && webResp.bytes != null) {
                            count = MobileNotificationsParser.parseUnseenCount(webResp.bytes);
                        }
                    }
                }
            } catch (Throwable t) {
                Log.d(TAG, "fetchUnseenCount skipped: " + t.getMessage());
            }
            final int finalCount = count;
            mainHandler().post(() -> cb.onUnseenCount(finalCount));
        });
    }

    /** Sends a YouTube notification interaction token (hide notification or mark inbox seen). */
    public static void recordInteractionAsync(@Nullable String serializedToken) {
        if (TextUtils.isEmpty(serializedToken) || !MobileCommentComposer.isSignedIn()) {
            return;
        }
        sIo.execute(() -> {
            try {
                String auth = MobileCommentComposer.obtainAuthHeaderForActiveAccount(false);
                String pageId = MobileCommentComposer.getActivePageId();
                if (TextUtils.isEmpty(auth)) return;
                String fields = "\"serializedRecordNotificationInteractionsRequest\":\"" + escapeJson(serializedToken) + "\"";
                HttpBytes resp = postAuthed(URL_RECORD_INTERACTION, PostDataHelper.createQueryAndroid(fields), auth, pageId);
                if (resp.code == 401) {
                    String fresh = MobileCommentComposer.obtainAuthHeaderForActiveAccount(true);
                    if (!TextUtils.isEmpty(fresh)) {
                        auth = fresh;
                        resp = postAuthed(URL_RECORD_INTERACTION, PostDataHelper.createQueryAndroid(fields), auth, pageId);
                    }
                }
                if (!resp.ok) {
                    postAuthed(URL_RECORD_INTERACTION, PostDataHelper.createQueryWeb(fields), auth, pageId);
                }
            } catch (Throwable t) {
                Log.d(TAG, "recordInteraction skipped: " + t.getMessage());
            }
        });
    }

    @Nullable
    private static MobileNotificationsParser.ParsedPage executeCascade(
            @Nullable String continuationToken, String auth, @Nullable String pageId) throws Exception {
        boolean hasCont = !TextUtils.isEmpty(continuationToken);
        String browseFields = hasCont
                ? ("\"continuation\":\"" + escapeJson(continuationToken) + "\"")
                : "\"browseId\":\"FEnotifications_inbox\"";
        String menuFields = hasCont
                ? ("\"ctoken\":\"" + escapeJson(continuationToken) + "\"")
                : "\"notificationsMenuRequestType\":\"NOTIFICATIONS_MENU_REQUEST_TYPE_INBOX\"";

        MobileNotificationsParser.ParsedPage emptySuccess = null;

        // 1. Primary: Android mobile full notifications inbox (`FEnotifications_inbox`).
        HttpBytes r1 = postAuthed(URL_BROWSE, PostDataHelper.createQueryAndroid(browseFields), auth, pageId);
        if (r1.code == 401) {
            String fresh = MobileCommentComposer.obtainAuthHeaderForActiveAccount(true);
            if (!TextUtils.isEmpty(fresh)) {
                auth = fresh;
                r1 = postAuthed(URL_BROWSE, PostDataHelper.createQueryAndroid(browseFields), auth, pageId);
            }
        }
        if (r1.ok && r1.bytes != null) {
            MobileNotificationsParser.ParsedPage p1 = MobileNotificationsParser.parseBytes(r1.bytes);
            if (!p1.items.isEmpty()) {
                return p1;
            }
            emptySuccess = p1;
        }

        // 2. Fallback: Web Bell menu (`get_notification_menu`).
        HttpBytes r2 = postAuthed(URL_NOTIF_MENU, PostDataHelper.createQueryWeb(menuFields), auth, pageId);
        if (r2.ok && r2.bytes != null) {
            MobileNotificationsParser.ParsedPage p2 = MobileNotificationsParser.parseBytes(r2.bytes);
            if (!p2.items.isEmpty()) {
                return p2;
            }
            if (emptySuccess == null) emptySuccess = p2;
        }

        // 3. Fallback: Android Bell menu (`get_notification_menu`).
        HttpBytes r3 = postAuthed(URL_NOTIF_MENU, PostDataHelper.createQueryAndroid(menuFields), auth, pageId);
        if (r3.ok && r3.bytes != null) {
            MobileNotificationsParser.ParsedPage p3 = MobileNotificationsParser.parseBytes(r3.bytes);
            if (!p3.items.isEmpty()) {
                return p3;
            }
            if (emptySuccess == null) emptySuccess = p3;
        }
        return emptySuccess;
    }

    private static final class HttpBytes {
        final boolean ok;
        final int code;
        @Nullable final byte[] bytes;

        HttpBytes(boolean ok, int code, @Nullable byte[] bytes) {
            this.ok = ok;
            this.code = code;
            this.bytes = bytes;
        }
    }

    private static HttpBytes postAuthed(String url, String bodyJson, String auth, @Nullable String pageId) throws Exception {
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
                return new HttpBytes(false, resp.code(), null);
            }
            return new HttpBytes(true, resp.code(), readBoundedBytes(body.byteStream(), MAX_RESPONSE_BYTES));
        }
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

    public static boolean isVietnamese(@Nullable Context ctx) {
        if (ctx == null) return false;
        Locale loc = ctx.getResources().getConfiguration().locale;
        return loc != null && "vi".equalsIgnoreCase(loc.getLanguage());
    }

    private static String escapeJson(String s) {
        if (s == null) return "";
        StringBuilder sb = new StringBuilder(s.length() + 8);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '\\': sb.append("\\\\"); break;
                case '"': sb.append("\\\""); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                case '\t': sb.append("\\t"); break;
                default:
                    if (c < 0x20) {
                        sb.append(String.format(Locale.US, "\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
            }
        }
        return sb.toString();
    }
}

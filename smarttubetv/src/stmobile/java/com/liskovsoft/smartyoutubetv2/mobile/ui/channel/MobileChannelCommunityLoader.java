package com.liskovsoft.smartyoutubetv2.mobile.ui.channel;

import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.liskovsoft.sharedutils.okhttp.OkHttpManager;
import com.liskovsoft.youtubeapi.common.helpers.PostDataHelper;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * Fetches YouTube Channel Community Posts via InnerTube `/youtubei/v1/browse` and decodes them
 * through TubeTube's zero-DOM Rust parser ({@link ChannelCommunityParser}).
 */
final class MobileChannelCommunityLoader {
    private static final String TAG = "ChannelPostsLoader";
    private static final int MAX_RESPONSE_BYTES = 6 * 1024 * 1024;
    private static final String URL_BROWSE = "https://www.youtube.com/youtubei/v1/browse?prettyPrint=false";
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

    interface Callback {
        void onLoaded(@NonNull ChannelCommunityParser.ParsedPage page);
        void onError();
    }

    private MobileChannelCommunityLoader() {}

    static void load(@NonNull String channelId, @Nullable String continuationToken, @NonNull Callback cb) {
        sIo.execute(() -> {
            try {
                String fields;
                if (!TextUtils.isEmpty(continuationToken)) {
                    fields = "\"continuation\":\"" + escape(continuationToken) + "\"";
                } else {
                    fields = "\"browseId\":\"" + escape(channelId)
                            + "\",\"params\":\"" + ChannelTabsPolicy.PARAMS_POSTS + "\"";
                }
                String bodyJson = PostDataHelper.createQueryWeb(fields);
                Request req = new Request.Builder()
                        .url(URL_BROWSE)
                        .header("Content-Type", "application/json")
                        .post(RequestBody.create(JSON, bodyJson))
                        .build();
                OkHttpClient client = OkHttpManager.instance().getClient();
                try (Response resp = client.newCall(req).execute()) {
                    ResponseBody body = resp.body();
                    if (resp.isSuccessful() && body != null) {
                        byte[] rawBytes = readBoundedBytes(body.byteStream(), MAX_RESPONSE_BYTES);
                        ChannelCommunityParser.ParsedPage page = ChannelCommunityParser.parseBytes(rawBytes);
                        mainHandler().post(() -> cb.onLoaded(page));
                        return;
                    }
                }
                mainHandler().post(cb::onError);
            } catch (Throwable t) {
                Log.d(TAG, "load community posts failed: " + t.getMessage());
                mainHandler().post(cb::onError);
            }
        });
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

    private static String escape(String s) {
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
                        sb.append(String.format(java.util.Locale.US, "\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
            }
        }
        return sb.toString();
    }
}

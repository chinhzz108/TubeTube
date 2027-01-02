package com.liskovsoft.smartyoutubetv2.mobile.ui.prefs;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;
import android.text.format.DateUtils;

import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.mobile.nativecore.RustFeedCache;
import com.liskovsoft.smartyoutubetv2.mobile.nativecore.TubeTubeRustBridge;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Flavor-local persistence for the phone "Upload notifications" feature (Part 2 — push).
 *
 * Upload history is stored in TubeTube's native Rust `TTFC` LZ-compressed + CRC32 binary cache
 * (`notifications_history.ttfc`) and seen video IDs are stored in Rust's compact `TTNS` binary
 * vault (`notifications_seen.ttns`), eliminating XML SharedPreferences memory pinning and regex
 * split churn while automatically migrating legacy SharedPreferences data on first read.
 */
public final class MobileNotificationPrefs {
    public static final int MODE_OFF = 0;
    /** Default when enabled: only channels with Bell="All" + comment replies/mentions (zero non-bell/recommended spam). */
    public static final int MODE_BELL_ONLY = 1;
    /** Comment replies, hearts & mentions only (never pushes upload notifications). */
    public static final int MODE_COMMENTS_ONLY = 2;
    /** Explicit opt-in: all subscribed channel uploads + comments (still strips algorithmic recommended spam). */
    public static final int MODE_ALL_SUBSCRIPTIONS = 3;

    private static final String PREFS_NAME = "mobile_notification_prefs";
    private static final String CACHE_KEY_HISTORY = "notifications_history";
    private static final String SEEN_VAULT_FILE = "notifications_seen.ttns";
    private static final String BELL_SEEN_VAULT_FILE = "notifications_bell_seen.ttns";
    private static final Charset UTF_8 = Charset.forName("UTF-8");
    private static final String KEY_ENABLED = "enabled";
    private static final String KEY_BELL_ONLY = "bell_only";
    private static final String KEY_MODE = "notif_mode_v2";
    private static final String KEY_MIGRATED_BELL_DEFAULT_V2 = "migrated_bell_default_v2";
    private static final String KEY_EXPLICIT_BELL_ALL = "explicit_bell_all_channels";
    private static final String KEY_EXPLICIT_BELL_MUTED = "explicit_bell_muted_channels";
    private static final String KEY_BELL_SEEDED = "bell_seeded";
    private static final String KEY_PROMPTED = "prompted";
    private static final String KEY_SEEN = "seen_ids";
    private static final String KEY_BELL_SEEN = "bell_seen_ids";
    private static final String KEY_HISTORY = "history";
    private static final String KEY_UNREAD = "has_unread";
    private static final String HISTORY_TIME = "t";
    private static final String HISTORY_VIDEO = "v";
    private static final String DELIM = "\n";
    private static final int MAX_SEEN = 300;
    private static final int MAX_HISTORY = 100;
    private static final Object HISTORY_LOCK = new Object();
    private static final AtomicLong sAccountEpoch = new AtomicLong(1L);

    private MobileNotificationPrefs() {}

    /** Monotonic epoch incremented on every account switch / clear to discard stale in-flight polls. */
    public static long currentAccountEpoch() {
        return sAccountEpoch.get();
    }

    /**
     * One-time migration for existing installs where tapping "Turn on" on the old prompt silently
     * enabled "All subscriptions" ({@code enabled=true, bell_only=false}) and flooded the phone
     * with non-bell channel uploads. Safely moves existing installs to {@link #MODE_BELL_ONLY}
     * and clears the old subscription-dump history so only real Bell channels & comments alert.
     */
    public static int getMode(Context context) {
        SharedPreferences p = prefs(context);
        if (!p.getBoolean(KEY_MIGRATED_BELL_DEFAULT_V2, false)) {
            synchronized (HISTORY_LOCK) {
                if (!p.getBoolean(KEY_MIGRATED_BELL_DEFAULT_V2, false)) {
                    boolean legacyEnabled = p.getBoolean(KEY_ENABLED, false);
                    int migratedMode = legacyEnabled ? MODE_BELL_ONLY : MODE_OFF;
                    p.edit()
                            .putInt(KEY_MODE, migratedMode)
                            .putBoolean(KEY_ENABLED, migratedMode != MODE_OFF)
                            .putBoolean(KEY_BELL_ONLY, migratedMode == MODE_BELL_ONLY || migratedMode == MODE_COMMENTS_ONLY)
                            .putBoolean(KEY_MIGRATED_BELL_DEFAULT_V2, true)
                            .remove(KEY_HISTORY)
                            .apply();
                    if (migratedMode != MODE_ALL_SUBSCRIPTIONS) {
                        // Drop old non-bell subscription dump from local history cache.
                        RustFeedCache.clear(context, CACHE_KEY_HISTORY);
                    }
                }
            }
        }
        int mode = p.getInt(KEY_MODE, MODE_OFF);
        if (mode < MODE_OFF || mode > MODE_ALL_SUBSCRIPTIONS) {
            return MODE_OFF;
        }
        return mode;
    }

    public static void setMode(Context context, int mode) {
        int clamped = (mode >= MODE_OFF && mode <= MODE_ALL_SUBSCRIPTIONS) ? mode : MODE_OFF;
        prefs(context).edit()
                .putInt(KEY_MODE, clamped)
                .putBoolean(KEY_ENABLED, clamped != MODE_OFF)
                .putBoolean(KEY_BELL_ONLY, clamped == MODE_BELL_ONLY || clamped == MODE_COMMENTS_ONLY)
                .putBoolean(KEY_MIGRATED_BELL_DEFAULT_V2, true)
                .apply();
        if (clamped != MODE_ALL_SUBSCRIPTIONS) {
            synchronized (HISTORY_LOCK) {
                RustFeedCache.clear(context, CACHE_KEY_HISTORY);
            }
        }
    }

    public static boolean isEnabled(Context context) {
        return getMode(context) != MODE_OFF;
    }

    public static void setEnabled(Context context, boolean enabled) {
        if (!enabled) {
            setMode(context, MODE_OFF);
        } else {
            int cur = getMode(context);
            setMode(context, cur == MODE_OFF ? MODE_BELL_ONLY : cur);
        }
    }

    public static boolean isBellOnly(Context context) {
        int mode = getMode(context);
        return mode == MODE_BELL_ONLY || mode == MODE_COMMENTS_ONLY;
    }

    public static void setBellOnly(Context context, boolean bellOnly) {
        if (getMode(context) != MODE_OFF) {
            setMode(context, bellOnly ? MODE_BELL_ONLY : MODE_ALL_SUBSCRIPTIONS);
        } else {
            prefs(context).edit()
                    .putBoolean(KEY_BELL_ONLY, bellOnly)
                    .putBoolean(KEY_MIGRATED_BELL_DEFAULT_V2, true)
                    .apply();
        }
    }

    /**
     * Records an explicit per-channel Bell choice made by the user in TubeTube (channel page or
     * player bell dialog, or unsubscribe), overriding upstream MediaServiceCore's like-count bug.
     */
    public static void setExplicitChannelBellState(Context context, String channelId, boolean bellAll) {
        if (context == null || TextUtils.isEmpty(channelId)) {
            return;
        }
        synchronized (HISTORY_LOCK) {
            SharedPreferences p = prefs(context);
            java.util.Set<String> allSet = new java.util.HashSet<>(p.getStringSet(KEY_EXPLICIT_BELL_ALL, java.util.Collections.emptySet()));
            java.util.Set<String> mutedSet = new java.util.HashSet<>(p.getStringSet(KEY_EXPLICIT_BELL_MUTED, java.util.Collections.emptySet()));
            if (bellAll) {
                allSet.add(channelId);
                mutedSet.remove(channelId);
            } else {
                allSet.remove(channelId);
                mutedSet.add(channelId);
            }
            p.edit()
                    .putStringSet(KEY_EXPLICIT_BELL_ALL, allSet)
                    .putStringSet(KEY_EXPLICIT_BELL_MUTED, mutedSet)
                    .apply();
        }
    }

    /**
     * Returns {@code Boolean.TRUE} if the user explicitly set Bell="All" for {@code channelId},
     * {@code Boolean.FALSE} if explicitly set to Personalized/None or unsubscribed, or {@code null}
     * if no explicit per-channel preference has been recorded locally yet.
     */
    @androidx.annotation.Nullable
    public static Boolean getExplicitChannelBellState(Context context, String channelId) {
        if (context == null || TextUtils.isEmpty(channelId)) {
            return null;
        }
        synchronized (HISTORY_LOCK) {
            SharedPreferences p = prefs(context);
            java.util.Set<String> allSet = p.getStringSet(KEY_EXPLICIT_BELL_ALL, null);
            if (allSet != null && allSet.contains(channelId)) {
                return Boolean.TRUE;
            }
            java.util.Set<String> mutedSet = p.getStringSet(KEY_EXPLICIT_BELL_MUTED, null);
            if (mutedSet != null && mutedSet.contains(channelId)) {
                return Boolean.FALSE;
            }
            return null;
        }
    }

    public static boolean wasPrompted(Context context) {
        return prefs(context).getBoolean(KEY_PROMPTED, false);
    }

    public static void setPrompted(Context context) {
        prefs(context).edit().putBoolean(KEY_PROMPTED, true).apply();
    }

    public static boolean hasUnread(Context context) {
        return prefs(context).getBoolean(KEY_UNREAD, false);
    }

    public static void markHasUnread(Context context) {
        if (context != null && !hasUnread(context)) {
            prefs(context).edit().putBoolean(KEY_UNREAD, true).apply();
        }
    }

    public static void markAllRead(Context context) {
        if (hasUnread(context)) {
            prefs(context).edit().putBoolean(KEY_UNREAD, false).apply();
        }
    }

    public static boolean isBellSeeded(Context context) {
        return prefs(context).getBoolean(KEY_BELL_SEEDED, false);
    }

    public static void setBellSeeded(Context context, boolean seeded) {
        prefs(context).edit().putBoolean(KEY_BELL_SEEDED, seeded).apply();
    }

    public static LinkedHashSet<String> getBellSeenIds(Context context) {
        synchronized (HISTORY_LOCK) {
            return loadSeenFromVault(context, BELL_SEEN_VAULT_FILE, KEY_BELL_SEEN);
        }
    }

    public static void saveBellSeenIds(Context context, Collection<String> freshest, Collection<String> older) {
        synchronized (HISTORY_LOCK) {
            saveSeenToVault(context, BELL_SEEN_VAULT_FILE, KEY_BELL_SEEN, freshest, older);
        }
    }

    public static LinkedHashSet<String> getSeenIds(Context context) {
        synchronized (HISTORY_LOCK) {
            return loadSeenFromVault(context, SEEN_VAULT_FILE, KEY_SEEN);
        }
    }

    private static LinkedHashSet<String> loadSeenFromVault(Context context, String fileName, String prefKey) {
        LinkedHashSet<String> result = new LinkedHashSet<>();
        if (TubeTubeRustBridge.isNativeLoaded()) {
            String path = vaultPath(context, fileName);
            byte[] raw = TubeTubeRustBridge.notifSeenLoad(path);
            if (raw != null && raw.length > 0) {
                parseNewlineIdsInto(new String(raw, UTF_8), result);
                return result;
            }
            // One-time migration off legacy XML SharedPreferences -> compact Rust TTNS vault
            String legacy = prefs(context).getString(prefKey, null);
            if (!TextUtils.isEmpty(legacy)) {
                parseNewlineIdsInto(legacy, result);
                byte[] legacyBytes = legacy.getBytes(UTF_8);
                if (TubeTubeRustBridge.notifSeenSave(path, legacyBytes, null, MAX_SEEN)) {
                    prefs(context).edit().remove(prefKey).apply();
                }
            }
            return result;
        }
        String raw = prefs(context).getString(prefKey, null);
        if (!TextUtils.isEmpty(raw)) {
            parseNewlineIdsInto(raw, result);
        }
        return result;
    }

    public static void saveSeenIds(Context context, Collection<String> freshest, Collection<String> older) {
        synchronized (HISTORY_LOCK) {
            saveSeenToVault(context, SEEN_VAULT_FILE, KEY_SEEN, freshest, older);
        }
    }

    private static void saveSeenToVault(Context context, String fileName, String prefKey,
                                        Collection<String> freshest, Collection<String> older) {
        if (TubeTubeRustBridge.isNativeLoaded()) {
            byte[] fBytes = joinIdsUtf8(freshest);
            byte[] oBytes = joinIdsUtf8(older);
            if (TubeTubeRustBridge.notifSeenSave(vaultPath(context, fileName), fBytes, oBytes, MAX_SEEN)) {
                if (prefs(context).contains(prefKey)) {
                    prefs(context).edit().remove(prefKey).apply();
                }
                return;
            }
        }
        LinkedHashSet<String> merged = new LinkedHashSet<>();
        if (freshest != null) {
            merged.addAll(freshest);
        }
        if (older != null) {
            merged.addAll(older);
        }

        List<String> capped = new ArrayList<>(merged);
        if (capped.size() > MAX_SEEN) {
            capped = capped.subList(0, MAX_SEEN);
        }

        prefs(context).edit().putString(prefKey, TextUtils.join(DELIM, capped)).apply();
    }

    public static void clearSeenIds(Context context) {
        synchronized (HISTORY_LOCK) {
            sAccountEpoch.incrementAndGet();
            prefs(context).edit()
                    .remove(KEY_SEEN)
                    .remove(KEY_BELL_SEEN)
                    .remove(KEY_HISTORY)
                    .remove(KEY_EXPLICIT_BELL_ALL)
                    .remove(KEY_EXPLICIT_BELL_MUTED)
                    .putBoolean(KEY_BELL_SEEDED, false)
                    .putBoolean(KEY_UNREAD, false)
                    .apply();
            TubeTubeRustBridge.notifSeenClear(vaultPath(context, SEEN_VAULT_FILE));
            TubeTubeRustBridge.notifSeenClear(vaultPath(context, BELL_SEEN_VAULT_FILE));
            RustFeedCache.clear(context, CACHE_KEY_HISTORY);
        }
    }

    /**
     * Prepend newly picked-up uploads (newest first) into the Rust binary cache, de-duplicating
     * by videoId and capping at {@link #MAX_HISTORY}. Preserves original pickup timestamps for
     * already-recorded videos so refreshing never resets old notifications to "0 minutes ago".
     */
    public static boolean addToHistory(Context context, List<Video> videos) {
        return addToHistory(context, videos, true);
    }

    public static boolean addToHistory(Context context, List<Video> videos, boolean markUnread) {
        if (videos == null || videos.isEmpty()) {
            return false;
        }
        synchronized (HISTORY_LOCK) {
            long now = System.currentTimeMillis();
            List<RustFeedCache.TimestampedVideo> existing = loadRawHistoryWithMigration(context);
            java.util.HashMap<String, Long> existingTimestamps = new java.util.HashMap<>(existing.size() * 2 + 1);
            for (RustFeedCache.TimestampedVideo tv : existing) {
                if (tv.video != null && tv.video.videoId != null) {
                    existingTimestamps.put(tv.video.videoId, tv.pickedUpAtMs);
                }
            }

            List<Video> mergedVideos = new ArrayList<>();
            List<Long> mergedTimes = new ArrayList<>();
            LinkedHashSet<String> ids = new LinkedHashSet<>();
            boolean addedBrandNew = false;

            for (Video video : videos) {
                if (video != null && video.videoId != null && ids.add(video.videoId)) {
                    Long prevTs = existingTimestamps.get(video.videoId);
                    if (prevTs == null) {
                        addedBrandNew = true;
                        mergedTimes.add(now);
                    } else {
                        mergedTimes.add(prevTs > 0 ? prevTs : now);
                    }
                    mergedVideos.add(video);
                    if (mergedVideos.size() >= MAX_HISTORY) {
                        break;
                    }
                }
            }

            for (RustFeedCache.TimestampedVideo tv : existing) {
                if (mergedVideos.size() >= MAX_HISTORY) {
                    break;
                }
                if (tv.video != null && tv.video.videoId != null && ids.add(tv.video.videoId)) {
                    mergedVideos.add(tv.video);
                    mergedTimes.add(tv.pickedUpAtMs);
                }
            }

            if (!addedBrandNew && !existing.isEmpty()) {
                return false;
            }

            long[] tsArr = new long[mergedTimes.size()];
            for (int i = 0; i < mergedTimes.size(); i++) {
                tsArr[i] = mergedTimes.get(i);
            }
            RustFeedCache.saveFlatVideos(context, CACHE_KEY_HISTORY, mergedVideos, tsArr);
            if (markUnread && addedBrandNew && !existing.isEmpty()) {
                prefs(context).edit().putBoolean(KEY_UNREAD, true).apply();
            }
            return addedBrandNew || existing.isEmpty();
        }
    }

    public static boolean hasHistory(Context context) {
        synchronized (HISTORY_LOCK) {
            // O(1) Rust 22-byte header probe (0 Video object allocations / 0 decompression).
            if (RustFeedCache.hasFlatVideosFast(context, CACHE_KEY_HISTORY)) {
                return true;
            }
            return !TextUtils.isEmpty(prefs(context).getString(KEY_HISTORY, null));
        }
    }

    /**
     * Upload history, newest first. Decodes from Rust TTFC binary cache in < 0.5ms.
     */
    public static List<Video> getHistory(Context context) {
        List<RustFeedCache.TimestampedVideo> entries;
        synchronized (HISTORY_LOCK) {
            entries = loadRawHistoryWithMigration(context);
        }
        List<Video> result = new ArrayList<>(entries.size());
        long now = System.currentTimeMillis();

        for (RustFeedCache.TimestampedVideo entry : entries) {
            Video video = entry.video;
            if (video == null || video.videoId == null) {
                continue;
            }
            CharSequence time = DateUtils.getRelativeTimeSpanString(
                    entry.pickedUpAtMs > 0 ? entry.pickedUpAtMs : now, now, DateUtils.MINUTE_IN_MILLIS);
            String author = video.getAuthor();
            video.secondTitle = TextUtils.isEmpty(author) ? time : author + " • " + time;
            result.add(video);
        }

        return result;
    }

    private static List<RustFeedCache.TimestampedVideo> loadRawHistoryWithMigration(Context context) {
        List<RustFeedCache.TimestampedVideo> cached = RustFeedCache.loadFlatVideos(context, CACHE_KEY_HISTORY);
        if (!cached.isEmpty()) {
            return cached;
        }
        // One-time migration from legacy SharedPreferences JSONArray -> Rust TTFC binary cache.
        String legacyRaw = prefs(context).getString(KEY_HISTORY, null);
        if (TextUtils.isEmpty(legacyRaw)) {
            return cached;
        }
        List<Video> migratedVideos = new ArrayList<>();
        List<Long> migratedTimes = new ArrayList<>();
        long now = System.currentTimeMillis();
        try {
            JSONArray arr = new JSONArray(legacyRaw);
            for (int i = 0; i < arr.length() && migratedVideos.size() < MAX_HISTORY; i++) {
                JSONObject obj = arr.optJSONObject(i);
                Video v = obj != null ? Video.fromString(obj.optString(HISTORY_VIDEO, null)) : null;
                if (v != null && v.videoId != null) {
                    migratedVideos.add(v);
                    migratedTimes.add(obj.optLong(HISTORY_TIME, now));
                }
            }
        } catch (JSONException ignored) {
        }
        if (!migratedVideos.isEmpty()) {
            long[] ts = new long[migratedTimes.size()];
            List<RustFeedCache.TimestampedVideo> out = new ArrayList<>(migratedVideos.size());
            for (int i = 0; i < migratedVideos.size(); i++) {
                ts[i] = migratedTimes.get(i);
                out.add(new RustFeedCache.TimestampedVideo(migratedVideos.get(i), ts[i]));
            }
            RustFeedCache.saveFlatVideos(context, CACHE_KEY_HISTORY, migratedVideos, ts);
            prefs(context).edit().remove(KEY_HISTORY).apply();
            return out;
        }
        return cached;
    }

    private static String vaultPath(Context context, String fileName) {
        return new File(context.getApplicationContext().getCacheDir(), fileName).getAbsolutePath();
    }

    private static void parseNewlineIdsInto(String raw, LinkedHashSet<String> out) {
        int len = raw.length();
        int start = 0;
        while (start < len) {
            int nl = raw.indexOf('\n', start);
            int end = nl >= 0 ? nl : len;
            if (end > start) {
                out.add(raw.substring(start, end));
            }
            start = end + 1;
        }
    }

    private static byte[] joinIdsUtf8(Collection<String> ids) {
        if (ids == null || ids.isEmpty()) {
            return new byte[0];
        }
        StringBuilder sb = new StringBuilder(ids.size() * 12);
        for (String id : ids) {
            if (id != null && !id.isEmpty()) {
                if (sb.length() > 0) sb.append('\n');
                sb.append(id);
            }
        }
        return sb.toString().getBytes(UTF_8);
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }
}

package com.liskovsoft.smartyoutubetv2.mobile.ui.playback;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.liskovsoft.smartyoutubetv2.mobile.nativecore.TubeTubeRustBridge;

import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Interactive transcript parser & Vietnamese-diacritic-folded searcher backed by TubeTube's
 * native Rust core ({@code tubetube_core::transcript}, {@code TTTR} v1) on Android, with an
 * identical pure-Java fallback for host JVM unit tests.
 */
public final class TranscriptParser {
    private static final Charset UTF_8 = Charset.forName("UTF-8");

    public static final class Cue {
        public final long startMs;
        public final long durationMs;
        @NonNull public final String text;

        public Cue(long startMs, long durationMs, @NonNull String text) {
            this.startMs = Math.max(0L, startMs);
            this.durationMs = Math.max(0L, durationMs);
            this.text = text;
        }
    }

    /** Lazy regex holder so Android cold start never compiles 11 ICU regexes when Rust loads. */
    private static final class FallbackPatterns {
        static final Pattern XML_TEXT_TAG = Pattern.compile(
                "<text\\s+([^>]*)>(.*?)</text>", Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
        static final Pattern XML_P_TAG = Pattern.compile(
                "<p\\s+([^>]*)>(.*?)</p>", Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
        static final Pattern ATTR_START = Pattern.compile("\\bstart\\s*=\\s*\"([^\"]+)\"");
        static final Pattern ATTR_DUR = Pattern.compile("\\bdur\\s*=\\s*\"([^\"]+)\"");
        static final Pattern ATTR_T = Pattern.compile("\\bt\\s*=\\s*\"(\\d+)\"");
        static final Pattern ATTR_D = Pattern.compile("\\bd\\s*=\\s*\"(\\d+)\"");
        static final Pattern ANY_TAG = Pattern.compile("<[^>]+>");
        static final Pattern VTT_TIME = Pattern.compile(
                "(?:(\\d{1,2}):)?(\\d{2}):(\\d{2})[.,](\\d{3})\\s*-->\\s*(?:(\\d{1,2}):)?(\\d{2}):(\\d{2})[.,](\\d{3})");
        static final Pattern MULTI_SPACE = Pattern.compile("\\s+");
        static final Pattern NUMERIC_ENTITY = Pattern.compile("&#(\\d+);");
        static final Pattern HEX_ENTITY = Pattern.compile("&#x([0-9a-fA-F]+);");
    }

    private TranscriptParser() {}

    /** Zero-UTF16-copy entry point: hands raw UTF-8 subtitle bytes straight to Rust on Android. */
    @NonNull
    public static List<Cue> parseBytes(@Nullable byte[] rawBytes) {
        if (rawBytes == null || rawBytes.length == 0) {
            return Collections.emptyList();
        }
        if (TubeTubeRustBridge.isNativeLoaded()) {
            byte[] flat = TubeTubeRustBridge.parseTranscriptFlat(rawBytes);
            if (flat != null && flat.length >= 9) {
                List<Cue> nativeCues = decodeTttrFlat(flat);
                if (nativeCues != null) {
                    return nativeCues;
                }
            }
        }
        return parseJava(new String(rawBytes, UTF_8));
    }

    @NonNull
    public static List<Cue> parse(@Nullable String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return Collections.emptyList();
        }
        if (TubeTubeRustBridge.isNativeLoaded()) {
            byte[] flat = TubeTubeRustBridge.parseTranscriptFlat(raw.getBytes(UTF_8));
            if (flat != null && flat.length >= 9) {
                List<Cue> nativeCues = decodeTttrFlat(flat);
                if (nativeCues != null) {
                    return nativeCues;
                }
            }
        }
        return parseJava(raw);
    }

    @NonNull
    private static List<Cue> parseJava(@NonNull String raw) {
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            return Collections.emptyList();
        }
        if (trimmed.startsWith("WEBVTT") || FallbackPatterns.VTT_TIME.matcher(trimmed).find()) {
            return parseVttOrSrt(trimmed);
        }
        if (trimmed.contains("<p ") && trimmed.contains("t=\"")) {
            List<Cue> pCues = parseXmlP(trimmed);
            if (!pCues.isEmpty()) {
                return pCues;
            }
        }
        if (trimmed.contains("<text")) {
            List<Cue> tCues = parseXmlText(trimmed);
            if (!tCues.isEmpty()) {
                return tCues;
            }
        }
        if (trimmed.startsWith("{") && trimmed.contains("\"events\"")) {
            return parseJson3(trimmed);
        }
        return Collections.emptyList();
    }

    /** Decodes Rust `TTTR` v1 flat binary buffer `[4B "TTTR"][1B ver=1][u32 count][i64 s, i64 d, u32 len, utf8]*`. */
    @Nullable
    static List<Cue> decodeTttrFlat(@NonNull byte[] flat) {
        if (flat.length < 9
                || flat[0] != 'T' || flat[1] != 'T' || flat[2] != 'T' || flat[3] != 'R'
                || flat[4] != 1) {
            return null;
        }
        int count = readIntLE(flat, 5);
        if (count < 0 || count > 100_000) {
            return null;
        }
        List<Cue> out = new ArrayList<>(count);
        int pos = 9;
        for (int i = 0; i < count; i++) {
            if (pos + 20 > flat.length) break;
            long startMs = readLongLE(flat, pos);
            pos += 8;
            long durMs = readLongLE(flat, pos);
            pos += 8;
            int tlen = readIntLE(flat, pos);
            pos += 4;
            if (tlen < 0 || pos + tlen > flat.length) break;
            String text = new String(flat, pos, tlen, UTF_8);
            pos += tlen;
            out.add(new Cue(startMs, durMs, text));
        }
        return out;
    }

    private static int readIntLE(byte[] b, int o) {
        return (b[o] & 0xFF)
                | ((b[o + 1] & 0xFF) << 8)
                | ((b[o + 2] & 0xFF) << 16)
                | ((b[o + 3] & 0xFF) << 24);
    }

    private static long readLongLE(byte[] b, int o) {
        return (b[o] & 0xFFL)
                | ((b[o + 1] & 0xFFL) << 8)
                | ((b[o + 2] & 0xFFL) << 16)
                | ((b[o + 3] & 0xFFL) << 24)
                | ((b[o + 4] & 0xFFL) << 32)
                | ((b[o + 5] & 0xFFL) << 40)
                | ((b[o + 6] & 0xFFL) << 48)
                | ((b[o + 7] & 0xFFL) << 56);
    }

    /** Pre-packs cue texts ONCE so live keystroke filtering crosses JNI with zero repacking. */
    @NonNull
    public static byte[] packCuesForSearch(@Nullable List<Cue> cues) {
        if (cues == null || cues.isEmpty()) {
            return new byte[0];
        }
        List<String> texts = new ArrayList<>(cues.size());
        for (Cue cue : cues) {
            texts.add(cue.text);
        }
        return TubeTubeRustBridge.packTextsForBatch(texts);
    }

    /** Filters cues using a pre-packed UTF-8 buffer built by {@link #packCuesForSearch(List)}. */
    @NonNull
    public static List<Cue> filterPrepacked(@Nullable List<Cue> cues,
                                            @Nullable byte[] prepacked,
                                            @Nullable String query) {
        if (cues == null || cues.isEmpty()) {
            return Collections.emptyList();
        }
        String trimmed = query == null ? "" : query.trim();
        if (trimmed.isEmpty()) {
            return new ArrayList<>(cues);
        }
        byte[] buf = (prepacked != null && prepacked.length >= 4) ? prepacked : packCuesForSearch(cues);
        int[] indices = TubeTubeRustBridge.filterFoldedIndices(buf, trimmed);
        List<Cue> out = new ArrayList<>(indices.length);
        for (int idx : indices) {
            if (idx >= 0 && idx < cues.size()) {
                out.add(cues.get(idx));
            }
        }
        return out;
    }

    @NonNull
    public static List<Cue> filterByQuery(@Nullable List<Cue> cues, @Nullable String query) {
        return filterPrepacked(cues, null, query);
    }

    /** Binary search returning the index of the cue active at {@code positionMs}, or -1 if none. */
    public static int findActiveIndex(@Nullable List<Cue> cues, long positionMs) {
        if (cues == null || cues.isEmpty() || positionMs < 0) {
            return -1;
        }
        int lo = 0;
        int hi = cues.size() - 1;
        int best = -1;
        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            if (cues.get(mid).startMs <= positionMs) {
                best = mid;
                lo = mid + 1;
            } else {
                hi = mid - 1;
            }
        }
        return best;
    }

    public static String formatTime(long ms) {
        long sec = Math.max(0L, ms / 1_000L);
        long h = sec / 3600L;
        long m = (sec % 3600L) / 60L;
        long s = sec % 60L;
        return h > 0
                ? String.format(Locale.ROOT, "%d:%02d:%02d", h, m, s)
                : String.format(Locale.ROOT, "%d:%02d", m, s);
    }

    private static List<Cue> parseXmlText(String xml) {
        List<Cue> out = new ArrayList<>();
        Matcher m = FallbackPatterns.XML_TEXT_TAG.matcher(xml);
        while (m.find()) {
            String attrs = m.group(1);
            String body = cleanCueText(m.group(2));
            if (body.isEmpty()) continue;
            long startMs = Math.round(parseDoubleAttr(FallbackPatterns.ATTR_START, attrs) * 1000.0);
            long durMs = Math.round(parseDoubleAttr(FallbackPatterns.ATTR_DUR, attrs) * 1000.0);
            out.add(new Cue(startMs, durMs, body));
        }
        return out;
    }

    private static List<Cue> parseXmlP(String xml) {
        List<Cue> out = new ArrayList<>();
        Matcher m = FallbackPatterns.XML_P_TAG.matcher(xml);
        while (m.find()) {
            String attrs = m.group(1);
            String body = cleanCueText(m.group(2));
            if (body.isEmpty()) continue;
            long startMs = parseLongAttr(FallbackPatterns.ATTR_T, attrs);
            long durMs = parseLongAttr(FallbackPatterns.ATTR_D, attrs);
            out.add(new Cue(startMs, durMs, body));
        }
        return out;
    }

    private static List<Cue> parseVttOrSrt(String text) {
        List<Cue> out = new ArrayList<>();
        String[] lines = text.replace("\r\n", "\n").replace('\r', '\n').split("\n");
        int i = 0;
        while (i < lines.length) {
            Matcher tm = FallbackPatterns.VTT_TIME.matcher(lines[i]);
            if (tm.find()) {
                long startMs = toMillis(tm.group(1), tm.group(2), tm.group(3), tm.group(4));
                long endMs = toMillis(tm.group(5), tm.group(6), tm.group(7), tm.group(8));
                StringBuilder sb = new StringBuilder();
                i++;
                while (i < lines.length && !lines[i].trim().isEmpty()) {
                    if (sb.length() > 0) sb.append(' ');
                    sb.append(lines[i].trim());
                    i++;
                }
                String cleaned = cleanCueText(sb.toString());
                if (!cleaned.isEmpty()) {
                    out.add(new Cue(startMs, Math.max(0L, endMs - startMs), cleaned));
                }
            } else {
                i++;
            }
        }
        return out;
    }

    /** Lightweight zero-org.json parser for YouTube fmt=json3 transcripts so unit tests need no Android stub. */
    private static List<Cue> parseJson3(String json) {
        List<Cue> out = new ArrayList<>();
        int idx = 0;
        while ((idx = json.indexOf("\"tStartMs\"", idx)) >= 0) {
            int colon = json.indexOf(':', idx + 10);
            if (colon < 0) break;
            long startMs = readNumberAfter(json, colon + 1);
            int nextEvent = json.indexOf("\"tStartMs\"", colon + 1);
            String slice = nextEvent > 0 ? json.substring(colon, nextEvent) : json.substring(colon);
            int segPos = 0;
            StringBuilder sb = new StringBuilder();
            while ((segPos = slice.indexOf("\"utf8\"", segPos)) >= 0) {
                int c = slice.indexOf(':', segPos + 6);
                int q1 = c >= 0 ? slice.indexOf('"', c + 1) : -1;
                if (q1 < 0) break;
                StringBuilder seg = new StringBuilder();
                int k = q1 + 1;
                while (k < slice.length()) {
                    char ch = slice.charAt(k);
                    if (ch == '\\' && k + 1 < slice.length()) {
                        char esc = slice.charAt(++k);
                        if (esc == 'n') seg.append(' ');
                        else if (esc == 'u' && k + 4 < slice.length()) {
                            try {
                                seg.append((char) Integer.parseInt(slice.substring(k + 1, k + 5), 16));
                                k += 4;
                            } catch (NumberFormatException ignored) {}
                        } else {
                            seg.append(esc);
                        }
                    } else if (ch == '"') {
                        break;
                    } else {
                        seg.append(ch);
                    }
                    k++;
                }
                sb.append(seg);
                segPos = k + 1;
            }
            String cleaned = cleanCueText(sb.toString());
            if (!cleaned.isEmpty()) {
                out.add(new Cue(startMs, 0L, cleaned));
            }
            idx = colon + 1;
        }
        return out;
    }

    private static long readNumberAfter(String s, int from) {
        int i = from;
        while (i < s.length() && Character.isWhitespace(s.charAt(i))) i++;
        int start = i;
        while (i < s.length() && Character.isDigit(s.charAt(i))) i++;
        if (i == start) return 0L;
        try {
            return Long.parseLong(s.substring(start, i));
        } catch (NumberFormatException e) {
            return 0L;
        }
    }

    private static long toMillis(@Nullable String h, String m, String s, String ms) {
        long hours = h != null && !h.isEmpty() ? Long.parseLong(h) : 0L;
        long mins = Long.parseLong(m);
        long secs = Long.parseLong(s);
        long millis = Long.parseLong(ms);
        return ((hours * 3600L) + (mins * 60L) + secs) * 1000L + millis;
    }

    private static double parseDoubleAttr(Pattern p, String attrs) {
        Matcher m = p.matcher(attrs);
        if (!m.find()) return 0.0;
        try {
            return Double.parseDouble(m.group(1));
        } catch (NumberFormatException e) {
            return 0.0;
        }
    }

    private static long parseLongAttr(Pattern p, String attrs) {
        Matcher m = p.matcher(attrs);
        if (!m.find()) return 0L;
        try {
            return Long.parseLong(m.group(1));
        } catch (NumberFormatException e) {
            return 0L;
        }
    }

    static String cleanCueText(@Nullable String raw) {
        if (raw == null) return "";
        String s = FallbackPatterns.ANY_TAG.matcher(raw).replaceAll(" ");
        // Decode twice to handle YouTube's occasional double-escaped &amp;#39;
        s = decodeHtmlEntities(decodeHtmlEntities(s));
        s = FallbackPatterns.MULTI_SPACE.matcher(s).replaceAll(" ").trim();
        return s;
    }

    private static String decodeHtmlEntities(String s) {
        if (!s.contains("&")) return s;
        s = s.replace("&amp;", "&")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
                .replace("&apos;", "'")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&nbsp;", " ");
        if (s.contains("&#")) {
            StringBuffer sb = new StringBuffer();
            Matcher dm = FallbackPatterns.NUMERIC_ENTITY.matcher(s);
            while (dm.find()) {
                try {
                    dm.appendReplacement(sb, Matcher.quoteReplacement(
                            String.valueOf((char) Integer.parseInt(dm.group(1)))));
                } catch (NumberFormatException ignored) {}
            }
            dm.appendTail(sb);
            s = sb.toString();

            StringBuffer hb = new StringBuffer();
            Matcher hm = FallbackPatterns.HEX_ENTITY.matcher(s);
            while (hm.find()) {
                try {
                    hm.appendReplacement(hb, Matcher.quoteReplacement(
                            String.valueOf((char) Integer.parseInt(hm.group(1), 16))));
                } catch (NumberFormatException ignored) {}
            }
            hm.appendTail(hb);
            s = hb.toString();
        }
        return s;
    }
}

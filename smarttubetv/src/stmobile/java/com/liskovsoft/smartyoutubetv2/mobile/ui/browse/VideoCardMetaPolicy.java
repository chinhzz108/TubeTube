package com.liskovsoft.smartyoutubetv2.mobile.ui.browse;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure, unit-tested metadata parser and formatter for YouTube video cards across Home,
 * Subscriptions, Channel tabs, Search, History, Up-Next recommendations, and the player header.
 *
 * Solves five upstream/API formatting edge cases:
 * <ol>
 *   <li>Channel pages &amp; uploads omit the channel name in {@code secondTitle}
 *       (e.g. {@code "196 N lượt xem • 2 ngày trước"}), which previously caused author/stats
 *       extraction to drop views, drop publish dates, or blank the entire subtitle.</li>
 *   <li>YouTube {@code TileItem}/{@code VideoItem} frequently puts a badge label ({@code "4K"},
 *       {@code "Mới"}, {@code "New"}, {@code "CC"}) into {@code MediaItem.getAuthor()} via
 *       {@code subTitle}, or appends a 4th segment at the end of {@code secondTitle}.</li>
 *   <li>YouTube mixes bullet {@code •} (U+2022), middle dot {@code ·} (U+00B7), and invisible
 *       Bidi isolation characters ({@code U+200E/200F/202A..202E/2066..2069}) from
 *       {@code ServiceHelper.combineItems}.</li>
 *   <li>Some {@code TileMetadataRenderer} lines join views and relative publish time with a single
 *       space ({@code "196K views 2 days ago"} / {@code "196 N lượt xem 2 ngày trước"}).</li>
 *   <li>Separating {@link CardMeta#channel} from {@link CardMeta#statsLine} lets cards render two
 *       dedicated lines so a long channel name never wraps and pushes the publish date off-card.</li>
 * </ol>
 */
public final class VideoCardMetaPolicy {
    public static final String BULLET_SEP = " \u2022 ";

    private static final Pattern BIDI_CHARS = Pattern.compile("[\\u200E\\u200F\\u202A-\\u202E\\u2066-\\u2069\\uFEFF]");
    private static final Pattern MULTI_SPACE = Pattern.compile("\\s{2,}");
    private static final Pattern SEGMENT_SPLIT = Pattern.compile("\\s*[\\u2022\\u00B7]\\s*");
    private static final Pattern LIVE_TAIL = Pattern.compile("\\s*[\\u2022\\u00B7]\\s*LIVE\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern YEAR_PATTERN = Pattern.compile("\\b(19|20)\\d{2}\\b");
    private static final Pattern ISO_OR_NUMERIC_DATE = Pattern.compile(
            "\\b\\d{4}[-/.]\\d{1,2}[-/.]\\d{1,2}\\b|\\b\\d{1,2}[-/.]\\d{1,2}[-/.](19|20)\\d{2}\\b");
    private static final Pattern EN_MONTH = Pattern.compile(
            "\\b(jan|feb|mar|apr|may|jun|jul|aug|sep|sept|oct|nov|dec|"
                    + "january|february|march|april|june|july|august|september|october|november|december)\\b",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern VI_MONTH = Pattern.compile(
            "\\b(thg|tháng)\\s*\\d{1,2}\\b", Pattern.CASE_INSENSITIVE);

    /**
     * Detects a space-joined "views + publish time" pair produced by TileMetadataRenderer lines
     * when YouTube puts views and age in separate lineItemRenderers without a bullet.
     */
    private static final Pattern COMBINED_VIEWS_AND_DATE = Pattern.compile(
            "^(.+?(?:lượt xem|người đang xem|đang xem|views?|watching|waiting|plays?))\\s+"
                    + "((?:đã\\s+phát\\s+trực\\s+tiếp|phát\\s+trực\\s+tiếp|đã\\s+công\\s+chiếu|công\\s+chiếu|"
                    + "streamed|premiered|scheduled|live)?\\s*(?:\\d+\\s+\\S+.*?(?:trước|ago|前|전|назад)|"
                    + "hôm\\s+nay|hôm\\s+qua|today|yesterday|vừa\\s+xong|just\\s+now).*)$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private static final Pattern COMPACT_STAT_PREFIX = Pattern.compile(
            "^\\d+(?:[.,]\\d+)?\\s*(?:[kmbnt]|tr|triệu|nghìn|ngàn|tỷ)?\\s+"
                    + "(?:views?|watching|waiting|plays?|listeners?|lượt\\s+xem|người\\s+đang\\s+xem|"
                    + "đang\\s+xem|người\\s+chờ|lượt\\s+nghe|просмотр|visualiz|vues|aufrufe|回視聴|조회)",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private static final Set<String> BADGE_TOKENS = new HashSet<>(Arrays.asList(
            "live", "trực tiếp", "4k", "8k", "hd", "uhd", "hdr", "hdr10", "cc",
            "new", "mới", "phụ đề", "subtitles", "360°", "360", "vr180",
            "fundraiser", "members only", "chỉ dành cho hội viên", "hội viên",
            "premiere", "công chiếu", "short", "shorts", "stream", "mix", "audio",
            "featured", "nổi bật", "sponsored", "paid promotion", "includes paid promotion"
    ));

    private VideoCardMetaPolicy() {}

    /** Resolved metadata lines for video cards, up-next rows, and player info headers. */
    public static final class CardMeta {
        @Nullable public final String channel;
        @Nullable public final String views;
        @Nullable public final String publishedDate;
        @Nullable public final String statsLine;

        public CardMeta(@Nullable String channel,
                        @Nullable String views,
                        @Nullable String publishedDate,
                        @Nullable String statsLine) {
            this.channel = channel;
            this.views = views;
            this.publishedDate = publishedDate;
            this.statsLine = statsLine;
        }

        /** Combined single-line fallback ("Channel • views • date") when only one TextView exists. */
        @NonNull
        public String singleLineFallback() {
            if (channel != null && statsLine != null) {
                return channel + BULLET_SEP + statsLine;
            }
            if (statsLine != null) {
                return statsLine;
            }
            return channel != null ? channel : "";
        }
    }

    /** Strips invisible Unicode Bidi formatting marks and normalizes whitespace. */
    @Nullable
    public static String cleanText(@Nullable CharSequence raw) {
        if (raw == null) {
            return null;
        }
        String s = BIDI_CHARS.matcher(raw.toString()).replaceAll("");
        s = MULTI_SPACE.matcher(s).replaceAll(" ").trim();
        return s.isEmpty() ? null : s;
    }

    /** True when {@code token} is a short quality/status badge rather than a channel name. */
    public static boolean isBadgeToken(@Nullable String token) {
        String clean = cleanText(token);
        if (clean == null) {
            return false;
        }
        String lower = clean.toLowerCase(Locale.ROOT);
        return BADGE_TOKENS.contains(lower);
    }

    /** True when {@code token} represents a view/watcher count (EN, VI, or common YouTube locales). */
    public static boolean isViewCountToken(@Nullable String token) {
        String clean = cleanText(token);
        if (clean == null) {
            return false;
        }
        String lower = clean.toLowerCase(Locale.ROOT);
        if (lower.contains("lượt xem") || lower.contains("người đang xem")
                || lower.contains("đang xem") || lower.contains("người chờ")
                || lower.contains("lượt nghe") || lower.contains("không có lượt xem")
                || lower.contains("no views") || lower.contains("watching")
                || lower.contains("waiting") || lower.endsWith(" view")
                || lower.endsWith(" views") || lower.contains(" views ")
                || lower.contains(" lượt xem ")) {
            return true;
        }
        return COMPACT_STAT_PREFIX.matcher(clean).find();
    }

    /** True when {@code token} represents a relative or absolute publish/stream/premiere date. */
    public static boolean isPublishedDateToken(@Nullable String token) {
        String clean = cleanText(token);
        if (clean == null) {
            return false;
        }
        String lower = clean.toLowerCase(Locale.ROOT);
        // Vietnamese relative / stream / premiere dates
        if (lower.contains("trước") || lower.startsWith("đã phát trực tiếp")
                || lower.startsWith("phát trực tiếp ") || lower.startsWith("đã công chiếu")
                || lower.startsWith("công chiếu ") || lower.startsWith("dự kiến")
                || lower.equals("hôm nay") || lower.equals("hôm qua") || lower.equals("vừa xong")) {
            return true;
        }
        // English relative / stream / premiere dates
        if (lower.endsWith(" ago") || lower.contains(" ago ")
                || lower.startsWith("streamed ") || lower.startsWith("premiered ")
                || lower.startsWith("scheduled for ") || lower.startsWith("upcoming")
                || lower.equals("today") || lower.equals("yesterday") || lower.equals("just now")) {
            return true;
        }
        // Other common YouTube locales
        if (lower.startsWith("vor ") || lower.startsWith("hace ") || lower.startsWith("il y a ")
                || lower.endsWith("назад") || lower.endsWith("前") || lower.endsWith("전")) {
            return true;
        }
        // Absolute dates: "15 thg 4, 2026", "Apr 15, 2026", "2026-04-15", "15/04/2026"
        if (ISO_OR_NUMERIC_DATE.matcher(clean).find()) {
            return true;
        }
        if (YEAR_PATTERN.matcher(clean).find()
                && (EN_MONTH.matcher(clean).find() || VI_MONTH.matcher(clean).find())) {
            return true;
        }
        return false;
    }

    /**
     * Parses a video's author, {@code secondTitle}, and optional {@code fallbackPublishedDate} into
     * clean channel, views, publish date, and formatted stats line.
     */
    @NonNull
    public static CardMeta resolve(@Nullable String rawAuthor,
                                   @Nullable CharSequence secondTitle,
                                   @Nullable String fallbackPublishedDate,
                                   boolean isChannelContext) {
        String cleanedSecond = cleanText(secondTitle);
        String cleanedFallbackDate = cleanText(fallbackPublishedDate);

        List<String> rawTokens = tokenize(cleanedSecond);
        String channel = null;
        String views = null;
        String publishedDate = null;
        List<String> extras = new ArrayList<>();

        for (String token : rawTokens) {
            if (isBadgeToken(token)) {
                continue;
            }
            // Split space-joined "196K views 2 days ago" / "196 N lượt xem 2 ngày trước"
            Matcher combined = COMBINED_VIEWS_AND_DATE.matcher(token);
            if (combined.matches()) {
                String vPart = cleanText(combined.group(1));
                String dPart = cleanText(combined.group(2));
                if (views == null && vPart != null) {
                    views = vPart;
                } else if (vPart != null) {
                    addUnique(extras, vPart, channel, views, publishedDate);
                }
                if (publishedDate == null && dPart != null) {
                    publishedDate = dPart;
                } else if (dPart != null) {
                    addUnique(extras, dPart, channel, views, publishedDate);
                }
                continue;
            }

            boolean isDate = isPublishedDateToken(token);
            boolean isViews = !isDate && isViewCountToken(token);
            if (isViews) {
                if (views == null) {
                    views = token;
                } else {
                    addUnique(extras, token, channel, views, publishedDate);
                }
            } else if (isDate) {
                if (publishedDate == null) {
                    publishedDate = token;
                } else {
                    addUnique(extras, token, channel, views, publishedDate);
                }
            } else if (channel == null && (!isChannelContext || (!startsWithDigit(token) && rawTokens.size() >= 3))) {
                channel = token;
            } else {
                addUnique(extras, token, channel, views, publishedDate);
            }
        }

        // Fallback to rawAuthor when secondTitle had no channel token (and not on a channel page).
        if (!isChannelContext && channel == null) {
            String candidate = extractCleanAuthorCandidate(rawAuthor);
            if (candidate != null) {
                channel = candidate;
            }
        }

        // On channel pages, if every token was non-stat (e.g. a channel playlist card or single
        // label like "Updated today"), keep extras in statsLine without misclassifying as channel.
        if (publishedDate == null && cleanedFallbackDate != null && !isBadgeToken(cleanedFallbackDate)) {
            if (!equalsIgnoreCase(cleanedFallbackDate, channel)
                    && !equalsIgnoreCase(cleanedFallbackDate, views)) {
                publishedDate = cleanedFallbackDate;
            }
        }

        // Build stats line in YouTube's natural order: views • publishedDate [• extras]
        List<String> statsParts = new ArrayList<>(3);
        if (views != null) {
            statsParts.add(views);
        }
        if (publishedDate != null) {
            statsParts.add(publishedDate);
        }
        for (String extra : extras) {
            if (!equalsIgnoreCase(extra, channel)
                    && !equalsIgnoreCase(extra, views)
                    && !equalsIgnoreCase(extra, publishedDate)) {
                statsParts.add(extra);
            }
        }

        String statsLine = statsParts.isEmpty() ? null : joinBullet(statsParts);
        return new CardMeta(channel, views, publishedDate, statsLine);
    }

    /**
     * Resolves a clean channel name candidate from {@code rawAuthor}, rejecting badges
     * ({@code "4K"}, {@code "Mới"}), handles ({@code "@handle"}), view counts, and dates.
     */
    @Nullable
    public static String extractCleanAuthorCandidate(@Nullable String rawAuthor) {
        String clean = cleanText(rawAuthor);
        if (clean == null || clean.startsWith("@")) {
            return null;
        }
        // LockupItem sets author = full subTitle ("Channel • views • date"): extract its first non-badge/stat token.
        List<String> parts = tokenize(clean);
        for (String part : parts) {
            if (!isBadgeToken(part) && !isViewCountToken(part) && !isPublishedDateToken(part)) {
                return part;
            }
        }
        return null;
    }

    @NonNull
    private static List<String> tokenize(@Nullable String cleaned) {
        List<String> out = new ArrayList<>();
        if (cleaned == null) {
            return out;
        }
        String withoutLiveTail = LIVE_TAIL.matcher(cleaned).replaceAll("");
        String[] split = SEGMENT_SPLIT.split(withoutLiveTail);
        for (String part : split) {
            String p = cleanText(part);
            if (p != null) {
                out.add(p);
            }
        }
        return out;
    }

    private static void addUnique(List<String> list, String value,
                                  @Nullable String channel,
                                  @Nullable String views,
                                  @Nullable String date) {
        if (value == null || equalsIgnoreCase(value, channel)
                || equalsIgnoreCase(value, views) || equalsIgnoreCase(value, date)) {
            return;
        }
        for (String existing : list) {
            if (existing.equalsIgnoreCase(value)) {
                return;
            }
        }
        list.add(value);
    }

    private static boolean startsWithDigit(@Nullable String s) {
        return s != null && !s.isEmpty() && Character.isDigit(s.charAt(0));
    }

    private static boolean equalsIgnoreCase(@Nullable String a, @Nullable String b) {
        return a != null && b != null && a.equalsIgnoreCase(b);
    }

    @NonNull
    private static String joinBullet(List<String> parts) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.size(); i++) {
            if (i > 0) {
                sb.append(BULLET_SEP);
            }
            sb.append(parts.get(i));
        }
        return sb.toString();
    }
}

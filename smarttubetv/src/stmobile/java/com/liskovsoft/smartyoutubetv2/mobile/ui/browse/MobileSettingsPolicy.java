package com.liskovsoft.smartyoutubetv2.mobile.ui.browse;

import java.util.Set;

/**
 * Pure (Android-free) curation policy for TubeTube's phone Settings screen.
 *
 * Declutters upstream SmartTube's TV-oriented settings surface without modifying any shared
 * {@code common/} presenter:
 * <ul>
 *   <li>Drops TV-only top-level sections (TV Cast Receiver / overlay prompt, HDMI Auto Frame Rate,
 *       DeArrow, and the legacy TV About panel).</li>
 *   <li>Groups power-user sections under a single collapsed <b>Advanced</b> submenu so the main
 *       phone Settings screen shows only ~12 clean, high-utility rows with live value subtitles.</li>
 *   <li>Provides title-set helpers used by {@code MobileAppDialogAdapter} to hide TV-only, dead,
 *       or duplicate categories/options inside upstream presenters (e.g., Key remapping, Screen
 *       dimming, Oculus/Amlogic/Sony/Amazon hacks, TV corner clocks, Scale UI, duplicate Hide
 *       Shorts / Multi-profiles / Exit shortcuts).</li>
 * </ul>
 */
public final class MobileSettingsPolicy {
    public enum SectionPlacement {
        /** Keep directly on the main Phone Settings screen. */
        TOP_LEVEL,
        /** Tuck inside the collapsed "Advanced" submenu. */
        ADVANCED,
        /** Omit completely from Phone Settings. */
        DROP
    }

    private MobileSettingsPolicy() {}

    /** Classifies an upstream top-level section title for the Phone Settings screen. */
    public static SectionPlacement classifyUpstreamSection(
            String title,
            Set<String> droppedTitles,
            Set<String> advancedTitles) {
        if (title == null || title.trim().isEmpty()) {
            return SectionPlacement.DROP;
        }
        String key = normalize(title);
        if (containsNormalized(droppedTitles, key)) {
            return SectionPlacement.DROP;
        }
        if (containsNormalized(advancedTitles, key)) {
            return SectionPlacement.ADVANCED;
        }
        return SectionPlacement.TOP_LEVEL;
    }

    /** True if an upstream dialog category header should be omitted on phones. */
    public static boolean shouldHideCategory(String categoryTitle, Set<String> hiddenCategories) {
        if (categoryTitle == null || hiddenCategories == null || hiddenCategories.isEmpty()) {
            return false;
        }
        return containsNormalized(hiddenCategories, normalize(categoryTitle));
    }

    /**
     * True if an individual option row inside a kept upstream category should be hidden on phones
     * (exact match OR prefix match for composite labels like "Player exit shortcut: Double back").
     */
    public static boolean shouldHideOption(String optionTitle, Set<String> hiddenOptions) {
        if (optionTitle == null || hiddenOptions == null || hiddenOptions.isEmpty()) {
            return false;
        }
        String norm = normalize(optionTitle);
        if (containsNormalized(hiddenOptions, norm)) {
            return true;
        }
        for (String h : hiddenOptions) {
            if (h != null && !h.isEmpty() && norm.startsWith(h + ":")) {
                return true;
            }
        }
        return false;
    }

    public static String normalize(String s) {
        return s == null ? "" : s.trim().toLowerCase(java.util.Locale.ROOT);
    }

    private static boolean containsNormalized(Set<String> set, String normalizedKey) {
        return set != null && !normalizedKey.isEmpty() && set.contains(normalizedKey);
    }
}

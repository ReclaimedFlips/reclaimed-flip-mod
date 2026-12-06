package com.reclaimedmarket.alerts;

import java.util.Locale;
import java.util.regex.Pattern;

final class ItemNames {
    private static final Pattern WATER_LILY = Pattern.compile("\\bwater lily\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern LILY_PAD = Pattern.compile("\\blily pad\\b", Pattern.CASE_INSENSITIVE);

    private ItemNames() {}

    static String display(String text) {
        return text == null ? "" : WATER_LILY.matcher(text).replaceAll("Lily Pad");
    }

    static String key(String name) {
        return display(name).strip().toLowerCase(Locale.ROOT);
    }

    static String legacySearch(String query) {
        return LILY_PAD.matcher(query).replaceAll("Water Lily");
    }
}

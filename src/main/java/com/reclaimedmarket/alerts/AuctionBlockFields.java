package com.reclaimedmarket.alerts;

import java.util.Locale;
import java.util.regex.Pattern;

final class AuctionBlockFields {
    private static final Pattern FIELD = Pattern.compile("^(rarity|recomb|stars|reforge)\\s*[:=]\\s*(.*)$");
    private static final Pattern RARITY = Pattern.compile("common|uncommon|rare|epic|legendary|mythic|divine|special|very special|supreme|ultimate");
    private static final Pattern STARS = Pattern.compile("(10|[0-9])(?:\\s*-\\s*(10|[0-9]))?");

    private AuctionBlockFields() {}

    record Build(String rarity, String recomb, int stars, String reforge) {
        static Build parse(String encoded) {
            String[] parts = encoded.toLowerCase(Locale.ROOT).split(",", -1);
            if (parts.length != 4) return new Build("", "", -1, "");
            int stars;
            try { stars = Integer.parseInt(parts[2]); }
            catch (NumberFormatException ignored) { stars = -1; }
            return new Build(parts[0], parts[1], stars, parts[3].replace('_', ' '));
        }
    }

    static boolean structured(String condition) {
        return FIELD.matcher(condition).matches();
    }

    static String error(String condition) {
        var field = FIELD.matcher(condition);
        if (!field.matches()) return "";
        String value = field.group(2).strip().replace('_', ' ');
        return switch (field.group(1)) {
            case "rarity" -> RARITY.matcher(value).matches() ? "" : "Use a rarity such as rarity:legendary.";
            case "recomb" -> value.equals("yes") || value.equals("no") ? "" : "Use recomb:yes or recomb:no.";
            case "stars" -> {
                var range = STARS.matcher(value);
                yield range.matches() && (range.group(2) == null || Integer.parseInt(range.group(1)) <= Integer.parseInt(range.group(2)))
                        ? "" : "Enter stars:0 to stars:10, or a range such as stars:1-5.";
            }
            case "reforge" -> value.matches("[a-z][a-z0-9 -]{0,44}") ? "" : "Use a reforge such as reforge:ancient.";
            default -> "";
        };
    }

    static boolean matches(String condition, Build build) {
        var field = FIELD.matcher(condition);
        if (!field.matches() || !error(condition).isEmpty()) return false;
        String value = field.group(2).strip().replace('_', ' ');
        return switch (field.group(1)) {
            case "rarity" -> build.rarity().equals(value);
            case "recomb" -> build.recomb().equals(value);
            case "stars" -> {
                var range = STARS.matcher(value);
                if (!range.matches()) yield false;
                int first = Integer.parseInt(range.group(1));
                int last = range.group(2) == null ? first : Integer.parseInt(range.group(2));
                yield build.stars() >= first && build.stars() <= last;
            }
            case "reforge" -> build.reforge().equals(value);
            default -> false;
        };
    }
}

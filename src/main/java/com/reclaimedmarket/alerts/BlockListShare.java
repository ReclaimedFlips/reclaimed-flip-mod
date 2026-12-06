package com.reclaimedmarket.alerts;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;

final class BlockListShare {
    private static final int DISCORD_MESSAGE_LIMIT = 2000;
    private static final String FENCE = "```";
    private static final Pattern TEXT_FENCE = Pattern.compile("```(?:text|txt|plaintext)?", Pattern.CASE_INSENSITIVE);

    private BlockListShare() {}

    static String forClipboard(List<String> rules) {
        String plain = String.join("\n", rules);
        String formatted = FENCE + "text\n" + plain + "\n" + FENCE;
        return formatted.length() <= DISCORD_MESSAGE_LIMIT && !plain.contains(FENCE) ? formatted : plain;
    }

    static List<String> fromClipboard(String text) {
        if (text.isBlank()) return List.of();
        if (text.startsWith("\ufeff")) text = text.substring(1);
        List<String> lines = text.lines().map(String::strip).toList();
        if (lines.stream().noneMatch(line -> line.startsWith(FENCE))) return rules(text, "[\\r\\n|]+");

        List<String> imported = new ArrayList<>();
        boolean inside = false;
        boolean readingRules = false;
        for (String line : lines) {
            if (inside && line.equals(FENCE)) {
                inside = false;
                readingRules = false;
            } else if (!inside && line.startsWith(FENCE)) {
                inside = true;
                readingRules = TEXT_FENCE.matcher(line).matches();
            } else if (readingRules && !line.startsWith(FENCE)) {
                imported.addAll(rules(line, "\\|"));
            }
        }
        return inside ? List.of() : List.copyOf(imported);
    }

    static List<String> rules(String text, String separators) {
        return Arrays.stream(text.split(separators)).map(String::strip)
                .filter(rule -> !rule.isEmpty() && rule.length() <= 160
                        && rule.codePoints().noneMatch(Character::isISOControl))
                .toList();
    }
}

package com.reclaimedmarket.alerts;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

/** Correlates a Hypixel purchase receipt with the item shown in the BIN confirmation menu. */
final class AuctionPurchases {
    private static final long CONFIRM_WINDOW = 15_000;
    private static final long LOCAL_COST_WINDOW = 10 * 60_000;
    private static final Pattern PURCHASE = Pattern.compile(
            "^You purchased (?:([0-9][0-9,]*)x\\s+)?(.{1,120}?) for ([0-9][0-9,]*(?:\\.[0-9]+)?) coins?[!.]?$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern VIEW_PRICE = Pattern.compile(
            "^(?:Buy it now|Cost|Price):\\s*([0-9][0-9,]*(?:\\.[0-9]+)?) coins?[!.]?$", Pattern.CASE_INSENSITIVE);
    private static final Pattern ITEM_UUID = Pattern.compile("[0-9a-f]{32}");

    private record Item(UUID player, String uuid, int count) {}
    private record Pending(Item item, String name, double price, long viewed, boolean confirmed) {}
    private record Purchase(double price, long time) {}

    private final LinkedHashMap<Item, Purchase> recent = new LinkedHashMap<>();
    private Pending pending;

    static String normalizeUuid(String uuid) {
        String normalized = uuid.replace("-", "").toLowerCase(Locale.ROOT);
        return ITEM_UUID.matcher(normalized).matches() ? normalized : "";
    }

    static String fingerprint(String uuid) {
        String normalized = normalizeUuid(uuid);
        if (normalized.isEmpty()) return "";
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(normalized.getBytes(StandardCharsets.US_ASCII));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    static double viewPrice(Iterable<String> lore) {
        for (String line : lore) {
            var match = VIEW_PRICE.matcher(BzTracker.plain(line));
            if (match.matches()) return BzTracker.receiptCoins(match.group(1));
        }
        return Double.NaN;
    }

    void view(UUID player, String uuid, int count, String name, double price, long now) {
        String normalized = normalizeUuid(uuid);
        if (normalized.isEmpty() && !Double.isFinite(price)) {
            pending = null;
            return;
        }
        pending = new Pending(new Item(player, normalized, count), name, price, now, false);
    }

    void confirm(UUID player, long now) {
        if (pending == null || !player.equals(pending.item().player()) || now - pending.viewed() > CONFIRM_WINDOW) {
            pending = null;
            return;
        }
        pending = new Pending(pending.item(), pending.name(), pending.price(), now, true);
    }

    void cancel() { pending = null; }

    private static String purchaseLine(String message) {
        var lines = message.lines().map(BzTracker::plain).filter(line -> !line.isEmpty()).toList();
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            if (!line.regionMatches(true, 0, "You purchased ", 0, "You purchased ".length())) continue;
            if (i + 1 < lines.size() && lines.get(i + 1).regionMatches(true, 0, "for ", 0, 4)) {
                return line + " " + lines.get(i + 1);
            }
            return line;
        }
        return "";
    }

    BzTracker.Event accept(UUID player, String message, long now) {
        var match = PURCHASE.matcher(purchaseLine(message));
        if (pending == null || !pending.confirmed() || !player.equals(pending.item().player())
                || now - pending.viewed() > CONFIRM_WINDOW || !match.matches()) return null;
        double paid = BzTracker.receiptCoins(match.group(3));
        if (paid <= 0 || !Double.isFinite(paid) || !ItemNames.key(pending.name()).equals(ItemNames.key(match.group(2)))
                || (match.group(1) != null && BzTracker.receiptCoins(match.group(1)) != pending.item().count())
                || (Double.isFinite(pending.price()) && Math.abs(paid - pending.price()) > .01)) return null;
        var receipt = new BzTracker.Event(now, true, pending.name(), pending.item().count(), paid);
        if (!pending.item().uuid().isEmpty()) {
            recent.put(pending.item(), new Purchase(paid, now));
            if (recent.size() > 128) recent.remove(recent.keySet().iterator().next());
        }
        pending = null;
        return receipt;
    }

    double paid(UUID player, String uuid, int count, long now) {
        Purchase purchase = recent.get(new Item(player, normalizeUuid(uuid), count));
        return purchase != null && now - purchase.time() <= LOCAL_COST_WINDOW ? purchase.price() : Double.NaN;
    }
}

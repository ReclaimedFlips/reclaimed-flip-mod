package com.reclaimedmarket.alerts;

import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Pattern;

/** Keeps purchases, craft results and sales ordered in the local ledger. */
final class CraftChatTracker {
    private static final Pattern AUCTION_COLLECTION = Pattern.compile(
            "You collected ([0-9][0-9,]*(?:\\.[0-9]+)?[kmb]?) coins? from selling "
                    + "(?:([0-9][0-9,]*)x\\s+)?(.{1,120}?) to (?:\\[[^\\]]+\\] )?[A-Za-z0-9_]{1,16} in an auction!",
            Pattern.CASE_INSENSITIVE);

    record Craft(String item, long units) {
        private static final Pattern RECEIPT = Pattern.compile("You Supercrafted (.{1,100}?)(?:\\s*x([0-9][0-9,]*))?!");

        static Craft parse(String line) {
            var matcher = RECEIPT.matcher(BzTracker.plain(line));
            if (!matcher.matches()) return null;
            try {
                String item = ItemNames.display(matcher.group(1).strip());
                String quantity = matcher.group(2);
                long units = quantity == null ? 1 : Long.parseLong(quantity.replace(",", ""));
                return item.isBlank() || units < 1 ? null : new Craft(item, units);
            } catch (NumberFormatException e) {
                return null;
            }
        }
    }

    record Recipe(long yield, List<BzTracker.Ingredient> parts) {
        List<BzTracker.Ingredient> ingredientsFor(long units) {
            if (yield < 1 || units % yield != 0) return List.of();
            long copies = units / yield;
            return parts.stream().map(part -> new BzTracker.Ingredient(part.name(), part.units() * copies)).toList();
        }
    }

    interface Recipes {
        Recipe find(String item) throws Exception;
    }

    private final BzTracker tracker;
    private final Recipes recipes;
    private final Map<String, Recipe> cache = new LinkedHashMap<>();
    private final ExecutorService worker = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "reclaimedmarket-craft-tracker");
        thread.setDaemon(true);
        return thread;
    });

    CraftChatTracker(BzTracker tracker, Recipes recipes) {
        this.tracker = tracker;
        this.recipes = recipes;
    }

    void accept(String line, long now, boolean matchPurchases, boolean hypixel) {
        BzTracker.Event trade = BzTracker.parse(line, now);
        if (trade != null) {
            worker.execute(() -> tracker.accept(trade, matchPurchases));
        } else if (hypixel) {
            Craft craft = Craft.parse(line);
            if (craft != null) {
                worker.execute(() -> acceptCraft(craft, now));
            } else if (matchPurchases) {
                var sale = AUCTION_COLLECTION.matcher(BzTracker.plain(line));
                if (sale.matches()) {
                    double units = sale.group(2) == null ? 1 : BzTracker.receiptCoins(sale.group(2));
                    var receipt = new BzTracker.Event(now, false, sale.group(3), units, BzTracker.receiptCoins(sale.group(1)));
                    worker.execute(() -> tracker.acceptAuctionSale(receipt));
                }
            }
        }
    }

    void acceptAuctionPurchase(BzTracker.Event receipt) {
        worker.execute(() -> tracker.acceptAuctionPurchase(receipt));
    }

    void acceptMenuCraft(CraftTransaction.Result result, long now) {
        worker.execute(() -> tracker.acceptCraft(result.item(), result.units(), result.ingredients(), now));
    }

    static boolean saleReceipt(String line) {
        String receipt = BzTracker.plain(line);
        return receipt.startsWith("[Bazaar] Sold ")
                || (receipt.startsWith("[Bazaar] Claimed ") && receipt.contains(" from selling "))
                || (receipt.startsWith("You collected ") && receipt.endsWith(" in an auction!"));
    }

    private void acceptCraft(Craft craft, long now) {
        List<BzTracker.Ingredient> ingredients = List.of();
        try {
            Recipe recipe = cache.get(craft.item());
            if (recipe == null) {
                recipe = recipes.find(craft.item());
                if (recipe != null) {
                    cache.put(craft.item(), recipe);
                    if (cache.size() > 128) cache.remove(cache.keySet().iterator().next());
                }
            }
            if (recipe != null) ingredients = recipe.ingredientsFor(craft.units());
        } catch (Exception ignored) {
            // Keep the confirmed output so a later sale cannot look like a costed flip.
        }
        tracker.acceptCraft(craft.item(), craft.units(), ingredients, now);
    }

    void newSession(long now, Runnable complete) {
        worker.execute(() -> {
            tracker.newSession(now);
            complete.run();
        });
    }
    void clearHistory(long now) { worker.execute(() -> tracker.clearAll(now)); }
}

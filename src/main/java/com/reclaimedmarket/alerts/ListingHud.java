package com.reclaimedmarket.alerts;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractSignEditScreen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** Reads the current Hypixel menu and displays a quote beside it. */
final class ListingHud {
    private static final int MENU_WIDTH = 176;
    private static final int REFRESH_MS = 15_000;
    private static final int SIGN_TRANSITION_MS = 5_000;

    private record Item(String name, String attributes, String uuid, int count) {}
    private record Context(boolean auction, Item item, double orderCost, double quantity) {}
    private record Quote(Context context, JsonObject data) {}

    private final AlertsCore core;
    private final BzHud hud;
    private final AuctionPurchases purchases = new AuctionPurchases();
    private UUID quotePlayer;
    private Screen lastPurchaseScreen;
    private Item bazaarProduct;
    private Item auctionItem;
    private Item flippedItem;
    private double flippedCost = Double.NaN;
    private Context context;
    private Context previous;
    private Quote quote;
    private boolean pending;
    private long nextRequest;
    private long lastContainer;
    private Screen previousScreen;
    private int ticks;

    ListingHud(AlertsCore core, BzHud hud) {
        this.core = core;
        this.hud = hud;
    }

    void register() {
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if (screen instanceof ContainerScreen || screen instanceof AbstractSignEditScreen)
                ScreenEvents.afterExtract(screen).register((current, graphics, x, y, delta) -> draw(current, graphics));
            if (screen instanceof ContainerScreen menu && orders(title(menu)))
                ScreenMouseEvents.beforeMouseClick(screen).register((current, event) -> selectOrder(menu, event.x(), event.y()));
        });
    }

    void tick(Minecraft client) {
        Screen screen = client.gui.screen();
        if (client.player == null || !core.shared() || !ItemTips.onHypixel()) {
            quotePlayer = null;
            lastPurchaseScreen = null;
            purchases.cancel();
            forget();
            previousScreen = null;
            setContext(null);
            return;
        }
        long now = System.currentTimeMillis();
        quotePlayer = client.player.getUUID();
        observePurchase(screen, now);
        if (!hud.part("listing")) {
            setContext(null);
            return;
        }
        boolean changed = screen != previousScreen;
        previousScreen = screen;
        if (!changed && ++ticks % 5 != 0) return;
        if (screen instanceof ContainerScreen menu) {
            setContext(inspect(menu));
            previous = context;
            lastContainer = now;
        } else if (screen instanceof AbstractSignEditScreen) {
            if (changed) {
                setContext(now - lastContainer <= SIGN_TRANSITION_MS ? previous : null);
                previous = null;
            }
        } else {
            setContext(null);
            if (now - lastContainer > SIGN_TRANSITION_MS) forget();
        }
        if (!core.listingQuotes) { quote=null; return; }
        if (context == null || pending || now < nextRequest) return;
        Context requested = context;
        nextRequest = now + REFRESH_MS;
        pending = true;
        JsonObject request = JsonParser.parseString(requested.item().attributes()).getAsJsonObject();
        request.addProperty("market", requested.auction() ? "auction" : "bazaar");
        String key = hud.modKey();
        if (requested.auction()) {
            request.addProperty("quantity", requested.item().count());
            String uuid = requested.item().uuid();
            String fingerprint = AuctionPurchases.fingerprint(uuid);
            if (!fingerprint.isEmpty()) {
                request.addProperty("exclude_item", fingerprint);
                if (key.matches("[A-Za-z0-9_-]{16,80}")) {
                    request.addProperty("item_uuid", uuid);
                    request.addProperty("player", quotePlayer.toString());
                }
            }
        }
        Thread worker = new Thread(() -> {
            JsonObject data;
            try {
                data = core.listingQuote(request, requested.item().name(), key);
            } catch (Exception ex) {
                data = new JsonObject();
            }
            JsonObject result = data;
            client.execute(() -> {
                pending = false;
                if (requested == context)
                    quote = new Quote(requested, key.equals(hud.modKey()) ? result : new JsonObject());
            });
        }, "reclaimed-listing-quote");
        worker.setDaemon(true);
        worker.start();
    }

    void onChat(String message) {
        var player = Minecraft.getInstance().player;
        if (player == null || !ItemTips.onHypixel()) return;
        var receipt = purchases.accept(player.getUUID(), message, System.currentTimeMillis());
        if (receipt != null) {
            hud.onAuctionPurchase(receipt);
            nextRequest = 0;
            hud.refreshAuction();
        }
    }

    private void observePurchase(Screen screen, long now) {
        boolean changed = screen != lastPurchaseScreen;
        lastPurchaseScreen = screen;
        if (!(screen instanceof ContainerScreen menu)) return;
        String name = title(menu);
        if (name.equalsIgnoreCase("Confirm Purchase")) {
            if (changed) purchases.confirm(quotePlayer, now);
            return;
        }
        if (!name.equalsIgnoreCase("BIN Auction View")) {
            if (changed) purchases.cancel();
            return;
        }
        if (menu.getMenu().getRowCount() * 9 <= 31) return;
        ItemStack button = menu.getMenu().getSlot(31).getItem();
        if (!name(button).equalsIgnoreCase("Buy Item Right Now")) return;
        ItemStack stack = menu.getMenu().getSlot(13).getItem();
        if (stack.isEmpty()) return;
        var custom = stack.get(DataComponents.CUSTOM_DATA);
        CompoundTag tag = custom == null ? new CompoundTag() : custom.copyTag();
        String uuid = tag.getCompound("ExtraAttributes").orElse(tag).getStringOr("uuid", "");
        double price = AuctionPurchases.viewPrice(lore(button));
        if (!Double.isFinite(price)) price = AuctionPurchases.viewPrice(lore(stack));
        purchases.view(quotePlayer, uuid, stack.getCount(), name(stack), price, now);
    }

    private void setContext(Context next) {
        if (java.util.Objects.equals(next, context)) return;
        context = next;
        quote = null;
        nextRequest = 0;
    }

    private void forget() {
        bazaarProduct = null;
        auctionItem = null;
        flippedItem = null;
        flippedCost = Double.NaN;
        previous = null;
    }

    private static String title(Screen screen) { return BzTracker.plain(screen.getTitle().getString()); }

    private static boolean orders(String title) {
        return title.equalsIgnoreCase("Your Bazaar Orders") || title.equalsIgnoreCase("Co-op Bazaar Orders");
    }

    private static List<String> lore(ItemStack stack) {
        var lore = stack.get(DataComponents.LORE);
        return lore == null ? List.of() : lore.lines().stream().map(Component::getString).map(BzTracker::plain).toList();
    }

    private static String name(ItemStack stack) { return BzTracker.plain(stack.getHoverName().getString()); }

    private static Item item(ItemStack stack, String name, boolean auction) {
        if (stack.isEmpty() || name.isBlank() || name.length() > 100) return null;
        var custom = stack.get(DataComponents.CUSTOM_DATA);
        CompoundTag tag = custom == null ? new CompoundTag() : custom.copyTag();
        CompoundTag attributes = tag.getCompound("ExtraAttributes").orElse(tag);
        String payload = ItemTips.tooltipData(tag, auction ? ItemTips.rarityOf(lore(stack)) : "");
        if (payload == null) {
            if (auction) return null;
            payload = "{\"attributes\":{}}";
        }
        if (auction && attributes.getStringOr("id", "").equals("PET")) {
            JsonObject request = JsonParser.parseString(payload).getAsJsonObject();
            JsonObject pet = petPricingFields(attributes.getStringOr("petInfo", ""));
            if (pet != null) request.add("pet", pet);
            payload = request.toString();
        }
        return new Item(ItemNames.display(name), payload, auction ? attributes.getStringOr("uuid", "") : "", stack.getCount());
    }

    private static JsonObject petPricingFields(String raw) {
        if (raw.isEmpty() || raw.length() > 4096) return null;
        try {
            JsonObject source = JsonParser.parseString(raw).getAsJsonObject();
            JsonObject pet = new JsonObject();
            for (String field : List.of("type", "tier", "heldItem", "skin")) {
                var value = source.get(field);
                if (value == null || value.isJsonNull()) continue;
                if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()
                        || !value.getAsString().matches("[A-Z0-9_]{0,80}")) return null;
                pet.add(field, value);
            }
            for (String field : List.of("exp", "candyUsed")) {
                var value = source.get(field);
                if (value == null || value.isJsonNull()) continue;
                if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()
                        || !Double.isFinite(value.getAsDouble()) || value.getAsDouble() < 0) return null;
                pet.add(field, value);
            }
            return pet;
        } catch (com.google.gson.JsonParseException | IllegalStateException | NumberFormatException ignored) {
            return null;
        }
    }

    private void selectOrder(ContainerScreen screen, double mouseX, double mouseY) {
        if (!hud.part("listing") || !ItemTips.onHypixel()) return;
        flippedItem = null;
        flippedCost = Double.NaN;
        int left = (screen.width - MENU_WIDTH) / 2;
        int top = (screen.height - menuHeight(screen)) / 2;
        for (int slot = 0; slot < screen.getMenu().getRowCount() * 9; slot++) {
            var target = screen.getMenu().getSlot(slot);
            if (mouseX < left + target.x - 1 || mouseX >= left + target.x + 17
                    || mouseY < top + target.y - 1 || mouseY >= top + target.y + 17)
                continue;
            ItemStack stack = target.getItem();
            var buy = ListingPrices.buyOrder(name(stack), lore(stack));
            if (buy != null) {
                flippedItem = item(stack, buy.name(), false);
                flippedCost = buy.price();
            }
            return;
        }
    }

    private Context inspect(ContainerScreen menu) {
        String title = title(menu);
        int size = menu.getMenu().getRowCount() * 9;
        if (title.equalsIgnoreCase("Create BIN Auction") || title.equalsIgnoreCase("Create Auction")
                || title.equalsIgnoreCase("Confirm BIN Auction") || title.equalsIgnoreCase("Confirm Auction")) {
            bazaarProduct = null;
            flippedItem = null;
            if (title.regionMatches(true, 0, "Create", 0, 6)) {
                ItemStack stack = size > 13 ? menu.getMenu().getSlot(13).getItem() : ItemStack.EMPTY;
                auctionItem = item(stack, name(stack), true);
            }
            return auctionItem == null ? null : new Context(true, auctionItem, Double.NaN, auctionItem.count());
        }
        auctionItem = null;
        if (title.startsWith("Bazaar ➜")) {
            flippedItem = null;
            ItemStack product = size > 13 ? menu.getMenu().getSlot(13).getItem() : ItemStack.EMPTY;
            bazaarProduct = size > 13 && name(menu.getMenu().getSlot(10).getItem()).equalsIgnoreCase("Buy Instantly")
                    ? item(product, name(product), false) : null;
            return null;
        }
        if (orders(title)) {
            bazaarProduct = null;
            return null;
        }
        boolean flip = title.equalsIgnoreCase("Flip Order") || title.equalsIgnoreCase("Order options");
        boolean sell = title.equalsIgnoreCase("At what price are you selling?") || title.equalsIgnoreCase("Confirm Sell Offer")
                || title.equalsIgnoreCase("How many do you want to sell?") || title.equalsIgnoreCase("Create Sell Offer");
        if (flip || sell) {
            Item product = flippedItem == null ? bazaarProduct : flippedItem;
            if (product == null || (flip && flippedItem == null)) return null;
            double quantity = Double.NaN;
            if (title.equalsIgnoreCase("Confirm Sell Offer")) {
                for (int slot = 0; slot < size && Double.isNaN(quantity); slot++)
                    quantity = ListingPrices.quantity(lore(menu.getMenu().getSlot(slot).getItem()));
            }
            return new Context(false, product, flippedItem == null ? Double.NaN : flippedCost, quantity);
        }
        forget();
        return null;
    }

    private static int menuHeight(ContainerScreen menu) { return 114 + menu.getMenu().getRowCount() * 18; }

    private static double amount(JsonObject data, String key) {
        return data.has(key) && !data.get(key).isJsonNull() ? data.get(key).getAsDouble() : Double.NaN;
    }

    private static String coins(double amount) {
        return new DecimalFormat("#,##0.##", DecimalFormatSymbols.getInstance(Locale.US)).format(amount);
    }

    private List<String> lines() {
        var lines = new ArrayList<String>();
        lines.add(context.auction() ? "Auction listing · " + context.item().name() : "Bazaar sell offer · " + context.item().name());
        JsonObject data = quote == null ? new JsonObject() : quote.data();
        if (context.auction()) {
            double paid = amount(data, "paid"), bin = amount(data, "bin");
            if (!Double.isFinite(paid) && quotePlayer != null) {
                paid = purchases.paid(quotePlayer, context.item().uuid(), context.item().count(), System.currentTimeMillis());
            }
            if ((!data.has("bin_excludes_item") || !data.get("bin_excludes_item").getAsBoolean())
                    && Double.isFinite(paid) && Double.isFinite(bin)
                    && Math.abs(bin * context.quantity() - paid) <= .01) {
                bin = Double.NaN;
            }
            lines.add(Double.isFinite(paid) ? "Paid: " + coins(paid) : "Paid: untracked");
            String missingBin = data.has("pet_no_match") ? "No matching pet BIN found"
                    : data.has("pet_details_missing") ? "Pet details unavailable" : "Matching BIN unavailable";
            lines.add(Double.isFinite(bin) ? "Matching BIN: " + coins(bin) + (context.quantity() > 1 ? " / item" : "")
                    : quote == null ? "Checking matching BIN…" : missingBin);
            if(Double.isFinite(paid)&&paid>0){
                long floor=SmartTools.breakEven(paid);
                if(floor>0)lines.add("Break-even ~"+String.format("%,d",floor));
                double target=Math.floor(bin*context.quantity())-1;
                if(Double.isFinite(target)&&target>0){
                    double profit=SmartTools.net(target)-paid;
                    lines.add((profit<0?"Loss at ":"Target ")+coins(target)+" · "+BzHud.coins(profit));
                }
                lines.add("Std. fees, excludes duration");
            }
            return lines;
        }
        double paid = context.orderCost(), quantity = context.quantity();
        if (!Double.isFinite(paid) && hud.matchPurchases()) {
            paid = hud.tracker.trackedUnitCost(context.item().name(), Double.isFinite(quantity) ? quantity : 1);
        }
        String costLabel = Double.isFinite(context.orderCost()) ? "Order paid: " : Double.isFinite(quantity) ? "Tracked cost: " : "Next tracked unit: ";
        lines.add(costLabel + (Double.isFinite(paid) ? coins(paid) + " / item" : "untracked"));
        double offer = amount(data, "offer");
        if (!Double.isFinite(offer)) {
            lines.add(quote == null ? "Checking Bazaar price…" : "Bazaar quote unavailable");
            return lines;
        }
        lines.add("Top sell offer: " + coins(offer) + " / item");
        boolean known = Double.isFinite(quantity) || Double.isFinite(context.orderCost());
        var suggested = ListingPrices.suggest(amount(data, "bid"), offer, known ? paid : Double.NaN, amount(data, "tax"));
        if (Double.isFinite(suggested.target())) lines.add((known && Double.isFinite(paid) ? "Suggested sell: " : "Market sell target: ") + coins(suggested.target()) + " / item");
        else if (suggested.crossesBid()) lines.add("Spread too narrow to undercut");
        else if (suggested.belowCost()) lines.add("Break-even: " + coins(suggested.breakEven()) + " / item");
        if(Double.isFinite(suggested.breakEven())&&!suggested.belowCost())
            lines.add("Break-even: "+String.format("%,.1f",suggested.breakEven()));
        if(Double.isFinite(suggested.target())&&known&&Double.isFinite(paid))
            lines.add("Est. net / item: "+BzHud.coins(suggested.target()*(1-amount(data,"tax"))-paid));
        return lines;
    }

    private void draw(Screen screen, GuiGraphicsExtractor graphics) {
        if (context == null || screen != previousScreen || !hud.part("listing")) return;
        if (quote != null && quote.context() != context) return;
        var font = Minecraft.getInstance().font;
        List<String> lines = lines();
        int width = lines.stream().mapToInt(font::width).max().orElse(0) + 12;
        int height = lines.size() * 11 + 8;
        int x = 5, y = 5;
        if (screen instanceof ContainerScreen menu) {
            int left = (screen.width - MENU_WIDTH) / 2;
            int top = (screen.height - menuHeight(menu)) / 2;
            int side = screen.width - (left + MENU_WIDTH + 10);
            if (side >= width || (top < height + 6 && side >= 120)) {
                x = left + MENU_WIDTH + 5;
                y = Math.max(4, top);
                width = Math.min(width, side);
            } else {
                width = Math.min(width, screen.width - 10);
                x = (screen.width - width) / 2;
                y = Math.max(4, top - height - 3);
            }
        } else width = Math.min(width, screen.width - 10);
        graphics.fill(x, y, x + width, y + height, 0xE6061E22);
        for (int i = 0; i < lines.size(); i++)
            graphics.text(font, font.plainSubstrByWidth(lines.get(i), width - 12), x + 6, y + 4 + 11 * i, i == 0 ? 0xFFF0B93A : 0xFFEDEDED);
    }
}

package com.reclaimedmarket.alerts;

import com.mojang.serialization.JsonOps;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NumericTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Adds a few lines under an item's tooltip when you hover it: what a buy order costs, what instant buy costs, and what the craft costs.
 * DISPLAY ONLY. The numbers come from Reclaimed Flip (reclaimedflip.com by default). Nothing is sent to Hypixel and nothing is clicked.
 * Fabric's tooltip event is looked up while the game runs, because its exact shape changes between versions. If it is missing,
 * the mod works as before and only this feature is off.
 */
final class ItemTips {
    private ItemTips() { }

    private static final class Entry { volatile long t; volatile List<String> lines = List.of(); volatile boolean busy; }
    private static final Map<String, Entry> CACHE = new ConcurrentHashMap<>();
    private static final long FRESH_MS = 20_000;

    /** True if the tooltip event was found and hooked. */
    static boolean register(AlertsCore core) {
        try {
            Class<?> cb = Class.forName("net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback");
            Object event = cb.getField("EVENT").get(null);
            Object listener = Proxy.newProxyInstance(cb.getClassLoader(), new Class<?>[] { cb }, (proxy, method, args) -> {
                if (method.getDeclaringClass() == Object.class) {
                    switch (method.getName()) { case "hashCode": return 0; case "equals": return proxy == args[0]; default: return "ReclaimedFlipTips"; }
                }
                try { add(core, args); } catch (Throwable ignored) { }
                return null;
            });
            Class.forName("net.fabricmc.fabric.api.event.Event").getMethod("register", Object.class).invoke(event, listener);
            return true;
        } catch (Throwable t) { return false; }
    }

    @SuppressWarnings("unchecked")
    private static void add(AlertsCore core, Object[] args) {
        if ((!core.tips && !core.uuidTips) || args == null || !onHypixel()) return;
        List<Object> lines = null;
        for (Object a : args) if (a instanceof List) lines = (List<Object>) a;
        if (lines == null || lines.isEmpty() || !(lines.get(0) instanceof Component)) return;
        if(core.uuidTips && args[0] instanceof ItemStack hovered){
            String id=HoverCheck.uuid(hovered);
            if(!id.isEmpty()) lines.add(Component.literal("Item UUID: "+id).withStyle(ChatFormatting.DARK_AQUA));
        }
        if(!core.tips)return;
        String name = ((Component) lines.get(0)).getString();
        if (name == null || name.isBlank() || name.length() > 80) return;
        String request = null;
        if (args[0] instanceof ItemStack stack) {
            CustomData custom = stack.get(DataComponents.CUSTOM_DATA);
            var lore = stack.get(DataComponents.LORE);
            String rarity = lore == null ? "" : rarityOf(lore.lines().stream().map(Component::getString).toList());
            if (rarity.isEmpty()) rarity = rarityOf(lines.stream().filter(Component.class::isInstance)
                    .map(Component.class::cast).map(Component::getString).toList());
            if (custom != null) request = tooltipData(custom.copyTag(), rarity);
        }
        final String payload = request;
        Entry e = CACHE.computeIfAbsent(payload == null ? "name:" + name : payload, k -> new Entry());
        long now = System.currentTimeMillis();
        if (!e.busy && now - e.t > FRESH_MS) {
            e.busy = true;
            Thread t = new Thread(() -> {
                try { e.lines = payload == null ? core.basicTooltip(name) : core.itemTooltip(payload, name); }
                catch (Exception ex) { e.lines = List.of(); }
                e.t = System.currentTimeMillis(); e.busy = false;
            }, "reclaimedmarket-tip");
            t.setDaemon(true); t.start();
        }
        if (e.lines.isEmpty()) return;
        lines.add(Component.literal("Reclaimed Flip").withStyle(ChatFormatting.GOLD));
        for (String l : e.lines) lines.add(Component.literal(l).withStyle(ChatFormatting.GRAY));
        if (CACHE.size() > 2000) CACHE.clear();
    }

    private static final Pattern RARITY = Pattern.compile(
            "\\b(VERY SPECIAL|UNCOMMON|COMMON|RARE|EPIC|LEGENDARY|MYTHIC|DIVINE|SPECIAL|SUPREME|ULTIMATE)\\b");

    private static final Pattern RARITY_MARKER = Pattern.compile("^[a-z]\\s+|\\s+[a-z]$");

    static String rarityOf(List<String> lore) {
        for (int i = lore.size() - 1; i >= 0; i--) {
            String line = RARITY_MARKER.matcher(BzTracker.plain(lore.get(i)).strip()).replaceAll("");
            if (!line.equals(line.toUpperCase(Locale.ROOT))) continue;
            var matcher = RARITY.matcher(line);
            if (matcher.find()) return matcher.group(1);
        }
        return "";
    }

    private static final Pattern CODE = Pattern.compile("[A-Za-z0-9_+]{1,64}");
    private static final Pattern ITEM_ID = Pattern.compile("[A-Z0-9_]{1,80}");
    private static final String[] TEXT_FIELDS = {
            "modifier", "power_ability_scroll", "skin", "dye_item", "party_hat_color", "party_hat_emoji",
            "talisman_enrichment", "drill_part_engine", "drill_part_fuel_tank", "drill_part_upgrade_module"
    };
    private static final String[] NUMBER_FIELDS = {
            "upgrade_level", "dungeon_item_level", "boss_tier", "rarity_upgrades", "hot_potato_count",
            "fuming_potato_count", "baseStatBoostPercentage", "item_tier", "winning_bid", "additional_coins",
            "thunder_charge", "party_hat_year", "new_years_cake", "art_of_war_count", "art_of_peace_applied",
            "artOfPeaceApplied", "wood_singularity_count", "mana_disintegrator_count", "jalapeno_count",
            "farming_for_dummies_count", "champion_combat_xp", "expertise_kills", "compact_blocks",
            "hecatomb_s_runs", "silex", "wet_book_count", "divan_powder_coating", "ethermerge", "polarvoid_count"
    };

    /** Builds a request from the item's ID, visible rarity and allowlisted pricing fields. */
    static String tooltipData(CompoundTag custom, String rarity) {
        CompoundTag source = custom.getCompound("ExtraAttributes").orElse(custom);
        if (!(source.get("id") instanceof StringTag id) || !ITEM_ID.matcher(id.value()).matches()) return null;
        CompoundTag out = new CompoundTag();
        for (String field : TEXT_FIELDS) {
            Tag value = source.get(field);
            if (isCode(value)) out.put(field, value);
        }
        for (String field : NUMBER_FIELDS) {
            Tag value = source.get(field);
            if (isNumber(value)) out.put(field, value);
        }
        if (source.get("is_shiny") instanceof NumericTag shiny && shiny.doubleValue() == 1) {
            out.putInt("is_shiny", 1);
        }
        for (String field : List.of("enchantments", "runes", "attributes", "booster_tiers")) {
            if (!(source.get(field) instanceof CompoundTag values)) continue;
            CompoundTag numbers = new CompoundTag();
            for (var entry : values.entrySet()) {
                if (CODE.matcher(entry.getKey()).matches() && isNumber(entry.getValue())) {
                    numbers.put(entry.getKey(), entry.getValue());
                }
            }
            if (!numbers.isEmpty()) out.put(field, numbers);
        }
        for (String field : List.of("sinker", "line", "hook", "rod_part")) {
            if (source.get(field) instanceof CompoundTag part && isCode(part.get("part"))) {
                CompoundTag value = new CompoundTag();
                value.put("part", part.get("part"));
                out.put(field, value);
            }
        }
        Tag scrolls = source.get("ability_scroll");
        if (isCode(scrolls)) out.put("ability_scroll", scrolls);
        else if (scrolls instanceof ListTag list) putCodes(out, "ability_scroll", list);

        if (source.get("gems") instanceof CompoundTag gems) {
            CompoundTag prices = new CompoundTag();
            if (gems.get("unlocked_slots") instanceof ListTag slots) putCodes(prices, "unlocked_slots", slots);
            for (var entry : gems.entrySet()) {
                String key = entry.getKey();
                if (!key.matches("[A-Z]+_[0-9]+(?:_gem)?")) continue;
                Tag value = entry.getValue();
                if (isCode(value)) prices.put(key, value);
                else if (value instanceof CompoundTag gem && isCode(gem.get("quality"))) {
                    CompoundTag quality = new CompoundTag();
                    quality.put("quality", gem.get("quality"));
                    prices.put(key, quality);
                }
            }
            if (!prices.isEmpty()) out.put("gems", prices);
        }
        out.put("id", id);
        var request = new com.google.gson.JsonObject();
        request.addProperty("rarity", rarity);
        if (!rarity.isEmpty()) {
            String exclusion = AuctionPurchases.fingerprint(source.getStringOr("uuid", ""));
            if (!exclusion.isEmpty()) request.addProperty("exclude_item", exclusion);
        }
        request.add("attributes", NbtOps.INSTANCE.convertTo(JsonOps.INSTANCE, out));
        String payload = request.toString();
        return payload.length() <= 16000 ? payload : null;
    }

    private static void putCodes(CompoundTag out, String field, ListTag values) {
        ListTag codes = new ListTag();
        for (Tag value : values) if (isCode(value)) codes.add(value);
        if (!codes.isEmpty()) out.put(field, codes);
    }

    private static boolean isCode(Tag value) {
        return value instanceof StringTag text && CODE.matcher(text.value()).matches();
    }

    private static boolean isNumber(Tag value) {
        return value instanceof NumericTag number && Double.isFinite(number.doubleValue());
    }

    static boolean onHypixel() {
        ServerData server = Minecraft.getInstance().getCurrentServer();
        if (server == null || server.ip == null) return false;
        String host = server.ip.toLowerCase(Locale.ROOT).split(":", 2)[0];
        return host.equals("hypixel.net") || host.endsWith(".hypixel.net");
    }
}

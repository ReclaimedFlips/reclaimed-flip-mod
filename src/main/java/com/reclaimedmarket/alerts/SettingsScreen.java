package com.reclaimedmarket.alerts;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * The settings menu (type /rm). Every button just changes an alert filter in Reclaimed Flip on your own PC.
 * Nothing here touches the game or the server. A "dropdown" opens a list of choices to pick from.
 */
public class SettingsScreen extends Screen {
    /** One dropdown: which setting it changes, what to type for the app, and the choices. */
    private static final class Dd {
        final String key, cmd, title, short_; final double[] vals; final String[] labels;
        Dd(String key, String cmd, String title, String short_, double[] vals, String[] labels) { this.key = key; this.cmd = cmd; this.title = title; this.short_ = short_; this.vals = vals; this.labels = labels; }
    }

    private static final Dd PROFIT = new Dd("alert_min_profit", "profit", "Smallest Bazaar profit", "Min profit",
            new double[]{0, 50, 100, 250, 500, 1e3, 5e3, 1e4}, new String[]{"Any", "50", "100", "250", "500", "1k", "5k", "10k"});
    private static final Dd AH_PROFIT = new Dd("alert_ah_min_profit", "ahprofit", "Smallest Auction profit", "Min profit",
            new double[]{0, 5e4, 1e5, 2.5e5, 5e5, 1e6, 5e6, 1e7}, new String[]{"Any", "50k", "100k", "250k", "500k", "1m", "5m", "10m"});
    private static final Dd CONF = new Dd("alert_min_conf", "conf", "Lowest confidence", "Min confidence",
            new double[]{0, 40, 50, 60, 70, 80, 90}, new String[]{"Any", "40", "50", "60", "70", "80", "90"});
    private static final Dd VOL = new Dd("alert_min_volume", "volume", "Smallest weekly Bazaar volume", "Min Bazaar volume",
            new double[]{1e3, 1e4, 5e4, 1e5, 5e5, 1e6}, new String[]{"1k", "10k", "50k", "100k", "500k", "1m"});
    private static final Dd PURSE = new Dd("bankroll", "purse", "Your purse", "Purse",
            new double[]{0}, new String[]{"Not set"});
    private static boolean typed(Dd d) { return d == PURSE || d == PROFIT || d == AH_PROFIT || d == VOL; }

    private static final String[][] TYPES = {{"alert_bz", "bazaar", "Bazaar flips"}, {"alert_ah", "auction", "Auction flips"},
            {"alert_crb", "craftbz", "Crafts, Bazaar"}, {"alert_cra", "craftah", "Crafts, Auction"}};

    private final AlertsCore core;
    private final Map<String, String> s;
    private final List<String> blocks = new ArrayList<>();
    private Dd picking = null;
    private boolean pickingClick = false;
    private boolean pickingParts = false;
    private boolean showingBlocks;
    private boolean addingBlock;
    private boolean blockBusy;
    private int blockPage;
    private int blockLookup;
    private String blockNote = "";
    private boolean showingRecap = false;
    private boolean showingSessionProfit;
    private String craftNote = "";
    private BzTracker.Recap recap;
    private String alertSummary = "";
    private long nextSummaryAt;
    private int tab;
    private final List<Consumer<GuiGraphicsExtractor>> deco = new ArrayList<>();
    private String boxText = "";
    private volatile String note = "Reclaimed Flip Alerts";

    private final BzHud hud;

    public SettingsScreen(AlertsCore core, Map<String, String> settings) { this(core, settings, BzHud.INSTANCE); }

    public SettingsScreen(AlertsCore core, Map<String, String> settings, BzHud hud) {
        this(core, settings, hud, false);
    }

    SettingsScreen(AlertsCore core, Map<String, String> settings, BzHud hud, boolean openAlertsTab) {
        super(Component.literal("Reclaimed Flip Alerts"));
        this.core = core; this.s = settings; this.hud = hud;
        this.tab = openAlertsTab ? ALERTS_TAB : 0;
        loadBlocks(settings.getOrDefault("blocks", ""));
    }

    // ---- sending changes to the app (never blocks the game) ----
    private void send(String command) {
        Thread t = new Thread(() -> {
            List<String> r = core.command(command);
            if (!r.isEmpty() && r.get(0).startsWith("Could not reach")) { note = "Cannot reach Reclaimed Flip. Is it running?"; }
        }, "reclaimedmarket-menu");
        t.setDaemon(true); t.start();
    }

    private boolean on(String key) { return "1".equals(s.get(key)); }

    private static String num(double v) { return v == Math.rint(v) ? String.valueOf((long) v) : String.valueOf(v); }

    private String current(Dd d) {
        double v; try { v = Double.parseDouble(s.getOrDefault(d.key, "0")); } catch (NumberFormatException e) { v = 0; }
        for (int i = 0; i < d.vals.length; i++) if (Math.abs(d.vals[i] - v) < 1e-9) return d.labels[i];
        return AlertsCore.shortNum(v);
    }

    // ---- look: dark teal backdrop, one card per tab, label + short explanation + small button (Reclaimed Flip colours) ----
    private static final int GOLD = 0xFFF0B93A, TEAL = 0xFF7FD6DC, WHITE = 0xFFEDEDED, GRAY = 0xFF9FB4B8;
    private static final int ROW = 25, HEAD = 20, PAD = 4, PW = 360;
    private static final int ALERTS_TAB = 2;
    private static final String[] TABS = {"Bazaar", "Auctions", "Alerts", "Search", "Stats", "Profit", "Tools"};

    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        super.extractBackground(g, mouseX, mouseY, delta);
        g.fillGradient(0, 0, this.width, this.height, 0xEA081416, 0xF21A2F32);
        for (Consumer<GuiGraphicsExtractor> d : deco) d.accept(g);
    }

    private void text(int x, int y, String s, int color) { deco.add(g -> g.text(this.font, s, x, y, color)); }

    private int px() { return this.width / 2 - PW / 2; }

    /** The card behind a tab's rows. Returns the y of the first row. */
    private int card(int y, String title, int h) {
        final int x = px();
        deco.add(g -> { g.fill(x, y, x + PW, y + h, 0xFA12292C); g.outline(x, y, PW, h, 0x80436265); g.fill(x, y, x + PW, y + 1, 0xC0806A37); });
        text(x + 9, y + 6, title, GOLD);
        return y + HEAD;
    }

    /** One setting: a label, a one-line explanation under it, and a small button on the right. */
    private Button row(int y, int index, String label, String desc, String shown, Button.OnPress press) {
        final int x = px();
        if (index > 0) deco.add(g -> g.fill(x + 9, y, x + PW - 9, y + 1, 0x337FD6DC));
        text(x + 9, y + 4, label, WHITE);
        text(x + 9, y + 14, desc, GRAY);
        return addRenderableWidget(Button.builder(Component.literal(shown), press).bounds(x + PW - 104, y + 4, 96, 16).build());
    }

    private void header(int cx, String sub) {
        deco.add(g -> g.fill(0, 0, this.width, 2, GOLD));
        deco.add(g -> g.centeredText(this.font, "RECLAIMED FLIP", cx, 8, GOLD));
        if (!sub.isEmpty()) deco.add(g -> g.centeredText(this.font, sub, cx, 19, GRAY));
    }

    private void rebuild() { if (box != null) boxText = box.getValue(); rebuildWidgets(); }

    private EditBox box;
    private EditBox priceBox;
    private String priceText = "";      // optional: only block items cheaper than this

    private static String onOff(boolean b) { return b ? "On" : "Off"; }

    @Override
    protected void init() {
        box = null; deco.clear();
        int cx = this.width / 2;
        if (pickingClick) { initClickPicker(cx); return; }
        if (pickingParts) { initPartsScreen(cx); return; }
        if (showingRecap) { initRecap(cx); return; }
        if (showingSessionProfit) { initSessionProfit(cx); return; }
        if (picking != null) { initPicker(cx); return; }
        if (showingBlocks) {
            if (addingBlock) initAddBlock(cx);
            else initBlockList(cx);
            return;
        }
        header(cx, "");
        addRenderableWidget(Button.builder(Component.literal("Purse: " + current(PURSE)), btn -> {
            picking = PURSE;
            rebuild();
        }).bounds(px(), 5, 100, 16).build());
        deco.add(g -> {
            long now = System.currentTimeMillis();
            if (now >= nextSummaryAt) {
                alertSummary = core.alertStatus();
                nextSummaryAt = now + 1000;
            }
            g.centeredText(this.font, alertSummary, cx, 19, GRAY);
        });
        int n = TABS.length, x = px(), tw = (PW - 4 * (n - 1)) / n;
        for (int i = 0; i < n; i++) {
            final int idx = i;
            Component label = Component.literal(TABS[i]);
            if (i == tab) label = Component.literal(TABS[i]).withStyle(ChatFormatting.GOLD);
            addRenderableWidget(Button.builder(label, btn -> { if (tab != idx) { tab = idx; boxText = ""; if (idx == 4 && statRows.isEmpty()) loadStats(); rebuild(); } }).bounds(x + i * (tw + 4), 32, tw, 18).build());
        }
        deco.add(g -> g.fill(x + tab * (tw + 4), 50, x + tab * (tw + 4) + tw, 52, GOLD));
        if (tab == 0) initBazaarTab(); else if (tab == 1) initAuctionTab(); else if (tab == ALERTS_TAB) initGeneralTab(); else if (tab == 3) initSearchTab(); else if (tab == 4) initStatsTab(); else if(tab==6)initToolsTab(); else initProfitTab();
        addRenderableWidget(Button.builder(Component.literal("Done"), btn -> this.onClose()).bounds(x + PW - 56, 6, 56, 18).build());
        addRenderableWidget(Button.builder(Component.literal("Join our Discord"), btn -> Link.open(Link.DISCORD))
                .bounds(x + (PW - 150) / 2, this.height - 24, 150, 18).build());
    }

    /** A row with an On/Off button for one of the flip types. */
    private void toggleRow(int y, int index, String key, String cmd, String label, String desc) {
        row(y, index, label, desc, onOff(on(key)), btn -> {
            boolean now = !on(key); s.put(key, now ? "1" : "0"); send(cmd + (now ? " on" : " off")); btn.setMessage(Component.literal(onOff(now)));
        });
    }

    /** A row whose button opens a list of choices. */
    private void pickRow(int y, int index, Dd dd, String desc) {
        row(y, index, dd.short_, desc, current(dd) + "", btn -> { picking = dd; rebuild(); });
    }

    private void initBazaarTab() {
        if (core.shared() && "0".equals(s.getOrDefault("bankroll", "0"))) {
            int y = card(56, "Set up Bazaar alerts", 108);
            text(px() + 9, y, "Set the most you are willing to spend on one flip.", GRAY);
            addRenderableWidget(Button.builder(Component.literal("Set your purse"), btn -> {
                picking = PURSE;
                rebuild();
            }).bounds(px() + 9, y + 22, 122, 20).build());
            blockMenuRow(y + 50, 0, "bazaar");
            return;
        }
        int y = card(56, "Bazaar alerts", HEAD + 5 * ROW + PAD), i = 0;
        toggleRow(y, i++, "alert_bz", "bazaar", "Bazaar flips", "Buy order, then sell offer");
        y += ROW; toggleRow(y, i++, "alert_crb", "craftbz", "Crafts, Bazaar", "Craft from Bazaar, sell on Bazaar");
        y += ROW; pickRow(y, i++, PROFIT, "Shows only flips with this profit or more");
        y += ROW; pickRow(y, i++, VOL, "Hides items that sell slowly");
        y += ROW; blockMenuRow(y, i, "bazaar");
    }

    private void initAuctionTab() {
        int y = card(56, "Auction House alerts", HEAD + (core.shared() ? 5 : 4) * ROW + PAD), i = 0;
        toggleRow(y, i++, "alert_ah", "auction", "Buy It Now", "Flip listings from the Auction House");
        if (core.shared()) {
            y += ROW; toggleRow(y, i++, "alert_bids", "bids", "Regular bidding", "Bid auctions ending soon");
        }
        y += ROW; toggleRow(y, i++, "alert_cra", "craftah", "Auction crafts", "Craft an item and sell it at Auction");
        y += ROW; pickRow(y, i++, AH_PROFIT, "Estimated coins per item after fees");
        y += ROW; blockMenuRow(y, i, "auction");
        int previewTop = y + ROW + PAD + 6;
        if (previewTop + 42 <= this.height - 26) {
            int previewY = card(previewTop, "Example chat alert", 42);
            text(px() + 9, previewY, "[RM]  Necromancer Sword  +504k estimated", TEAL);
            text(px() + 9, previewY + 10, "Auction: Buy 4.2M, typical sale 4.8M", GRAY);
        }
    }

    private void initToolsTab(){
        int x=px(),y=card(56,"Flip tools",HEAD+6*ROW+PAD);
        row(y,0,"Portfolio","Search purchases and crafting costs","View",b->Minecraft.getInstance().gui.setScreen(new LedgerScreen(hud.tracker,this,false,1)));
        row(y+ROW,1,"Profit history","See gains and losses by market","View",b->Minecraft.getInstance().gui.setScreen(new LedgerScreen(hud.tracker,this,true,1)));
        row(y+2*ROW,2,"Profit tones","Pitch changes at 1M and 5M",onOff(core.tonesOn()),b->{core.toggleTones();rebuild();});
        row(y+3*ROW,3,"Ending soon","Manual bids only. Use /rm sniper 90",core.shared()?core.bidWindow():"Shared only",b->{
            if(!core.shared())return;
            core.nextWindow();
            s.put("alert_bids",core.kBid?"1":"0");
            rebuild();
        });
        text(x+9,y+4*ROW+6,"Craft guide   /rm craft Greater Backpack",WHITE);
        text(x+9,y+4*ROW+21,"Price alert   /rm watch below 20k Absolute Ender Pearl",WHITE);
        if(hud!=null&&hud.coach!=null)addRenderableWidget(Button.builder(Component.literal("Profit Coach"),b->Minecraft.getInstance().gui.setScreen(new CoachScreen(hud.coach))).bounds(x+8,y+4*ROW+33,PW/2-10,17).build());
        addRenderableWidget(Button.builder(Component.literal("Privacy"),b->Minecraft.getInstance().gui.setScreen(new PrivacyScreen(core,hud))).bounds(x+PW/2+2,y+4*ROW+33,PW/2-10,17).build());
    }

    private void initGeneralTab() {
        int y = card(56, "All alerts", HEAD + 6 * ROW + PAD), i = 0;
        row(y, i++, "Alerts", "Turn flip alerts on or off", onOff(on("alerts_on")), btn -> {
            boolean now = !on("alerts_on");
            double pv = 0; try { pv = Double.parseDouble(s.getOrDefault("bankroll", "0")); } catch (NumberFormatException e) { }
            if (now && pv <= 0) { purseNote = "Set your purse first. Alerts cannot start without it."; picking = PURSE; rebuild(); return; }
            s.put("alerts_on", now ? "1" : "0"); send(now ? "on" : "off"); btn.setMessage(Component.literal(onOff(now)));
        });
        y += ROW; pickRow(y, i++, PURSE, "Required. Coins you can spend on one flip");
        y += ROW; pickRow(y, i++, CONF, "Estimated risk of a flip. Higher = safer");
        y += ROW; row(y, i++, "Chat lines", "Each alert as a chat message", onOff(core.chat), btn -> { core.command("chat " + (core.chat ? "off" : "on")); btn.setMessage(Component.literal(onOff(core.chat))); });
        y += ROW; row(y, i++, "Above hotbar", "A short line above your hotbar", onOff(core.bar), btn -> { core.command("bar " + (core.bar ? "off" : "on")); btn.setMessage(Component.literal(onOff(core.bar))); });
        y += ROW; row(y, i, "Click alert", "Open in game, fill chat, or open the website", AlertsCore.clickLabel(core.click), btn -> { pickingClick = true; rebuild(); });
    }

    private final List<String[]> sugg = new ArrayList<>();
    private String suggNote = "";

    private String scope = "both";   // which side a new block applies to: both, bazaar or auction

    private static String marketLabel(String entry) {
        String rule = entry.toLowerCase(Locale.ROOT);
        if (rule.startsWith("bazaar:")) return "Bazaar";
        if (rule.startsWith("auction:")) return "Auction House";
        return "Both markets";
    }

    private void loadBlocks(String entries) {
        blocks.clear();
        for (String entry : entries.split("\t"))
            if (!entry.isBlank()) blocks.add(entry.strip());
    }

    private void blockMenuRow(int y, int index, String market) {
        row(y, index, "Blocked items", "View and edit all Bazaar and Auction House rules", "Open", button -> {
            openBlockList(market);
            rebuild();
        });
    }

    void openBlockList(String market) {
        if (core.shared()) loadBlocks(core.localBlocks.replace("|", "\t"));
        scope = market;
        showingBlocks = true;
        blockPage = 0;
        blockNote = "";
    }

    static int blockPageCount(int entries, int perPage) {
        return Math.max(1, (entries + perPage - 1) / perPage);
    }

    private void initBlockList(int cx) {
        header(cx, "Blocked items");
        int x = px(), footer = height - 27;
        int perPage = Math.max(1, (footer - 93) / 23);
        int pages = blockPageCount(blocks.size(), perPage);
        blockPage = Math.clamp(blockPage, 0, pages - 1);
        addRenderableWidget(Button.builder(Component.literal("Back"), btn -> {
            showingBlocks = false;
            rebuild();
        }).bounds(x, 31, 64, 18).build());
        addRenderableWidget(Button.builder(Component.literal("Copy to share"), btn -> {
            String sharedList = BlockListShare.forClipboard(blocks);
            Minecraft.getInstance().keyboardHandler.setClipboard(sharedList);
            blockNote = sharedList.startsWith("```text\n") ? "Copied. Paste into Discord or a message."
                    : "Copied. Share longer lists in a text file.";
            rebuild();
        }).bounds(x + 72, 31, 80, 18).tooltip(Tooltip.create(Component.literal("Copy all your block rules to share.")))
                .build()).active = !blockBusy && !blocks.isEmpty();
        addRenderableWidget(Button.builder(Component.literal("Import list"), btn -> pasteBlockList())
                .bounds(x + 160, 31, 80, 18)
                .tooltip(Tooltip.create(Component.literal("Add rules from a shared list on your clipboard.")))
                .build()).active = !blockBusy;
        addRenderableWidget(Button.builder(Component.literal("Add block"), btn -> {
            addingBlock = true;
            boxText = "";
            priceText = "";
            sugg.clear();
            suggNote = "";
            rebuild();
        }).bounds(x + PW - 86, 31, 86, 18).build()).active = !blockBusy;
        int y = card(68, blocks.size() + (blocks.size() == 1 ? " blocked rule" : " blocked rules"), footer - 75);
        if (blocks.isEmpty()) text(x + 9, y + 6, "Your blocklist is empty.", GRAY);
        int first = blockPage * perPage, end = Math.min(first + perPage, blocks.size());
        for (int i = first; i < end; i++) {
            String entry = blocks.get(i);
            int ry = y + (i - first) * 23;
            deco.add(g -> g.fill(x + 8, ry, x + PW - 8, ry + 1, 0x337FD6DC));
            String label = itemLabel(entry);
            text(x + 9, ry + 3, fit(label, PW - 83), WHITE);
            text(x + 9, ry + 13, marketLabel(entry), GRAY);
            addRenderableWidget(Button.builder(Component.literal("Remove"), btn -> changeBlock(entry, false))
                    .bounds(x + PW - 69, ry + 2, 60, 18)
                    .tooltip(Tooltip.create(Component.literal(entry))).build()).active = !blockBusy;
        }
        if (pages > 1) {
            addRenderableWidget(Button.builder(Component.literal("Previous"), btn -> { blockPage--; rebuild(); })
                    .bounds(x, footer, 68, 18).build()).active = blockPage > 0;
            addRenderableWidget(Button.builder(Component.literal("Next"), btn -> { blockPage++; rebuild(); })
                    .bounds(x + PW - 68, footer, 68, 18).build()).active = blockPage + 1 < pages;
        }
        if (pages > 1) {
            String page = (blockPage + 1) + " / " + pages;
            deco.add(g -> g.centeredText(font, page, cx, footer + 5, GRAY));
        }
        if (!blockNote.isEmpty()) {
            String status = fit(blockNote, PW - 18);
            deco.add(g -> g.centeredText(font, status, cx, 54, GRAY));
        }
    }

    private void pasteBlockList() {
        Minecraft client = Minecraft.getInstance();
        String clipboard = client.keyboardHandler.getClipboard();
        blockBusy = true;
        blockNote = "Pasting rules…";
        rebuild();
        Thread worker = new Thread(() -> {
            String note;
            String rules = null;
            try {
                note = core.importBlockList(clipboard);
                rules = core.shared() ? core.localBlocks.replace("|", "\t") : core.settings().get("blocks");
            } catch (Exception ex) {
                note = "Could not refresh blocked items.";
            }
            String result = note;
            String updatedRules = rules;
            client.execute(() -> {
                blockBusy = false;
                if (client.gui.screen() != this) return;
                if (updatedRules != null) loadBlocks(updatedRules);
                blockNote = result;
                rebuild();
            });
        }, "reclaimedmarket-paste-blocks");
        worker.setDaemon(true);
        worker.start();
    }

    private static String bare(String entry) {
        int i = entry.indexOf(':');
        if (i > 0) { String h = entry.substring(0, i).toLowerCase(); if (h.equals("bazaar") || h.equals("auction")) return entry.substring(i + 1).trim(); }
        return entry;
    }

    private String scopePrefix() { return scope.equals("both") ? "" : scope + ":"; }

    private static String itemLabel(String full) {
        String entry = bare(full);
        java.util.regex.Matcher um = java.util.regex.Pattern.compile("\\s+under:(\\S+)$", java.util.regex.Pattern.CASE_INSENSITIVE).matcher(entry);
        if (um.find()) return itemLabel(entry.substring(0, um.start())) + " <" + um.group(1);      // "has rune <5m"
        if (entry.toLowerCase().contains("with:")) {            // a modifier rule: "with:rune" shows as "has rune", "#HYPERION with:withered" as "Hyperion has withered"
            String[] p = entry.split("(?i)\\s*with:\\s*");
            StringBuilder c = new StringBuilder();
            for (int i = 1; i < p.length; i++) { if (c.length() > 0) c.append(" + "); c.append(p[i].trim()); }
            String item = p.length > 0 ? p[0].trim() : "";
            return (item.isEmpty() ? "has " : itemLabel(item) + " has ") + c;
        }
        if (entry.startsWith("=")) return ItemNames.display(entry.substring(1).trim());
        if (!entry.startsWith("#")) return ItemNames.display(entry);
        StringBuilder sb = new StringBuilder(); boolean up = true;
        for (char ch : entry.substring(1).replace('_', ' ').replace(';', ' ').toLowerCase().toCharArray()) { sb.append(up ? Character.toUpperCase(ch) : ch); up = ch == ' '; }
        return ItemNames.display(sb.toString());
    }

    private static String cut(String s, int n) { return s.length() > n ? s.substring(0, n - 1) + "." : s; }

    private void initAddBlock(int cx) {
        header(cx, "Add a block");
        int x = px();
        addRenderableWidget(Button.builder(Component.literal("Back to list"), btn -> {
            blockLookup++;
            addingBlock = false;
            rebuild();
        }).bounds(x, 31, 90, 18).build()).active = !blockBusy;
        int y = card(55, "Apply to", Math.max(125, height - 63));
        String[] scopes = {"bazaar", "auction", "both"};
        for (int i = 0; i < scopes.length; i++) {
            String target = scopes[i];
            String label = target.equals("both") ? "Both markets" : marketLabel(target + ":");
            Component title = Component.literal(label);
            if (scope.equals(target)) title = Component.literal(label).withStyle(ChatFormatting.GOLD);
            addRenderableWidget(Button.builder(title, btn -> {
                scope = target;
                rebuild();
            }).bounds(x + 8 + i * 116, y, 112, 18).build()).active = !blockBusy;
        }
        box = new EditBox(font, x + 8, y + 24, PW - 16 - 62, 18, Component.literal("Item name, ID or build rule"));
        box.setMaxLength(140);
        box.setValue(boxText);
        box.setHint(Component.literal("Item name, ID or build rule"));
        addRenderableWidget(box);
        addRenderableWidget(Button.builder(Component.literal("Find"), btn -> lookupBlock(box.getValue(), false))
                .bounds(x + PW - 66, y + 24, 58, 18).build()).active = !blockBusy;
        text(x + 9, y + 52, "Only if under", GRAY);
        priceBox = new EditBox(font, x + 90, y + 48, PW - 98, 18, Component.literal("Only block below this price"));
        priceBox.setMaxLength(12);
        priceBox.setValue(priceText);
        priceBox.setResponder(v -> priceText = v);
        priceBox.setHint(Component.literal("Any price"));
        addRenderableWidget(priceBox);
        int bw = (PW - 20) / 2;
        addRenderableWidget(Button.builder(Component.literal("Block item"), btn -> lookupBlock(box.getValue(), true))
                .bounds(x + 8, y + 72, bw, 18).build()).active = !blockBusy;
        addRenderableWidget(Button.builder(Component.literal("Block modifier / build"), btn -> saveModifierBlock(box.getValue()))
                .bounds(x + 12 + bw, y + 72, bw, 18)
                .tooltip(Tooltip.create(Component.literal("Examples: rarity:legendary, recomb:no, stars:1-10\nCombine: #HYPERION with:recomb:no with:stars:1-5"))).build()).active = !blockBusy;
        String note = suggNote.isEmpty() ? "Try rarity:legendary, recomb:no, or stars:1-10" : suggNote;
        text(x + 9, y + 96, fit(note, PW - 18), GRAY);
        int visible = Math.min(sugg.size(), Math.max(1, (height - y - 115) / 21));
        for (int i = 0; i < visible; i++) {
            String[] item = sugg.get(i);
            String label = item[1];
            if (sugg.stream().filter(row -> row[1].equalsIgnoreCase(item[1])).count() > 1) {
                label += " · " + item[0];
            }
            addRenderableWidget(Button.builder(Component.literal(fit(label, PW - 32)), btn -> saveBlock(item[0], "#"))
                    .bounds(x + 8, y + 108 + i * 21, PW - 16, 18)
                    .tooltip(Tooltip.create(Component.literal(item[0]))).build()).active = !blockBusy;
        }
    }

    private void lookupBlock(String text, boolean addExact) {
        String query = text.strip();
        if (query.length() < 2) {
            suggNote = "Type an item name or ID.";
            sugg.clear();
            rebuild();
            return;
        }
        int request = ++blockLookup;
        sugg.clear();
        suggNote = "Searching…";
        rebuild();
        Thread worker = new Thread(() -> {
            List<String[]> found;
            String failure = "";
            try { found = core.items(query, "catalog"); }
            catch (Exception ex) { found = List.of(); failure = "Could not reach Reclaimed Flip."; }
            List<String[]> results = found;
            String error = failure;
            Minecraft.getInstance().execute(() -> {
                if (Minecraft.getInstance().gui.screen() != this || !addingBlock || request != blockLookup
                        || !query.equals(box.getValue().strip())) return;
                if (addExact) {
                    String id = query.startsWith("#") ? query.substring(1) : query;
                    var exactId = results.stream().filter(row -> row[0].equalsIgnoreCase(id)).findFirst();
                    if (exactId.isPresent()) {
                        saveBlock(exactId.get()[0], "#");
                        return;
                    }
                    var matches = results.stream().filter(row -> ItemNames.key(row[1]).equals(ItemNames.key(query))).toList();
                    if (matches.size() == 1) {
                        saveBlock(matches.getFirst()[0], "#");
                        return;
                    }
                }
                sugg.clear();
                sugg.addAll(results);
                suggNote = !error.isEmpty() ? error : results.isEmpty() ? "No matching item." : "Choose an item, or refine your search.";
                rebuild();
            });
        }, "reclaimedmarket-find-block");
        worker.setDaemon(true);
        worker.start();
    }

    /** Shortens a name only when it is wider than the box, keeping its ending (the level or number) so nothing can be mistaken for something else. */
    private String fit(String t, int px) {
        if (this.font.width(t) <= px) return t;
        String tail = t.length() > 8 ? t.substring(t.length() - 8) : t;
        for (int n = t.length() - 10; n > 2; n--) { String c = t.substring(0, n) + ".." + tail; if (this.font.width(c) <= px) return c; }
        return tail;
    }

    /** Shortens a long name in the middle so its ending (such as the level) stays visible. */
    private static String cutMid(String s, int n) { return s.length() <= n ? s : s.substring(0, n - 10) + ".." + s.substring(s.length() - 8); }

    private void saveBlock(String name, String rulePrefix) {
        String word = name.strip();
        String limit = priceText.strip();
        if (word.length() < 2 || word.contains("|")) {
            suggNote = "Enter one item or modifier.";
        } else if (rulePrefix.equals("with:") && word.toLowerCase(Locale.ROOT).contains("with:")) {
            suggNote = "Enter the modifier without with:.";
        } else if (!limit.isEmpty() && AlertsCore.parseAmount(limit) <= 0) {
            suggNote = "Enter a price such as 500k or leave it empty.";
        } else {
            String suffix = limit.isEmpty() ? "" : " under:" + limit.toLowerCase(Locale.ROOT).replace(" ", "");
            String entry = scopePrefix() + rulePrefix + word + suffix;
            if (blocks.stream().noneMatch(existing -> existing.equalsIgnoreCase(entry))) {
                changeBlock(entry, true);
                return;
            }
            suggNote = "Already blocked.";
        }
        rebuild();
    }

    private void saveModifierBlock(String input) {
        String value = input.strip();
        String lower = value.toLowerCase(Locale.ROOT);
        if (!lower.contains("with:")) {
            if (!AuctionBlockFields.structured(lower)) {
                saveBlock(value, "with:");
                return;
            }
            value = "with:" + value;
        }
        String[] parts = value.toLowerCase(Locale.ROOT).split("(?<=\\s)with:|^with:", -1);
        if (parts.length < 2 || value.contains("|") || value.contains(",") || value.contains(" under:")) {
            suggNote = "Use with: before each modifier and the price box for a coin limit.";
            rebuild();
            return;
        }
        boolean structured = false;
        for (int i = 1; i < parts.length; i++) {
            String term = parts[i].strip();
            String error = term.isEmpty() ? "Enter a modifier after with:." : AuctionBlockFields.error(term);
            if (!error.isEmpty()) {
                suggNote = error;
                rebuild();
                return;
            }
            structured |= AuctionBlockFields.structured(term);
        }
        if (structured && scope.equals("bazaar")) {
            suggNote = "Select Auction House or Both markets for a build rule.";
            rebuild();
            return;
        }
        saveBlock(value, "");
    }

    private void changeBlock(String entry, boolean add) {
        if (blockBusy) return;
        blockBusy = true;
        blockLookup++;
        if (add) suggNote = "Saving…";
        else blockNote = "Removing…";
        rebuild();
        Thread worker = new Thread(() -> {
            String actual = null;
            try {
                core.command((add ? "block " : "unblock ") + entry);
                actual = core.shared() ? core.localBlocks.replace("|", "\t") : core.settings().get("blocks");
            } catch (Exception ignored) { }
            String saved = actual;
            Minecraft.getInstance().execute(() -> {
                blockBusy = false;
                if (Minecraft.getInstance().gui.screen() != this) return;
                if (saved != null) loadBlocks(saved);
                boolean present = blocks.stream().anyMatch(rule -> rule.equalsIgnoreCase(entry));
                if (saved == null || present != add) {
                    if (add) suggNote = "Could not save this rule.";
                    else blockNote = "Could not remove this rule.";
                } else {
                    blockNote = add ? "Block added." : "Block removed.";
                    addingBlock = false;
                    if (add) blockPage = Integer.MAX_VALUE;
                }
                rebuild();
            });
        }, "reclaimedmarket-save-block");
        worker.setDaemon(true);
        worker.start();
    }

    // ---- Profit tab: the local Bazaar tracker and the on-screen panel. Nothing leaves your PC. ----
    private void initProfitTab() {
        final int x = px();
        addRenderableWidget(Button.builder(Component.literal("Session totals"), btn -> {
            showingSessionProfit = true;
            craftNote = "";
            rebuild();
        }).bounds(x + PW - 215, 57, 100, 16).build());
        addRenderableWidget(Button.builder(Component.literal("Bazaar recap"), btn -> {
            recap = hud.tracker.recap();
            showingRecap = true;
            rebuild();
        }).bounds(x + PW - 109, 57, 100, 16).build());
        int y = card(56, "Bazaar profit tracker", HEAD + 8 * ROW + 6 * 11 + 30 + PAD), i = 0;
        row(y, i++, "Tracker", "Reads Bazaar lines in your chat. Local only", onOff(hud.trackOn()), btn -> { hud.setTrack(!hud.trackOn()); btn.setMessage(Component.literal(onOff(hud.trackOn()))); });
        y += ROW; row(y, i++, "Selling", "Choose Other stock for minion or farm sales", saleMode(), btn -> {
            hud.setMatchPurchases(!hud.matchPurchases());
            btn.setMessage(Component.literal(saleMode()));
        });
        y += ROW; row(y, i++, "Panel on screen", "Shows session profit while you play", onOff(hud.hudOn()), btn -> { hud.setHud(!hud.hudOn()); btn.setMessage(Component.literal(onOff(hud.hudOn()))); });
        y += ROW; row(y, i++, "Panel corner", "Where the panel sits", BzHud.CORNERS[hud.corner()], btn -> { hud.nextCorner(); btn.setMessage(Component.literal(BzHud.CORNERS[hud.corner()])); });
        y += ROW; row(y, i++, "Panel parts", "Choose what the panel shows", "Edit", btn -> { pickingParts = true; rebuild(); });
        y += ROW; row(y, i++, "New session", "Starts the session numbers from zero", "Reset", btn -> { hud.newSession(); rebuild(); });
        y += ROW; row(y, i++, "Share session", "Shares your tracked Bazaar and craft totals", onOff(hud.shareOn()), btn -> { hud.setShare(!hud.shareOn()); btn.setMessage(Component.literal(onOff(hud.shareOn()))); });
        y += ROW; text(x + 9, y + 6, "Mod key", GRAY);
        final EditBox keyBox = new EditBox(this.font, x + 70, y + 2, PW - 8 - 70 - 66, 18, Component.literal("Mod key from your account page"));
        keyBox.setMaxLength(80); keyBox.setHint(Component.literal(hud.hasKey() ? "saved, ends in " + hud.keyTail() : "paste your key")); addRenderableWidget(keyBox);
        addRenderableWidget(Button.builder(Component.literal("Save"), btn -> { String v = keyBox.getValue().trim(); if (!v.isEmpty()) { hud.setKey(v); rebuild(); } }).bounds(x + PW - 8 - 60, y + 2, 60, 18).build());
        y += ROW + 4;
        final long now = System.currentTimeMillis();
        final BzTracker t = hud.tracker;
        final SessionProfit.Totals totals = hud.sessionTotals();
        double hours = Math.max(1000L, now - t.sessionStart()) / 3_600_000.0;
        final String[][] lines = {
                {"Session flip profit", BzHud.coins(totals.coins())}, {"Per hour", BzHud.coins(totals.coins() / hours)},
                {"Flips this session", String.valueOf(totals.flips())}, {"All-time Bazaar", BzHud.coins(t.allTimeProfit())},
                {"Other sale proceeds", BzHud.coins(t.otherProceeds())}};
        for (int k = 0; k < lines.length; k++) {
            text(x + 9, y + k * 11, lines[k][0], GRAY);
            text(x + 120, y + k * 11, lines[k][1], lines[k][1].startsWith("-") ? 0xFFFF8A80 : WHITE);
        }
        y += lines.length * 11 + 6;
        text(x + 9, y, "Instant sells match unused buy orders claimed this session.", GRAY);
        addRenderableWidget(Button.builder(Component.literal("Erase history"), btn -> { hud.clearHistory(); rebuild(); }).bounds(x + PW - 8 - 96, y + 12, 96, 16).build());
    }

    private void initSessionProfit(int cx) {
        header(cx, "Session profit");
        int x = px(), y = card(36, "Completed flips", 153);
        deco.add(g -> {
            SessionProfit.Totals totals = hud.sessionTotals();
            SessionProfit.Auction auction = totals.auction();
            g.text(font, "Bazaar: " + BzHud.coins(totals.bazaar()), x + 9, y + 2, WHITE);
            g.text(font, fit("Craft: " + BzHud.coins(totals.craft()) + " (" + totals.craftFlips() + " sales, "
                    + String.format(java.util.Locale.ROOT, "%,.0f", hud.tracker.pendingCraftUnits())
                    + " units awaiting sale)", PW - 18), x + 9, y + 14, WHITE);
            String amount = BzHud.coins(auction.coins()) + " (" + auction.flips() + " matched)";
            if (auction.available() && auction.untracked() > 0) amount += " · " + auction.untracked() + " missing cost";
            g.text(font, fit((totals.localAuctions() ? "Local auction: " : "Verified auction: ") + amount, PW - 18), x + 9, y + 26, WHITE);
            g.text(font, "Total: " + BzHud.coins(totals.coins()) + " (" + totals.flips() + " flips)", x + 9, y + 36, WHITE);
        });
        addRenderableWidget(Button.builder(Component.literal("Verified auction sync: " + onOff(hud.auctionProfitOn())), btn -> {
            hud.setAuctionProfit(!hud.auctionProfitOn());
            btn.setMessage(Component.literal("Verified auction sync: " + onOff(hud.auctionProfitOn())));
        }).bounds(x + 9, y + 49, 148, 18).build());
        deco.add(g -> {
            String status = hud.auctionProfit().status();
            String note = hud.auctionProfitOn() && !status.isEmpty() ? status : "History: /rm auctionhistory";
            g.text(font, fit(note, PW - 172), x + 165, y + 54, GRAY);
        });
        text(x + 9, y + 66, "/craft and Supercraft track paid costs when sold.", GRAY);
        text(x + 9, y + 80, "Log other craft sales manually using proceeds after fees.", GRAY);
        EditBox cost = craftAmount(x + 9, y + 94, "Ingredient cost");
        EditBox proceeds = craftAmount(x + 129, y + 94, "Net sale proceeds");
        addRenderableWidget(Button.builder(Component.literal("Log craft"), btn -> {
            double paid = AlertsCore.parseAmount(cost.getValue());
            double received = AlertsCore.parseAmount(proceeds.getValue());
            if (paid < 0 || received < 0) {
                craftNote = "Enter both amounts, for example 500k and 750k.";
                return;
            }
            hud.profit.recordCraft(paid, received);
            craftNote = "Craft recorded: " + BzHud.coins(received - paid) + " coins.";
            cost.setValue("");
            proceeds.setValue("");
        }).bounds(x + 262, y + 94, 88, 18).build());
        deco.add(g -> g.text(font, craftNote, x + 9, y + 117, GOLD));
        addRenderableWidget(Button.builder(Component.literal("Back"), btn -> {
            showingSessionProfit = false;
            rebuild();
        }).bounds(cx - 50, this.height - 26, 100, 20).build());
    }

    private EditBox craftAmount(int x, int y, String label) {
        EditBox input = new EditBox(font, x, y, 112, 18, Component.literal(label));
        input.setMaxLength(20);
        input.setHint(Component.literal(label));
        return addRenderableWidget(input);
    }

    private String saleMode() { return hud.matchPurchases() ? "Purchases" : "Other stock"; }

    private void initRecap(int cx) {
        header(cx, "Bazaar session recap");
        int x = px(), y = card(37, "Sales matched against your purchases", 150);
        String units = new java.text.DecimalFormat("#,##0.##").format(recap.estimatedUnits());
        String[][] lines = {
                {"Realized profit", BzHud.coins(recap.actualProfit())},
                {"Fully matched sales", String.valueOf(recap.matched())},
                {"Partly matched sales", String.valueOf(recap.partial())},
                {"Unmatched sales", String.valueOf(recap.unmatched())},
                {"Other sale proceeds", BzHud.coins(recap.otherProceeds())},
                {"Units with an alert estimate", units},
                {"Estimated profit on those units", recap.estimatedUnits() > 0 ? BzHud.coins(recap.estimatedProfit()) : "Unavailable"},
                {"Realized profit on those units", recap.estimatedUnits() > 0 ? BzHud.coins(recap.actualOnEstimatedUnits()) : "Unavailable"}
        };
        for (int i = 0; i < lines.length; i++) {
            text(x + 9, y + i * 13, lines[i][0], GRAY);
            text(x + 210, y + i * 13, lines[i][1], WHITE);
        }
        text(x + 9, y + 106, "Estimates use fresh alerts saved locally when you bought.", GRAY);
        text(x + 9, y + 118, "Other proceeds show coins received with no cost deducted.", GRAY);
        addRenderableWidget(Button.builder(Component.literal("Back"), btn -> {
            showingRecap = false;
            rebuild();
        }).bounds(cx - 50, this.height - 26, 100, 20).build());
    }

    // ---- Search tab: find any item and see what Reclaimed Flip knows about it. Display only. ----
    private final List<String[]> sres = new ArrayList<>();
    private final List<String> sdetail = new ArrayList<>();
    private String sname = "", snote = "";

    private void searchFor(String text) {
        final String q = text.trim();
        if (q.length() < 2) { snote = "Type at least two letters of an item name."; sres.clear(); sdetail.clear(); rebuild(); return; }
        Thread th = new Thread(() -> {
            List<String[]> found; String note = "";
            try { found = core.items(q); if (found.isEmpty()) note = "No item found for \"" + cut(q, 24) + "\"."; }
            catch (Exception e) { found = new ArrayList<>(); note = "Cannot reach Reclaimed Flip. Is it running?"; }
            final List<String[]> res = found; final String n = note;
            net.minecraft.client.Minecraft.getInstance().execute(() -> { sres.clear(); sres.addAll(res); sdetail.clear(); sname = ""; snote = n; rebuild(); });
        }, "reclaimedmarket-search");
        th.setDaemon(true); th.start();
    }

    private void showDetail(String name) {
        sname = name; sdetail.clear(); sdetail.add("Loading..."); rebuild();
        Thread th = new Thread(() -> {
            List<String> lines;
            try { lines = core.tip(name); if (lines.isEmpty()) lines = List.of("No price data for this item right now."); }
            catch (Exception e) { lines = List.of("Cannot reach Reclaimed Flip. Is it running?"); }
            final List<String> res = lines;
            net.minecraft.client.Minecraft.getInstance().execute(() -> { if (name.equals(sname)) { sdetail.clear(); sdetail.addAll(res); rebuild(); } });
        }, "reclaimedmarket-detail");
        th.setDaemon(true); th.start();
    }

    private void initSearchTab() {
        final int x = px();
        final int resN = Math.min(sres.size(), 6), resRows = (resN + 1) / 2, detN = Math.min(sdetail.size(), 7);
        int h = HEAD + 6 + 24 + (resN > 0 ? 6 + resRows * 22 : 14) + (detN > 0 ? 8 + detN * 11 + 12 : 0) + PAD;
        int y = card(56, "Search any item", h);
        text(x + 9, y + 2, "Prices come from Reclaimed Flip. Nothing is sent to Hypixel.", GRAY);
        int iy = y + 14;
        box = new EditBox(this.font, x + 8, iy, PW - 16 - 62, 18, Component.literal("Item name"));
        box.setMaxLength(60); box.setValue(boxText); addRenderableWidget(box);
        addRenderableWidget(Button.builder(Component.literal("Search"), btn -> { boxText = box.getValue(); searchFor(boxText); }).bounds(x + PW - 8 - 58, iy, 58, 18).build());
        int sy = iy + 24;
        if (resN > 0) {
            int sw = (PW - 16 - 4) / 2;
            for (int i = 0; i < resN; i++) {
                final String[] it = sres.get(i);
                Component label = Component.literal(cut(it[1], 26));
                if (it[1].equals(sname)) label = Component.literal(cut(it[1], 26)).withStyle(ChatFormatting.GOLD);
                addRenderableWidget(Button.builder(label, btn -> showDetail(it[1])).bounds(x + 8 + (i % 2) * (sw + 4), sy + (i / 2) * 22, sw, 18).build());
            }
            sy += resRows * 22 + 6;
        } else { text(x + 9, sy, snote.isEmpty() ? "Type an item name, like Hyperion, then press Search." : snote, GRAY); sy += 14; }
        if (detN > 0) {
            final int sepY = sy;
            deco.add(g -> g.fill(x + 9, sepY, x + PW - 9, sepY + 1, 0x337FD6DC));
            text(x + 9, sy + 4, cut(sname, 40), GOLD);
            for (int i = 0; i < detN; i++) text(x + 9, sy + 15 + i * 11, cut(sdetail.get(i), 62), WHITE);
        }
    }

    // ---- Stats tab: your own verified auction results, from Reclaimed Flip. Display only. ----
    private final List<String[]> statRows = new ArrayList<>();
    private String statNote = "";

    private static String myUuid() {
        try { net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance(); return mc.player == null ? "" : mc.player.getUUID().toString(); }
        catch (Throwable t) { return ""; }
    }

    private void loadStats() {
        final String u = myUuid();
        if (u.isEmpty()) { statNote = "Join a world first so I know who you are."; return; }
        statNote = "Loading...";
        Thread th = new Thread(() -> {
            List<String[]> rows; String note = "";
            try { rows = core.stats(u); if (rows.isEmpty()) note = "No stats yet."; else if (rows.get(0)[0].equals("error")) { note = rows.get(0)[1]; rows = new ArrayList<>(); } }
            catch (Exception e) { rows = new ArrayList<>(); note = "Cannot reach Reclaimed Flip. Is it running?"; }
            final List<String[]> res = rows; final String n = note;
            net.minecraft.client.Minecraft.getInstance().execute(() -> { statRows.clear(); statRows.addAll(res); statNote = n; rebuild(); });
        }, "reclaimedmarket-stats");
        th.setDaemon(true); th.start();
    }

    private void initStatsTab() {
        final int x = px(), n = Math.max(statRows.size(), 1);
        int y = card(56, "Your auction stats", HEAD + 14 + n * 14 + 22 + PAD);
        text(x + 9, y + 2, "Verified flips and sales seen since you linked.", GRAY);
        int ry = y + 16;
        if (statRows.isEmpty()) text(x + 9, ry, statNote.isEmpty() ? "Press Refresh." : statNote, GRAY);
        for (String[] r : statRows) {
            final int yy = ry; final String lab = r[0], val = r[1];
            text(x + 9, yy, lab, GRAY);
            int col = val.contains(" -") && lab.equals("Worst flip") || val.startsWith("-") ? 0xFFFF8A80 : (lab.equals("Net profit") || lab.equals("Best flip")) ? 0xFF8DE08D : WHITE;
            text(x + 120, yy, cut(val, 44), col);
            ry += 14;
        }
        addRenderableWidget(Button.builder(Component.literal("Refresh"), btn -> loadStats()).bounds(x + PW - 8 - 70, ry + 4, 70, 18).build());
    }

    private String purseNote = "";

    /** The purse is typed in, any amount. There are no preset choices. */
    private void initPurse(int cx) {
        final Dd d = picking;
        header(cx, d == PURSE ? "Your purse" : d.title);
        text(cx - 150, 40, d == PURSE ? "Type how many coins you can spend on one flip." : "Type your own amount. 0 means no minimum.", WHITE);
        text(cx - 150, 52, d == PURSE ? "k, m and b work: 20m, 1.5b. Alerts stay off until set." : "k, m and b work: 250k, 1.5m, 12500000.", GRAY);
        box = new EditBox(this.font, cx - 150, 70, 200, 18, Component.literal("Purse"));
        box.setMaxLength(14); box.setValue(boxText); addRenderableWidget(box);
        final Runnable ok = () -> {
            double v = d == PURSE ? AlertsCore.parsePurse(box.getValue()) : AlertsCore.parseAmount(box.getValue());
            if (v < 0) { boxText = box.getValue(); purseNote = d == PURSE ? "Type an amount above 0, for example 50m." : "Type a number, for example 250k or 0."; rebuild(); return; }
            s.put(d.key, num(v)); send(d.cmd + " " + num(v)); purseNote = ""; boxText = ""; picking = null; rebuild();
        };
        addRenderableWidget(Button.builder(Component.literal("Save"), btn -> ok.run()).bounds(cx + 56, 69, 94, 20).build());
        if (!purseNote.isEmpty()) text(cx - 150, 96, purseNote, 0xFFFF8A80);
        addRenderableWidget(Button.builder(Component.literal("Back"), btn -> { purseNote = ""; boxText = ""; picking = null; rebuild(); }).bounds(cx - 50, this.height - 26, 100, 20).build());
    }

    private void initPicker(int cx) {
        final Dd d = picking;
        if (typed(d)) { initPurse(cx); return; }
        header(cx, d.title);
        int perRow = 3, w = 100, y = 50, step = 24;
        for (int i = 0; i < d.vals.length; i++) {
            final int idx = i; int col = i % perRow, row = i / perRow;
            addRenderableWidget(Button.builder(Component.literal(d.labels[i]), btn -> {
                s.put(d.key, num(d.vals[idx])); send(d.cmd + " " + num(d.vals[idx])); picking = null; rebuild();
            }).bounds(cx - (perRow * w) / 2 + col * w, y + row * step, w - 4, 20).build());
        }
        addRenderableWidget(Button.builder(Component.literal("Back"), btn -> { picking = null; rebuild(); }).bounds(cx - 50, this.height - 26, 100, 20).build());
    }

    /** Live preview of the panel with a tick beside each part. Changes show at once. */
    private void initPartsScreen(int cx) {
        header(cx, "Choose what the panel shows");
        final int px0 = cx - 175, py0 = 40;
        deco.add(g -> hud.paint(g, px0, py0));
        int bx = cx + 20, y = 40;
        for (int i = 0; i < BzHud.PARTS.length; i++) {
            final String key = BzHud.PARTS[i], name = BzHud.PART_NAMES[i];
            addRenderableWidget(Button.builder(Component.literal((hud.part(key) ? "[x] " : "[  ] ") + name), btn -> { hud.setPart(key, !hud.part(key)); rebuild(); }).bounds(bx, y, 150, 18).build());
            y += 22;
        }
        addRenderableWidget(Button.builder(Component.literal("Opacity: " + hud.opacity() + "%"), btn -> { hud.nextOpacity(); rebuild(); }).bounds(bx, y + 4, 150, 18).build());
        addRenderableWidget(Button.builder(Component.literal("Reset"), btn -> { hud.resetParts(); rebuild(); }).bounds(bx, y + 26, 72, 18).build());
        addRenderableWidget(Button.builder(Component.literal("Back"), btn -> { pickingParts = false; rebuild(); }).bounds(cx - 50, this.height - 26, 100, 20).build());
    }

    private void initClickPicker(int cx) {
        header(cx, "What happens when you click an alert");
        String[][] opts = {
                {"market", "Click to open", "Click an alert to open it in game."},
                {"fill", "Fill command", "Click an alert to put the command in chat."},
                {"open", "Open page", "Opens Reclaimed Flip in your browser."}};
        int y = 38;
        int step = Math.min(42, Math.max(32, (height - 64) / opts.length));
        for (String[] o : opts) {
            final String mode = o[0];
            addRenderableWidget(Button.builder(Component.literal((core.click.equals(mode) ? "> " : "") + o[1]), btn -> {
                core.setClick(mode); pickingClick = false; rebuild();
            }).bounds(cx - 130, y, 260, 20).build());
            text(cx - 128, y + 24, o[2], GRAY);
            y += step;
        }
        addRenderableWidget(Button.builder(Component.literal("Back"), btn -> { pickingClick = false; rebuild(); }).bounds(cx - 50, this.height - 26, 100, 20).build());
    }
}

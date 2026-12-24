package com.reclaimedmarket.alerts;

import com.google.gson.JsonObject;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import java.util.Objects;
import java.util.UUID;

/**
 * The on-screen panel (HUD) and the Bazaar tracker switches. DISPLAY ONLY: it draws text and nothing else.
 * Settings are saved on your PC only. The panel is registered by name lookup, so if this game version
 * moved the HUD API the mod still starts and only the panel is missing (a line is printed in the log).
 */
public final class BzHud {
    private static final int GOLD = 0xFFF0B93A, TEAL = 0xFF7FD6DC, WHITE = 0xFFEDEDED, GRAY = 0xFF9FB4B8, GREEN = 0xFF8DE08D, RED = 0xFFFF8A80;
    public static final String[] CORNERS = {"Top left", "Top right", "Bottom left", "Bottom right"};

    private final Properties p = new Properties();
    private final Path file;
    ProfitCoach coach;

    public final BzTracker tracker;
    private final CraftChatTracker craftTracker;
    final SessionProfit profit = new SessionProfit();
    private SessionProfit.Auction auction = SessionProfit.Auction.status("Waiting for Hypixel.");
    private UUID auctionPlayer;
    private long nextAuctionCheck;
    private boolean auctionRequestRunning;
    private int auctionGeneration;
    /** The one panel, so a screen opened without it (the confirm screen) can still reach it. */
    public static BzHud INSTANCE;

    public BzHud(Path settingsFile, BzTracker tracker, CraftChatTracker.Recipes recipes) {
        this.file = settingsFile; this.tracker = tracker; INSTANCE = this;
        craftTracker = new CraftChatTracker(tracker, recipes);
        if (Files.exists(file)) try (InputStream in = Files.newInputStream(file)) { p.load(in); } catch (IOException ignored) { }
    }

    private void save() { try (OutputStream o = Files.newOutputStream(file)) { p.store(o, "Reclaimed Flip HUD. Local only."); } catch (IOException ignored) { } }

    public boolean hudOn() { return !"0".equals(p.getProperty("hud", "1")); }
    public boolean trackOn() { return !"0".equals(p.getProperty("track", "1")); }
    public boolean matchPurchases() { return !"0".equals(p.getProperty("matchPurchases", "1")); }
    public void setMatchPurchases(boolean match) { p.setProperty("matchPurchases", match ? "1" : "0"); save(); }
    public int corner() { try { return Math.floorMod(Integer.parseInt(p.getProperty("corner", "1")), 4); } catch (NumberFormatException e) { return 1; } }
    public void setHud(boolean v) { p.setProperty("hud", v ? "1" : "0"); save(); }
    public void setTrack(boolean v) { p.setProperty("track", v ? "1" : "0"); save(); }
    public boolean part(String k) { return !"0".equals(p.getProperty("p_" + k, "1")); }
    public void setPart(String k, boolean v) { p.setProperty("p_" + k, v ? "1" : "0"); save(); }
    public static final int[] OPACITY = {50, 65, 80, 95};
    public int opacity() { try { return Integer.parseInt(p.getProperty("opacity", "80")); } catch (NumberFormatException e) { return 80; } }
    public void nextOpacity() { int o = opacity(), n = OPACITY[0]; for (int i = 0; i < OPACITY.length; i++) if (OPACITY[i] > o) { n = OPACITY[i]; break; } p.setProperty("opacity", String.valueOf(n)); save(); }
    public void resetParts() { for (String k : PARTS) p.remove("p_" + k); p.remove("opacity"); save(); }
    /** Keys and names of the parts of the panel that can be switched off. */
    public static final String[] PARTS = {"time", "bars", "hour", "flips", "last", "listing"};
    public static final String[] PART_NAMES = {"Session time", "Local profit bars", "Bazaar Profit", "Flips", "Last local flip", "Listing prices"};
    // ---- Optional sharing of the session to the website's Top flippers page. Off by default. Sends only profit, flips and time. ----
    public boolean shareOn() { return "1".equals(p.getProperty("share", "0")); }
    public void setShare(boolean v) { p.setProperty("share", v ? "1" : "0"); save(); }
    public boolean hasKey() { return !p.getProperty("key", "").isEmpty(); }
    String modKey() { return p.getProperty("key", ""); }
    public String keyTail() { String k = p.getProperty("key", ""); return k.length() > 4 ? k.substring(k.length() - 4) : ""; }
    public void setKey(String k) { p.setProperty("key", k == null ? "" : k.trim()); resetAuction(); save(); }
    private final String sharingId = UUID.randomUUID().toString().replace("-", "").substring(0, 16);

    /** Starts a new session: the numbers start from zero and the website sees it as a separate session. */
    public void newSession() {
        profit.reset();
        resetAuction();
        craftTracker.newSession(System.currentTimeMillis(),
                () -> Minecraft.getInstance().execute(this::resetAuction));
    }

    SessionProfit.Totals sessionTotals() { return tracker.sessionTotals(profit, auctionProfit()); }

    boolean auctionProfitOn() { return "1".equals(p.getProperty("auctionProfit", "0")); }

    void setAuctionProfit(boolean on) {
        p.setProperty("auctionProfit", on ? "1" : "0");
        resetAuction();
        save();
    }

    void refreshAuction() { nextAuctionCheck = 0; }

    private void resetAuction() {
        auctionGeneration++;
        nextAuctionCheck = 0;
        auction = SessionProfit.Auction.status(auctionPlayer == null ? "Join Hypixel to check." : "Checking verified sales…");
    }

    SessionProfit.Auction auctionProfit() {
        if (!auctionProfitOn()) return SessionProfit.Auction.status("Auction tracking is off.");
        if (!hasKey()) return SessionProfit.Auction.status("Add your mod key in the Profit tab.");
        return auction;
    }

    void updateAuction(AlertsCore core, Minecraft client, UUID player) {
        if (!Objects.equals(player, auctionPlayer)) {
            auctionPlayer = player;
            resetAuction();
        }
        long now = System.currentTimeMillis();
        if (!auctionProfitOn() || !core.shared() || player == null || auctionRequestRunning || now < nextAuctionCheck) return;
        String key = p.getProperty("key", "");
        if (!key.matches("[A-Za-z0-9_-]{16,80}")) return;
        nextAuctionCheck = now + 30_000;
        auctionRequestRunning = true;
        int generation = auctionGeneration;
        long start = tracker.sessionStart();
        Thread request = new Thread(() -> {
            SessionProfit.Auction response;
            try {
                response = core.auctionSession(player, start, key);
            } catch (Exception ex) {
                response = SessionProfit.Auction.status("Auction stats unavailable. Retrying…");
            }
            SessionProfit.Auction result = response;
            client.execute(() -> {
                auctionRequestRunning = false;
                if (generation == auctionGeneration
                        && (result.available() || !auction.available()
                            || !result.status().equals("Auction stats unavailable. Retrying…"))) auction = result;
            });
        }, "reclaimed-auction-session");
        request.setDaemon(true);
        request.start();
    }

    JsonObject leaderboardReport(long now) {
        String key = modKey();
        if (!shareOn() || !key.matches("[A-Za-z0-9_-]{16,80}")) return null;
        BzTracker.SharedSession totals = tracker.sharedSession();
        if (totals.flips() <= 0) return null;

        JsonObject report = new JsonObject();
        report.addProperty("key", key);
        report.addProperty("sid", sharingId + Long.toUnsignedString(totals.start(), 36));
        report.addProperty("profit", Math.round(totals.profit()));
        report.addProperty("flips", totals.flips());
        report.addProperty("secs", Math.min(86400L, Math.max(0L, (now - totals.start()) / 1000L)));
        return report;
    }

    /** Every two minutes, while sharing is on, a key is saved and there is at least one flip this session. A failure is ignored and tried again later. */
    public void startSharing(AlertsCore core) {
        Thread t = new Thread(() -> {
            while (true) {
                try { Thread.sleep(120_000L); } catch (InterruptedException e) { return; }
                try {
                    JsonObject report = leaderboardReport(System.currentTimeMillis());
                    if (report != null && core.shared()) core.postJson("/api/bz/report", report.toString());
                } catch (Throwable ignored) { }
            }
        }, "reclaimed-share");
        t.setDaemon(true); t.start();
    }

    public void nextCorner() { p.setProperty("corner", String.valueOf((corner() + 1) % 4)); save(); }

    void clearHistory() { craftTracker.clearHistory(System.currentTimeMillis()); }

    /** Reads Bazaar transactions and confirmed Hypixel Supercraft messages. */
    public void onChat(String line) {
        if (trackOn()) craftTracker.accept(line, System.currentTimeMillis(), matchPurchases(), ItemTips.onHypixel());
    }

    void onAuctionPurchase(BzTracker.Event purchase) {
        if (trackOn()) craftTracker.acceptAuctionPurchase(purchase);
    }

    void onMenuCraft(CraftTransaction.Result result) {
        if (trackOn()) craftTracker.acceptMenuCraft(result, System.currentTimeMillis());
    }

    public static String coins(double v) {
        String sign = v < 0 ? "-" : "";
        return sign + AlertsCore.shortNum(Math.abs(v));
    }

    private static String clock(long ms) { long m = Math.max(ms, 0) / 60000; return (m / 60) + ":" + (m % 60 < 10 ? "0" : "") + (m % 60); }

    private int[] coachPanel(GuiGraphicsExtractor g,int x,int y){
        var mc=Minecraft.getInstance();
        var f=mc.font;
        var reminder=coach.orders.focus;
        boolean kat=coach.next!=null&&coach.next.kat()&&coach.flips().size()==1;
        int width=178,height=(reminder==null?106:147)+(kat?12:0);
        if(g==null)return new int[]{width,height};
        long now=System.currentTimeMillis();
        double ratio=Math.clamp(coach.book.earned/coach.goal.target,0,1);
        int mint=0xff57e5bb,gold=0xffffcb65,light=0xffeff9ff,dim=0xffa2bcca;
        g.fill(x,y,x+width,y+height,(Math.clamp(opacity()*255/100,0,255)<<24)|0x0b1620);
        g.fill(x,y,x+width,y+1,gold);
        g.text(f,"PROFIT COACH",x+7,y+7,gold,false);
        String pct=(int)(ratio*100)+"%";
        g.text(f,pct,x+width-7-f.width(pct),y+7,mint,false);
        g.fill(x+7,y+20,x+width-7,y+24,0xff274351);
        g.fill(x+7,y+20,x+7+(int)((width-14)*ratio),y+24,mint);
        String[] labels={"Earned today","Daily goal","Still needed","Time left","Need per hour"};
        String[] values={coins(coach.book.earned),coins(coach.goal.target),coins(coach.remaining()),coach.timeLeft(now),coach.required(now)};
        for(int i=0;i<5;i++){
            g.text(f,labels[i],x+7,y+30+i*11,dim,false);
            g.text(f,values[i],x+width-7-f.width(values[i]),y+30+i*11,i==0?(coach.book.earned<0?RED:mint):light,false);
        }
        g.fill(x+7,y+87,x+width-7,y+88,0xff274351);
        String note=!coach.tracking?"Tracking off":coach.goal.cashSince==0?"Set cash in /rm goal":
            coach.next==null?coach.state(now)+"  ·  /rm goal":(coach.flips().size()>1?coach.flips().size()+" flips · /rm coach":"Next: "+coach.next.name());
        if(f.width(note)>width-14)note=f.plainSubstrByWidth(note,width-24)+"...";
        g.text(f,note,x+7,y+93,gold,false);
        if(kat){g.text(f,coach.next.route(),x+7,y+105,mint,false);y+=12;}
        if(reminder!=null){
            g.fill(x+2,y+106,x+width-2,y+145,0xff273231);
            var order=reminder.o;
            g.text(f,f.plainSubstrByWidth((order.buy()?"BUY  ":"SELL  ")+order.name(),width-14),x+7,y+111,light,false);
            g.text(f,f.plainSubstrByWidth(coach.orders.reason(reminder,now),width-14),x+7,y+123,gold,false);
            g.text(f,"Review with /rm orders",x+7,y+135,mint,false);
        }
        return new int[]{width,height};
    }

    /** The panel (style B). With g == null it only measures and returns {width, height}; otherwise it draws at x, y. Parts can be switched off. */
    public int[] paint(GuiGraphicsExtractor g, int x, int y) {
        if(coach!=null&&coach.goal.enabled&&coach.online)return coachPanel(g,x,y);
        Minecraft mc = Minecraft.getInstance();
        long now = System.currentTimeMillis();
        SessionProfit.Totals totals = sessionTotals();
        double sp = totals.coins();
        var recent = profit.recentSales(tracker.recentSessionSales(totals.localAuctions()));
        SessionProfit.Sale last = recent.isEmpty() ? null : recent.getLast();
        String title = matchPurchases() ? "CURRENT SESSION" : "OTHER STOCK MODE", time = clock(now - tracker.sessionStart());
        String big = (sp > 0 ? "+" : "") + coins(sp);
        java.util.List<String[]> rows = new java.util.ArrayList<>();
        if (part("hour")) rows.add(new String[]{"Bazaar Profit", coins(totals.bazaar())});
        if (totals.craftFlips() > 0) {
            rows.add(new String[]{"Craft Sale Proceeds", coins(totals.craftProceeds())});
            rows.add(new String[]{"Craft Materials", "-" + coins(totals.craftCost())});
            rows.add(new String[]{"Craft Profit", coins(totals.craft())});
        }
        if (totals.unpricedCraftSales() > 0)
            rows.add(new String[]{"Craft Sales Missing Cost", String.valueOf(totals.unpricedCraftSales())});
        SessionProfit.Auction verified = totals.auction();
        rows.add(new String[]{totals.localAuctions() ? "Local Auction Profit" : "Auction Profit", coins(verified.coins())});
        if (verified.available() && verified.untracked() > 0)
            rows.add(new String[]{"Auction sales with no cost", String.valueOf(verified.untracked())});
        if (part("flips")) rows.add(new String[]{"Flips", String.valueOf(totals.flips())});
        if (part("last") && last != null)
            rows.add(new String[]{"Last local flip", (last.coins() >= 0 ? "+" : "") + coins(last.coins()) + " " + last.item()});
        int labW = 0, valW = 0;
        for (String[] r : rows) { labW = Math.max(labW, mc.font.width(r[0])); valW = Math.max(valW, mc.font.width(r[1])); }
        int head = mc.font.width(title) + (part("time") ? 10 + mc.font.width(time) : 0);
        int w = Math.min(Math.max(Math.max(head, labW + 12 + valW), 112), 190), pad = 7, barH = 16;
        boolean bars = part("bars");
        int bw = w + pad * 2, bh = 5 + 12 + 12 + (bars ? barH + 8 : 0) + (rows.isEmpty() ? 0 : 4 + rows.size() * 11) + 5;
        if (g == null) return new int[]{bw, bh};
        int alpha = Math.max(0, Math.min(255, opacity() * 255 / 100));
        g.fill(x, y, x + bw, y + bh, (alpha << 24) | 0x061E22);
        g.fill(x, y, x + 2, y + bh, TEAL);
        int tx = x + pad + 2, ty = y + 5;
        g.text(mc.font, title, tx, ty, GOLD);
        if (part("time")) g.text(mc.font, time, x + bw - pad - mc.font.width(time), ty, GRAY);
        ty += 12;
        g.text(mc.font, big, tx, ty, sp < 0 ? RED : sp > 0 ? GREEN : WHITE);
        ty += 12;
        if (bars) {
            double[] pr = recent.stream().mapToDouble(SessionProfit.Sale::coins).toArray(); double mx = 1; for (double v : pr) mx = Math.max(mx, Math.abs(v));
            int base = ty + barH;
            for (int i = 0; i < pr.length; i++) {
                int bh2 = Math.max(2, (int) Math.round(Math.abs(pr[i]) / mx * barH)), bx = tx + i * 9;
                g.fill(bx, base - bh2, bx + 7, base, pr[i] < 0 ? RED : GREEN);
            }
            if (pr.length == 0)
                g.text(mc.font, verified.flips() > 0 ? "Auction flips recorded" : "Waiting for a flip", tx, ty + 4, GRAY);
            ty = base + 8;
        }
        if (!rows.isEmpty()) {
            g.fill(tx, ty - 3, x + bw - pad, ty - 2, 0x407FD6DC);
            for (String[] r : rows) {
                g.text(mc.font, r[0], tx, ty, GRAY);
                String v = r[1]; int avail = x + bw - pad - tx - labW - 8;
                while (v.length() > 4 && mc.font.width(v) > avail) v = v.substring(0, v.length() - 2) + ".";
                g.text(mc.font, v, x + bw - pad - mc.font.width(v), ty, r[0].equals("Last local flip") && last != null && last.coins() < 0 ? RED : WHITE);
                ty += 11;
            }
        }
        return new int[]{bw, bh};
    }

    private void draw(GuiGraphicsExtractor g) {
        if (!hudOn()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.gui.screen() instanceof CoachScreen || mc.gui.screen() instanceof LedgerScreen) return;
        int[] sz = paint(null, 0, 0);
        int sw = mc.getWindow().getGuiScaledWidth(), sh = mc.getWindow().getGuiScaledHeight();
        int c = corner(), x = (c == 1 || c == 3) ? sw - sz[0] - 6 : 6, y = (c == 2 || c == 3) ? sh - sz[1] - 24 : 6;
        paint(g, x, y);
    }

    /** Registers the panel with Fabric's HUD API by name. Returns false if this version does not have it. */
    public boolean register() {
        try {
            Class<?> reg = Class.forName("net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry");
            Class<?> el = Class.forName("net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement");
            Class<?> van = Class.forName("net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements");
            Class<?> idc = idClass();
            Object id = idc.getMethod("fromNamespaceAndPath", String.class, String.class).invoke(null, "reclaimedmarketalerts", "bazaar_hud");
            Object after = van.getField("CHAT").get(null);
            Object element = Proxy.newProxyInstance(el.getClassLoader(), new Class<?>[]{el}, (proxy, m, args) -> {
                if (m.getDeclaringClass() == Object.class) return m.getName().equals("toString") ? "ReclaimedHud" : null;
                if (args != null && args.length > 0 && args[0] instanceof GuiGraphicsExtractor) { try { draw((GuiGraphicsExtractor) args[0]); } catch (Throwable ignored) { } }
                return null;
            });
            for (Method m : reg.getMethods()) if (m.getName().equals("attachElementAfter") && m.getParameterCount() == 3) { m.invoke(null, after, id, element); return true; }
        } catch (Throwable t) { System.out.println("[Reclaimed Flip] HUD not available on this version: " + t); }
        return false;
    }

    private static Class<?> idClass() throws ClassNotFoundException {
        try { return Class.forName("net.minecraft.resources.Identifier"); } catch (ClassNotFoundException e) { return Class.forName("net.minecraft.resources.ResourceLocation"); }
    }
}

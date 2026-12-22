package com.reclaimedmarket.alerts;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Local Bazaar profit tracker. Plain Java, no Minecraft code.
 * It only READS the Bazaar lines Hypixel already shows you in chat. Nothing is sent anywhere, and it never clicks or buys.
 * Buys add stock at what you paid. Sells take the oldest stock first (FIFO). Profit = coins received - cost of the stock sold.
 * Sales of other stock and any units without known cost are shown as proceeds, separate from matched flip profit.
 * Coins are used exactly as the chat line shows them. No tax is added or removed here.
 */
public final class BzTracker {
    private enum Receipt { OTHER, BUY_ORDER, INSTANT_SELL }

    public static final class Event {
        public final long ts; public final boolean buy; public final String item; public final double units, coins;
        private final Receipt receipt;

        Event(long ts, boolean buy, String item, double units, double coins) {
            this(ts, buy, item, units, coins, Receipt.OTHER);
        }

        private Event(long ts, boolean buy, String item, double units, double coins, Receipt receipt) {
            this.ts = ts;
            this.buy = buy;
            this.item = ItemNames.display(item);
            this.units = units;
            this.coins = coins;
            this.receipt = receipt;
        }
    }

    /** One finished sale matched against stock. */
    public static final class Flip {
        public final long ts; public final String item; public final double units, cost, revenue;
        final double estimatedUnits, estimatedProfit, realizedOnEstimatedUnits;
        Flip(long ts, String item, double units, double cost, double revenue,
             double estimatedUnits, double estimatedProfit, double realizedOnEstimatedUnits) {
            this.ts = ts; this.item = ItemNames.display(item); this.units = units; this.cost = cost; this.revenue = revenue;
            this.estimatedUnits = estimatedUnits;
            this.estimatedProfit = estimatedProfit;
            this.realizedOnEstimatedUnits = realizedOnEstimatedUnits;
        }
        public double profit() { return revenue - cost; }
    }


    private static final String QTY = "([0-9][0-9,]*)";
    private static final String COINS = "([0-9][0-9,]*(?:\\.[0-9]+)?[kmb]?)";
    private static final int RECEIPT_FLAGS = Pattern.CASE_INSENSITIVE;
    private static final Pattern CLAIM_BUY = Pattern.compile("Claimed " + QTY + "x (.+?) worth " + COINS
            + "(?: coins?)? bought for " + COINS + "(?: each)?\\b.*", RECEIPT_FLAGS);
    private static final Pattern CLAIM_SELL = Pattern.compile("Claimed " + COINS + " coins? from selling " + QTY
            + "x (.+?) at .+", RECEIPT_FLAGS);
    private static final Pattern INSTANT_BUY = Pattern.compile("Bought " + QTY + "x (.+?) for " + COINS + " coins?\\b.*", RECEIPT_FLAGS);
    private static final Pattern INSTANT_SELL = Pattern.compile("Sold " + QTY + "x (.+?) for " + COINS + " coins?\\b.*", RECEIPT_FLAGS);

    private static double coinScale(char suffix) {
        return switch (Character.toLowerCase(suffix)) {
            case 'k' -> 1_000;
            case 'm' -> 1_000_000;
            case 'b' -> 1_000_000_000;
            default -> 1;
        };
    }

    static double receiptCoins(String text) {
        String amount = text.replace(",", "");
        double scale = coinScale(amount.charAt(amount.length() - 1));
        return Double.parseDouble(scale == 1 ? amount : amount.substring(0, amount.length() - 1)) * scale;
    }

    private static double compactStep(String text) {
        double scale = coinScale(text.charAt(text.length() - 1));
        if (scale == 1) return 0;
        int point = text.indexOf('.');
        return point < 0 ? scale : scale / Math.pow(10, text.length() - point - 2);
    }

    /** Removes Minecraft colour codes (the section sign plus a character). */
    public static String plain(String s) { return s == null ? "" : s.replaceAll("§.", "").trim(); }

    /** Reads one chat line. Returns null for anything that is not a Bazaar trade line. */
    public static Event parse(String raw, long now) {
        String line = plain(raw);
        if (!line.regionMatches(true, 0, "[Bazaar]", 0, 8)) return null;
        line = line.substring(8).trim();
        Matcher m;
        try {
            if ((m = CLAIM_BUY.matcher(line)).matches()) {
                double quantity = receiptCoins(m.group(1));
                String total = m.group(3), unit = m.group(4);
                boolean morePreciseUnit = quantity * compactStep(unit) < compactStep(total);
                return new Event(now, true, m.group(2).trim(), quantity,
                        morePreciseUnit ? quantity * receiptCoins(unit) : receiptCoins(total), Receipt.BUY_ORDER);
            }
            if ((m = CLAIM_SELL.matcher(line)).matches()) return new Event(now, false, m.group(3).trim(), receiptCoins(m.group(2)), receiptCoins(m.group(1)));
            if ((m = INSTANT_BUY.matcher(line)).matches()) return new Event(now, true, m.group(2).trim(), receiptCoins(m.group(1)), receiptCoins(m.group(3)));
            if ((m = INSTANT_SELL.matcher(line)).matches()) return new Event(now, false, m.group(2).trim(), receiptCoins(m.group(1)), receiptCoins(m.group(3)), Receipt.INSTANT_SELL);
        } catch (NumberFormatException e) { return null; }
        return null;
    }

    private static final class Lot {
        double units;
        final double perUnit, estimate;
        final long buyOrder,time;
        final String name;
        Lot(Event e, double perUnit, double estimate, long buyOrder) {
            this.time=e.ts;
            this.name=e.item;
            this.units=e.units;
            this.perUnit = perUnit; this.estimate = estimate; this.buyOrder = buyOrder;
        }
    }

    private record Quote(double estimate, long ts) {}
    private final Map<String, Quote> quotes = new LinkedHashMap<>();
    private static final long QUOTE_LIFE_MS = 120_000;
    private int partialSales;
    private int mixedSales;
    private double otherProceeds;

    public record Recap(double actualProfit, int matched, int partial, int unmatched,
                        double estimatedUnits, double estimatedProfit, double actualOnEstimatedUnits,
                        double otherProceeds) {}

    synchronized void noteEstimate(String item, double estimate, long ts) {
        String key = itemKey(item);
        Quote previous = quotes.get(key);
        if (previous != null && previous.ts() > ts) return;
        quotes.remove(key);
        quotes.put(key, new Quote(estimate, ts));
        if (quotes.size() > 512) quotes.remove(quotes.keySet().iterator().next());
    }

    private static String itemKey(String item) {
        return ItemNames.key(item);
    }

    private final Map<String, Deque<Lot>> stock = new HashMap<>();
    private final Map<String, Deque<Lot>> craftStock = new HashMap<>();
    private final Map<String, Deque<Lot>> auctionMaterials = new HashMap<>();
    private final Deque<SessionProfit.Sale> recentCrafts = new ArrayDeque<>();
    private double craftProfit;
    private double craftMaterialCost;
    private double craftProceeds;
    private int craftSales;
    private int unpricedCraftSales;
    private double auctionProfit;
    private int auctionSales;
    private int unpricedAuctionSales;
    private int mixedAuctionSales;
    private final Deque<SessionProfit.Sale> recentAuctions = new ArrayDeque<>();
    private final List<Flip> flips = new ArrayList<>();
    private int unmatched = 0;
    private int firstSessionFlip = 0;
    private long sessionStart;
    private long buyOrders;
    private long sessionBuyOrderFloor;
    private final Path file;

    public BzTracker(Path file, long now) { this.file = file; this.sessionStart = now; load(); }

    public synchronized void accept(Event e) {
        accept(e, true);
    }

    public synchronized void accept(Event e, boolean matchPurchases) {
        if (!valid(e) || (e.buy && e.coins <= 0)) return;
        if (e.receipt == Receipt.INSTANT_SELL) {
            if (matchPurchases) {
                applyInstantSale(e, sessionBuyOrderFloor);
                String row = logLine(e, "X", Double.NaN).stripTrailing() + "\t" + sessionBuyOrderFloor + "\n";
                try { writeLog(row); } catch (IOException ignored) { }
            }
            return;
        }
        Quote quote = e.buy ? quotes.get(itemKey(e.item)) : null;
        double estimate = quote != null && e.ts >= quote.ts() && e.ts - quote.ts() < QUOTE_LIFE_MS
                ? quote.estimate() : Double.NaN;
        StringBuilder log = new StringBuilder();
        boolean countedCraft = false;
        if (!e.buy && matchPurchases) {
            int previous = craftSales;
            double crafted = matchCraftSale(e);
            if (crafted > 0) {
                double craftRevenue = e.coins * (crafted / e.units);
                log.append(logLine(new Event(e.ts, false, e.item, crafted, craftRevenue), "R", Double.NaN));
                e = new Event(e.ts, false, e.item, e.units - crafted, e.coins - craftRevenue);
            }
            countedCraft = craftSales > previous;
        }
        if (e.units > 1e-9) {
            int previous = flips.size();
            apply(e, estimate, matchPurchases);
            if (countedCraft && flips.size() > previous) mixedSales++;
            String action = e.receipt == Receipt.BUY_ORDER ? "O" : e.buy ? "B" : matchPurchases ? "S" : "U";
            log.append(logLine(e, action, estimate));
        }
        try { writeLog(log.toString()); } catch (IOException ignored) { }
    }

    record Ingredient(String name, double units) {}

    synchronized void acceptAuctionPurchase(Event purchase) {
        if (!valid(purchase) || purchase.coins <= 0) return;
        addAuctionMaterials(purchase);
        try { writeLog(logLine(purchase, "A", Double.NaN)); } catch (IOException ignored) { }
    }

    synchronized void acceptAuctionSale(Event sale) {
        if (!valid(sale)) return;
        applyAuctionSale(sale);
        try { writeLog(logLine(sale, "H", Double.NaN)); } catch (IOException ignored) { }
    }

    private void addAuctionMaterials(Event purchase) {
        auctionMaterials.computeIfAbsent(itemKey(purchase.item), key -> new ArrayDeque<>())
                .addLast(new Lot(purchase, purchase.coins / purchase.units, Double.NaN, 0));
    }

    private void applyAuctionSale(Event sale) {
        // An acquired copy might be the one being resold. Retire it before assigning a craft cost.
        double units = sale.units;
        double cost = 0;
        String key = itemKey(sale.item);
        Deque<Lot> lots = auctionMaterials.get(key);
        while (units > 1e-9 && lots != null && !lots.isEmpty()) {
            Lot lot = lots.peekFirst();
            double take = Math.min(units, lot.units);
            cost += take * lot.perUnit;
            lot.units -= take;
            units -= take;
            if (lot.units <= 1e-9) lots.pollFirst();
        }
        if (lots != null && lots.isEmpty()) auctionMaterials.remove(key);
        double purchased = sale.units - units;
        boolean matched = purchased > 1e-9;
        if (matched) {
            double net = sale.coins * (purchased / sale.units) - cost;
            auctionProfit += net;
            auctionSales++;
            pastAuctions.add(new SessionProfit.Sale(sale.ts, sale.item, net));
            SessionProfit.remember(recentAuctions, new SessionProfit.Sale(sale.ts, sale.item, net));
        }
        if (units > 1e-9) {
            int previous = craftSales;
            double received = sale.coins * (units / sale.units);
            double crafted = matchCraftSale(new Event(sale.ts, false, sale.item, units, received));
            if (matched && craftSales > previous) mixedAuctionSales++;
            if (units - crafted > 1e-9) {
                unpricedAuctionSales++;
                otherProceeds += received * ((units - crafted) / units);
            }
        }
    }

    synchronized void acceptCraft(String item, long units, List<Ingredient> ingredients, long now) {
        if (units <= 0 || item.isBlank()) return;
        Map<String, Double> required = new LinkedHashMap<>();
        for (Ingredient ingredient : ingredients) {
            if (ingredient.name().isBlank() || !Double.isFinite(ingredient.units()) || ingredient.units() <= 0) return;
            required.merge(itemKey(ingredient.name()), ingredient.units(), Double::sum);
        }
        if (required.containsKey(itemKey(item))) return;
        double cost = 0;
        boolean fullyCosted = !required.isEmpty();
        StringBuilder log = new StringBuilder();
        for (var ingredient : required.entrySet()) {
            double need = ingredient.getValue();
            if (!Double.isFinite(need)) return;
        }
        for (var ingredient : required.entrySet()) {
            String name = ingredient.getKey();
            double needed = ingredient.getValue();
            double ingredientCost = consumeIngredient(name, needed);
            if (Double.isNaN(ingredientCost)) fullyCosted = false;
            else cost += ingredientCost;
            log.append(logLine(new Event(now, false, name, needed, 0), "I", Double.NaN));
        }
        Event batch = new Event(now, true, item, units, fullyCosted && Double.isFinite(cost) && cost > 0 ? cost : -1);
        addCraftBatch(batch);
        log.append(logLine(batch, "C", Double.NaN));
        try { writeLog(log.toString()); } catch (IOException ignored) { }
    }

    /** Remove ingredients from local stock while retaining their paid cost for the output. */
    private double consumeIngredient(String item, double needed) {
        return consumeStock(item, needed, List.of(craftStock, stock, auctionMaterials));
    }

    private void retireBazaarStock(Event sale) {
        consumeStock(itemKey(sale.item), sale.units, List.of(craftStock, stock));
    }

    private double consumeStock(String item, double needed, List<Map<String, Deque<Lot>>> inventories) {
        double cost = 0;
        for (Map<String, Deque<Lot>> inventory : inventories) {
            Deque<Lot> lots = inventory.get(item);
            if (lots == null) continue;
            while (needed > 1e-9 && !lots.isEmpty()) {
                Lot lot = lots.peekFirst();
                double units = Math.min(needed, lot.units);
                cost += units * lot.perUnit;
                lot.units -= units;
                needed -= units;
                if (lot.units <= 1e-9) lots.pollFirst();
            }
            if (lots.isEmpty()) inventory.remove(item);
        }
        return needed > 1e-9 ? Double.NaN : cost;
    }

    private void addCraftBatch(Event batch) {
        craftStock.computeIfAbsent(itemKey(batch.item), key -> new ArrayDeque<>())
                .addLast(new Lot(batch, batch.coins > 0 ? batch.coins / batch.units : Double.NaN, Double.NaN, 0));
    }

    private double matchCraftSale(Event sale) {
        String key = itemKey(sale.item);
        Deque<Lot> batches = craftStock.get(key);
        if (batches == null) return 0;
        double remaining = sale.units, cost = 0, costedUnits = 0;
        while (remaining > 1e-9 && !batches.isEmpty()) {
            Lot batch = batches.peekFirst();
            double sold = Math.min(batch.units, remaining);
            if (Double.isFinite(batch.perUnit)) {
                cost += sold * batch.perUnit;
                costedUnits += sold;
            }
            remaining -= sold;
            batch.units -= sold;
            if (batch.units <= 1e-9) batches.pollFirst();
        }
        if (batches.isEmpty()) craftStock.remove(key);
        double matched = sale.units - remaining;
        if (costedUnits > 1e-9) {
            double received = sale.coins * (costedUnits / sale.units);
            double net = received - cost;
            craftMaterialCost += cost;
            craftProceeds += received;
            craftProfit += net;
            craftSales++;
            pastCrafts.add(new SessionProfit.Sale(sale.ts, sale.item, net));
            SessionProfit.remember(recentCrafts, new SessionProfit.Sale(sale.ts, sale.item, net));
        }
        if (matched - costedUnits > 1e-9) {
            unpricedCraftSales++;
            otherProceeds += sale.coins * ((matched - costedUnits) / sale.units);
        }
        return matched;
    }

    /** FIFO cost per unit for the exact tracked quantity; unknown lots have no price. */
    synchronized double trackedUnitCost(String item, double quantity) {
        if (!Double.isFinite(quantity) || quantity <= 0) return Double.NaN;
        double need = quantity, cost = 0;
        for (Map<String, Deque<Lot>> inventory : List.of(craftStock, stock)) {
            Deque<Lot> lots = inventory.get(itemKey(item));
            if (lots == null) continue;
            for (Lot lot : lots) {
                if (!Double.isFinite(lot.perUnit)) return Double.NaN;
                double take = Math.min(need, lot.units);
                cost += take * lot.perUnit;
                need -= take;
                if (need <= 1e-9) return cost / quantity;
            }
        }
        return Double.NaN;
    }

    synchronized double sessionCraftProfit() { return craftProfit; }
    synchronized int sessionCraftSales() { return craftSales; }

    record SharedSession(long start, double profit, int flips) {}

    synchronized SharedSession sharedSession() {
        return new SharedSession(sessionStart, sessionProfit() + craftProfit, sessionFlips() + craftSales - mixedSales);
    }

    synchronized SessionProfit.Totals sessionTotals(SessionProfit manual, SessionProfit.Auction auction) {
        boolean local = !auction.available();
        if (local) auction = new SessionProfit.Auction(auctionProfit, auctionSales, unpricedAuctionSales, "");
        return new SessionProfit.Totals(sessionProfit(), craftProfit + manual.craftCoins(),
                craftMaterialCost + manual.craftCost(), craftProceeds + manual.craftProceeds(),
                auction, sessionFlips(), craftSales + manual.crafts(),
                mixedSales + (local ? mixedAuctionSales : 0), unpricedCraftSales, local);
    }

    synchronized List<SessionProfit.Sale> recentSessionSales(boolean localAuctions) {
        List<SessionProfit.Sale> result = new ArrayList<>(recentCrafts);
        if (localAuctions) result.addAll(recentAuctions);
        for (int i = Math.max(firstSessionFlip, flips.size() - SessionProfit.RECENT_LIMIT); i < flips.size(); i++) {
            Flip flip = flips.get(i);
            result.add(new SessionProfit.Sale(flip.ts, flip.item, flip.profit()));
        }
        return result;
    }

    synchronized double pendingCraftUnits() {
        return craftStock.values().stream().flatMap(Deque::stream).mapToDouble(lot -> lot.units).sum();
    }

    private static boolean valid(Event e) {
        return e != null && !e.item.isBlank() && Double.isFinite(e.units) && e.units > 0
                && Double.isFinite(e.coins) && e.coins >= 0 && Double.isFinite(e.coins / e.units);
    }

    private void apply(Event e, double estimate, boolean matchPurchases) {
        String key = itemKey(e.item);
        if (e.buy) {
            long order = e.receipt == Receipt.BUY_ORDER ? ++buyOrders : 0;
            stock.computeIfAbsent(key, k -> new ArrayDeque<>()).addLast(new Lot(e, e.coins / e.units, estimate, order));
            return;
        }
        matchPurchaseSale(e, matchPurchases ? stock.get(key) : null, -1);
    }

    private void applyInstantSale(Event sale, long orderFloor) {
        String key = itemKey(sale.item);
        double remaining = matchPurchaseSale(sale, stock.get(key), orderFloor);
        // Retire any extra units without giving them profit credit.
        if (remaining > 1e-9) consumeStock(key, remaining, List.of(craftStock, stock));
    }

    /** An order floor of -1 allows all purchase lots, as for a sell-offer claim. */
    private double matchPurchaseSale(Event e, Deque<Lot> lots, long orderFloor) {
        double need = e.units, cost = 0, got = 0, estimatedUnits = 0, estimatedProfit = 0, estimatedCost = 0;
        if (lots != null) {
            var iter = lots.iterator();
            while (need > 1e-9 && iter.hasNext()) {
                Lot l = iter.next();
                if (l.buyOrder <= orderFloor) continue;
                double take = Math.min(l.units, need);
                cost += take * l.perUnit; got += take; need -= take; l.units -= take;
                if (Double.isFinite(l.estimate)) {
                    estimatedUnits += take;
                    estimatedProfit += take * l.estimate;
                    estimatedCost += take * l.perUnit;
                }
                if (l.units <= 1e-9) iter.remove();
            }
        }
        if (need > 1e-9 && orderFloor < 0) {
            unmatched++;
            otherProceeds += e.coins * (need / e.units);
        }
        if (got <= 1e-9) return need;
        flips.add(new Flip(e.ts, e.item, got, cost, e.coins * (got / e.units),
                estimatedUnits, estimatedProfit, e.coins * (estimatedUnits / e.units) - estimatedCost));
        if (need > 1e-9) {
            if (orderFloor >= 0) unmatched++;
            partialSales++;
        }
        return need;
    }

    public synchronized void newSession(long now) {
        sessionStart = now;
        sessionBuyOrderFloor = buyOrders;
        firstSessionFlip = flips.size();
        unmatched = 0;
        partialSales = 0;
        mixedSales = 0;
        otherProceeds = 0;
        craftProfit = 0;
        craftMaterialCost = 0;
        craftProceeds = 0;
        craftSales = 0;
        unpricedCraftSales = 0;
        auctionProfit = 0;
        auctionSales = 0;
        unpricedAuctionSales = 0;
        mixedAuctionSales = 0;
        recentCrafts.clear();
        recentAuctions.clear();
    }

    public synchronized Recap recap() {
        double actual = 0, units = 0, estimate = 0, comparableActual = 0;
        for (int i = firstSessionFlip; i < flips.size(); i++) {
            Flip flip = flips.get(i);
            actual += flip.profit();
            units += flip.estimatedUnits;
            estimate += flip.estimatedProfit;
            comparableActual += flip.realizedOnEstimatedUnits;
        }
        return new Recap(actual, sessionFlips() - partialSales, partialSales,
                unmatched - partialSales, units, estimate, comparableActual, otherProceeds);
    }

    /** Profit of the flips since the session began (or since `since` if given). */
    public synchronized double profit(long since) { double p = 0; for (Flip f : flips) if (f.ts >= since) p += f.profit(); return p; }
    public synchronized double sessionProfit() {
        double result = 0;
        for (int i = firstSessionFlip; i < flips.size(); i++) result += flips.get(i).profit();
        return result;
    }
    public synchronized int sessionFlips() { return flips.size() - firstSessionFlip; }
    public synchronized double allTimeProfit() { return profit(0); }
    public synchronized int unmatched() { return unmatched; }
    public synchronized double otherProceeds() { return otherProceeds; }
    public synchronized long sessionStart() { return sessionStart; }
    /** Profits of the last n flips of this session, oldest first. */
    public synchronized double[] recentProfits(int n) {
        List<Double> l = new ArrayList<>();
        for (int i = flips.size() - 1; i >= firstSessionFlip && l.size() < n; i--) l.add(0, flips.get(i).profit());
        double[] r = new double[l.size()]; for (int i = 0; i < r.length; i++) r[i] = l.get(i);
        return r;
    }
    public synchronized Flip last() { return sessionFlips() == 0 ? null : flips.get(flips.size() - 1); }

    /** Coins per hour since the session began, using the time of the first flip so idle time before it is not counted. */
    public synchronized double perHour(long now) {
        if (sessionFlips() == 0) return 0;
        long first = flips.get(firstSessionFlip).ts;
        double hours = Math.max(now - first, 60_000L) / 3_600_000.0;     // at least one minute, so one early flip does not look huge
        return sessionProfit() / hours;
    }

    // ---- storage: one tab separated line per event, replayed on start. Local file only. ----
    private final List<SessionProfit.Sale> pastCrafts=new ArrayList<>(),pastAuctions=new ArrayList<>();
    synchronized ProfitCoach.Book coachBook(long today){return coachBook(today,0);}
    synchronized ProfitCoach.Book coachBook(long today,long since){
        var b=new ProfitCoach.Book(today);
        for(var f:flips)b.record(0,f.ts,f.item,f.profit());
        for(var f:pastCrafts)b.record(1,f.ts(),f.item(),f.coins());
        for(var f:pastAuctions)b.record(2,f.ts(),f.item(),f.coins());
        for(var inventory:List.of(stock,craftStock,auctionMaterials))
            for(var entry:inventory.entrySet())for(var lot:entry.getValue()){
                if(lot.units<=0||lot.time<since)continue;
                b.open.add(entry.getKey());
                if(Double.isFinite(lot.perUnit))b.invested+=lot.units*lot.perUnit;
                else b.unknown=true;
            }
        return b;
    }
    synchronized String mark(String item,double net){
        double qty=0,cost=0;
        for(var book:List.of(stock,craftStock)){
            var lots=book.get(itemKey(item));
            if(lots==null)continue;
            for(var lot:lots){
                if(!Double.isFinite(lot.perUnit))return "Some lots lack cost. No profit estimate.";
                qty+=lot.units;
                cost+=lot.units*lot.perUnit;
            }
        }
        if(qty<=0||net<=0||!Double.isFinite(net))return "";
        return "Local ×"+Math.round(qty)+" · est. instant net "+BzHud.coins(net*qty)
            +" · unrealized "+BzHud.coins(net*qty-cost)+" before slippage";
    }
    record Position(String name,int source,long quantity,double cost,boolean missing,long latest){}
    synchronized List<Position> positions(){
        var rows=new ArrayList<Position>();
        for(var book:List.of(stock,craftStock,auctionMaterials)){
            for(var lots:book.values()){
                double qty=0,cost=0;
                boolean unknown=false;
                Lot latest=null;
                for(var lot:lots){
                    if(lot.units<=0)continue;
                    qty+=lot.units;
                    if(latest==null||lot.time>latest.time)latest=lot;
                    if(Double.isFinite(lot.perUnit))cost+=lot.units*lot.perUnit;else unknown=true;
                }
                if(latest!=null)rows.add(new Position(latest.name,book==stock?0:book==craftStock?1:2,
                    Math.round(qty),cost,unknown,latest.time));
            }
        }
        return rows;
    }

    record Result(int count,double coins){}
    synchronized Result[] results(int days){
        var zone=java.time.ZoneId.systemDefault();
        var today=java.time.LocalDate.now(zone);
        long start=days==0?0:today.minusDays(days-1).atStartOfDay(zone).toInstant().toEpochMilli();
        long end=today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli();
        var bz=flips.stream().filter(f->f.ts>=start&&f.ts<end).mapToDouble(Flip::profit).summaryStatistics();
        var result=new Result[3];
        result[0]=new Result((int)bz.getCount(),bz.getSum());
        int i=1;
        for(var sales:List.of(pastCrafts,pastAuctions)){
            var stats=sales.stream().filter(s->s.ts()>=start&&s.ts()<end).mapToDouble(SessionProfit.Sale::coins).summaryStatistics();
            result[i++]=new Result((int)stats.getCount(),stats.getSum());
        }
        return result;
    }

    private void load() {
        if (file == null || !Files.exists(file)) return;
        try {
            for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                String[] p = line.split("\t");
                if (p.length < 5) continue;
                try {
                    String action = p[1];
                    if (!List.of("B", "O", "S", "U", "C", "R", "I", "A", "H", "D", "X").contains(action)) continue;
                    // Older clients skip these new rows rather than treating them as purchased-stock sales.
                    String stamp = action.equals("U") && p[0].startsWith("U:") ? p[0].substring(2) : p[0];
                    boolean order = action.equals("O");
                    Event e = new Event(Long.parseLong(stamp), order || action.equals("B"), p[2],
                            Double.parseDouble(p[3]), Double.parseDouble(p[4]), order ? Receipt.BUY_ORDER : Receipt.OTHER);
                    double estimate = Double.NaN;
                    if (p.length >= 6) {
                        try { estimate = Double.parseDouble(p[5]); } catch (NumberFormatException ignored) { }
                    }
                    if (action.equals("C") && e.coins == -1 && valid(new Event(e.ts, true, e.item, e.units, 0))) {
                        addCraftBatch(e);
                    } else if (valid(e)) {
                        switch (action) {
                            case "C" -> addCraftBatch(e);
                            case "R" -> matchCraftSale(e);
                            case "I" -> consumeIngredient(itemKey(e.item), e.units);
                            case "A" -> { if (e.coins > 0) addAuctionMaterials(e); }
                            case "H" -> applyAuctionSale(e);
                            case "D" -> retireBazaarStock(e);
                            case "X" -> {
                                if (p.length >= 6) {
                                    long floor = Long.parseLong(p[5]);
                                    if (floor >= 0) applyInstantSale(e, floor);
                                }
                            }
                            default -> {
                                if (!e.buy || e.coins > 0) apply(e, estimate, !action.equals("U"));
                            }
                        }
                    }
                } catch (NumberFormatException ignored) { }
            }
        } catch (IOException ignored) { }
        // Replay reconstructs open lots. A new session starts with an empty profit display.
        newSession(sessionStart);
    }

    private static String logLine(Event e, String action, double estimate) {
        return (action.equals("U") ? "U:" : "") + e.ts + "\t" + action + "\t" + e.item.replace('\t', ' ') + "\t" + e.units + "\t" + e.coins
                + (Double.isFinite(estimate) ? "\t" + estimate : "") + "\n";
    }

    private void writeLog(String rows) throws IOException {
        if (file == null || rows.isEmpty()) return;
        Files.writeString(file, rows, StandardCharsets.UTF_8,
                java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
    }

    /** Deletes the saved history on this PC and starts from nothing. */
    public synchronized void clearAll(long now) {
        stock.clear(); craftStock.clear(); auctionMaterials.clear(); flips.clear(); pastCrafts.clear(); pastAuctions.clear(); quotes.clear();
        buyOrders = 0;
        newSession(now);
        if (file != null) try { Files.deleteIfExists(file); } catch (IOException ignored) { }
    }
}

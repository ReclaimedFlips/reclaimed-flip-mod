package com.reclaimedmarket.alerts;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;

/** Session accounting independent of the Bazaar FIFO ledger and its optional sharing. */
final class SessionProfit {
    record Auction(double coins, int flips, int untracked, String status) {
        static Auction status(String text) { return new Auction(0, 0, 0, text); }
        boolean available() { return status.isEmpty(); }

        static Auction parse(String body) {
            String[] fields = body.strip().split("\t", 4);
            if (fields.length >= 2 && fields[0].equals("error")) return status(fields[1]);
            if (fields.length < 3 || !fields[0].equals("auction_session"))
                return status("Server needs the session profit update.");
            double coins = Double.parseDouble(fields[1]);
            int flips = Integer.parseInt(fields[2]);
            int untracked = fields.length == 4 ? Integer.parseInt(fields[3]) : 0;
            if (!Double.isFinite(coins) || flips < 0 || untracked < 0)
                throw new IllegalArgumentException("Invalid auction totals");
            return new Auction(coins, flips, untracked, "");
        }
    }

    static final int RECENT_LIMIT = 8;

    record Sale(long ts, String item, double coins) {}

    record Totals(double bazaar, double craft, double craftCost, double craftProceeds,
                  Auction auction, int bazaarFlips, int craftFlips, int mixedSales, int unpricedCraftSales,
                  boolean localAuctions) {
        double coins() { return bazaar + craft + (auction.available() ? auction.coins() : 0); }
        int flips() { return bazaarFlips + craftFlips - mixedSales + (auction.available() ? auction.flips() : 0); }
    }

    static void remember(Deque<Sale> recent, Sale sale) {
        recent.addLast(sale);
        if (recent.size() > RECENT_LIMIT) recent.removeFirst();
    }

    private final Deque<Sale> recentCrafts = new ArrayDeque<>();
    private double craftCoins;
    private double craftCost;
    private double craftProceeds;
    private int crafts;

    void recordCraft(double cost, double proceeds) {
        if (!Double.isFinite(cost) || !Double.isFinite(proceeds) || cost < 0 || proceeds < 0)
            throw new IllegalArgumentException("Costs and proceeds must be nonnegative numbers.");
        double coins = proceeds - cost;
        craftCoins += coins;
        craftCost += cost;
        craftProceeds += proceeds;
        crafts++;
        remember(recentCrafts, new Sale(System.currentTimeMillis(), "Craft sale", coins));
    }

    double craftCoins() { return craftCoins; }
    double craftCost() { return craftCost; }
    double craftProceeds() { return craftProceeds; }
    int crafts() { return crafts; }

    List<Sale> recentSales(List<Sale> tracked) {
        List<Sale> sales = new ArrayList<>(tracked);
        sales.addAll(recentCrafts);
        sales.sort(Comparator.comparingLong(Sale::ts));
        return sales.subList(Math.max(0, sales.size() - RECENT_LIMIT), sales.size());
    }

    void reset() {
        craftCoins = 0;
        craftCost = 0;
        craftProceeds = 0;
        crafts = 0;
        recentCrafts.clear();
    }
}

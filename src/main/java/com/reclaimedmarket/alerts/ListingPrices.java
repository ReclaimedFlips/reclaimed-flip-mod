package com.reclaimedmarket.alerts;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.regex.Pattern;

final class ListingPrices {
    private static final Pattern ORDER_NAME = Pattern.compile("^BUY (.+)$");
    private static final Pattern ORDER_PRICE = Pattern.compile(
            "^(?:Price per unit|Price per item): ([0-9,.]+) coins$", Pattern.CASE_INSENSITIVE);
    private static final Pattern OFFER_AMOUNT = Pattern.compile(
            "^(?:Offer amount|Amount|Quantity): ([0-9,]+)(?:x| items?)?$", Pattern.CASE_INSENSITIVE);

    record BuyOrder(String name, double price) {}

    static BuyOrder buyOrder(String name, List<String> lore) {
        var title = ORDER_NAME.matcher(name);
        if (!title.matches()) return null;
        for (String line : lore) {
            var price = ORDER_PRICE.matcher(line.strip());
            if (price.matches()) {
                double value = number(price.group(1));
                if (value > 0) return new BuyOrder(title.group(1), value);
            }
        }
        return null;
    }

    static double quantity(List<String> lore) {
        for (String line : lore) {
            var amount = OFFER_AMOUNT.matcher(line.strip());
            if (amount.matches()) {
                double value = number(amount.group(1));
                if (value > 0) return value;
            }
        }
        return Double.NaN;
    }

    private static double number(String value) {
        try {
            double n = Double.parseDouble(value.replace(",", ""));
            return Double.isFinite(n) ? n : Double.NaN;
        } catch (NumberFormatException e) {
            return Double.NaN;
        }
    }

    record Suggestion(double target, double breakEven, boolean crossesBid, boolean belowCost) {}

    static Suggestion suggest(double bid, double offer, double paid, double tax) {
        if (!Double.isFinite(bid) || !Double.isFinite(offer) || bid <= 0 || offer <= 0
                || !Double.isFinite(tax) || tax < 0 || tax >= 1)
            return new Suggestion(Double.NaN, Double.NaN, false, false);
        double target = BigDecimal.valueOf(offer).movePointRight(1).setScale(0, RoundingMode.CEILING)
                .subtract(BigDecimal.ONE).movePointLeft(1).doubleValue();
        double breakEven = Double.isFinite(paid) && paid >= 0
                ? BigDecimal.valueOf(paid).divide(BigDecimal.valueOf(1 - tax), 1, RoundingMode.CEILING).doubleValue()
                : Double.NaN;
        boolean crossesBid = target <= bid;
        boolean belowCost = target < breakEven;
        return new Suggestion(crossesBid || belowCost ? Double.NaN : target, breakEven, crossesBid, belowCost);
    }
}

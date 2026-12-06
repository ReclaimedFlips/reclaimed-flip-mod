package com.reclaimedmarket.alerts;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** A craft starts with a real output click and completes only from server inventory updates. */
final class CraftTransaction {
    static final int GRID_SIZE = 9;
    static final int INVENTORY_SIZE = 36;
    static final int CURSOR = GRID_SIZE + INVENTORY_SIZE;

    record Stack(String id, String name, int count) {
        static final Stack EMPTY = new Stack("", "", 0);
    }

    record Result(String item, int units, List<BzTracker.Ingredient> ingredients) {}

    private final Stack[] before;
    private final Stack[] confirmed;
    private final Stack output;
    private final boolean quick;

    CraftTransaction(Stack[] before, Stack output, boolean quick) {
        this.before = before.clone();
        this.confirmed = before.clone();
        this.output = output;
        this.quick = quick;
    }

    boolean expects(Stack stack) {
        return output.id().equals(stack.id());
    }

    boolean update(int slot, Stack stack) {
        if (confirmed[slot].equals(stack)) return false;
        confirmed[slot] = stack;
        return true;
    }

    Result complete() {
        int received = 0;
        for (int slot = GRID_SIZE; slot <= CURSOR; slot++) {
            if (expects(confirmed[slot])) received += confirmed[slot].count();
            if (expects(before[slot])) received -= before[slot].count();
        }
        if (received <= 0) return null;
        Map<String, Integer> consumed = new HashMap<>();
        int start = quick ? GRID_SIZE : 0;
        int end = quick ? CURSOR + 1 : GRID_SIZE;
        for (int slot = start; slot < end; slot++) {
            if (!quick && expects(before[slot]) &&
                    (!expects(confirmed[slot]) || confirmed[slot].count() < before[slot].count()))
                return new Result(output.name(), received, List.of());
            add(consumed, before[slot], 1);
            add(consumed, confirmed[slot], -1);
        }
        if (!quick) {
            Map<String, Integer> returned = new HashMap<>();
            for (int slot = GRID_SIZE; slot <= CURSOR; slot++) {
                add(returned, before[slot], -1);
                add(returned, confirmed[slot], 1);
            }
            consumed.replaceAll((name, count) -> count - Math.max(0, returned.getOrDefault(name, 0)));
        }
        var ingredients = consumed.entrySet().stream()
                .filter(entry -> entry.getValue() > 0)
                .sorted(Map.Entry.comparingByKey())
                .map(entry -> new BzTracker.Ingredient(entry.getKey(), entry.getValue()))
                .toList();
        return ingredients.isEmpty() ? null : new Result(output.name(), received, ingredients);
    }

    private void add(Map<String, Integer> counts, Stack stack, int sign) {
        if (stack.count() > 0 && !expects(stack) && !stack.name().isBlank())
            counts.merge(ItemNames.key(stack.name()), sign * stack.count(), Integer::sum);
    }
}

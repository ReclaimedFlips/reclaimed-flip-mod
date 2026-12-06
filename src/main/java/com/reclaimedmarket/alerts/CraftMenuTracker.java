package com.reclaimedmarket.alerts;

import java.util.Arrays;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/** Observes Hypixel's Craft Item chest menu without changing or sending any inputs. */
public final class CraftMenuTracker {
    private static final int[] GRID = {10, 11, 12, 19, 20, 21, 28, 29, 30};
    private static final int RESULT = 23;
    private static final int TIMEOUT_TICKS = 100;
    private static final int SETTLE_TICKS = 3;

    private static CraftMenuTracker instance;
    private final BzHud hud;
    private AbstractContainerMenu menu;
    private ClientPacketListener connection;
    private CraftTransaction pending;
    private int outputSlot;
    private int tick;
    private int started;
    private int lastUpdate;

    CraftMenuTracker(BzHud hud) {
        this.hud = hud;
        instance = this;
    }

    public static CraftMenuTracker instance() { return instance; }

    public void click(Minecraft client, int containerId, int clicked, ContainerInput input) {
        boolean canCraft = hud.trackOn() && client.player != null && ItemTips.onHypixel()
                && client.gui.screen() instanceof ContainerScreen;
        if (!canCraft) {
            discard();
            return;
        }
        var screen = (ContainerScreen) client.gui.screen();
        var current = screen.getMenu();
        String title = BzTracker.plain(screen.getTitle().getString());
        boolean grid = title.equals("Craft Item") && current.getRowCount() == 6;
        boolean quick = grid && (clicked == 16 || clicked == 25 || clicked == 34);
        quick |= title.matches("Quick Crafting(?: \\(\\d+/\\d+\\))?")
                && clicked >= 0 && clicked < current.getRowCount() * 9;
        boolean taking = input == ContainerInput.PICKUP || input == ContainerInput.QUICK_MOVE || input == ContainerInput.SWAP;
        if (!taking || current.containerId != containerId || !((grid && clicked == RESULT) || quick)) {
            finish(client);
            return;
        }
        var output = stack(current.getSlot(clicked).getItem());
        if (output.count() == 0 || output.name().isBlank()) {
            finish(client);
            return;
        }
        if (pending != null && menu == current && clicked == outputSlot && pending.expects(output)) return;
        finish(client);

        var before = new CraftTransaction.Stack[CraftTransaction.CURSOR + 1];
        Arrays.fill(before, CraftTransaction.Stack.EMPTY);
        if (!quick) {
            for (int i = 0; i < GRID.length; i++) before[i] = stack(current.getSlot(GRID[i]).getItem());
            if (Arrays.stream(before, 0, GRID.length).allMatch(slot -> slot.count() == 0)) return;
        }
        for (int i = 0; i < CraftTransaction.INVENTORY_SIZE; i++)
            before[CraftTransaction.GRID_SIZE + i] = stack(client.player.getInventory().getItem(i));
        before[CraftTransaction.CURSOR] = stack(current.getCarried());
        menu = current;
        connection = client.getConnection();
        outputSlot = clicked;
        started = lastUpdate = tick;
        pending = new CraftTransaction(before, output, quick);
    }

    public void slotUpdate(Minecraft client, int containerId, int index, ItemStack item) {
        if (!observing(client)) return;
        AbstractContainerMenu source = containerId == menu.containerId ? menu
                : containerId == 0 ? client.player.inventoryMenu : null;
        if (source == null || index < 0 || index >= source.slots.size()) return;
        if (source == menu) {
            for (int i = 0; i < GRID.length; i++) {
                if (index == GRID[i]) {
                    update(i, item);
                    return;
                }
            }
        }
        Slot slot = source.getSlot(index);
        if (slot.container == client.player.getInventory()) inventoryUpdate(client, slot.getContainerSlot(), item);
    }

    public void inventoryUpdate(Minecraft client, int index, ItemStack item) {
        if (observing(client) && index >= 0 && index < CraftTransaction.INVENTORY_SIZE)
            update(CraftTransaction.GRID_SIZE + index, item);
    }

    public void cursorUpdate(Minecraft client, ItemStack item) {
        if (observing(client) && client.player.containerMenu == menu) update(CraftTransaction.CURSOR, item);
    }

    private void update(int index, ItemStack stack) {
        if (pending.update(index, stack(stack))) lastUpdate = tick;
    }

    void tick(Minecraft client) {
        tick++;
        if (!observing(client)) {
            discard();
            return;
        }
        if (client.player.containerMenu != menu || tick - started >= TIMEOUT_TICKS) {
            finish(client);
        } else if (tick - lastUpdate >= SETTLE_TICKS && pending.complete() != null) {
            finish(client);
        }
    }

    void finish(Minecraft client) {
        if (observing(client)) {
            var result = pending.complete();
            if (result != null) hud.onMenuCraft(result);
        }
        discard();
    }

    private boolean observing(Minecraft client) {
        return pending != null && client.player != null && client.getConnection() == connection;
    }

    private void discard() {
        pending = null;
        menu = null;
        connection = null;
    }

    static CraftTransaction.Stack stack(ItemStack stack) {
        if (stack.isEmpty()) return CraftTransaction.Stack.EMPTY;
        String name = ItemNames.display(BzTracker.plain(stack.getHoverName().getString()));
        var custom = stack.get(DataComponents.CUSTOM_DATA);
        String id = "";
        if (custom != null) {
            var data = custom.copyTag();
            id = data.getCompound("ExtraAttributes").orElse(data).getStringOr("id", "");
        }
        if (id.isBlank()) id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        return new CraftTransaction.Stack(id + "/" + ItemNames.key(name), name, stack.getCount());
    }
}

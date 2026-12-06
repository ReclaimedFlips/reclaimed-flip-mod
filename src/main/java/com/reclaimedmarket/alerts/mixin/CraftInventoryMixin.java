package com.reclaimedmarket.alerts.mixin;

import com.reclaimedmarket.alerts.CraftMenuTracker;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundContainerSetContentPacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket;
import net.minecraft.network.protocol.game.ClientboundSetCursorItemPacket;
import net.minecraft.network.protocol.game.ClientboundSetPlayerInventoryPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
abstract class CraftInventoryMixin {
    @Inject(method = "handleContainerContent", at = @At("RETURN"))
    private void reclaimedFlip$onContent(ClientboundContainerSetContentPacket packet, CallbackInfo ci) {
        var tracker = CraftMenuTracker.instance();
        if (tracker == null) return;
        var client = Minecraft.getInstance();
        for (int slot = 0; slot < packet.items().size(); slot++)
            tracker.slotUpdate(client, packet.containerId(), slot, packet.items().get(slot));
        if (client.player != null && client.player.containerMenu.containerId == packet.containerId())
            tracker.cursorUpdate(client, packet.carriedItem());
    }

    @Inject(method = "handleContainerSetSlot", at = @At("RETURN"))
    private void reclaimedFlip$onSlot(ClientboundContainerSetSlotPacket packet, CallbackInfo ci) {
        var tracker = CraftMenuTracker.instance();
        if (tracker != null)
            tracker.slotUpdate(Minecraft.getInstance(), packet.getContainerId(), packet.getSlot(), packet.getItem());
    }

    @Inject(method = "handleSetCursorItem", at = @At("RETURN"))
    private void reclaimedFlip$onCursor(ClientboundSetCursorItemPacket packet, CallbackInfo ci) {
        var tracker = CraftMenuTracker.instance();
        if (tracker != null) tracker.cursorUpdate(Minecraft.getInstance(), packet.contents());
    }

    @Inject(method = "handleSetPlayerInventory", at = @At("RETURN"))
    private void reclaimedFlip$onPlayerInventory(ClientboundSetPlayerInventoryPacket packet, CallbackInfo ci) {
        var tracker = CraftMenuTracker.instance();
        if (tracker != null) tracker.inventoryUpdate(Minecraft.getInstance(), packet.slot(), packet.contents());
    }
}

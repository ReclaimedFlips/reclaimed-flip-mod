package com.reclaimedmarket.alerts.mixin;

import com.reclaimedmarket.alerts.CraftMenuTracker;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MultiPlayerGameMode.class)
abstract class CraftClickMixin {
    @Inject(method = "handleContainerInput", at = @At("HEAD"))
    private void reclaimedFlip$observeClick(int containerId, int slot, int button, ContainerInput input,
                                            Player player, CallbackInfo ci) {
        var tracker = CraftMenuTracker.instance();
        if (tracker != null) tracker.click(Minecraft.getInstance(), containerId, slot, input);
    }
}

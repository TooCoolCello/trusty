package com.trusty.mixin;

import com.trusty.Xp;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// Honed's whetstone mends a tool in Whetstone.sharpen, and its first setDamageValue call (the tool's) is only reached
// on a stroke that mends something: count it in the tool's history. sharpen runs on both sides; only the server's
// counts. Skipped when Honed isn't installed.
@Pseudo
@Mixin(targets = "com.honed.Whetstone", remap = false)
public abstract class HonedSharpenMixin {
    @Inject(method = "sharpen", require = 1, at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/ItemStack;setDamageValue(I)V",
        ordinal = 0, shift = At.Shift.AFTER))
    private static void trusty$sharpened(ItemStack whetstone, ItemStack tool, Player player, CallbackInfoReturnable<Boolean> cir) {
        if (player instanceof ServerPlayer p) Xp.sharpened(p, tool);
    }
}

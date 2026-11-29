package com.trusty.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.trusty.Perk;
import com.trusty.Tools;
import net.minecraft.world.item.ElytraItem;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

// Unshaken on an elytra: broken (its last point of durability), it still flies. Every check goes through isFlyEnabled
// (NeoForge's canElytraFly too).
@Mixin(ElytraItem.class)
public abstract class ElytraItemMixin {
    @ModifyReturnValue(method = "isFlyEnabled", at = @At("RETURN"))
    private static boolean trusty$unshaken(boolean flies, ItemStack stack) {
        return flies || Tools.broken(stack) && Tools.has(stack, Perk.UNSHAKEN);
    }
}

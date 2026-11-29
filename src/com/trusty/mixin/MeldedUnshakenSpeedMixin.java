package com.trusty.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.trusty.Perk;
import com.trusty.Tools;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

// A broken Melded tool also mines at speed 0 in the item itself (getDestroySpeed); an Unshaken one keeps its speed,
// which Bonuses.breakSpeed halves. Skipped when Melded isn't installed.
@Pseudo
@Mixin(targets = "jf.crimson.melded.item.ModularToolItem", remap = false)
public abstract class MeldedUnshakenSpeedMixin {
    @WrapOperation(method = "getDestroySpeed", require = 1,
        at = @At(value = "INVOKE", target = "Ljf/crimson/melded/tool/ModularToolDurability;isBroken(Lnet/minecraft/world/item/ItemStack;)Z"))
    private boolean trusty$unshaken(ItemStack stack, Operation<Boolean> original) {
        return original.call(stack) && !Tools.has(stack, Perk.UNSHAKEN);
    }
}

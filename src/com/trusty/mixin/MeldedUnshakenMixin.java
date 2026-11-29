package com.trusty.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.trusty.Perk;
import com.trusty.Tools;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

// Unshaken on a broken Melded tool: Melded's lockout (attacks, left clicks and mining speed cancelled by its event
// handlers) asks isDisabled, which asks isBroken; an Unshaken tool isn't disabled. Lifting it here rather than
// un-cancelling those events afterwards leaves cancellations by other mods (claims) alone. Its tier lock still counts.
// Bonuses.breakSpeed then halves the speed. Skipped when Melded isn't installed.
@Pseudo
@Mixin(targets = "jf.crimson.melded.event.ModularToolBrokenEvents", remap = false)
public abstract class MeldedUnshakenMixin {
    @WrapOperation(method = "isDisabled", require = 1,
        at = @At(value = "INVOKE", target = "Ljf/crimson/melded/tool/ModularToolDurability;isBroken(Lnet/minecraft/world/item/ItemStack;)Z"))
    private static boolean trusty$unshaken(ItemStack stack, Operation<Boolean> original) {
        return original.call(stack) && !Tools.has(stack, Perk.UNSHAKEN);
    }
}

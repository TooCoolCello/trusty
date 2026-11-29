package com.trusty.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.trusty.Tools;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

// Melded tools mine and hit through their own ModularToolDurability.damage, never ItemStack.hurtAndBreak: Sturdy there
// too. Skipped when Melded isn't installed.
@Pseudo
@Mixin(targets = "jf.crimson.melded.tool.ModularToolDurability", remap = false)
public abstract class MeldedWearMixin {
    @WrapMethod(method = "damage(Lnet/minecraft/world/item/ItemStack;ILnet/minecraft/world/entity/LivingEntity;)Z", require = 1)
    private static boolean trusty$sturdy(ItemStack stack, int damage, LivingEntity entity, Operation<Boolean> original) {
        return original.call(stack, Tools.sturdy(stack, damage), entity);
    }
}

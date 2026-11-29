package com.trusty.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.trusty.Family;
import com.trusty.Tools;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

// Vanilla wear, where every other hurtAndBreak overload ends up: Sturdy may skip points of wear, and a tool Trusty
// levels stops at its last point (broken) instead of vanishing. Melded tools wear through their own code instead
// (MeldedWearMixin) and stop at the last point by themselves.
@Mixin(ItemStack.class)
public abstract class ItemStackWearMixin {
    private static final String HURT = "hurtAndBreak(ILnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/LivingEntity;Ljava/util/function/Consumer;)V";

    @ModifyVariable(method = HURT, at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private int trusty$sturdy(int damage) {
        return Tools.sturdy((ItemStack) (Object) this, damage);
    }

    @WrapOperation(method = HURT, at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/ItemStack;setDamageValue(I)V"))
    private void trusty$keepWhole(ItemStack stack, int damage, Operation<Void> original) {
        original.call(stack, Tools.keepWhole(stack, damage));
    }

    // The break check compares the unclamped damage with the max: it must not see a break either.
    @ModifyExpressionValue(method = HURT, at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/ItemStack;getMaxDamage()I"))
    private int trusty$neverBreaks(int max) {
        return Family.of((ItemStack) (Object) this) != null ? Integer.MAX_VALUE : max;
    }
}

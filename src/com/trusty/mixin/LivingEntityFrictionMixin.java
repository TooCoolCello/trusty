package com.trusty.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.trusty.ArmorEvents;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

// Sure-footed: the ground's friction as walking feels it, capped at normal ground's 0.6 so ice doesn't slide. Runs on
// both sides (the client moves its own player).
@Mixin(LivingEntity.class)
public abstract class LivingEntityFrictionMixin {
    @ModifyExpressionValue(method = "travel", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/level/block/state/BlockState;getFriction(Lnet/minecraft/world/level/LevelReader;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/entity/Entity;)F"))
    private float trusty$sureFooted(float friction) {
        return ArmorEvents.friction((LivingEntity) (Object) this, friction);
    }
}

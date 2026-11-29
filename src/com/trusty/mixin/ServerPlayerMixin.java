package com.trusty.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.trusty.Tools;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

// Tireless: sprinting costs no hunger. ordinal 3: the sprint branch of checkMovementStatistics (after swimming, under
// water and in water; before crouching and walking).
@Mixin(ServerPlayer.class)
public abstract class ServerPlayerMixin {
    @WrapWithCondition(method = "checkMovementStatistics",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerPlayer;causeFoodExhaustion(F)V", ordinal = 3))
    private boolean trusty$tireless(ServerPlayer player, float exhaustion) {
        return !Tools.tireless(player);
    }
}

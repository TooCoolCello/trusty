package com.trusty.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.trusty.Perk;
import com.trusty.Tools;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

// Tireless (held, or worn on armor): attacking and jumping cost no hunger (sprinting: ServerPlayerMixin, mining: BlockMixin).
// Quickdraw: switching to the tool doesn't reset the attack charge (Player.tick resets it when the held item changes).
@Mixin(Player.class)
public abstract class PlayerMixin {
    @WrapWithCondition(method = {"attack", "jumpFromGround"},
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Player;causeFoodExhaustion(F)V"))
    private boolean trusty$tireless(Player player, float exhaustion) {
        return !Tools.tireless(player);
    }

    @WrapWithCondition(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Player;resetAttackStrengthTicker()V"))
    private boolean trusty$quickdraw(Player player) {
        return !Tools.has(player.getMainHandItem(), Perk.QUICKDRAW);
    }
}

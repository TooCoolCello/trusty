package com.trusty.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.trusty.Tools;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

// Tireless: mining costs no hunger.
@Mixin(Block.class)
public abstract class BlockMixin {
    @WrapWithCondition(method = "playerDestroy",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Player;causeFoodExhaustion(F)V"))
    private boolean trusty$tireless(Player player, float exhaustion) {
        return !Tools.tireless(player);
    }
}

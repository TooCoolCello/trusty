package com.trusty.mixin;

import com.trusty.ElytraFlight;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Thrust: a rocket used while gliding (made on the server, attached to the glider) burns longer. The client boosts the
// player for as long as the server keeps the rocket, so the server's lifetime is the whole story.
@Mixin(FireworkRocketEntity.class)
public abstract class FireworkThrustMixin {
    @Shadow private int lifetime;

    @Inject(method = "<init>(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/entity/LivingEntity;)V", at = @At("TAIL"))
    private void trusty$thrust(Level level, ItemStack stack, LivingEntity attached, CallbackInfo ci) {
        lifetime = ElytraFlight.thrust(attached, lifetime);
    }
}

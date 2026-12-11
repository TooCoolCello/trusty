package com.trusty.mixin;

import com.trusty.ElytraFlight;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// A Trusty elytra in flight (ElytraFlight). Glide: the 0.99 that gliding keeps of the horizontal speed each tick (x and z;
// the only 0.99 in travel), and Slipstream on top in a dive. Updraft: added to the motion before vanilla glides with it.
@Mixin(LivingEntity.class)
public abstract class ElytraFlightMixin {
    @ModifyConstant(method = "travel", constant = @Constant(doubleValue = 0.9900000095367432))
    private double trusty$glide(double keep) {
        return ElytraFlight.drag((LivingEntity) (Object) this, keep);
    }

    @Inject(method = "travel", at = @At("HEAD"))
    private void trusty$heat(CallbackInfo ci) {
        ElytraFlight.push((LivingEntity) (Object) this);
    }
}

package com.trusty.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.trusty.ArmorEvents;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

// Light Step: pressure plates and tripwires (the only callers) ignore a player wearing it.
@Mixin(Entity.class)
public abstract class EntityTriggersMixin {
    @ModifyReturnValue(method = "isIgnoringBlockTriggers", at = @At("RETURN"))
    private boolean trusty$lightStep(boolean ignoring) {
        return ignoring || ArmorEvents.ignoresTriggers((Entity) (Object) this);
    }
}

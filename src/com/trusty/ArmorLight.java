package com.trusty;

import dev.lambdaurora.lambdynlights.api.DynamicLightHandlers;
import net.minecraft.world.entity.EntityType;

/** Headlamp through LambDynamicLights (optional; only loaded when it is installed). Its old handler API still works in
 *  4.x: the handlers are converted into entity light sources on every resource load, and a player's light is the
 *  brightest of these and of what it holds or wears. Other players' helmets light up too (their records are synced).
 *  ponytail: that API is marked for removal; if LambDynamicLights drops it, register an EntityLuminance for players
 *  through its "lambdynlights:initializer" entrypoint (DynamicLightsInitializer) instead. */
final class ArmorLight {
    private ArmorLight() {
    }

    static void register() {
        DynamicLightHandlers.registerDynamicLightHandler(EntityType.PLAYER, player -> Tools.wears(player, Perk.HEADLAMP) ? 12 : 0);
    }
}

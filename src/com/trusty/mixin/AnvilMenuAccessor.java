package com.trusty.mixin;

import net.minecraft.world.inventory.AnvilMenu;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The anvil's name-box text, for the client's anvil panel (engravings and keepsake rerolls read it). */
@Mixin(AnvilMenu.class)
public interface AnvilMenuAccessor {
    @Accessor("itemName")
    String trusty$itemName();
}

package com.trusty.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.trusty.Xp;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

// Liteminer breaks every block of a vein after the first by setting it to air: no break event, so no XP. It wears the
// tool once for each of those blocks (when the block isn't instant); that call stands for one extra block mined, and
// Xp gives it a share of a block's XP. Skipped when Liteminer isn't installed.
@Pseudo
@Mixin(targets = "com.iamkaf.liteminer.event.OnBlockBreak", remap = false)
public abstract class LiteminerVeinMixin {
    @WrapOperation(method = "onBlockBreak", require = 1, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/item/ItemStack;hurtAndBreak(ILnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/entity/EquipmentSlot;)V"))
    private static void trusty$veinXp(ItemStack tool, int damage, LivingEntity entity, EquipmentSlot slot, Operation<Void> original,
                                      @Local(argsOnly = true) BlockState origin) {
        original.call(tool, damage, entity, slot);
        if (entity instanceof ServerPlayer player) Xp.veinBlock(player, tool, origin);
    }
}

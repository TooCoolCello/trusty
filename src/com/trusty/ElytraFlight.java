package com.trusty;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * The elytra in the air, where vanilla flies it (LivingEntity.travel, on the side that moves the entity: the client for
 * its own player). Glide thins the air drag, and Slipstream (Perk.TAILWIND) thins it more in a dive; Updraft lifts
 * you over heat like a thermal. Thrust makes a
 * rocket burn longer (server, where rockets are made). A broken elytra flies only with Unshaken (ElytraItemMixin), at
 * half Glide and Thrust and with no perks.
 */
public final class ElytraFlight {
    /** Updraft: heat up to this far below you (the top block there, nothing in between) lifts you this much a tick, up
     *  to this climb (blocks a tick, 5 a second). */
    private static final int UPDRAFT_REACH = 24;
    private static final double UPDRAFT_LIFT = 0.05, UPDRAFT_CLIMB = 0.25;
    /** Slipstream (Perk.TAILWIND, the id saved items keep): this share less of the air drag while diving, falling
     *  faster than DIVE a tick and looking down. On top of Glide. */
    private static final double SLIPSTREAM = 0.15, DIVE = -0.1;

    private ElytraFlight() {
    }

    /** The Trusty elytra worn, or empty. */
    private static ItemStack elytra(LivingEntity entity) {
        ItemStack chest = entity.getItemBySlot(EquipmentSlot.CHEST);
        return Family.of(chest) == Family.ELYTRA && Tools.get(chest) != null ? chest : ItemStack.EMPTY;
    }

    /** A stat's share at its rank: half on a broken (Unshaken) elytra. */
    private static double share(ItemStack elytra, Stat stat, double perRank) {
        return Tools.rank(Tools.get(elytra), stat) * perRank * (Tools.broken(elytra) ? 0.5 : 1);
    }

    /** For ElytraFlightMixin: vanilla keeps 0.99 of the gliding speed a tick; Glide cuts the 0.01 lost, and Slipstream
     *  cuts what is left in a dive. */
    public static double drag(LivingEntity entity, double vanilla) {
        ItemStack elytra = elytra(entity);
        if (elytra.isEmpty()) return vanilla;
        double lost = (1 - vanilla) * (1 - share(elytra, Stat.GLIDE, Config.GLIDE));
        if (entity.getDeltaMovement().y < DIVE && entity.getXRot() > 0 && Tools.wears(entity, Perk.TAILWIND)) lost *= 1 - SLIPSTREAM;
        return 1 - lost;
    }

    /** For ElytraFlightMixin, before vanilla glides the local player this tick: Updraft. */
    public static void push(LivingEntity entity) {
        if (!(entity instanceof Player p) || !p.isLocalPlayer() || !p.isFallFlying() || !Tools.wears(p, Perk.UPDRAFT)) return;
        Vec3 v = p.getDeltaMovement();
        if (v.y < UPDRAFT_CLIMB && heatBelow(p)) p.setDeltaMovement(v.x, Math.min(UPDRAFT_CLIMB, v.y + UPDRAFT_LIFT), v.z);
    }

    // The first block below that isn't air, within reach: a lit campfire, fire, magma or lava.
    private static boolean heatBelow(Player p) {
        BlockPos.MutableBlockPos pos = p.blockPosition().mutable();
        for (int i = 0; i < UPDRAFT_REACH && pos.getY() > p.level().getMinBuildHeight(); i++) {
            BlockState state = p.level().getBlockState(pos.move(0, -1, 0));
            if (state.isAir()) continue;
            return CampfireBlock.isLitCampfire(state) || state.is(BlockTags.FIRE) || state.is(Blocks.MAGMA_BLOCK) || state.getFluidState().is(FluidTags.LAVA);
        }
        return false;
    }

    /** For FireworkThrustMixin: a rocket boosting someone on a Trusty elytra burns longer by Thrust. */
    public static int thrust(LivingEntity attached, int lifetime) {
        ItemStack elytra = attached == null ? ItemStack.EMPTY : elytra(attached);
        return elytra.isEmpty() ? lifetime : (int) Math.round(lifetime * (1 + share(elytra, Stat.THRUST, Config.THRUST)));
    }
}

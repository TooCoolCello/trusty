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
import net.neoforged.fml.ModList;

/**
 * The elytra in the air, where vanilla flies it (LivingEntity.travel, on the side that moves the entity: the client for
 * its own player). Glide thins the air drag; Tailwind lets the wind behind you push (the pack's wind,
 * forevercraft_fixes' ClientWind, when that mod is there); Updraft lifts you over heat like a thermal. Thrust makes a
 * rocket burn longer (server, where rockets are made). A broken elytra flies only with Unshaken (ElytraItemMixin), at
 * half Glide and Thrust and with no perks.
 */
public final class ElytraFlight {
    /** Updraft: heat up to this far below you (the top block there, nothing in between) lifts you this much a tick, up
     *  to this climb (blocks a tick, 5 a second). */
    private static final int UPDRAFT_REACH = 24;
    private static final double UPDRAFT_LIFT = 0.05, UPDRAFT_CLIMB = 0.25;
    /** Tailwind: this share of the wind behind you is added each tick; against vanilla's 1% drag a tick that settles at
     *  about the wind's own speed on top of yours. A headwind does nothing (vanilla gliding knows no wind). */
    private static final double TAILWIND = 0.01;
    private static final boolean WIND = ModList.get().isLoaded("forevercraft_fixes");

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

    /** For ElytraFlightMixin: vanilla keeps 0.99 of the gliding speed a tick; Glide cuts the 0.01 lost. */
    public static double drag(LivingEntity entity, double vanilla) {
        ItemStack elytra = elytra(entity);
        return elytra.isEmpty() ? vanilla : 1 - (1 - vanilla) * (1 - share(elytra, Stat.GLIDE, Config.GLIDE));
    }

    /** For ElytraFlightMixin, before vanilla glides the local player this tick: Tailwind and Updraft. */
    public static void push(LivingEntity entity) {
        if (!(entity instanceof Player p) || !p.isLocalPlayer() || !p.isFallFlying()) return;
        boolean tail = WIND && Tools.wears(p, Perk.TAILWIND), up = Tools.wears(p, Perk.UPDRAFT);
        if (!tail && !up) return;
        Vec3 v = p.getDeltaMovement();
        double x = v.x, y = v.y, z = v.z;
        if (tail) {
            double[] wind = ElytraWind.perTick();
            double speed = Math.sqrt(x * x + z * z);
            Vec3 heading = speed > 0.05 ? new Vec3(x / speed, 0, z / speed) : p.getLookAngle().multiply(1, 0, 1).normalize();
            double behind = wind == null ? 0 : wind[0] * heading.x + wind[1] * heading.z;
            if (behind > 0) {
                x += heading.x * behind * TAILWIND;
                z += heading.z * behind * TAILWIND;
            }
        }
        if (up && y < UPDRAFT_CLIMB && heatBelow(p)) y = Math.min(UPDRAFT_CLIMB, y + UPDRAFT_LIFT);
        p.setDeltaMovement(x, y, z);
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

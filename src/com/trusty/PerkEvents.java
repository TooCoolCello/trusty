package com.trusty;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.StemBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.ItemAbilities;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.living.LivingExperienceDropEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.BlockDropsEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** The server side of the perks: Prospector, Cleave, Wide Furrow, Sower, Riposte, Vigor, Disengage, and the keepsakes
 *  Bound, Everlasting and Veteran. (Mining-speed perks and Fertile Touch run on both sides: Bonuses.) */
final class PerkEvents {
    static final TagKey<Block> PROSPECTOR_STONE = TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath(Trusty.MOD_ID, "prospector_stone"));
    private static final String BOUND_KEY = "trusty_bound";
    /** Player.PERSISTED_NBT_TAG: the part of a player's data that outlives death. */
    private static final String PERSISTED = "PlayerPersisted";
    private static final int PROSPECT_RADIUS = 4, PROSPECT_MAX = 8;

    /** Server thread only, like everything here. */
    private static boolean cleaving, furrowing;
    private static final Map<ServerPlayer, Long> RIPOSTE = new WeakHashMap<>();
    /** Everlasting items in the world, with where each last lay on the ground (null until it has). */
    private static final Map<ItemEntity, Vec3> EVERLASTING = new WeakHashMap<>();
    private record Sow(ServerLevel level, BlockPos farmland, ServerPlayer player) {
    }
    private static final List<Sow> SOWING = new ArrayList<>();

    private PerkEvents() {
    }

    static void register() {
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, BlockEvent.BreakEvent.class, PerkEvents::prospect);
        NeoForge.EVENT_BUS.addListener(LivingDamageEvent.Post.class, PerkEvents::afterHit);
        NeoForge.EVENT_BUS.addListener(LivingIncomingDamageEvent.class, PerkEvents::riposte);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, LivingDeathEvent.class, PerkEvents::afterKill);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, BlockEvent.BlockToolModificationEvent.class, PerkEvents::tilled);
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, e -> {
            if (SOWING.isEmpty()) return;
            List<Sow> due = List.copyOf(SOWING); // planting can fire events that till (and queue) more
            SOWING.clear();
            due.forEach(PerkEvents::sow);
        });
        // HIGHEST: before corpse and grave mods collect the drops (ragdoll_corpse: HIGH and LOWEST).
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, LivingDropsEvent.class, PerkEvents::keepBound);
        NeoForge.EVENT_BUS.addListener(PlayerEvent.Clone.class, PerkEvents::returnBound);
        NeoForge.EVENT_BUS.addListener(EntityJoinLevelEvent.class, e -> {
            if (!e.getLevel().isClientSide() && e.getEntity() instanceof ItemEntity item && Tools.has(item.getItem(), Perk.EVERLASTING)) {
                item.setUnlimitedLifetime();
                item.setInvulnerable(true); // fire, lava, cactus, explosions
                EVERLASTING.putIfAbsent(item, null);
                LostTools.at(item);
            }
        });
        NeoForge.EVENT_BUS.addListener(EntityTickEvent.Pre.class, e -> {
            if (e.getEntity() instanceof ItemEntity item && EVERLASTING.containsKey(item)) everlasting(item);
        });
        NeoForge.EVENT_BUS.addListener(BlockDropsEvent.class, e -> {
            if (e.getBreaker() instanceof ServerPlayer p && Tools.has(e.getTool(), Perk.VETERAN))
                e.setDroppedExperience(Rules.share(e.getDroppedExperience() * (1 + Config.VETERAN_BONUS), p.getRandom().nextDouble()));
        });
        NeoForge.EVENT_BUS.addListener(LivingExperienceDropEvent.class, e -> {
            if (e.getAttackingPlayer() instanceof ServerPlayer p && Tools.has(p.getMainHandItem(), Perk.VETERAN))
                e.setDroppedExperience(Rules.share(e.getDroppedExperience() * (1 + Config.VETERAN_BONUS), p.getRandom().nextDouble()));
        });
    }

    private static ServerPlayer meleeAttacker(net.minecraft.world.damagesource.DamageSource source) {
        return source.getEntity() instanceof ServerPlayer p && source.getDirectEntity() == p ? p : null;
    }

    // Prospector: ores are buried, so particles on them would never be seen; instead sparks fly out of the broken
    // stone toward every ore within 4 blocks. Sent to the miner only.
    private static void prospect(BlockEvent.BreakEvent e) {
        if (!(e.getPlayer() instanceof ServerPlayer p) || !(e.getLevel() instanceof ServerLevel level) || !e.getState().is(PROSPECTOR_STONE)
            || !Tools.has(p.getMainHandItem(), Perk.PROSPECTOR) || Tools.broken(p.getMainHandItem())) return;
        BlockPos at = e.getPos();
        Vec3 from = Vec3.atCenterOf(at);
        int found = 0;
        for (BlockPos q : BlockPos.betweenClosed(at.offset(-PROSPECT_RADIUS, -PROSPECT_RADIUS, -PROSPECT_RADIUS), at.offset(PROSPECT_RADIUS, PROSPECT_RADIUS, PROSPECT_RADIUS))) {
            if (!level.getBlockState(q).is(Tags.Blocks.ORES)) continue;
            Vec3 way = Vec3.atCenterOf(q).subtract(from).normalize();
            // count 0: the offsets are the particle's velocity, scaled by the speed
            for (int i = 0; i < 3; i++) level.sendParticles(p, ParticleTypes.END_ROD, true, from.x, from.y, from.z, 0, way.x, way.y, way.z, 0.12 + 0.05 * i);
            if (++found >= PROSPECT_MAX) break;
        }
    }

    private static void afterHit(LivingDamageEvent.Post e) {
        LivingEntity target = e.getEntity();
        // Riposte: a melee hit taken readies the next hit of a Riposte blade.
        if (target instanceof ServerPlayer p && e.getSource().getDirectEntity() instanceof LivingEntity attacker && attacker != p
            && Tools.has(p.getMainHandItem(), Perk.RIPOSTE))
            RIPOSTE.put(p, p.level().getGameTime() + 60);
        // Cleave: a quarter of the hit to the nearest other hostile mob next to the target, dealt as the player's attack
        // so claims and PvP rules have their say. Never chains.
        ServerPlayer p = meleeAttacker(e.getSource());
        if (p == null || cleaving || !Tools.has(p.getMainHandItem(), Perk.CLEAVE) || Tools.broken(p.getMainHandItem())) return;
        LivingEntity other = target.level().getEntitiesOfClass(LivingEntity.class, target.getBoundingBox().inflate(1.5),
                o -> o != target && o != p && o instanceof Enemy && o.isAlive() && !o.isAlliedTo(p))
            .stream().min(Comparator.comparingDouble(o -> o.distanceToSqr(target))).orElse(null);
        if (other == null) return;
        cleaving = true;
        try {
            other.hurt(p.damageSources().playerAttack(p), e.getNewDamage() * 0.25F);
        } finally {
            cleaving = false;
        }
    }

    private static void riposte(LivingIncomingDamageEvent e) {
        ServerPlayer p = meleeAttacker(e.getSource());
        if (p == null || cleaving || !Tools.has(p.getMainHandItem(), Perk.RIPOSTE)) return;
        Long until = RIPOSTE.remove(p);
        if (until != null && until >= p.level().getGameTime()) e.setAmount(e.getAmount() * 1.25F);
    }

    private static void afterKill(LivingDeathEvent e) {
        ServerPlayer p = meleeAttacker(e.getSource());
        if (p == null) return;
        ItemStack tool = p.getMainHandItem();
        if (Tools.has(tool, Perk.VIGOR) && e.getEntity() instanceof Enemy) { // 1 food point: half a drumstick
            FoodData food = p.getFoodData();
            food.setFoodLevel(Math.min(20, food.getFoodLevel() + 1));
        }
        if (Tools.has(tool, Perk.DISENGAGE)) p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 60, 0, false, false, true));
    }

    // Wide Furrow tills the 8 blocks around (each a point of wear, each through the same tool-action event so other mods
    // and claims see it); Sower plants them from the offhand. The clicked block isn't farmland yet while this event runs,
    // so its seed goes in after the tick.
    private static void tilled(BlockEvent.BlockToolModificationEvent e) {
        if (e.isSimulated() || furrowing || e.getItemAbility() != ItemAbilities.HOE_TILL || e.getFinalState() == null
            || !(e.getPlayer() instanceof ServerPlayer p) || !(e.getContext().getLevel() instanceof ServerLevel level)) return;
        ItemStack tool = e.getHeldItemStack();
        boolean sower = Tools.has(tool, Perk.SOWER);
        if (sower) SOWING.add(new Sow(level, e.getPos().immutable(), p));
        if (!Tools.has(tool, Perk.WIDE_FURROW)) return;
        furrowing = true;
        try {
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
                if ((dx == 0 && dz == 0) || Tools.broken(tool)) continue;
                BlockPos at = e.getPos().offset(dx, 0, dz);
                if (!level.getBlockState(at.above()).isAir()) continue;
                UseOnContext context = new UseOnContext(p, e.getContext().getHand(), new BlockHitResult(Vec3.atCenterOf(at).add(0, 0.5, 0), Direction.UP, at, false));
                BlockState tilled = level.getBlockState(at).getToolModifiedState(context, ItemAbilities.HOE_TILL, false);
                if (tilled == null) continue;
                level.setBlock(at, tilled, Block.UPDATE_ALL_IMMEDIATE);
                level.gameEvent(GameEvent.BLOCK_CHANGE, at, GameEvent.Context.of(p, tilled));
                tool.hurtAndBreak(1, p, LivingEntity.getSlotForHand(e.getContext().getHand()));
                if (sower) SOWING.add(new Sow(level, at, p));
            }
        } finally {
            furrowing = false;
        }
    }

    // Only crops (seeds, carrots, potatoes, melon stems...): a torch or sapling in the offhand stays there. Placed like a
    // player places a block (EntityPlaceEvent after the set, undone if cancelled), so claim mods can refuse it.
    private static void sow(Sow s) {
        ItemStack seeds = s.player().getOffhandItem();
        if (s.player().isRemoved() || !(seeds.getItem() instanceof BlockItem item)) return;
        Block block = item.getBlock();
        BlockState plant = block.defaultBlockState();
        if (!(block instanceof CropBlock || block instanceof StemBlock || plant.is(BlockTags.CROPS))) return;
        BlockPos above = s.farmland().above();
        if (!s.level().getBlockState(above).isAir() || !plant.canSurvive(s.level(), above)) return;
        BlockSnapshot before = BlockSnapshot.create(s.level().dimension(), s.level(), above);
        s.level().setBlock(above, plant, Block.UPDATE_ALL);
        if (EventHooks.onBlockPlace(s.player(), before, Direction.UP)) {
            before.restore(Block.UPDATE_ALL);
            return;
        }
        s.level().gameEvent(GameEvent.BLOCK_PLACE, above, GameEvent.Context.of(s.player(), plant));
        s.level().playSound(null, above, SoundEvents.CROP_PLANTED, SoundSource.BLOCKS, 1.0F, 1.0F);
        if (!s.player().hasInfiniteMaterials()) seeds.shrink(1);
    }

    // Bound: kept out of the death drops in the part of the player's data that survives death, given back on respawn
    // (also after logging out while dead).
    private static void keepBound(LivingDropsEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        ListTag kept = new ListTag();
        e.getDrops().removeIf(drop -> {
            if (!Tools.has(drop.getItem(), Perk.BOUND)) return false;
            kept.add(drop.getItem().save(p.registryAccess()));
            return true;
        });
        if (kept.isEmpty()) return;
        CompoundTag persisted = p.getPersistentData().getCompound(PERSISTED);
        ListTag all = persisted.getList(BOUND_KEY, Tag.TAG_COMPOUND);
        all.addAll(kept);
        persisted.put(BOUND_KEY, all);
        p.getPersistentData().put(PERSISTED, persisted);
    }

    private static void returnBound(PlayerEvent.Clone e) {
        if (!e.isWasDeath()) return;
        CompoundTag persisted = e.getOriginal().getPersistentData().getCompound(PERSISTED);
        if (!persisted.contains(BOUND_KEY)) return;
        for (Tag t : persisted.getList(BOUND_KEY, Tag.TAG_COMPOUND))
            ItemStack.parse(e.getEntity().registryAccess(), t).ifPresent(stack -> e.getEntity().getInventory().placeItemBackInInventory(stack));
        persisted.remove(BOUND_KEY);
        e.getEntity().getPersistentData().getCompound(PERSISTED).remove(BOUND_KEY); // if the persisted part was copied already
    }

    // Everlasting: invulnerable and never despawning from the join hook; here, falling out of the world brings it back
    // to where it last lay on the ground, or the dimension's spawn.
    private static void everlasting(ItemEntity item) {
        if (item.onGround()) {
            EVERLASTING.put(item, item.position());
            // Once a second, not on every move: a tool riding a ship or contraption is on the ground while it moves.
            if (item.tickCount % 20 == 0) LostTools.at(item);
            return;
        }
        if (!(item.level() instanceof ServerLevel level) || item.getY() >= level.getMinBuildHeight() - 16) return;
        Vec3 back = EVERLASTING.get(item);
        if (back == null) {
            BlockPos spawn = level.dimension() == Level.END ? ServerLevel.END_SPAWN_POINT : level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, level.getSharedSpawnPos());
            back = Vec3.atBottomCenterOf(spawn);
        }
        item.teleportTo(back.x, back.y + 0.5, back.z);
        item.setDeltaMovement(Vec3.ZERO);
    }
}

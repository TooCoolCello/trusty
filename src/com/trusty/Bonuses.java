package com.trusty;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BonemealableBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.ItemAttributeModifierEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/**
 * What a tool's or armor piece's ranks and perks do while it's used or worn, on both sides: the client works out mining speed itself (it decides
 * when a block is done; the server only checks), so everything here must come out the same on both. The bonuses go on
 * top of the tool's own stats through events; Melded rewrites a tool's attribute_modifiers every tick, so nothing is
 * written into the stack. Broken tools (Tools.broken) stop working here, unless they are Unshaken.
 */
final class Bonuses {
    static final TagKey<Block> LEAF_CUTTER = TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath(Trusty.MOD_ID, "leaf_cutter"));
    /** Momentum per player, one map per side: in single player the client and the server player share this JVM. */
    private static final Map<Player, Streak> CLIENT_STREAKS = new WeakHashMap<>(), SERVER_STREAKS = new WeakHashMap<>();
    private static final int STREAK_TICKS = 40, STREAK_MAX = 10;

    private Bonuses() {
    }

    static void register() {
        NeoForge.EVENT_BUS.addListener(ItemAttributeModifierEvent.class, Bonuses::attributes);
        // LOWEST: after Melded's own mining-speed listeners (broken lockout, its traits), so ours multiply their result.
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, PlayerEvent.BreakSpeed.class, Bonuses::breakSpeed);
        NeoForge.EVENT_BUS.addListener(AttackEntityEvent.class, e -> {
            ItemStack tool = e.getEntity().getMainHandItem();
            if (Family.tool(tool) != null && Tools.broken(tool) && !Tools.has(tool, Perk.UNSHAKEN)) e.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener(PlayerInteractEvent.RightClickBlock.class, Bonuses::rightClick);
    }

    private static void attributes(ItemAttributeModifierEvent e) {
        ItemStack tool = e.getItemStack();
        ToolRecord r = tool.get(Trusty.RECORD.get());
        Family family = Family.of(tool);
        if (family != null && family.armor()) {
            armor(e, tool, r, family);
            return;
        }
        if (r == null || family == null) return;
        if (Tools.broken(tool)) {
            if (r.has(Perk.UNSHAKEN.id())) add(e, Attributes.ATTACK_DAMAGE, "unshaken", -0.5, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
            return;
        }
        for (Stat s : Stat.of(family)) {
            int rank = Tools.rank(r, s);
            if (rank <= 0) continue;
            switch (s) {
                case SPEED -> add(e, Attributes.BLOCK_BREAK_SPEED, "speed", rank * Config.SPEED, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
                case REACH -> {
                    add(e, Attributes.BLOCK_INTERACTION_RANGE, "block_reach", rank * Config.REACH, AttributeModifier.Operation.ADD_VALUE);
                    add(e, Attributes.ENTITY_INTERACTION_RANGE, "entity_reach", rank * Config.REACH, AttributeModifier.Operation.ADD_VALUE);
                }
                case POWER -> add(e, Attributes.ATTACK_DAMAGE, "power", rank * Config.POWER, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
                case SWIFTNESS -> add(e, Attributes.ATTACK_SPEED, "swiftness", rank * Config.SWIFTNESS, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
                default -> { } // Sturdy: in the wear path (Tools.sturdy)
            }
        }
    }

    /**
     * An armor piece: broken, it gives nothing (every modifier off: armor, toughness, knockback resistance), or with
     * Unshaken half its armor and toughness; else its stat ranks and the perks that are attributes. Every armor piece
     * stops at broken whether it has a record or not, so this runs without one too. Ids carry the slot: a stat on two
     * pieces must not share one modifier.
     */
    private static void armor(ItemAttributeModifierEvent e, ItemStack piece, ToolRecord r, Family family) {
        EquipmentSlotGroup slot = EquipmentSlotGroup.bySlot(family.slot);
        String in = "_" + family.slot.getName();
        if (Tools.broken(piece)) {
            List<ItemAttributeModifiers.Entry> before = List.copyOf(e.getModifiers());
            e.clearModifiers();
            if (r == null || !r.has(Perk.UNSHAKEN.id())) return;
            for (ItemAttributeModifiers.Entry m : before)
                if (m.attribute().value() == Attributes.ARMOR.value() || m.attribute().value() == Attributes.ARMOR_TOUGHNESS.value())
                    e.addModifier(m.attribute(), new AttributeModifier(m.modifier().id(), m.modifier().amount() * 0.5, m.modifier().operation()), m.slot());
            return;
        }
        if (r == null) return;
        for (Stat s : Stat.of(family)) {
            int rank = Tools.rank(r, s);
            if (rank <= 0) continue;
            switch (s) {
                case PLATING -> add(e, Attributes.ARMOR, "plating" + in, rank * Config.PLATING, AttributeModifier.Operation.ADD_VALUE, slot);
                case BREATH -> add(e, Attributes.OXYGEN_BONUS, "breath" + in, rank * Config.BREATH, AttributeModifier.Operation.ADD_VALUE, slot);
                case TOUGHNESS -> add(e, Attributes.ARMOR_TOUGHNESS, "toughness" + in, rank * Config.TOUGHNESS, AttributeModifier.Operation.ADD_VALUE, slot);
                case STEADINESS -> add(e, Attributes.KNOCKBACK_RESISTANCE, "steadiness" + in, rank * Config.STEADINESS, AttributeModifier.Operation.ADD_VALUE, slot);
                case SPRING -> add(e, Attributes.SAFE_FALL_DISTANCE, "spring" + in, rank * Config.SPRING, AttributeModifier.Operation.ADD_VALUE, slot);
                case STRIDE -> add(e, Attributes.MOVEMENT_SPEED, "stride" + in, rank * Config.STRIDE, AttributeModifier.Operation.ADD_MULTIPLIED_BASE, slot);
                default -> { } // Sturdy: in the wear path (Tools.sturdy); Glide and Thrust: ElytraFlight
            }
        }
        // Perks that are plain attributes (no potion effects on armor: the user's rule, see DESIGN.txt Armor).
        if (r.has(Perk.EMBER_LINING.id())) add(e, Attributes.BURNING_TIME, "ember_lining" + in, -0.5, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL, slot);
        if (r.has(Perk.SURE_FOOTED.id())) add(e, Attributes.MOVEMENT_EFFICIENCY, "sure_footed" + in, 1.0, AttributeModifier.Operation.ADD_VALUE, slot);
        if (r.has(Perk.CLIMBER.id())) add(e, Attributes.STEP_HEIGHT, "climber" + in, 0.4, AttributeModifier.Operation.ADD_VALUE, slot);
        if (r.has(Perk.SOFT_LANDING.id())) add(e, Attributes.SAFE_FALL_DISTANCE, "soft_landing" + in, 7.0, AttributeModifier.Operation.ADD_VALUE, slot);
    }

    private static void add(ItemAttributeModifierEvent e, Holder<Attribute> attribute, String id, double amount, AttributeModifier.Operation op) {
        add(e, attribute, id, amount, op, EquipmentSlotGroup.MAINHAND);
    }

    private static void add(ItemAttributeModifierEvent e, Holder<Attribute> attribute, String id, double amount, AttributeModifier.Operation op, EquipmentSlotGroup slot) {
        e.addModifier(attribute, new AttributeModifier(ResourceLocation.fromNamespaceAndPath(Trusty.MOD_ID, id), amount, op), slot);
    }

    private static void breakSpeed(PlayerEvent.BreakSpeed e) {
        Player player = e.getEntity();
        ItemStack tool = player.getMainHandItem();
        if (Family.tool(tool) == null) return;
        if (Tools.broken(tool)) {
            // Unshaken: Melded's own lockout is lifted in MeldedUnshakenMixin, so both kinds of tool arrive here at their
            // normal speed.
            e.setNewSpeed(Tools.has(tool, Perk.UNSHAKEN) ? e.getNewSpeed() * 0.5F : 0.0F);
            return;
        }
        ToolRecord r = Tools.get(tool);
        if (r == null) return;
        BlockState state = e.getState();
        float speed = e.getNewSpeed();
        if (r.has(Perk.STEADY_FOOTING.id()) && !player.onGround()) speed *= 5.0F; // undoes vanilla's off-ground penalty
        if (r.has(Perk.MOMENTUM.id())) speed *= 1.0F + 0.02F * streak(player, e.getPosition(), state);
        if (r.has(Perk.CARPENTER.id()) && wooden(state) && !state.is(BlockTags.LOGS)) speed *= 1.25F;
        if (r.has(Perk.LEAF_CUTTER.id()) && state.is(LEAF_CUTTER)) speed = Math.max(speed, 100.0F); // well past instant
        e.setNewSpeed(speed);
    }

    // Carpenter's "wooden": an axe block that sounds like wood. No tag lists every mod's wooden furniture; the sound
    // type does (pumpkins and melons count too, harmlessly).
    private static boolean wooden(BlockState state) {
        SoundType sound = state.getSoundType();
        return state.is(BlockTags.MINEABLE_WITH_AXE) && (sound == SoundType.WOOD || sound == SoundType.NETHER_WOOD
            || sound == SoundType.CHERRY_WOOD || sound == SoundType.BAMBOO_WOOD);
    }

    private static final class Streak {
        BlockPos pos;
        BlockState state;
        long brokeAt = Long.MIN_VALUE / 2;
        int count;
    }

    /**
     * Momentum: blocks mined in a row. Counted when mining moves on to a new block and the last one is gone, which both
     * sides can see without a packet; a gap of more than 2 s starts over. Mining-speed checks come many times a tick, so
     * a repeat for the same block changes nothing.
     */
    static int streak(Player player, Optional<BlockPos> at, BlockState state) {
        Map<Player, Streak> streaks = player.level().isClientSide() ? CLIENT_STREAKS : SERVER_STREAKS;
        Streak s = streaks.computeIfAbsent(player, k -> new Streak());
        long now = player.level().getGameTime();
        if (at.isPresent() && !at.get().equals(s.pos)) {
            // A different block there now (air, water): broken. Same block in a new state (lit redstone ore) isn't.
            if (s.pos != null && !player.level().getBlockState(s.pos).is(s.state.getBlock())) {
                s.count = now - s.brokeAt <= STREAK_TICKS ? Math.min(STREAK_MAX, s.count + 1) : 1;
                s.brokeAt = now;
            }
            s.pos = at.get().immutable();
            s.state = state;
        }
        return now - s.brokeAt <= STREAK_TICKS ? s.count : 0;
    }

    private static void rightClick(PlayerInteractEvent.RightClickBlock e) {
        ItemStack tool = e.getItemStack();
        if (Family.tool(tool) == null) return;
        if (Tools.broken(tool)) {
            e.setUseItem(TriState.FALSE); // no tilling or stripping, but chests and doors still open
            return;
        }
        if (Tools.has(tool, Perk.FERTILE_TOUCH)) fertileTouch(e, tool);
    }

    // A growing crop grows a stage; saplings and other crops get one bone meal effect. Grown crops are left alone
    // (Right Click Harvest's job), and nothing a hoe tills is a crop, so tilling still works.
    private static void fertileTouch(PlayerInteractEvent.RightClickBlock e, ItemStack tool) {
        Player player = e.getEntity();
        Level level = e.getLevel();
        BlockPos pos = e.getPos();
        BlockState state = level.getBlockState(pos);
        if (player.getCooldowns().isOnCooldown(tool.getItem())) return;
        boolean grows = state.getBlock() instanceof CropBlock crop ? !crop.isMaxAge(state)
            : (state.is(BlockTags.SAPLINGS) || state.is(BlockTags.CROPS)) && state.getBlock() instanceof BonemealableBlock b && b.isValidBonemealTarget(level, pos, state);
        if (!grows) return;
        if (level instanceof ServerLevel server) {
            if (state.getBlock() instanceof CropBlock crop) level.setBlock(pos, crop.getStateForAge(crop.getAge(state) + 1), Block.UPDATE_CLIENTS);
            else if (state.getBlock() instanceof BonemealableBlock b && b.isBonemealSuccess(server, server.random, pos, state)) b.performBonemeal(server, server.random, pos, state);
            level.levelEvent(LevelEvent.PARTICLES_AND_SOUND_PLANT_GROWTH, pos, 15);
            tool.hurtAndBreak(2, player, LivingEntity.getSlotForHand(e.getHand()));
            player.getCooldowns().addCooldown(tool.getItem(), 20);
        }
        e.setCanceled(true);
        e.setCancellationResult(InteractionResult.sidedSuccess(level.isClientSide()));
    }
}

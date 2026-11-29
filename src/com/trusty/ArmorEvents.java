package com.trusty;

import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.VanillaGameEvent;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingKnockBackEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/**
 * Armor's server side: XP from the damage it absorbs and from weathering hard places, boss deeds for what you wear,
 * and the armor perks that are events (Hard Hat, Danger Sense, Guard, Bracing, Ember Lining's floors, Quiet Stride,
 * Trailblazer, Soft Landing's quiet landing, Light Step's farmland). Perks that are attributes: Bonuses.armor; Sure-footed
 * on ice and Light Step on plates: mixins; Headlamp and the HUD marks: ArmorClient. Server thread only.
 * The elytra (worn in the chest slot) absorbs nothing and doesn't weather: it learns from the blocks it flies, and its
 * Crash Pad is here; its flight perks and stats: ElytraFlight.
 */
public final class ArmorEvents {
    static final TagKey<Block> TRAIL = TagKey.create(Registries.BLOCK, id("trail"));
    private static final int WEATHER_TICKS = 400, GUARD_TICKS = 400, DANGER_COOLDOWN = 200;
    private static final AttributeModifier TRAILBLAZER = new AttributeModifier(id("trailblazer"), 0.2, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
    private static final Map<ServerPlayer, Long> LAST_HURT = new WeakHashMap<>();
    private static final Map<ServerPlayer, Vec3> WEATHERED_AT = new WeakHashMap<>();
    private static final Map<Mob, Long> WARNED = new WeakHashMap<>();
    /** Hits each attacker has landed on players: one mob (or friend) hitting someone who just stands there is a farm, not
     *  a fight, so only an attacker's first 10 hits teach armor anything. */
    private static final Map<Entity, Integer> HITS_BY = new WeakHashMap<>();
    private static final int TEACHING_HITS = 10;
    /** Elytra flight: where the player was last tick, and the blocks flown not yet turned into XP. A move over 5 blocks
     *  in a tick (100 blocks/s: a teleport or a portal) isn't flying. */
    private static final Map<ServerPlayer, Vec3> FLEW_FROM = new WeakHashMap<>();
    private static final Map<ServerPlayer, Double> FLOWN = new WeakHashMap<>();
    private static final double MAX_FLIGHT_STEP = 5.0;

    /** Danger Sense: a mob out of view started hunting you, from here. */
    record Danger(double x, double z) implements CustomPacketPayload {
        static final Type<Danger> TYPE = new Type<>(id("danger"));
        static final StreamCodec<ByteBuf, Danger> CODEC = StreamCodec.composite(ByteBufCodecs.DOUBLE, Danger::x, ByteBufCodecs.DOUBLE, Danger::z, Danger::new);

        @Override
        public Type<Danger> type() {
            return TYPE;
        }
    }

    private ArmorEvents() {
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(Trusty.MOD_ID, path);
    }

    static void register() {
        NeoForge.EVENT_BUS.addListener(LivingDamageEvent.Post.class, ArmorEvents::afterHit);
        NeoForge.EVENT_BUS.addListener(LivingIncomingDamageEvent.class, ArmorEvents::incoming);
        NeoForge.EVENT_BUS.addListener(LivingKnockBackEvent.class, e -> {
            if (e.getEntity() instanceof ServerPlayer p && p.isShiftKeyDown() && Tools.wears(p, Perk.BRACING)) e.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, LivingDeathEvent.class, ArmorEvents::bossDeeds);
        NeoForge.EVENT_BUS.addListener(PlayerTickEvent.Post.class, e -> {
            if (e.getEntity() instanceof ServerPlayer p) tick(p);
        });
        NeoForge.EVENT_BUS.addListener(LivingChangeTargetEvent.class, ArmorEvents::dangerSense);
        NeoForge.EVENT_BUS.addListener(LivingEvent.LivingVisibilityEvent.class, e -> {
            if (e.getEntity() instanceof Player p && Tools.wears(p, Perk.QUIET_STRIDE)) e.modifyVisibility(0.7);
        });
        NeoForge.EVENT_BUS.addListener(VanillaGameEvent.class, ArmorEvents::quiet);
        NeoForge.EVENT_BUS.addListener(BlockEvent.FarmlandTrampleEvent.class, e -> {
            if (e.getEntity() instanceof Player p && Tools.wears(p, Perk.LIGHT_STEP)) e.setCanceled(true);
        });
    }

    static void payloads(RegisterPayloadHandlersEvent e) {
        e.registrar("1").playToClient(Danger.TYPE, Danger.CODEC, (danger, context) -> ArmorClient.danger(danger));
    }

    /** The Trusty armor pieces a player wears (each in its own slot), and the elytra if asked. */
    static List<ItemStack> worn(Player p, boolean elytra) {
        List<ItemStack> out = new ArrayList<>(4);
        for (Family f : Family.values()) {
            if (!f.armor() || f == Family.ELYTRA && !elytra) continue;
            ItemStack piece = p.getItemBySlot(f.slot);
            if (Family.of(piece) == f) out.add(piece);
        }
        return out;
    }

    /** Where a hit or weathering happened, for the armor's title: nether, end (the Deep Void too), water, deep (the
     *  Overworld below y 0) or plain. */
    static String place(ServerPlayer p) {
        if (p.level().dimension() == Level.NETHER) return "nether";
        if (p.level().dimension() == Level.END) return "end";
        if (p.isEyeInFluid(FluidTags.WATER)) return "water";
        if (p.level().dimension() == Level.OVERWORLD && p.getY() < 0) return "deep";
        return "plain";
    }

    // XP: the damage the armor absorbed, split evenly between the pieces worn. A hit needs an attacker that isn't you
    // and isn't a spawner mob (cactus, magma, suffocation and spawner farms teach nothing), and only an attacker's first
    // 10 hits teach (the history still counts the rest). Any real hit starts Guard's 20 s over.
    private static void afterHit(LivingDamageEvent.Post e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        if (e.getNewDamage() > 0) LAST_HURT.put(p, p.level().getGameTime());
        Entity attacker = e.getSource().getEntity();
        if (attacker == null || attacker == p) return;
        if (attacker instanceof Mob mob && (mob.getSpawnType() == MobSpawnType.SPAWNER || mob.getSpawnType() == MobSpawnType.TRIAL_SPAWNER)) return;
        List<ItemStack> pieces = worn(p, false);
        if (pieces.isEmpty()) return;
        float absorbed = e.getReduction(DamageContainer.Reduction.ARMOR) / pieces.size();
        boolean teaches = HITS_BY.merge(attacker, 1, Integer::sum) <= TEACHING_HITS;
        String place = place(p);
        for (ItemStack piece : pieces)
            Xp.gain(p, piece, teaches ? absorbed * Config.XP_PER_ABSORBED : 0, 0, 0,
                Map.of("hits", 1, place, 1, "absorbed", Rules.share(absorbed, p.getRandom().nextDouble())));
    }

    private static void tick(ServerPlayer p) {
        // Weathering: every 20 s in a hard place, if you moved at least 4 blocks since the last check (not AFK).
        if (p.tickCount % WEATHER_TICKS == 0) {
            Vec3 before = WEATHERED_AT.put(p, p.position());
            String place = place(p);
            if (!place.equals("plain") && before != null && before.distanceToSqr(p.position()) >= 16)
                for (ItemStack piece : worn(p, false)) Xp.gain(p, piece, Config.XP_WEATHERING, 0, 0, Map.of(place, 1));
        }
        flight(p);
        // Trailblazer: on a trail block; kept through jumps (decided only while on the ground).
        AttributeInstance speed = p.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed == null) return;
        boolean had = speed.hasModifier(TRAILBLAZER.id());
        boolean on = Tools.wears(p, Perk.TRAILBLAZER) && (p.onGround() ? p.getBlockStateOn().is(TRAIL) : had);
        if (on && !had) speed.addTransientModifier(TRAILBLAZER);
        else if (!on && had) speed.removeModifier(TRAILBLAZER.id());
    }

    // Elytra XP: the blocks flown while gliding (rockets too), turned into XP once a second. Where it flew counts for its
    // title: the Overworld is "sky" (the Skyfarer).
    private static void flight(ServerPlayer p) {
        ItemStack elytra = p.getItemBySlot(Family.ELYTRA.slot);
        if (!p.isFallFlying() || Family.of(elytra) != Family.ELYTRA) {
            FLEW_FROM.remove(p);
            return;
        }
        Vec3 before = FLEW_FROM.put(p, p.position());
        double step = before == null ? 0 : before.distanceTo(p.position());
        if (step < MAX_FLIGHT_STEP) FLOWN.merge(p, step, Double::sum);
        double flown = FLOWN.getOrDefault(p, 0.0);
        if (p.tickCount % 20 != 0 || flown < 1) return;
        int blocks = (int) flown;
        FLOWN.put(p, flown - blocks);
        String place = p.level().dimension() == Level.NETHER ? "nether" : p.level().dimension() == Level.END ? "end" : "sky";
        Xp.gain(p, elytra, blocks * Config.XP_PER_FLOWN, 0, 0, Map.of("flown", blocks, place, blocks));
    }

    private static void incoming(LivingIncomingDamageEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        DamageSource source = e.getSource();
        if (Tools.wears(p, Perk.HARD_HAT) && (source.is(DamageTypes.FALLING_BLOCK) || source.is(DamageTypes.FALLING_ANVIL) || source.is(DamageTypes.FALLING_STALACTITE))
            || Tools.wears(p, Perk.EMBER_LINING) && (source.is(DamageTypes.HOT_FLOOR) || source.is(DamageTypes.CAMPFIRE))
            || Tools.wears(p, Perk.CRASH_PAD) && source.is(DamageTypes.FLY_INTO_WALL)) {
            e.setCanceled(true);
            return;
        }
        if (p.isShiftKeyDown() && Tools.wears(p, Perk.BRACING) && inFront(p, source.getSourcePosition())) e.setAmount(e.getAmount() * 0.8F);
        // Guard: the first hit after 20 s unhurt.
        if (e.getAmount() > 0 && Tools.wears(p, Perk.GUARD) && p.level().getGameTime() - LAST_HURT.getOrDefault(p, Long.MIN_VALUE / 2) >= GUARD_TICKS) {
            e.setAmount(e.getAmount() * 0.6F);
            p.level().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.SHIELD_BLOCK, SoundSource.PLAYERS, 0.8F, 1.2F);
        }
    }

    /** Within 60 degrees of where the player looks, on the level (a hit from above or below still counts). */
    private static boolean inFront(Player p, Vec3 at) {
        if (at == null) return false;
        Vec3 to = at.subtract(p.position()).multiply(1, 0, 1), look = p.getViewVector(1.0F).multiply(1, 0, 1);
        return to.lengthSqr() > 1.0E-4 && look.lengthSqr() > 1.0E-4 && to.normalize().dot(look.normalize()) >= 0.5;
    }

    // Danger Sense: a hostile mob out of your view starting to hunt you; once per mob per 10 s.
    private static void dangerSense(LivingChangeTargetEvent e) {
        if (!(e.getNewAboutToBeSetTarget() instanceof ServerPlayer p) || !(e.getEntity() instanceof Mob mob) || !(mob instanceof Enemy)
            || mob.getTarget() == p || !Tools.wears(p, Perk.DANGER_SENSE) || inFront(p, mob.position())) return;
        long now = p.level().getGameTime();
        Long last = WARNED.get(mob);
        if (last != null && now - last < DANGER_COOLDOWN) return;
        WARNED.put(mob, now);
        PacketDistributor.sendToPlayer(p, new Danger(mob.getX(), mob.getZ()));
    }

    // Quiet Stride: steps and swimming make no vibration; Soft Landing: neither does landing.
    private static void quiet(VanillaGameEvent e) {
        if (!(e.getCause() instanceof Player p)) return;
        Holder<GameEvent> event = e.getVanillaEvent();
        if ((event.is(GameEvent.STEP.key()) || event.is(GameEvent.SWIM.key())) && Tools.wears(p, Perk.QUIET_STRIDE)
            || event.is(GameEvent.HIT_GROUND.key()) && Tools.wears(p, Perk.SOFT_LANDING)) e.setCanceled(true);
    }

    // A boss you slay (any weapon) is a deed on every piece you wear.
    private static void bossDeeds(LivingDeathEvent e) {
        if (e.isCanceled() || !(e.getSource().getEntity() instanceof ServerPlayer p) || !e.getEntity().getType().is(Xp.BOSSES)) return;
        String deed = "boss/" + BuiltInRegistries.ENTITY_TYPE.getKey(e.getEntity().getType());
        for (ItemStack piece : worn(p, true)) Xp.gain(p, piece, 0, 0, 0, Map.of(), deed);
    }

    /** For LivingEntityMixin (Sure-footed): ice and other slippery blocks feel like normal ground. */
    public static float friction(LivingEntity entity, float friction) {
        return friction > 0.6F && entity instanceof Player p && Tools.wears(p, Perk.SURE_FOOTED) ? 0.6F : friction;
    }

    /** For EntityMixin (Light Step): pressure plates and tripwires ignore the player. */
    public static boolean ignoresTriggers(Entity entity) {
        return entity instanceof Player p && Tools.wears(p, Perk.LIGHT_STEP);
    }
}

package com.trusty;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.BlockEvent;

/**
 * How tools earn XP: blocks they are right for, damage they deal, tool actions (tilling, stripping, paths). Also keeps
 * the history (blocks, kills, deeds) and tells the player about level ups, stars and keepsake offers. Server side; tools
 * held by mobs, fake players (Create deployers) and creative players earn nothing, broken tools only history.
 * Not XP (farms, not work): mobs from spawners and trial spawners, and a block broken where the same player broke one
 * less than 30 s ago (cobblestone generators, place-and-break). Compat: a tree felled whole by Tree Physics counts every
 * log (TreePhysicsLogsMixin), each extra block of a Liteminer vein a share (LiteminerVeinMixin); Honed's whetstone
 * strokes go in the history (HonedSharpenMixin).
 */
public final class Xp {
    static final TagKey<EntityType<?>> BOSSES = TagKey.create(Registries.ENTITY_TYPE, ResourceLocation.fromNamespaceAndPath(Trusty.MOD_ID, "bosses"));
    private static final int[] BLOCK_DEEDS = {1_000, 10_000, 100_000};
    private static final int[] KILL_DEEDS = {100, 1_000, 10_000};
    private static final int[] SHARPEN_DEEDS = {25, 100, 250};
    /** Armor: hits taken. */
    private static final int[] HIT_DEEDS = {100, 1_000, 10_000};
    /** World days since the tool was made. */
    private static final int[] KEPT_DEEDS = {30, 100, 365};
    /** Elytra: blocks flown. */
    private static final int[] FLOWN_DEEDS = {10_000, 100_000, 1_000_000};
    /** Server thread only. */
    private static final Map<ServerPlayer, Rules.Recent> RECENT = new WeakHashMap<>();
    /** Logs Tree Physics took off as a falling tree during the block break being handled now (see register). */
    private static int felledLogs;

    private Xp() {
    }

    static void register() {
        // Tree Physics fells the tree from its own (NORMAL) break listener: start every break at 0, read it at LOWEST.
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, BlockEvent.BreakEvent.class, e -> felledLogs = 0);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, BlockEvent.BreakEvent.class, Xp::onBreak);
        NeoForge.EVENT_BUS.addListener(LivingDamageEvent.Post.class, Xp::onHit);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, BlockEvent.BlockToolModificationEvent.class, e -> {
            if (!e.isSimulated() && e.getFinalState() != null && e.getFinalState() != e.getState() && e.getPlayer() instanceof ServerPlayer p
                && Family.tool(e.getHeldItemStack()) != null)
                gain(p, e.getHeldItemStack(), Config.XP_PER_TOOL_ACTION, 0, 0, Map.of());
        });
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, LivingDeathEvent.class, Xp::onKill);
        NeoForge.EVENT_BUS.addListener(PlayerEvent.ItemCraftedEvent.class, e -> {
            ItemStack made = e.getCrafting();
            if (e.getEntity() instanceof ServerPlayer p && Family.of(made) != null && Tools.get(made) == null) made.set(Trusty.RECORD.get(), fresh(p));
        });
    }

    // Instant blocks (grass, torches) earn nothing, except a grown crop broken with a hoe: harvesting is a hoe's work
    // (Right Click Harvest posts a break event for every crop it harvests, so its harvests count here too).
    private static void onBreak(BlockEvent.BreakEvent e) {
        int felled = felledLogs;
        felledLogs = 0;
        if (!(e.getPlayer() instanceof ServerPlayer p)) return;
        ItemStack tool = p.getMainHandItem();
        Family family = Family.tool(tool);
        if (family == null) return;
        BlockState state = e.getState();
        boolean crop = family == Family.HOE && state.getBlock() instanceof CropBlock c && c.isMaxAge(state);
        if (!crop && !(state.getDestroySpeed(e.getLevel(), e.getPos()) > 0 && right(tool, state))) return;
        boolean repeat = RECENT.computeIfAbsent(p, k -> new Rules.Recent(32)).repeat(e.getPos().asLong(), p.level().getGameTime(), Config.REPEAT_WINDOW);
        if (repeat) {
            gain(p, tool, 0, 1, 0, Map.of());
            return;
        }
        Map<String, Integer> kinds = kinds(state, p, e.getPos().getY(), 1);
        if (felled > 0) kinds.merge("logs", felled, Integer::sum);
        gain(p, tool, xpFor(state) + felled * Config.XP_PER_BLOCK, 1 + felled, 0, kinds);
    }

    /** What kind of work a mined block was, for the tool's title (Rules.epithet). */
    private static Map<String, Integer> kinds(BlockState state, ServerPlayer p, int y, int n) {
        Map<String, Integer> kinds = new HashMap<>();
        if (state.is(Tags.Blocks.ORES)) kinds.put("ores", n);
        if (state.is(BlockTags.LOGS)) kinds.put("logs", n);
        if (state.getBlock() instanceof CropBlock) kinds.put("crops", n);
        if (state.is(BlockTags.MINEABLE_WITH_SHOVEL)) kinds.put("earth", n);
        if (p.level().dimension() == Level.NETHER) kinds.put("nether", n);
        else if (y < 0) kinds.put("deep", n);
        if (kinds.isEmpty()) kinds.put("plain", n);
        return kinds;
    }

    /** The tool is right for the block: the correct tool for its drops, or it mines it faster than a bare hand. */
    private static boolean right(ItemStack tool, BlockState state) {
        return tool.isCorrectToolForDrops(state) || tool.getDestroySpeed(state) > 1.0F;
    }

    private static double xpFor(BlockState state) {
        return state.is(Tags.Blocks.ORES) ? Config.XP_PER_ORE : Config.XP_PER_BLOCK;
    }

    /** From TreePhysicsLogsMixin: a tree just came off as a falling tree with this many logs. */
    public static void felled(int logs) {
        felledLogs += Math.max(0, logs);
    }

    /** From LiteminerVeinMixin: one extra block of a vein (one that wears the tool), at a share of a mined block's XP,
     *  like its wear. `origin` is the block the vein started from: Liteminer only follows the same kind. */
    public static void veinBlock(ServerPlayer p, ItemStack tool, BlockState origin) {
        if (right(tool, origin)) gain(p, tool, xpFor(origin) * Config.XP_VEIN_SHARE, 1, 0, kinds(origin, p, p.getBlockY(), 1));
    }

    /** From HonedSharpenMixin: Honed's whetstone just mended the tool. History only (count and deeds), no XP. */
    public static void sharpened(ServerPlayer p, ItemStack tool) {
        if (p instanceof FakePlayer || p.isCreative() || p.isSpectator() || Family.of(tool) == null) return;
        ToolRecord r = Tools.get(tool);
        if (r == null) r = fresh(p);
        apply(p, tool, r, r.withSharpened());
    }

    // Melee only (the player is the direct attacker), at most the target's health per hit. NeoForge remembers how a mob
    // spawned (saved with it), which tells spawner farms apart.
    private static void onHit(LivingDamageEvent.Post e) {
        LivingEntity target = e.getEntity();
        if (target instanceof Mob mob && (mob.getSpawnType() == MobSpawnType.SPAWNER || mob.getSpawnType() == MobSpawnType.TRIAL_SPAWNER)) return;
        if (e.getSource().getEntity() instanceof ServerPlayer p && e.getSource().getDirectEntity() == p && target != p && !(target instanceof ArmorStand)
            && Family.tool(p.getMainHandItem()) != null)
            gain(p, p.getMainHandItem(), Math.min(e.getNewDamage(), target.getMaxHealth()) * Config.XP_PER_DAMAGE, 0, 0, Map.of());
    }

    private static void onKill(LivingDeathEvent e) {
        if (e.isCanceled() || !(e.getSource().getEntity() instanceof ServerPlayer p) || e.getSource().getDirectEntity() != p) return;
        if (p instanceof FakePlayer || p.isCreative() || p.isSpectator()) return;
        ItemStack tool = p.getMainHandItem();
        if (Family.tool(tool) == null) return;
        // The boss deed goes in before the kill is counted, so a tool that reaches level 10 with this kill is titled for it.
        String boss = e.getEntity().getType().is(BOSSES) ? "boss/" + BuiltInRegistries.ENTITY_TYPE.getKey(e.getEntity().getType()) : null;
        ToolRecord r = Tools.get(tool);
        if (boss != null && r == null) r = fresh(p);
        boolean slew = boss != null && r != null && !r.hasDeed(boss);
        if (slew) tool.set(Trusty.RECORD.get(), r.withDeed(boss, day(p)));
        if (!(e.getEntity() instanceof Player)) gain(p, tool, 0, 0, 1, Map.of()); // the history counts mobs slain, not players
        if (slew) announce(p, Component.translatable("trusty.announce.boss", p.getDisplayName(), title(tool), e.getEntity().getType().getDescription()));
    }

    /** XP (fraction rounded by chance), blocks, kills and kinds of work (for its title) for the tool in a player's hand. */
    static void gain(ServerPlayer p, ItemStack tool, double xp, int blocks, int kills, Map<String, Integer> kinds) {
        gain(p, tool, xp, blocks, kills, kinds, null);
    }

    /** The same with a deed to write at once (an armor piece worn at a boss kill; null for none). */
    static void gain(ServerPlayer p, ItemStack tool, double xp, int blocks, int kills, Map<String, Integer> kinds, String deed) {
        if (p instanceof FakePlayer || p.isCreative() || p.isSpectator() || Family.of(tool) == null) return;
        int earned = Tools.broken(tool) ? 0 : Rules.share(xp * mentor(p, tool), p.getRandom().nextDouble());
        ToolRecord r = Tools.get(tool);
        if (r == null) r = fresh(p);
        else if (earned == 0 && blocks == 0 && kills == 0 && kinds.isEmpty() && (deed == null || r.hasDeed(deed))) return;
        // A milestone waiting at the anvil holds the XP where it is; the history still counts.
        earned = Rules.held(r.xp(), earned, Rules.milestoneXp(Tools.milestone(r), Config.LEVEL_COST, Config.STARS));
        ToolRecord.Story story = r.story();
        for (var k : kinds.entrySet()) story = story.withCount(k.getKey(), k.getValue());
        ToolRecord after = r.withProgress(earned, blocks, kills).withStory(story);
        apply(p, tool, r, deed == null ? after : after.withDeed(deed, day(p)));
    }

    /** Raw XP for /trusty xp: no multipliers, works in creative and on broken tools. */
    static void add(ServerPlayer p, ItemStack tool, int xp) {
        ToolRecord r = Tools.get(tool);
        if (r == null) r = fresh(p);
        apply(p, tool, r, r.withProgress(xp, 0, 0));
    }

    static ToolRecord fresh(ServerPlayer p) {
        return ToolRecord.fresh(p.getScoreboardName(), p.getRandom().nextLong(), day(p), LocalDate.now().toEpochDay());
    }

    static long day(ServerPlayer p) {
        return p.serverLevel().getDayTime() / 24_000L;
    }

    // Mentor: another tool with it in the hotbar or offhand, or another armor piece with it worn, makes this one learn
    // faster (doesn't stack).
    private static double mentor(ServerPlayer p, ItemStack tool) {
        for (int i = 0; i < 9; i++) {
            ItemStack other = p.getInventory().getItem(i);
            if (other != tool && Tools.has(other, Perk.MENTOR)) return 1 + Config.MENTOR_BONUS;
        }
        for (Family f : Family.values()) {
            if (!f.armor()) continue;
            ItemStack piece = p.getItemBySlot(f.slot);
            if (piece != tool && Tools.has(piece, Perk.MENTOR) && !Tools.broken(piece)) return 1 + Config.MENTOR_BONUS;
        }
        ItemStack off = p.getOffhandItem();
        return off != tool && Tools.has(off, Perk.MENTOR) ? 1 + Config.MENTOR_BONUS : 1;
    }

    // The Melded component holding a tool's head material, looked up by name: Melded is optional.
    private static final ResourceLocation MELDED_HEAD = ResourceLocation.fromNamespaceAndPath("melded", "head_material");

    /** What the tool is made of, for the reforge deeds: a Melded tool's head material, else the item (smithing). */
    static String form(ItemStack tool) {
        DataComponentType<?> head = BuiltInRegistries.DATA_COMPONENT_TYPE.get(MELDED_HEAD);
        Object material = head == null ? null : tool.get(head);
        return material != null ? "material:" + material : "item:" + BuiltInRegistries.ITEM.getKey(tool.getItem());
    }

    /** The tool's name with its title, as other players see it in announcements. */
    static Component title(ItemStack tool) {
        ToolRecord r = Tools.get(tool);
        MutableComponent name = tool.getHoverName().copy();
        if (r != null && !r.story().epithet().isEmpty()) name.append(" ").append(Component.translatable("epithet.trusty." + r.story().epithet()));
        return name;
    }

    private static void announce(ServerPlayer p, Component message) {
        if (Config.ANNOUNCE) p.server.getPlayerList().broadcastSystemMessage(message.copy().withStyle(ChatFormatting.GOLD), false);
    }

    private static void apply(ServerPlayer p, ItemStack tool, ToolRecord before, ToolRecord after) {
        long day = day(p);
        ToolRecord.Story story = after.story();
        String form = form(tool);
        if (!form.equals(story.form())) {
            if (!story.form().isEmpty()) {
                after = after.withDeed("reforge/" + form, day);
                Trusty.grant(p, "reforge");
            }
            after = after.withStory(story = story.withForm(form));
        }
        for (int n : KEPT_DEEDS) if (day - after.madeDay() >= n) after = after.withDeed("kept/" + n, day);
        for (int n : BLOCK_DEEDS) if (after.blocks() >= n) after = after.withDeed("blocks/" + n, day);
        for (int n : KILL_DEEDS) if (after.kills() >= n) after = after.withDeed("kills/" + n, day);
        for (int n : SHARPEN_DEEDS) if (after.sharpened() >= n) after = after.withDeed("sharpened/" + n, day);
        for (int n : HIT_DEEDS) if (story.count("hits") >= n) after = after.withDeed("hits/" + n, day);
        for (int n : FLOWN_DEEDS) if (story.count("flown") >= n) after = after.withDeed("flown/" + n, day);
        int level = Tools.level(after), stars = Tools.stars(after);
        if (level >= Rules.MAX_LEVEL) after = after.withDeed("level/10", day);
        // Its title: what it did most up to level 10, then fixed.
        if (level >= Rules.MAX_LEVEL && story.epithet().isEmpty()) after = after.withStory(story.withEpithet(Rules.epithet(after)));
        for (int s = 1; s <= stars; s++) after = after.withDeed("star/" + s, day);
        if (after.xp() > before.xp()) {
            if (p.level().dimension() == Level.NETHER) after = after.withDeed("dimension/nether", day);
            else if (p.level().dimension() == Level.END) after = after.withDeed("dimension/end", day);
        }
        Family family = Family.of(tool);
        if (family != null) after = Tools.openOffers(after, family);
        tool.set(Trusty.RECORD.get(), after);
        if (level >= Rules.MAX_LEVEL && Tools.level(before) < Rules.MAX_LEVEL)
            announce(p, Component.translatable("trusty.announce.level", p.getDisplayName(), title(tool)));
        if (stars >= Config.STARS.length && Tools.stars(before) < Config.STARS.length)
            announce(p, Component.translatable("trusty.announce.stars", p.getDisplayName(), title(tool)));

        if (level > Tools.level(before)) Trusty.grant(p, "root");
        if (level >= Rules.MAX_LEVEL) Trusty.grant(p, "level_10");

        Component name = tool.getHoverName();
        Component told = null;
        String milestone = Tools.milestone(after);
        if (!milestone.isEmpty() && !milestone.equals(Tools.milestone(before))) told = Component.translatable("trusty.message.milestone." + milestone, name);
        else if (stars > Tools.stars(before)) told = Component.translatable("trusty.message.star", name, "★".repeat(stars));
        else if (level > Tools.level(before)) told = Component.translatable("trusty.message.level", name, level, Tools.unspent(after));
        if (told == null) return;
        p.displayClientMessage(told.copy().withStyle(ChatFormatting.GOLD), true);
        p.level().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.4F, 1.5F);
    }
}

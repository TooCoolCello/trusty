package com.trusty;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AnvilScreen;
import com.mojang.datafixers.util.Either;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.event.lifecycle.FMLLoadCompleteEvent;
import net.neoforged.neoforge.client.event.RegisterClientTooltipComponentFactoriesEvent;
import net.neoforged.neoforge.client.event.RegisterItemDecorationsEvent;
import net.neoforged.neoforge.client.event.RenderTooltipEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/** The tool's or armor piece's tooltip: level and progress, ranks, what can be bought at the anvil right now and with what, and (Shift)
 *  its history. Short by default; the rest with Shift or at an anvil. */
final class TrustyClient {
    /** Name colour per star: bronze, silver, gold. */
    private static final int[] STAR_COLOURS = {0xCD7F32, 0xC0C0C0, 0xFFD700};
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.ENGLISH);

    private TrustyClient() {
    }

    static void register(IEventBus modBus) {
        // Melded rebuilds a tool's whole tooltip in its own LOWEST tooltip listener and drops every line added before
        // it. Same-priority listeners run in the order they were added, so ours goes in once every mod has loaded.
        modBus.addListener(FMLLoadCompleteEvent.class, e -> e.enqueueWork(() ->
            NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, ItemTooltipEvent.class, TrustyClient::tooltip)));
        // Which items level is a tag (Family), and tags aren't loaded yet: so every item with durability (Melded's tools
        // too, durability 1 by default), not the rest, which keeps a decorator off every block and food in the EMI list.
        modBus.addListener(RegisterItemDecorationsEvent.class, e -> BuiltInRegistries.ITEM.forEach(item -> {
            if (item.components().has(DataComponents.MAX_DAMAGE)) e.register(item, TrustyClient::marks);
        }));
        // The level line becomes a drawn bar once the tooltip is gathered (after Melded rebuilds the text lines), the way
        // AppleSkin adds its food bar; if anything keeps it from being swapped, the text line stays.
        modBus.addListener(RegisterClientTooltipComponentFactoriesEvent.class, e -> {
            e.register(LevelBar.class, bar -> bar);
            e.register(StatPips.class, pips -> pips);
        });
        NeoForge.EVENT_BUS.addListener(RenderTooltipEvent.GatherComponents.class, TrustyClient::levelBar);
        AnvilPanel.register();
        if (XAERO) XaeroLostTools.register();
        ArmorClient.register(modBus);
    }

    private static final boolean XAERO = ModList.get().isLoaded("xaerominimap");

    /** The server's list of this player's dropped Everlasting tools (LostTools); mapped only with Xaero's Minimap. */
    static void lostTools(List<LostTools.Lost> tools) {
        if (XAERO) XaeroLostTools.update(tools);
    }

    private static final ResourceLocation RENOWN_STAR = ResourceLocation.fromNamespaceAndPath(Trusty.MOD_ID, "slot/renown_star"),
        MILESTONE = ResourceLocation.fromNamespaceAndPath(Trusty.MOD_ID, "slot/milestone");
    /** About how big the marks are, in GUI pixels: a star's width, the "!"'s height (11 and 13 screen pixels at GUI scale 3). */
    private static final double STAR_WIDTH = 11 / 3.0, MARK_HEIGHT = 13 / 3.0;
    /** How far the "!" sticks out above the item, in GUI pixels. */
    private static final int MARK_RISE = 2;

    /**
     * On the slot: the tool's Renown stars, one per star, in a row from the top-left corner (they stay for good), and a
     * "!" in the top-right corner, sticking out above it, while a milestone waits that its owner hasn't hovered yet.
     * The sprites (textures/gui/sprites/slot) are drawn in screen pixels, every sprite pixel a whole number of them,
     * so they stay small and sharp at any GUI scale.
     */
    private static boolean marks(GuiGraphics g, Font font, ItemStack stack, int x, int y) {
        ToolRecord r = stack.get(Trusty.RECORD.get());
        if (r == null) return false;
        int stars = Math.min(Tools.stars(r), Config.STARS.length);
        boolean mark = Tools.unseen(r);
        if (stars == 0 && !mark) return false;
        Minecraft mc = Minecraft.getInstance();
        double scale = mc.getWindow().getGuiScale();
        g.pose().pushPose();
        g.pose().translate(x, y, 200); // over the item and vanilla's count
        g.pose().scale((float) (1 / scale), (float) (1 / scale), 1);
        if (stars > 0) {
            TextureAtlasSprite star = mc.getGuiSprites().getSprite(RENOWN_STAR);
            int t = Math.max(1, (int) Math.round(STAR_WIDTH * scale / star.contents().width()));
            int w = star.contents().width() * t, h = star.contents().height() * t;
            for (int i = 0; i < stars; i++) g.blitSprite(RENOWN_STAR, -t + i * (w - t), -t, w, h);
        }
        if (mark) {
            TextureAtlasSprite m = mc.getGuiSprites().getSprite(MILESTONE);
            int t = Math.max(1, (int) Math.round(MARK_HEIGHT * scale / m.contents().height()));
            int w = m.contents().width() * t, h = m.contents().height() * t;
            g.blitSprite(MILESTONE, (int) Math.round(16 * scale) - w + t, (int) Math.round(-(MARK_RISE + hop(x, y)) * scale), w, h);
        }
        g.pose().popPose();
        return true;
    }

    /** The "!"'s hop: BOUNCE_HEIGHT GUI pixels up and back (a sine arc, so it eases at both ends) over BOUNCE_MS, every
     *  BOUNCE_PERIOD_MS. Each slot starts 8 ms later per GUI pixel across and down, so a row of marks hops as a ripple. */
    private static final int BOUNCE_MS = 450, BOUNCE_PERIOD_MS = 7000;
    private static final double BOUNCE_HEIGHT = 2;

    static double hop(int x, int y) {
        long phase = Math.floorMod(Util.getMillis() - (x + y) * 8L, BOUNCE_PERIOD_MS);
        return phase < BOUNCE_MS ? BOUNCE_HEIGHT * Math.sin(Math.PI * phase / BOUNCE_MS) : 0;
    }

    /** The last stack this client told the server it hovered (Seen): once is enough until the server's copy comes back. */
    private static ItemStack seenSent = ItemStack.EMPTY;

    /** Hovering a tool with an unseen milestone in the player's own inventory marks it seen (the "!" goes). */
    private static void markSeen(ItemStack stack, ToolRecord r) {
        Minecraft mc = Minecraft.getInstance();
        if (!Tools.unseen(r) || stack == seenSent || mc.player == null || !(mc.screen instanceof AbstractContainerScreen<?> screen)) return;
        Slot slot = screen.getSlotUnderMouse();
        if (slot == null || slot.getItem() != stack || !(slot.container instanceof Inventory inv) || inv != mc.player.getInventory()) return;
        seenSent = stack;
        PacketDistributor.sendToServer(new Seen(slot.getContainerSlot()));
    }

    /** The name with what it earned: tinted by its stars, its title from level 10, a Masterwork's ✦, the stars. */
    static MutableComponent named(MutableComponent name, ToolRecord r) {
        int stars = Tools.stars(r);
        if (!r.story().epithet().isEmpty()) name.append(" ").append(Component.translatable("epithet.trusty." + r.story().epithet()));
        if (r.masterwork()) name.append(" ✦");
        if (stars > 0) name.withColor(STAR_COLOURS[Math.min(stars, 3) - 1]).append(" " + "★".repeat(stars));
        return name;
    }

    /** Swaps the level line (tooltip.trusty.level) for the drawn bar and the stat line (tooltip.trusty.stats) for pips. */
    private static void levelBar(RenderTooltipEvent.GatherComponents e) {
        ToolRecord r = Tools.get(e.getItemStack());
        if (r == null) return;
        var elements = e.getTooltipElements();
        for (int i = 0; i < elements.size(); i++) {
            if (elements.get(i).left().orElse(null) instanceof Component c && c.getContents() instanceof TranslatableContents t
                && t.getKey().equals("tooltip.trusty.level"))
                elements.set(i, Either.right(new LevelBar(Tools.level(r), Rules.progress(r.xp(), Config.LEVEL_COST, Config.STARS), Tools.unspent(r), !Tools.milestone(r).isEmpty())));
            else if (elements.get(i).left().orElse(null) instanceof Component c && c.getContents() instanceof TranslatableContents t
                && t.getKey().equals("tooltip.trusty.stats")) {
                List<Stat> stats = Stat.of(Family.of(e.getItemStack()));
                elements.set(i, Either.right(new StatPips(stats, stats.stream().map(s -> Tools.rank(r, s)).toList(), Tools.maxRank(r))));
            }
        }
    }

    /** A Masterwork whose second perk can be bought now (its first is chosen). */
    private static boolean secondPerkReady(ToolRecord r) {
        return r.story().masterwork().equals(ToolRecord.Story.MASTERWORK_OPEN) && !r.perk().isEmpty();
    }

    private static void tooltip(ItemTooltipEvent e) {
        ItemStack stack = e.getItemStack();
        Family family = Family.of(stack);
        if (family == null) return;
        List<Component> lines = e.getToolTip();
        if (Tools.broken(stack)) lines.add(Component.translatable(family == Family.ELYTRA ? "tooltip.trusty.broken_elytra"
            : family.armor() ? "tooltip.trusty.broken_armor" : "tooltip.trusty.broken").withStyle(ChatFormatting.RED));
        ToolRecord r = Tools.get(stack);
        if (r == null) return;
        int level = Tools.level(r), stars = Tools.stars(r);
        // Line 0 is the name (Melded keeps it when it rebuilds the rest); leave it be if something put another line there.
        // Stars tint it, the title earned at level 10 follows it (then a Masterwork's ✦), and the engravings go under it.
        ToolRecord.Story story = r.story();
        boolean named = !lines.isEmpty() && lines.get(0).getString().equals(stack.getHoverName().getString());
        if (named && (stars > 0 || !story.epithet().isEmpty() || r.masterwork()))
            lines.set(0, named(lines.get(0).copy(), r)); // the copy keeps vanilla's rarity colour and a custom name's italics
        markSeen(stack, r);
        for (int i = 0; i < story.engravings().size(); i++)
            lines.add(named ? 1 + i : lines.size(), Component.literal("\"" + story.engravings().get(i) + "\"").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));

        double progress = Rules.progress(r.xp(), Config.LEVEL_COST, Config.STARS);
        int filled = (int) Math.round(progress * 10);
        // The level line sits right under the name and engravings; the rest stays at the end.
        int top = named ? 1 + story.engravings().size() : lines.size();
        lines.add(top, Component.translatable("tooltip.trusty.level", level).withStyle(ChatFormatting.GOLD).append(" ")
            .append(Component.literal("|".repeat(filled)).withStyle(ChatFormatting.GREEN))
            .append(Component.literal("|".repeat(10 - filled)).withStyle(ChatFormatting.DARK_GRAY))
            .append(Component.literal(" " + (int) Math.floor(progress * 100) + "%").withStyle(ChatFormatting.GRAY)));
        // A milestone holds the XP until it is taken at the anvil: the level bar says so (LevelBar: blue, an anvil icon);
        // the words are under Shift.
        String milestone = Tools.milestone(r);

        // What it has: its stats as symbols and rank pips (levelBar swaps this line for StatPips; the totals, "Speed
        // +12%", are the fallback text and show under Shift), and its perk and keepsakes.
        int unspent = Tools.unspent(r);
        MutableComponent totals = Component.empty();
        for (Stat s : Stat.of(family)) {
            int n = Tools.rank(r, s);
            if (n <= 0) continue;
            if (!totals.getSiblings().isEmpty()) totals.append("  ");
            totals.append(total(s, n, r));
        }
        boolean ranked = !totals.getSiblings().isEmpty();
        if (ranked || unspent > 0) {
            // Under the level line, and under Honed's durability line when that is already there (when Honed's listener
            // runs after ours it puts its line right under the level line, so the order comes out the same).
            int at = top + 1;
            if (at < lines.size() && lines.get(at).getContents() instanceof TranslatableContents t && t.getKey().equals("tooltip.honed.durability")) at++;
            lines.add(at, Component.translatable("tooltip.trusty.stats", totals).withStyle(ChatFormatting.AQUA));
        }
        MutableComponent owned = Component.empty();
        if (!r.perk().isEmpty()) owned.append(Component.translatable("tooltip.trusty.perk", perk(r.perk())));
        if (r.masterwork() && !story.masterwork().equals(ToolRecord.Story.MASTERWORK_OPEN))
            owned.append("  ").append(Component.translatable("tooltip.trusty.masterwork_perk", perk(story.masterwork())));
        for (String k : r.keepsakes()) {
            if (!owned.getSiblings().isEmpty()) owned.append("  ");
            owned.append(Component.translatable("tooltip.trusty.keepsakes", perk(k)));
        }
        if (!owned.getSiblings().isEmpty()) lines.add(owned.withStyle(ChatFormatting.LIGHT_PURPLE));

        boolean perkReady = r.perk().isEmpty() && level >= 5;
        // Short unless asked: everything below shows with Shift held. (Not just for an open anvil: its panel has the
        // stats, and the long tooltip covered it.)
        if (!Screen.hasShiftDown()) {
            MutableComponent waiting = Component.empty();
            if (secondPerkReady(r)) waiting.append(waiting.getSiblings().isEmpty() ? "" : " · ").append(Component.translatable("tooltip.trusty.waiting.masterwork"));
            lines.add(waiting.getSiblings().isEmpty() ? Component.translatable("tooltip.trusty.shift").withStyle(ChatFormatting.DARK_GRAY)
                : Component.translatable("tooltip.trusty.waiting", waiting).withStyle(ChatFormatting.YELLOW));
            return;
        }

        if (ranked) lines.add(totals.copy().withStyle(ChatFormatting.AQUA));
        if (!milestone.isEmpty()) lines.add(Component.translatable("tooltip.trusty.milestone." + milestone).withStyle(ChatFormatting.YELLOW));
        if (unspent > 0) {
            MutableComponent buys = Component.empty();
            for (Stat s : Stat.of(family)) {
                if (r.rank(s.id()) >= Tools.maxRank(r)) continue;
                if (!buys.getSiblings().isEmpty()) buys.append(" / ");
                buys.append(Config.RANK_ITEMS + " ").append(Config.statMaterial(s, r.rank(s.id()) + 1).getDescription())
                    .append(" (").append(Component.translatable("stat.trusty." + s.id())).append(")");
            }
            if (!buys.getSiblings().isEmpty())
                lines.add(Component.translatable("tooltip.trusty.points", unspent, buys, Config.RANK_LEVELS).withStyle(ChatFormatting.YELLOW));
        }
        if (perkReady) lines.add(Component.translatable("tooltip.trusty.perk_ready", choices(Perk.of(family).stream().map(Perk::id).toList()),
            Config.PERK_LEVELS).withStyle(ChatFormatting.YELLOW));
        if (!r.offer().isEmpty())
            lines.add(Component.translatable("tooltip.trusty.offer", choices(r.offer()), Config.KEEPSAKE_LEVELS).withStyle(ChatFormatting.YELLOW));
        List<String> secondPerks = Perk.of(family).stream().map(Perk::id).filter(id -> !id.equals(r.perk())).toList();
        if (secondPerkReady(r))
            lines.add(Component.translatable("tooltip.trusty.masterwork_ready", choices(secondPerks), Config.PERK_LEVELS).withStyle(ChatFormatting.YELLOW));
        else if (!r.masterwork() && level >= Rules.MAX_LEVEL)
            lines.add(Component.translatable("tooltip.trusty.masterwork", Config.material("masterwork").getDescription(), Config.MASTERWORK_LEVELS,
                Config.MAX_RANK + 1).withStyle(ChatFormatting.DARK_GRAY));
        if (r.spentRanks() > 0)
            lines.add(Component.translatable("tooltip.trusty.respec", Config.material("respec").getDescription(), Config.RESPEC_LEVELS).withStyle(ChatFormatting.DARK_GRAY));
        // What the perks the tool has, or could take now, do.
        List<String> explain = new ArrayList<>();
        if (!r.perk().isEmpty()) explain.add(r.perk());
        else if (perkReady) Perk.of(family).forEach(p -> explain.add(p.id()));
        if (secondPerkReady(r)) explain.addAll(secondPerks);
        else if (r.masterwork() && !story.masterwork().equals(ToolRecord.Story.MASTERWORK_OPEN)) explain.add(story.masterwork());
        explain.addAll(r.keepsakes());
        explain.addAll(r.offer());
        for (String id : explain)
            lines.add(Component.literal(" ").append(perk(id)).append(": ").append(Component.translatable("perk.trusty." + id + ".desc")).withStyle(ChatFormatting.DARK_AQUA));
        if (!r.keepsakes().isEmpty() || !r.offer().isEmpty())
            lines.add(Component.translatable("tooltip.trusty.reroll", Trusty.ECHOING_BREATH.get().getDescription(), Config.REROLL_LEVELS).withStyle(ChatFormatting.DARK_GRAY));
        if (story.engravings().size() < Anvil.MAX_ENGRAVINGS)
            lines.add(Component.translatable("tooltip.trusty.engrave", Config.material("engrave").getDescription()).withStyle(ChatFormatting.DARK_GRAY));
        else lines.add(Component.translatable("tooltip.trusty.engraved", Config.material("clear_engraving").getDescription()).withStyle(ChatFormatting.DARK_GRAY));
        lines.add(Component.translatable("tooltip.trusty.made", r.maker(), r.madeDay(), LocalDate.ofEpochDay(r.madeDate()).format(DATE)).withStyle(ChatFormatting.GRAY));
        MutableComponent counts = family == Family.ELYTRA ? Component.translatable("tooltip.trusty.elytra_counts", String.format("%,d", story.count("flown")))
            : family.armor() ? Component.translatable("tooltip.trusty.armor_counts", String.format("%,d", story.count("hits")), String.format("%,d", story.count("absorbed")))
            : Component.translatable("tooltip.trusty.counts", String.format("%,d", r.blocks()), String.format("%,d", r.kills()));
        if (r.sharpened() > 0) counts.append(Component.translatable("tooltip.trusty.sharpened", String.format("%,d", r.sharpened())));
        lines.add(counts.withStyle(ChatFormatting.GRAY));
        for (ToolRecord.Deed d : r.deeds()) lines.add(Component.literal(" ").append(deed(d.id())).append(Component.translatable("tooltip.trusty.day", d.day())).withStyle(ChatFormatting.GOLD));
    }

    /** "Speed +12%", "Reach +0.4", "Sturdy 15% (saved 214)". */
    static Component total(Stat s, int rank, ToolRecord r) {
        return switch (s) {
            case SPEED -> Component.translatable("stat.trusty.speed.total", percent(rank * Config.SPEED));
            case POWER -> Component.translatable("stat.trusty.power.total", percent(rank * Config.POWER));
            case SWIFTNESS -> Component.translatable("stat.trusty.swiftness.total", percent(rank * Config.SWIFTNESS));
            case REACH -> Component.translatable("stat.trusty.reach.total", String.format(Locale.ROOT, "%.1f", rank * Config.REACH));
            case STURDY -> Component.translatable("stat.trusty.sturdy.total", percent(rank * Config.STURDY), String.format("%,d", r.saved()));
            case PLATING -> Component.translatable("stat.trusty.plating.total", decimal(rank * Config.PLATING));
            case BREATH -> Component.translatable("stat.trusty.breath.total", percent(rank * Config.BREATH));
            case TOUGHNESS -> Component.translatable("stat.trusty.toughness.total", decimal(rank * Config.TOUGHNESS));
            case STEADINESS -> Component.translatable("stat.trusty.steadiness.total", percent(rank * Config.STEADINESS));
            case SPRING -> Component.translatable("stat.trusty.spring.total", decimal(rank * Config.SPRING));
            case STRIDE -> Component.translatable("stat.trusty.stride.total", percent(rank * Config.STRIDE));
            case GLIDE -> Component.translatable("stat.trusty.glide.total", percent(rank * Config.GLIDE));
            case THRUST -> Component.translatable("stat.trusty.thrust.total", percent(rank * Config.THRUST));
        };
    }

    private static long percent(double share) {
        return Math.round(share * 100);
    }

    /** "0.5", "1.25": up to two decimals, no trailing zeros. */
    static String decimal(double value) {
        return BigDecimal.valueOf(Math.round(value * 100) / 100.0).stripTrailingZeros().toPlainString();
    }

    private static Component perk(String id) {
        return Component.translatable("perk.trusty." + id);
    }

    /** "Lead (Bound) / Book (Mentor) / ...": the anvil material of each perk, then its name. */
    private static Component choices(List<String> perkIds) {
        MutableComponent out = Component.empty();
        for (String id : perkIds) {
            if (!out.getSiblings().isEmpty()) out.append(" / ");
            out.append(Config.material(id).getDescription()).append(" (").append(perk(id)).append(")");
        }
        return out;
    }

    private static Component deed(String id) {
        String kind = id.substring(0, id.indexOf('/')), what = id.substring(id.indexOf('/') + 1);
        return switch (kind) {
            case "blocks", "kills", "sharpened", "level", "star", "kept", "hits", "flown" -> Component.translatable("deed.trusty." + kind, String.format("%,d", Long.parseLong(what)));
            case "boss" -> {
                ResourceLocation type = ResourceLocation.tryParse(what);
                yield Component.translatable("deed.trusty.boss", type == null ? Component.literal(what) : BuiltInRegistries.ENTITY_TYPE.get(type).getDescription());
            }
            case "reforge" -> reforge(what);
            default -> Component.translatable("deed.trusty." + kind + "." + what);
        };
    }

    /** "Reforged with a Copper head" (a Melded head material) or "Reforged into Diamond Pickaxe" (smithing). */
    private static Component reforge(String form) {
        String kind = form.substring(0, form.indexOf(':')), what = form.substring(form.indexOf(':') + 1);
        ResourceLocation id = ResourceLocation.tryParse(what);
        if (id == null) return Component.translatable("deed.trusty.reforge.item", what);
        if (kind.equals("item")) return Component.translatable("deed.trusty.reforge.item", BuiltInRegistries.ITEM.get(id).getDescription());
        String path = id.getPath().replace('_', ' ');
        return Component.translatable("deed.trusty.reforge.material", Component.translatableWithFallback(
            "material." + id.getNamespace() + "." + id.getPath(), path.isEmpty() ? path : Character.toUpperCase(path.charAt(0)) + path.substring(1)));
    }
}

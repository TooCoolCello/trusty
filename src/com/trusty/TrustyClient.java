package com.trusty;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AnvilScreen;
import net.minecraft.client.renderer.RenderType;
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
import net.neoforged.neoforge.client.event.RegisterItemDecorationsEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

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
            if (item.components().has(DataComponents.MAX_DAMAGE)) e.register(item, TrustyClient::star);
        }));
        if (XAERO) XaeroLostTools.register();
        ArmorClient.register(modBus);
    }

    private static final boolean XAERO = ModList.get().isLoaded("xaerominimap");

    /** The server's list of this player's dropped Everlasting tools (LostTools); mapped only with Xaero's Minimap. */
    static void lostTools(List<LostTools.Lost> tools) {
        if (XAERO) XaeroLostTools.update(tools);
    }

    /** The star's width in GUI pixels: 11 screen pixels at GUI scale 3. */
    private static final double STAR_WIDTH = 11 / 3.0;
    /** The star rasterized for the current GUI scale (x, y, ARGB triples in screen pixels), and its width. */
    private static int[] starPixels = new int[0];
    private static int starSize;

    /** A tiny gold star in the slot's corner while something waits at the anvil: points, the perk, a keepsake offer, a
     *  Masterwork's second perk.
     *  Drawn in screen pixels, anti-aliased with a dark rim, so it stays small and sharp at any GUI scale. */
    private static boolean star(GuiGraphics g, Font font, ItemStack stack, int x, int y) {
        ToolRecord r = stack.get(Trusty.RECORD.get());
        if (r == null || !(Tools.unspent(r) > 0 || r.perk().isEmpty() && Tools.level(r) >= 5 || !r.offer().isEmpty() || secondPerkReady(r))) return false;
        double scale = Minecraft.getInstance().getWindow().getGuiScale();
        int size = (int) Math.round(STAR_WIDTH * scale) | 1; // odd, so the top point sits on one pixel column
        if (size != starSize) {
            starPixels = rasterStar(size);
            starSize = size;
        }
        // ponytail: a fill per pixel (about 90 at scale 3); a small texture if a full inventory ever shows in a profile.
        g.pose().pushPose();
        g.pose().translate(x - 1 / scale, y - 1 / scale, 0); // the rim one screen pixel outside the item's corner
        g.pose().scale((float) (1 / scale), (float) (1 / scale), 1);
        for (int i = 0; i < starPixels.length; i += 3)
            g.fill(RenderType.guiOverlay(), starPixels[i], starPixels[i + 1], starPixels[i] + 1, starPixels[i + 1] + 1, starPixels[i + 2]);
        g.pose().popPose();
        return true;
    }

    /** A five-pointed star n pixels wide, point up, in an (n + 2)-pixel square: 16 samples a pixel for its edges, a
     *  one-pixel dark brown rim around it, gold from light at the top to deep at the bottom. */
    private static int[] rasterStar(int n) {
        int m = n + 2;
        double outer = n / 1.902, inner = outer * 0.382, cx = m / 2.0, cy = 1 + outer; // a star is 2 sin 72 = 1.902 radii wide
        double[] px = new double[10], py = new double[10];
        for (int k = 0; k < 10; k++) {
            double angle = Math.toRadians(-90 + 36 * k), radius = k % 2 == 0 ? outer : inner;
            px[k] = cx + radius * Math.cos(angle);
            py[k] = cy + radius * Math.sin(angle);
        }
        float[][] cover = new float[m][m];
        for (int y = 0; y < m; y++)
            for (int x = 0; x < m; x++) {
                int hits = 0;
                for (int s = 0; s < 16; s++) if (inside(px, py, x + (s % 4 + 0.5) / 4, y + (s / 4 + 0.5) / 4)) hits++;
                cover[y][x] = hits / 16F;
            }
        List<Integer> out = new ArrayList<>();
        for (int y = 0; y < m; y++)
            for (int x = 0; x < m; x++) {
                float star = cover[y][x], near = 0;
                for (int dy = -1; dy <= 1; dy++)
                    for (int dx = -1; dx <= 1; dx++)
                        if (y + dy >= 0 && y + dy < m && x + dx >= 0 && x + dx < m) near = Math.max(near, cover[y + dy][x + dx]);
                float rim = Math.max(0, near - star) * (1 - star), alpha = star + rim;
                if (alpha < 0.04F) continue;
                float t = y / (float) m;
                // the gold (FFE66B at the top to FFA810) over the rim's brown (3F2F00), by how much of the pixel each covers
                int red = Math.round((0xFF * star + 0x3F * rim) / alpha);
                int green = Math.round(((0xE6 + (0xA8 - 0xE6) * t) * star + 0x2F * rim) / alpha);
                int blue = Math.round((0x6B + (0x10 - 0x6B) * t) * star / alpha);
                out.add(x);
                out.add(y);
                out.add(Math.round(alpha * 255) << 24 | red << 16 | green << 8 | blue);
            }
        return out.stream().mapToInt(Integer::intValue).toArray();
    }

    /** Even-odd rule: is (x, y) inside the polygon? */
    private static boolean inside(double[] px, double[] py, double x, double y) {
        boolean in = false;
        for (int i = 0, j = px.length - 1; i < px.length; j = i++)
            if ((py[i] > y) != (py[j] > y) && x < (px[j] - px[i]) * (y - py[i]) / (py[j] - py[i]) + px[i]) in = !in;
        return in;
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
        if (named && (stars > 0 || !story.epithet().isEmpty() || r.masterwork())) {
            MutableComponent name = lines.get(0).copy(); // keeps vanilla's rarity colour and a custom name's italics
            if (!story.epithet().isEmpty()) name.append(" ").append(Component.translatable("epithet.trusty." + story.epithet()));
            if (r.masterwork()) name.append(" ✦");
            if (stars > 0) name.withColor(STAR_COLOURS[Math.min(stars, 3) - 1]).append(" " + "★".repeat(stars));
            lines.set(0, name);
        }
        for (int i = 0; i < story.engravings().size(); i++)
            lines.add(named ? 1 + i : lines.size(), Component.literal("\"" + story.engravings().get(i) + "\"").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));

        double progress = Rules.progress(r.xp(), Config.LEVEL_COST, Config.STARS);
        int filled = (int) Math.round(progress * 10);
        lines.add(Component.translatable("tooltip.trusty.level", level).withStyle(ChatFormatting.GOLD).append(" ")
            .append(Component.literal("|".repeat(filled)).withStyle(ChatFormatting.GREEN))
            .append(Component.literal("|".repeat(10 - filled)).withStyle(ChatFormatting.DARK_GRAY))
            .append(Component.literal(" " + (int) Math.floor(progress * 100) + "%").withStyle(ChatFormatting.GRAY)));

        // What it has: real totals ("Speed +12%"), not rank numbers, and its perk and keepsakes.
        MutableComponent totals = Component.empty();
        for (Stat s : Stat.of(family)) {
            int n = Tools.rank(r, s);
            if (n <= 0) continue;
            if (!totals.getSiblings().isEmpty()) totals.append("  ");
            totals.append(total(s, n, r));
        }
        if (!totals.getSiblings().isEmpty()) lines.add(totals.withStyle(ChatFormatting.AQUA));
        MutableComponent owned = Component.empty();
        if (!r.perk().isEmpty()) owned.append(Component.translatable("tooltip.trusty.perk", perk(r.perk())));
        if (r.masterwork() && !story.masterwork().equals(ToolRecord.Story.MASTERWORK_OPEN))
            owned.append("  ").append(Component.translatable("tooltip.trusty.masterwork_perk", perk(story.masterwork())));
        for (String k : r.keepsakes()) {
            if (!owned.getSiblings().isEmpty()) owned.append("  ");
            owned.append(Component.translatable("tooltip.trusty.keepsakes", perk(k)));
        }
        if (!owned.getSiblings().isEmpty()) lines.add(owned.withStyle(ChatFormatting.LIGHT_PURPLE));

        int unspent = Tools.unspent(r);
        boolean perkReady = r.perk().isEmpty() && level >= 5;
        // Short unless asked: everything below shows with Shift held, or while an anvil (Easy Anvils' too) is open.
        if (!Screen.hasShiftDown() && !(Minecraft.getInstance().screen instanceof AnvilScreen)) {
            MutableComponent waiting = Component.empty();
            if (unspent > 0) waiting.append(Component.translatable("tooltip.trusty.waiting.points", unspent));
            if (perkReady) waiting.append(waiting.getSiblings().isEmpty() ? "" : " · ").append(Component.translatable("tooltip.trusty.waiting.perk"));
            if (!r.offer().isEmpty()) waiting.append(waiting.getSiblings().isEmpty() ? "" : " · ").append(Component.translatable("tooltip.trusty.waiting.offer"));
            if (secondPerkReady(r)) waiting.append(waiting.getSiblings().isEmpty() ? "" : " · ").append(Component.translatable("tooltip.trusty.waiting.masterwork"));
            lines.add(waiting.getSiblings().isEmpty() ? Component.translatable("tooltip.trusty.shift").withStyle(ChatFormatting.DARK_GRAY)
                : Component.translatable("tooltip.trusty.waiting", waiting).withStyle(ChatFormatting.YELLOW));
            return;
        }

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
    private static Component total(Stat s, int rank, ToolRecord r) {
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

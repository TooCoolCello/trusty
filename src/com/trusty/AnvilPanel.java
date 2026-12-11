package com.trusty;

import com.trusty.mixin.AnvilMenuAccessor;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AnvilScreen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.event.ContainerScreenEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;

/**
 * A panel flush against the right edge of the anvil (vanilla's and Easy Anvils', which extends it) while its left slot
 * holds a Trusty tool, armor piece or elytra: what the right-slot material would do, from the same Anvil.choose the
 * server runs, or with nothing there the choice that waits (a milestone's cards take the panel over; a button on
 * the panel switches to the stats and back) or else the piece's level, stats and the small things it takes. Display only; the server decides
 * (AnvilUpdateEvent). Perk, keepsake, reroll and Masterwork panels share one size (the anvil's height); the others are
 * as tall as their content. GUI sprites in textures/gui/sprites/anvil_panel (nine-slice), so a resource pack can
 * retexture them; vanilla font at whole GUI pixels. Hidden when the screen is too narrow for it.
 */
final class AnvilPanel {
    static final int WIDTH = 150;
    private static final int PAD = 6, CARD_TOP = 30, CARD_HEIGHT = 41, CARD_GAP = 3, ROW = 18;
    private static final int LABEL = 0xAAAAAA, TEXT = 0xDDDDDD, TITLE = 0xFFC84A, YELLOW = 0xFFFF55, GREEN = 0x55FF55,
        DIM = 0x777777, PURPLE = 0xC08CFF, OWNED = 0xFF77FF, STAT = 0x8CE8E8;
    private static final ResourceLocation PANEL = sprite("panel"), PANEL_MASTERWORK = sprite("panel_masterwork"), CARD = sprite("card"),
        CARD_SELECTED = sprite("card_selected"), CARD_REMOVED = sprite("card_removed"), SLOT = sprite("slot"), BAR = sprite("bar"),
        BAR_FILL = sprite("bar_fill"), PIP_NEW = sprite("pip_new");
    /** The rank pips, 5 x 5; the tooltip draws them too (StatPips). */
    static final ResourceLocation PIP = sprite("pip"), PIP_FILLED = sprite("pip_filled"), PIP_MASTER = sprite("pip_master");
    private static final boolean HONED = ModList.get().isLoaded("honed");

    private AnvilPanel() {
    }

    private static ResourceLocation sprite(String name) {
        return ResourceLocation.fromNamespaceAndPath(Trusty.MOD_ID, "anvil_panel/" + name);
    }

    static void register() {
        NeoForge.EVENT_BUS.addListener(ContainerScreenEvent.Render.Foreground.class, AnvilPanel::render);
        NeoForge.EVENT_BUS.addListener(ScreenEvent.MouseButtonPressed.Pre.class, AnvilPanel::click);
    }

    /** The column the panel may use on this screen (x, y, width, height; screen coordinates), or null: not an anvil, or
     *  too narrow. Fixed while the anvil is open, whatever its slots hold, so EMI lays its list out once around it. */
    static int[] area(Screen screen) {
        if (!(screen instanceof AnvilScreen s)) return null;
        int x = s.getGuiLeft() + s.getXSize();
        return x + WIDTH > s.width ? null : new int[] {x, s.getGuiTop(), WIDTH, s.height - s.getGuiTop()};
    }

    private static final int[] HELD = {0xC9F1FF, 0x9ADFFF, 0x77CDF7, 0x4FA9DE};

    /** The XP bar (tooltip and panel): a trough and a shaded fill. Held at a milestone it is full and light blue, a
     *  sheen runs over it left to right and motes rise off it: something waits at the anvil. */
    static void bar(GuiGraphics g, int x, int y, int width, double progress, boolean held) {
        g.blitSprite(BAR, x, y, width, 6);
        int inner = width - 2;
        if (!held) {
            int fill = (int) Math.round(progress * inner);
            if (fill > 0) g.blitSprite(BAR_FILL, x + 1, y + 1, fill, 4);
            return;
        }
        long now = Util.getMillis();
        int head = (int) (now % 1800 * (inner + 24) / 1800) - 12; // the sheen: a slanted band, across in 1.8 s
        for (int row = 0; row < 4; row++) {
            g.fill(x + 1, y + 1 + row, x + 1 + inner, y + 2 + row, 0xFF000000 | HELD[row]);
            int from = Math.clamp(head - row, 0, inner), to = Math.clamp(head - row + 8, 0, inner);
            if (to > from) g.fill(x + 1 + from, y + 1 + row, x + 1 + to, y + 2 + row, 0xB0FFFFFF);
        }
        // Ten motes, each rising 9 px over 1.5 s from a new spot every round; all from the clock, nothing kept.
        for (int i = 0; i < 10; i++) {
            long t = now + i * 150L;
            double age = t % 1500 / 1500.0;
            int px = x + 1 + Math.floorMod(i * 73856093 ^ (int) (t / 1500) * 19349663, inner), py = y - (int) (age * 9);
            g.fill(px, py, px + 1, py + 1, (int) (220 * (1 - age)) << 24 | 0xBFEAFF);
        }
    }

    /** While a choice waits: the player asked for the stats panel instead of its cards (the panel's button). */
    private static boolean showStats;

    /** The button that switches between a waiting choice's cards and the stats: x, y, width, height from the panel's
     *  origin. Beside the hint on the cards, beside the name on the stats. */
    private static int[] button(boolean onStats) {
        int width = Minecraft.getInstance().font.width(Component.translatable(onStats ? "panel.trusty.button.choices" : "panel.trusty.button.stats")) + 6;
        return new int[] {WIDTH - PAD - width, onStats ? 4 : 15, width, 11};
    }

    /** The piece in the left slot when a choice waits for it and the right slot is empty, else null. */
    private static ToolRecord waiting(AnvilScreen s) {
        ToolRecord r = Tools.get(s.getMenu().getSlot(0).getItem());
        return r != null && s.getMenu().getSlot(1).getItem().isEmpty() && pending(r) != null ? r : null;
    }

    private static void click(ScreenEvent.MouseButtonPressed.Pre e) {
        if (e.getButton() != 0 || !(e.getScreen() instanceof AnvilScreen s) || area(s) == null || waiting(s) == null) return;
        int[] b = button(showStats);
        double x = e.getMouseX() - s.getGuiLeft() - s.getXSize(), y = e.getMouseY() - s.getGuiTop();
        if (x < b[0] || x >= b[0] + b[2] || y < b[1] || y >= b[1] + b[3]) return;
        showStats = !showStats;
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
        e.setCanceled(true);
    }

    private static void render(ContainerScreenEvent.Render.Foreground e) {
        if (!(e.getContainerScreen() instanceof AnvilScreen s) || area(s) == null) return;
        AnvilMenu menu = s.getMenu();
        ItemStack left = menu.getSlot(0).getItem(), right = menu.getSlot(1).getItem(), result = menu.getSlot(2).getItem();
        Family family = Family.of(left);
        if (family == null) {
            showStats = false; // the next piece starts on its cards again
            return;
        }
        ToolRecord record = Tools.get(left);
        Anvil.Choice choice = null;
        if (record != null && !right.isEmpty() && !left.getItem().isValidRepairItem(left, right)) {
            String name = ((AnvilMenuAccessor) menu).trusty$itemName();
            choice = Anvil.choose(family, record, key -> right.is(Config.material(key)), right.getCount(), name, left.getHoverName().getString(), 0);
        }
        // The pose is at the anvil's top-left here (the Foreground event), so the panel starts at its width.
        Draw d = new Draw(e.getGuiGraphics(), s.getXSize(), e.getMouseX() - s.getGuiLeft(), e.getMouseY() - s.getGuiTop());
        ToolRecord r = record != null ? record : ToolRecord.fresh("", 0, 0, 0);
        // Nothing in the right slot and a choice waits: its cards take the panel over, unless the button asked for the stats.
        boolean waits = waiting(s) != null;
        Anvil.Kind pending = waits && !showStats ? pending(r) : null;
        boolean repair = choice == null && !result.isEmpty() && result.getDamageValue() < left.getDamageValue();
        switch (choice == null ? pending : choice.kind()) {
            case PERK, SECOND_PERK, KEEPSAKE, REROLL -> d.cards(s.getYSize(), left, family, r, choice, pending);
            case MASTERWORK -> d.masterwork(s.getYSize(), left, family, r);
            case null, default -> d.status(left, family, r, record == null, choice, repair ? result : ItemStack.EMPTY, waits ? button(true)[2] + 4 : 0);
        }
        if (waits) d.button(button(showStats), Component.translatable(showStats ? "panel.trusty.button.choices" : "panel.trusty.button.stats"));
        if (d.tooltip != null) s.setTooltipForNextRenderPass(d.tooltip);
    }

    /** The choice that waits for this piece: a milestone (the perk, a keepsake offer) or a Masterwork's second perk. */
    private static Anvil.Kind pending(ToolRecord r) {
        return switch (Tools.milestone(r)) {
            case "perk" -> Anvil.Kind.PERK;
            case "keepsake", "second_keepsake" -> Anvil.Kind.KEEPSAKE;
            default -> r.story().masterwork().equals(ToolRecord.Story.MASTERWORK_OPEN) && !r.perk().isEmpty() ? Anvil.Kind.SECOND_PERK : null;
        };
    }

    /** Drawing at the panel's origin, with the mouse in the same coordinates; the hovered thing's tooltip, if any. */
    private static final class Draw {
        final GuiGraphics g;
        final Font font = Minecraft.getInstance().font;
        final int x0, mx, my;
        List<FormattedCharSequence> tooltip;

        Draw(GuiGraphics g, int x0, int mx, int my) {
            this.g = g;
            this.x0 = x0;
            this.mx = mx;
            this.my = my;
        }

        void text(Component c, int x, int y, int colour, int maxWidth) {
            FormattedText cut = font.width(c) <= maxWidth ? c : FormattedText.composite(font.substrByWidth(c, maxWidth - font.width("...")), FormattedText.of("..."));
            g.drawString(font, Language.getInstance().getVisualOrder(cut), x0 + x, y, colour, true);
        }

        void line(Component c, int y, int colour) {
            text(c, PAD, y, colour, WIDTH - 2 * PAD);
        }

        boolean hover(int x, int y, int w, int h) {
            return mx >= x0 + x && mx < x0 + x + w && my >= y && my < y + h;
        }

        void tip(Component... lines) {
            tooltip = new ArrayList<>();
            for (Component c : lines) tooltip.addAll(font.split(c, 200));
        }

        /** An item in a slot frame, its count drawn; hovering it shows `tip`. */
        void slot(ItemStack stack, int x, int y, Component tip) {
            g.blitSprite(SLOT, x0 + x, y, 18, 18);
            if (stack.isEmpty()) return;
            g.renderItem(stack, x0 + x + 1, y + 1);
            g.renderItemDecorations(font, stack, x0 + x + 1, y + 1);
            if (tip != null && hover(x, y, 18, 18)) tip(stack.getHoverName().copy().withStyle(ChatFormatting.WHITE), tip);
        }

        void button(int[] b, Component label) {
            boolean over = hover(b[0], b[1], b[2], b[3]);
            g.fill(x0 + b[0], b[1], x0 + b[0] + b[2], b[1] + b[3], 0xFF000000 | (over ? TITLE : LABEL));
            g.fill(x0 + b[0] + 1, b[1] + 1, x0 + b[0] + b[2] - 1, b[1] + b[3] - 1, over ? 0xFF4A4A4A : 0xFF2E2E2E);
            g.drawString(font, label, x0 + b[0] + 3, b[1] + 2, over ? TITLE : TEXT, false);
        }

        /** Over items, which sit at z 150 and more. */
        void dim(int x, int y, int w, int h) {
            g.pose().pushPose();
            g.pose().translate(0, 0, 300);
            g.fill(x0 + x, y, x0 + x + w, y + h, 0xA0262626);
            g.pose().popPose();
        }

        /** Level, XP, stats, perks, Honed's edge, and what the material does (rank, respec, engraving) or, with none, what
         *  else the piece takes. As tall as it needs. */
        void status(ItemStack left, Family family, ToolRecord r, boolean fresh, Anvil.Choice c, ItemStack repaired, int reserve) {
            Anvil.Kind kind = c == null ? null : c.kind();
            List<Stat> stats = Stat.of(family);
            List<Component> owned = owned(r);
            List<Component> honed = honed(left, family, repaired);
            List<Component> engravings = kind == Anvil.Kind.ENGRAVE || kind == Anvil.Kind.CLEAR_ENGRAVING ? engravings(r, c) : List.of();
            List<Component> footer = footer(r, fresh, c);
            List<Accept> accepts = c == null ? accepts(family, r, fresh) : List.of();
            // A level 10 piece that isn't a Masterwork yet: offered on a card of its own (not a milestone, XP doesn't wait).
            boolean masterwork = c == null && !fresh && !r.masterwork() && Tools.level(r) >= Rules.MAX_LEVEL
                && Config.material("masterwork") != net.minecraft.world.item.Items.AIR;
            int perRow = (WIDTH - 2 * PAD) / ROW, acceptRows = (accepts.size() + perRow - 1) / perRow;
            int height = 6 + 10 + 10 + 9 + stats.size() * ROW + 3 + 10 * (owned.size() + engravings.size() + honed.size() + footer.size())
                + (masterwork ? CARD_HEIGHT + 3 : 0) + (accepts.isEmpty() ? 0 : 2 + acceptRows * ROW) + 4;
            g.blitSprite(PANEL, x0, 0, WIDTH, height);

            int y = 6;
            text(TrustyClient.named(left.getHoverName().copy(), r), PAD, y, TEXT, WIDTH - 2 * PAD - reserve); // room for the button
            y += 10;
            int level = Tools.level(r);
            double progress = Rules.progress(r.xp(), Config.LEVEL_COST, Config.STARS);
            Component percent = Component.literal((int) Math.floor(progress * 100) + "%");
            line(Component.translatable("tooltip.trusty.level", level), y, TITLE);
            text(percent, WIDTH - PAD - font.width(percent), y, LABEL, WIDTH);
            y += 10;
            bar(g, x0 + PAD, y, WIDTH - 2 * PAD, progress, !Tools.milestone(r).isEmpty());
            y += 9;
            for (Stat s : stats) {
                statRow(s, r, y, kind == Anvil.Kind.RANK && c.id().equals(s.id()), kind == Anvil.Kind.RESPEC, Tools.maxRank(r), false);
                y += ROW;
            }
            y += 3;
            for (Component o : owned) {
                line(o, y, OWNED);
                y += 10;
            }
            for (Component l : engravings) {
                line(l, y, LABEL);
                y += 10;
            }
            for (Component h : honed) {
                line(h, y, LABEL);
                y += 10;
            }
            for (Component f : footer) {
                line(f, y, YELLOW);
                y += 10;
            }
            if (masterwork) {
                y += 1;
                g.blitSprite(CARD, x0 + PAD, y, WIDTH - 2 * PAD, CARD_HEIGHT);
                slot(new ItemStack(Config.material("masterwork")), PAD + 4, y + (CARD_HEIGHT - 18) / 2,
                    Component.translatable("panel.trusty.buys.masterwork", Config.MASTERWORK_LEVELS).withStyle(ChatFormatting.GRAY));
                text(Component.translatable("panel.trusty.masterwork_title"), PAD + 27, y + 5, PURPLE, WIDTH - 2 * PAD - 31);
                text(Component.translatable("panel.trusty.masterwork_perk"), PAD + 27, y + 16, LABEL, WIDTH - 2 * PAD - 31);
                text(Component.translatable("panel.trusty.masterwork_rank", Tools.maxRank(r) + 1), PAD + 27, y + 26, LABEL, WIDTH - 2 * PAD - 31);
                y += CARD_HEIGHT + 2;
            }
            if (!accepts.isEmpty()) {
                y += 2;
                for (int i = 0; i < accepts.size(); i++) {
                    Accept a = accepts.get(i);
                    slot(new ItemStack(a.item(), a.count()), PAD + (i % perRow) * ROW, y + (i / perRow) * ROW, a.does());
                }
            }
        }

        /** A stat: the material that buys its next rank (in a slot), its total, and its rank pips. */
        void statRow(Stat s, ToolRecord r, int y, boolean buying, boolean respec, int max, boolean masterworkPreview) {
            int rank = Tools.rank(r, s);
            Item next = rank < max ? Config.statMaterial(s, rank + 1) : null;
            slot(next == null ? ItemStack.EMPTY : new ItemStack(next, Config.RANK_ITEMS), PAD, y,
                Component.translatable("panel.trusty.buys.rank", Component.translatable("stat.trusty." + s.id()), rank + 1, Config.RANK_LEVELS)
                    .withStyle(ChatFormatting.GRAY));
            int shown = respec ? 0 : buying ? rank + 1 : rank;
            int pipsX = WIDTH - PAD - (max * 6 - 1);
            text(TrustyClient.total(s, shown, r).copy(), PAD + 22, y + 5, buying ? GREEN : respec ? DIM : STAT, pipsX - 4 - (PAD + 22));
            for (int i = 0; i < max; i++) {
                ResourceLocation pip = buying && i == rank ? PIP_NEW : i < shown ? PIP_FILLED : masterworkPreview && i == max - 1 ? PIP_MASTER : PIP;
                g.blitSprite(pip, x0 + pipsX + i * 6, y + 6, 5, 5);
            }
        }

        List<Component> owned(ToolRecord r) {
            List<Component> out = new ArrayList<>();
            if (!r.perk().isEmpty()) out.add(Component.translatable("tooltip.trusty.perk", perk(r.perk())));
            if (r.masterwork() && !r.story().masterwork().equals(ToolRecord.Story.MASTERWORK_OPEN))
                out.add(Component.translatable("tooltip.trusty.masterwork_perk", perk(r.story().masterwork())));
            for (String k : r.keepsakes()) out.add(Component.translatable("tooltip.trusty.keepsakes", perk(k)));
            return out;
        }

        /** Honed's edge ("Edge" on tools, "Fit" on armor) and keenness, and the edge a repair here brings back. */
        List<Component> honed(ItemStack left, Family family, ItemStack repaired) {
            if (!HONED || family == Family.ELYTRA) return List.of();
            List<Component> out = new ArrayList<>();
            int edge = honedValue(left, "edge", 100), after = repaired.isEmpty() ? edge : honedValue(repaired, "edge", 100);
            String key = family.armor() ? "panel.trusty.fit" : "panel.trusty.edge";
            if (edge < 100 || after != edge) {
                MutableComponent c = Component.translatable(key, edge);
                if (after != edge) c.append(Component.literal(" → " + after + "%").withColor(GREEN));
                out.add(c);
            }
            int keen = honedValue(left, "keen", 0);
            if (keen > 0 && !family.armor()) out.add(Component.translatable("panel.trusty.keen", keen));
            return out;
        }

        List<Component> engravings(ToolRecord r, Anvil.Choice c) {
            List<Component> out = new ArrayList<>();
            List<String> before = r.story().engravings(), after = c.record().story().engravings();
            for (String l : before)
                out.add(Component.literal("\"" + l + "\"").withStyle(c.kind() == Anvil.Kind.CLEAR_ENGRAVING
                    ? new ChatFormatting[] {ChatFormatting.RED, ChatFormatting.STRIKETHROUGH} : new ChatFormatting[] {ChatFormatting.GRAY, ChatFormatting.ITALIC}));
            for (int i = before.size(); i < after.size(); i++)
                out.add(Component.literal("\"" + after.get(i) + "\"").withStyle(ChatFormatting.GREEN, ChatFormatting.ITALIC));
            return out;
        }

        List<Component> footer(ToolRecord r, boolean fresh, Anvil.Choice c) {
            int unspent = Tools.unspent(r);
            if (c != null && c.kind() == Anvil.Kind.RANK) return List.of(Component.translatable("panel.trusty.uses_point", unspent - 1));
            if (c != null && c.kind() == Anvil.Kind.RESPEC) return List.of(Component.translatable("panel.trusty.respec", r.spentRanks()));
            if (c != null) return List.of();
            if (fresh) return List.of(Component.translatable("panel.trusty.new_tool").withColor(LABEL));
            List<Component> out = new ArrayList<>();
            String milestone = Tools.milestone(r);
            if (!milestone.isEmpty()) out.add(Component.translatable("panel.trusty.milestone." + milestone));
            if (unspent > 0) out.add(Component.translatable("tooltip.trusty.waiting.points", unspent));
            return out;
        }

        record Accept(Item item, int count, Component does) {
        }

        /** The small things the piece takes now, with what each does: respec, reroll, engraving. Stat materials sit on
         *  the stat rows; perks, keepsakes and the Masterwork get cards of their own. */
        List<Accept> accepts(Family family, ToolRecord r, boolean fresh) {
            List<Accept> out = new ArrayList<>();
            if (fresh) return out;
            if (r.spentRanks() > 0) out.add(accept("respec", Component.translatable("panel.trusty.buys.respec", Config.RESPEC_LEVELS)));
            if (!r.keepsakes().isEmpty() || !r.offer().isEmpty())
                out.add(accept("reroll", Component.translatable("panel.trusty.buys.reroll", Config.REROLL_LEVELS)));
            if (r.story().engravings().size() < Anvil.MAX_ENGRAVINGS) out.add(accept("engrave", Component.translatable("panel.trusty.buys.engrave")));
            if (!r.story().engravings().isEmpty()) out.add(accept("clear_engraving", Component.translatable("panel.trusty.buys.clear")));
            out.removeIf(a -> a.item() == net.minecraft.world.item.Items.AIR);
            return out;
        }

        Accept accept(String key, Component does) {
            return new Accept(Config.material(key), 1, does.copy().withStyle(ChatFormatting.GRAY));
        }

        /** Perk, second perk, keepsake offer, reroll: three cards (the right-slot one outlined, the others dimmed). */
        void cards(int height, ItemStack left, Family family, ToolRecord r, Anvil.Choice c, Anvil.Kind pending) {
            g.blitSprite(PANEL, x0, 0, WIDTH, height);
            Anvil.Kind kind = c != null ? c.kind() : pending;
            String chosen = c != null ? c.id() : "";
            if (c == null) { // nothing chosen yet: a slow gold pulse round the panel
                int gold = 0x50 + (int) (0xAF * (0.5 - 0.5 * Math.cos(Util.getMillis() % 1600 / 1600.0 * 2 * Math.PI))) << 24 | TITLE;
                g.fill(x0, 0, x0 + WIDTH, 1, gold);
                g.fill(x0, height - 1, x0 + WIDTH, height, gold);
                g.fill(x0, 1, x0 + 1, height - 1, gold);
                g.fill(x0 + WIDTH - 1, 1, x0 + WIDTH, height - 1, gold);
            }
            String title;
            List<String> ids;
            Component note = null;
            switch (kind) {
                case PERK -> {
                    title = "panel.trusty.perk_title";
                    ids = Perk.of(family).stream().map(Perk::id).toList();
                }
                case SECOND_PERK -> {
                    title = "panel.trusty.second_perk_title";
                    ids = Perk.of(family).stream().map(Perk::id).toList();
                }
                case KEEPSAKE -> {
                    title = "panel.trusty.keepsake_title";
                    ids = r.offer();
                }
                default -> { // REROLL: an open offer goes, or one keepsake is forgotten for a new offer
                    title = chosen.isEmpty() ? "panel.trusty.reroll_offer_title" : "panel.trusty.forget_title";
                    ids = chosen.isEmpty() ? r.offer() : r.keepsakes();
                    if (!chosen.isEmpty()) note = Component.translatable(r.keepsakes().size() > 1 ? "panel.trusty.forget_note_choose" : "panel.trusty.forget_note");
                }
            }
            line(Component.translatable(title, Rules.PERK_LEVEL), 6, TITLE);
            if (c == null) text(Component.translatable("panel.trusty.pending_hint"), PAD, 17, LABEL, WIDTH - 2 * PAD - AnvilPanel.button(false)[2] - 4);
            else line(TrustyClient.named(left.getHoverName().copy(), r), 17, TEXT);
            int y = CARD_TOP;
            for (String id : ids) {
                Card state = kind == Anvil.Kind.REROLL
                    ? (chosen.isEmpty() ? Card.DIM : id.equals(chosen) ? Card.REMOVED : Card.NORMAL)
                    : id.equals(chosen) ? Card.SELECTED : kind == Anvil.Kind.SECOND_PERK && id.equals(r.perk()) ? Card.OWNED : c == null ? Card.NORMAL : Card.DIM;
                card(id, y, state, kind == Anvil.Kind.KEEPSAKE || kind == Anvil.Kind.REROLL ? Config.KEEPSAKE_LEVELS : Config.PERK_LEVELS);
                y += CARD_HEIGHT + CARD_GAP;
            }
            if (note != null) for (FormattedCharSequence l : font.split(note, WIDTH - 2 * PAD)) {
                g.drawString(font, l, x0 + PAD, y + 2, LABEL, true);
                y += 10;
            }
        }

        enum Card { SELECTED, NORMAL, DIM, REMOVED, OWNED }

        void card(String id, int y, Card state, int levels) {
            g.blitSprite(state == Card.SELECTED ? CARD_SELECTED : state == Card.REMOVED ? CARD_REMOVED : CARD, x0 + PAD, y, WIDTH - 2 * PAD, CARD_HEIGHT);
            g.blitSprite(SLOT, x0 + PAD + 4, y + (CARD_HEIGHT - 18) / 2, 18, 18);
            g.renderItem(new ItemStack(Config.material(id)), x0 + PAD + 5, y + (CARD_HEIGHT - 18) / 2 + 1);
            int tx = PAD + 27, width = WIDTH - PAD - 4 - tx;
            int nameColour = switch (state) {
                case SELECTED -> TITLE;
                case REMOVED -> 0xFF7070;
                case NORMAL -> TEXT;
                default -> DIM;
            };
            text(perk(id), tx, y + 5, nameColour, width);
            Component desc = state == Card.OWNED ? Component.translatable("panel.trusty.owned") : state == Card.REMOVED ? Component.translatable("panel.trusty.forgotten") : shortDesc(id);
            List<FormattedCharSequence> lines = font.split(desc, width);
            for (int i = 0; i < Math.min(2, lines.size()); i++) g.drawString(font, lines.get(i), x0 + tx, y + 16 + i * 10, state == Card.SELECTED || state == Card.NORMAL ? LABEL : DIM, true);
            if (state == Card.DIM || state == Card.OWNED) dim(PAD + 1, y + 1, WIDTH - 2 * PAD - 2, CARD_HEIGHT - 2);
            if (hover(PAD, y, WIDTH - 2 * PAD, CARD_HEIGHT))
                tip(perk(id).copy().withStyle(ChatFormatting.GOLD), Component.translatable("perk.trusty." + id + ".desc").withStyle(ChatFormatting.GRAY),
                    Component.translatable("panel.trusty.material", Config.material(id).getDescription(), levels).withStyle(ChatFormatting.DARK_GRAY));
        }

        /** A Masterwork: the second perk it opens and every stat's sixth rank. Same size as the card panels. */
        void masterwork(int height, ItemStack left, Family family, ToolRecord r) {
            g.blitSprite(PANEL_MASTERWORK, x0, 0, WIDTH, height);
            line(Component.translatable("panel.trusty.masterwork_title"), 6, PURPLE);
            line(TrustyClient.named(left.getHoverName().copy(), r), 17, TEXT);
            line(Component.translatable("panel.trusty.masterwork_perk"), 32, TEXT);
            line(Component.translatable("panel.trusty.masterwork_rank", Tools.maxRank(r) + 1), 43, TEXT);
            int y = 56;
            for (Stat s : Stat.of(family)) {
                statRow(s, r, y, false, false, Tools.maxRank(r) + 1, true);
                y += ROW;
            }
        }
    }

    private static Component perk(String id) {
        return Component.translatable("perk.trusty." + id);
    }

    private static Component shortDesc(String id) {
        String key = "perk.trusty." + id + ".short";
        return Component.translatable(Language.getInstance().has(key) ? key : "perk.trusty." + id + ".desc");
    }

    // Honed's components, looked up by name: Honed is optional.
    private static int honedValue(ItemStack stack, String path, int missing) {
        DataComponentType<?> type = BuiltInRegistries.DATA_COMPONENT_TYPE.get(ResourceLocation.fromNamespaceAndPath("honed", path));
        return type != null && stack.get(type) instanceof Integer i ? i : missing;
    }
}

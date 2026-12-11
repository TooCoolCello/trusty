package com.trusty;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.StringUtil;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.AnvilUpdateEvent;
import net.neoforged.neoforge.event.entity.player.AnvilRepairEvent;

/**
 * Spending at the anvil: tool or armor piece in the left slot, a material in the right. The material says what it buys: a stat rank,
 * the family perk, an offered keepsake, a respec (amethyst), a keepsake reroll (Echoing Breath), or an engraving (Glow
 * Ink Sac carves the name-box text, Ink Sac clears). A Dragon Scale makes a level 10 piece a Masterwork: then a second
 * family perk (its own material) and a sixth rank of every stat. Works with Easy
 * Anvils, whose anvil runs vanilla's AnvilMenu.createResult and so this event. Anything the tool can be repaired with
 * is left to the repair. The client's anvil panel (AnvilPanel) asks choose() too, so it shows what the server will do.
 */
public final class Anvil {
    /** What a material does to the piece. */
    public enum Kind { RANK, PERK, SECOND_PERK, KEEPSAKE, MASTERWORK, RESPEC, REROLL, ENGRAVE, CLEAR_ENGRAVING }

    /**
     * @param id the stat or perk bought; for REROLL the keepsake forgotten ("" when an open offer is rerolled)
     * @param keepName the name box holds a choice (engraving text, a keepsake's name), not a new name for the tool
     */
    public record Choice(Kind kind, String id, ToolRecord record, int levels, int items, boolean keepName) {
    }

    static final int MAX_ENGRAVINGS = 2;

    private Anvil() {
    }

    static void register() {
        NeoForge.EVENT_BUS.addListener(AnvilUpdateEvent.class, Anvil::update);
        NeoForge.EVENT_BUS.addListener(AnvilRepairEvent.class, Anvil::taken);
    }

    // The output is taken: what the record gained over the left slot's names the advancement.
    private static void taken(AnvilRepairEvent e) {
        ToolRecord before = Tools.get(e.getLeft()), after = Tools.get(e.getOutput());
        if (before == null || after == null) return;
        if (after.spentRanks() > before.spentRanks()) Trusty.grant(e.getEntity(), "point");
        if (before.perk().isEmpty() && !after.perk().isEmpty()) Trusty.grant(e.getEntity(), "perk");
        if (after.keepsakes().size() > before.keepsakes().size()) Trusty.grant(e.getEntity(), "keepsake");
        if (after.masterwork() && !before.masterwork()) Trusty.grant(e.getEntity(), "masterwork");
    }

    private static void update(AnvilUpdateEvent e) {
        ItemStack left = e.getLeft(), right = e.getRight();
        Family family = Family.of(left);
        ToolRecord r = family == null ? null : Tools.get(left);
        if (r == null || right.isEmpty() || left.getItem().isValidRepairItem(left, right)) return;
        long day = e.getPlayer().level().getDayTime() / 24_000L;
        Choice c = choose(family, r, key -> right.is(Config.material(key)), right.getCount(), e.getName(), left.getHoverName().getString(), day);
        if (c == null) return;
        ItemStack out = left.copy();
        out.set(Trusty.RECORD.get(), c.record());
        if (!c.keepName()) rename(out, e.getName());
        e.setOutput(out);
        e.setCost(c.levels());
        e.setMaterialCost(c.items());
    }

    /**
     * What the right-slot material would do to this record, or null for nothing.
     *
     * @param is whether the material is the one named by a "materials" key of config/trusty.json ("sugar" is a perk id,
     *           "speed_2" a stat tier, "respec", "reroll", "engrave", "clear_engraving", "masterwork")
     * @param count how many of it lie in the slot
     * @param name the name box's text; currentName the tool's own name (a box still showing it holds no new text)
     */
    public static Choice choose(Family family, ToolRecord r, Predicate<String> is, int count, String name, String currentName, long day) {
        // Engraving: the text typed in the name box (not a new name) is carved under the name; ink clears all lines.
        List<String> engraved = r.story().engravings();
        if (is.test("engrave") && engraved.size() < MAX_ENGRAVINGS && name != null && !name.equals(currentName)) {
            String text = ChatFormatting.stripFormatting(name).strip();
            if (text.isEmpty()) return null;
            List<String> lines = new ArrayList<>(engraved);
            lines.add(text.substring(0, Math.min(text.length(), Config.ENGRAVING_LENGTH)));
            return new Choice(Kind.ENGRAVE, "", r.withStory(r.story().withEngravings(lines)), 1, 1, true);
        }
        if (is.test("clear_engraving") && !engraved.isEmpty())
            return new Choice(Kind.CLEAR_ENGRAVING, "", r.withStory(r.story().withEngravings(List.of())), 1, 1, false);
        if (is.test("reroll")) return reroll(r, family, currentName.equals(name) ? null : name);
        if (is.test("respec") && r.spentRanks() > 0)
            return new Choice(Kind.RESPEC, "", r.withRanks(Map.of()), Config.RESPEC_LEVELS, 1, false);
        for (String id : r.offer()) {
            if (!is.test(id)) continue;
            List<String> keepsakes = new ArrayList<>(r.keepsakes());
            keepsakes.add(id);
            return new Choice(Kind.KEEPSAKE, id, Tools.openOffers(r.withKeepsakes(keepsakes, List.of(), r.rolls()), family), Config.KEEPSAKE_LEVELS, 1, false);
        }
        if (is.test("masterwork") && !r.masterwork() && Tools.level(r) >= Rules.MAX_LEVEL)
            return new Choice(Kind.MASTERWORK, "", r.withStory(r.story().withMasterwork(ToolRecord.Story.MASTERWORK_OPEN)).withDeed("masterwork/made", day),
                Config.MASTERWORK_LEVELS, 1, false);
        if (r.perk().isEmpty() && Tools.level(r) >= Rules.PERK_LEVEL)
            for (Perk p : Perk.of(family)) if (is.test(p.id())) return new Choice(Kind.PERK, p.id(), r.withPerk(p.id()), Config.PERK_LEVELS, 1, false);
        // A Masterwork's second perk: one of the family's other two, bought like the first.
        if (r.story().masterwork().equals(ToolRecord.Story.MASTERWORK_OPEN) && !r.perk().isEmpty())
            for (Perk p : Perk.of(family))
                if (!p.id().equals(r.perk()) && is.test(p.id()))
                    return new Choice(Kind.SECOND_PERK, p.id(), r.withStory(r.story().withMasterwork(p.id())), Config.PERK_LEVELS, 1, false);
        if (Tools.unspent(r) > 0 && count >= Config.RANK_ITEMS)
            for (Stat s : Stat.of(family))
                if (r.rank(s.id()) < Tools.maxRank(r) && is.test(Config.statKey(s, r.rank(s.id()) + 1)))
                    return new Choice(Kind.RANK, s.id(), r.withRank(s.id(), r.rank(s.id()) + 1), Config.RANK_LEVELS, Config.RANK_ITEMS, false);
        return null;
    }

    // An open offer: 3 new ones. Otherwise a keepsake goes and its slot gets a new offer: the one whose name is typed in
    // the name box (that text is a choice, not a new name for the tool; the name already there doesn't count), else the
    // newer one. The offer never brings back the one just forgotten.
    private static Choice reroll(ToolRecord r, Family family, String name) {
        Perk typed = name == null ? null : Perk.named(name);
        if (!r.offer().isEmpty())
            return new Choice(Kind.REROLL, "", Tools.reroll(r, family, r.keepsakes(), r.keepsakes()), Config.REROLL_LEVELS, 1, typed != null);
        if (r.keepsakes().isEmpty()) return null;
        boolean chosen = typed != null && r.keepsakes().contains(typed.id());
        String forget = chosen ? typed.id() : r.keepsakes().getLast();
        List<String> keep = new ArrayList<>(r.keepsakes());
        keep.remove(forget);
        List<String> exclude = new ArrayList<>(keep);
        exclude.add(forget);
        return new Choice(Kind.REROLL, forget, Tools.reroll(r, family, keep, exclude), Config.REROLL_LEVELS, 1, chosen);
    }

    // Vanilla's rename rule (AnvilMenu.createResult), which the event result skips.
    private static void rename(ItemStack out, String name) {
        if (name != null && !StringUtil.isBlank(name)) {
            if (!name.equals(out.getHoverName().getString())) out.set(DataComponents.CUSTOM_NAME, Component.literal(name));
        } else {
            out.remove(DataComponents.CUSTOM_NAME);
        }
    }
}

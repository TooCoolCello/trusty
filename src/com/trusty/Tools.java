package com.trusty;

import java.util.Collection;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/** Reading a tool or armor piece: its record, level, stars, perks and broken state; and the two durability rules
 *  (Sturdy, never fully breaking) that the wear mixins call. */
public final class Tools {
    private Tools() {
    }

    public static ToolRecord get(ItemStack stack) {
        return stack.get(Trusty.RECORD.get());
    }

    public static int level(ToolRecord r) {
        return Rules.level(r.xp(), Config.LEVEL_COST);
    }

    public static int stars(ToolRecord r) {
        return Rules.stars(r.xp(), Config.STARS);
    }

    public static int unspent(ToolRecord r) {
        return Rules.unspent(level(r), stars(r), r.spentRanks());
    }

    /** The milestone waiting at the anvil ("perk", "keepsake", "second_keepsake") or "" (Rules.milestone). */
    public static String milestone(ToolRecord r) {
        return Rules.milestone(level(r), !r.perk().isEmpty(), r.keepsakes().size(), !r.offer().isEmpty());
    }

    /** A milestone waits that its owner hasn't hovered yet: the slot shows a "!". */
    public static boolean unseen(ToolRecord r) {
        String m = milestone(r);
        return !m.isEmpty() && !m.equals(r.story().seen());
    }

    /** Ranks a stat can reach: one more on a Masterwork. */
    public static int maxRank(ToolRecord r) {
        return Config.MAX_RANK + (r.masterwork() ? 1 : 0);
    }

    /** A stat's rank as it works now (a config that lowered max_rank caps ranks bought before). */
    public static int rank(ToolRecord r, Stat stat) {
        return Math.min(r.rank(stat.id()), maxRank(r));
    }

    public static boolean has(ItemStack stack, Perk perk) {
        ToolRecord r = stack.isEmpty() ? null : get(stack);
        return r != null && r.has(perk.id());
    }

    /** Down to its last point of durability: where Trusty (and Melded, for its own tools) stops a tool wearing out. */
    public static boolean broken(ItemStack stack) {
        return stack.isDamageableItem() && stack.getMaxDamage() > 1 && stack.getDamageValue() >= stack.getMaxDamage() - 1
            && Family.of(stack) != null;
    }

    /** Damage a tool may take: never past its last point, so it goes broken instead of vanishing. */
    public static int keepWhole(ItemStack stack, int damage) {
        return Family.of(stack) != null ? Math.min(damage, stack.getMaxDamage() - 1) : damage;
    }

    /** Wear after Sturdy: every point has its own chance to be skipped. Skipped points add to the tool's "saved" count. */
    public static int sturdy(ItemStack stack, int damage) {
        ToolRecord r = damage > 0 ? get(stack) : null;
        int rank = r == null ? 0 : r.rank(Stat.STURDY.id());
        if (rank == 0) return damage;
        int left = Rules.sturdy(damage, rank * Config.STURDY, ThreadLocalRandom.current());
        if (left < damage) stack.set(Trusty.RECORD.get(), r.withSaved(damage - left));
        return left;
    }

    /** Keepsakes the tool may hold now: one from level 10, two from the last star. */
    static int keepsakeSlots(ToolRecord r) {
        if (level(r) < Rules.MAX_LEVEL) return 0;
        return stars(r) >= Config.STARS.length ? 2 : 1;
    }

    /** The record with a keepsake offer opened if a slot is free and none is open yet. */
    static ToolRecord openOffers(ToolRecord r, Family family) {
        if (!r.offer().isEmpty() || r.keepsakes().size() >= keepsakeSlots(r)) return r;
        return reroll(r, family, r.keepsakes(), r.keepsakes());
    }

    /** A new offer of 3 from the family's pool (tools, armor, elytra), never one of `exclude`; it keeps `keep`. */
    static ToolRecord reroll(ToolRecord r, Family family, List<String> keep, Collection<String> exclude) {
        return r.withKeepsakes(keep, Rules.offer(r.seed(), r.rolls(), Perk.keepsakeIds(family), exclude, 3), r.rolls() + 1);
    }

    /** A perk at work on what the entity wears: a family perk on the piece in its slot, a keepsake on any piece. Broken
     *  pieces do nothing. */
    public static boolean wears(LivingEntity entity, Perk perk) {
        for (Family f : Family.values()) {
            if (!f.armor() || perk.family != null && perk.family != f) continue;
            ItemStack piece = entity.getItemBySlot(f.slot);
            if (has(piece, perk) && !broken(piece)) return true;
        }
        return false;
    }

    /** Tireless: held, or worn. */
    public static boolean tireless(Player player) {
        return has(player.getMainHandItem(), Perk.TIRELESS) || wears(player, Perk.TIRELESS);
    }
}

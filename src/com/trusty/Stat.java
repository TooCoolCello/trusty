package com.trusty;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** What a stat point buys. Max 5 ranks each (config); a tool or armor piece only offers the stats of its family.
 *  Bonuses: Bonuses. */
public enum Stat {
    SPEED(new String[] {"minecraft:redstone", "minecraft:glowstone_dust", "minecraft:popped_chorus_fruit"}, Family.DIGGER, Family.AXE, Family.HOE),
    REACH(new String[] {"minecraft:ender_pearl", "minecraft:ghast_tear", "minecraft:end_rod"}, Family.DIGGER, Family.AXE, Family.HOE, Family.BLADE),
    STURDY(new String[] {"minecraft:obsidian", "minecraft:crying_obsidian", "minecraft:shulker_shell"}, Family.values()),
    POWER(new String[] {"minecraft:gunpowder", "minecraft:quartz", "minecraft:dragon_breath"}, Family.BLADE, Family.AXE),
    SWIFTNESS(new String[] {"minecraft:feather", "minecraft:blaze_powder", "minecraft:chorus_fruit"}, Family.BLADE, Family.AXE),
    PLATING(new String[] {"minecraft:copper_ingot", "minecraft:gilded_blackstone", "minecraft:purpur_block"}, Family.HELMET, Family.CHESTPLATE, Family.LEGGINGS, Family.BOOTS),
    BREATH(new String[] {"minecraft:kelp", "minecraft:warped_fungus", "minecraft:chorus_flower"}, Family.HELMET),
    TOUGHNESS(new String[] {"minecraft:brick", "minecraft:nether_brick", "minecraft:end_stone_bricks"}, Family.CHESTPLATE),
    STEADINESS(new String[] {"minecraft:slime_ball", "minecraft:magma_cream", "minecraft:end_stone"}, Family.LEGGINGS),
    SPRING(new String[] {"minecraft:rabbit_hide", "minecraft:twisting_vines", "minecraft:chorus_fruit"}, Family.BOOTS),
    STRIDE(new String[] {"minecraft:sugar", "minecraft:blaze_powder", "minecraft:popped_chorus_fruit"}, Family.BOOTS),
    GLIDE(new String[] {"minecraft:feather", "minecraft:ghast_tear", "minecraft:chorus_flower"}, Family.ELYTRA),
    THRUST(new String[] {"minecraft:gunpowder", "minecraft:blaze_powder", "minecraft:dragon_breath"}, Family.ELYTRA);

    /** The anvil materials by tier (Rules.materialTier: ranks 1-2, 3-4, 5 by default), so the last ranks ask for a trip
     *  to the Nether and then the End; config/trusty.json "materials" can name others ("speed", "speed_2", "speed_3").
     *  Never a vanilla repair material, so repairing at the anvil still works (Anvil skips anything the item can be
     *  repaired with anyway). Unique only within a family: the anvil looks at the piece's own family's stats. */
    final String[] defaultMaterials;
    private final Set<Family> families;

    Stat(String[] defaultMaterials, Family... families) {
        this.defaultMaterials = defaultMaterials;
        this.families = EnumSet.of(families[0], families);
    }

    /** The "materials" key of a tier: "speed", "speed_2", "speed_3". */
    public String materialKey(int tier) {
        return tier == 0 ? id() : id() + "_" + (tier + 1);
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public boolean fits(Family family) {
        return families.contains(family);
    }

    public static List<Stat> of(Family family) {
        List<Stat> out = new ArrayList<>();
        for (Stat s : values()) if (s.fits(family)) out.add(s);
        return out;
    }
}

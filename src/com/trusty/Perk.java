package com.trusty;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Level 5 family perks (pick 1 of the 3 of the tool's or armor piece's family) and level 10 keepsakes (family null;
 * pick 1 of 3 offered at random, a second one at three stars). What they do: Bonuses (both sides), PerkEvents and
 * ArmorEvents (server), ArmorClient (Danger Sense, Guard, Headlamp), ElytraFlight (Slipstream, Updraft; Crash Pad is in
 * ArmorEvents). A Masterwork takes a second perk of its family (ToolRecord.Story.masterwork).
 */
public enum Perk {
    STEADY_FOOTING(Family.DIGGER, "minecraft:phantom_membrane"),
    PROSPECTOR(Family.DIGGER, "minecraft:raw_gold"),
    MOMENTUM(Family.DIGGER, "minecraft:sugar"),
    LEAF_CUTTER(Family.AXE, "minecraft:shears"),
    CARPENTER(Family.AXE, "minecraft:honeycomb"),
    CLEAVE(Family.AXE, "minecraft:flint"),
    WIDE_FURROW(Family.HOE, "minecraft:hay_block"),
    SOWER(Family.HOE, "minecraft:wheat_seeds"),
    FERTILE_TOUCH(Family.HOE, "minecraft:bone_block"),
    RIPOSTE(Family.BLADE, "minecraft:shield"),
    VIGOR(Family.BLADE, "minecraft:glistering_melon_slice"),
    DISENGAGE(Family.BLADE, "minecraft:rabbit_foot"),
    HARD_HAT(Family.HELMET, "minecraft:pointed_dripstone"),
    HEADLAMP(Family.HELMET, "minecraft:glow_berries"),
    DANGER_SENSE(Family.HELMET, "minecraft:spider_eye"),
    GUARD(Family.CHESTPLATE, "minecraft:armadillo_scute"),
    BRACING(Family.CHESTPLATE, "minecraft:shield"),
    EMBER_LINING(Family.CHESTPLATE, "minecraft:magma_cream"),
    QUIET_STRIDE(Family.LEGGINGS, "minecraft:white_wool"),
    SURE_FOOTED(Family.LEGGINGS, "minecraft:packed_ice"),
    CLIMBER(Family.LEGGINGS, "minecraft:ladder"),
    SOFT_LANDING(Family.BOOTS, "minecraft:hay_block"),
    TRAILBLAZER(Family.BOOTS, "minecraft:compass"),
    LIGHT_STEP(Family.BOOTS, "minecraft:rabbit_foot"),
    TAILWIND(Family.ELYTRA, "minecraft:wind_charge"), // shown as Slipstream; the id "tailwind" stays for saved items
    UPDRAFT(Family.ELYTRA, "minecraft:campfire"),
    CRASH_PAD(Family.ELYTRA, "minecraft:slime_block"),
    BOUND(true, true, "minecraft:lead"),
    EVERLASTING(true, true, "minecraft:netherite_scrap"),
    MENTOR(true, true, "minecraft:book"),
    VETERAN(false, false, "minecraft:experience_bottle"),
    UNSHAKEN(true, true, "minecraft:totem_of_undying"),
    TIRELESS(true, false, "minecraft:golden_carrot"),
    QUICKDRAW(false, false, "minecraft:blaze_rod");

    /** Null for a keepsake. */
    public final Family family;
    /** A keepsake armor can take too (Veteran and Quickdraw are about mining and swinging). */
    final boolean forArmor;
    /** A keepsake an elytra can take (Tireless saves nothing: flying costs no hunger). */
    final boolean forElytra;
    final String defaultMaterial;

    Perk(Family family, String defaultMaterial) {
        this.family = family;
        this.forArmor = false;
        this.forElytra = false;
        this.defaultMaterial = defaultMaterial;
    }

    Perk(boolean forArmor, boolean forElytra, String defaultMaterial) {
        this.family = null;
        this.forArmor = forArmor;
        this.forElytra = forElytra;
        this.defaultMaterial = defaultMaterial;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** The perk a player means by this text: its id or its name, any case ("Bound", "steady footing"). */
    public static Perk named(String text) {
        String key = text.trim().replace(' ', '_').replace('-', '_');
        for (Perk p : values()) if (p.name().equalsIgnoreCase(key)) return p;
        return null;
    }

    public static Perk byId(String id) {
        for (Perk p : values()) if (p.id().equals(id)) return p;
        return null;
    }

    public static List<Perk> of(Family family) {
        List<Perk> out = new ArrayList<>();
        for (Perk p : values()) if (p.family == family && family != null) out.add(p);
        return out;
    }

    /** The keepsakes a tool, an armor piece or an elytra of this family can be offered. */
    public static List<String> keepsakeIds(Family family) {
        List<String> out = new ArrayList<>();
        for (Perk p : values())
            if (p.family == null && (family == Family.ELYTRA ? p.forElytra : !family.armor() || p.forArmor)) out.add(p.id());
        return out;
    }
}

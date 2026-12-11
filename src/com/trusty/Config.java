package com.trusty;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.neoforged.fml.loading.FMLPaths;
import org.slf4j.LoggerFactory;

/** config/trusty.json, read once on first use; a missing file or key keeps the default. */
final class Config {
    static final double XP_PER_BLOCK, XP_PER_ORE, XP_PER_DAMAGE, XP_PER_TOOL_ACTION, XP_VEIN_SHARE, MENTOR_BONUS, VETERAN_BONUS;
    /** Armor: XP per point of damage it absorbed (split between the pieces worn), and per weathering check (20 s). */
    static final double XP_PER_ABSORBED, XP_WEATHERING;
    /** Elytra: XP per block flown. */
    static final double XP_PER_FLOWN;
    static final int LEVEL_COST, REPEAT_WINDOW, ENGRAVING_LENGTH;
    /** Tell the whole server when a tool reaches level 10, its third star, or slays a boss. */
    static final boolean ANNOUNCE;
    static final long[] STARS;
    static final double SPEED, REACH, STURDY, POWER, SWIFTNESS, PLATING, BREATH, TOUGHNESS, STEADINESS, SPRING, STRIDE, GLIDE, THRUST;
    static final int MAX_RANK, RANK_ITEMS, RANK_LEVELS, PERK_LEVELS, KEEPSAKE_LEVELS, RESPEC_LEVELS, REROLL_LEVELS, MASTERWORK_LEVELS;
    /** First rank of each stat material tier (Rules.materialTier); default 1, 3, 5. */
    static final int[] MATERIAL_TIERS;
    /** Anvil materials by stat/perk id, plus "respec". */
    private static final Map<String, String> MATERIALS = new HashMap<>();

    static {
        JsonObject json = new JsonObject();
        Path file = null;
        try {
            file = FMLPaths.CONFIGDIR.get().resolve("trusty.json");
        } catch (LinkageError e) {
            // Off the game (test/TrustyCheck.java): no FML, the defaults.
        }
        if (file != null && Files.isRegularFile(file)) try {
            json = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
        } catch (IOException | RuntimeException e) {
            LoggerFactory.getLogger(Config.class).warn("Trusty: couldn't read {}, using the defaults", file, e);
        }
        XP_PER_BLOCK = num(json, "xp_per_block", 1);
        XP_PER_ORE = num(json, "xp_per_ore", 3);
        XP_PER_DAMAGE = num(json, "xp_per_damage", 0.5);
        XP_PER_TOOL_ACTION = num(json, "xp_per_tool_action", 1);
        XP_VEIN_SHARE = num(json, "xp_vein_share", 0.25);
        XP_PER_ABSORBED = num(json, "xp_per_absorbed", 10);
        XP_WEATHERING = num(json, "xp_weathering", 4);
        XP_PER_FLOWN = num(json, "xp_per_flown_block", 0.025);
        REPEAT_WINDOW = (int) num(json, "repeat_window_ticks", 600);
        ENGRAVING_LENGTH = Math.max(1, (int) num(json, "engraving_length", 40));
        ANNOUNCE = !json.has("announce") || json.get("announce").getAsBoolean();
        MENTOR_BONUS = num(json, "mentor_bonus", 0.25);
        VETERAN_BONUS = num(json, "veteran_bonus", 0.25);
        LEVEL_COST = Math.max(1, (int) num(json, "level_cost", 250));
        long[] stars = {25_000, 40_000, 60_000};
        if (json.get("stars") instanceof JsonElement e && e.isJsonArray() && e.getAsJsonArray().size() == 3) try {
            for (int i = 0; i < 3; i++) stars[i] = e.getAsJsonArray().get(i).getAsLong();
        } catch (RuntimeException ignored) {
        }
        STARS = stars;
        SPEED = num(json, "speed_per_rank", 0.04);
        REACH = num(json, "reach_per_rank", 0.2);
        STURDY = num(json, "sturdy_per_rank", 0.05);
        POWER = num(json, "power_per_rank", 0.04);
        SWIFTNESS = num(json, "swiftness_per_rank", 0.04);
        PLATING = num(json, "plating_per_rank", 0.25);
        BREATH = num(json, "breath_per_rank", 0.2);
        TOUGHNESS = num(json, "toughness_per_rank", 0.5);
        STEADINESS = num(json, "steadiness_per_rank", 0.04);
        SPRING = num(json, "spring_per_rank", 0.5);
        STRIDE = num(json, "stride_per_rank", 0.02);
        GLIDE = num(json, "glide_per_rank", 0.05);
        THRUST = num(json, "thrust_per_rank", 0.1);
        MAX_RANK = (int) num(json, "max_rank", 5);
        RANK_ITEMS = Math.max(1, (int) num(json, "rank_items", 2));
        // The anvil hands out nothing that costs 0 levels, hence at least 1.
        RANK_LEVELS = Math.max(1, (int) num(json, "rank_levels", 3));
        PERK_LEVELS = Math.max(1, (int) num(json, "perk_levels", 5));
        KEEPSAKE_LEVELS = Math.max(1, (int) num(json, "keepsake_levels", 10));
        RESPEC_LEVELS = Math.max(1, (int) num(json, "respec_levels", 1));
        REROLL_LEVELS = Math.max(1, (int) num(json, "reroll_levels", 10));
        MASTERWORK_LEVELS = Math.max(1, (int) num(json, "masterwork_levels", 20));
        int[] tiers = {1, 3, 5};
        if (json.get("material_tiers") instanceof JsonElement e && e.isJsonArray() && !e.getAsJsonArray().isEmpty()) try {
            int[] read = new int[e.getAsJsonArray().size()];
            for (int i = 0; i < read.length; i++) read[i] = e.getAsJsonArray().get(i).getAsInt();
            tiers = read;
        } catch (RuntimeException ignored) {
        }
        MATERIAL_TIERS = tiers;
        for (Stat s : Stat.values())
            for (int t = 0; t < s.defaultMaterials.length; t++) MATERIALS.put(s.materialKey(t), s.defaultMaterials[t]);
        for (Perk p : Perk.values()) MATERIALS.put(p.id(), p.defaultMaterial);
        MATERIALS.put("respec", "minecraft:amethyst_shard");
        MATERIALS.put("engrave", "minecraft:glow_ink_sac");
        MATERIALS.put("clear_engraving", "minecraft:ink_sac");
        MATERIALS.put("masterwork", "trusty:dragon_scale");
        MATERIALS.put("reroll", "trusty:echoing_breath");
        if (json.get("materials") instanceof JsonElement m && m.isJsonObject())
            for (var e : m.getAsJsonObject().entrySet()) if (e.getValue().isJsonPrimitive()) MATERIALS.put(e.getKey(), e.getValue().getAsString());
    }

    private Config() {
    }

    private static double num(JsonObject json, String key, double fallback) {
        try {
            return json.has(key) ? json.get(key).getAsDouble() : fallback;
        } catch (RuntimeException e) {
            return fallback;
        }
    }

    /** The material that buys this rank of a stat (a Masterwork's sixth rank: the last tier's, the End's). */
    static Item statMaterial(Stat stat, int rank) {
        return material(statKey(stat, rank));
    }

    /** The "materials" key of the material that buys this rank of a stat. */
    static String statKey(Stat stat, int rank) {
        return stat.materialKey(Math.min(Rules.materialTier(rank, MATERIAL_TIERS), stat.defaultMaterials.length - 1));
    }

    /** The anvil material for a stat/perk id or "respec"; air (matches nothing) if the id is no item. */
    static Item material(String key) {
        ResourceLocation id = ResourceLocation.tryParse(MATERIALS.getOrDefault(key, ""));
        return id == null ? Items.AIR : BuiltInRegistries.ITEM.get(id);
    }
}

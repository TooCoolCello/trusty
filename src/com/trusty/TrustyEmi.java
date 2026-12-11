package com.trusty;

import dev.emi.emi.api.EmiEntrypoint;
import dev.emi.emi.api.EmiPlugin;
import dev.emi.emi.api.EmiRegistry;
import dev.emi.emi.api.recipe.EmiInfoRecipe;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/**
 * EMI info pages: how tools, armor and elytras level, what each family can buy, the keepsakes, Masterworks, and the anvil's other uses. They hang on
 * the tools and on every anvil material, so looking up a Lead or a Glow Ink Sac shows what it does here. EMI finds this
 * class by its annotation and only when EMI is installed; nothing else refers to it.
 */
@EmiEntrypoint
public final class TrustyEmi implements EmiPlugin {
    @Override
    public void register(EmiRegistry registry) {
        // Keep EMI's item list off the anvil panel (AnvilPanel).
        registry.addGenericExclusionArea((screen, out) -> {
            int[] a = AnvilPanel.area(screen);
            if (a != null) out.accept(new dev.emi.emi.api.widget.Bounds(a[0], a[1], a[2], a[3]));
        });
        List<EmiIngredient> tools = new ArrayList<>(), armor = new ArrayList<>();
        for (Family f : Family.values()) if (f != Family.ELYTRA) (f.armor() ? armor : tools).add(EmiIngredient.of(f.tag));
        page(registry, "elytra_leveling", List.of(EmiIngredient.of(Family.ELYTRA.tag)), List.of(
            Component.translatable("emi.trusty.elytra.xp"),
            Component.translatable("emi.trusty.leveling.points", Config.RANK_ITEMS, Config.RANK_LEVELS),
            Component.translatable("emi.trusty.leveling.perks"),
            Component.translatable("emi.trusty.elytra.broken"),
            Component.translatable("emi.trusty.elytra.story")));
        page(registry, "armor_leveling", armor, List.of(
            Component.translatable("emi.trusty.armor.xp"),
            Component.translatable("emi.trusty.leveling.points", Config.RANK_ITEMS, Config.RANK_LEVELS),
            Component.translatable("emi.trusty.leveling.perks"),
            Component.translatable("emi.trusty.armor.broken"),
            Component.translatable("emi.trusty.armor.reforge"),
            Component.translatable("emi.trusty.armor.story")));
        page(registry, "leveling", tools, List.of(
            Component.translatable("emi.trusty.leveling.xp"),
            Component.translatable("emi.trusty.leveling.points", Config.RANK_ITEMS, Config.RANK_LEVELS),
            Component.translatable("emi.trusty.leveling.perks"),
            Component.translatable("emi.trusty.leveling.broken"),
            Component.translatable("emi.trusty.leveling.dot"),
            Component.translatable("emi.trusty.leveling.story")));

        for (Family f : Family.values()) {
            List<EmiIngredient> in = new ArrayList<>(List.of(EmiIngredient.of(f.tag)));
            List<Component> text = new ArrayList<>();
            text.add(Component.translatable("emi.trusty.stats", Config.RANK_ITEMS, Config.RANK_LEVELS, Config.MAX_RANK));
            for (Stat s : Stat.of(f)) {
                // one material per tier of ranks: "Redstone (ranks 1-2), Glowstone Dust (3-4), Popped Chorus Fruit (5)"
                MutableComponent materials = Component.empty();
                for (int t = 0; t < s.defaultMaterials.length && t < Config.MATERIAL_TIERS.length; t++) {
                    int first = Config.MATERIAL_TIERS[t];
                    int last = t + 1 < Config.MATERIAL_TIERS.length ? Config.MATERIAL_TIERS[t + 1] - 1 : Config.MAX_RANK;
                    if (first > Config.MAX_RANK) break;
                    in.add(stack(s.materialKey(t)));
                    if (t > 0) materials.append(", ");
                    materials.append(Config.material(s.materialKey(t)).getDescription())
                        .append(Component.translatable("emi.trusty.ranks", first == last ? String.valueOf(first) : first + "-" + last));
                }
                text.add(Component.translatable("emi.trusty.line", materials,
                    Component.translatable("emi.trusty.stat." + s.id(), perRank(s))));
            }
            text.add(Component.translatable("emi.trusty.perks", Config.PERK_LEVELS));
            for (Perk p : Perk.of(f)) {
                in.add(stack(p.id()));
                text.add(perkLine(p.id()));
            }
            page(registry, f.name().toLowerCase(Locale.ROOT), in, text);
        }

        List<EmiIngredient> in = new ArrayList<>();
        List<Component> text = new ArrayList<>(List.of(Component.translatable("emi.trusty.keepsakes", Config.KEEPSAKE_LEVELS)));
        for (String id : Perk.keepsakeIds(Family.DIGGER)) {
            in.add(stack(id));
            text.add(perkLine(id));
        }
        in.add(EmiStack.of(Trusty.ECHOING_BREATH.get()));
        text.add(Component.translatable("emi.trusty.reroll", Trusty.ECHOING_BREATH.get().getDescription(), Config.REROLL_LEVELS));
        page(registry, "keepsakes", in, text);

        page(registry, "masterwork", List.of(stack("masterwork")), List.of(
            Component.translatable("emi.trusty.masterwork", Config.material("masterwork").getDescription(), Config.MASTERWORK_LEVELS, Config.MAX_RANK + 1),
            Component.translatable("emi.trusty.masterwork.perk", Config.PERK_LEVELS),
            Component.translatable("emi.trusty.masterwork.source")));

        page(registry, "anvil", List.of(stack("respec"), stack("engrave"), stack("clear_engraving")), List.of(
            Component.translatable("emi.trusty.respec", Config.material("respec").getDescription(), Config.RESPEC_LEVELS),
            Component.translatable("emi.trusty.engrave", Config.material("engrave").getDescription(), Anvil.MAX_ENGRAVINGS, Config.ENGRAVING_LENGTH),
            Component.translatable("emi.trusty.clear_engraving", Config.material("clear_engraving").getDescription())));
    }

    private static void page(EmiRegistry registry, String id, List<EmiIngredient> stacks, List<Component> text) {
        List<EmiIngredient> in = stacks.stream().filter(s -> !s.isEmpty()).toList();
        if (!in.isEmpty()) registry.addRecipe(new EmiInfoRecipe(in, text, ResourceLocation.fromNamespaceAndPath(Trusty.MOD_ID, "/info/" + id)));
    }

    private static EmiStack stack(String material) {
        Item item = Config.material(material);
        return item == Items.AIR ? EmiStack.EMPTY : EmiStack.of(item);
    }

    private static Component perkLine(String id) {
        return Component.translatable("emi.trusty.line", Config.material(id).getDescription(),
            Component.translatable("perk.trusty." + id).append(" - ").append(Component.translatable("perk.trusty." + id + ".desc")));
    }

    /** The rank's size as shown: "4" (percent), "0.2" (blocks of reach), "0.25" (armor points). */
    private static String perRank(Stat s) {
        return switch (s) {
            case SPEED -> Long.toString(Math.round(Config.SPEED * 100));
            case POWER -> Long.toString(Math.round(Config.POWER * 100));
            case SWIFTNESS -> Long.toString(Math.round(Config.SWIFTNESS * 100));
            case STURDY -> Long.toString(Math.round(Config.STURDY * 100));
            case REACH -> String.format(Locale.ROOT, "%.1f", Config.REACH);
            case PLATING -> TrustyClient.decimal(Config.PLATING);
            case BREATH -> Long.toString(Math.round(Config.BREATH * 100));
            case TOUGHNESS -> TrustyClient.decimal(Config.TOUGHNESS);
            case STEADINESS -> Long.toString(Math.round(Config.STEADINESS * 100));
            case SPRING -> TrustyClient.decimal(Config.SPRING);
            case STRIDE -> Long.toString(Math.round(Config.STRIDE * 100));
            case GLIDE -> Long.toString(Math.round(Config.GLIDE * 100));
            case THRUST -> Long.toString(Math.round(Config.THRUST * 100));
        };
    }
}

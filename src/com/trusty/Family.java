package com.trusty;

import java.util.Locale;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ElytraItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** The kind of tool or armor piece, by item tag (data/trusty/tags/item): it decides the stats and level 5 perks it can
 *  take. The first tag holding the item wins, so the Melded mattock (in #axes and #shovels) is a Digger. Armor not in
 *  the armor tags still counts by its ArmorItem slot, so modded armor needs no tagging; so do modded ElytraItems.
 *  The elytra is worn like armor (chest slot) but learns from flying, not from hits (ArmorEvents). */
public enum Family {
    DIGGER(null), AXE(null), HOE(null), BLADE(null),
    HELMET(EquipmentSlot.HEAD), CHESTPLATE(EquipmentSlot.CHEST), LEGGINGS(EquipmentSlot.LEGS), BOOTS(EquipmentSlot.FEET),
    ELYTRA(EquipmentSlot.CHEST);

    public final TagKey<Item> tag = TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath(Trusty.MOD_ID, name().toLowerCase(Locale.ROOT)));
    /** Where an armor piece is worn; null for tools (held in the main hand). */
    public final EquipmentSlot slot;

    Family(EquipmentSlot slot) {
        this.slot = slot;
    }

    public boolean armor() {
        return slot != null;
    }

    /** The family, or null for anything Trusty doesn't level. */
    public static Family of(ItemStack stack) {
        if (stack.isEmpty() || !stack.isDamageableItem()) return null;
        for (Family f : values()) if (stack.is(f.tag)) return f;
        if (stack.getItem() instanceof ArmorItem armor) for (Family f : values()) if (f.slot == armor.getEquipmentSlot()) return f;
        return stack.getItem() instanceof ElytraItem ? ELYTRA : null;
    }

    /** The family if it is a tool or weapon (the main-hand work: mining, fighting, tool actions), else null. */
    public static Family tool(ItemStack stack) {
        Family f = of(stack);
        return f == null || f.armor() ? null : f;
    }
}

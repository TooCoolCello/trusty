package com.trusty;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.SmithingRecipe;
import net.minecraft.world.item.crafting.SmithingRecipeInput;
import net.minecraft.world.level.Level;

/** Armor upgrades at the smithing table, no template: a piece with a record and a newly made piece for the same slot,
 *  either way round, give the new piece carrying the old one's record, enchantments, name and trim. The new piece is
 *  crafted at full cost first, so this only saves the levels (Melded head swaps and diamond -> netherite smithing
 *  already keep a tool's). Refused when both pieces are enchanted, so nothing is thrown away. Xp writes the
 *  "Reforged into" deed on the next gain. */
final class Reforge implements SmithingRecipe {
    static final Reforge INSTANCE = new Reforge();
    static final RecipeSerializer<Reforge> SERIALIZER = new RecipeSerializer<>() {
        @Override
        public MapCodec<Reforge> codec() {
            return MapCodec.unit(INSTANCE);
        }

        @Override
        public StreamCodec<RegistryFriendlyByteBuf, Reforge> streamCodec() {
            return StreamCodec.unit(INSTANCE);
        }
    };

    private Reforge() {
    }

    @Override
    public boolean matches(SmithingRecipeInput in, Level level) {
        ItemStack a = in.base(), b = in.addition();
        Family family = Family.of(a);
        return in.template().isEmpty() && family != null && family.armor() && Family.of(b) == family
            && (Tools.get(a) == null) != (Tools.get(b) == null) && !(a.isEnchanted() && b.isEnchanted());
    }

    @Override
    public ItemStack assemble(SmithingRecipeInput in, HolderLookup.Provider registries) {
        boolean baseIsOld = Tools.get(in.base()) != null;
        ItemStack old = baseIsOld ? in.base() : in.addition(), out = (baseIsOld ? in.addition() : in.base()).copyWithCount(1);
        out.set(Trusty.RECORD.get(), Tools.get(old));
        if (old.isEnchanted()) out.set(DataComponents.ENCHANTMENTS, old.get(DataComponents.ENCHANTMENTS));
        if (old.has(DataComponents.CUSTOM_NAME)) out.set(DataComponents.CUSTOM_NAME, old.get(DataComponents.CUSTOM_NAME));
        if (old.has(DataComponents.TRIM)) out.set(DataComponents.TRIM, old.get(DataComponents.TRIM));
        return out;
    }

    @Override
    public ItemStack getResultItem(HolderLookup.Provider registries) {
        return ItemStack.EMPTY;
    }

    /** No template. Any armor piece goes in the base slot first, so shift-clicking still feeds the netherite upgrade
     *  and trims as before; the second piece is placed by hand. */
    @Override
    public boolean isTemplateIngredient(ItemStack stack) {
        return false;
    }

    @Override
    public boolean isBaseIngredient(ItemStack stack) {
        Family f = Family.of(stack);
        return f != null && f.armor();
    }

    @Override
    public boolean isAdditionIngredient(ItemStack stack) {
        return isBaseIngredient(stack);
    }

    @Override
    public boolean isSpecial() {
        return true;
    }

    @Override
    public boolean isIncomplete() {
        return false;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return SERIALIZER;
    }
}

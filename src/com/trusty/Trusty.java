package com.trusty;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.minecraft.commands.Commands;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Tools and armor that learn from use: see trusty-src/DESIGN.txt. */
@Mod(Trusty.MOD_ID)
public final class Trusty {
    public static final String MOD_ID = "trusty";

    /** Awards one of the mod's advancements (data/trusty/advancement): their "done" criterion is only given here. */
    static void grant(net.minecraft.world.entity.player.Player player, String id) {
        if (!(player instanceof net.minecraft.server.level.ServerPlayer p)) return;
        var advancement = p.server.getAdvancements().get(ResourceLocation.fromNamespaceAndPath(MOD_ID, id));
        if (advancement != null) p.getAdvancements().award(advancement, "done");
    }
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(MOD_ID);
    private static final DeferredRegister.DataComponents COMPONENTS = DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, MOD_ID);
    private static final DeferredRegister<RecipeSerializer<?>> SERIALIZERS = DeferredRegister.create(Registries.RECIPE_SERIALIZER, MOD_ID);

    /** Rerolls a keepsake at the anvil (Anvil). Crafted from Dragon's Breath + Echo Shard. */
    public static final DeferredItem<Item> ECHOING_BREATH = ITEMS.registerSimpleItem("echoing_breath", new Item.Properties().stacksTo(16));
    /** Makes a level 10 piece a Masterwork at the anvil. Only the Ender Dragon gives it: in this pack,
     *  forevercraft_fixes' dragon hoard, one to every player who fought each dragon. */
    public static final DeferredItem<Item> DRAGON_SCALE = ITEMS.registerSimpleItem("dragon_scale", new Item.Properties().rarity(Rarity.EPIC));
    /** Everything Trusty keeps about a tool (ToolRecord). Synced for the tooltip and the client's mining speed. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<ToolRecord>> RECORD = COMPONENTS.registerComponentType("record",
        builder -> builder.persistent(ToolRecord.CODEC).networkSynchronized(ByteBufCodecs.fromCodec(ToolRecord.CODEC)));

    /** Armor upgrades that keep the record (Reforge; the recipe itself is data/trusty/recipe/reforge.json). */
    static final DeferredHolder<RecipeSerializer<?>, RecipeSerializer<Reforge>> REFORGE = SERIALIZERS.register("reforge", () -> Reforge.SERIALIZER);

    public Trusty(IEventBus modBus) {
        ITEMS.register(modBus);
        COMPONENTS.register(modBus);
        SERIALIZERS.register(modBus);
        modBus.addListener(BuildCreativeModeTabContentsEvent.class, event -> {
            if (event.getTabKey().location().equals(ResourceLocation.withDefaultNamespace("ingredients"))) {
                event.accept(ECHOING_BREATH);
                event.accept(DRAGON_SCALE);
            }
        });
        Xp.register();
        Bonuses.register();
        PerkEvents.register();
        ArmorEvents.register();
        Anvil.register();
        LostTools.register();
        modBus.addListener(RegisterPayloadHandlersEvent.class, LostTools::payloads);
        modBus.addListener(RegisterPayloadHandlersEvent.class, ArmorEvents::payloads);
        modBus.addListener(RegisterPayloadHandlersEvent.class, Seen::payloads);
        NeoForge.EVENT_BUS.addListener(RegisterCommandsEvent.class, Trusty::commands);
        if (FMLEnvironment.dist.isClient()) TrustyClient.register(modBus);
    }

    // For testing: /trusty xp <amount> and /trusty reset on the held tool.
    private static void commands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal(MOD_ID).requires(s -> s.hasPermission(2))
            .then(Commands.literal("xp").then(Commands.argument("amount", IntegerArgumentType.integer(1)).executes(c -> {
                ServerPlayer p = c.getSource().getPlayerOrException();
                ItemStack tool = p.getMainHandItem();
                if (Family.of(tool) == null) {
                    c.getSource().sendFailure(Component.translatable("trusty.command.not_a_tool"));
                    return 0;
                }
                Xp.add(p, tool, IntegerArgumentType.getInteger(c, "amount"));
                ToolRecord r = Tools.get(tool);
                c.getSource().sendSuccess(() -> Component.translatable("trusty.command.xp", r.xp(), Tools.level(r), Tools.stars(r)), false);
                return 1;
            })))
            .then(Commands.literal("reset").executes(c -> {
                ItemStack tool = c.getSource().getPlayerOrException().getMainHandItem();
                if (tool.remove(RECORD.get()) == null) return 0;
                c.getSource().sendSuccess(() -> Component.translatable("trusty.command.reset"), false);
                return 1;
            })));
    }
}

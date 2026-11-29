package com.trusty;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/**
 * Where each player's Everlasting tools lie when dropped (on death or thrown), so the client can put them on the map
 * (XaeroLostTools, with Xaero's Minimap). Kept in the world's data, since the item may sit in an unloaded chunk while
 * its owner is offline; sent to the owner on login and whenever the list changes.
 */
final class LostTools {
    /** In the item entity's own data: whose it is (death drops have no thrower). */
    private static final String OWNER = "trusty_owner";

    record Lost(ResourceLocation dim, BlockPos pos, String name) {
        static final StreamCodec<RegistryFriendlyByteBuf, Lost> CODEC = StreamCodec.composite(
            ResourceLocation.STREAM_CODEC, Lost::dim, BlockPos.STREAM_CODEC, Lost::pos, ByteBufCodecs.STRING_UTF8, Lost::name, Lost::new);
    }

    /** A player's whole list, replacing the one before. */
    record Sync(List<Lost> tools) implements CustomPacketPayload {
        static final Type<Sync> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Trusty.MOD_ID, "lost_tools"));
        static final StreamCodec<RegistryFriendlyByteBuf, Sync> CODEC = Lost.CODEC.apply(ByteBufCodecs.list()).map(Sync::new, Sync::tools);

        @Override
        public Type<Sync> type() {
            return TYPE;
        }
    }

    private static final class Data extends SavedData {
        /** Owner -> item entity UUID -> where it lies. */
        final Map<UUID, Map<UUID, Lost>> byOwner = new HashMap<>();

        static Data load(CompoundTag tag, HolderLookup.Provider registries) {
            Data d = new Data();
            for (Tag t : tag.getList("lost", Tag.TAG_COMPOUND)) {
                CompoundTag c = (CompoundTag) t;
                ResourceLocation dim = ResourceLocation.tryParse(c.getString("dim"));
                BlockPos pos = NbtUtils.readBlockPos(c, "pos").orElse(null);
                if (dim != null && pos != null && c.hasUUID("owner") && c.hasUUID("item"))
                    d.mine(c.getUUID("owner")).put(c.getUUID("item"), new Lost(dim, pos, c.getString("name")));
            }
            return d;
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            ListTag all = new ListTag();
            byOwner.forEach((owner, tools) -> tools.forEach((item, l) -> {
                CompoundTag c = new CompoundTag();
                c.putUUID("owner", owner);
                c.putUUID("item", item);
                c.putString("dim", l.dim().toString());
                c.put("pos", NbtUtils.writeBlockPos(l.pos()));
                c.putString("name", l.name());
                all.add(c);
            }));
            tag.put("lost", all);
            return tag;
        }

        Map<UUID, Lost> mine(UUID owner) {
            return byOwner.computeIfAbsent(owner, k -> new LinkedHashMap<>());
        }
    }

    private static final SavedData.Factory<Data> FACTORY = new SavedData.Factory<>(Data::new, Data::load, null);

    private LostTools() {
    }

    static void payloads(RegisterPayloadHandlersEvent e) {
        e.registrar("1").playToClient(Sync.TYPE, Sync.CODEC, (sync, context) -> TrustyClient.lostTools(sync.tools()));
    }

    static void register() {
        // HIGHEST, with Bound's: before corpse and grave mods take the drops (then it's in the corpse, not lost).
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, LivingDropsEvent.class, e -> {
            if (e.getEntity() instanceof ServerPlayer p) for (ItemEntity drop : e.getDrops())
                if (Tools.has(drop.getItem(), Perk.EVERLASTING)) drop.getPersistentData().putUUID(OWNER, p.getUUID());
        });
        NeoForge.EVENT_BUS.addListener(EntityLeaveLevelEvent.class, e -> {
            // Picked up, or gone for good; unloading with its chunk or going through a portal keeps it on the list.
            Entity.RemovalReason why = e.getEntity().getRemovalReason();
            if (e.getEntity() instanceof ItemEntity item && !item.level().isClientSide() && why != null && why.shouldDestroy()
                && owner(item) instanceof UUID owner && data(item.getServer()).mine(owner).remove(item.getUUID()) != null)
                changed(item.getServer(), owner);
        });
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedInEvent.class, e -> {
            if (e.getEntity() instanceof ServerPlayer p) send(p); // even empty: replaces whatever the client still has
        });
    }

    /** An Everlasting item joined a level or came to rest somewhere new (PerkEvents). */
    static void at(ItemEntity item) {
        UUID owner = owner(item);
        if (owner == null && item.getOwner() instanceof Player thrower) item.getPersistentData().putUUID(OWNER, owner = thrower.getUUID());
        if (owner == null) return;
        Lost l = new Lost(item.level().dimension().location(), item.blockPosition(), item.getItem().getHoverName().getString());
        if (!l.equals(data(item.getServer()).mine(owner).put(item.getUUID(), l))) changed(item.getServer(), owner);
    }

    private static UUID owner(ItemEntity item) {
        return item.getPersistentData().hasUUID(OWNER) ? item.getPersistentData().getUUID(OWNER) : null;
    }

    private static Data data(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, "trusty_lost_tools");
    }

    private static void changed(MinecraftServer server, UUID owner) {
        data(server).setDirty();
        if (server.getPlayerList().getPlayer(owner) instanceof ServerPlayer p) send(p);
    }

    private static void send(ServerPlayer p) {
        PacketDistributor.sendToPlayer(p, new Sync(List.copyOf(data(p.server).mine(p.getUUID()).values())));
    }
}

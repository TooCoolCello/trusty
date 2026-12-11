package com.trusty;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Client to server: the player hovered the tool in this slot of their own inventory, so its waiting milestone is seen
 *  and the slot's "!" goes (Tools.unseen). The server only marks the milestone that waits on that stack now. */
record Seen(int slot) implements CustomPacketPayload {
    static final Type<Seen> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Trusty.MOD_ID, "seen"));
    static final StreamCodec<ByteBuf, Seen> CODEC = ByteBufCodecs.VAR_INT.map(Seen::new, Seen::slot);

    @Override
    public Type<Seen> type() {
        return TYPE;
    }

    static void payloads(RegisterPayloadHandlersEvent e) {
        e.registrar("1").playToServer(TYPE, CODEC, Seen::handle);
    }

    private static void handle(Seen seen, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer p) || seen.slot() < 0 || seen.slot() >= p.getInventory().getContainerSize()) return;
        ItemStack stack = p.getInventory().getItem(seen.slot());
        ToolRecord r = Tools.get(stack);
        if (r != null && Tools.unseen(r)) stack.set(Trusty.RECORD.get(), r.withStory(r.story().withSeen(Tools.milestone(r))));
    }
}

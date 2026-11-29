package com.trusty;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import xaero.common.minimap.waypoints.Waypoint;
import xaero.hud.minimap.BuiltInHudModules;
import xaero.hud.minimap.module.MinimapSession;
import xaero.hud.minimap.waypoint.WaypointColor;
import xaero.hud.minimap.world.container.MinimapWorldContainer;
import xaero.hud.minimap.world.container.MinimapWorldRootContainer;

/**
 * Xaero's Minimap waypoints for the player's dropped Everlasting tools (LostTools), in Xaero's third-party list: shown
 * on the minimap and world map, never written to the player's own waypoint files. Only loaded when the minimap is.
 */
final class XaeroLostTools {
    private static final ResourceLocation ORIGIN = ResourceLocation.fromNamespaceAndPath(Trusty.MOD_ID, "lost_tools");
    private static final Set<MinimapWorldContainer> FILLED = new HashSet<>();
    /** The latest list until the minimap has a world to put it in (on login the packet comes first). */
    private static List<LostTools.Lost> pending;

    private XaeroLostTools() {
    }

    static void register() {
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, e -> {
            if (pending != null && show(pending)) pending = null;
        });
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class, e -> pending = null); // not into the next world
    }

    static void update(List<LostTools.Lost> tools) {
        pending = tools;
    }

    private static boolean show(List<LostTools.Lost> tools) {
        MinimapSession session = BuiltInHudModules.MINIMAP.getCurrentSession();
        MinimapWorldRootContainer root = session == null ? null : session.getWorldManager().getAutoRootContainer();
        if (root == null) return false;
        FILLED.forEach(container -> container.getThirdPartyWaypointManager().clearOrigin(ORIGIN));
        FILLED.clear();
        for (int i = 0; i < tools.size(); i++) {
            LostTools.Lost t = tools.get(i);
            String dir = session.getDimensionHelper().getDimensionDirectoryName(ResourceKey.create(Registries.DIMENSION, t.dim()));
            MinimapWorldContainer container = root.addSubContainer(root.getPath().resolve(dir));
            container.getThirdPartyWaypointManager().get(ORIGIN).add("tool/" + i, new Waypoint(t.pos().getX(), t.pos().getY(), t.pos().getZ(),
                Component.translatable("trusty.waypoint", t.name()).getString(), "T", WaypointColor.AQUA));
            FILLED.add(container);
        }
        return true;
    }
}

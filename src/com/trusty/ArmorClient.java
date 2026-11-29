package com.trusty;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.common.NeoForge;

/** Armor on the client: Danger Sense's heartbeat and red marks around the crosshair, Guard's shield left of the hearts
 *  while it's ready, and Headlamp's light (ArmorLight, only with LambDynamicLights). */
final class ArmorClient {
    private record Mark(double x, double z, int until) {
    }

    private static final int GUARD_TICKS = 400, MARK_TICKS = 40, MARK_RADIUS = 28;
    private static final List<Mark> MARKS = new ArrayList<>();
    /** Guard, as the client sees it: the tick of the player's last hurt animation. */
    private static LocalPlayer seen;
    private static int lastHurt, lastHurtTime;

    private ArmorClient() {
    }

    static void register(IEventBus modBus) {
        modBus.addListener(RegisterGuiLayersEvent.class, e -> e.registerAbove(VanillaGuiLayers.CROSSHAIR,
            ResourceLocation.fromNamespaceAndPath(Trusty.MOD_ID, "armor"), ArmorClient::render));
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, e -> tick());
        // LambDynamicLights reads its handlers when its resources load, which comes after this (mod construction).
        if (ModList.get().isLoaded("lambdynlights")) ArmorLight.register();
    }

    static void danger(ArmorEvents.Danger d) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        MARKS.add(new Mark(d.x(), d.z(), mc.player.tickCount + MARK_TICKS));
        mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.WARDEN_HEARTBEAT, 1.0F, 0.6F));
    }

    private static void tick() {
        LocalPlayer p = Minecraft.getInstance().player;
        if (p != seen) { // a new world, dimension or life: a new player, its tick count from 0
            seen = p;
            lastHurt = Integer.MIN_VALUE / 2;
            lastHurtTime = 0;
            MARKS.clear();
        }
        if (p == null) return;
        if (p.hurtTime > lastHurtTime) lastHurt = p.tickCount; // the hurt animation restarts at 10 on every hit
        lastHurtTime = p.hurtTime;
        MARKS.removeIf(m -> m.until() < p.tickCount);
    }

    private static void render(GuiGraphics g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.gameMode == null || !mc.gameMode.canHurtPlayer()) return;
        int w = g.guiWidth(), h = g.guiHeight();
        if (p.tickCount - lastHurt >= GUARD_TICKS && Tools.wears(p, Perk.GUARD)) shield(g, w / 2 - 91 - 9, h - 39);
        if (MARKS.isEmpty()) return;
        float partial = delta.getGameTimeDeltaPartialTick(true);
        float yaw = p.getViewYRot(partial) * Mth.DEG_TO_RAD;
        // Look and screen-right on the ground: yaw 0 faces +z, and then your right hand points to -x.
        double lx = -Mth.sin(yaw), lz = Mth.cos(yaw), rx = -Mth.cos(yaw), rz = -Mth.sin(yaw);
        double px = Mth.lerp(partial, p.xo, p.getX()), pz = Mth.lerp(partial, p.zo, p.getZ());
        for (Mark m : MARKS) {
            double dx = m.x() - px, dz = m.z() - pz, len = Math.sqrt(dx * dx + dz * dz);
            if (len < 1.0E-3) continue;
            double ahead = (dx * lx + dz * lz) / len, right = (dx * rx + dz * rz) / len;
            int x = w / 2 + (int) Math.round(right * MARK_RADIUS), y = h / 2 - (int) Math.round(ahead * MARK_RADIUS);
            int alpha = (int) (Mth.clamp((m.until() - p.tickCount - partial) / 10.0F, 0.0F, 1.0F) * 255);
            g.fill(x - 2, y - 2, x + 2, y + 2, alpha << 24 | 0xD01818);
        }
    }

    /** A small shield, 7 x 8: steel with a darker rim. */
    private static void shield(GuiGraphics g, int x, int y) {
        int rim = 0xFF3A4450, face = 0xFFB8C6D4;
        g.fill(x, y, x + 7, y + 5, rim);
        g.fill(x + 1, y + 5, x + 6, y + 7, rim);
        g.fill(x + 2, y + 7, x + 5, y + 8, rim);
        g.fill(x + 1, y + 1, x + 6, y + 5, face);
        g.fill(x + 2, y + 5, x + 5, y + 7, face);
    }
}

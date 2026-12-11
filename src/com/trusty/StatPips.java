package com.trusty;

import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.tooltip.TooltipComponent;

/** The tooltip's stat line, drawn: for each of the piece's stats its symbol (textures/gui/sprites/stat/<id>, 9 x 9) and
 *  its rank as the anvil panel's pips, three stats to a row. Its own client component too (TrustyClient registers it). */
record StatPips(List<Stat> stats, List<Integer> ranks, int max) implements TooltipComponent, ClientTooltipComponent {
    private static final int ICON = 9, PER_ROW = 3, ROW = 11, GAP = 7;

    private int cell() {
        return ICON + 2 + max * 6 - 1;
    }

    @Override
    public int getHeight() {
        return (stats.size() + PER_ROW - 1) / PER_ROW * ROW + 1;
    }

    @Override
    public int getWidth(Font font) {
        int across = Math.min(stats.size(), PER_ROW);
        return across * cell() + (across - 1) * GAP;
    }

    @Override
    public void renderImage(Font font, int x, int y, GuiGraphics g) {
        for (int i = 0; i < stats.size(); i++) {
            int cx = x + i % PER_ROW * (cell() + GAP), cy = y + i / PER_ROW * ROW;
            g.blitSprite(ResourceLocation.fromNamespaceAndPath(Trusty.MOD_ID, "stat/" + stats.get(i).id()), cx, cy, ICON, ICON);
            for (int p = 0; p < max; p++)
                g.blitSprite(p < ranks.get(i) ? AnvilPanel.PIP_FILLED : p >= Config.MAX_RANK ? AnvilPanel.PIP_MASTER : AnvilPanel.PIP, cx + ICON + 2 + p * 6, cy + 2, 5, 5);
        }
    }
}

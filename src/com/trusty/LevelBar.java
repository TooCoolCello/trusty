package com.trusty;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.tooltip.TooltipComponent;

/** The tooltip's level line, drawn: "Level 7  58%", the shaded XP bar under it, and icons at the bar's right end: an
 *  anvil with a "!" while a milestone waits (the bar is then held: AnvilPanel.bar), a token and a count for points to spend.
 *  The bar is always BAR_WIDTH long, the same as Honed's durability bar (DurabilityBar.BAR_WIDTH there).
 *  Its own client component too, registered as its own factory (TrustyClient). */
record LevelBar(int level, double progress, int unspent, boolean held) implements TooltipComponent, ClientTooltipComponent {
    private static final int BAR_WIDTH = 120, GAP = 8, ICON = 9;
    private static final ResourceLocation MILESTONE = ResourceLocation.fromNamespaceAndPath(Trusty.MOD_ID, "tooltip/milestone"),
        TOKEN = ResourceLocation.fromNamespaceAndPath(Trusty.MOD_ID, "tooltip/token");

    private Component label() {
        var label = Component.translatable("tooltip.trusty.level", level).withColor(held ? 0x9ADFFF : 0xFFAA00);
        return held ? label : label.append(Component.literal(" " + (int) Math.floor(progress * 100) + "%").withColor(0xAAAAAA));
    }

    private int iconsWidth(Font font) {
        return (held ? ICON + 2 : 0) + (unspent > 0 ? ICON + 1 + font.width(String.valueOf(unspent)) + 2 : 0);
    }

    @Override
    public int getHeight() {
        return 19;
    }

    @Override
    public int getWidth(Font font) {
        return Math.max(BAR_WIDTH, font.width(label()) + GAP + iconsWidth(font));
    }

    @Override
    public void renderImage(Font font, int x, int y, GuiGraphics g) {
        g.drawString(font, label(), x, y, 0xFFFFFF, true);
        int right = x + getWidth(font);
        if (unspent > 0) {
            String count = String.valueOf(unspent);
            right -= font.width(count);
            g.drawString(font, count, right, y, 0xFFE27A, true);
            g.blitSprite(TOKEN, right - ICON - 1, y - 1, ICON, ICON);
            right -= ICON + 3;
        }
        if (held) g.blitSprite(MILESTONE, right - ICON, y - 1, ICON, ICON);
        AnvilPanel.bar(g, x, y + 10, BAR_WIDTH, progress, held);
    }
}

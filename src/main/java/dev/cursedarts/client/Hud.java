package dev.cursedarts.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraftforge.client.gui.overlay.ForgeGui;

final class Hud {
    static void render(ForgeGui gui, GuiGraphics g, float partialTick, int width, int height) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui || mc.player == null || mc.player.isSpectator()) return;
        Font font = mc.font;
        var d = ClientHandler.data;

        int x = 8, y = height - 62;
        g.drawString(font, Component.translatable("hud.cursedarts.ce", (int) d.ce()), x, y - 11, 0x66F2E0);
        bar(g, x, y, 100, 6, d.ce() / d.maxCe(), 0xFF2FD6C4);
        if (!d.technique().isEmpty()) {
            g.drawString(font, Component.translatable("technique.cursedarts." + d.technique()), x, y - 22, 0xFFD166);
        }
        part(g, font, "hud.cursedarts.left", d.left(), x, y + 10);
        part(g, font, "hud.cursedarts.right", d.right(), x, y + 22);
        part(g, font, "hud.cursedarts.legs", d.legs(), x, y + 34);
    }

    private static void part(GuiGraphics g, Font font, String key, float value, int x, int y) {
        g.drawString(font, Component.translatable(key), x, y, 0xFFFFFF);
        bar(g, x + 46, y + 2, 54, 4, value / 100F, value > 75 ? 0xFFFFD166 : 0xFF7B5CFF);
    }

    private static void bar(GuiGraphics g, int x, int y, int w, int h, float fill, int color) {
        g.fill(x - 1, y - 1, x + w + 1, y + h + 1, 0xC0101018);
        g.fill(x, y, x + (int) (w * Math.max(0, Math.min(1, fill))), y + h, color);
    }
}

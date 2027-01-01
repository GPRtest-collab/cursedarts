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
        g.drawString(font, Component.translatable("hud.cursedarts.ce", (int) d.ce(), (int) d.maxCe()), x, y - 11, 0xBFE6FF);
        bar(g, x, y, 100, 6, d.ce() / d.maxCe(), 0xFF000000 | d.color());
        if (d.curse()) g.drawString(font, Component.translatable("hud.cursedarts.curse"), x + 104, y - 1, 0xC77DFF);
        if (!d.technique().isEmpty()) {
            var name = Component.translatable("technique.cursedarts." + d.technique());
            var technique = dev.cursedarts.technique.Techniques.get(d.technique());
            if (technique != null && technique.abilities().size() > 1) {
                name.append(": ").append(Component.translatable("ability.cursedarts."
                        + technique.abilities().get(d.ability() % technique.abilities().size())));
            }
            var self = ClientHandler.VISUALS.get(mc.player.getId());
            if (self != null && (self.flags() & 2) != 0) name.append(" §c[ON]");
            g.drawString(font, name, x, y - 22, 0xFFD166);
        }
        if (d.jackpot() > 0) {
            int seconds = d.jackpot() / 20;
            g.drawString(font, Component.translatable("hud.cursedarts.jackpot",
                    String.format("%d:%02d", seconds / 60, seconds % 60)), x, y - 33, d.color());
        }
        int lost = LimbClient.mask(mc.player.getId());
        if (lost != 0) g.drawString(font, Component.translatable("hud.cursedarts.injured", Integer.bitCount(lost)), x + 104, y + 22, 0xFF5555);
        var weapon = ClientHandler.VISUALS.get(mc.player.getId());
        if (weapon != null) {
            int row = y + 34;
            if (weapon.weaponMain() > 0) g.drawString(font, Component.translatable("hud.cursedarts.weapon_main", weapon.weaponMain()), x + 104, row, d.color());
            if (weapon.weaponOff() > 0) g.drawString(font, Component.translatable("hud.cursedarts.weapon_off", weapon.weaponOff()), x + 104, row + 10, d.color());
        }
        part(g, font, "hud.cursedarts.left", d.left(), x, y + 10);
        part(g, font, "hud.cursedarts.right", d.right(), x, y + 22);
        part(g, font, "hud.cursedarts.legs", d.legs(), x, y + 34);
    }

    private static void part(GuiGraphics g, Font font, String key, float value, int x, int y) {
        g.drawString(font, Component.translatable(key), x, y, 0xFFFFFF);
        bar(g, x + 46, y + 2, 54, 4, value / 100F, value >= 75 ? 0xFFFFFFFF : 0xFF000000 | ClientHandler.data.color());
    }

    private static void bar(GuiGraphics g, int x, int y, int w, int h, float fill, int color) {
        g.fill(x - 1, y - 1, x + w + 1, y + h + 1, 0xC0101018);
        g.fill(x, y, x + (int) (w * Math.max(0, Math.min(1, fill))), y + h, color);
    }
}

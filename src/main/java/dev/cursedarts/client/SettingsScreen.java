package dev.cursedarts.client;

import dev.cursedarts.net.Net;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Полноэкранное меню настроек мира. */
final class SettingsScreen extends Screen {
    private final boolean[] values;
    private static final String[] KEYS = {"mob_techniques", "ground_damage", "realistic_death", "anime_style", "realistic_unlock", "curse_names", "tooltips"};

    SettingsScreen(Net.Settings s) {
        super(Component.translatable("screen.cursedarts.title"));
        values = new boolean[]{s.mobTechniques(), s.groundDamage(), s.realisticDeath(), s.animeStyle(),
                s.realisticUnlock(), s.curseNames(), s.tooltips()};
    }

    @Override
    protected void init() {
        int x = width / 2 - 130, y = height / 2 - 68;
        for (int i = 0; i < KEYS.length; i++) {
            int index = i;
            addRenderableWidget(Button.builder(label(index), button -> {
                values[index] = !values[index];
                button.setMessage(label(index));
            }).bounds(x, y + i * 23, 260, 20).build());
        }
        addRenderableWidget(Button.builder(Component.translatable("screen.cursedarts.start"), button -> {
            Net.toServer(new Net.Settings(values[0], values[1], values[2], values[3], values[4], values[5], values[6]));
            onClose();
        }).bounds(width / 2 - 75, y + KEYS.length * 23 + 3, 150, 20).build());
    }

    private Component label(int i) {
        return Component.translatable("screen.cursedarts." + KEYS[i]).append(": " + (values[i] ? "§aTrue" : "§cFalse"));
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, width, height, 0xE8070512);
        g.drawCenteredString(font, title, width / 2, height / 2 - 96, 0x7FD4FF);
        g.drawCenteredString(font, Component.translatable("screen.cursedarts.hint"), width / 2, height / 2 - 80, 0xA0A0B0);
        super.render(g, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean isPauseScreen() { return false; }
}

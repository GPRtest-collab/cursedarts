package dev.cursedarts.core;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/** Короткие подсказки над панелью. Отключаются настройкой мира Tooltips. */
public final class Tips {
    public static void show(ServerPlayer p, String key, Object... args) {
        if (WorldSettings.get(p.server).tooltips) p.displayClientMessage(Component.translatable("message.cursedarts." + key, args), true);
    }
}

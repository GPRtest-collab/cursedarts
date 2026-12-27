package dev.cursedarts.core;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;

import java.util.UUID;

/** Realistic Death: маг, после смерти проклятие; оба растут от убийств и расхода CE. */
public final class Progression {
    public static final float MAX_POINTS = 3000;
    private static final float CE_CAP = 2000;
    private static final UUID HEALTH_ID = UUID.fromString("6b0c2f1e-5a53-4e0e-9f55-2a7d1c9b8e31");

    public static void update(ServerPlayer p) {
        CEData data = CEData.of(p);
        boolean realistic = WorldSettings.get(p.server).realisticDeath;
        if (!data.hasColor()) data.setColor(data.curse() ? rollCurseColor(p.getRandom()) : rollSorcererColor(p.getRandom()));

        float progress = Math.min(1, data.points() / MAX_POINTS);
        float baseCe = data.curse() ? 200 : 300;
        data.setMaxCe(realistic ? Mth.lerp(progress, baseCe, CE_CAP) : CEConfig.MAX_CE.get());
        data.setCe(data.ce());

        // маг: 10 -> 20 сердец; проклятие: 2 -> 11 сердец
        float base = data.curse() ? 4 : 20;
        float cap = data.curse() ? 22 : 40;
        double bonus = realistic ? Math.floor(Mth.lerp(progress, base, cap)) - 20 : 0;
        AttributeInstance health = p.getAttribute(Attributes.MAX_HEALTH);
        if (health == null) return;
        AttributeModifier old = health.getModifier(HEALTH_ID);
        if (old != null && old.getAmount() == bonus) return;
        health.removeModifier(HEALTH_ID);
        if (bonus != 0) {
            health.addPermanentModifier(new AttributeModifier(HEALTH_ID, "cursedarts growth", bonus, AttributeModifier.Operation.ADDITION));
        }
        if (p.getHealth() > p.getMaxHealth()) p.setHealth(p.getMaxHealth());
    }

    /** Вызывается для нового тела после смерти. */
    public static void afterDeath(ServerPlayer p) {
        CEData data = CEData.of(p);
        if (!WorldSettings.get(p.server).realisticDeath) return;
        if (!data.curse()) {
            data.setCurse(true);
            data.setColor(rollCurseColor(p.getRandom()));
            data.setPoints(0);
            p.sendSystemMessage(Component.translatable("message.cursedarts.reborn"));
        } else {
            data.setPoints(data.points() * 0.5F);
            p.sendSystemMessage(Component.translatable("message.cursedarts.reborn_again"));
        }
    }

    private static int rollSorcererColor(RandomSource r) {
        float hue = 0.555F + r.nextFloat() * 0.05F;
        float saturation = 0.65F + r.nextFloat() * 0.3F;
        float value = 0.75F + r.nextFloat() * 0.25F;
        return Mth.hsvToRgb(hue, saturation, value) | 0x000001;
    }

    private static int rollCurseColor(RandomSource r) {
        if (r.nextFloat() < 0.9F) return CEData.CURSE_PURPLE;
        return switch (r.nextInt(4)) {
            case 0 -> 0x35E065;   // зелёная
            case 1 -> 0xFF8A1F;   // оранжевая
            case 2 -> 0x12040A;   // чёрная
            default -> 0xD27BFF;  // яркая электрическая фиолетовая
        };
    }
}

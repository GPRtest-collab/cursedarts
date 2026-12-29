package dev.cursedarts.core;

import dev.cursedarts.entity.SlashEntity;
import dev.cursedarts.net.Net;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/** Переключатели ударов: разрезы у Shrine и жар у Disaster Flames. */
public final class Touch {
    private static final float COST = 15;

    /** "shrine", "disaster_flames" или пусто, если переключатель выключен. */
    public static String active(LivingEntity e) {
        CEData data = CEData.of(e);
        String on = data.technique();
        return data.flag("touch") && (on.equals("shrine") || on.equals("disaster_flames")) ? on : "";
    }

    public static void toggle(ServerPlayer p) {
        CEData data = CEData.of(p);
        boolean on = !data.flag("touch");
        data.setFlag("touch", on);
        p.displayClientMessage(Component.translatable("message.cursedarts.touch_" + (on ? "on" : "off")), true);
        Net.syncVisual(p);
    }

    /** Вызывается на полном замахе; возвращает добавочный урон. */
    public static float onHit(ServerPlayer attacker, LivingEntity target) {
        String type = active(attacker);
        CEData data = CEData.of(attacker);
        data.setFlag("cutHit", false);
        if (type.isEmpty()) return 0;
        if (data.ce() < COST) {
            attacker.displayClientMessage(Component.translatable("message.cursedarts.no_ce"), true);
            return 0;
        }
        data.spend(COST);
        ServerLevel level = attacker.serverLevel();
        Vec3 center = target.getBoundingBox().getCenter();
        if (type.equals("shrine")) {
            data.setFlag("cutHit", true);
            Vec3 facing = center.subtract(attacker.getEyePosition()).normalize();
            for (int i = 0; i < 3; i++) {
                SlashEntity.visual(level, center, facing, 1.0F + target.getBbWidth(), i * 60 + attacker.getRandom().nextInt(40), 5);
            }
            Effects.sound(target, SoundEvents.PLAYER_ATTACK_SWEEP, 1.2F, 1.7F);
            return 5;
        }
        target.setSecondsOnFire(5);
        Effects.burst(level, ParticleTypes.FLAME, center, 25, 0.25, 0.1);
        Effects.burst(level, ParticleTypes.LAVA, center, 6, 0.2, 0);
        Effects.sound(target, SoundEvents.FIRECHARGE_USE, 0.8F, 1.3F);
        return 3;
    }
}

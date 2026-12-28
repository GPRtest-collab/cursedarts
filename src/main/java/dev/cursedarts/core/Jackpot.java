package dev.cursedarts.core;

import dev.cursedarts.net.Net;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;

/** Джекпот: 4 минуты бесконечной CE, полоски сами наполняются, тело лечится. */
public final class Jackpot {
    public static final int DURATION = 20 * 240;
    public static int left(LivingEntity e) {
        return (int) Math.max(0, CEData.of(e).getLong("jackpotUntil") - e.level().getGameTime());
    }

    public static boolean active(LivingEntity e) { return left(e) > 0; }

    public static void start(ServerLevel level, LivingEntity e) {
        int time = e instanceof ServerPlayer ? DURATION : 1200; // у мобов минута
        CEData.of(e).setLong("domainCooldown", 0);
        if (!(e instanceof ServerPlayer)) {
            e.setHealth(e.getMaxHealth());
            for (ServerPlayer near : level.players()) {
                if (near.distanceTo(e) < 48) near.sendSystemMessage(Component.translatable("message.cursedarts.mob_jackpot", e.getDisplayName()));
            }
        }
        CEData.of(e).setLong("jackpotUntil", level.getGameTime() + time);
        Effects.sound(e, SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 2.0F, 1.0F);
        Effects.sound(e, SoundEvents.PLAYER_LEVELUP, 2.0F, 0.7F);
        Effects.burst(level, Effects.spark(0xFFD23F), e.position().add(0, 1.2, 0), 120, 0.8, 0.6);
        Effects.burst(level, Effects.flame(CEData.of(e).color()), e.position().add(0, 1, 0), 80, 0.6, 0.2);
        Effects.airRing(level, e.position().add(0, 0.2, 0), new net.minecraft.world.phys.Vec3(0, 1, 0), 5);
        if (e instanceof ServerPlayer p) {
            p.connection.send(new ClientboundSetTitleTextPacket(Component.literal("§6§lJACKPOT!")));
            p.connection.send(new ClientboundSetSubtitleTextPacket(Component.literal("§a7 7 7")));
            Net.shake(p, 1.0F, 20);
        }
    }

    /** Вызывается каждый тик. */
    public static void tick(LivingEntity e, boolean draining) {
        if (!active(e)) return;
        CEData data = CEData.of(e);
        long now = e.level().getGameTime();
        data.setCe(data.maxCe());
        if (!draining) {
            for (BodyPart p : BodyPart.values()) {
                data.setCharge(p, data.charge(p) + 3);
                data.setInvestedAt(p, now);
            }
        }
        if (now % 3 == 0) e.heal(1); // около 7 здоровья в секунду
        if (!(e instanceof ServerPlayer) && now % 20 == 0) {
            e.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 30, 0, false, false, false));
            e.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, 30, 0, false, false, false));
        }
        if (now % (e instanceof ServerPlayer ? 6 : 2) == 0) {
            Effects.burst((ServerLevel) e.level(), Effects.flame(data.color()), e.position().add(0, 1, 0), 3, 0.35, 0.03);
        }
    }
}

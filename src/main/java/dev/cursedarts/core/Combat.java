package dev.cursedarts.core;

import dev.cursedarts.net.Net;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

public final class Combat {
    private static final float MIN_CHARGE = 15;

    /** Возвращает итоговый урон ближнего удара с учётом вложенной CE. */
    public static float onMeleeHit(LivingEntity attacker, LivingEntity target, float damage) {
        CEData data = CEData.of(attacker);
        boolean rightHanded = attacker.getMainArm() == HumanoidArm.RIGHT;
        BodyPart main = rightHanded ? BodyPart.RIGHT_ARM : BodyPart.LEFT_ARM;
        BodyPart off = rightHanded ? BodyPart.LEFT_ARM : BodyPart.RIGHT_ARM;

        BodyPart part = data.charge(main) >= data.charge(off) ? main : off;
        boolean kick = !attacker.onGround() && data.charge(BodyPart.LEGS) >= MIN_CHARGE;
        if (kick) part = BodyPart.LEGS;
        float charge = data.charge(part);
        if (charge < MIN_CHARGE) return damage;

        ServerLevel level = (ServerLevel) attacker.level();
        long now = level.getGameTime();
        float chance = CEConfig.SPARK_CHANCE.get().floatValue() + charge / 100F * 0.08F;
        if (now - data.investedAt(part) <= 30) chance *= 2;      // влил прямо перед ударом
        if (now < data.getLong("zoneUntil")) chance += 0.10F;    // серия после разряда
        boolean spark = attacker.getRandom().nextFloat() < chance;

        float result = damage + charge * (kick ? 0.10F : 0.08F);
        data.setCharge(part, 0);

        Vec3 dir = target.position().subtract(attacker.position()).normalize();
        Vec3 hit = target.position().add(0, target.getBbHeight() * 0.6, 0).subtract(dir.scale(target.getBbWidth() * 0.5));
        target.knockback(0.4 + charge / 100.0, -dir.x, -dir.z);

        if (spark) {
            result *= 2.5F;
            data.setLong("zoneUntil", now + 200);
            data.setCe(data.ce() + CEConfig.MAX_CE.get() * 0.25F);
            Effects.spark(level, hit, dir);
            Effects.sound(target, SoundEvents.LIGHTNING_BOLT_IMPACT, 1.5F, 0.6F);
            Effects.sound(target, SoundEvents.GENERIC_EXPLODE, 0.8F, 1.4F);
            target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 30, 3));
            if (attacker instanceof ServerPlayer sp) {
                sp.displayClientMessage(Component.translatable("message.cursedarts.spark"), true);
            }
        } else {
            Effects.burst(level, ModContent.CE_FLAME.get(), hit, 25, 0.25, 0.15);
            Effects.burst(level, ModContent.CE_SPARK.get(), hit, 12, 0.2, 0.35);
            Effects.ring(level, ParticleTypes.POOF, hit, dir, 0.4);
            Effects.sound(target, SoundEvents.PLAYER_ATTACK_KNOCKBACK, 1.2F, 0.6F);
        }
        Net.animate(attacker, kick ? "kick" : part == BodyPart.RIGHT_ARM ? "punch_right" : "punch_left");
        return result;
    }
}

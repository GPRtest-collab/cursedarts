package dev.cursedarts.core;

import dev.cursedarts.net.Net;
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

    public record Hit(float damage, boolean cursed, boolean flash) {}

    /** Итог ближнего удара с учётом вложенной CE. */
    public static Hit onMeleeHit(LivingEntity attacker, LivingEntity target, float damage) {
        CEData data = CEData.of(attacker);
        boolean sneakingPlayer = attacker instanceof net.minecraft.world.entity.player.Player && attacker.isShiftKeyDown();
        if (!sneakingPlayer && Weapons.armed(attacker)) return Weapons.hit(attacker, target, damage);
        boolean rightHanded = attacker.getMainArm() == HumanoidArm.RIGHT;
        BodyPart main = rightHanded ? BodyPart.RIGHT_ARM : BodyPart.LEFT_ARM;
        BodyPart off = rightHanded ? BodyPart.LEFT_ARM : BodyPart.RIGHT_ARM;

        BodyPart part = data.charge(main) >= data.charge(off) ? main : off;
        // Shift + удар: пинок вместо кулака
        boolean sneakKick = attacker instanceof net.minecraft.world.entity.player.Player && attacker.isShiftKeyDown();
        boolean kick = sneakKick || !attacker.onGround() && data.charge(BodyPart.LEGS) >= MIN_CHARGE;
        if (kick) part = BodyPart.LEGS;
        // с клинком в руке бьёт клинок: пока рука не залита полностью, это обычный удар без траты заряда
        else if (attacker instanceof net.minecraft.world.entity.player.Player && Weapons.blade(attacker.getMainHandItem())) return new Hit(damage, false, false);
        float charge = data.charge(part);
        if (sneakKick) {
            Vec3 away = target.position().subtract(attacker.position()).multiply(1, 0, 1).normalize();
            target.knockback(1.8, -away.x, -away.z);
            Effects.sound(target, SoundEvents.PLAYER_ATTACK_KNOCKBACK, 1.0F, 0.9F);
            if (charge < MIN_CHARGE) {
                Net.animate(attacker, "kick");
                return new Hit(damage, false, false);
            }
        }
        if (charge < MIN_CHARGE) return new Hit(damage, false, false);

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
        target.knockback((sneakKick ? 1.4 : 0.4) + charge / 100.0, -dir.x, -dir.z);
        // в Anime Style удар отправляет цель в полёт, способный проломить стену
        if (WorldSettings.get(level.getServer()).animeStyle && !CEData.of(target).flag("guard")) {
            Impact.launch(target, attacker, dir, (spark ? 2.2 : 1.0) + charge / 100.0);
        }

        if (spark) {
            result *= 2.5F;
            blackFlash(attacker, target, hit, dir);
        } else {
            Effects.burst(level, Effects.flame(data.color()), hit, 25, 0.25, 0.15);
            Effects.burst(level, Effects.spark(data.color()), hit, 12, 0.2, 0.35);
            Effects.airRing(level, hit, dir, 0.9F);
            Effects.sound(target, SoundEvents.PLAYER_ATTACK_KNOCKBACK, 1.2F, 0.6F);
        }
        Net.animate(attacker, kick ? "kick" : part == BodyPart.RIGHT_ARM ? "punch_right" : "punch_left");
        return new Hit(result, true, spark);
    }

    static void blackFlash(LivingEntity attacker, LivingEntity target, net.minecraft.world.phys.Vec3 hit, net.minecraft.world.phys.Vec3 dir) {
        CEData data = CEData.of(attacker);
        ServerLevel level = (ServerLevel) attacker.level();
        long now = level.getGameTime();
        data.setLong("zoneUntil", now + 200);
        data.setCe(data.ce() + data.maxCe() * 0.25F);
        Effects.blackFlash(level, hit, dir);
        Effects.sound(target, SoundEvents.LIGHTNING_BOLT_IMPACT, 1.5F, 0.6F);
        Effects.sound(target, SoundEvents.GENERIC_EXPLODE, 0.8F, 1.4F);
        target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 30, 3));
        if (attacker instanceof ServerPlayer sp) {
            Awakening.blackFlash(sp);
            sp.displayClientMessage(Component.translatable("message.cursedarts.spark"), true);
        }
    }
}

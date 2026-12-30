package dev.cursedarts.technique;

import dev.cursedarts.core.*;
import dev.cursedarts.entity.FlameArrowEntity;
import dev.cursedarts.entity.SlashEntity;
import dev.cursedarts.net.Net;
import dev.cursedarts.technique.domain.Domain;
import dev.cursedarts.technique.domain.ShrineDomain;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** Shrine: Dismantle (летящий разрез), Cleave (разрез вблизи по силе цели), Fuga (огненная стрела). */
public class Shrine implements Technique {
    private static final Domain DOMAIN = new ShrineDomain();

    @Override
    public String id() { return "shrine"; }

    @Override
    public List<String> abilities() { return List.of("dismantle", "cleave", "fuga", "cutting_touch"); }

    @Override
    public Domain domain() { return DOMAIN; }

    private static BodyPart arm(ServerPlayer p) {
        CEData d = CEData.of(p);
        return d.charge(BodyPart.RIGHT_ARM) >= d.charge(BodyPart.LEFT_ARM) ? BodyPart.RIGHT_ARM : BodyPart.LEFT_ARM;
    }

    /** Проверяет заряд руки и запас CE, при успехе списывает. */
    private static boolean pay(ServerPlayer p, BodyPart part, float charge, float ce) {
        CEData d = CEData.of(p);
        if (d.charge(part) < charge || d.ce() < ce) {
            dev.cursedarts.core.Tips.show(p, (d.ce() < ce ? "no_ce" : "need_arm"));
            return false;
        }
        d.setCharge(part, d.charge(part) - charge);
        d.spend(ce);
        return true;
    }

    @Override
    public void use(ServerPlayer player, int ability, boolean sneaking) {
        CEData data = CEData.of(player);
        ServerLevel level = player.serverLevel();
        long now = level.getGameTime();
        if (ability == 3) { Touch.toggle(player); return; }
        String key = "cd_" + ability;
        if (now < data.getLong(key)) return;

        switch (ability) {
            case 0 -> {
                if (sneaking) { // взмах двумя руками: по разрезу с каждой
                    if (data.charge(BodyPart.RIGHT_ARM) < 18 || data.charge(BodyPart.LEFT_ARM) < 18 || data.ce() < 22) {
                        dev.cursedarts.core.Tips.show(player, data.ce() < 22 ? "no_ce" : "need_both_arms");
                        return;
                    }
                    data.setCharge(BodyPart.RIGHT_ARM, data.charge(BodyPart.RIGHT_ARM) - 18);
                    data.setCharge(BodyPart.LEFT_ARM, data.charge(BodyPart.LEFT_ARM) - 18);
                    data.spend(22);
                    crossDismantle(level, player, player.getLookAngle());
                    Net.animate(player, "slash_both");
                    data.setLong(key, now + 30);
                } else {
                    BodyPart part = arm(player);
                    if (!pay(player, part, 15, 10)) return;
                    dismantle(level, player, player.getLookAngle());
                    Net.animate(player, part == BodyPart.RIGHT_ARM ? "slash_right" : "slash_left");
                    data.setLong(key, now + 8);
                }
            }
            case 1 -> {
                LivingEntity target = aimLiving(player, 5);
                if (target == null) return;
                BodyPart part = arm(player);
                float charge = data.charge(part);
                if (!pay(player, part, 40, 25)) return;
                cleave(level, player, target, charge);
                Net.animate(player, part == BodyPart.RIGHT_ARM ? "slash_right" : "slash_left");
                data.setLong(key, now + 40);
            }
            case 2 -> {
                if (data.charge(BodyPart.RIGHT_ARM) < 50 || data.charge(BodyPart.LEFT_ARM) < 50 || data.ce() < 100) {
                    dev.cursedarts.core.Tips.show(player, "need_fuga");
                    return;
                }
                // стрела натянута и ждёт, пока клавишу отпустят
                data.setInt("hold", 2);
                data.setLong("holdStart", now);
                Effects.sound(player, SoundEvents.FIRECHARGE_USE, 1.0F, 1.4F);
                Net.syncVisual(player);
            }
            default -> {}
        }
    }

    @Override
    public void release(ServerPlayer player, int hold) {
        if (hold != 2) return;
        CEData data = CEData.of(player);
        if (data.charge(BodyPart.RIGHT_ARM) < 50 || data.charge(BodyPart.LEFT_ARM) < 50 || data.ce() < 100) {
            dev.cursedarts.core.Tips.show(player, "need_fuga");
            return;
        }
        ServerLevel level = player.serverLevel();
        long now = level.getGameTime();
        float drawn = Math.min(1, (now - data.getLong("holdStart")) / 40F); // дольше держишь, сильнее взрыв
        data.setCharge(BodyPart.RIGHT_ARM, data.charge(BodyPart.RIGHT_ARM) - 50);
        data.setCharge(BodyPart.LEFT_ARM, data.charge(BodyPart.LEFT_ARM) - 50);
        data.spend(100);
        FlameArrowEntity.shoot(level, player, player.getLookAngle(), 4.0F + drawn * 1.5F);
        Net.animate(player, "bow_release");
        Effects.sound(player, SoundEvents.FIRECHARGE_USE, 1.5F, 0.6F);
        data.setLong("cd_2", now + 600);
    }

    private static void dismantle(ServerLevel level, LivingEntity user, Vec3 look) {
        Vec3 from = user.getEyePosition().add(look.scale(0.8)).add(0, -0.25, 0);
        SlashEntity.spawn(level, user, from, look.normalize().scale(1.8), 2.6F, user.getRandom().nextFloat() * 180 - 90, 7.0F, 16);
        Effects.sound(user, SoundEvents.PLAYER_ATTACK_SWEEP, 1.4F, 1.6F);
    }

    /** Два разреза крест-накрест, по одному от каждой руки; попадают оба. */
    private static void crossDismantle(ServerLevel level, LivingEntity user, Vec3 look) {
        Vec3 from = user.getEyePosition().add(look.scale(0.8)).add(0, -0.25, 0);
        Vec3 side = look.cross(new Vec3(0, 1, 0)).normalize().scale(0.3);
        for (int hand = -1; hand <= 1; hand += 2) {
            SlashEntity.spawn(level, user, from.add(side.scale(hand)), look.normalize().scale(1.8), 2.6F, 35 * hand, 7.0F, 16)
                    .stack();
        }
        Effects.sound(user, SoundEvents.PLAYER_ATTACK_SWEEP, 1.4F, 1.6F);
        Effects.sound(user, SoundEvents.PLAYER_ATTACK_SWEEP, 1.4F, 1.1F);
    }

    private static void cleave(ServerLevel level, LivingEntity user, LivingEntity target, float charge) {
        float damage = 5 + charge * 0.08F + Math.min(30, target.getMaxHealth() * 0.15F);
        Vec3 center = target.getBoundingBox().getCenter();
        Vec3 facing = center.subtract(user.getEyePosition()).normalize();
        for (int i = 0; i < 6; i++) {
            Vec3 at = center.add((user.getRandom().nextFloat() - 0.5) * target.getBbWidth(),
                    (user.getRandom().nextFloat() - 0.5) * target.getBbHeight(), 0);
            SlashEntity.visual(level, at, facing, 1.2F + target.getBbWidth(), i * 63 + user.getRandom().nextInt(30), 5 + i);
        }
        target.invulnerableTime = 0;
        target.hurt(user.damageSources().indirectMagic(user, user), damage);
        Effects.burst(level, Effects.spark(0xFFFFFF), center, 25, 0.2, 0.5);
        Effects.sound(target, SoundEvents.PLAYER_ATTACK_SWEEP, 1.8F, 0.6F);
        Effects.sound(target, SoundEvents.PLAYER_ATTACK_CRIT, 1.5F, 0.7F);
    }

    private static LivingEntity aimLiving(ServerPlayer player, double range) {
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle();
        LivingEntity best = null;
        double bestScore = 0.85;
        for (LivingEntity e : player.level().getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(range),
                e -> e != player && e.isAlive() && !e.isAlliedTo(player))) {
            Vec3 to = e.getBoundingBox().getCenter().subtract(eye);
            double score = to.normalize().dot(look);
            if (to.length() <= range && score > bestScore && player.hasLineOfSight(e)) {
                best = e;
                bestScore = score;
            }
        }
        return best;
    }

    @Override
    public void useByMob(Mob mob, LivingEntity target) {
        ServerLevel level = (ServerLevel) mob.level();
        if (mob.distanceTo(target) < 3.5) cleave(level, mob, target, 40);
        else dismantle(level, mob, target.getBoundingBox().getCenter().subtract(mob.getEyePosition()));
        Net.animate(mob, "slash_right");
    }
}

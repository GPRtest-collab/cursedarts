package dev.cursedarts.core;

import dev.cursedarts.net.Net;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

public final class Movement {
    public static void leap(ServerPlayer player) {
        CEData data = CEData.of(player);
        float charge = data.charge(BodyPart.LEGS);
        if (charge < 20 || !player.onGround() || player.isPassenger()) return;
        data.setCharge(BodyPart.LEGS, 0);

        ServerLevel level = player.serverLevel();
        Vec3 look = player.getLookAngle();
        double power = 0.8 + charge / 100.0 * 1.6;
        player.setDeltaMovement(look.x * power, Math.max(0.35, look.y * power * 0.8 + 0.3), look.z * power);
        player.hurtMarked = true;
        data.setLong("leapStart", level.getGameTime());
        data.setInt("leapPower", (int) charge);

        Effects.breakGround(level, player, player.blockPosition(), 1.2 + charge / 60.0);
        Effects.burst(level, Effects.flame(data.color()), player.position(), 30, 0.4, 0.2);
        Effects.airRing(level, player.position().add(0, 0.15, 0), new Vec3(0, 1, 0), 2.0F);
        Effects.sound(player, SoundEvents.GENERIC_EXPLODE, 0.6F, 1.6F);
        Net.animate(player, "dash");
    }

    /** Приземление после рывка: пыль, удар по ближним, без урона от падения. */
    public static void tickLeap(LivingEntity entity) {
        CEData data = CEData.of(entity);
        long start = data.getLong("leapStart");
        if (start == 0) return;
        long age = entity.level().getGameTime() - start;
        ServerLevel level = (ServerLevel) entity.level();
        if (age < 10) Effects.burst(level, Effects.spark(data.color()), entity.position(), 4, 0.2, 0.05);
        if (age > 6 && (entity.onGround() || entity.isInWater() || age > 200)) {
            data.setLong("leapStart", 0);
            if (!entity.onGround()) return;
            double radius = 1.0 + data.getInt("leapPower") / 50.0;
            Effects.breakGround(level, entity, entity.blockPosition(), radius);
            Impact.crater(level, entity, entity.blockPosition().below(), radius);
            Effects.sound(entity, SoundEvents.GENERIC_EXPLODE, 0.5F, 1.8F);
            for (LivingEntity other : level.getEntitiesOfClass(LivingEntity.class, entity.getBoundingBox().inflate(radius),
                    o -> o != entity && !o.isAlliedTo(entity))) {
                Vec3 d = other.position().subtract(entity.position());
                other.knockback(0.8, -d.x, -d.z);
            }
        }
    }
}

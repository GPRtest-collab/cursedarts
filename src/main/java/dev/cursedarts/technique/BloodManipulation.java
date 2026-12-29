package dev.cursedarts.technique;

import dev.cursedarts.core.*;
import dev.cursedarts.entity.BloodBeamEntity;
import dev.cursedarts.entity.BloodDiscEntity;
import dev.cursedarts.entity.BloodOrbEntity;
import dev.cursedarts.net.Net;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;

import java.util.Comparator;
import java.util.List;

/** Blood Manipulation: шарики крови и три способа пустить их в дело. */
public class BloodManipulation implements Technique {
    public static final int HOLD = 4;
    private static final int MAX_ORBS = 4;
    private static final int TAP_TICKS = 8, STREAM_TICKS = 60;

    @Override
    public String id() { return "blood_manipulation"; }

    @Override
    public List<String> abilities() { return List.of("convergence", "piercing_blood", "supernova", "slicing_exorcism"); }

    private static List<BloodOrbEntity> orbs(LivingEntity user, int mode) {
        List<BloodOrbEntity> list = user.level().getEntitiesOfClass(BloodOrbEntity.class, user.getBoundingBox().inflate(48),
                o -> o.ownedBy(user) && o.mode() == mode && !o.isRemoved());
        list.sort(Comparator.comparingInt(BloodOrbEntity::slot));
        return list;
    }

    private static void say(ServerPlayer p, String key) {
        p.displayClientMessage(Component.translatable("message.cursedarts." + key), true);
    }

    private static boolean pay(ServerPlayer p, float ce) {
        CEData data = CEData.of(p);
        if (data.ce() < ce) {
            say(p, "no_ce");
            return false;
        }
        data.spend(ce);
        return true;
    }

    private static boolean hasArm(ServerPlayer p) {
        if (!Limbs.armless(p)) return true;
        say(p, "need_arm");
        return false;
    }

    @Override
    public void use(ServerPlayer player, int ability, boolean sneaking) {
        CEData data = CEData.of(player);
        ServerLevel level = player.serverLevel();
        long now = level.getGameTime();
        String key = "cd_" + ability;
        if (now < data.getLong(key)) return;

        switch (ability) {
            case 0 -> converge(player, now);
            case 1 -> {
                if (Limbs.lost(player, Limbs.RIGHT_ARM) || Limbs.lost(player, Limbs.LEFT_ARM)) { say(player, "need_both_arms"); return; }
                List<BloodOrbEntity> orbit = orbs(player, BloodOrbEntity.ORBIT);
                if (orbit.isEmpty()) { say(player, "no_blood"); return; }
                if (!pay(player, 10)) return;
                orbit.get(orbit.size() - 1).toHands();
                data.setInt("hold", HOLD);
                data.setLong("holdStart", now);
                data.setFlag("streaming", false);
                Effects.sound(player, SoundEvents.HONEY_BLOCK_SLIDE, 1.5F, 1.4F);
                Net.syncVisual(player);
            }
            case 2 -> {
                List<BloodOrbEntity> flying = orbs(player, BloodOrbEntity.NOVA);
                if (!flying.isEmpty()) {
                    flying.forEach(BloodOrbEntity::explode);
                    data.setLong(key, now + 10);
                    return;
                }
                if (!hasArm(player)) return;
                List<BloodOrbEntity> orbit = orbs(player, BloodOrbEntity.ORBIT);
                if (orbit.isEmpty()) { say(player, "no_blood"); return; }
                if (!pay(player, 10)) return;
                var look = player.getLookAngle();
                orbit.get(orbit.size() - 1).launch(player.getEyePosition().add(look.scale(0.8)).add(0, -0.3, 0), look);
                Net.animate(player, Limbs.lost(player, Limbs.RIGHT_ARM) ? "slash_left" : "slash_right");
                Effects.sound(player, SoundEvents.PLAYER_ATTACK_SWEEP, 1.0F, 1.2F);
                data.setLong(key, now + 8);
            }
            case 3 -> {
                if (!hasArm(player)) return;
                List<BloodOrbEntity> orbit = orbs(player, BloodOrbEntity.ORBIT);
                if (orbit.size() < 2) { say(player, "need_two_orbs"); return; }
                if (!pay(player, 20)) return;
                orbit.get(orbit.size() - 1).toHands();
                orbit.get(orbit.size() - 2).toHands();
                data.setLong("sliceAt", now + 10);
                Net.animate(player, "compress");
                Effects.sound(player, SoundEvents.HONEY_BLOCK_SLIDE, 1.5F, 0.7F);
                data.setLong(key, now + 40);
            }
            default -> {}
        }
    }

    /** Отдаёт сердечко и собирает из крови новый шарик. */
    private static void converge(ServerPlayer player, long now) {
        CEData data = CEData.of(player);
        if (player.isInWaterRainOrBubble()) { say(player, "blood_washed"); return; }
        List<BloodOrbEntity> orbit = orbs(player, BloodOrbEntity.ORBIT);
        if (orbit.size() >= MAX_ORBS) { say(player, "max_orbs"); return; }
        if (player.getHealth() <= 2 && !player.isCreative()) { say(player, "no_blood_left"); return; }
        if (!pay(player, 8)) return;
        if (!player.isCreative()) player.setHealth(player.getHealth() - 2);
        int slot = 0;
        while (slot < MAX_ORBS) {
            int candidate = slot;
            if (orbit.stream().noneMatch(o -> o.slot() == candidate)) break;
            slot++;
        }
        BloodOrbEntity.spawn(player.serverLevel(), player, slot);
        Effects.sound(player, SoundEvents.SLIME_BLOCK_BREAK, 1.0F, 1.5F);
        data.setLong("cd_0", now + 12);
    }

    @Override
    public void release(ServerPlayer player, int hold) {
        if (hold != HOLD) return;
        CEData data = CEData.of(player);
        data.setLong("cd_1", player.level().getGameTime() + 30);
        if (!data.flag("streaming")) fire(player, false); // короткое нажатие: один сильный выстрел
    }

    private static void fire(LivingEntity user, boolean stream) {
        BloodBeamEntity.spawn((ServerLevel) user.level(), user, stream);
        Effects.sound(user, SoundEvents.TRIDENT_RIPTIDE_1, 1.0F, 1.7F);
        Effects.sound(user, SoundEvents.SLIME_BLOCK_BREAK, 1.5F, 0.8F);
    }

    /** Тик игрока: вода смывает шарики, удержание переходит в струю, диск летит после сжатия. */
    public static void tick(ServerPlayer player) {
        CEData data = CEData.of(player);
        long now = player.level().getGameTime();
        if (now % 5 == 0 && player.isInWaterRainOrBubble()) {
            List<BloodOrbEntity> orbit = orbs(player, BloodOrbEntity.ORBIT);
            if (!orbit.isEmpty()) {
                orbit.forEach(BloodOrbEntity::splash);
                say(player, "blood_washed");
            }
        }
        if (data.getInt("hold") == HOLD) {
            long held = now - data.getLong("holdStart");
            if (held >= TAP_TICKS && !data.flag("streaming")) {
                data.setFlag("streaming", true);
                fire(player, true);
            }
            if (held >= TAP_TICKS + STREAM_TICKS) {
                data.setInt("hold", 0);
                data.setLong("cd_1", now + 40);
                Net.syncVisual(player);
            }
        }
        long sliceAt = data.getLong("sliceAt");
        if (sliceAt != 0 && now >= sliceAt) {
            data.setLong("sliceAt", 0);
            if (player.isAlive() && !Limbs.armless(player) && "blood_manipulation".equals(data.technique())) {
                BloodDiscEntity.spawn(player.serverLevel(), player, player.getLookAngle());
                Net.animate(player, "throw");
            }
        }
    }

    @Override
    public void useByMob(Mob mob, LivingEntity target) {
        ServerLevel level = (ServerLevel) mob.level();
        mob.getLookControl().setLookAt(target);
        var direction = target.getBoundingBox().getCenter().subtract(mob.getEyePosition());
        mob.setYRot((float) Math.toDegrees(Math.atan2(-direction.x, direction.z)));
        mob.setYHeadRot(mob.getYRot());
        mob.setXRot((float) -Math.toDegrees(Math.atan2(direction.y, direction.horizontalDistance())));
        if (mob.getRandom().nextFloat() < 0.35F) {
            BloodDiscEntity.spawn(level, mob, direction);
            Net.animate(mob, "slash_right");
        } else {
            fire(mob, false);
            Net.animate(mob, "punch_right");
        }
    }
}

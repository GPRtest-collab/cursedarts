package dev.cursedarts.technique;

import dev.cursedarts.core.*;
import dev.cursedarts.entity.*;
import dev.cursedarts.net.Net;
import dev.cursedarts.technique.domain.Domain;
import dev.cursedarts.technique.domain.TidesDomain;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** Disaster Tides: напор воды изо рта, приливная волна и стая водяных сикигами. */
public class DisasterTides implements Technique {
    public static final int SURGE_HOLD = 7;
    public static final int SURGE_MAX = 100; // тиков струи при полном запасе (5 секунд)
    private static final double SURGE_RANGE = 10;
    private static final Domain DOMAIN = new TidesDomain();

    @Override
    public String id() { return "disaster_tides"; }

    @Override
    public List<String> abilities() { return List.of("select", "surge", "tidal_wave", "shikigami"); }

    @Override
    public Domain domain() { return DOMAIN; }

    private static void say(ServerPlayer p, String key) { Tips.show(p, key); }

    @Override
    public void use(ServerPlayer player, int ability, boolean sneaking) {
        CEData data = CEData.of(player);
        ServerLevel level = player.serverLevel();
        long now = level.getGameTime();
        if (ability == 0) {
            Selection.toggle(player, Selection.aim(player, e -> true), e -> true);
            return;
        }
        int move = ability - 1; // 0 напор, 1 волна, 2 сикигами
        if (now < data.getLong("tide_cd_" + move) || data.getInt("spray") > 0) return;
        switch (move) {
            case 0 -> {
                if (data.ce() < 5) { say(player, "no_ce"); return; }
                data.setInt("hold", SURGE_HOLD);
                data.setInt("surge", 0);
                Net.syncVisual(player);
            }
            case 1 -> {
                if (data.ce() < 30) { say(player, "no_ce"); return; }
                data.spend(30);
                WaveEntity.spawn(level, player, player.getYRot());
                Net.animate(player, "throw");
                data.setLong("tide_cd_1", now + 70);
            }
            case 2 -> {
                if (data.ce() < 25) { say(player, "no_ce"); return; }
                data.spend(25);
                volley(level, player, Selection.get(player, e -> true));
                Net.animate(player, "punch_right");
                data.setLong("tide_cd_2", now + 100);
            }
            default -> {}
        }
    }

    @Override
    public void release(ServerPlayer player, int hold) {
        if (hold != SURGE_HOLD) return;
        CEData data = CEData.of(player);
        int surge = data.getInt("surge");
        if (surge <= 0) return;
        data.setInt("spray", Math.max(10, surge));
        Effects.sound(player, SoundEvents.PLAYER_SPLASH_HIGH_SPEED, 1.2F, 1.1F);
    }

    /** Тик игрока: набор воды, пока клавиша зажата, и струя после отпускания. */
    public static void tick(ServerPlayer p) {
        CEData data = CEData.of(p);
        int spray = data.getInt("spray");
        int surge = data.getInt("surge");
        if (data.getInt("hold") == SURGE_HOLD) {
            if (surge < SURGE_MAX && data.ce() >= 0.8F) {
                data.spend(0.8F);
                data.setInt("surge", Math.min(SURGE_MAX, surge + 2));
                if (surge % 12 == 0) Effects.sound(p, SoundEvents.BUBBLE_COLUMN_UPWARDS_INSIDE, 1.0F, 0.6F + surge / 100F);
            }
        } else if (spray > 0) {
            if (!p.isAlive() || Guard.ceLocked(p)) spray = 1;
            else stream(p.serverLevel(), p, spray);
            spray--;
            data.setInt("spray", spray);
            data.setInt("surge", spray);
            if (spray == 0) data.setLong("tide_cd_0", p.level().getGameTime() + 60);
        } else if (surge > 0) {
            data.setInt("surge", 0); // удержание сорвали: вода пропала
        }
    }

    private static void stream(ServerLevel level, LivingEntity user, int left) {
        Vec3 look = user.getLookAngle();
        Vec3 mouth = user.getEyePosition().add(look.scale(0.4)).add(0, -0.2, 0);
        BlockHitResult hit = level.clip(new ClipContext(mouth, mouth.add(look.scale(SURGE_RANGE)),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, user));
        Vec3 end = hit.getType() == HitResult.Type.MISS ? mouth.add(look.scale(SURGE_RANGE)) : hit.getLocation();
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(mouth, end).inflate(0.8),
                e -> e != user && e.isAlive() && !e.isAlliedTo(user))) {
            AABB box = e.getBoundingBox().inflate(0.35);
            if (!box.contains(mouth) && box.clip(mouth, end).isEmpty()) continue;
            e.clearFire();
            e.push(look.x * 0.14, 0.03, look.z * 0.14);
            e.hurtMarked = true;
            if (left % 5 == 0) e.hurt(user.damageSources().indirectMagic(user, user), 1.5F);
        }
        if (left % 3 == 0) {
            double length = end.distanceTo(mouth);
            for (double d = 0.5; d < length + 0.5; d += 1) {
                Vec3 at = mouth.add(look.scale(Math.min(d, length)));
                quench(level, new AABB(at, at).inflate(0.9));
            }
            Effects.burst(level, ParticleTypes.SPLASH, end, 12, 0.3, 0.1);
            level.playSound(null, user.getX(), user.getY(), user.getZ(), SoundEvents.GENERIC_SPLASH, user.getSoundSource(), 0.5F, 1.4F);
        }
    }

    /** Вода гасит жуков, жерла и огонь и смывает кровь. */
    public static void quench(ServerLevel level, AABB area) {
        for (EmberEntity e : level.getEntitiesOfClass(EmberEntity.class, area)) {
            Effects.burst(level, ParticleTypes.CLOUD, e.position(), 6, 0.1, 0.02);
            level.playSound(null, e.getX(), e.getY(), e.getZ(), SoundEvents.FIRE_EXTINGUISH, e.getSoundSource(), 0.7F, 1.4F);
            e.discard();
        }
        for (VolcanoEntity v : level.getEntitiesOfClass(VolcanoEntity.class, area)) {
            Effects.burst(level, ParticleTypes.CLOUD, v.position(), 30, 0.4, 0.05);
            level.playSound(null, v.getX(), v.getY(), v.getZ(), SoundEvents.FIRE_EXTINGUISH, v.getSoundSource(), 1.5F, 0.8F);
            v.crumble();
        }
        for (BloodOrbEntity orb : level.getEntitiesOfClass(BloodOrbEntity.class, area)) orb.splash();
        for (BloodDiscEntity disc : level.getEntitiesOfClass(BloodDiscEntity.class, area)) disc.discard();
        for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(area.minX, area.minY, area.minZ),
                BlockPos.containing(area.maxX, area.maxY, area.maxZ))) {
            var state = level.getBlockState(pos);
            if (state.is(ModContent.EMBER_FIRE.get()) || state.is(Blocks.FIRE)) {
                level.removeBlock(pos, false);
                Effects.burst(level, ParticleTypes.SMOKE, Vec3.atCenterOf(pos), 4, 0.2, 0.01);
            }
        }
    }

    /** Пять рыб веером: по помеченным целям по очереди, иначе куда смотрит хозяин. */
    private static void volley(ServerLevel level, LivingEntity user, List<LivingEntity> marked) {
        Vec3 look = user.getLookAngle();
        Vec3 side = look.cross(new Vec3(0, 1, 0)).normalize();
        Vec3 from = user.getEyePosition().add(look.scale(0.8));
        for (int i = 0; i < 5; i++) {
            double s = (i - 2) * 0.28;
            Vec3 velocity = look.scale(0.55).add(side.scale(s * 0.9)).add(0, 0.35 - Math.abs(s) * 0.2, 0);
            ShikigamiEntity.spawn(level, user, from.add(side.scale(s)), velocity,
                    marked.isEmpty() ? null : marked.get(i % marked.size()), false);
        }
        Effects.burst(level, ParticleTypes.SPLASH, from, 40, 0.5, 0.2);
        Effects.sound(user, SoundEvents.DOLPHIN_SPLASH, 1.5F, 0.8F);
    }

    @Override
    public void useByMob(Mob mob, LivingEntity target) {
        ServerLevel level = (ServerLevel) mob.level();
        Vec3 to = target.getBoundingBox().getCenter().subtract(mob.getEyePosition());
        float yaw = (float) Math.toDegrees(Math.atan2(-to.x, to.z));
        mob.setYRot(yaw);
        mob.setYHeadRot(yaw);
        mob.setXRot((float) -Math.toDegrees(Math.atan2(to.y, to.horizontalDistance())));
        if (mob.distanceTo(target) < 6) WaveEntity.spawn(level, mob, yaw);
        else volley(level, mob, List.of(target));
        Net.animate(mob, "punch_right");
    }
}

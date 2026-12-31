package dev.cursedarts.entity;

import dev.cursedarts.core.Effects;
import dev.cursedarts.core.ModContent;
import dev.cursedarts.core.SimpleDomain;
import dev.cursedarts.technique.DisasterTides;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.Set;

/** Приливная волна: стена воды шириной пять блоков, проходит шесть вперёд. */
public class WaveEntity extends VisualEntity {
    public static final int LIFE = 12;
    private static final double SPEED = 0.5;
    private LivingEntity owner;
    private final Set<Integer> hit = new HashSet<>();

    public WaveEntity(EntityType<? extends WaveEntity> type, Level level) { super(type, level); }

    public static void spawn(ServerLevel level, LivingEntity owner, float yaw) {
        WaveEntity wave = new WaveEntity(ModContent.WAVE.get(), level);
        wave.owner = owner;
        Vec3 dir = Vec3.directionFromRotation(0, yaw);
        wave.setPos(owner.position().add(dir.scale(0.8)));
        wave.setYRot(yaw);
        level.addFreshEntity(wave);
        level.playSound(null, owner.getX(), owner.getY(), owner.getZ(), SoundEvents.PLAYER_SPLASH_HIGH_SPEED, owner.getSoundSource(), 2.0F, 0.6F);
    }

    @Override
    protected void defineSynchedData() {}

    @Override
    public void tick() {
        super.tick();
        Vec3 dir = Vec3.directionFromRotation(0, getYRot());
        Vec3 side = new Vec3(-dir.z, 0, dir.x);
        if (!(level() instanceof ServerLevel level)) {
            for (int i = 0; i < 8; i++) {
                Vec3 at = position().add(side.scale(random.nextDouble() * 5 - 2.5)).add(dir.scale(tickCount * SPEED + 0.3));
                level().addParticle(ParticleTypes.SPLASH, at.x, at.y + random.nextDouble() * 2.2, at.z, dir.x, 0.2, dir.z);
            }
            return;
        }
        if (owner == null || tickCount > LIFE) { discard(); return; }
        Vec3 front = position().add(dir.scale(tickCount * SPEED));
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(front, front).inflate(3.2, 2.5, 3.2),
                e -> e != owner && e.isAlive() && !e.isAlliedTo(owner))) {
            Vec3 to = e.position().subtract(front);
            if (Math.abs(to.dot(side)) > 2.5 + e.getBbWidth() / 2 || Math.abs(to.dot(dir)) > 1.0 || !hit.add(e.getId())) continue;
            if (SimpleDomain.active(e)) continue;
            e.clearFire();
            e.hurt(owner.damageSources().mobProjectile(this, owner), 6);
            e.setDeltaMovement(dir.x * 1.5, 0.45, dir.z * 1.5);
            e.hurtMarked = true;
        }
        for (double s = -2; s <= 2; s += 1) {
            Vec3 at = front.add(side.scale(s)).add(0, 1, 0);
            DisasterTides.quench(level, new AABB(at, at).inflate(0.6, 1.2, 0.6));
        }
        if (tickCount % 3 == 0) Effects.burst(level, ParticleTypes.BUBBLE_POP, front.add(0, 1.5, 0), 20, 1.6, 0.05);
    }
}

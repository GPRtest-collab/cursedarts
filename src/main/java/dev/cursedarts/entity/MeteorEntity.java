package dev.cursedarts.entity;

import dev.cursedarts.core.CEData;
import dev.cursedarts.core.Effects;
import dev.cursedarts.core.ModContent;
import dev.cursedarts.net.Net;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.phys.Vec3;

/** Maximum: Meteor. Растёт над головой, пока идёт каст, потом с разгоном падает в цель. */
public class MeteorEntity extends VisualEntity {
    public static final int CAST_TICKS = 50;
    public static final int HOLD = 6;
    private static final int FALL_TICKS = 45;
    private static final EntityDataAccessor<Boolean> FALLING = SynchedEntityData.defineId(MeteorEntity.class, EntityDataSerializers.BOOLEAN);
    private LivingEntity owner;
    private Vec3 start, target;
    private int fall;

    public MeteorEntity(EntityType<? extends MeteorEntity> type, Level level) { super(type, level); }

    public static void spawn(ServerLevel level, LivingEntity owner) {
        MeteorEntity m = new MeteorEntity(ModContent.METEOR.get(), level);
        m.owner = owner;
        m.setPos(owner.position().add(0, 7, 0));
        level.addFreshEntity(m);
    }

    public boolean falling() { return entityData.get(FALLING); }
    public boolean waitingFor(LivingEntity e) { return owner == e && !falling(); }

    public void launch(Vec3 at) {
        start = position();
        target = at;
        entityData.set(FALLING, true);
        level().playSound(null, getX(), getY(), getZ(), SoundEvents.ENDER_DRAGON_SHOOT, getSoundSource(), 4.0F, 0.5F);
    }

    @Override
    protected void defineSynchedData() { entityData.define(FALLING, false); }

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel level)) {
            for (int i = 0; i < 6; i++) {
                level().addParticle(i < 4 ? ParticleTypes.FLAME : ParticleTypes.LARGE_SMOKE,
                        getX() + random.nextGaussian() * 1.8, getY() + random.nextGaussian() * 1.8,
                        getZ() + random.nextGaussian() * 1.8, 0, 0.03, 0);
            }
            return;
        }
        if (owner == null) { discard(); return; }
        if (!falling()) {
            if (!owner.isAlive() || CEData.of(owner).getInt("hold") != HOLD) { discard(); return; }
            setPos(owner.position().add(0, 7, 0));
            if (tickCount == CAST_TICKS) Effects.sound(owner, SoundEvents.BEACON_POWER_SELECT, 2.0F, 0.5F);
            return;
        }
        float t = ++fall / (float) FALL_TICKS;
        setPos(start.lerp(target, t * t));
        if (fall >= FALL_TICKS) impact(level);
    }

    private void impact(ServerLevel level) {
        boolean grief = Effects.canGrief(level, owner);
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(8),
                e -> e != owner && e.isAlive() && !e.isAlliedTo(owner))) {
            if (e.distanceToSqr(target) > 64) continue;
            e.hurt(owner.damageSources().mobProjectile(this, owner), 24);
            e.setSecondsOnFire(8);
        }
        level.explode(this, target.x, target.y + 0.5, target.z, 7.0F, grief,
                grief ? Level.ExplosionInteraction.MOB : Level.ExplosionInteraction.NONE);
        if (grief) {
            for (int i = 0; i < 70; i++) {
                BlockPos pos = BlockPos.containing(target.x + random.nextGaussian() * 3.5, target.y + 3, target.z + random.nextGaussian() * 3.5);
                for (int down = 0; down < 10 && level.getBlockState(pos.below()).isAir(); down++) pos = pos.below();
                if (level.getBlockState(pos).isAir() && BaseFireBlock.canBePlacedAt(level, pos, net.minecraft.core.Direction.UP)
                        && (!(owner instanceof ServerPlayer p) || level.mayInteract(p, pos))) {
                    level.setBlockAndUpdate(pos, BaseFireBlock.getState(level, pos));
                }
            }
        }
        Effects.airRing(level, target.add(0, 0.3, 0), new Vec3(0, 1, 0), 12);
        level.sendParticles(ParticleTypes.FLAME, target.x, target.y + 1, target.z, 400, 2.5, 2.0, 2.5, 0.2);
        level.sendParticles(ParticleTypes.LAVA, target.x, target.y + 1, target.z, 80, 3, 1, 3, 0);
        level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, target.x, target.y + 1, target.z, 3, 2, 1, 2, 0);
        for (ServerPlayer p : level.players()) {
            double d = p.position().distanceTo(target);
            if (d < 48) Net.shake(p, (float) (1.0 - d / 48), 30);
        }
        discard();
    }
}

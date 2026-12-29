package dev.cursedarts.entity;

import dev.cursedarts.core.CEData;
import dev.cursedarts.core.Effects;
import dev.cursedarts.core.Limbs;
import dev.cursedarts.core.ModContent;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Piercing Blood: луч, который выходит из рук и поворачивается вслед за взглядом. */
public class BloodBeamEntity extends VisualEntity {
    public static final double RANGE = 32;
    private static final EntityDataAccessor<Integer> OWNER = SynchedEntityData.defineId(BloodBeamEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> LENGTH = SynchedEntityData.defineId(BloodBeamEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Boolean> STREAM = SynchedEntityData.defineId(BloodBeamEntity.class, EntityDataSerializers.BOOLEAN);

    public BloodBeamEntity(EntityType<? extends BloodBeamEntity> type, Level level) { super(type, level); }

    /** stream=false: один сильный выстрел; true: струя, пока удерживают клавишу. */
    public static void spawn(ServerLevel level, LivingEntity owner, boolean stream) {
        BloodBeamEntity beam = new BloodBeamEntity(ModContent.BLOOD_BEAM.get(), level);
        beam.entityData.set(OWNER, owner.getId());
        beam.entityData.set(STREAM, stream);
        beam.setPos(owner.getEyePosition());
        beam.trace(owner, stream ? 1.5F : 7.0F); // выстрел бьёт как один Dismantle
        level.addFreshEntity(beam);
    }

    public Entity owner() { return level().getEntity(entityData.get(OWNER)); }
    public float length() { return entityData.get(LENGTH); }
    public boolean stream() { return entityData.get(STREAM); }

    public static Vec3 start(Entity owner, Vec3 eye, Vec3 look) {
        return eye.add(look.scale(0.8)).add(0, -0.35, 0);
    }

    private void trace(LivingEntity owner, float damage) {
        ServerLevel level = (ServerLevel) level();
        Vec3 look = owner.getLookAngle();
        Vec3 from = start(owner, owner.getEyePosition(), look);
        Vec3 to = from.add(look.scale(RANGE));
        HitResult wall = level.clip(new ClipContext(owner.getEyePosition(), to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        Vec3 end = wall.getType() == HitResult.Type.MISS ? to : wall.getLocation();
        entityData.set(LENGTH, (float) Math.max(0, end.subtract(from).dot(look)));
        if (damage <= 0) return;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().minmax(
                new net.minecraft.world.phys.AABB(from, end)).inflate(1), e -> e != owner && e.isAlive() && !e.isAlliedTo(owner))) {
            var box = e.getBoundingBox().inflate(0.3);
            if (!box.contains(from) && box.clip(owner.getEyePosition(), end).isEmpty()) continue;
            e.invulnerableTime = 0;
            e.hurt(owner.damageSources().mobProjectile(this, owner), damage);
            Effects.burst(level, Limbs.BLOOD, e.getBoundingBox().getCenter(), 12, 0.2, 0.1);
        }
        if (wall.getType() != HitResult.Type.MISS) Effects.burst(level, Limbs.BLOOD, end, 8, 0.1, 0.1);
    }

    @Override
    protected void defineSynchedData() {
        entityData.define(OWNER, -1);
        entityData.define(LENGTH, 0F);
        entityData.define(STREAM, false);
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) return;
        if (!(owner() instanceof LivingEntity owner) || !owner.isAlive()) {
            discard();
            return;
        }
        setPos(owner.getEyePosition());
        if (!stream()) {
            if (tickCount > 6) discard();
            return;
        }
        if (CEData.of(owner).getInt("hold") != 4) {
            discard();
            return;
        }
        trace(owner, tickCount % 5 == 0 ? 1.5F : 0);
    }
}

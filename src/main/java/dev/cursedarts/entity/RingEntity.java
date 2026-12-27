package dev.cursedarts.entity;

import dev.cursedarts.core.ModContent;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

public class RingEntity extends VisualEntity {
    public static final int LIFETIME = 8;
    private static final EntityDataAccessor<Vector3f> NORMAL = SynchedEntityData.defineId(RingEntity.class, EntityDataSerializers.VECTOR3);
    private static final EntityDataAccessor<Float> RADIUS = SynchedEntityData.defineId(RingEntity.class, EntityDataSerializers.FLOAT);

    public RingEntity(EntityType<? extends RingEntity> type, Level level) { super(type, level); }

    public static void spawn(ServerLevel level, Vec3 at, Vec3 normal, float radius) {
        RingEntity ring = new RingEntity(ModContent.RING.get(), level);
        ring.setPos(at);
        ring.entityData.set(NORMAL, normal.normalize().toVector3f());
        ring.entityData.set(RADIUS, radius);
        level.addFreshEntity(ring);
    }

    public Vector3f normal() { return entityData.get(NORMAL); }
    public float radius() { return entityData.get(RADIUS); }

    @Override
    protected void defineSynchedData() {
        entityData.define(NORMAL, new Vector3f(0, 1, 0));
        entityData.define(RADIUS, 1F);
    }

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide && tickCount >= LIFETIME) discard();
    }
}

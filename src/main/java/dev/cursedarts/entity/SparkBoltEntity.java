package dev.cursedarts.entity;

import dev.cursedarts.core.ModContent;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkHooks;
import org.joml.Vector3f;

/** Чисто визуальная сущность: объёмная ветвящаяся молния. */
public class SparkBoltEntity extends Entity {
    public static final int LIFETIME = 12;
    private static final EntityDataAccessor<Vector3f> OFFSET =
            SynchedEntityData.defineId(SparkBoltEntity.class, EntityDataSerializers.VECTOR3);

    public SparkBoltEntity(EntityType<? extends SparkBoltEntity> type, Level level) {
        super(type, level);
        noPhysics = true;
        noCulling = true;
    }

    public static void spawn(ServerLevel level, Vec3 from, Vec3 direction, float length) {
        SparkBoltEntity bolt = new SparkBoltEntity(ModContent.SPARK_BOLT.get(), level);
        bolt.setPos(from);
        bolt.entityData.set(OFFSET, direction.normalize().scale(length).toVector3f());
        level.addFreshEntity(bolt);
    }

    public Vector3f offset() { return entityData.get(OFFSET); }

    @Override
    protected void defineSynchedData() {
        entityData.define(OFFSET, new Vector3f(0, 1, 0));
    }

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide && tickCount >= LIFETIME) discard();
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {}

    @Override
    public Packet<ClientGamePacketListener> getAddEntityPacket() {
        return NetworkHooks.getEntitySpawningPacket(this);
    }
}

package dev.cursedarts.entity;

import dev.cursedarts.core.Limbs;
import dev.cursedarts.core.ModContent;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.Optional;
import java.util.UUID;

/** Отрубленная конечность: падает, лежит несколько секунд и пропадает. */
public class SeveredLimbEntity extends VisualEntity {
    private static final EntityDataAccessor<Integer> LIMB = SynchedEntityData.defineId(SeveredLimbEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Optional<UUID>> OWNER =
            SynchedEntityData.defineId(SeveredLimbEntity.class, EntityDataSerializers.OPTIONAL_UUID);

    public SeveredLimbEntity(EntityType<? extends SeveredLimbEntity> type, Level level) {
        super(type, level);
        noPhysics = false;
    }

    public static void spawn(ServerLevel level, LivingEntity owner, int limb) {
        SeveredLimbEntity e = new SeveredLimbEntity(ModContent.SEVERED_LIMB.get(), level);
        e.entityData.set(LIMB, limb);
        e.entityData.set(OWNER, Optional.of(owner.getUUID()));
        Vec3 at = Limbs.stump(owner, limb);
        e.setPos(at);
        e.setYRot(owner.getRandom().nextFloat() * 360);
        Vec3 away = at.subtract(owner.position()).multiply(1, 0, 1).normalize();
        e.setDeltaMovement(away.x * 0.18, 0.22, away.z * 0.18);
        level.addFreshEntity(e);
    }

    public int limb() { return entityData.get(LIMB); }
    public UUID owner() { return entityData.get(OWNER).orElse(new UUID(0, 0)); }

    @Override
    protected void defineSynchedData() {
        entityData.define(LIMB, 0);
        entityData.define(OWNER, Optional.empty());
    }

    @Override
    public void tick() {
        super.tick();
        Vec3 v = getDeltaMovement().add(0, -0.04, 0);
        move(MoverType.SELF, v);
        setDeltaMovement(onGround() ? Vec3.ZERO : v.scale(0.95));
        if (level() instanceof ServerLevel level) {
            if (tickCount < 80 && tickCount % 4 == 0) level.sendParticles(Limbs.BLOOD, getX(), getY() + 0.15, getZ(), 4, 0.15, 0.03, 0.15, 0);
            if (tickCount > 200) discard();
        }
    }
}

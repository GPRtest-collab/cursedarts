package dev.cursedarts.entity;

import dev.cursedarts.core.Effects;
import dev.cursedarts.core.ModContent;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ThrowableProjectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkHooks;

/** Шарик патинко: маленький кубик, один раз рикошетит от стен. */
public class PachinkoBallEntity extends ThrowableProjectile {
    private static final EntityDataAccessor<Boolean> GOLD =
            SynchedEntityData.defineId(PachinkoBallEntity.class, EntityDataSerializers.BOOLEAN);
    private int bounces = 1;

    public PachinkoBallEntity(EntityType<? extends PachinkoBallEntity> type, Level level) { super(type, level); }

    public static void shoot(ServerLevel level, LivingEntity owner, Vec3 dir, float spread, boolean gold) {
        PachinkoBallEntity ball = new PachinkoBallEntity(ModContent.PACHINKO_BALL.get(), level);
        ball.setOwner(owner);
        ball.setPos(owner.getEyePosition().add(dir.normalize().scale(0.7)).add(0, -0.25, 0));
        ball.entityData.set(GOLD, gold);
        ball.shoot(dir.x, dir.y, dir.z, 2.1F, spread);
        level.addFreshEntity(ball);
    }

    public boolean gold() { return entityData.get(GOLD); }

    @Override
    protected void defineSynchedData() { entityData.define(GOLD, false); }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) {
            level().addParticle(gold() ? ParticleTypes.WAX_ON : ParticleTypes.CRIT, getX(), getY() + 0.1, getZ(), 0, 0, 0);
        } else if (tickCount > 60) {
            discard();
        }
    }

    @Override
    protected void onHitEntity(EntityHitResult result) {
        if (level().isClientSide || isRemoved()) return;
        if (result.getEntity() instanceof LivingEntity target) {
            target.invulnerableTime = 0; // очередь из шариков бьёт каждым
            target.hurt(damageSources().thrown(this, getOwner()), gold() ? 7 : 4);
            Vec3 v = getDeltaMovement();
            target.knockback(gold() ? 0.6 : 0.3, -v.x, -v.z);
        }
        playSound(SoundEvents.CHAIN_HIT, 1.4F, 1.8F);
        Effects.burst((ServerLevel) level(), Effects.spark(gold() ? 0xFFD23F : 0xD8E4F0), position(), 10, 0.1, 0.3);
        discard();
    }

    @Override
    protected void onHitBlock(BlockHitResult result) {
        super.onHitBlock(result);
        playSound(SoundEvents.CHAIN_PLACE, 1.0F, 2.0F);
        if (bounces-- > 0) {
            Vec3 n = Vec3.atLowerCornerOf(result.getDirection().getNormal());
            Vec3 v = getDeltaMovement();
            setDeltaMovement(v.subtract(n.scale(2 * v.dot(n))).scale(0.75));
            hasImpulse = true;
        } else if (!level().isClientSide) {
            discard();
        }
    }

    @Override
    protected float getGravity() { return 0.012F; }

    @Override
    public Packet<ClientGamePacketListener> getAddEntityPacket() {
        return NetworkHooks.getEntitySpawningPacket(this);
    }
}

package dev.cursedarts.entity;

import dev.cursedarts.core.CEData;
import dev.cursedarts.core.Effects;
import dev.cursedarts.core.ModContent;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/**
 * Две железные двери: пока владелец держит приём, они следуют за прицелом,
 * после отпускания захлопываются навстречу друг другу.
 */
public class DoorsEntity extends VisualEntity {
    public static final int SLAM_TICKS = 4;
    private static final int LINGER = 14;
    private static final double RANGE = 12;
    private static final EntityDataAccessor<Float> FACING = SynchedEntityData.defineId(DoorsEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Boolean> SLAM = SynchedEntityData.defineId(DoorsEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> GOLD = SynchedEntityData.defineId(DoorsEntity.class, EntityDataSerializers.BOOLEAN);

    private UUID owner;
    private int slamAge;
    private float damage;
    /** Клиент: с какого тика начался хлопок. */
    public int clientSlamStart = -1;

    public DoorsEntity(EntityType<? extends DoorsEntity> type, Level level) { super(type, level); }

    public static DoorsEntity spawn(ServerLevel level, LivingEntity owner, boolean gold) {
        DoorsEntity d = new DoorsEntity(ModContent.DOORS.get(), level);
        d.owner = owner.getUUID();
        d.entityData.set(GOLD, gold);
        d.follow(owner);
        level.addFreshEntity(d);
        level.playSound(null, d.getX(), d.getY(), d.getZ(), SoundEvents.IRON_DOOR_OPEN, SoundSource.PLAYERS, 1.5F, 0.7F);
        return d;
    }

    public float facing() { return entityData.get(FACING); }
    public boolean slamming() { return entityData.get(SLAM); }
    public boolean gold() { return entityData.get(GOLD); }
    public boolean isOwner(LivingEntity e) { return e.getUUID().equals(owner); }

    public void slam(float damage) {
        this.damage = damage;
        entityData.set(SLAM, true);
    }

    /** Двери стоят вокруг того, на кого смотрит владелец, или в точке прицела. */
    private void follow(LivingEntity user) {
        Vec3 eye = user.getEyePosition();
        Vec3 look = user.getLookAngle();
        LivingEntity best = null;
        double bestScore = 0.95;
        for (LivingEntity e : user.level().getEntitiesOfClass(LivingEntity.class, user.getBoundingBox().inflate(RANGE),
                e -> e != user && e.isAlive() && !e.isAlliedTo(user))) {
            Vec3 to = e.getBoundingBox().getCenter().subtract(eye);
            double score = to.normalize().dot(look);
            if (to.length() <= RANGE && score > bestScore && user.hasLineOfSight(e)) {
                best = e;
                bestScore = score;
            }
        }
        Vec3 at;
        if (best != null) {
            at = best.position();
        } else {
            HitResult hit = user.level().clip(new ClipContext(eye, eye.add(look.scale(8)),
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, user));
            at = hit.getLocation();
            // опускаем до земли
            HitResult down = user.level().clip(new ClipContext(at.add(0, 0.1, 0), at.add(0, -4, 0),
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, user));
            at = down.getLocation();
        }
        setPos(at);
        entityData.set(FACING, user.getYRot());
    }

    @Override
    protected void defineSynchedData() {
        entityData.define(FACING, 0F);
        entityData.define(SLAM, false);
        entityData.define(GOLD, false);
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) {
            if (slamming() && clientSlamStart < 0) clientSlamStart = tickCount;
            return;
        }
        ServerLevel level = (ServerLevel) level();
        LivingEntity master = owner != null && level.getEntity(owner) instanceof LivingEntity l && l.isAlive() ? l : null;
        if (master == null) { discard(); return; }
        if (!slamming()) {
            if (CEData.of(master).getInt("hold") != 3 && tickCount > 1) discard();
            else follow(master);
            return;
        }
        slamAge++;
        if (slamAge == SLAM_TICKS) impact(level, master);
        if (slamAge > SLAM_TICKS + LINGER) discard();
    }

    private void impact(ServerLevel level, LivingEntity master) {
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class,
                new AABB(position(), position()).inflate(1.7, 0, 1.7).expandTowards(0, 2.2, 0),
                e -> e != master && e.isAlive() && !e.isAlliedTo(master))) {
            target.teleportTo(getX(), target.getY(), getZ());
            target.invulnerableTime = 0;
            target.hurt(master.damageSources().indirectMagic(this, master), damage);
            target.setDeltaMovement(0, 0.25, 0);
            target.hurtMarked = true;
            target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 40, 4));
        }
        level.playSound(null, getX(), getY(), getZ(), SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 1.8F, 0.8F);
        level.playSound(null, getX(), getY(), getZ(), SoundEvents.IRON_DOOR_CLOSE, SoundSource.PLAYERS, 2.0F, 0.6F);
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK,
                        (gold() ? Blocks.GOLD_BLOCK : Blocks.IRON_BLOCK).defaultBlockState()),
                getX(), getY() + 1, getZ(), 60, 0.2, 0.7, 0.2, 0.3);
        level.sendParticles(ParticleTypes.CRIT, getX(), getY() + 1, getZ(), 50, 0.3, 0.8, 0.3, 0.8);
        level.sendParticles(ParticleTypes.ELECTRIC_SPARK, getX(), getY() + 1, getZ(), 30, 0.2, 0.8, 0.2, 0.6);
        float yaw = facing();
        Effects.airRing(level, position().add(0, 1, 0), Vec3.directionFromRotation(0, yaw), 2.6F);
    }
}

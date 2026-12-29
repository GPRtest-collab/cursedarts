package dev.cursedarts.entity;

import dev.cursedarts.core.CEData;
import dev.cursedarts.core.Effects;
import dev.cursedarts.core.Limbs;
import dev.cursedarts.core.ModContent;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Шарик крови: кружит у тела, летит для Supernova или уходит в руки. */
public class BloodOrbEntity extends VisualEntity {
    public static final int ORBIT = 0, NOVA = 1, TO_HANDS = 2;
    private static final EntityDataAccessor<Integer> OWNER = SynchedEntityData.defineId(BloodOrbEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> MODE = SynchedEntityData.defineId(BloodOrbEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> SLOT = SynchedEntityData.defineId(BloodOrbEntity.class, EntityDataSerializers.INT);
    private Vec3 velocity = Vec3.ZERO;
    private int modeAge;
    private Vec3 serverPos;

    public BloodOrbEntity(EntityType<? extends BloodOrbEntity> type, Level level) { super(type, level); }

    public static void spawn(ServerLevel level, LivingEntity owner, int slot) {
        BloodOrbEntity orb = new BloodOrbEntity(ModContent.BLOOD_ORB.get(), level);
        orb.entityData.set(OWNER, owner.getId());
        orb.entityData.set(SLOT, slot);
        // выходит из спины
        Vec3 back = Vec3.directionFromRotation(0, owner.yBodyRot).scale(-0.45);
        orb.setPos(owner.position().add(back).add(0, owner.getBbHeight() * 0.65, 0));
        level.addFreshEntity(orb);
    }

    public int mode() { return entityData.get(MODE); }
    public int slot() { return entityData.get(SLOT); }
    public Entity owner() { return level().getEntity(entityData.get(OWNER)); }
    public boolean ownedBy(Entity e) { return entityData.get(OWNER) == e.getId(); }

    public void toHands() {
        entityData.set(MODE, TO_HANDS);
        modeAge = 0;
    }

    public void launch(Vec3 from, Vec3 direction) {
        entityData.set(MODE, NOVA);
        modeAge = 0;
        setPos(from);
        velocity = direction.normalize().scale(0.95);
    }

    /** Supernova: взрыв крови, который ранит врагов и подбрасывает самого мага. */
    public void explode() {
        if (!(level() instanceof ServerLevel level) || isRemoved()) return;
        Entity owner = owner();
        Vec3 at = position().add(0, 0.15, 0);
        if (owner instanceof LivingEntity user) {
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(3.5),
                    e -> e != user && e.isAlive() && !e.isAlliedTo(user))) {
                Vec3 away = e.getBoundingBox().getCenter().subtract(at);
                if (away.length() > 4) continue;
                e.invulnerableTime = 0;
                e.hurt(user.damageSources().mobProjectile(this, user), 9);
                e.knockback(1.1, -away.x, -away.z);
            }
            Vec3 away = user.getBoundingBox().getCenter().subtract(at);
            double distance = away.length();
            if (distance < 3.5) {
                Vec3 dir = distance < 0.05 ? new Vec3(0, 1, 0) : away.scale(1 / distance);
                Vec3 push = dir.scale(1.35 * (1 - distance / 5));
                user.setDeltaMovement(user.getDeltaMovement().add(push.x, push.y * 1.1, push.z));
                user.hurtMarked = true;
                user.fallDistance = 0;
                CEData data = CEData.of(user);
                data.setLong("leapStart", level.getGameTime());
                data.setInt("leapPower", 30);
            }
        }
        Effects.burst(level, Limbs.BLOOD, at, 120, 0.9, 0.3);
        Effects.burst(level, Effects.spark(0xB00010), at, 40, 0.5, 0.7);
        Effects.airRing(level, at, new Vec3(0, 1, 0), 3.0F);
        level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE, getSoundSource(), 1.0F, 1.5F);
        level.playSound(null, at.x, at.y, at.z, SoundEvents.SLIME_BLOCK_BREAK, getSoundSource(), 1.5F, 0.6F);
        discard();
    }

    /** Вода и дождь смывают кровь. */
    public void splash() {
        if (level() instanceof ServerLevel level) {
            Effects.burst(level, Limbs.BLOOD, position(), 20, 0.15, 0.05);
            level.playSound(null, getX(), getY(), getZ(), SoundEvents.GENERIC_SPLASH, getSoundSource(), 0.4F, 1.6F);
        }
        discard();
    }

    @Override
    protected void defineSynchedData() {
        entityData.define(OWNER, -1);
        entityData.define(MODE, ORBIT);
        entityData.define(SLOT, 0);
    }

    /** Орбиту клиент считает сам, иначе шарики дрожат позади игрока. */
    @Override
    public void lerpTo(double x, double y, double z, float yRot, float xRot, int steps, boolean teleport) {
        serverPos = new Vec3(x, y, z); // пакет позиции может прийти раньше, чем новый режим
    }

    @Override
    public void tick() {
        super.tick();
        Entity owner = owner();
        if (level().isClientSide) {
            if (mode() == NOVA) {
                if (serverPos != null) setPos(serverPos);
            } else if (owner != null) {
                follow(owner);
            }
            if (tickCount % 2 == 0) level().addParticle(Limbs.BLOOD, getX(), getY() + 0.15, getZ(), 0, 0, 0);
            return;
        }
        if (!(owner instanceof LivingEntity user) || !user.isAlive() || owner.level() != level()
                || owner instanceof net.minecraft.world.entity.player.Player && !"blood_manipulation".equals(CEData.of(user).technique())) {
            discard();
            return;
        }
        modeAge++;
        if (mode() == NOVA) {
            fly(user);
        } else {
            follow(owner);
            if (mode() == TO_HANDS && modeAge > 6) discard();
        }
    }

    private void follow(Entity owner) {
        if (mode() == TO_HANDS) {
            Vec3 hands = owner.getEyePosition().add(owner.getLookAngle().scale(0.7)).add(0, -0.45, 0);
            setPos(position().add(hands.subtract(position()).scale(0.45)));
            return;
        }
        double angle = owner.tickCount * 0.09 + slot() * Math.PI / 2;
        double y = owner.getBbHeight() * 0.55 + Math.sin(owner.tickCount * 0.12 + slot() * 1.7) * 0.18;
        Vec3 want = owner.position().add(Math.cos(angle) * 0.95, y, Math.sin(angle) * 0.95);
        Vec3 delta = want.subtract(position());
        setPos(delta.lengthSqr() > 9 ? want : position().add(delta.scale(0.45)));
    }

    private void fly(LivingEntity owner) {
        if (modeAge <= 14 && velocity.lengthSqr() > 0) {
            Vec3 from = position();
            Vec3 to = from.add(velocity);
            HitResult wall = level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
            boolean touched = !level().getEntitiesOfClass(LivingEntity.class, getBoundingBox().expandTowards(velocity),
                    e -> e != owner && e.isAlive()).isEmpty();
            if (wall.getType() != HitResult.Type.MISS) {
                setPos(wall.getLocation().subtract(velocity.normalize().scale(0.25)));
                velocity = Vec3.ZERO;
            } else {
                setPos(to);
                if (touched) velocity = Vec3.ZERO; // зависает у врага
            }
        }
        if (isInWaterRainOrBubble()) splash();
        else if (modeAge > 300 || distanceTo(owner) > 24) explode();
    }
}

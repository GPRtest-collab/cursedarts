package dev.cursedarts.entity;

import dev.cursedarts.core.Effects;
import dev.cursedarts.core.ModContent;
import dev.cursedarts.core.SimpleDomain;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Водяной сикигами: летит дугой, вцепляется, несколько раз кусает и растворяется в чёрном дыму. */
public class ShikigamiEntity extends VisualEntity {
    private static final int BITES = 4;
    private LivingEntity owner, quarry, latched;
    private Vec3 velocity = Vec3.ZERO;
    private Vec3 offset = Vec3.ZERO;
    private boolean fromDomain; // сквозь стены территории пролетать не нужно, но простая территория гасит
    private int bites, latchAge;

    public ShikigamiEntity(EntityType<? extends ShikigamiEntity> type, Level level) { super(type, level); }

    public static void spawn(ServerLevel level, LivingEntity owner, Vec3 from, Vec3 velocity, LivingEntity quarry, boolean fromDomain) {
        ShikigamiEntity e = new ShikigamiEntity(ModContent.SHIKIGAMI.get(), level);
        e.owner = owner;
        e.velocity = velocity;
        e.quarry = quarry;
        e.fromDomain = fromDomain;
        e.setPos(from);
        e.face(velocity);
        level.addFreshEntity(e);
    }

    @Override
    protected void defineSynchedData() {}

    private void face(Vec3 v) {
        if (v.lengthSqr() < 1.0E-4) return;
        setYRot((float) Math.toDegrees(Math.atan2(-v.x, v.z)));
        setXRot((float) -Math.toDegrees(Math.atan2(v.y, v.horizontalDistance())));
    }

    private boolean harms(LivingEntity e) { return e != owner && e.isAlive() && !e.isSpectator() && !e.isAlliedTo(owner); }

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel level)) {
            if (tickCount % 2 == 0) level().addParticle(ParticleTypes.FALLING_WATER, getX(), getY(), getZ(), 0, 0, 0);
            return;
        }
        if (owner == null) { discard(); return; }
        if (latched != null) {
            if (!latched.isAlive()) { dissolve(level); return; }
            setPos(latched.position().add(offset));
            if (++latchAge % 8 == 1) bite(level);
            return;
        }
        if (quarry != null && !quarry.isAlive()) quarry = null;
        LivingEntity prey = quarry;
        if (prey == null && tickCount > 4) prey = EmberEntity.nearestPrey(level, owner, position(), 9);
        if (prey != null && tickCount > 5) {
            Vec3 to = prey.getBoundingBox().getCenter().subtract(position()).normalize().scale(0.85);
            double pull = tickCount > 20 ? 0.6 : 0.28;
            velocity = velocity.scale(1 - pull).add(to.scale(pull));
        } else {
            velocity = velocity.add(0, -0.025, 0);
        }
        Vec3 from = position();
        Vec3 to = from.add(velocity);
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().expandTowards(velocity).inflate(0.3),
                this::harms)) {
            var box = e.getBoundingBox().inflate(0.3);
            if (!box.contains(from) && box.clip(from, to).isEmpty()) continue;
            if (fromDomain && SimpleDomain.block(e)) { dissolve(level); return; }
            latched = e;
            Vec3 side = from.subtract(e.position()).multiply(1, 0, 1);
            side = side.lengthSqr() < 0.01 ? new Vec3(0.4, 0, 0) : side.normalize().scale(e.getBbWidth() * 0.6 + 0.15);
            offset = side.add(0, e.getBbHeight() * (0.25 + random.nextDouble() * 0.6), 0);
            setPos(e.position().add(offset));
            face(side.scale(-1));
            return;
        }
        HitResult wall = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        if (wall.getType() != HitResult.Type.MISS || tickCount > 80) { dissolve(level); return; }
        face(velocity);
        setPos(to);
    }

    private void bite(ServerLevel level) {
        latched.invulnerableTime = 0;
        latched.hurt(owner.damageSources().mobProjectile(this, owner), 1.5F);
        latched.clearFire();
        Effects.burst(level, ParticleTypes.SPLASH, position(), 10, 0.2, 0.1);
        level.playSound(null, getX(), getY(), getZ(), SoundEvents.FOX_BITE, getSoundSource(), 1.0F, 0.7F);
        if (++bites >= BITES) dissolve(level);
    }

    private void dissolve(ServerLevel level) {
        Effects.burst(level, ParticleTypes.SQUID_INK, position(), 12, 0.15, 0.04);
        Effects.burst(level, ParticleTypes.LARGE_SMOKE, position(), 10, 0.2, 0.02);
        level.playSound(null, getX(), getY(), getZ(), SoundEvents.FIRE_EXTINGUISH, getSoundSource(), 0.4F, 1.6F);
        discard();
    }
}

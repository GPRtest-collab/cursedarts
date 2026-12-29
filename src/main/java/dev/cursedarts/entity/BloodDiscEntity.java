package dev.cursedarts.entity;

import dev.cursedarts.core.Effects;
import dev.cursedarts.core.Limbs;
import dev.cursedarts.core.ModContent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.Set;

/** Slicing Exorcism: вращающийся диск сжатой крови, проходит сквозь врагов. */
public class BloodDiscEntity extends VisualEntity {
    private LivingEntity owner;
    private Vec3 velocity = Vec3.ZERO;
    private int bounces = 5;
    private final Set<Integer> hit = new HashSet<>();

    public BloodDiscEntity(EntityType<? extends BloodDiscEntity> type, Level level) { super(type, level); }

    public static void spawn(ServerLevel level, LivingEntity owner, Vec3 direction) {
        BloodDiscEntity disc = new BloodDiscEntity(ModContent.BLOOD_DISC.get(), level);
        disc.owner = owner;
        disc.velocity = direction.normalize().scale(1.25);
        disc.setPos(owner.getEyePosition().add(direction.normalize().scale(0.8)).add(0, -0.4, 0));
        level.addFreshEntity(disc);
    }

    @Override
    protected void defineSynchedData() {}

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel level)) {
            level().addParticle(Limbs.BLOOD, getX(), getY(), getZ(), 0, 0, 0);
            return;
        }
        if (owner == null || tickCount > 60) {
            discard();
            return;
        }
        Vec3 from = position();
        Vec3 to = from.add(velocity);
        HitResult wall = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        Vec3 end = wall.getType() == HitResult.Type.MISS ? to : wall.getLocation();
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(from, end).inflate(0.7, 0.35, 0.7),
                e -> e != owner && e.isAlive() && !e.isAlliedTo(owner))) {
            if (!hit.add(e.getId())) continue;
            e.hurt(owner.damageSources().mobProjectile(this, owner), 11);
            Effects.burst(level, Limbs.BLOOD, e.getBoundingBox().getCenter(), 25, 0.2, 0.2);
        }
        if (tickCount % 3 == 0) level.playSound(null, getX(), getY(), getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, getSoundSource(), 0.5F, 1.9F);
        if (wall.getType() != HitResult.Type.MISS) {
            Effects.burst(level, Limbs.BLOOD, end, 30, 0.3, 0.2);
            if (bounces-- <= 0 || !(wall instanceof net.minecraft.world.phys.BlockHitResult block)) {
                discard();
                return;
            }
            var n = block.getDirection().getNormal();
            velocity = new Vec3(n.getX() != 0 ? -velocity.x : velocity.x, n.getY() != 0 ? -velocity.y : velocity.y,
                    n.getZ() != 0 ? -velocity.z : velocity.z);
            hit.clear(); // после отскока может задеть снова
            setPos(end.add(n.getX() * 0.1, n.getY() * 0.1, n.getZ() * 0.1));
            level.playSound(null, getX(), getY(), getZ(), SoundEvents.SLIME_BLOCK_HIT, getSoundSource(), 1.0F, 1.6F);
            return;
        }
        setPos(to);
    }
}

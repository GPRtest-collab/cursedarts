package dev.cursedarts.entity;

import dev.cursedarts.core.Effects;
import dev.cursedarts.core.ModContent;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ThrowableProjectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkHooks;

public class FlameArrowEntity extends ThrowableProjectile {
    private float blast = 4.0F;

    public FlameArrowEntity(EntityType<? extends FlameArrowEntity> type, Level level) { super(type, level); }

    public static void shoot(ServerLevel level, LivingEntity owner, Vec3 dir, float blast) {
        FlameArrowEntity arrow = new FlameArrowEntity(ModContent.FLAME_ARROW.get(), level);
        arrow.blast = blast;
        arrow.setOwner(owner);
        arrow.setPos(owner.getEyePosition().add(dir.scale(1.2)).add(0, -0.2, 0));
        arrow.shoot(dir.x, dir.y, dir.z, 2.2F, 0);
        level.addFreshEntity(arrow);
    }

    @Override
    protected void defineSynchedData() {}

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) {
            for (int i = 0; i < 3; i++) {
                level().addParticle(ParticleTypes.FLAME, getX() + random.nextGaussian() * 0.15, getY() + random.nextGaussian() * 0.15,
                        getZ() + random.nextGaussian() * 0.15, 0, 0, 0);
            }
            level().addParticle(ParticleTypes.LARGE_SMOKE, getX(), getY(), getZ(), 0, 0.02, 0);
        } else if (tickCount > 80) {
            discard();
        }
    }

    @Override
    protected void onHit(HitResult result) {
        super.onHit(result);
        if (!(level() instanceof ServerLevel level) || isRemoved()) return;
        boolean grief = getOwner() instanceof LivingEntity owner && Effects.canGrief(level, owner);
        level.explode(this, getX(), getY(), getZ(), blast, grief, grief ? Level.ExplosionInteraction.MOB : Level.ExplosionInteraction.NONE);
        Effects.airRing(level, position().add(0, 0.3, 0), new Vec3(0, 1, 0), 7);
        level.sendParticles(ParticleTypes.FLAME, getX(), getY() + 1, getZ(), 200, 0.8, 1.6, 0.8, 0.12);
        discard();
    }

    @Override
    protected float getGravity() { return 0.006F; }

    @Override
    public Packet<ClientGamePacketListener> getAddEntityPacket() {
        return NetworkHooks.getEntitySpawningPacket(this);
    }
}

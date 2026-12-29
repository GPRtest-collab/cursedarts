package dev.cursedarts.entity;

import dev.cursedarts.core.Effects;
import dev.cursedarts.core.ModContent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Жерло на полу или стене: после задержки плюётся огнём в ближайшего врага. */
public class VolcanoEntity extends VisualEntity {
    private static final EntityDataAccessor<Direction> FACE = SynchedEntityData.defineId(VolcanoEntity.class, EntityDataSerializers.DIRECTION);
    public static final int LIFE = 160;
    private LivingEntity owner;

    public VolcanoEntity(EntityType<? extends VolcanoEntity> type, Level level) { super(type, level); }

    public static void spawn(ServerLevel level, LivingEntity owner, Vec3 at, Direction face) {
        VolcanoEntity v = new VolcanoEntity(ModContent.VOLCANO.get(), level);
        v.owner = owner;
        v.entityData.set(FACE, face);
        v.setPos(at);
        level.addFreshEntity(v);
        v.debris(level);
        level.playSound(null, at.x, at.y, at.z, SoundEvents.LAVA_AMBIENT, v.getSoundSource(), 2.0F, 0.7F);
    }

    /** Осколки и звук блока, из которого жерло вылезло. */
    private void debris(ServerLevel level) {
        Vec3 normal = Vec3.atLowerCornerOf(face().getNormal());
        BlockState ground = level.getBlockState(BlockPos.containing(position().subtract(normal.scale(0.5))));
        if (ground.isAir()) ground = Blocks.BASALT.defaultBlockState();
        Vec3 at = position().add(normal.scale(0.3));
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ground), at.x, at.y, at.z, 60, 0.5, 0.35, 0.5, 0.15);
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.BASALT.defaultBlockState()), at.x, at.y, at.z, 30, 0.35, 0.35, 0.35, 0.1);
        level.playSound(null, at.x, at.y, at.z, ground.getSoundType().getBreakSound(), getSoundSource(), 2.0F, 0.8F);
        level.playSound(null, at.x, at.y, at.z, SoundEvents.BASALT_BREAK, getSoundSource(), 2.0F, 0.7F);
    }

    public void crumble() {
        if (level() instanceof ServerLevel level) debris(level);
        discard();
    }

    public Direction face() { return entityData.get(FACE); }
    public boolean ownedBy(LivingEntity e) { return owner == e; }

    @Override
    protected void defineSynchedData() { entityData.define(FACE, Direction.UP); }

    @Override
    public void tick() {
        super.tick();
        Vec3 normal = Vec3.atLowerCornerOf(face().getNormal());
        Vec3 mouth = position().add(normal.scale(0.8));
        if (!(level() instanceof ServerLevel level)) {
            if (tickCount % 3 == 0) level().addParticle(ParticleTypes.SMOKE, mouth.x, mouth.y, mouth.z,
                    normal.x * 0.05, normal.y * 0.05 + 0.02, normal.z * 0.05);
            return;
        }
        if (owner == null || !owner.isAlive() || tickCount > LIFE) { crumble(); return; }
        if (tickCount < 20 || tickCount % 12 != 0) return;
        LivingEntity target = EmberEntity.nearestPrey(level, owner, position(), 12);
        Vec3 velocity;
        if (target != null) {
            Vec3 to = target.getBoundingBox().getCenter().subtract(mouth);
            double ticks = Math.max(3, to.length() / 0.9);
            velocity = to.scale(1 / ticks).add(0, 0.015 * ticks, 0); // поправка на дугу
        } else {
            velocity = normal.scale(0.5).add(random.nextGaussian() * 0.12, random.nextGaussian() * 0.08 + 0.1, random.nextGaussian() * 0.12);
        }
        EmberEntity.spawn(level, owner, mouth, velocity, false);
        Effects.burst(level, ParticleTypes.LAVA, mouth, 8, 0.15, 0);
        level.playSound(null, getX(), getY(), getZ(), SoundEvents.BLAZE_SHOOT, getSoundSource(), 0.8F, 0.7F);
    }
}

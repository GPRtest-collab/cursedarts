package dev.cursedarts.entity;

import dev.cursedarts.core.Effects;
import org.joml.Vector3f;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.level.ClipContext;
import dev.cursedarts.core.EmberFireBlock;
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

/** Жерло на полу или стене: выпускает струю огня в ближайшего врага и разбрасывает капли лавы. */
public class VolcanoEntity extends VisualEntity {
    private static final EntityDataAccessor<Direction> FACE = SynchedEntityData.defineId(VolcanoEntity.class, EntityDataSerializers.DIRECTION);
    /** Направление и длина струи; нулевой вектор, пока жерло молчит. */
    private static final EntityDataAccessor<Vector3f> JET = SynchedEntityData.defineId(VolcanoEntity.class, EntityDataSerializers.VECTOR3);
    public static final int LIFE = 160;
    private static final int FIRST = 20, PERIOD = 40, BLAST = 20;
    private static final double RANGE = 10;
    private Vec3 aim;
    private LivingEntity prey;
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
    protected void defineSynchedData() {
        entityData.define(FACE, Direction.UP);
        entityData.define(JET, new Vector3f());
    }

    @Override
    public void tick() {
        super.tick();
        Vec3 normal = Vec3.atLowerCornerOf(face().getNormal());
        Vec3 mouth = position().add(normal.scale(0.8));
        if (!(level() instanceof ServerLevel level)) {
            flames(mouth, new Vec3(entityData.get(JET)));
            if (tickCount % 3 == 0) level().addParticle(ParticleTypes.SMOKE, mouth.x, mouth.y, mouth.z,
                    normal.x * 0.05, normal.y * 0.05 + 0.02, normal.z * 0.05);
            return;
        }
        if (owner == null || !owner.isAlive() || tickCount > LIFE) { crumble(); return; }
        if (tickCount < FIRST) return;
        int phase = (tickCount - FIRST) % PERIOD;
        if (phase < BLAST) blast(level, mouth, normal, phase);
        else if (phase == BLAST) entityData.set(JET, new Vector3f());
    }

    private void blast(ServerLevel level, Vec3 mouth, Vec3 normal, int phase) {
        if (phase == 0) { // выбрать цель на весь залп
            prey = EmberEntity.nearestPrey(level, owner, mouth, RANGE);
            aim = prey != null ? prey.getBoundingBox().getCenter().subtract(mouth).normalize()
                    : normal.add(random.nextGaussian() * 0.25, 0.2, random.nextGaussian() * 0.25).normalize();
            level.playSound(null, getX(), getY(), getZ(), SoundEvents.FIRECHARGE_USE, getSoundSource(), 2.0F, 0.6F);
        } else if (prey != null && prey.isAlive()) { // струя медленно поворачивает за целью
            aim = aim.scale(0.9).add(prey.getBoundingBox().getCenter().subtract(mouth).normalize().scale(0.1)).normalize();
        }
        if (aim == null) return;
        BlockHitResult hit = level.clip(new ClipContext(mouth, mouth.add(aim.scale(RANGE)),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.WATER, this));
        Vec3 end = hit.getType() == HitResult.Type.MISS ? mouth.add(aim.scale(RANGE)) : hit.getLocation();
        entityData.set(JET, end.subtract(mouth).toVector3f());
        if (phase % 5 == 0) {
            level.playSound(null, getX(), getY(), getZ(), SoundEvents.BLAZE_SHOOT, getSoundSource(), 1.0F, 0.5F);
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(mouth, end).inflate(1),
                    e -> e != owner && e.isAlive() && !e.isAlliedTo(owner))) {
                AABB box = e.getBoundingBox().inflate(0.5);
                if (!box.contains(mouth) && box.clip(mouth, end).isEmpty()) continue;
                e.invulnerableTime = 0;
                e.hurt(owner.damageSources().mobProjectile(this, owner), 3);
                e.setSecondsOnFire(4);
            }
        }
        if (phase % 6 == 3) { // пол под струёй загорается
            Vec3 spot = mouth.lerp(end, 0.4 + random.nextDouble() * 0.6);
            EmberFireBlock.ignite(level, BlockPos.containing(spot.x, spot.y - 0.5, spot.z));
        }
        if (phase % 4 == 1) {
            Vec3 velocity = aim.scale(0.4).add(random.nextGaussian() * 0.12, 0.15 + random.nextFloat() * 0.15, random.nextGaussian() * 0.12);
            EmberEntity.spawn(level, owner, mouth, velocity, false);
        }
    }

    /** Струя рисуется у клиента обычными частицами огня, не дальше стены. */
    private void flames(Vec3 mouth, Vec3 jet) {
        double length = jet.length();
        if (length < 0.1) return;
        Vec3 dir = jet.scale(1 / length);
        for (int i = 0; i < 28; i++) {
            double along = random.nextDouble();
            double spread = 0.08 + along * 0.45;
            Vec3 at = mouth.add(jet.scale(along)).add((random.nextDouble() - 0.5) * spread,
                    (random.nextDouble() - 0.5) * spread, (random.nextDouble() - 0.5) * spread);
            var particle = i % 9 == 0 ? ParticleTypes.LARGE_SMOKE : i % 4 == 0 ? ParticleTypes.SMALL_FLAME : ParticleTypes.FLAME;
            level().addParticle(particle, at.x, at.y, at.z, dir.x * 0.18, dir.y * 0.18, dir.z * 0.18);
        }
        level().addParticle(ParticleTypes.LAVA, mouth.x, mouth.y, mouth.z, 0, 0, 0);
    }
}

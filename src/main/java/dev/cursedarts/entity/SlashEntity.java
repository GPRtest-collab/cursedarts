package dev.cursedarts.entity;

import dev.cursedarts.core.Effects;
import dev.cursedarts.core.ModContent;
import net.minecraft.core.BlockPos;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.HashSet;
import java.util.Set;

/** Разрез: летящий (Dismantle) или только визуальный (Cleave, территория). */
public class SlashEntity extends VisualEntity {
    private static final EntityDataAccessor<Vector3f> FACING = SynchedEntityData.defineId(SlashEntity.class, EntityDataSerializers.VECTOR3);
    private static final EntityDataAccessor<Float> WIDTH = SynchedEntityData.defineId(SlashEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> ROLL = SynchedEntityData.defineId(SlashEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Boolean> MOVING = SynchedEntityData.defineId(SlashEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> LIFE = SynchedEntityData.defineId(SlashEntity.class, EntityDataSerializers.INT);

    private LivingEntity owner;
    private float damage;
    private boolean stacks; // не гасится неуязвимостью от соседнего разреза
    private final Set<Integer> hit = new HashSet<>();

    public SlashEntity(EntityType<? extends SlashEntity> type, Level level) { super(type, level); }

    public static SlashEntity spawn(ServerLevel level, LivingEntity owner, Vec3 from, Vec3 velocity, float width, float roll,
                             float damage, int life) {
        SlashEntity s = create(level, from, velocity, width, roll, life);
        s.owner = owner;
        s.damage = damage;
        s.entityData.set(MOVING, true);
        level.addFreshEntity(s);
        return s;
    }

    public static void visual(ServerLevel level, Vec3 at, Vec3 facing, float width, float roll, int life) {
        level.addFreshEntity(create(level, at, facing, width, roll, life));
    }

    private static SlashEntity create(ServerLevel level, Vec3 at, Vec3 facing, float width, float roll, int life) {
        SlashEntity s = new SlashEntity(ModContent.SLASH.get(), level);
        s.setPos(at);
        s.entityData.set(FACING, facing.toVector3f());
        s.entityData.set(WIDTH, width);
        s.entityData.set(ROLL, roll);
        s.entityData.set(LIFE, life);
        return s;
    }

    public void stack() { stacks = true; }

    public Vector3f facing() { return entityData.get(FACING); }
    public float width() { return entityData.get(WIDTH); }
    public float roll() { return entityData.get(ROLL); }
    public int life() { return entityData.get(LIFE); }
    public boolean moving() { return entityData.get(MOVING); }

    @Override
    protected void defineSynchedData() {
        entityData.define(FACING, new Vector3f(0, 0, 1));
        entityData.define(WIDTH, 2F);
        entityData.define(ROLL, 0F);
        entityData.define(MOVING, false);
        entityData.define(LIFE, 8);
    }

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide && tickCount >= life()) {
            discard();
            return;
        }
        if (!moving()) return;
        Vec3 from = position();
        Vec3 to = from.add(new Vec3(facing()));
        if (level() instanceof ServerLevel level) {
            if (owner == null) { discard(); return; }
            HitResult wall = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
            boolean anime = dev.cursedarts.core.Impact.enabled(level);
            if (anime && wall.getType() != HitResult.Type.MISS && cutWall(level, ((net.minecraft.world.phys.BlockHitResult) wall).getBlockPos())) {
                wall = net.minecraft.world.phys.BlockHitResult.miss(to, net.minecraft.core.Direction.UP, BlockPos.containing(to));
            }
            Vec3 end = wall.getType() == HitResult.Type.MISS ? to : wall.getLocation();
            double half = width() / 2;
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(from, end).inflate(half * 0.6),
                    e -> e != owner && e.isAlive() && !e.isAlliedTo(owner))) {
                if (!hit.add(e.getId())) continue;
                if (stacks) e.invulnerableTime = 0;
                e.hurt(owner.damageSources().mobProjectile(this, owner), damage);
            }
            cutPlants(level, BlockPos.containing(end));
            if (wall.getType() != HitResult.Type.MISS) {
                Effects.burst(level, Effects.spark(0xFFFFFF), end, 12, 0.3, 0.3);
                discard();
                return;
            }
        }
        setPos(to);
    }

    /** Прорубает полосу вдоль лезвия; false, если преграда слишком крепкая. */
    private boolean cutWall(ServerLevel level, BlockPos hitPos) {
        if (!dev.cursedarts.core.Impact.smash(level, owner, hitPos, 0.3F)) return false;
        Vec3 side = new Vec3(facing()).normalize().cross(new Vec3(0, 1, 0)).normalize();
        double tilt = Math.toRadians(roll());
        for (double t = -width() / 2; t <= width() / 2; t += 0.5) {
            Vec3 p = Vec3.atCenterOf(hitPos).add(side.scale(Math.cos(tilt) * t)).add(0, Math.sin(tilt) * t, 0);
            dev.cursedarts.core.Impact.smash(level, owner, BlockPos.containing(p), 0.2F);
        }
        return true;
    }

    private void cutPlants(ServerLevel level, BlockPos center) {
        if (!Effects.canGrief(level, owner)) return;
        int r = (int) (width() / 2);
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-r, -r, -r), center.offset(r, r, r))) {
            BlockState state = level.getBlockState(pos);
            boolean soft = state.getBlock() instanceof BushBlock || state.is(BlockTags.LEAVES);
            if (soft && level.random.nextFloat() < 0.5F
                    && (!(owner instanceof net.minecraft.server.level.ServerPlayer p) || level.mayInteract(p, pos))) {
                level.destroyBlock(pos, false, owner);
            }
        }
    }
}

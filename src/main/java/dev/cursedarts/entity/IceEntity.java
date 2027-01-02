package dev.cursedarts.entity;

import dev.cursedarts.core.*;
import dev.cursedarts.net.Net;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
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
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/** Всё ледяное у Ice Formation: глыба вокруг замороженного, иней, шипы и вечная мерзлота. */
public class IceEntity extends VisualEntity {
    public static final int SHELL = 0, RIME = 1, SPIKE = 2, SHARD = 3, FIELD = 4;
    /** Состояния шипа: висит рядом, летит, воткнулся. */
    public static final int FLOATING = 0, FLYING = 1, STUCK = 2;
    private static final EntityDataAccessor<Integer> KIND = SynchedEntityData.defineId(IceEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> STATE = SynchedEntityData.defineId(IceEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> LINK = SynchedEntityData.defineId(IceEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> SIDE = SynchedEntityData.defineId(IceEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> SIZE = SynchedEntityData.defineId(IceEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Vector3f> DIR = SynchedEntityData.defineId(IceEntity.class, EntityDataSerializers.VECTOR3);

    private LivingEntity owner;
    private int stateAge;
    private LivingEntity stuckIn;
    private Vec3 stuckOffset = Vec3.ZERO;
    private long lastFed;
    private float maxRadius;
    private final List<BlockPos> ice = new ArrayList<>();
    private boolean melting;
    /** Клиент: тик, с которого идёт текущее состояние. */
    public int clientStateStart;
    private int clientState;

    public IceEntity(EntityType<? extends IceEntity> type, Level level) { super(type, level); }

    public int kind() { return entityData.get(KIND); }
    public int state() { return entityData.get(STATE); }
    public int link() { return entityData.get(LINK); }
    public int side() { return entityData.get(SIDE); }
    public float size() { return entityData.get(SIZE); }
    public Vec3 dir() { return new Vec3(entityData.get(DIR)); }
    public Entity linked() { return level().getEntity(link()); }

    @Override
    protected void defineSynchedData() {
        entityData.define(KIND, SHELL);
        entityData.define(STATE, 0);
        entityData.define(LINK, -1);
        entityData.define(SIDE, 1);
        entityData.define(SIZE, 1F);
        entityData.define(DIR, new Vector3f(0, 0, 1));
    }

    private static IceEntity create(ServerLevel level, int kind, Vec3 at, LivingEntity owner) {
        IceEntity ice = new IceEntity(ModContent.ICE.get(), level);
        ice.entityData.set(KIND, kind);
        ice.owner = owner;
        ice.setPos(at);
        return ice;
    }

    private void setState(int state) {
        entityData.set(STATE, state);
        stateAge = 0;
    }

    public static void shell(ServerLevel level, LivingEntity target) {
        IceEntity ice = create(level, SHELL, target.position(), null);
        ice.entityData.set(LINK, target.getId());
        level.addFreshEntity(ice);
    }

    public static void spike(ServerLevel level, LivingEntity owner, Vec3 floor) {
        IceEntity ice = create(level, SPIKE, floor, owner);
        level.addFreshEntity(ice);
        ice.dust(level, floor.add(0, 0.2, 0));
        level.playSound(null, floor.x, floor.y, floor.z, SoundEvents.GLASS_PLACE, ice.getSoundSource(), 2.0F, 0.5F);
        for (LivingEntity e : ice.around(level, new AABB(floor, floor).inflate(0.9, 0, 0.9).expandTowards(0, 2.4, 0))) {
            e.invulnerableTime = 0;
            e.hurt(owner.damageSources().mobProjectile(ice, owner), 7);
            e.setDeltaMovement(e.getDeltaMovement().x, 0.6, e.getDeltaMovement().z);
            e.hurtMarked = true;
            if (level.random.nextFloat() < 0.15F) Frost.freeze(e, owner);
        }
    }

    /** Ищет шип владельца, ещё висящий рядом. */
    public static IceEntity floating(ServerLevel level, LivingEntity owner) {
        List<IceEntity> found = level.getEntitiesOfClass(IceEntity.class, owner.getBoundingBox().inflate(48),
                i -> i.kind() == SHARD && i.state() == FLOATING && i.link() == owner.getId() && !i.isRemoved());
        return found.isEmpty() ? null : found.get(0);
    }

    /** Где висит шип: сбоку от плеча, вылезает из пола за несколько тиков. */
    public static Vec3 hover(Entity owner, Vec3 feet, float yaw, int side, float age) {
        Vec3 right = Vec3.directionFromRotation(0, yaw + 90);
        float up = Math.min(1, age / 6F);
        return feet.add(right.scale(side * 1.1)).add(0, -0.6 + up * (owner.getBbHeight() * 0.85 + 0.6), 0);
    }

    public static void shard(ServerLevel level, LivingEntity owner) {
        int side = level.random.nextBoolean() ? 1 : -1;
        IceEntity ice = create(level, SHARD, hover(owner, owner.position(), owner.getYRot(), side, 0), owner);
        ice.entityData.set(LINK, owner.getId());
        ice.entityData.set(SIDE, side);
        ice.entityData.set(DIR, owner.getLookAngle().toVector3f());
        level.addFreshEntity(ice);
        Vec3 ground = owner.position().add(Vec3.directionFromRotation(0, owner.getYRot() + 90).scale(side * 1.1));
        ice.dust(level, ground.add(0, 0.1, 0));
        level.playSound(null, ground.x, ground.y, ground.z, SoundEvents.GLASS_BREAK, ice.getSoundSource(), 1.5F, 0.5F);
    }

    public void launch() {
        // летит в ту точку, куда смотрит хозяин
        if (owner != null) launchAt(owner.pick(40, 1, false).getLocation());
    }

    public void launchAt(Vec3 aim) {
        Vec3 direction = aim.subtract(position()).normalize();
        entityData.set(DIR, direction.toVector3f());
        setState(FLYING);
        level().playSound(null, getX(), getY(), getZ(), SoundEvents.TRIDENT_THROW, getSoundSource(), 1.5F, 1.4F);
    }

    /** Туман в пол: иней расползается, пока дуют, потом на его месте вырастают глыбы. */
    public static void rime(ServerLevel level, LivingEntity owner, Vec3 floor) {
        List<IceEntity> near = level.getEntitiesOfClass(IceEntity.class, new AABB(floor, floor).inflate(4),
                i -> i.kind() == RIME && i.state() == 0 && i.owner == owner);
        IceEntity ice;
        if (near.isEmpty()) {
            ice = create(level, RIME, floor, owner);
            ice.entityData.set(SIZE, 0.6F);
            level.addFreshEntity(ice);
        } else {
            ice = near.get(0);
            ice.entityData.set(SIZE, Math.min(3.5F, ice.size() + 0.08F));
        }
        ice.lastFed = level.getGameTime();
    }

    /** Вечная мерзлота: лёд расходится кругом от владельца. */
    public static void field(ServerLevel level, LivingEntity owner, float radius) {
        IceEntity ice = create(level, FIELD, owner.position(), owner);
        ice.maxRadius = radius;
        level.addFreshEntity(ice);
        level.playSound(null, owner.getX(), owner.getY(), owner.getZ(), SoundEvents.GLASS_PLACE, ice.getSoundSource(), 2.0F, 0.4F);
    }

    private List<LivingEntity> around(ServerLevel level, AABB area) {
        return level.getEntitiesOfClass(LivingEntity.class, area,
                e -> e != owner && e.isAlive() && (owner == null || !e.isAlliedTo(owner)));
    }

    private void dust(ServerLevel level, Vec3 at) {
        var ground = level.getBlockState(BlockPos.containing(at.x, at.y - 0.5, at.z));
        if (ground.isAir()) ground = Blocks.PACKED_ICE.defaultBlockState();
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ground), at.x, at.y, at.z, 30, 0.35, 0.15, 0.35, 0.12);
        level.sendParticles(ParticleTypes.SNOWFLAKE, at.x, at.y + 0.2, at.z, 15, 0.3, 0.2, 0.3, 0.05);
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) {
            clientTick();
            return;
        }
        ServerLevel level = (ServerLevel) level();
        stateAge++;
        switch (kind()) {
            case SHELL -> {
                if (!(linked() instanceof LivingEntity target) || !target.isAlive() || !Frost.frozen(target)) discard();
                else setPos(target.position());
            }
            case RIME -> tickRime(level);
            case SPIKE -> {
                if (tickCount >= 12) {
                    Frost.breakEffect(level, position().add(0, 1, 0), 60, 0.35);
                    discard();
                }
            }
            case SHARD -> tickShard(level);
            default -> tickField(level);
        }
    }

    private void clientTick() {
        if (clientState != state()) {
            clientState = state();
            clientStateStart = tickCount;
        }
        if (kind() == RIME && state() == 0) {
            for (int i = 0; i < 2 + size() * 4; i++) {
                double angle = random.nextDouble() * Math.PI * 2, r = Math.sqrt(random.nextDouble()) * size();
                level().addParticle(ParticleTypes.SNOWFLAKE, getX() + Math.cos(angle) * r, getY() + 0.08, getZ() + Math.sin(angle) * r, 0, 0.005, 0);
            }
        }
    }

    private void tickRime(ServerLevel level) {
        long now = level.getGameTime();
        if (state() == 0) {
            if (tickCount > 300) discard();
            else if (now - lastFed > 40) { // через пару секунд после тумана вырастают глыбы
                setState(1);
                float r = size();
                dust(level, position().add(0, 0.2, 0));
                level.playSound(null, getX(), getY(), getZ(), SoundEvents.GLASS_PLACE, getSoundSource(), 2.0F, 0.5F);
                if (owner != null) {
                    for (LivingEntity e : around(level, new AABB(position(), position()).inflate(r, 0.5, r).expandTowards(0, 1.5, 0))) {
                        Frost.freeze(e, owner);
                    }
                }
            }
        } else if (stateAge >= Frost.DURATION) {
            Frost.breakEffect(level, position().add(0, 0.6, 0), (int) (40 + size() * 30), size() * 0.5);
            discard();
        }
    }

    private void tickShard(ServerLevel level) {
        if (owner == null || !owner.isAlive()) {
            shatter(level);
            return;
        }
        switch (state()) {
            case FLOATING -> {
                setPos(hover(owner, owner.position(), owner.getYRot(), side(), tickCount));
                entityData.set(DIR, owner.getLookAngle().toVector3f());
                if (tickCount > 400) shatter(level);
            }
            case FLYING -> {
                Vec3 from = position();
                Vec3 to = from.add(dir().scale(1.4));
                BlockHitResult wall = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
                Vec3 end = wall.getType() == HitResult.Type.MISS ? to : wall.getLocation();
                for (LivingEntity e : around(level, new AABB(from, end).inflate(1))) {
                    var hit = e.getBoundingBox().inflate(0.25).clip(from, end);
                    if (hit.isEmpty() && !e.getBoundingBox().inflate(0.25).contains(from)) continue;
                    e.invulnerableTime = 0;
                    e.hurt(owner.damageSources().mobProjectile(this, owner), 9);
                    stuckIn = e;
                    Vec3 at = hit.orElse(from);
                    stuckOffset = at.subtract(e.position());
                    setPos(at);
                    stick(level);
                    return;
                }
                setPos(end);
                if (wall.getType() != HitResult.Type.MISS) stick(level);
                else if (stateAge > 40) shatter(level);
            }
            default -> {
                if (stuckIn != null && stuckIn.isAlive()) setPos(stuckIn.position().add(stuckOffset));
                if (stateAge >= 10) shatter(level);
            }
        }
    }

    private void stick(ServerLevel level) {
        setState(STUCK);
        level.playSound(null, getX(), getY(), getZ(), SoundEvents.TRIDENT_HIT_GROUND, getSoundSource(), 1.2F, 1.5F);
        level.sendParticles(ParticleTypes.SNOWFLAKE, getX(), getY(), getZ(), 20, 0.15, 0.15, 0.15, 0.1);
    }

    private void shatter(ServerLevel level) {
        Frost.breakEffect(level, position(), 35, 0.25);
        discard();
    }

    private void tickField(ServerLevel level) {
        DomainStore store = DomainStore.get(level);
        float radius = Math.min(maxRadius, tickCount * 0.8F);
        if (!melting && (radius < maxRadius || size() != maxRadius)) { // пока тает, заново не покрываем
            entityData.set(SIZE, Math.max(0.1F, radius));
            cover(level, store, radius);
        }
        if (tickCount < 100) return;
        if (!melting) {
            melting = true;
            if (random.nextBoolean()) { // резко раскалывается
                for (int i = 0; i < ice.size(); i += 3) Frost.breakEffect(level, Vec3.atCenterOf(ice.get(i)).add(0, 0.6, 0), 8, 0.4);
                ice.forEach(pos -> store.restoreAt(level, getUUID(), pos));
                ice.clear();
                discard();
                return;
            }
            setState(1);
        }
        // тает от краёв к середине
        int portion = Math.max(1, ice.size() / 12);
        for (int i = 0; i < portion && !ice.isEmpty(); i++) {
            BlockPos pos = ice.remove(ice.size() - 1);
            store.restoreAt(level, getUUID(), pos);
            if (random.nextInt(4) == 0) {
                level.sendParticles(ParticleTypes.FALLING_WATER, pos.getX() + 0.5, pos.getY() + 1.1, pos.getZ() + 0.5, 3, 0.3, 0, 0.3, 0);
            }
        }
        if (tickCount % 5 == 0) level.playSound(null, getX(), getY(), getZ(), SoundEvents.SNOW_BREAK, getSoundSource(), 0.8F, 1.4F);
        entityData.set(SIZE, Math.max(0.1F, size() - maxRadius / 14F));
        if (ice.isEmpty()) discard();
    }

    /** Заменяет верхние блоки пола льдом до заданного радиуса (всё вернётся обратно). */
    private void cover(ServerLevel level, DomainStore store, float radius) {
        int r = (int) Math.ceil(radius);
        BlockPos center = blockPosition();
        boolean added = false;
        for (int x = -r; x <= r; x++) {
            for (int z = -r; z <= r; z++) {
                if (x * x + z * z > radius * radius) continue;
                for (int y = 2; y >= -3; y--) {
                    BlockPos pos = center.offset(x, y, z);
                    var state = level.getBlockState(pos);
                    if (!state.isCollisionShapeFullBlock(level, pos) || level.getBlockState(pos.above()).isCollisionShapeFullBlock(level, pos.above())) continue;
                    if (level.getBlockEntity(pos) == null && store.replace(level, getUUID(), pos, ModContent.PERMA_ICE.get().defaultBlockState())) {
                        ice.add(pos);
                        added = true;
                    }
                    break;
                }
            }
        }
        for (LivingEntity e : around(level, new AABB(position(), position()).inflate(radius, 1, radius))) {
            if (e.onGround() && e.position().subtract(position()).horizontalDistance() <= radius) Frost.freeze(e, owner);
        }
        if (added) {
            DomainStore.flush(level);
            if (tickCount % 3 == 0) level.playSound(null, getX(), getY(), getZ(), SoundEvents.GLASS_PLACE, getSoundSource(), 1.2F, 0.7F);
        }
    }
}

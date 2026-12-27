package dev.cursedarts.entity;

import dev.cursedarts.core.DomainBarrierBlock;
import dev.cursedarts.core.Effects;
import dev.cursedarts.core.ModContent;
import dev.cursedarts.technique.Technique;
import dev.cursedarts.technique.Techniques;
import dev.cursedarts.technique.domain.Domain;
import net.minecraft.core.BlockPos;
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
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.*;

/**
 * Закрытая территория: купол из временных блоков, который нарастает из-за спины.
 * Открытая: без барьера, держится, пока владелец внутри радиуса.
 */
public class DomainEntity extends VisualEntity {
    public static final int BUILD_TICKS = 40;
    private static final EntityDataAccessor<Float> RADIUS = SynchedEntityData.defineId(DomainEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> COLOR = SynchedEntityData.defineId(DomainEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> OPEN = SynchedEntityData.defineId(DomainEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Float> FACING = SynchedEntityData.defineId(DomainEntity.class, EntityDataSerializers.FLOAT);

    private UUID owner;
    private String technique = "";
    private float power;
    private final Set<UUID> trapped = new HashSet<>();
    private final Deque<BlockPos> toBuild = new ArrayDeque<>();
    private final Set<BlockPos> placed = new LinkedHashSet<>();
    private int perTick;

    public DomainEntity(EntityType<? extends DomainEntity> type, Level level) { super(type, level); }

    public static void spawn(ServerLevel level, LivingEntity owner, Domain domain, float power, boolean open) {
        DomainEntity d = new DomainEntity(ModContent.DOMAIN.get(), level);
        float radius = open ? domain.openRadius() : domain.radius();
        BlockPos base = owner.blockPosition();
        d.setPos(base.getX() + 0.5, base.getY(), base.getZ() + 0.5);
        d.owner = owner.getUUID();
        d.technique = dev.cursedarts.core.CEData.of(owner).technique();
        d.power = power;
        d.entityData.set(RADIUS, radius);
        d.entityData.set(COLOR, domain.color());
        d.entityData.set(OPEN, open);
        d.entityData.set(FACING, owner.getYRot());
        if (!open) {
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, owner.getBoundingBox().inflate(radius),
                    e -> e.distanceTo(owner) < radius - 1)) {
                d.trapped.add(e.getUUID());
            }
            d.planShell(base, radius, Vec3.directionFromRotation(0, owner.getYRot()));
        }
        level.addFreshEntity(d);
    }

    /** Полусфера и пол; порядок постройки: от спины владельца к лицу. */
    private void planShell(BlockPos base, float radius, Vec3 forward) {
        List<BlockPos> list = new ArrayList<>();
        int r = (int) Math.ceil(radius) + 1;
        for (BlockPos p : BlockPos.betweenClosed(base.offset(-r, -1, -r), base.offset(r, r, r))) {
            double dx = p.getX() - base.getX(), dy = p.getY() - base.getY(), dz = p.getZ() - base.getZ();
            double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
            boolean shell = dy >= 0 && dist >= radius - 0.5 && dist < radius + 0.7;
            boolean floor = dy == -1 && Math.sqrt(dx * dx + dz * dz) < radius + 0.7;
            if (shell || floor) list.add(p.immutable());
        }
        list.sort(Comparator.comparingDouble(p -> (p.getX() - base.getX()) * forward.x + (p.getZ() - base.getZ()) * forward.z
                + (p.getY() - base.getY()) * 0.25));
        toBuild.addAll(list);
        perTick = Math.max(1, list.size() / BUILD_TICKS + 1);
    }

    public boolean owns(BlockPos pos) { return !isRemoved() && placed.contains(pos); }
    public boolean isOwner(LivingEntity e) { return e.getUUID().equals(owner); }
    public float radius() { return entityData.get(RADIUS); }
    public int color() { return entityData.get(COLOR); }
    public boolean open() { return entityData.get(OPEN); }
    public float facing() { return entityData.get(FACING); }
    public float power() { return power; }

    /** Барьер разлетается на осколки. */
    public void collapse() {
        if (level() instanceof ServerLevel level) {
            BlockState state = ModContent.DOMAIN_BARRIER.get().defaultBlockState();
            int i = 0;
            for (BlockPos pos : placed) {
                if (!level.getBlockState(pos).is(ModContent.DOMAIN_BARRIER.get())) continue;
                level.removeBlock(pos, false);
                if (pos.getY() >= getBlockY() && i++ % 3 == 0) {
                    level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, state),
                            pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 6, 0.35, 0.35, 0.35, 0.05);
                }
            }
            level.playSound(null, getX(), getY(), getZ(), SoundEvents.GLASS_BREAK, getSoundSource(), 4.0F, 0.5F);
            level.playSound(null, getX(), getY(), getZ(), SoundEvents.GLASS_BREAK, getSoundSource(), 4.0F, 0.9F);
        }
        placed.clear();
        toBuild.clear();
        discard();
    }

    @Override
    protected void defineSynchedData() {
        entityData.define(RADIUS, 10F);
        entityData.define(COLOR, 0);
        entityData.define(OPEN, false);
        entityData.define(FACING, 0F);
    }

    private void build(ServerLevel level) {
        BlockState front = ModContent.DOMAIN_BARRIER.get().defaultBlockState().setValue(DomainBarrierBlock.FRONT, true);
        for (int i = 0; i < perTick && !toBuild.isEmpty(); i++) {
            BlockPos pos = toBuild.removeFirst();
            // только в воздух: постройки и рельеф не трогаем
            if (!level.getBlockState(pos).isAir()) continue;
            if (!level.getEntitiesOfClass(LivingEntity.class, new AABB(pos)).isEmpty()) continue;
            placed.add(pos);
            level.setBlock(pos, front, 3);
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel level)) return;
        Technique t = Techniques.get(technique);
        Domain domain = t == null ? null : t.domain();
        LivingEntity master = owner != null && level.getEntity(owner) instanceof LivingEntity l && l.isAlive() ? l : null;
        float r = radius();
        double ownerDist = master == null ? 0 : Math.sqrt(Math.pow(master.getX() - getX(), 2) + Math.pow(master.getZ() - getZ(), 2));
        if (domain == null || master == null || tickCount >= domain.duration() || ownerDist > r + (open() ? 0 : 2)) {
            collapse();
            return;
        }
        build(level);

        List<LivingEntity> targets = new ArrayList<>();
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(r + 2),
                e -> e.isAlive() && !e.isSpectator())) {
            Vec3 from = e.position().add(0, e.getBbHeight() / 2, 0).subtract(position());
            double dist = from.length();
            boolean inside;
            if (open()) {
                inside = dist < r;
            } else {
                inside = trapped.contains(e.getUUID());
                if (tickCount > BUILD_TICKS) {
                    if (inside && dist > r) push(e, from, r - 2);
                    else if (!inside && e != master && dist < r - 1) push(e, from, r + 1.5);
                }
            }
            if (inside && e != master && !e.isAlliedTo(master)
                    && !(e instanceof net.minecraft.world.entity.player.Player p && p.isCreative())) {
                targets.add(e);
            }
        }
        // открытая территория бьёт сразу, закрытая после того как сомкнётся
        if ((open() || tickCount > BUILD_TICKS) && tickCount % domain.interval() == 0) domain.sureHit(level, this, master, targets);
    }

    private void push(LivingEntity e, Vec3 from, double distance) {
        Vec3 to = position().add(from.normalize().scale(distance));
        e.teleportTo(to.x, Math.max(getY(), Math.min(e.getY(), to.y)), to.z);
        e.setDeltaMovement(Vec3.ZERO);
        e.hurtMarked = true;
        Effects.burst((ServerLevel) level(), Effects.spark(0xFFFFFF), e.position().add(0, 1, 0), 8, 0.3, 0.2);
    }
}

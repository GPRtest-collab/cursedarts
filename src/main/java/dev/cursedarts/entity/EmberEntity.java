package dev.cursedarts.entity;

import dev.cursedarts.core.Effects;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.core.Direction;
import net.minecraft.core.BlockPos;
import dev.cursedarts.net.Net;
import dev.cursedarts.core.EmberFireBlock;
import dev.cursedarts.core.ModContent;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/** Жук-уголёк: липнет и взрывается через секунду. Без липкости это капля лавы из жерла. */
public class EmberEntity extends VisualEntity {
    private static final EntityDataAccessor<Boolean> DROP = SynchedEntityData.defineId(EmberEntity.class, EntityDataSerializers.BOOLEAN);
    private static final DustParticleOptions ORANGE = new DustParticleOptions(new Vector3f(1.0F, 0.45F, 0.05F), 1.6F);
    private LivingEntity owner;
    private Vec3 velocity = Vec3.ZERO;
    private Entity stuckTo;
    private Vec3 offset = Vec3.ZERO;
    private boolean sticky;
    private java.util.List<LivingEntity> marked = java.util.List.of(); // если не пусто, вредит только им
    private LivingEntity quarry;
    private int fuse = -1;

    public EmberEntity(EntityType<? extends EmberEntity> type, Level level) { super(type, level); }

    public static void spawn(ServerLevel level, LivingEntity owner, Vec3 from, Vec3 velocity, boolean sticky) {
        EmberEntity e = new EmberEntity(ModContent.EMBER.get(), level);
        e.owner = owner;
        e.velocity = velocity;
        e.sticky = sticky;
        e.entityData.set(DROP, !sticky);
        e.setPos(from);
        level.addFreshEntity(e);
    }

    /** Жук, которому назначена помеченная цель. */
    public static void send(ServerLevel level, LivingEntity owner, Vec3 from, Vec3 velocity,
                            java.util.List<LivingEntity> marked, int index) {
        EmberEntity e = new EmberEntity(ModContent.EMBER.get(), level);
        e.owner = owner;
        e.velocity = velocity;
        e.sticky = true;
        e.marked = java.util.List.copyOf(marked);
        e.quarry = marked.get(index);
        e.setPos(from);
        level.addFreshEntity(e);
    }

    private boolean harms(LivingEntity e) {
        return e != owner && e.isAlive() && !e.isAlliedTo(owner) && (marked.isEmpty() || marked.contains(e));
    }

    @Override
    protected void defineSynchedData() { entityData.define(DROP, false); }

    public boolean drop() { return entityData.get(DROP); }

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel level)) {
            level().addParticle(drop() ? ParticleTypes.FALLING_LAVA : ParticleTypes.SMALL_FLAME, getX(), getY(), getZ(), 0, 0, 0);
            return;
        }
        if (owner == null) { discard(); return; }
        if (fuse >= 0) {
            if (stuckTo != null && stuckTo.isAlive()) setPos(stuckTo.position().add(offset));
            if (--fuse <= 0) pop(level);
            return;
        }
        if (quarry != null && !quarry.isAlive()) quarry = marked.stream().filter(LivingEntity::isAlive).findFirst().orElse(null);
        if (quarry != null) { // помеченную цель преследуем и из-за спины
            if (tickCount > 3) {
                Vec3 to = quarry.getBoundingBox().getCenter().subtract(position()).normalize().scale(0.8);
                velocity = velocity.scale(0.55).add(to.scale(0.45));
            }
        } else {
            LivingEntity prey = sticky && marked.isEmpty() && tickCount > 2 ? nearestPrey(level, owner, position(), 8) : null;
            if (prey != null) { // жук заметил цель и заворачивает к ней
                Vec3 to = prey.getBoundingBox().getCenter().subtract(position()).normalize().scale(0.75);
                velocity = velocity.scale(0.65).add(to.scale(0.35));
            }
            velocity = sticky // жуки мечутся, плевки жерл летят дугой
                    ? velocity.add((random.nextFloat() - 0.5) * 0.08, (random.nextFloat() - 0.5) * 0.06, (random.nextFloat() - 0.5) * 0.08)
                    : velocity.add(0, -0.04, 0);
        }
        Vec3 from = position();
        Vec3 to = from.add(velocity);
        HitResult wall = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        Vec3 end = wall.getType() == HitResult.Type.MISS ? to : wall.getLocation();
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().expandTowards(velocity).inflate(0.2),
                this::harms)) {
            var hit = e.getBoundingBox().inflate(0.2).clip(from, end);
            if (hit.isEmpty() && !e.getBoundingBox().inflate(0.2).contains(from)) continue;
            stuckTo = e;
            offset = hit.orElse(from).subtract(e.position());
            end = hit.orElse(from);
            land(level);
            setPos(end);
            return;
        }
        if (wall.getType() != HitResult.Type.MISS) {
            setPos(end.subtract(velocity.normalize().scale(0.08)));
            land(level);
            return;
        }
        setPos(to);
        if (tickCount > (marked.isEmpty() ? 40 : 90)) pop(level);
    }

    /** Ближайший видимый враг: для игрока монстры и другие игроки, для моба его цель и игроки. */
    static LivingEntity nearestPrey(ServerLevel level, LivingEntity owner, Vec3 from, double range) {
        LivingEntity best = null;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new net.minecraft.world.phys.AABB(from, from).inflate(range),
                e -> e != owner && e.isAlive() && !e.isSpectator() && !e.isAlliedTo(owner))) {
            boolean enemy = e instanceof net.minecraft.world.entity.player.Player p ? !p.isCreative()
                    : owner instanceof net.minecraft.world.entity.Mob mob ? mob.getTarget() == e
                    : e instanceof net.minecraft.world.entity.monster.Enemy;
            if (!enemy || best != null && e.distanceToSqr(from) >= best.distanceToSqr(from)) continue;
            Vec3 center = e.getBoundingBox().getCenter();
            if (level.clip(new ClipContext(from, center, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, e)).getType()
                    == HitResult.Type.MISS) best = e;
        }
        return best;
    }

    private void land(ServerLevel level) {
        if (!sticky) { pop(level); return; }
        fuse = 20;
        level.playSound(null, getX(), getY(), getZ(), SoundEvents.SILVERFISH_STEP, getSoundSource(), 1.0F, 1.8F);
    }

    private void pop(ServerLevel level) {
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(sticky ? 1.6 : 1.0),
                this::harms)) {
            e.invulnerableTime = 0;
            e.hurt(owner.damageSources().mobProjectile(this, owner), sticky ? 4 : 2);
            e.setSecondsOnFire(3);
            if (sticky) e.knockback(0.35, getX() - e.getX(), getZ() - e.getZ());
        }
        if (sticky) boom(level);
        else splash(level);
        discard();
    }

    private void boom(ServerLevel level) {
        Effects.burst(level, ORANGE, position(), 30, 0.5, 0.2);
        Effects.burst(level, ParticleTypes.FLAME, position(), 15, 0.2, 0.12);
        Effects.burst(level, ParticleTypes.LAVA, position(), 4, 0.2, 0);
        // удар: вспышка, волна воздуха, толчок камеры и низкий раскат поверх хлопка
        Effects.burst(level, ParticleTypes.FLASH, position(), 1, 0, 0);
        Effects.burst(level, ParticleTypes.EXPLOSION, position(), 1, 0, 0);
        Effects.airRing(level, position(), new Vec3(0, 1, 0), 2.2F);
        for (var p : level.players()) {
            if (p.distanceToSqr(this) < 100) Net.shake(p, 0.5F, 7);
        }
        level.playSound(null, getX(), getY(), getZ(), SoundEvents.FIREWORK_ROCKET_BLAST, getSoundSource(), 1.0F, 0.8F);
        level.playSound(null, getX(), getY(), getZ(), SoundEvents.GENERIC_EXPLODE, getSoundSource(), 0.8F, 1.35F);
        level.playSound(null, getX(), getY(), getZ(), SoundEvents.LIGHTNING_BOLT_IMPACT, getSoundSource(), 0.7F, 1.5F);
        BlockPos at = blockPosition();
        EmberFireBlock.ignite(level, at);
        for (Direction side : Direction.Plane.HORIZONTAL) {
            if (random.nextFloat() < 0.5F) EmberFireBlock.ignite(level, at.relative(side));
        }
    }

    private void splash(ServerLevel level) {
        Effects.burst(level, ParticleTypes.LAVA, position(), 6, 0.15, 0);
        level.playSound(null, getX(), getY(), getZ(), SoundEvents.LAVA_POP, getSoundSource(), 1.2F, 0.8F);
        EmberFireBlock.ignite(level, blockPosition());
    }
}

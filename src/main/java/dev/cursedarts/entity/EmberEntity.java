package dev.cursedarts.entity;

import dev.cursedarts.core.Effects;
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

/** Жук-уголёк: липнет и хлопает через секунду. Жерла плюются такими же, но без задержки. */
public class EmberEntity extends VisualEntity {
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
    protected void defineSynchedData() {}

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel level)) {
            level().addParticle(ParticleTypes.SMALL_FLAME, getX(), getY(), getZ(), 0, 0, 0);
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
                    : velocity.add(0, -0.03, 0);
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
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(1.6),
                this::harms)) {
            e.invulnerableTime = 0;
            e.hurt(owner.damageSources().mobProjectile(this, owner), sticky ? 4 : 5);
            e.setSecondsOnFire(3);
        }
        Effects.burst(level, ORANGE, position(), 30, 0.5, 0.2);
        Effects.burst(level, ParticleTypes.FLAME, position(), 15, 0.2, 0.12);
        Effects.burst(level, ParticleTypes.LAVA, position(), 4, 0.2, 0);
        level.playSound(null, getX(), getY(), getZ(), SoundEvents.FIREWORK_ROCKET_BLAST, getSoundSource(), 1.0F, 0.8F);
        discard();
    }
}

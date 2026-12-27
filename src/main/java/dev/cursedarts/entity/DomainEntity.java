package dev.cursedarts.entity;

import dev.cursedarts.core.Effects;
import dev.cursedarts.core.ModContent;
import dev.cursedarts.technique.Technique;
import dev.cursedarts.technique.Techniques;
import dev.cursedarts.technique.domain.Domain;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Барьер территории: не выпускает тех, кто внутри, и не впускает остальных. Блоки мира не меняет. */
public class DomainEntity extends VisualEntity {
    private static final EntityDataAccessor<Float> RADIUS = SynchedEntityData.defineId(DomainEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> COLOR = SynchedEntityData.defineId(DomainEntity.class, EntityDataSerializers.INT);

    private UUID owner;
    private String technique = "";
    private float power;
    private final Set<UUID> trapped = new HashSet<>();

    public DomainEntity(EntityType<? extends DomainEntity> type, Level level) { super(type, level); }

    public static void spawn(ServerLevel level, LivingEntity owner, Domain domain, float power) {
        DomainEntity d = new DomainEntity(ModContent.DOMAIN.get(), level);
        d.setPos(owner.position());
        d.owner = owner.getUUID();
        d.technique = dev.cursedarts.core.CEData.of(owner).technique();
        d.power = power;
        d.entityData.set(RADIUS, domain.radius());
        d.entityData.set(COLOR, domain.color());
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, owner.getBoundingBox().inflate(domain.radius()),
                e -> e.distanceTo(owner) < domain.radius())) {
            d.trapped.add(e.getUUID());
        }
        level.addFreshEntity(d);
    }

    public float radius() { return entityData.get(RADIUS); }
    public int color() { return entityData.get(COLOR); }
    public float power() { return power; }

    public void collapse() {
        if (level() instanceof ServerLevel level) {
            level.playSound(null, getX(), getY(), getZ(), SoundEvents.GLASS_BREAK, getSoundSource(), 3.0F, 0.5F);
        }
        discard();
    }

    @Override
    protected void defineSynchedData() {
        entityData.define(RADIUS, 10F);
        entityData.define(COLOR, 0);
    }

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel level)) return;
        Technique t = Techniques.get(technique);
        Domain domain = t == null ? null : t.domain();
        LivingEntity master = owner != null && level.getEntity(owner) instanceof LivingEntity l && l.isAlive() ? l : null;
        if (domain == null || master == null || tickCount >= domain.duration() || master.distanceTo(this) > radius() + 2) {
            collapse();
            return;
        }
        float r = radius();
        List<LivingEntity> targets = new ArrayList<>();
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(r + 2),
                e -> e.isAlive() && !e.isSpectator())) {
            Vec3 center = e.position().add(0, e.getBbHeight() / 2, 0);
            Vec3 from = center.subtract(position());
            double dist = from.length();
            boolean inside = trapped.contains(e.getUUID());
            if (inside && dist > r - 0.8) push(e, from, r - 1.5);
            else if (!inside && e != master && dist < r + 0.5) push(e, from, r + 1.2);
            if (inside && e != master && !e.isAlliedTo(master)
                    && !(e instanceof net.minecraft.world.entity.player.Player p && p.isCreative())) {
                targets.add(e);
            }
        }
        if (tickCount % domain.interval() == 0) domain.sureHit(level, this, master, targets);
    }

    private void push(LivingEntity e, Vec3 from, double distance) {
        Vec3 to = position().add(from.normalize().scale(distance));
        double y = Math.max(to.y - e.getBbHeight() / 2, Math.min(e.getY(), getY() + radius() - 2));
        e.teleportTo(to.x, y, to.z);
        e.setDeltaMovement(Vec3.ZERO);
        e.hurtMarked = true;
        Effects.burst((ServerLevel) level(), Effects.spark(0xFFFFFF), e.position().add(0, 1, 0), 8, 0.3, 0.2);
    }
}

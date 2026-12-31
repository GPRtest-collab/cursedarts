package dev.cursedarts.entity;

import dev.cursedarts.core.CEData;
import dev.cursedarts.core.DomainBarrierBlock;
import dev.cursedarts.core.DomainStore;
import dev.cursedarts.core.Jackpot;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.level.block.Blocks;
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
    private final Set<BlockPos> protectedBlocks = new HashSet<>();
    private int perTick;
    private Map<BlockPos, VolcanoInterior.Step> scenery; // пещера вулкана, строится после того как купол сомкнулся
    private boolean introDone;
    private Map<BlockPos, BlockState> beach; // пляж и море Disaster Tides
    private int beachMode; // 0 ничего, 1 сухая половина во время столкновения, 2 море

    // столкновение территорий
    public static final int CLASH_TICKS = 100;
    private UUID challenger;
    private boolean challengerOpen;
    private int clashLeft, clashTotal;
    private float ownerScore, challengerScore;

    // барабаны Idle Death Gamble
    private static final EntityDataAccessor<Integer> THEME = SynchedEntityData.defineId(DomainEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> REELS = SynchedEntityData.defineId(DomainEntity.class, EntityDataSerializers.INT);
    // во время столкновения: тема соперника + 1, его половина там, куда смотрит FACING
    private static final EntityDataAccessor<Integer> CLASH = SynchedEntityData.defineId(DomainEntity.class, EntityDataSerializers.INT);
    private int spinTicks, misses;
    private int[] result = {1, 2, 3};
    private boolean winning;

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
        d.seaYaw = owner.getYRot();
        d.entityData.set(THEME, domain.theme());
        d.entityData.set(REELS, 123);
        if (!open) {
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, owner.getBoundingBox().inflate(radius),
                    e -> e.distanceTo(owner) < radius - 1)) {
                d.trapped.add(e.getUUID());
            }
            d.planShell(base, radius, Vec3.directionFromRotation(0, owner.getYRot()));
            // то, на чём висят картины и рамки, оставляем на месте
            for (HangingEntity h : level.getEntitiesOfClass(HangingEntity.class, new AABB(base).inflate(radius + 2))) {
                BlockPos.betweenClosedStream(h.getBoundingBox().inflate(0.6)).forEach(p -> d.protectedBlocks.add(p.immutable()));
            }
        }
        level.addFreshEntity(d);
    }

    /** Полусфера и пол; порядок постройки: от спины владельца к лицу. */
    private void planShell(BlockPos base, float radius, Vec3 forward) {
        List<BlockPos> list = new ArrayList<>();
        int r = (int) Math.ceil(radius) + 1;
        for (BlockPos p : BlockPos.betweenClosed(base.offset(-r, -2, -r), base.offset(r, r, r))) {
            double dx = p.getX() - base.getX(), dy = p.getY() - base.getY(), dz = p.getZ() - base.getZ();
            double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
            boolean shell = dy >= 0 && dist >= radius - 0.5 && dist < radius + 0.7;
            boolean floor = (dy == -1 || dy == -2) && Math.sqrt(dx * dx + dz * dz) < radius + 0.7;
            if (shell || floor) list.add(p.immutable());
        }
        list.sort(Comparator.comparingDouble(p -> (p.getX() - base.getX()) * forward.x + (p.getZ() - base.getZ()) * forward.z
                + (p.getY() - base.getY()) * 0.25));
        toBuild.addAll(list);
        perTick = Math.max(1, list.size() / BUILD_TICKS + 1);
    }

    public boolean isOwner(LivingEntity e) { return e.getUUID().equals(owner); }
    public float radius() { return entityData.get(RADIUS); }
    public int color() { return entityData.get(COLOR); }
    public boolean open() { return entityData.get(OPEN); }
    public float facing() { return entityData.get(FACING); }
    public float power() { return power; }
    public int theme() { return entityData.get(THEME); }
    /** Тема половины соперника или -1, если столкновения нет. */
    public int clashTheme() { return entityData.get(CLASH) - 1; }
    public int reels() { return entityData.get(REELS); }
    public boolean inClash() { return challenger != null; }
    public boolean isParticipant(LivingEntity e) { return isOwner(e) || e.getUUID().equals(challenger); }

    /** Барьер разлетается на осколки, спрятанные блоки возвращаются. */
    public void collapse() {
        if (level() instanceof ServerLevel level) {
            BlockState state = (theme() == 1 ? ModContent.DOMAIN_BARRIER_WHITE : ModContent.DOMAIN_BARRIER).get().defaultBlockState();
            int i = 0;
            for (BlockPos pos : placed) {
                if (pos.getY() >= getBlockY() && i++ % 3 == 0) {
                    level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, state),
                            pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 6, 0.35, 0.35, 0.35, 0.05);
                }
            }
            if (beachMode == 2) surface(level); // пловцов наверх, пока море не вернулось в землю
            DomainStore.get(level).restore(level, getUUID());
            DomainStore.flush(level);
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
        entityData.define(THEME, 0);
        entityData.define(CLASH, 0);
        entityData.define(REELS, 0);
    }

    private void build(ServerLevel level) {
        DomainStore store = DomainStore.get(level);
        int floorY = getBlockY() - 1;
        for (int i = 0; i < perTick && !toBuild.isEmpty(); i++) {
            BlockPos pos = toBuild.removeFirst();
            if (protectedBlocks.contains(pos)) continue;
            List<LivingEntity> inside = level.getEntitiesOfClass(LivingEntity.class, new AABB(pos));
            if (!inside.isEmpty()) {
                if (pos.getY() == floorY) { // пол не должен замуровывать: поднимаем на него
                    for (LivingEntity e : inside) e.teleportTo(e.getX(), floorY + 1, e.getZ());
                } else {
                    if (tickCount < BUILD_TICKS) toBuild.addLast(pos);
                    continue;
                }
            }
            BlockState front = barrierFor(pos).defaultBlockState().setValue(DomainBarrierBlock.FRONT, true);
            if (store.replace(level, getUUID(), pos, front)) placed.add(pos);
        }
    }

    /** Когда купол сомкнулся, всё внутри исчезает (и вернётся после). */
    private void clearInside(ServerLevel level) {
        DomainStore store = DomainStore.get(level);
        BlockState air = Blocks.AIR.defaultBlockState();
        BlockPos base = blockPosition();
        float radius = radius();
        int r = (int) Math.ceil(radius);
        int i = 0;
        for (int dy = r; dy >= 0; dy--) {
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (Math.sqrt(dx * dx + dy * dy + dz * dz) >= radius - 0.5) continue;
                    BlockPos pos = base.offset(dx, dy, dz);
                    BlockState state = level.getBlockState(pos);
                    if (state.isAir() || protectedBlocks.contains(pos) || state.getBlock() instanceof DomainBarrierBlock) continue;
                    if (store.replace(level, getUUID(), pos, air) && i++ % 12 == 0) {
                        level.sendParticles(ParticleTypes.REVERSE_PORTAL, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
                                4, 0.3, 0.3, 0.3, 0.05);
                    }
                }
            }
        }
    }

    // ---------------- столкновение территорий ----------------

    private static float startScore(LivingEntity e) {
        CEData d = CEData.of(e);
        return d.ce() / d.maxCe() * 30 + d.maxCe() / 100F + e.getRandom().nextFloat() * 15;
    }

    public void startClash(LivingEntity by, boolean open) {
        if (!(level() instanceof ServerLevel level)) return;
        challenger = by.getUUID();
        challengerOpen = open;
        clashLeft = CLASH_TICKS;
        ownerScore = level.getEntity(owner) instanceof LivingEntity l ? startScore(l) : 0;
        challengerScore = startScore(by);
        Domain theirs = domainOf(by);
        entityData.set(CLASH, theirs == null ? 1 : theirs.theme() + 1);
        Vec3 dir = by.position().subtract(position()).multiply(1, 0, 1);
        if (dir.lengthSqr() < 1) dir = Vec3.directionFromRotation(0, by.getYRot()).reverse();
        dir = dir.normalize();
        entityData.set(FACING, (float) Math.toDegrees(Math.atan2(-dir.x, dir.z)));
        trapped.add(owner);
        trapped.add(challenger);
        // соперник оказывается внутри, на своей половине
        if (!open() && by.distanceTo(this) > radius() - 2) {
            Vec3 at = position().add(dir.scale(radius() * 0.45));
            by.teleportTo(at.x, getY(), at.z);
        }
        paint(level);
        level.playSound(null, getX(), getY(), getZ(), SoundEvents.END_PORTAL_SPAWN, getSoundSource(), 2.0F, 1.6F);
    }

    private static Domain domainOf(LivingEntity e) {
        Technique t = Techniques.get(CEData.of(e).technique());
        return t == null ? null : t.domain();
    }

    private int themeAt(BlockPos pos) {
        if (inClash()) {
            Vec3 dir = Vec3.directionFromRotation(0, facing());
            if ((pos.getX() + 0.5 - getX()) * dir.x + (pos.getZ() + 0.5 - getZ()) * dir.z > 0) return clashTheme();
        }
        return theme();
    }

    /** Тиков с момента смыкания купола; после интро и в столкновении всё считается уже выросшим. */
    private int sceneryAge() {
        return introDone || inClash() ? Integer.MAX_VALUE / 2 : tickCount - BUILD_TICKS;
    }

    /** Ставит декорации там, где сейчас территория вулкана, и убирает там, где её больше нет. */
    private void decorate(ServerLevel level) {
        if (open() || tickCount < BUILD_TICKS) return;
        if (scenery == null) {
            if (theme() != 2 && clashTheme() != 2) return;
            scenery = VolcanoInterior.plan(blockPosition(), radius());
        }
        int t = sceneryAge();
        scenery.forEach((pos, step) -> {
            if (themeAt(pos) == 2) {
                BlockState want = step.stateAt(t);
                if (want != null) setScenery(level, pos, want);
            } else {
                BlockState now = level.getBlockState(pos);
                if (!now.is(step.state().getBlock()) && !now.is(step.early().getBlock())) return;
                setScenery(level, pos, placed.contains(pos) ? barrierFor(pos).defaultBlockState() : Blocks.AIR.defaultBlockState());
            }
        });
    }

    private void setScenery(ServerLevel level, BlockPos pos, BlockState want) {
        if (protectedBlocks.contains(pos)) return;
        boolean harmless = want.isAir() || want.is(ModContent.DOMAIN_FIRE.get()) || want.is(ModContent.DOMAIN_LAVA.get()) || want.is(Blocks.LIGHT)
                || pos.getY() < getBlockY();
        if (!harmless && !level.getEntitiesOfClass(LivingEntity.class, new AABB(pos)).isEmpty()) return; // никого не замуровываем
        DomainStore store = DomainStore.get(level);
        if (store.contains(pos)) level.setBlock(pos, want, 2 | 16);
        else store.replace(level, getUUID(), pos, want);
    }

    /**
     * Раскрытие вулкана по фазам: темнота, волна пола с трещинами, всплески лавы, подъём колонн и стен.
     * При столкновении территорий интро пропускается, чтобы половины сразу были видны.
     */
    private void intro(ServerLevel level) {
        if (inClash() || theme() != 2) {
            decorate(level);
            introDone = true;
            return;
        }
        if (scenery == null) scenery = VolcanoInterior.plan(blockPosition(), radius());
        int t = tickCount - BUILD_TICKS;
        List<BlockPos> cracks = new ArrayList<>();
        scenery.forEach((pos, step) -> {
            BlockState want = step.stateAt(t);
            if (want == null) return;
            boolean crack = pos.getY() < getBlockY() && step.state().is(ModContent.DOMAIN_MAGMA.get());
            if (crack) cracks.add(pos);
            if (want == step.stateAt(t - 1)) return;
            setScenery(level, pos, want);
            Vec3 top = Vec3.atBottomCenterOf(pos).add(0, 1.05, 0);
            if (crack && random.nextInt(3) == 0) {
                if (want.is(ModContent.DOMAIN_MAGMA.get())) {
                    Effects.burst(level, ParticleTypes.SMALL_FLAME, top, 4, 0.3, 0.02);
                    Effects.burst(level, ParticleTypes.LAVA, top, 1, 0.1, 0);
                } else {
                    Effects.burst(level, ParticleTypes.SMOKE, top, 4, 0.3, 0.01);
                }
            } else if (!crack && pos.getY() >= getBlockY() && random.nextInt(14) == 0) {
                Effects.burst(level, new BlockParticleOption(ParticleTypes.BLOCK, want), Vec3.atCenterOf(pos), 6, 0.4, 0.05);
            }
        });
        // всплески лавы из трещин: только частицы, ничего твёрдого в воздухе не остаётся
        if (t >= VolcanoInterior.BURSTS && t < VolcanoInterior.BURSTS_END && t % 2 == 0 && !cracks.isEmpty()) {
            BlockState stone = ModContent.DOMAIN_STONE.get().defaultBlockState();
            for (int i = 0; i < 3; i++) {
                Vec3 top = Vec3.atBottomCenterOf(cracks.get(random.nextInt(cracks.size()))).add(0, 1.1, 0);
                for (int h = 0; h < 6; h++) Effects.burst(level, ParticleTypes.FLAME, top.add(0, h * 0.45, 0), 5, 0.12, 0.03);
                Effects.burst(level, ParticleTypes.LAVA, top, 8, 0.2, 0);
                Effects.burst(level, new BlockParticleOption(ParticleTypes.BLOCK, stone), top, 10, 0.3, 0.2);
                level.playSound(null, top.x, top.y, top.z, SoundEvents.FIRECHARGE_USE, getSoundSource(), 1.2F, 0.6F);
            }
        }
        if (t == VolcanoInterior.PAUSE) introSound(level, SoundEvents.GENERIC_EXPLODE, 0.5F);
        if (t >= VolcanoInterior.PILLARS && t < VolcanoInterior.FIRES && t % 4 == 2) introSound(level, SoundEvents.STONE_PLACE, 0.5F);
        if (t == VolcanoInterior.FIRES) introSound(level, SoundEvents.BLAZE_SHOOT, 0.5F);
        if (t >= VolcanoInterior.INTRO + VolcanoInterior.IGNITE) introDone = true;
    }

    private void introSound(ServerLevel level, net.minecraft.sounds.SoundEvent sound, float pitch) {
        level.playSound(null, getX(), getY(), getZ(), sound, getSoundSource(), 3.0F, pitch);
    }

    /** Куда от центра уходит море. */
    public Vec3 seaward() { return SeaInterior.seaward(seaYaw); }

    private float seaYaw;
    private static final int SEA_INTRO = 64;
    private final Set<BlockPos> laid = new HashSet<>();
    private int seaAge = -1; // тик раскрытия пляжа или -1

    /**
     * Строит, осушает и возвращает пляж. Режим 2: весь пляж с морем. Режим 1 (столкновение): на своей
     * половине всё от уровня пола и выше, вода в один слой, чтобы ей было некуда утечь.
     */
    private void sea(ServerLevel level) {
        int mode = inClash() ? (theme() == 3 || clashTheme() == 3 ? 1 : 0) : theme() == 3 ? 2 : 0;
        if (mode != beachMode) {
            boolean opening = mode == 2 && beachMode == 0 && tickCount <= BUILD_TICKS + 2;
            if (beachMode != 0) drain(level);
            beachMode = mode;
            seaAge = -1;
            if (mode == 0) {
                DomainStore.flush(level);
                return;
            }
            // в столкновении море повёрнуто на ту половину, где стоит Дагон
            float yaw = mode == 2 ? seaYaw : theme() == 3 ? facing() + 180 : facing();
            beach = SeaInterior.plan(blockPosition(), radius(), yaw);
            if (opening) { // сначала запоминаем всё, что затронем, и только потом льём воду
                DomainStore store = DomainStore.get(level);
                BlockState hidden = ModContent.DOMAIN_BARRIER.get().defaultBlockState();
                beach.keySet().forEach(pos -> {
                    if (protectedBlocks.contains(pos) || store.contains(pos)) return;
                    // настоящую породу под полом прячем сразу: оставшись на месте, она при возврате выпала бы дублем
                    store.replace(level, getUUID(), pos, pos.getY() < getBlockY() ? hidden : level.getBlockState(pos));
                });
                seaAge = 0;
            } else {
                beach.forEach((pos, state) -> {
                    if (mode == 2 || pos.getY() >= getBlockY() - 1 && themeAt(pos) == 3) lay(level, pos, state);
                });
            }
            DomainStore.flush(level);
        }
        if (seaAge >= 0) grow(level);
    }

    private void lay(ServerLevel level, BlockPos pos, BlockState state) {
        setScenery(level, pos, state);
        laid.add(pos.immutable());
    }

    /** Когда в раскрытии появляется блок: дно, волна от центра, небо снизу вверх, заросли. */
    private int seaTime(BlockPos pos, BlockState state) {
        int rel = pos.getY() - getBlockY();
        if (rel <= -3) return 8; // глубина не видна, пока цел пол
        if (state.is(ModContent.SEA_SKY.get()) || state.is(ModContent.SEA_CLOUD.get())) return 30 + Math.max(0, rel);
        if (state.is(Blocks.LIGHT) && rel >= 0) return 14 + rel;
        if (state.is(ModContent.SEA_TRUNK.get()) || state.is(ModContent.SEA_LEAVES.get())) return 40 + rel * 2;
        double flat = Math.sqrt(Math.pow(pos.getX() - getBlockX(), 2) + Math.pow(pos.getZ() - getBlockZ(), 2));
        return 10 + (int) (flat / radius() * 22) + Math.max(0, rel);
    }

    private void grow(ServerLevel level) {
        int t = seaAge++;
        beach.forEach((pos, state) -> {
            if (seaTime(pos, state) == t) lay(level, pos, state);
        });
        if (t >= 10 && t <= 32) { // пенный гребень там, где проходит волна
            double r = (t - 10) / 22.0 * (radius() - 1);
            for (int i = 0; i < 28; i++) {
                double a = i * Math.PI * 2 / 28;
                Vec3 at = position().add(Math.cos(a) * r, 0.2, Math.sin(a) * r);
                Effects.burst(level, ParticleTypes.SPLASH, at, 8, 0.4, 0.1);
                if (i % 4 == 0) Effects.burst(level, ParticleTypes.CLOUD, at, 1, 0.2, 0.02);
            }
        }
        if (t == 8) introSound(level, SoundEvents.PLAYER_SPLASH_HIGH_SPEED, 0.5F);
        if (t == 18) introSound(level, SoundEvents.GENERIC_SPLASH, 0.6F);
        if (t == 30) introSound(level, SoundEvents.AMETHYST_BLOCK_CHIME, 0.6F);
        if (t >= 40 && t < 60 && t % 5 == 0) introSound(level, SoundEvents.GRASS_PLACE, 0.6F);
        if (t >= SEA_INTRO) seaAge = -1;
    }

    /** Убирает только то, что ставил пляж: декорации соперника не трогаем. */
    private void drain(ServerLevel level) {
        DomainStore store = DomainStore.get(level);
        surface(level);
        laid.forEach(pos -> {
            if (!getUUID().equals(store.domainAt(pos))) return;
            BlockState now = level.getBlockState(pos);
            if (!ours(now)) return;
            level.setBlock(pos, placed.contains(pos) ? barrierFor(pos).defaultBlockState() : Blocks.AIR.defaultBlockState(), 2 | 16);
        });
        laid.clear();
        beachMode = 0;
    }

    private static boolean ours(BlockState s) {
        return s.is(Blocks.WATER) || s.is(Blocks.LIGHT) || s.is(ModContent.DOMAIN_BARRIER.get()) || s.is(ModContent.DOMAIN_BARRIER_WHITE.get())
                || s.is(ModContent.SEA_SAND.get()) || s.is(ModContent.SEA_DEEP.get()) || s.is(ModContent.SEA_SKY.get())
                || s.is(ModContent.SEA_CLOUD.get()) || s.is(ModContent.SEA_TRUNK.get()) || s.is(ModContent.SEA_LEAVES.get());
    }

    /** Всех, кто ниже уровня пола, поднимает на него. */
    private void surface(ServerLevel level) {
        float r = radius() + 1;
        for (var e : level.getEntitiesOfClass(net.minecraft.world.entity.Entity.class,
                new AABB(position(), position()).inflate(r, 12, r), e -> e instanceof LivingEntity || e instanceof net.minecraft.world.entity.item.ItemEntity)) {
            if (e.getY() < getY() && e.getY() > getY() - 12) e.teleportTo(e.getX(), getY(), e.getZ());
        }
    }

    /** Идёт ли ещё тёмная часть интро, когда зал не должен извергаться. */
    public boolean stillDark() {
        return !introDone && !inClash() && tickCount < BUILD_TICKS + VolcanoInterior.BURSTS;
    }

    /** Блок купола в этой точке: у каждой половины свой цвет. */
    private net.minecraft.world.level.block.Block barrierFor(BlockPos pos) {
        int theme = themeAt(pos);
        return (theme == 1 ? ModContent.DOMAIN_BARRIER_WHITE : ModContent.DOMAIN_BARRIER).get();
    }

    private void paint(ServerLevel level) {
        for (BlockPos pos : placed) {
            BlockState now = level.getBlockState(pos);
            net.minecraft.world.level.block.Block want = barrierFor(pos);
            if (now.getBlock() instanceof DomainBarrierBlock && !now.is(want)) level.setBlock(pos, want.defaultBlockState(), 2 | 16);
        }
        decorate(level);
    }

    /** Столкновение закончилось в пользу соперника: тот же купол переходит к нему. */
    private void takeOver(ServerLevel level, LivingEntity winner, boolean open) {
        Domain domain = domainOf(winner);
        // открытую переделывать не во что, а большой территории тесно в чужом куполе: раскрывается заново
        if (domain == null || open() || domain.radius() > radius() + 0.5F) {
            collapse();
            openFor(level, winner, open);
            return;
        }
        float yaw = facing() + 180;
        if (beachMode != 0) { // сначала убрать старый пляж, его план сейчас сменится
            drain(level);
        }
        owner = winner.getUUID();
        seaYaw = yaw;
        beach = null;
        technique = CEData.of(winner).technique();
        power = CEData.of(winner).ce();
        challenger = null;
        clashTotal = tickCount; // длительность отсчитывается заново
        spinTicks = 0;
        misses = 0;
        entityData.set(THEME, domain.theme());
        entityData.set(CLASH, 0);
        entityData.set(COLOR, domain.color());
        entityData.set(FACING, yaw);
        entityData.set(REELS, 123);
        paint(level);
        Effects.sound(winner, SoundEvents.WARDEN_SONIC_BOOM, 2.0F, 0.8F);
    }

    /** Игрок давит своей энергией: не чаще раза в 3 тика, стоит 4 CE. */
    public void press(ServerPlayer player) {
        CEData d = CEData.of(player);
        long now = player.level().getGameTime();
        if (!inClash() || now - d.getLong("lastPress") < 3 || d.ce() < 4) return;
        d.setLong("lastPress", now);
        d.spend(4);
        if (isOwner(player)) ownerScore += 4;
        else challengerScore += 4;
    }

    private void tickClash(ServerLevel level, LivingEntity a) {
        LivingEntity b = level.getEntity(challenger) instanceof LivingEntity l && l.isAlive() ? l : null;
        if (b == null) {
            challenger = null;
            entityData.set(CLASH, 0);
            paint(level);
            return;
        }
        clashTotal++; // время столкновения не съедает длительность территории
        clashLeft--;
        if (clashLeft % 5 == 0) {
            if (!(a instanceof ServerPlayer)) ownerScore += level.random.nextFloat() * 4;
            if (!(b instanceof ServerPlayer)) challengerScore += level.random.nextFloat() * 4;
            report(a, ownerScore, challengerScore);
            report(b, challengerScore, ownerScore);
        }
        if (clashLeft % 4 == 0) {
            Vec3 mid = a.position().add(b.position()).scale(0.5).add(0, 1.2, 0);
            Effects.burst(level, Effects.spark(CEData.of(a).color()), mid, 12, 0.4, 0.4);
            Effects.burst(level, Effects.spark(CEData.of(b).color()), mid, 12, 0.4, 0.4);
            if (clashLeft % 20 == 0) {
                Effects.airRing(level, mid, b.position().subtract(a.position()), 3.5F);
                Effects.sound(a, SoundEvents.RESPAWN_ANCHOR_CHARGE, 1.0F, 0.6F);
            }
        }
        if (clashLeft > 0) return;
        boolean ownerWins = ownerScore >= challengerScore;
        outcome(a, ownerWins);
        outcome(b, !ownerWins);
        if (!ownerWins) {
            takeOver(level, b, challengerOpen);
        } else {
            challenger = null;
            entityData.set(CLASH, 0);
            paint(level);
        }
    }

    /** Открывает территорию победителя. */
    private static void openFor(ServerLevel level, LivingEntity winner, boolean open) {
        Technique t = Techniques.get(CEData.of(winner).technique());
        if (t != null && t.domain() != null) spawn(level, winner, t.domain(), CEData.of(winner).ce(), open);
    }

    private static void report(LivingEntity e, float mine, float theirs) {
        if (e instanceof ServerPlayer p) {
            p.displayClientMessage(Component.translatable("message.cursedarts.clash", (int) mine, (int) theirs), true);
        }
    }

    private static void outcome(LivingEntity e, boolean won) {
        if (e instanceof ServerPlayer p) {
            p.displayClientMessage(Component.translatable("message.cursedarts.clash_" + (won ? "won" : "lost")), true);
        }
    }

    // ---------------- барабаны ----------------

    /** Запускает прокрутку. Чем дольше не везёт, тем выше шанс. */
    public void spin() {
        if (spinTicks > 0 || inClash() || theme() != 1 || tickCount < BUILD_TICKS) return;
        winning = random.nextFloat() < 0.04F + misses * 0.01F;
        int a = 1 + random.nextInt(7);
        if (winning) {
            result = new int[]{a, a, a};
        } else {
            int b = random.nextFloat() < 0.4F ? a : 1 + random.nextInt(7); // иногда почти повезло
            int c = 1 + random.nextInt(7);
            if (b == a && c == a) c = a % 7 + 1;
            result = new int[]{a, b, c};
        }
        spinTicks = 24;
    }

    private void tickSpin(ServerLevel level, LivingEntity master) {
        if (spinTicks <= 0) return;
        spinTicks--;
        int shown = spinTicks > 14 ? 0 : spinTicks > 7 ? 1 : spinTicks > 0 ? 2 : 3;
        int[] view = new int[3];
        for (int i = 0; i < 3; i++) view[i] = i < shown ? result[i] : 1 + random.nextInt(7);
        entityData.set(REELS, view[0] * 100 + view[1] * 10 + view[2]);
        if (spinTicks % 2 == 0) {
            Effects.sound(master, SoundEvents.NOTE_BLOCK_HAT.value(), 0.8F, 0.8F + shown * 0.3F);
            if (master instanceof ServerPlayer p) {
                p.displayClientMessage(Component.literal("§6[ §f" + view[0] + " §6| §f" + view[1] + " §6| §f" + view[2] + " §6]"), true);
            }
        }
        if (spinTicks == 0) {
            if (winning) {
                collapse();
                Jackpot.start(level, master);
            } else {
                misses++;
            }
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
        if (master == null && inClash()) { // хозяин пал во время столкновения
            if (level.getEntity(challenger) instanceof LivingEntity b && b.isAlive()) takeOver(level, b, challengerOpen);
            else collapse();
            return;
        }
        if (domain == null || master == null || tickCount - clashTotal >= domain.duration() || ownerDist > r + (open() ? 0 : 2)) {
            collapse();
            return;
        }
        build(level);
        if (!open() && tickCount == BUILD_TICKS) clearInside(level);
        if (!open() && tickCount >= BUILD_TICKS && !introDone) intro(level);
        if (!open() && tickCount == BUILD_TICKS) DomainStore.flush(level);
        if (!open() && tickCount > BUILD_TICKS) sea(level);
        if (inClash()) {
            tickClash(level, master);
            if (isRemoved()) return;
        }
        tickSpin(level, master);
        if (isRemoved()) return;

        List<LivingEntity> targets = new ArrayList<>();
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(r + 2),
                e -> e.isAlive() && !e.isSpectator())) {
            Vec3 from = e.position().add(0, e.getBbHeight() / 2, 0).subtract(position());
            double dist = theme() == 3 && from.y < 0 ? from.multiply(1, 0, 1).length() : from.length();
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
        if (!inClash() && (open() || tickCount > BUILD_TICKS) && (seaAge < 0 || seaAge > 36) && tickCount % domain.interval() == 0) domain.sureHit(level, this, master, targets);
    }

    private void push(LivingEntity e, Vec3 from, double distance) {
        Vec3 to = position().add(from.normalize().scale(distance));
        e.teleportTo(to.x, Math.max(getY() - (theme() == 3 ? 9 : 0), Math.min(e.getY(), theme() == 3 && e.getY() < getY() ? e.getY() : to.y)), to.z);
        e.setDeltaMovement(Vec3.ZERO);
        e.hurtMarked = true;
        Effects.burst((ServerLevel) level(), Effects.spark(0xFFFFFF), e.position().add(0, 1, 0), 8, 0.3, 0.2);
    }
}

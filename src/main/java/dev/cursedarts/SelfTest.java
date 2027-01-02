package dev.cursedarts;

import dev.cursedarts.core.CEData;
import dev.cursedarts.core.Combat;
import dev.cursedarts.core.Frost;
import dev.cursedarts.entity.IceEntity;
import net.minecraft.world.entity.LivingEntity;
import dev.cursedarts.core.Weapons;
import net.minecraft.world.InteractionHand;
import dev.cursedarts.core.DomainStore;
import dev.cursedarts.core.ModContent;
import dev.cursedarts.entity.DomainEntity;
import dev.cursedarts.technique.Techniques;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/** Проверка на сборочном сервере: купол прячет блоки и возвращает их. Включается переменной окружения. */
final class SelfTest {
    private static final Logger LOG = LogManager.getLogger("cursedarts-selftest");
    private static int tick;
    private static BlockPos base;
    private static DomainEntity domain;

    static void registerIfRequested() {
        if (System.getenv("CURSEDARTS_SELFTEST") != null) MinecraftForge.EVENT_BUS.addListener(SelfTest::tick);
    }

    private static void check(boolean ok, String what) {
        if (ok) return;
        LOG.error("CURSEDARTS SELFTEST FAILED: {}", what);
        tick = 100000;
    }

    /** Напитывание оружия от полной руки и удар им. */
    private static void weapons(ServerLevel level) {
        Zombie attacker = EntityType.ZOMBIE.create(level);
        Zombie target = EntityType.ZOMBIE.create(level);
        if (attacker == null || target == null) return;
        ItemStack wooden = new ItemStack(Items.WOODEN_SWORD);
        attacker.setItemInHand(InteractionHand.MAIN_HAND, wooden);
        var arm = Weapons.arm(attacker, InteractionHand.MAIN_HAND);
        CEData.of(attacker).setCharge(arm, 90);
        check(!Weapons.armed(attacker), "weapon imbued by a half-full arm");
        CEData.of(attacker).setCharge(arm, 100);
        check(Weapons.armed(attacker), "full arm did not imbue the weapon");
        CEData.of(attacker).setCharge(arm, 80);
        check(Weapons.armed(attacker), "imbue lost too early");
        var hit = Combat.onMeleeHit(attacker, target, 4);
        check(hit.cursed() && hit.damage() > 4, "imbued hit did not add damage");
        check(wooden.getDamageValue() > 5, "wooden sword did not choke");
        check(CEData.of(attacker).charge(arm) == 0, "arm charge was not spent");
        CEData.of(attacker).setInt("wPierce", 0);
    }

    private static LivingEntity frozen;

    /** Заморозка выключает моба и сама проходит. */
    private static void ice(ServerLevel level) {
        Zombie target = EntityType.ZOMBIE.spawn(level, base.offset(12, 1, 12), MobSpawnType.COMMAND);
        check(target != null, "no zombie to freeze");
        if (target == null) return;
        target.setInvulnerable(true);
        Frost.freeze(target, null);
        check(Frost.frozen(target) && target.isNoAi(), "zombie was not frozen");
        frozen = target;
    }

    /** Вечная мерзлота заменяет пол и всё возвращает. */
    private static void field(ServerLevel level) {
        Zombie caster = EntityType.ZOMBIE.spawn(level, base, MobSpawnType.COMMAND);
        if (caster == null) return;
        caster.setNoAi(true);
        caster.setInvulnerable(true);
        IceEntity.field(level, caster, 5);
    }

    private static void afterField(ServerLevel level) {
        if (tick == 790) {
            check(!DomainStore.get(level).domains().isEmpty(), "permafrost placed no ice");
            check(frozen != null && !Frost.frozen(frozen) && !((Zombie) frozen).isNoAi(), "zombie stayed frozen");
        } else if (tick == 900) {
            check(DomainStore.get(level).domains().isEmpty(), "permafrost left ice behind");
            if (tick < 100000) {
                LOG.info("CURSEDARTS SELFTEST OK");
                tick = 100000;
            }
        }
    }

    private static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || tick > 10000) return;
        ServerLevel level = event.getServer().overworld();
        tick++;
        level.resetEmptyTime(); // без игроков сервер через 15 секунд перестаёт тикать сущности
        if (tick == 10) weapons(level);
        if (tick == 745) ice(level);
        if (tick == 746 && tick < 100000) { field(level); return; }
        if (tick > 746 && tick < 100000) { afterField(level); return; }
        if (tick == 20) {
            base = level.getSharedSpawnPos();
            level.setBlockAndUpdate(base.offset(3, 0, 0), Blocks.OAK_LOG.defaultBlockState());
            level.setBlockAndUpdate(base.offset(3, 1, 0), Blocks.OAK_LEAVES.defaultBlockState());
            level.setBlockAndUpdate(base.offset(-3, 0, 0), Blocks.CHEST.defaultBlockState());
            if (level.getBlockEntity(base.offset(-3, 0, 0)) instanceof ChestBlockEntity chest) chest.setItem(5, new ItemStack(Items.DIAMOND, 7));
            level.setBlockAndUpdate(base.offset(0, -1, 3), Blocks.AIR.defaultBlockState());
            Zombie zombie = EntityType.ZOMBIE.spawn(level, base, MobSpawnType.COMMAND);
            check(zombie != null, "zombie did not spawn");
            if (zombie == null) return;
            zombie.setNoAi(true);
            zombie.setInvulnerable(true);
            CEData.of(zombie).setTechnique("shrine");
            DomainEntity.spawn(level, zombie, Techniques.get("shrine").domain(), 100, false);
            var found = level.getEntitiesOfClass(DomainEntity.class, new AABB(base).inflate(5));
            check(!found.isEmpty(), "domain did not spawn");
            if (!found.isEmpty()) domain = found.get(0);
        } else if (tick == 90) {
            check(level.getBlockState(base.offset(3, 0, 0)).isAir(), "log was not hidden");
            check(level.getBlockState(base.offset(3, 1, 0)).isAir(), "leaves were not hidden");
            check(level.getBlockState(base.offset(-3, 0, 0)).isAir(), "chest was not hidden");
            check(level.getEntitiesOfClass(ItemEntity.class, new AABB(base).inflate(8)).isEmpty(), "chest spilled its items");
            check(level.getBlockState(base.offset(0, -1, 3)).is(ModContent.DOMAIN_BARRIER.get()), "no floor over a hole");
            check(level.getBlockState(base.offset(5, -1, 0)).is(ModContent.DOMAIN_BARRIER.get()), "no floor");
            check(level.getBlockState(base.offset(5, -2, 0)).is(ModContent.DOMAIN_BARRIER.get()), "no second floor layer");
            if (domain != null) domain.collapse();
        } else if (tick == 100) {
            check(level.getBlockState(base.offset(3, 0, 0)).is(Blocks.OAK_LOG), "log was not restored");
            check(level.getBlockState(base.offset(3, 1, 0)).is(Blocks.OAK_LEAVES), "leaves were not restored");
            check(level.getBlockState(base.offset(0, -1, 3)).isAir(), "hole was not restored");
            check(!level.getBlockState(base.offset(5, -1, 0)).is(ModContent.DOMAIN_BARRIER.get()), "floor was not restored");
            check(level.getBlockEntity(base.offset(-3, 0, 0)) instanceof ChestBlockEntity chest
                    && chest.getItem(5).is(Items.DIAMOND) && chest.getItem(5).getCount() == 7, "chest content was not restored");
            check(DomainStore.get(level).domains().isEmpty(), "store is not empty");
            check(event.getServer().getAdvancements().getAdvancement(CursedArts.id("rct")) != null, "rct advancement missing");
            check(event.getServer().getAdvancements().getAdvancement(CursedArts.id("awaken")) != null, "awaken advancement missing");
            check(Techniques.get("blood_manipulation") != null, "blood manipulation missing");
            check(Techniques.get("disaster_flames").domain() != null, "disaster flames missing");
            var zombies = level.getEntitiesOfClass(Zombie.class, new AABB(base).inflate(6));
            check(!zombies.isEmpty(), "zombie is gone");
            if (!zombies.isEmpty()) {
                CEData.of(zombies.get(0)).setTechnique("disaster_flames");
                DomainEntity.spawn(level, zombies.get(0), Techniques.get("disaster_flames").domain(), 100, false);
                var found = level.getEntitiesOfClass(DomainEntity.class, new AABB(base).inflate(5), d -> !d.isRemoved());
                check(!found.isEmpty(), "volcano domain did not spawn");
                if (!found.isEmpty()) domain = found.get(0);
            }
        } else if (tick == 145) {
            check(level.getBlockState(base.offset(5, -1, 0)).is(ModContent.DOMAIN_BARRIER.get()), "volcano appeared without a pause");
        } else if (tick == 200) {
            check(level.getBlockState(base.offset(5, 0, 2)).is(ModContent.DOMAIN_LAVA.get())
                    && level.getBlockState(base.offset(5, 0, 2)).getCollisionShape(level, base.offset(5, 0, 2)).isEmpty(),
                    "lava pillar is solid or missing");
            check(level.getBlockState(base.offset(5, -1, 0)).getBlock() instanceof dev.cursedarts.core.DomainBarrierBlock
                    && !level.getBlockState(base.offset(5, -1, 0)).is(ModContent.DOMAIN_BARRIER.get()), "no volcano floor");
            check(level.getBlockState(base.offset(0, 12, 0)).is(ModContent.DOMAIN_ROCK.get())
                    || level.getBlockState(base.offset(0, 12, 0)).is(ModContent.DOMAIN_STONE.get())
                    || level.getBlockState(base.offset(0, 12, 0)).is(ModContent.DOMAIN_MAGMA.get()), "no volcano ceiling");
            check(level.getBlockState(base.offset(13, -1, 0)).is(ModContent.DOMAIN_BARRIER.get()), "floor edge is not the shell");
            check(level.getBlockState(base.offset(5, -2, 0)).is(ModContent.DOMAIN_BARRIER.get()), "no shell under volcano floor");
            if (domain != null) domain.collapse();
        } else if (tick == 210) {
            check(level.getBlockState(base.offset(0, 12, 0)).isAir(), "volcano ceiling stayed");
            check(level.getBlockState(base.offset(3, 0, 0)).is(Blocks.OAK_LOG), "log lost after volcano");
            check(DomainStore.get(level).domains().isEmpty(), "store is not empty after volcano");
            level.setBlockAndUpdate(base.offset(0, 4, 6), Blocks.STONE.defaultBlockState());
            check(dev.cursedarts.core.EmberFireBlock.ignite(level, base.offset(0, 5, 6))
                    && level.getBlockState(base.offset(0, 5, 6)).is(ModContent.EMBER_FIRE.get()), "weak fire was not placed");
            var zombies = level.getEntitiesOfClass(Zombie.class, new AABB(base).inflate(6));
            if (!zombies.isEmpty()) { // жерло отрабатывает залп с каплями
                dev.cursedarts.entity.VolcanoEntity.spawn(level, zombies.get(0),
                        net.minecraft.world.phys.Vec3.atBottomCenterOf(base.offset(2, 0, 2)), net.minecraft.core.Direction.UP);
            }
        } else if (tick == 320) {
            check(!level.getBlockState(base.offset(0, 5, 6)).is(ModContent.EMBER_FIRE.get()), "weak fire did not burn out");
            check(level.getEntitiesOfClass(dev.cursedarts.entity.VolcanoEntity.class, new AABB(base).inflate(16)).isEmpty(),
                    "volcano did not vanish after its jet");
            var zombies = level.getEntitiesOfClass(Zombie.class, new AABB(base).inflate(6));
            if (!zombies.isEmpty()) {
                Zombie zombie = zombies.get(0);
                zombie.setYRot(0);
                CEData.of(zombie).setTechnique("disaster_tides");
                DomainEntity.spawn(level, zombie, Techniques.get("disaster_tides").domain(), 100, false);
                var found = level.getEntitiesOfClass(DomainEntity.class, new AABB(base).inflate(5), d -> !d.isRemoved());
                check(!found.isEmpty(), "sea domain did not spawn");
                if (!found.isEmpty()) domain = found.get(0);
                dev.cursedarts.entity.WaveEntity.spawn(level, zombie, 90);
                dev.cursedarts.entity.ShikigamiEntity.spawn(level, zombie, zombie.getEyePosition(),
                        new net.minecraft.world.phys.Vec3(0.3, 0.3, 0.3), null, false);
            }
        } else if (tick == 420) {
            check(level.getBlockState(base.offset(5, -1, 5)).is(Blocks.WATER), "no sea");
            check(level.getBlockState(base.offset(5, -3, 5)).is(Blocks.WATER), "sea is only one layer deep");
            check(level.getBlockState(base.offset(4, 1, 4)).is(Blocks.LIGHT), "no light inside the sea domain");
            var sky = level.getBlockState(base.offset(0, 20, 0));
            check(sky.is(ModContent.SEA_SKY.get()) || sky.is(ModContent.SEA_CLOUD.get()), "no sky");
            check(level.getBlockState(base.offset(-4, -1, -4)).is(ModContent.SEA_SAND.get()), "no beach");
            check(level.getBlockState(base.offset(20, -3, 0)).is(ModContent.SEA_DEEP.get()), "sea has no wall");
            check(level.getBlockState(base.offset(21, -1, 0)).is(ModContent.DOMAIN_BARRIER.get())
                    && level.getBlockState(base.offset(21, -3, 0)).is(ModContent.DOMAIN_BARRIER.get()), "sea shell is not black outside");
            check(!level.getBlockState(base.offset(23, -1, 0)).is(Blocks.WATER), "sea leaked");
            if (domain != null) domain.collapse();
        } else if (tick == 440) {
            for (BlockPos pos : BlockPos.betweenClosed(base.offset(-23, -3, -23), base.offset(23, 9, 23))) {
                if (level.getBlockState(pos).is(Blocks.WATER) || level.getBlockState(pos).is(Blocks.LIGHT)) {
                    check(false, "water or light left after collapse");
                    break;
                }
            }
            check(level.getBlockState(base.offset(3, 0, 0)).is(Blocks.OAK_LOG), "log lost after sea");
            check(DomainStore.get(level).domains().isEmpty(), "store is not empty after sea");
        } else if (tick == 450) { // море в столкновении территорий
            var zombies = level.getEntitiesOfClass(Zombie.class, new AABB(base).inflate(8));
            if (!zombies.isEmpty()) {
                DomainEntity.spawn(level, zombies.get(0), Techniques.get("disaster_tides").domain(), 100, false);
                var found = level.getEntitiesOfClass(DomainEntity.class, new AABB(base).inflate(5), d -> !d.isRemoved());
                check(!found.isEmpty(), "second sea domain did not spawn");
                if (!found.isEmpty()) domain = found.get(0);
            }
        } else if (tick == 494) { // соперник вступает, пока море только начинает раскрываться
            Zombie rival = EntityType.ZOMBIE.spawn(level, base.offset(0, 0, -3), MobSpawnType.COMMAND);
            check(rival != null && domain != null, "no rival for clash");
            if (rival != null && domain != null) {
                rival.setNoAi(true);
                rival.setInvulnerable(true);
                CEData.of(rival).setTechnique("shrine");
                domain.startClash(rival, false);
            }
        } else if (tick == 560) {
            for (BlockPos pos : BlockPos.betweenClosed(base.offset(-23, -3, -23), base.offset(23, -2, 23))) {
                if (level.getBlockState(pos).is(Blocks.WATER)) {
                    check(false, "deep water left during clash");
                    break;
                }
            }
        } else if (tick == 720) {
            level.getEntitiesOfClass(ItemEntity.class, new AABB(base).inflate(32)).forEach(ItemEntity::discard);
            for (DomainEntity d : level.getEntitiesOfClass(DomainEntity.class, new AABB(base).inflate(64))) d.collapse();
        } else if (tick == 740) {
            for (BlockPos pos : BlockPos.betweenClosed(base.offset(-23, -3, -23), base.offset(23, 22, 23))) {
                var state = level.getBlockState(pos);
                if (state.is(Blocks.WATER) || state.is(Blocks.LIGHT) || state.getBlock() instanceof dev.cursedarts.core.DomainBarrierBlock) {
                    check(false, "blocks left after clash: " + pos);
                    break;
                }
            }
            check(DomainStore.get(level).domains().isEmpty(), "store is not empty after clash");
            var drops = level.getEntitiesOfClass(ItemEntity.class, new AABB(base).inflate(32));
            check(drops.isEmpty(), "terrain was duplicated as items: " + drops.stream().map(d -> d.getItem().toString()).limit(5).toList());
        }
    }
}

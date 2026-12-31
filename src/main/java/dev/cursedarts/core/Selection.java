package dev.cursedarts.core;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/** Выделенные цели (Select): у Boogie Woogie две, у светлячков Disaster Flames пять. */
public final class Selection {
    public static final double RANGE = 32;
    private static final int SLOTS = 5;

    private static String key(int i) { return "sel" + (i + 1); }

    public static int limit(String technique) {
        return "boogie_woogie".equals(technique) ? 2 : "disaster_flames".equals(technique) || "disaster_tides".equals(technique) ? SLOTS : 0;
    }

    /** Живые выделенные цели в пределах радиуса; остальные забываются. */
    public static List<LivingEntity> get(ServerPlayer player, Predicate<LivingEntity> valid) {
        CEData data = CEData.of(player);
        int limit = limit(data.technique());
        List<LivingEntity> list = new ArrayList<>();
        for (int i = 0; i < SLOTS; i++) {
            int id = data.getInt(key(i)) - 1;
            if (id < 0) continue;
            if (i < limit && player.level().getEntity(id) instanceof LivingEntity e && e.isAlive()
                    && valid.test(e) && e.distanceTo(player) <= RANGE) {
                list.add(e);
            } else {
                data.setInt(key(i), 0);
            }
        }
        return list;
    }

    private static void store(ServerPlayer player, List<LivingEntity> list) {
        for (int i = 0; i < SLOTS; i++) CEData.of(player).setInt(key(i), i < list.size() ? list.get(i).getId() + 1 : 0);
    }

    /** Нажатие по цели добавляет или снимает её, мимо всех снимает всё. */
    public static void toggle(ServerPlayer player, LivingEntity target, Predicate<LivingEntity> valid) {
        List<LivingEntity> list = get(player, valid);
        if (target == null) {
            store(player, List.of());
            Tips.show(player, "select_cleared");
            return;
        }
        if (!list.remove(target)) {
            if (list.size() >= limit(CEData.of(player).technique())) list.remove(0);
            list.add(target);
            Effects.sound(player, SoundEvents.AMETHYST_BLOCK_CHIME, 1.0F, 1.4F);
        }
        store(player, list);
        Tips.show(player, "selected", list.size());
    }

    /** Цель, ближайшая к перекрестию, в узком конусе и в прямой видимости. */
    public static LivingEntity aim(ServerPlayer player, Predicate<LivingEntity> valid) {
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle();
        LivingEntity best = null;
        double bestScore = 0.97;
        for (LivingEntity e : player.level().getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(RANGE),
                e -> e != player && e.isAlive() && !e.isSpectator() && valid.test(e))) {
            Vec3 to = e.getBoundingBox().getCenter().subtract(eye);
            double dist = to.length();
            if (dist > RANGE) continue;
            double score = to.scale(1 / dist).dot(look);
            if (score > bestScore && player.hasLineOfSight(e)) {
                best = e;
                bestScore = score;
            }
        }
        return best;
    }

    public static void prune(ServerPlayer player) { get(player, e -> true); }

    public static void clear(ServerPlayer player) { store(player, List.of()); }

    /** Номера сущностей для клиента владельца: по ним он рисует обводку. */
    public static int[] ids(ServerPlayer player) {
        List<Integer> ids = new ArrayList<>();
        for (int i = 0; i < SLOTS; i++) {
            int id = CEData.of(player).getInt(key(i)) - 1;
            if (id >= 0) ids.add(id);
        }
        return ids.stream().mapToInt(Integer::intValue).toArray();
    }
}

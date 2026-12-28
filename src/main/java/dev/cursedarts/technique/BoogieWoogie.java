package dev.cursedarts.technique;

import dev.cursedarts.core.*;
import dev.cursedarts.entity.InfusedBlockEntity;
import dev.cursedarts.net.Net;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** Boogie Woogie: хлопок меняет местами носителей проклятой энергии. */
public class BoogieWoogie implements Technique {
    private static final double RANGE = 32;
    private static final float ARM_COST = 15;
    public static final String[] SLOTS = {"sel1", "sel2"};

    @Override
    public String id() { return "boogie_woogie"; }

    @Override
    public java.util.List<String> abilities() { return java.util.List.of("swap", "select"); }

    public static boolean hasCursedEnergy(Entity e) {
        if (e instanceof InfusedBlockEntity block) return block.infused();
        if (e instanceof EnderDragon || !(e instanceof LivingEntity living) || !living.isAlive()) return false;
        return e instanceof Player || e instanceof Enemy || !CEData.of(living).technique().isEmpty();
    }

    /** Цель, ближайшая к перекрестию, в пределах узкого конуса и прямой видимости. */
    private static Entity aim(ServerPlayer player, int exclude) {
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle();
        Entity best = null;
        double bestScore = 0.97;
        for (Entity e : player.level().getEntities(player, player.getBoundingBox().inflate(RANGE), BoogieWoogie::hasCursedEnergy)) {
            if (e.getId() == exclude || e.isSpectator()) continue;
            Vec3 to = e.getBoundingBox().getCenter().subtract(eye);
            double dist = to.length();
            if (dist > RANGE) continue;
            double score = to.scale(1 / dist).dot(look);
            boolean visible = e instanceof LivingEntity l ? player.hasLineOfSight(l) : true;
            if (score > bestScore && visible) {
                best = e;
                bestScore = score;
            }
        }
        return best;
    }

    @Override
    public void use(ServerPlayer player, int ability, boolean sneaking) {
        CEData data = CEData.of(player);
        ServerLevel level = player.serverLevel();
        long now = level.getGameTime();
        if (ability == 1) {
            select(player);
            return;
        }
        if (now < data.getLong("cooldown")) return;
        if (data.holdingBlock()) { message(player, "hands_busy"); return; }
        if (data.charge(BodyPart.RIGHT_ARM) < ARM_COST || data.charge(BodyPart.LEFT_ARM) < ARM_COST) {
            message(player, "need_both_arms");
            return;
        }

        clap(player);
        data.setLong("cooldown", now + 20);

        List<LivingEntity> picked = selected(player);
        Entity a = player;
        Entity b;
        if (picked.size() == 2) { // две цели меняются друг с другом
            a = picked.get(0);
            b = picked.get(1);
        } else if (picked.size() == 1) { // с целью меняется брошенный блок, а без него сам игрок
            InfusedBlockEntity block = ownBlock(player);
            b = picked.get(0);
            if (block != null) a = block;
        } else {
            b = aim(player, -1);
        }
        if (b == null) return; // ложный хлопок: заряд остаётся
        if (swap(a, b, data.color())) {
            data.setCharge(BodyPart.RIGHT_ARM, data.charge(BodyPart.RIGHT_ARM) - ARM_COST);
            data.setCharge(BodyPart.LEFT_ARM, data.charge(BodyPart.LEFT_ARM) - ARM_COST);
        } else {
            message(player, "no_room");
        }
    }

    /** Напитанный блок этого игрока: сначала тот, на который смотрят, иначе любой в полёте. */
    private static InfusedBlockEntity ownBlock(ServerPlayer player) {
        if (aim(player, -1) instanceof InfusedBlockEntity aimed) return aimed;
        for (InfusedBlockEntity block : player.level().getEntitiesOfClass(InfusedBlockEntity.class,
                player.getBoundingBox().inflate(RANGE), x -> x.infused() && x.getOwner() == player)) {
            return block;
        }
        return null;
    }

    /** Выделенные цели, которые всё ещё в пределах техники. */
    private static List<LivingEntity> selected(ServerPlayer player) {
        CEData data = CEData.of(player);
        List<LivingEntity> list = new ArrayList<>();
        for (String key : SLOTS) {
            int id = data.getInt(key) - 1;
            if (id < 0) continue;
            if (player.level().getEntity(id) instanceof LivingEntity e && hasCursedEnergy(e) && e.distanceTo(player) <= RANGE) {
                list.add(e);
            } else {
                data.setInt(key, 0);
            }
        }
        return list;
    }

    private static void store(ServerPlayer player, List<LivingEntity> list) {
        for (int i = 0; i < SLOTS.length; i++) {
            CEData.of(player).setInt(SLOTS[i], i < list.size() ? list.get(i).getId() + 1 : 0);
        }
    }

    private static void select(ServerPlayer player) {
        List<LivingEntity> list = selected(player);
        if (!(aim(player, -1) instanceof LivingEntity target)) { // смотрим мимо: снять выделение
            list.forEach(e -> e.removeEffect(MobEffects.GLOWING));
            store(player, List.of());
            message(player, "select_cleared");
            return;
        }
        if (list.remove(target)) {
            target.removeEffect(MobEffects.GLOWING);
        } else {
            if (list.size() == SLOTS.length) list.remove(0).removeEffect(MobEffects.GLOWING);
            list.add(target);
            Effects.sound(player, SoundEvents.AMETHYST_BLOCK_CHIME, 1.0F, 1.4F);
        }
        store(player, list);
        player.displayClientMessage(Component.translatable("message.cursedarts.selected", list.size()), true);
        glow(player);
    }

    /** Держит обводку на выделенных, пока они в радиусе. Вызывается из тика игрока. */
    public static void glow(ServerPlayer player) {
        if (!"boogie_woogie".equals(CEData.of(player).technique())) {
            for (String key : SLOTS) CEData.of(player).setInt(key, 0);
            return;
        }
        for (LivingEntity e : selected(player)) e.addEffect(new MobEffectInstance(MobEffects.GLOWING, 15, 0, false, false, false));
    }

    @Override
    public void useByMob(Mob mob, LivingEntity target) {
        ServerLevel level = (ServerLevel) mob.level();
        float roll = mob.getRandom().nextFloat();
        if (roll < 0.4F && BlockThrow.mobThrow(mob, target)) return;
        clap(mob);
        if (roll < 0.7F) {
            // подтащить цель к другому монстру
            for (Mob ally : level.getEntitiesOfClass(Mob.class, mob.getBoundingBox().inflate(16),
                    m -> m != mob && m != target && m.isAlive() && m instanceof Enemy)) {
                if (ally.distanceTo(target) > 4 && swap(target, ally, Effects.colorOf(mob))) return;
            }
        }
        swap(mob, target, Effects.colorOf(mob));
    }

    private static void clap(LivingEntity who) {
        Net.animate(who, "clap");
        Effects.sound(who, SoundEvents.FIREWORK_ROCKET_BLAST, 2.0F, 1.1F + who.getRandom().nextFloat() * 0.1F);
        ServerLevel level = (ServerLevel) who.level();
        Vec3 hands = who.getEyePosition().add(who.getLookAngle().scale(0.9)).add(0, -0.35, 0);
        Effects.airRing(level, hands, who.getLookAngle(), 1.1F);
        Effects.burst(level, Effects.spark(Effects.colorOf(who)), hands, 14, 0.08, 0.18);
        Effects.burst(level, Effects.flame(Effects.colorOf(who)), hands, 8, 0.12, 0.04);
    }

    /** Ищет чуть выше точки свободное место под хитбокс сущности. */
    private static Vec3 freeSpot(Entity e, Vec3 at) {
        for (double dy = 0; dy <= 2.0; dy += 0.25) {
            Vec3 p = at.add(0, dy, 0);
            if (e.level().noCollision(e, e.getDimensions(e.getPose()).makeBoundingBox(p))) return p;
        }
        return null;
    }

    public static boolean swap(Entity a, Entity b, int color) {
        if (a == b || a.level() != b.level()) return false;
        Vec3 toA = freeSpot(a, b.position());
        Vec3 toB = freeSpot(b, a.position());
        if (toA == null || toB == null) return false;
        ServerLevel level = (ServerLevel) a.level();
        Vec3 velA = a.getDeltaMovement();
        Vec3 velB = b.getDeltaMovement();
        // игрок забирает позицию блока, но не его скорость; блок сохраняет свою скорость
        boolean projectile = a instanceof InfusedBlockEntity || b instanceof InfusedBlockEntity;
        puff(level, a, color);
        puff(level, b, color);
        move(a, toA, projectile ? velA : velB);
        move(b, toB, projectile ? velB : velA);
        puff(level, a, color);
        puff(level, b, color);
        level.playSound(null, toA.x, toA.y, toA.z, SoundEvents.ENDERMAN_TELEPORT, a.getSoundSource(), 0.7F, 1.7F);
        level.playSound(null, toB.x, toB.y, toB.z, SoundEvents.ENDERMAN_TELEPORT, b.getSoundSource(), 0.7F, 1.7F);
        return true;
    }

    private static void move(Entity e, Vec3 to, Vec3 velocity) {
        if (e.isPassenger()) e.stopRiding();
        e.teleportTo(to.x, to.y, to.z);
        e.setDeltaMovement(velocity);
        e.hurtMarked = true;
        e.fallDistance = 0;
    }

    private static void puff(ServerLevel level, Entity e, int color) {
        Vec3 c = e.getBoundingBox().getCenter();
        Effects.burst(level, Effects.flame(color), c, 30, e.getBbWidth() * 0.5, 0.05);
        Effects.burst(level, Effects.spark(color), c, 10, 0.2, 0.4);
    }

    private static void message(ServerPlayer p, String key) {
        p.displayClientMessage(Component.translatable("message.cursedarts." + key), true);
    }
}

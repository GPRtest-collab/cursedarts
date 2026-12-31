package dev.cursedarts.technique;

import dev.cursedarts.core.*;
import dev.cursedarts.entity.EmberEntity;
import dev.cursedarts.entity.MeteorEntity;
import dev.cursedarts.entity.VolcanoEntity;
import dev.cursedarts.net.Net;
import dev.cursedarts.technique.domain.Domain;
import dev.cursedarts.technique.domain.IronMountainDomain;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;
import java.util.List;

/** Disaster Flames: жуки-угли, жерла, метеор и жар в кулаках. */
public class DisasterFlames implements Technique {
    public static final int VOLCANO_HOLD = 5;
    private static final Domain DOMAIN = new IronMountainDomain();

    @Override
    public String id() { return "disaster_flames"; }

    @Override
    public List<String> abilities() { return List.of("select", "ember_insects", "volcano", "meteor", "heat_touch"); }

    @Override
    public Domain domain() { return DOMAIN; }

    private static void say(ServerPlayer p, String key) {
        dev.cursedarts.core.Tips.show(p, key);
    }

    @Override
    public void use(ServerPlayer player, int ability, boolean sneaking) {
        CEData data = CEData.of(player);
        ServerLevel level = player.serverLevel();
        long now = level.getGameTime();
        if (ability == 0) { // пометить цели для жуков
            Selection.toggle(player, Selection.aim(player, e -> true), e -> true);
            return;
        }
        int move = ability - 1; // 0 жуки, 1 жерло, 2 метеор, 3 жар
        if (move == 3) { Touch.toggle(player); return; }
        if (now < data.getLong("cd_" + move)) return;
        if (Limbs.armless(player)) { say(player, "need_arm"); return; }

        switch (move) {
            case 0 -> {
                BodyPart part = data.charge(BodyPart.RIGHT_ARM) >= data.charge(BodyPart.LEFT_ARM) ? BodyPart.RIGHT_ARM : BodyPart.LEFT_ARM;
                if (data.ce() < 12) { say(player, "no_ce"); return; }
                if (data.charge(part) < 10) { say(player, "need_arm"); return; }
                data.spend(12);
                data.setCharge(part, data.charge(part) - 10);
                insects(level, player, player.getLookAngle(), Selection.get(player, e -> true));
                Net.animate(player, "throw");
                data.setLong("cd_0", now + 30);
            }
            case 1 -> {
                if (data.ce() < 35) { say(player, "no_ce"); return; }
                data.setInt("hold", VOLCANO_HOLD);
                Net.syncVisual(player);
            }
            case 2 -> {
                if (data.charge(BodyPart.RIGHT_ARM) < 50 || data.charge(BodyPart.LEFT_ARM) < 50 || data.ce() < 120) {
                    say(player, "need_meteor");
                    return;
                }
                data.setInt("hold", MeteorEntity.HOLD);
                data.setLong("holdStart", now);
                MeteorEntity.spawn(level, player);
                Effects.sound(player, SoundEvents.FIRECHARGE_USE, 2.0F, 0.5F);
                Net.syncVisual(player);
            }
            default -> {}
        }
    }

    @Override
    public void release(ServerPlayer player, int hold) {
        CEData data = CEData.of(player);
        ServerLevel level = player.serverLevel();
        long now = level.getGameTime();
        if (hold == VOLCANO_HOLD) {
            if (!(player.pick(24, 1, false) instanceof BlockHitResult hit) || hit.getType() == HitResult.Type.MISS) {
                say(player, "volcano_no_place");
                return;
            }
            var face = hit.getDirection();
            var ground = hit.getBlockPos();
            var front = level.getBlockState(ground.relative(face));
            // трава, цветы и прочее без коллизии не опора и не должны торчать из жерла
            if (level.getBlockState(ground).getCollisionShape(level, ground).isEmpty()
                    || !front.isAir() && front.getCollisionShape(level, ground.relative(face)).isEmpty()) {
                say(player, "volcano_no_place");
                return;
            }
            Vec3 at = hit.getLocation().add(Vec3.atLowerCornerOf(face.getNormal()).scale(0.02));
            if (VolcanoEntity.occupied(level, at)) { say(player, "volcano_occupied"); return; }
            if (data.ce() < 35) { say(player, "no_ce"); return; }
            data.spend(35);
            List<VolcanoEntity> mine = level.getEntitiesOfClass(VolcanoEntity.class, player.getBoundingBox().inflate(64),
                    v -> v.ownedBy(player));
            mine.sort(Comparator.comparingInt((VolcanoEntity v) -> v.tickCount).reversed());
            for (int i = 0; i <= mine.size() - 3; i++) mine.get(i).crumble(); // не больше трёх
            VolcanoEntity.spawn(level, player, at, face);
            Net.animate(player, "punch_right");
            data.setLong("cd_1", now + 60);
        } else if (hold == MeteorEntity.HOLD) {
            List<MeteorEntity> waiting = level.getEntitiesOfClass(MeteorEntity.class, player.getBoundingBox().inflate(32),
                    m -> m.waitingFor(player));
            if (waiting.isEmpty()) return;
            if (now - data.getLong("holdStart") < MeteorEntity.CAST_TICKS
                    || data.charge(BodyPart.RIGHT_ARM) < 50 || data.charge(BodyPart.LEFT_ARM) < 50 || data.ce() < 120) {
                waiting.forEach(m -> m.discard());
                say(player, "meteor_cancelled");
                return;
            }
            data.setCharge(BodyPart.RIGHT_ARM, data.charge(BodyPart.RIGHT_ARM) - 50);
            data.setCharge(BodyPart.LEFT_ARM, data.charge(BodyPart.LEFT_ARM) - 50);
            data.spend(120);
            HitResult aim = player.pick(48, 1, false);
            waiting.forEach(m -> m.launch(aim.getLocation()));
            Net.animate(player, "throw");
            data.setLong("cd_2", now + 900);
        }
    }

    /** Если цели помечены, пятеро жуков делятся между ними по очереди и не трогают остальных. */
    private static void insects(ServerLevel level, LivingEntity user, Vec3 look, List<LivingEntity> marked) {
        Vec3 from = user.getEyePosition().add(look.normalize().scale(0.7)).add(0, -0.3, 0);
        for (int i = 0; i < 5; i++) {
            var r = user.getRandom();
            Vec3 v = look.normalize().scale(0.75).add((r.nextFloat() - 0.5) * 0.3, (r.nextFloat() - 0.5) * 0.2, (r.nextFloat() - 0.5) * 0.3);
            if (marked.isEmpty()) EmberEntity.spawn(level, user, from, v, true);
            else EmberEntity.send(level, user, from, v, marked, i % marked.size());
        }
        Effects.sound(user, SoundEvents.BEE_LOOP_AGGRESSIVE, 1.0F, 1.6F);
    }

    @Override
    public void useByMob(Mob mob, LivingEntity target) {
        ServerLevel level = (ServerLevel) mob.level();
        if (mob.getRandom().nextFloat() < 0.65F) {
            insects(level, mob, target.getBoundingBox().getCenter().subtract(mob.getEyePosition()), List.of());
        } else if (!VolcanoEntity.occupied(level, target.position())) { // прямо под ногами: струя бьёт вверх
            VolcanoEntity.spawn(level, mob, target.position().add(0, 0.02, 0), net.minecraft.core.Direction.UP);
        }
        Net.animate(mob, "slash_right");
    }
}

package dev.cursedarts.technique;

import dev.cursedarts.core.*;
import dev.cursedarts.entity.DomainEntity;
import dev.cursedarts.entity.DoorsEntity;
import dev.cursedarts.entity.PachinkoBallEntity;
import dev.cursedarts.net.Net;
import dev.cursedarts.technique.domain.Domain;
import dev.cursedarts.technique.domain.GambleDomain;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** Idle Death Gamble: шарики патинко, двери-ставни, рывок удачи и территория с джекпотом. */
public class IdleDeathGamble implements Technique {
    private static final Domain DOMAIN = new GambleDomain();

    @Override
    public String id() { return "idle_death_gamble"; }

    @Override
    public List<String> abilities() { return List.of("balls", "doors", "rush"); }

    @Override
    public Domain domain() { return DOMAIN; }

    /** Своя территория, внутри которой стоит пользователь: там всё золотое и крутит барабаны. */
    private static DomainEntity ownDomain(LivingEntity e) {
        for (DomainEntity d : e.level().getEntitiesOfClass(DomainEntity.class, e.getBoundingBox().inflate(20),
                d -> d.isOwner(e) && d.theme() == 1)) {
            return d;
        }
        return null;
    }

    private static void say(ServerPlayer p, String key) {
        p.displayClientMessage(Component.translatable("message.cursedarts." + key), true);
    }

    @Override
    public void use(ServerPlayer player, int ability, boolean sneaking) {
        CEData data = CEData.of(player);
        ServerLevel level = player.serverLevel();
        long now = level.getGameTime();
        String key = "cd_" + ability;
        if (now < data.getLong(key)) return;

        switch (ability) {
            case 0 -> {
                BodyPart part = data.charge(BodyPart.RIGHT_ARM) >= data.charge(BodyPart.LEFT_ARM) ? BodyPart.RIGHT_ARM : BodyPart.LEFT_ARM;
                float charge = sneaking ? 25 : 8, ce = sneaking ? 20 : 6;
                if (data.ce() < ce) { say(player, "no_ce"); return; }
                if (data.charge(part) < charge) { say(player, "need_arm"); return; }
                data.setCharge(part, data.charge(part) - charge);
                data.spend(ce);
                balls(level, player, player.getLookAngle(), sneaking ? 6 : 1);
                Net.animate(player, part == BodyPart.RIGHT_ARM ? "punch_right" : "punch_left");
                data.setLong(key, now + (sneaking ? 40 : 8));
            }
            case 1 -> {
                if (data.charge(BodyPart.RIGHT_ARM) < 20 || data.charge(BodyPart.LEFT_ARM) < 20) { say(player, "need_both_arms"); return; }
                if (data.ce() < 25) { say(player, "no_ce"); return; }
                data.setInt("hold", 3);
                DoorsEntity.spawn(level, player, ownDomain(player) != null);
                Net.syncVisual(player);
            }
            case 2 -> {
                if (data.charge(BodyPart.LEGS) < 30) { say(player, "need_legs"); return; }
                if (data.ce() < 15) { say(player, "no_ce"); return; }
                data.setCharge(BodyPart.LEGS, data.charge(BodyPart.LEGS) - 30);
                data.spend(15);
                rush(level, player);
                data.setLong(key, now + 60);
            }
            default -> {}
        }
    }

    @Override
    public void release(ServerPlayer player, int hold) {
        if (hold != 3) return;
        CEData data = CEData.of(player);
        for (DoorsEntity doors : player.level().getEntitiesOfClass(DoorsEntity.class, player.getBoundingBox().inflate(20),
                d -> d.isOwner(player) && !d.slamming())) {
            if (data.charge(BodyPart.RIGHT_ARM) < 20 || data.charge(BodyPart.LEFT_ARM) < 20 || data.ce() < 25) {
                doors.discard();
                continue;
            }
            data.setCharge(BodyPart.RIGHT_ARM, data.charge(BodyPart.RIGHT_ARM) - 20);
            data.setCharge(BodyPart.LEFT_ARM, data.charge(BodyPart.LEFT_ARM) - 20);
            data.spend(25);
            doors.slam(doors.gold() ? 16 : 10);
            Net.animate(player, "doors_clap");
            Effects.sound(player, SoundEvents.FIREWORK_ROCKET_BLAST, 1.5F, 1.2F);
            data.setLong("cd_1", player.level().getGameTime() + 50);
            gamble(player);
        }
    }

    private static void gamble(LivingEntity user) {
        DomainEntity d = ownDomain(user);
        if (d != null) d.spin();
    }

    private static void balls(ServerLevel level, LivingEntity user, Vec3 look, int count) {
        boolean gold = ownDomain(user) != null;
        for (int i = 0; i < count; i++) PachinkoBallEntity.shoot(level, user, look, count == 1 ? 0 : 7, gold);
        Effects.sound(user, SoundEvents.DISPENSER_LAUNCH, 1.0F, 1.6F);
        Effects.sound(user, SoundEvents.CHAIN_BREAK, 1.0F, 1.8F);
        gamble(user);
    }

    private static void rush(ServerLevel level, LivingEntity user) {
        Vec3 look = user.getLookAngle();
        Vec3 flat = new Vec3(look.x, 0, look.z).normalize();
        user.setDeltaMovement(flat.x * 1.5, 0.25, flat.z * 1.5);
        user.hurtMarked = true;
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, user.getBoundingBox().expandTowards(flat.scale(4)).inflate(0.8),
                e -> e != user && e.isAlive() && !e.isAlliedTo(user))) {
            target.invulnerableTime = 0;
            target.hurt(user.damageSources().indirectMagic(user, user), 8);
            target.knockback(1.3, -flat.x, -flat.z);
        }
        Effects.burst(level, Effects.flame(CEData.of(user).color()), user.position().add(0, 1, 0), 30, 0.4, 0.2);
        Effects.airRing(level, user.position().add(0, 1, 0), flat, 2.0F);
        Effects.sound(user, SoundEvents.PLAYER_ATTACK_KNOCKBACK, 1.5F, 0.7F);
        Net.animate(user, "dash");
    }

    @Override
    public void useByMob(Mob mob, LivingEntity target) {
        ServerLevel level = (ServerLevel) mob.level();
        Vec3 to = target.getBoundingBox().getCenter().subtract(mob.getEyePosition());
        balls(level, mob, to, mob.distanceTo(target) < 6 ? 4 : 1);
        Net.animate(mob, "punch_right");
    }
}

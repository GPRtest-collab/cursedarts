package dev.cursedarts.technique.domain;

import dev.cursedarts.core.Effects;
import dev.cursedarts.entity.DomainEntity;
import dev.cursedarts.entity.SlashEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import java.util.List;

public class ShrineDomain extends Domain {
    @Override public float radius() { return 12; }
    @Override public int duration() { return 200; }
    @Override public float cost() { return 150; }
    @Override public int color() { return 0x3A0508; }
    @Override public String id() { return "shrine"; }

    @Override
    public void sureHit(ServerLevel level, DomainEntity domain, LivingEntity owner, List<LivingEntity> targets) {
        for (int i = 0; i < 10; i++) {
            Vec3 offset = new Vec3(level.random.nextGaussian(), Math.abs(level.random.nextGaussian()) * 0.5, level.random.nextGaussian())
                    .normalize().scale(level.random.nextFloat() * radius() * 0.85);
            Vec3 normal = new Vec3(level.random.nextGaussian(), 0.2, level.random.nextGaussian()).normalize();
            SlashEntity.visual(level, domain.position().add(offset).add(0, 1, 0), normal,
                    2 + level.random.nextFloat() * 3, level.random.nextInt(180), 5);
        }
        for (LivingEntity target : targets) {
            Vec3 c = target.getBoundingBox().getCenter();
            SlashEntity.visual(level, c, c.subtract(owner.getEyePosition()).normalize(), 1.5F, level.random.nextInt(180), 6);
            target.hurt(owner.damageSources().indirectMagic(domain, owner), 4);
            Effects.sound(target, SoundEvents.PLAYER_ATTACK_SWEEP, 0.7F, 1.5F);
        }
    }
}

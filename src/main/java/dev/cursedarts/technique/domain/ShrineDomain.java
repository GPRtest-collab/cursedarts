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
    @Override public float radius() { return 13; }
    @Override public boolean canBeOpen() { return true; }
    @Override public int duration() { return 200; }
    @Override public float cost() { return 150; }
    @Override public int color() { return 0x3A0508; }
    @Override public String id() { return "shrine"; }

    @Override
    public void sureHit(ServerLevel level, DomainEntity domain, LivingEntity owner, List<LivingEntity> targets) {
        if (dev.cursedarts.core.Impact.enabled(level)) { // разрезы кромсают местность
            for (int i = 0; i < 12; i++) {
                net.minecraft.core.BlockPos pos = domain.blockPosition().offset(
                        (int) (level.random.nextGaussian() * domain.radius() * 0.4), level.random.nextInt(4) - 1,
                        (int) (level.random.nextGaussian() * domain.radius() * 0.4));
                dev.cursedarts.core.Impact.smash(level, owner, pos, 0.05F);
            }
        }
        for (int i = 0; i < 10; i++) {
            Vec3 offset = new Vec3(level.random.nextGaussian(), Math.abs(level.random.nextGaussian()) * 0.5, level.random.nextGaussian())
                    .normalize().scale(level.random.nextFloat() * domain.radius() * 0.85);
            Vec3 normal = new Vec3(level.random.nextGaussian(), 0.2, level.random.nextGaussian()).normalize();
            SlashEntity.visual(level, domain.position().add(offset).add(0, 1, 0), normal,
                    2 + level.random.nextFloat() * 3, level.random.nextInt(180), 5);
        }
        for (LivingEntity target : targets) {
            if (target instanceof net.minecraft.server.level.ServerPlayer p) dev.cursedarts.core.Awakening.domainHit(p);
            if (dev.cursedarts.core.SimpleDomain.block(target)) continue;
            Vec3 c = target.getBoundingBox().getCenter();
            SlashEntity.visual(level, c, c.subtract(owner.getEyePosition()).normalize(), 1.5F, level.random.nextInt(180), 6);
            target.hurt(owner.damageSources().indirectMagic(domain, owner), owner instanceof net.minecraft.world.entity.player.Player ? 4 : 1.5F);
            Effects.sound(target, SoundEvents.PLAYER_ATTACK_SWEEP, 0.7F, 1.5F);
        }
    }
}

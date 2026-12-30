package dev.cursedarts.technique.domain;

import dev.cursedarts.core.Awakening;
import dev.cursedarts.core.Effects;
import dev.cursedarts.core.SimpleDomain;
import dev.cursedarts.entity.DomainEntity;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** Coffin of the Iron Mountain: жерло вулкана, где жар достаёт каждого. */
public class IronMountainDomain extends Domain {
    @Override public float radius() { return 13; }
    @Override public int duration() { return 220; }
    @Override public float cost() { return 150; }
    @Override public int color() { return 0x3A1200; }
    @Override public int theme() { return 2; }
    @Override public String id() { return "disaster_flames"; }

    @Override
    public void sureHit(ServerLevel level, DomainEntity domain, LivingEntity owner, List<LivingEntity> targets) {
        owner.clearFire();
        if (!domain.stillDark()) {
            // извержения по залу
            for (int i = 0; i < 4; i++) {
                Vec3 at = domain.position().add(level.random.nextGaussian() * 4.5, 0.1, level.random.nextGaussian() * 4.5);
                Effects.burst(level, ParticleTypes.LAVA, at, 6, 0.3, 0);
                Effects.burst(level, ParticleTypes.FLAME, at.add(0, 0.6, 0), 12, 0.15, 0.08);
            }
            Effects.burst(level, ParticleTypes.ASH, domain.position().add(0, 4, 0), 80, domain.radius() * 0.4, 0.02);
            level.playSound(null, domain.getX(), domain.getY(), domain.getZ(), SoundEvents.LAVA_POP, domain.getSoundSource(), 3.0F, 0.6F);
        }
        for (LivingEntity target : targets) {
            if (target instanceof ServerPlayer p) Awakening.domainHit(p);
            if (SimpleDomain.block(target)) continue;
            Effects.burst(level, ParticleTypes.FLAME, target.position().add(0, 0.8, 0), 20, 0.3, 0.1);
            target.hurt(owner.damageSources().indirectMagic(domain, owner), owner instanceof Player ? 4 : 1.5F);
            target.setSecondsOnFire(3);
        }
    }
}

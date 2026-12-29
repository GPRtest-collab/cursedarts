package dev.cursedarts.technique.domain;

import dev.cursedarts.core.Effects;
import dev.cursedarts.entity.DomainEntity;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;

import java.util.List;

/** Территория Idle Death Gamble: урона не наносит, зато крутит барабаны на джекпот. */
public class GambleDomain extends Domain {
    @Override public int theme() { return 1; }
    @Override public float radius() { return 13; }
    @Override public int duration() { return 500; }
    @Override public float cost() { return 90; }
    @Override public int cooldown() { return 700; }
    @Override public int color() { return 0xC98A10; }
    @Override public String id() { return "idle_death_gamble"; }

    @Override
    public void sureHit(ServerLevel level, DomainEntity domain, LivingEntity owner, List<LivingEntity> targets) {
        // гарантированное "попадание": правила игры вбиваются в голову и ненадолго сбивают с толку
        for (LivingEntity target : targets) {
            if (dev.cursedarts.core.SimpleDomain.block(target)) continue;
            if (domain.tickCount < DomainEntity.BUILD_TICKS + 40) {
                target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 30, 2, false, false, false));
            }
            Effects.burst(level, ParticleTypes.NOTE, target.getEyePosition().add(0, 0.6, 0), 1, 0.2, 1);
        }
        Effects.burst(level, ParticleTypes.WAX_ON, domain.position().add(0, 4, 0), 30, domain.radius() * 0.4, 0.1);
    }
}

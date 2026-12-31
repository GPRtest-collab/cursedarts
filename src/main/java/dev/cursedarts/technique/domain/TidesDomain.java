package dev.cursedarts.technique.domain;

import dev.cursedarts.core.Awakening;
import dev.cursedarts.core.Effects;
import dev.cursedarts.core.Selection;
import dev.cursedarts.entity.DomainEntity;
import dev.cursedarts.entity.ShikigamiEntity;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** Horizon of the Captivating Skandha: пляж и настоящее море, из которого приходят сикигами. */
public class TidesDomain extends Domain {
    @Override public float radius() { return 21; }
    @Override public int duration() { return 260; }
    @Override public float cost() { return 150; }
    @Override public int color() { return 0x1E90D0; }
    @Override public int theme() { return 3; }
    @Override public int interval() { return 40; }
    @Override public String id() { return "disaster_tides"; }

    @Override
    public void sureHit(ServerLevel level, DomainEntity domain, LivingEntity owner, List<LivingEntity> targets) {
        owner.addEffect(new MobEffectInstance(MobEffects.WATER_BREATHING, 100, 0, false, false));
        owner.clearFire();
        if (targets.isEmpty()) return;
        List<LivingEntity> chosen = new ArrayList<>(targets);
        if (owner instanceof ServerPlayer p) { // помеченные цели важнее остальных
            List<LivingEntity> marked = new ArrayList<>(Selection.get(p, e -> true));
            marked.retainAll(targets);
            if (!marked.isEmpty()) chosen = marked;
        }
        Vec3 sea = domain.seaward();
        Vec3 side = new Vec3(-sea.z, 0, sea.x);
        for (int i = 0; i < 5; i++) {
            LivingEntity target = chosen.get(i % chosen.size());
            if (i < chosen.size() && target instanceof ServerPlayer p) Awakening.domainHit(p);
            Vec3 from = domain.position().add(sea.scale(domain.radius() * 0.5)).add(side.scale((i - 2) * 2.2)).add(0, 0.3, 0);
            Effects.burst(level, ParticleTypes.SPLASH, from, 30, 0.5, 0.2);
            ShikigamiEntity.spawn(level, owner, from, sea.scale(-0.3).add(0, 0.7, 0), target, true);
        }
        level.playSound(null, domain.getX(), domain.getY(), domain.getZ(), SoundEvents.DOLPHIN_SPLASH, domain.getSoundSource(), 3.0F, 0.6F);
    }
}

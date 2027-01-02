package dev.cursedarts.core;

import dev.cursedarts.entity.FlameArrowEntity;
import dev.cursedarts.entity.InfusedBlockEntity;
import dev.cursedarts.entity.SlashEntity;
import dev.cursedarts.entity.DomainEntity;
import dev.cursedarts.entity.DoorsEntity;
import dev.cursedarts.entity.PachinkoBallEntity;
import dev.cursedarts.net.Net;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/** Блок руками и защита тела, полностью покрытого CE. */
public final class Guard {
    private static final float ARM_READY = 15;

    public static boolean ceLocked(LivingEntity e) {
        return e.level().getGameTime() < CEData.of(e).getLong("ceLockUntil") || Frost.frozen(e);
    }

    public static void set(ServerPlayer p, boolean on) {
        CEData data = CEData.of(p);
        data.setFlag("guardHeld", on);
        boolean active = on && p.level().getGameTime() >= data.getLong("guardLockUntil") && !data.holdingBlock() && !Frost.frozen(p);
        if (data.flag("guard") != active) {
            data.setFlag("guard", active);
            Net.syncVisual(p);
        }
    }

    public static void tick(ServerPlayer p) {
        CEData data = CEData.of(p);
        if (data.flag("guardHeld")) set(p, true); // блок вернётся сам, когда пройдёт оглушение
        if (data.flag("guard")) p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 3, 1, false, false, false));
    }

    /** Урон от техник считается уроном с CE. */
    public static boolean isCursedDamage(DamageSource source) {
        Entity direct = source.getDirectEntity();
        return direct instanceof SlashEntity || direct instanceof FlameArrowEntity || direct instanceof DomainEntity
                || direct instanceof PachinkoBallEntity || direct instanceof DoorsEntity
                || direct instanceof dev.cursedarts.entity.BloodOrbEntity || direct instanceof dev.cursedarts.entity.BloodBeamEntity
                || direct instanceof dev.cursedarts.entity.BloodDiscEntity
                || direct instanceof dev.cursedarts.entity.IceEntity
                || direct instanceof dev.cursedarts.entity.EmberEntity || direct instanceof dev.cursedarts.entity.MeteorEntity
                || direct instanceof InfusedBlockEntity block && block.infused()
                || source.is(DamageTypes.INDIRECT_MAGIC) && direct instanceof LivingEntity living
                && !CEData.of(living).technique().isEmpty();
    }

    public static float defend(LivingEntity victim, DamageSource source, float amount, boolean cursed, boolean flash) {
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return amount;
        CEData data = CEData.of(victim);
        Entity attacker = source.getEntity();
        boolean guaranteed = source.getDirectEntity() instanceof DomainEntity; // гарантированное попадание не блокируется

        if (data.flag("guard") && !guaranteed && attacker != null && inFront(victim, source)) {
            if (victim.getMainHandItem().getItem() instanceof net.minecraft.world.item.SwordItem) {
                float left = flash ? -1 : Weapons.bladeGuard(victim, amount, cursed);
                if (left < 0) {
                    breakGuard(victim);
                    return flash ? amount * 0.8F : amount;
                }
                Effects.sound(victim, SoundEvents.SHIELD_BLOCK, 0.7F, 1.8F);
                Effects.sound(victim, SoundEvents.ANVIL_LAND, 0.25F, 2.0F);
                Effects.burst((ServerLevel) victim.level(), Effects.spark(0xFFE9A0),
                        victim.getEyePosition().add(victim.getLookAngle().scale(0.6)).add(0, -0.3, 0), 12, 0.1, 0.35);
                return left;
            }
            float arms = Math.max(data.charge(BodyPart.RIGHT_ARM), data.charge(BodyPart.LEFT_ARM));
            if (flash || (cursed && arms < ARM_READY)) {
                breakGuard(victim);
                return flash ? amount * 0.8F : amount;
            }
            Effects.sound(victim, SoundEvents.SHIELD_BLOCK, 0.9F, cursed ? 0.7F : 1.1F);
            Effects.burst((ServerLevel) victim.level(), Effects.spark(cursed ? data.color() : 0xFFFFFF),
                    victim.getEyePosition().add(victim.getLookAngle().scale(0.6)).add(0, -0.3, 0), 10, 0.15, 0.2);
            if (cursed) { // энергия с рук уходит наполовину
                data.setCharge(BodyPart.RIGHT_ARM, data.charge(BodyPart.RIGHT_ARM) * 0.5F);
                data.setCharge(BodyPart.LEFT_ARM, data.charge(BodyPart.LEFT_ARM) * 0.5F);
                return amount * 0.4F;
            }
            return arms >= ARM_READY ? 0 : amount * 0.45F;
        }

        if (data.fullyCovered() && attacker != null && !guaranteed) {
            float drain = cursed ? 20 : 4;
            for (BodyPart p : BodyPart.values()) data.setCharge(p, data.charge(p) - drain);
            Effects.burst((ServerLevel) victim.level(), Effects.flame(data.color()),
                    victim.position().add(0, victim.getBbHeight() * 0.6, 0), cursed ? 30 : 8, 0.3, cursed ? 0.2 : 0.05);
            return cursed ? amount * 0.45F : 0;
        }
        return amount;
    }

    private static boolean inFront(LivingEntity victim, DamageSource source) {
        Vec3 from = source.getSourcePosition();
        if (from == null) return true;
        Vec3 to = from.subtract(victim.position()).multiply(1, 0, 1).normalize();
        return to.dot(victim.getLookAngle().multiply(1, 0, 1).normalize()) > 0.2;
    }

    private static void breakGuard(LivingEntity victim) {
        CEData data = CEData.of(victim);
        long now = victim.level().getGameTime();
        data.setFlag("guard", false);
        data.setLong("guardLockUntil", now + 40); // блок недоступен 2 секунды
        data.setLong("ceLockUntil", now + 10);    // CE недоступна полсекунды
        Effects.sound(victim, SoundEvents.SHIELD_BREAK, 1.2F, 0.8F);
        if (victim instanceof ServerPlayer p) {
            Tips.show(p, "guard_broken");
            Net.shake(p, 0.8F, 10);
            Net.syncVisual(p);
        }
    }
}

package dev.cursedarts.technique.domain;

import dev.cursedarts.core.BodyPart;
import dev.cursedarts.core.CEData;
import dev.cursedarts.core.Effects;
import dev.cursedarts.core.Jackpot;
import dev.cursedarts.entity.DomainEntity;
import dev.cursedarts.net.Net;
import dev.cursedarts.technique.Technique;
import dev.cursedarts.technique.Techniques;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.AABB;

import java.util.List;

public final class Domains {
    /**
     * Повторное нажатие разбивает свою территорию, Shift раскрывает открытый вариант.
     * Во время столкновения каждое нажатие давит энергией на соперника.
     */
    public static void toggle(ServerPlayer player, boolean open) {
        List<DomainEntity> near = player.serverLevel().getEntitiesOfClass(DomainEntity.class,
                player.getBoundingBox().inflate(80));
        for (DomainEntity d : near) {
            if (d.inClash() && d.isParticipant(player)) {
                d.press(player);
                return;
            }
        }
        for (DomainEntity d : near) {
            if (d.isOwner(player)) {
                d.collapse();
                CEData.of(player).setLong("domainCooldown", player.level().getGameTime()
                        + (domainOf(player) == null ? 400 : domainOf(player).cooldown() / 3));
                return;
            }
        }
        expand(player, open);
    }

    private static Domain domainOf(LivingEntity e) {
        Technique t = Techniques.get(CEData.of(e).technique());
        return t == null ? null : t.domain();
    }

    /** Чужая территория, с которой пересечётся новая. */
    private static DomainEntity rival(LivingEntity caster, Domain domain) {
        for (DomainEntity other : caster.level().getEntitiesOfClass(DomainEntity.class,
                new AABB(caster.position(), caster.position()).inflate(domain.radius() * 3))) {
            if (!other.isOwner(caster) && other.distanceTo(caster) <= domain.radius() + other.radius()) return other;
        }
        return null;
    }

    private static void expand(ServerPlayer player, boolean open) {
        CEData data = CEData.of(player);
        Domain domain = domainOf(player);
        if (domain == null) { message(player, "no_domain"); return; }
        if (open && !domain.canBeOpen()) open = false;
        ServerLevel level = player.serverLevel();
        long now = level.getGameTime();
        if (!dev.cursedarts.core.Awakening.domainAllowed(player)) { message(player, "domain_locked"); return; }
        if (Jackpot.active(player)) { message(player, "domain_cooldown"); return; }
        if (now < data.getLong("domainCooldown")) { message(player, "domain_cooldown"); return; }
        if (data.charge(BodyPart.RIGHT_ARM) < 15 || data.charge(BodyPart.LEFT_ARM) < 15) { message(player, "need_both_arms"); return; }
        if (data.ce() < domain.cost()) { message(player, "no_ce"); return; }

        DomainEntity rival = rival(player, domain);
        if (rival != null && rival.inClash()) { message(player, "domain_cooldown"); return; }

        float power = data.ce();
        data.spend(domain.cost());
        data.setLong("domainCooldown", now + domain.cooldown());
        announce(player, domain);
        player.displayClientMessage(Component.translatable("message.cursedarts.domain",
                Component.translatable("domain.cursedarts." + domain.id())), true);
        if (rival != null) {
            rival.startClash(player, open);
            return;
        }
        DomainEntity.spawn(level, player, domain, power, open);

        // сильные проклятия рядом могут ответить своей территорией
        for (Mob mob : level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(domain.radius()))) {
            CEData m = CEData.of(mob);
            if (domainOf(mob) != null && !m.flag("usedDomain") && mob.getRandom().nextFloat() < 0.6F) {
                m.setLong("domainAt", now + 45);
            }
        }
    }

    /** Моб раскрывает территорию (один раз за жизнь). */
    public static void mobExpand(Mob mob) {
        CEData data = CEData.of(mob);
        Domain domain = domainOf(mob);
        if (domain == null || data.flag("usedDomain")) return;
        DomainEntity rival = rival(mob, domain);
        if (rival != null && rival.inClash()) return;
        data.setFlag("usedDomain", true);
        announce(mob, domain);
        if (rival != null) rival.startClash(mob, false);
        else DomainEntity.spawn((ServerLevel) mob.level(), mob, domain, data.ce(), false);
    }

    private static void announce(LivingEntity caster, Domain domain) {
        Net.animate(caster, "clap");
        Effects.sound(caster, SoundEvents.WARDEN_SONIC_BOOM, 2.0F, 0.6F);
    }

    private static void message(ServerPlayer p, String key) {
        p.displayClientMessage(Component.translatable("message.cursedarts." + key), true);
    }
}

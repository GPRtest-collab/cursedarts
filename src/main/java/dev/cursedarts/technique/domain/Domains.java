package dev.cursedarts.technique.domain;

import dev.cursedarts.core.BodyPart;
import dev.cursedarts.core.CEData;
import dev.cursedarts.core.Effects;
import dev.cursedarts.entity.DomainEntity;
import dev.cursedarts.net.Net;
import dev.cursedarts.technique.Technique;
import dev.cursedarts.technique.Techniques;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.phys.AABB;

public final class Domains {
    /** Повторное нажатие разбивает свою территорию. Shift раскрывает открытый вариант. */
    public static void toggle(ServerPlayer player, boolean open) {
        for (DomainEntity mine : player.serverLevel().getEntitiesOfClass(DomainEntity.class,
                player.getBoundingBox().inflate(64), d -> d.isOwner(player))) {
            mine.collapse();
            CEData.of(player).setLong("domainCooldown", player.level().getGameTime() + 400);
            return;
        }
        expand(player, open);
    }

    private static void expand(ServerPlayer player, boolean open) {
        CEData data = CEData.of(player);
        Technique technique = Techniques.get(data.technique());
        Domain domain = technique == null ? null : technique.domain();
        if (domain == null) { message(player, "no_domain"); return; }
        if (open && !domain.canBeOpen()) open = false;
        ServerLevel level = player.serverLevel();
        long now = level.getGameTime();
        if (now < data.getLong("domainCooldown")) { message(player, "domain_cooldown"); return; }
        if (data.charge(BodyPart.RIGHT_ARM) < 15 || data.charge(BodyPart.LEFT_ARM) < 15) { message(player, "need_both_arms"); return; }
        if (data.ce() < domain.cost()) { message(player, "no_ce"); return; }

        // столкновение территорий: побеждает тот, у кого больше энергии
        for (DomainEntity other : level.getEntitiesOfClass(DomainEntity.class,
                new AABB(player.position(), player.position()).inflate(domain.radius() * 3))) {
            if (other.distanceTo(player) > domain.radius() + other.radius()) continue;
            if (other.power() >= data.ce()) {
                data.spend(domain.cost());
                data.setLong("domainCooldown", now + 600);
                message(player, "domain_lost");
                return;
            }
            other.collapse();
        }

        float power = data.ce();
        data.spend(domain.cost());
        data.setLong("domainCooldown", now + 1200);
        DomainEntity.spawn(level, player, domain, power, open);
        Net.animate(player, "clap");
        Effects.sound(player, SoundEvents.WARDEN_SONIC_BOOM, 2.0F, 0.6F);
        player.displayClientMessage(Component.translatable("message.cursedarts.domain",
                Component.translatable("domain.cursedarts." + domain.id())), true);
    }

    private static void message(ServerPlayer p, String key) {
        p.displayClientMessage(Component.translatable("message.cursedarts." + key), true);
    }
}

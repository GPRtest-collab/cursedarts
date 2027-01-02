package dev.cursedarts.core;

import dev.cursedarts.CursedArts;
import net.minecraft.advancements.Advancement;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingUseTotemEvent;
import net.minecraftforge.event.entity.player.PlayerXpEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Realistic Technique Unlocking: техника пробуждается в опасности, территория открывается отдельно. */
@Mod.EventBusSubscriber(modid = CursedArts.MODID)
public final class Awakening {
    private static final int FLASHES_FOR_DOMAIN = 5;

    /** Серия урона за последние секунды. */
    private static final class Rampage {
        long start;
        float damage;
        final Set<UUID> victims = new HashSet<>();
    }

    private static final Map<UUID, Rampage> RAMPAGES = new ConcurrentHashMap<>();

    public static boolean enabled(ServerPlayer p) { return WorldSettings.get(p.server).realisticUnlock; }

    public static boolean domainAllowed(ServerPlayer p) { return !enabled(p) || CEData.of(p).flag("domainUnlocked"); }

    public static void awaken(ServerPlayer p) {
        CEData data = CEData.of(p);
        if (!data.technique().isEmpty()) return;
        float roll = p.getRandom().nextFloat();
        String id = roll < 0.24F ? "boogie_woogie" : roll < 0.45F ? "blood_manipulation"
                : roll < 0.65F ? "idle_death_gamble" : roll < 0.79F ? "disaster_flames"
                : roll < 0.86F ? "disaster_tides" : roll < 0.93F ? "ice_formation" : "shrine";
        data.setTechnique(id);
        data.setInt("ability", 0);
        data.setCe(data.maxCe());
        announce(p, "message.cursedarts.awakened", Component.translatable("technique.cursedarts." + id));
        advancement(p, "awaken");
    }

    public static void unlockDomain(ServerPlayer p) {
        CEData data = CEData.of(p);
        if (data.flag("domainUnlocked")) return;
        data.setFlag("domainUnlocked", true);
        announce(p, "message.cursedarts.domain_unlocked", Component.translatable("message.cursedarts.domain_unlocked_hint"));
    }

    private static void announce(ServerPlayer p, String title, Component subtitle) {
        p.connection.send(new ClientboundSetTitleTextPacket(Component.translatable(title)));
        p.connection.send(new ClientboundSetSubtitleTextPacket(subtitle));
        p.sendSystemMessage(Component.translatable(title).append(" ").append(subtitle));
        Effects.sound(p, SoundEvents.TOTEM_USE, 0.8F, 0.7F);
        Effects.sound(p, SoundEvents.WARDEN_SONIC_BOOM, 1.0F, 1.3F);
        Effects.burst(p.serverLevel(), Effects.flame(CEData.of(p).color()), p.position().add(0, 1, 0), 120, 0.5, 0.25);
        Effects.airRing(p.serverLevel(), p.position().add(0, 0.2, 0), new net.minecraft.world.phys.Vec3(0, 1, 0), 4);
    }

    private static void advancement(ServerPlayer p, String id) {
        Advancement advancement = p.server.getAdvancements().getAdvancement(CursedArts.id(id));
        if (advancement != null) p.getAdvancements().award(advancement, "learned");
    }

    /** Вызывается из тика игрока. */
    public static void tick(ServerPlayer p) {
        if (!enabled(p) || p.isCreative() || !p.isAlive()) return;
        CEData data = CEData.of(p);
        long now = p.level().getGameTime();
        // был на волоске и пережил: через три секунды просыпается техника
        if (data.technique().isEmpty()) {
            if (p.hurtTime > 0 && p.getHealth() <= 4 && data.getLong("awakenAt") == 0) data.setLong("awakenAt", now + 60);
            long at = data.getLong("awakenAt");
            if (at != 0 && now >= at) {
                data.setLong("awakenAt", 0);
                awaken(p);
            }
        }
        // пережил чужую территорию: удары прекратились, а ты жив
        long hitAt = data.getLong("domainHitAt");
        if (hitAt != 0 && now - hitAt > 100) {
            if (data.getInt("domainHits") >= 5) unlockDomain(p);
            data.setLong("domainHitAt", 0);
            data.setInt("domainHits", 0);
        }
    }

    /** Попадание разрезающей территории по игроку. */
    public static void domainHit(ServerPlayer p) {
        CEData data = CEData.of(p);
        data.setLong("domainHitAt", p.level().getGameTime());
        data.setInt("domainHits", data.getInt("domainHits") + 1);
    }

    public static void blackFlash(ServerPlayer p) {
        CEData data = CEData.of(p);
        data.setInt("flashes", data.getInt("flashes") + 1);
        if (enabled(p) && data.getInt("flashes") >= FLASHES_FOR_DOMAIN) unlockDomain(p);
    }

    /** Смерть обнуляет незаконченные испытания. */
    public static void reset(LivingEntity e) {
        CEData data = CEData.of(e);
        data.setLong("awakenAt", 0);
        data.setLong("domainHitAt", 0);
        data.setInt("domainHits", 0);
        RAMPAGES.remove(e.getUUID());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDamage(LivingDamageEvent event) {
        if (!(event.getSource().getEntity() instanceof ServerPlayer p) || !(event.getEntity() instanceof Enemy)) return;
        if (!enabled(p) || p.isCreative() || !CEData.of(p).technique().isEmpty()) return;
        long now = p.level().getGameTime();
        Rampage r = RAMPAGES.computeIfAbsent(p.getUUID(), k -> new Rampage());
        if (now - r.start > 200 || now < r.start) {
            r.start = now;
            r.damage = 0;
            r.victims.clear();
        }
        r.damage += Math.min(event.getAmount(), event.getEntity().getHealth());
        r.victims.add(event.getEntity().getUUID());
        if (r.damage >= 40 && r.victims.size() >= 3) {
            RAMPAGES.remove(p.getUUID());
            awaken(p);
        }
    }

    @SubscribeEvent
    public static void onTotem(LivingUseTotemEvent event) {
        if (event.getEntity() instanceof ServerPlayer p && enabled(p) && CEData.of(p).technique().isEmpty()) {
            CEData.of(p).setLong("awakenAt", p.level().getGameTime() + 40);
        }
    }

    /** Пассивный путь: каждый новый (ещё не бывавший) уровень даёт шанс. */
    @SubscribeEvent
    public static void onLevel(PlayerXpEvent.LevelChange event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || event.getLevels() <= 0) return;
        CEData data = CEData.of(p);
        int reached = p.experienceLevel + event.getLevels();
        int best = Math.max(data.getInt("bestLevel"), p.experienceLevel);
        data.setInt("bestLevel", Math.max(best, reached));
        if (!enabled(p) || p.isCreative()) return;
        for (int level = best + 1; level <= reached && data.technique().isEmpty(); level++) {
            if (p.getRandom().nextFloat() < 0.03F + Math.min(30, level) * 0.002F) awaken(p);
        }
    }
}

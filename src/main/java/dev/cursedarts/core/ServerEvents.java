package dev.cursedarts.core;

import com.mojang.brigadier.arguments.StringArgumentType;
import dev.cursedarts.CursedArts;
import dev.cursedarts.net.Net;
import dev.cursedarts.technique.BlockThrow;
import dev.cursedarts.technique.MobAbilities;
import dev.cursedarts.technique.Techniques;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.living.LivingFallEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Mod.EventBusSubscriber(modid = CursedArts.MODID)
public final class ServerEvents {
    /** Кто сейчас держит клавиши вливания: значение 1 = вливать, -1 = забирать обратно. */
    private static final Map<UUID, int[]> CHARGING = new ConcurrentHashMap<>();

    public static void setCharging(ServerPlayer p, BodyPart part, int mode) {
        CHARGING.computeIfAbsent(p.getUUID(), k -> new int[BodyPart.values().length])[part.ordinal()] = mode;
    }

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player) || player.isSpectator()) return;
        CEData data = CEData.of(player);
        long now = player.level().getGameTime();
        int[] modes = CHARGING.get(player.getUUID());
        float cost = CEConfig.CHARGE_COST.get().floatValue();
        boolean busy = false;
        if (now % 20 == 0) Progression.update(player);

        for (BodyPart part : BodyPart.values()) {
            int mode = modes == null ? 0 : modes[part.ordinal()];
            float charge = data.charge(part);
            if (mode > 0) {
                float add = Math.min(4, Math.min(CEData.PART_MAX - charge, data.ce() / cost));
                if (add > 0) {
                    data.setCharge(part, charge + add);
                    data.spend(add * cost);
                    busy = true;
                }
                data.setInvestedAt(part, now);
            } else if (mode < 0 || (charge > 0 && now - data.investedAt(part) > 160)) {
                // ручной возврат или постепенная утечка через 8 секунд
                float back = Math.min(mode < 0 ? 6 : 0.5F, charge);
                data.setCharge(part, charge - back);
                data.setCe(data.ce() + back * cost);
                if (mode < 0) data.setPoints(data.points() - back * cost * 0.25F); // чтобы не накручивать рост
            }
        }
        if (!busy) data.setCe(data.ce() + Math.max(0.6F, data.maxCe() * 0.002F));

        Movement.tickLeap(player);
        if (now % 2 == 0) {
            Net.sync(player);
            Net.syncVisual(player);
        }
    }

    @SubscribeEvent
    public static void onAttack(AttackEntityEvent event) {
        CEData.of(event.getEntity()).setFlag("fullSwing", event.getEntity().getAttackStrengthScale(0.5F) > 0.8F);
    }

    @SubscribeEvent
    public static void onHurt(LivingHurtEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide) return;
        if (event.getSource().getDirectEntity() instanceof LivingEntity attacker
                && (event.getSource().is(DamageTypes.PLAYER_ATTACK) || event.getSource().is(DamageTypes.MOB_ATTACK))) {
            CEData data = CEData.of(attacker);
            if (!(attacker instanceof Player) || data.flag("fullSwing")) {
                data.setFlag("fullSwing", false);
                event.setAmount(Combat.onMeleeHit(attacker, victim, event.getAmount()));
            }
        }
        // тело, полностью покрытое CE, получает меньше урона
        if (CEData.of(victim).fullyCovered()) event.setAmount(event.getAmount() * 0.6F);
    }

    @SubscribeEvent
    public static void onFall(LivingFallEvent event) {
        LivingEntity e = event.getEntity();
        if (e.level().isClientSide) return;
        CEData data = CEData.of(e);
        if (data.getLong("leapStart") != 0) event.setCanceled(true);
        else if (data.charge(BodyPart.LEGS) > 0) event.setDistance(event.getDistance() * (1 - data.charge(BodyPart.LEGS) / 150F));
    }

    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent event) {
        if (!event.getLevel().isClientSide && event.getEntity() instanceof Mob mob) MobAbilities.roll(mob);
    }

    @SubscribeEvent
    public static void onLivingTick(LivingEvent.LivingTickEvent event) {
        if (!event.getEntity().level().isClientSide && event.getEntity() instanceof Mob mob) MobAbilities.tick(mob);
    }

    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        if (event.getEntity().level().isClientSide) return;
        if (event.getEntity() instanceof ServerPlayer p) BlockThrow.dropHeld(p);
        if (event.getSource().getEntity() instanceof ServerPlayer killer && killer != event.getEntity()) {
            CEData data = CEData.of(killer);
            data.setPoints(data.points() + Math.min(100, event.getEntity().getMaxHealth()));
        }
    }

    @SubscribeEvent
    public static void onClone(PlayerEvent.Clone event) {
        event.getOriginal().reviveCaps();
        CEData.copy(event.getOriginal(), event.getEntity());
        event.getOriginal().invalidateCaps();
    }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        if (!event.isEndConquered()) Progression.afterDeath(p);
        Progression.update(p);
        if (!event.isEndConquered()) {
            p.setHealth(p.getMaxHealth());
            CEData data = CEData.of(p);
            data.setCe(data.maxCe());
        }
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        Progression.update(p);
        if (!WorldSettings.get(p.server).configured && WorldSettings.canEdit(p)) Net.openSettings(p);
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        CHARGING.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("cursedarts")
                .then(Commands.literal("settings").executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    if (!WorldSettings.canEdit(p)) return 0;
                    Net.openSettings(p);
                    return 1;
                }))
                .then(Commands.literal("technique").requires(s -> s.hasPermission(2))
                        .then(Commands.argument("id", StringArgumentType.word())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(Techniques.ids(), b))
                                .executes(c -> {
                                    String id = StringArgumentType.getString(c, "id");
                                    ServerPlayer p = c.getSource().getPlayerOrException();
                                    if (!id.equals("none") && Techniques.get(id) == null) {
                                        c.getSource().sendFailure(Component.literal("Unknown technique: " + id));
                                        return 0;
                                    }
                                    CEData data = CEData.of(p);
                                    data.setTechnique(id.equals("none") ? "" : id);
                                    data.setInt("ability", 0);
                                    c.getSource().sendSuccess(() -> Component.literal("Technique: " + id), false);
                                    return 1;
                                }))));
    }
}

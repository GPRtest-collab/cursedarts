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
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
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
        boolean busy = false;

        for (BodyPart part : BodyPart.values()) {
            int mode = modes == null ? 0 : modes[part.ordinal()];
            float charge = data.charge(part);
            if (mode > 0) {
                float add = Math.min(4, Math.min(CEData.PART_MAX - charge, data.ce()));
                if (add > 0) {
                    data.setCharge(part, charge + add);
                    data.setCe(data.ce() - add);
                    data.setInvestedAt(part, now);
                }
                busy = true;
            } else if (mode < 0 || (charge > 0 && now - data.investedAt(part) > 160)) {
                // ручной возврат или постепенная утечка через 8 секунд
                float back = Math.min(mode < 0 ? 6 : 0.5F, charge);
                data.setCharge(part, charge - back);
                data.setCe(data.ce() + back);
            }
            if (data.charge(part) > 0 && now % 3 == 0) aura(player, part, data.charge(part));
        }
        if (!busy) data.setCe(data.ce() + 0.6F);

        Movement.tickLeap(player);
        if (now % 2 == 0) Net.sync(player);
        if (now % 5 == 0) Net.syncVisual(player);
    }

    private static void aura(LivingEntity e, BodyPart part, float charge) {
        ServerLevel level = (ServerLevel) e.level();
        double yaw = Math.toRadians(e.yBodyRot);
        Vec3 right = new Vec3(-Math.cos(yaw), 0, -Math.sin(yaw));
        Vec3 forward = new Vec3(-Math.sin(yaw), 0, Math.cos(yaw));
        Vec3 at = switch (part) {
            case RIGHT_ARM -> e.position().add(right.scale(0.4)).add(forward.scale(0.15)).add(0, e.getBbHeight() * 0.42, 0);
            case LEFT_ARM -> e.position().add(right.scale(-0.4)).add(forward.scale(0.15)).add(0, e.getBbHeight() * 0.42, 0);
            case LEGS -> e.position().add(0, 0.2, 0);
        };
        Effects.burst(level, ModContent.CE_FLAME.get(), at, 1 + (int) (charge / 35), part == BodyPart.LEGS ? 0.2 : 0.07, 0.01);
        if (charge > 75) Effects.burst(level, ModContent.CE_SPARK.get(), at, 1, 0.1, 0.1);
    }

    @SubscribeEvent
    public static void onAttack(AttackEntityEvent event) {
        CEData.of(event.getEntity()).setFlag("fullSwing", event.getEntity().getAttackStrengthScale(0.5F) > 0.8F);
    }

    @SubscribeEvent
    public static void onHurt(LivingHurtEvent event) {
        if (event.getEntity().level().isClientSide) return;
        if (!(event.getSource().getDirectEntity() instanceof LivingEntity attacker)) return;
        if (!event.getSource().is(net.minecraft.world.damagesource.DamageTypes.PLAYER_ATTACK)
                && !event.getSource().is(net.minecraft.world.damagesource.DamageTypes.MOB_ATTACK)) return;
        if (attacker instanceof Player) {
            CEData data = CEData.of(attacker);
            if (!data.flag("fullSwing")) return;
            data.setFlag("fullSwing", false);
        }
        event.setAmount(Combat.onMeleeHit(attacker, event.getEntity(), event.getAmount()));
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
        if (!event.getEntity().level().isClientSide && event.getEntity() instanceof ServerPlayer p) BlockThrow.dropHeld(p);
    }

    @SubscribeEvent
    public static void onClone(PlayerEvent.Clone event) {
        event.getOriginal().reviveCaps();
        CEData.copy(event.getOriginal(), event.getEntity());
        event.getOriginal().invalidateCaps();
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        CHARGING.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("cursedarts").requires(s -> s.hasPermission(2))
                .then(Commands.literal("technique").then(Commands.argument("id", StringArgumentType.word())
                        .suggests((c, b) -> SharedSuggestionProvider.suggest(Techniques.ids(), b))
                        .executes(c -> {
                            String id = StringArgumentType.getString(c, "id");
                            ServerPlayer p = c.getSource().getPlayerOrException();
                            if (!id.equals("none") && Techniques.get(id) == null) {
                                c.getSource().sendFailure(Component.literal("Unknown technique: " + id));
                                return 0;
                            }
                            CEData.of(p).setTechnique(id.equals("none") ? "" : id);
                            c.getSource().sendSuccess(() -> Component.literal("Technique: " + id), false);
                            return 1;
                        }))));
    }
}

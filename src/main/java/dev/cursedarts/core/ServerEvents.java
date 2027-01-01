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
import net.minecraft.sounds.SoundEvents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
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
            int mode = modes == null || Guard.ceLocked(player) ? 0 : modes[part.ordinal()];
            float charge = data.charge(part);
            if (mode > 0) {
                float add = Math.min(4, Math.min(CEData.PART_MAX - charge, data.ce() / cost));
                if (add > 0) {
                    data.setCharge(part, charge + add);
                    data.spend(add * cost);
                    busy = true;
                    if (charge < CEData.PART_MAX && charge + add >= CEData.PART_MAX) fullSound(player, data);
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
        Jackpot.tick(player, modes != null && (modes[0] < 0 || modes[1] < 0 || modes[2] < 0));
        // удержание приёма срывается блоком, пробитием и смертью
        if (data.getInt("hold") != 0 && (Guard.ceLocked(player) || data.flag("guard") || !player.isAlive())) {
            data.setInt("hold", 0);
        }
        if (!busy) data.setCe(data.ce() + data.maxCe() * CEConfig.CE_REGEN.get().floatValue() / 2000F);

        Weapons.tick(player);
        Movement.tickLeap(player);
        Impact.tick(player);
        Guard.tick(player);
        Limbs.tick(player);
        Awakening.tick(player);
        SimpleDomain.tick(player);
        if (player.isOnFire() && "disaster_flames".equals(data.technique())) player.clearFire();
        dev.cursedarts.technique.BloodManipulation.tick(player);
        dev.cursedarts.technique.DisasterTides.tick(player);
        walkOnWater(player);
        if (now % 5 == 0) Selection.prune(player);
        if (now % 2 == 0) {
            Net.sync(player);
            Net.syncVisual(player);
        }
    }

    /** Бег по воде считает клиент; сервер только не даёт разбиться при приземлении на воду. */
    private static void walkOnWater(ServerPlayer player) {
        if (CEData.of(player).charge(BodyPart.LEGS) < 75 || player.isShiftKeyDown()) return;
        var pos = player.blockPosition();
        for (int i = 0; i <= 3; i++) {
            if (player.level().getFluidState(pos.below(i)).is(net.minecraft.tags.FluidTags.WATER)) {
                player.fallDistance = 0;
                return;
            }
        }
    }

    private static void fullSound(ServerPlayer player, CEData data) {
        Effects.sound(player, SoundEvents.BEACON_POWER_SELECT, 0.8F, 1.8F);
        Effects.sound(player, SoundEvents.AMETHYST_BLOCK_CHIME, 1.5F, 0.8F);
        boolean whole = true;
        for (BodyPart p : BodyPart.values()) whole &= data.charge(p) >= CEData.PART_MAX;
        if (whole) Effects.sound(player, SoundEvents.RESPAWN_ANCHOR_CHARGE, 1.2F, 1.2F);
        Effects.burst(player.serverLevel(), Effects.spark(data.color()), player.position().add(0, 1, 0), 20, 0.4, 0.2);
    }

    @SubscribeEvent
    public static void onAttack(AttackEntityEvent event) {
        if (CEData.of(event.getEntity()).flag("guard")) {
            event.setCanceled(true);
            return;
        }
        // удар иай не ждёт шкалу атаки: клинок только что выхвачен
        boolean iai = !event.getEntity().level().isClientSide && Weapons.iaiReady(event.getEntity());
        CEData.of(event.getEntity()).setFlag("fullSwing", iai || event.getEntity().getAttackStrengthScale(0.5F) > 0.8F);
    }

    @SubscribeEvent
    public static void onHurt(LivingHurtEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide) return;
        boolean cursed = Guard.isCursedDamage(event.getSource());
        boolean flash = false;
        if (event.getSource().getDirectEntity() instanceof LivingEntity attacker
                && (event.getSource().is(DamageTypes.PLAYER_ATTACK) || event.getSource().is(DamageTypes.MOB_ATTACK))) {
            CEData data = CEData.of(attacker);
            if (!(attacker instanceof Player) || data.flag("fullSwing")) {
                data.setFlag("fullSwing", false);
                data.setInt("wPierce", 0);
                if (Weapons.iaiReady(attacker)) { // вернуть урон, срезанный неполной шкалой атаки
                    event.setAmount(Math.max(event.getAmount(),
                            (float) attacker.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE)));
                }
                Combat.Hit hit = Combat.onMeleeHit(attacker, victim, event.getAmount());
                event.setAmount(hit.damage());
                cursed |= hit.cursed();
                flash = hit.flash();
                data.setFlag("cutHit", false);
                if (hit.cursed() && attacker instanceof ServerPlayer sp) {
                    float extra = Touch.onHit(sp, victim);
                    event.setAmount(event.getAmount() + extra);
                    cursed |= extra > 0;
                }
            }
        }
        event.setAmount(Guard.defend(victim, event.getSource(), event.getAmount(), cursed, flash));
        // рассечение проходит даже сквозь полный блок
        if (event.getAmount() <= 0 && event.getSource().getDirectEntity() instanceof LivingEntity cutter) {
            CEData cut = CEData.of(cutter);
            event.setAmount(cut.getInt("wPierce") / 100F);
            cut.setInt("wPierce", 0);
        }
        if (event.getAmount() <= 0) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onFall(LivingFallEvent event) {
        LivingEntity e = event.getEntity();
        if (e.level().isClientSide) return;
        CEData data = CEData.of(e);
        ServerLevel level = (ServerLevel) e.level();
        boolean anime = WorldSettings.get(level.getServer()).animeStyle;
        float fall = event.getDistance();
        if (data.getLong("leapStart") != 0) {
            // у рывка и трамплина свой удар о землю
        } else if (e instanceof Player) {
            // чем выше падение, тем сильнее вмятина
            if (anime && fall >= 3.5F) {
                Impact.crater(level, e, e.blockPosition().below(), Math.min(5, 0.8 + fall / 6));
            } else if (!anime && fall >= 2) {
                Effects.breakGround(level, e, e.blockPosition(), Math.min(4, 0.6 + fall / 6));
                Effects.sound(e, SoundEvents.GENERIC_EXPLODE, Math.min(0.8F, fall / 20), 1.8F);
            }
        } else if (anime && fall > 6) {
            Impact.crater(level, e, e.blockPosition().below(), Math.min(4, fall / 7.0));
        }
        if (data.getLong("leapStart") != 0 || (anime && e instanceof Player)) {
            event.setCanceled(true);
        } else if (data.fullyCovered()) {
            event.setCanceled(true);
            if (event.getDistance() > 30) { // очень большая высота всё же чувствуется
                e.hurt(e.damageSources().generic(), Math.min(10, (event.getDistance() - 30) * 0.2F));
                for (BodyPart p : BodyPart.values()) data.setCharge(p, data.charge(p) - 12);
            }
        } else if (data.charge(BodyPart.LEGS) > 0) {
            event.setDistance(event.getDistance() * (1 - data.charge(BodyPart.LEGS) / 150F));
        }
    }

    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent event) {
        if (!event.getLevel().isClientSide && event.getEntity() instanceof Mob mob) MobAbilities.roll(mob);
    }

    @SubscribeEvent
    public static void onLivingTick(LivingEvent.LivingTickEvent event) {
        if (event.getEntity().level().isClientSide || !(event.getEntity() instanceof Mob mob)) return;
        MobAbilities.tick(mob);
        Impact.tick(mob);
    }

    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        if (event.getEntity().level().isClientSide) return;
        if (event.getEntity() instanceof ServerPlayer p) {
            BlockThrow.dropHeld(p);
            Awakening.reset(p);
            SimpleDomain.reset(p);
        }
        if (event.getSource().getEntity() instanceof ServerPlayer killer && killer != event.getEntity()) {
            CEData data = CEData.of(killer);
            data.setPoints(data.points() + Math.min(100, event.getEntity().getMaxHealth()));
        }
    }

    @SubscribeEvent
    public static void onClone(PlayerEvent.Clone event) {
        event.getOriginal().reviveCaps();
        CEData.copy(event.getOriginal(), event.getEntity());
        if (!event.isWasDeath()) CEData.of(event.getEntity()).setInt("lost", CEData.of(event.getOriginal()).getInt("lost"));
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
        CEData.of(p).setInt("hold", 0);
        CEData.of(p).setLong("sliceAt", 0);
        CEData.of(p).setInt("spray", 0);
        CEData.of(p).setInt("surge", 0);
        SimpleDomain.reset(p);
        CEData.of(p).setInt("wMode", 0);
        CEData.of(p).setLong("drawAt", 0);
        CEData.of(p).setFlag("rctHeld", false);
        Selection.clear(p);
        if (!WorldSettings.get(p.server).configured && WorldSettings.canEdit(p)) Net.openSettings(p);
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        CHARGING.remove(event.getEntity().getUUID());
    }

    /** Возвращает ландшафт, если территория пропала без обрушения (вылет, выгрузка чанка). */
    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level) || level.getGameTime() % 20 != 0) return;
        DomainStore store = DomainStore.get(level);
        for (UUID id : store.domains()) {
            if (level.getEntity(id) == null) store.restore(level, id);
        }
    }

    @SubscribeEvent
    public static void onStopping(ServerStoppingEvent event) {
        for (ServerLevel level : event.getServer().getAllLevels()) DomainStore.get(level).restoreAll(level);
    }

    @SubscribeEvent
    public static void onCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("cursedarts")
                .then(Commands.literal("awaken").requires(s -> s.hasPermission(2)).executes(c -> {
                    Awakening.awaken(c.getSource().getPlayerOrException());
                    return 1;
                }))
                .then(Commands.literal("unlockdomain").requires(s -> s.hasPermission(2)).executes(c -> {
                    Awakening.unlockDomain(c.getSource().getPlayerOrException());
                    return 1;
                }))
                .then(Commands.literal("rct").requires(s -> s.hasPermission(2)).executes(c -> {
                    Limbs.learn(c.getSource().getPlayerOrException());
                    return 1;
                }))
                .then(Commands.literal("cut").requires(s -> s.hasPermission(2)).executes(c -> {
                    Limbs.sever(c.getSource().getPlayerOrException());
                    return 1;
                }))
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

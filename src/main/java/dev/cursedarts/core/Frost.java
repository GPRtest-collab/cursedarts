package dev.cursedarts.core;

import dev.cursedarts.CursedArts;
import dev.cursedarts.entity.IceEntity;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Заморозка: цель не двигается и не колдует, вокруг неё ненастоящий блок льда. */
@Mod.EventBusSubscriber(modid = CursedArts.MODID)
public final class Frost {
    public static final int DURATION = 20;
    private static final int IMMUNITY = 40;
    /** Шанс потерять конечность, когда лёд разбивают ударом с CE: меньше, чем от Dismantle. */
    private static final float SEVER_CHANCE = 0.08F;

    public static boolean frozen(LivingEntity e) {
        return e.level().getGameTime() < CEData.of(e).getLong("frozenUntil");
    }

    public static void freeze(LivingEntity target, LivingEntity source) {
        if (!(target.level() instanceof ServerLevel level) || !target.isAlive() || target == source || source != null && target.isAlliedTo(source)) return;
        if (target instanceof Player p && (p.isCreative() || p.isSpectator()) || SimpleDomain.active(target)) return;
        CEData data = CEData.of(target);
        long now = level.getGameTime();
        if (now < data.getLong("frostImmune")) return; // подряд не замораживает
        data.setLong("frozenUntil", now + DURATION);
        data.setLong("frostImmune", now + DURATION + IMMUNITY);
        data.setInt("hold", 0);
        data.setInt("spray", 0);
        if (target instanceof Mob mob && mob.canChangeDimensions() && !mob.isNoAi()) {
            data.setFlag("frostNoAi", true);
            mob.setNoAi(true);
        }
        IceEntity.shell(level, target);
        level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.PLAYER_HURT_FREEZE, target.getSoundSource(), 1.5F, 0.7F);
        level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.GLASS_PLACE, target.getSoundSource(), 1.5F, 0.6F);
    }

    private static void release(LivingEntity e) {
        CEData data = CEData.of(e);
        data.setLong("frozenUntil", 0);
        if (data.flag("frostNoAi") && e instanceof Mob mob) {
            data.setFlag("frostNoAi", false);
            mob.setNoAi(false);
        }
    }

    /** Лёд разбит раньше времени ударом с CE. */
    public static void shatter(LivingEntity e) {
        release(e);
        breakEffect((ServerLevel) e.level(), e.position().add(0, e.getBbHeight() * 0.5, 0), 50, 0.4);
        impact((ServerLevel) e.level(), e.position(), 1.6, 0.3F);
        if (e instanceof ServerPlayer p && !p.isCreative() && p.getRandom().nextFloat() < SEVER_CHANCE) Limbs.sever(p);
    }

    /** Удар мороза о землю: кольцо воздуха, разлетающаяся крошка, пар и толчок камеры. */
    public static void impact(ServerLevel level, Vec3 at, double radius, float shake) {
        Effects.airRing(level, at.add(0, 0.15, 0), new Vec3(0, 1, 0), (float) radius);
        var chips = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.BLUE_ICE.defaultBlockState());
        int points = (int) (radius * 10) + 10;
        for (int i = 0; i < points; i++) {
            double a = i * Math.PI * 2 / points, x = Math.cos(a), z = Math.sin(a);
            // count = 0: вместо разброса задаётся скорость наружу
            level.sendParticles(ParticleTypes.SNOWFLAKE, at.x + x * 0.4, at.y + 0.15, at.z + z * 0.4, 0, x, 0.15, z, radius * 0.12);
            if (i % 2 == 0) level.sendParticles(ParticleTypes.CLOUD, at.x + x * 0.3, at.y + 0.1, at.z + z * 0.3, 0, x, 0.05, z, radius * 0.08);
            level.sendParticles(chips, at.x + x * radius * 0.6, at.y + 0.1, at.z + z * radius * 0.6, 2, 0.1, 0.1, 0.1, 0.2);
        }
        level.playSound(null, at.x, at.y, at.z, SoundEvents.PLAYER_HURT_FREEZE, net.minecraft.sounds.SoundSource.PLAYERS, 1.6F, 0.6F);
        level.playSound(null, at.x, at.y, at.z, SoundEvents.GLASS_BREAK, net.minecraft.sounds.SoundSource.PLAYERS, 1.6F, 0.5F);
        if (shake <= 0) return;
        for (ServerPlayer p : level.players()) {
            double d = p.position().distanceTo(at);
            if (d < 16) dev.cursedarts.net.Net.shake(p, (float) (shake * (1 - d / 16)), 10);
        }
    }

    /** Осколки и звон ломающегося льда. */
    public static void breakEffect(ServerLevel level, Vec3 at, int count, double spread) {
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.PACKED_ICE.defaultBlockState()),
                at.x, at.y, at.z, count, spread, spread, spread, 0.15);
        level.sendParticles(ParticleTypes.SNOWFLAKE, at.x, at.y, at.z, count / 3, spread, spread, spread, 0.06);
        level.playSound(null, at.x, at.y, at.z, SoundEvents.GLASS_BREAK, net.minecraft.sounds.SoundSource.PLAYERS, 1.4F, 0.8F);
    }

    @SubscribeEvent
    public static void tick(LivingEvent.LivingTickEvent event) {
        LivingEntity e = event.getEntity();
        if (e.level().isClientSide) return;
        CEData data = CEData.of(e);
        long until = data.getLong("frozenUntil");
        if (until == 0) return;
        if (e.level().getGameTime() >= until) {
            release(e);
            breakEffect((ServerLevel) e.level(), e.position().add(0, e.getBbHeight() * 0.5, 0), 40, 0.4);
            return;
        }
        var motion = e.getDeltaMovement();
        e.setDeltaMovement(0, Math.min(0, motion.y), 0);
        if (e instanceof ServerPlayer) e.hurtMarked = true;
    }

    @SubscribeEvent
    public static void onAttack(AttackEntityEvent event) {
        if (!event.getEntity().level().isClientSide && frozen(event.getEntity())) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onLeftClick(PlayerInteractEvent.LeftClickBlock event) { block(event); }

    @SubscribeEvent
    public static void onUseBlock(PlayerInteractEvent.RightClickBlock event) { block(event); }

    @SubscribeEvent
    public static void onUseItem(PlayerInteractEvent.RightClickItem event) { block(event); }

    @SubscribeEvent
    public static void onUseEntity(PlayerInteractEvent.EntityInteract event) { block(event); }

    private static void block(PlayerInteractEvent event) {
        if (!event.getLevel().isClientSide && frozen(event.getEntity())) event.setCanceled(true);
    }
}

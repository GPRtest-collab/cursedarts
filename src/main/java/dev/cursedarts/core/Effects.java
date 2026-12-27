package dev.cursedarts.core;

import dev.cursedarts.entity.RingEntity;
import dev.cursedarts.entity.SparkBoltEntity;
import dev.cursedarts.net.Net;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.ForgeEventFactory;

public final class Effects {
    public static CEOptions flame(int color) { return new CEOptions(ModContent.CE_FLAME.get(), color); }
    public static CEOptions spark(int color) { return new CEOptions(ModContent.CE_SPARK.get(), color); }
    public static int colorOf(LivingEntity e) { return CEData.of(e).color(); }

    public static void sound(LivingEntity e, SoundEvent s, float volume, float pitch) {
        e.level().playSound(null, e.getX(), e.getY(), e.getZ(), s, SoundSource.PLAYERS, volume, pitch);
    }

    public static void burst(ServerLevel level, ParticleOptions p, Vec3 at, int count, double spread, double speed) {
        level.sendParticles(p, at.x, at.y, at.z, count, spread, spread, spread, speed);
    }

    /** Белая расходящаяся волна воздуха. */
    public static void airRing(ServerLevel level, Vec3 at, Vec3 normal, float radius) {
        RingEntity.spawn(level, at, normal, radius);
    }

    public static void blackFlash(ServerLevel level, Vec3 at, Vec3 direction) {
        for (int i = 0; i < 7; i++) {
            Vec3 jitter = new Vec3(level.random.nextGaussian(), level.random.nextGaussian(), level.random.nextGaussian()).scale(0.7);
            Vec3 dir = direction.normalize().add(jitter).normalize();
            SparkBoltEntity.spawn(level, at, dir, 2.0F + level.random.nextFloat() * 2.5F);
        }
        burst(level, spark(0xFF1A2E), at, 60, 0.3, 0.6);
        burst(level, ParticleTypes.FLASH, at, 1, 0, 0);
        airRing(level, at, direction, 2.2F);
        for (ServerPlayer p : level.players()) {
            double d = p.position().distanceTo(at);
            if (d < 24) Net.shake(p, (float) (1.0 - d / 24), 14);
        }
    }

    public static boolean canGrief(ServerLevel level, LivingEntity source) {
        if (!WorldSettings.get(level.getServer()).groundDamage) return false;
        return source instanceof ServerPlayer p ? p.mayBuild() : ForgeEventFactory.getMobGriefingEvent(level, source);
    }

    /** Сдирает траву и крошит камень вокруг точки толчка. */
    public static void breakGround(ServerLevel level, LivingEntity source, BlockPos feet, double radius) {
        boolean allowed = canGrief(level, source);
        int r = (int) Math.ceil(radius);
        for (BlockPos pos : BlockPos.betweenClosed(feet.offset(-r, -1, -r), feet.offset(r, 0, r))) {
            if (pos.distSqr(feet.below()) > radius * radius + 0.5) continue;
            BlockState state = level.getBlockState(pos);
            if (state.isAir()) continue;
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, state),
                    pos.getX() + 0.5, pos.getY() + 1.05, pos.getZ() + 0.5, 6, 0.3, 0.1, 0.3, 0.15);
            if (!allowed || level.random.nextFloat() > 0.55F) continue;
            if (source instanceof ServerPlayer p && !level.mayInteract(p, pos)) continue;
            BlockState result = null;
            if (state.is(Blocks.GRASS_BLOCK) || state.is(Blocks.PODZOL) || state.is(Blocks.MYCELIUM) || state.is(Blocks.DIRT_PATH)) {
                result = Blocks.DIRT.defaultBlockState();
            } else if (state.is(Blocks.DIRT)) {
                result = Blocks.COARSE_DIRT.defaultBlockState();
            } else if (state.is(Blocks.STONE) && level.random.nextFloat() < 0.4F) {
                result = Blocks.COBBLESTONE.defaultBlockState();
            } else if (state.is(Blocks.GRASS) || state.is(Blocks.TALL_GRASS) || state.is(Blocks.FERN)) {
                level.destroyBlock(pos, false, source);
            }
            if (result != null) level.setBlockAndUpdate(pos, result);
        }
    }
}

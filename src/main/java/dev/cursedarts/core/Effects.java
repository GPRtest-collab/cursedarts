package dev.cursedarts.core;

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
    public static void sound(LivingEntity e, SoundEvent s, float volume, float pitch) {
        e.level().playSound(null, e.getX(), e.getY(), e.getZ(), s, SoundSource.PLAYERS, volume, pitch);
    }

    public static void burst(ServerLevel level, ParticleOptions p, Vec3 at, int count, double spread, double speed) {
        level.sendParticles(p, at.x, at.y, at.z, count, spread, spread, spread, speed);
    }

    /** Кольцо частиц, перпендикулярное направлению удара. */
    public static void ring(ServerLevel level, ParticleOptions p, Vec3 center, Vec3 normal, double radius) {
        Vec3 n = normal.normalize();
        Vec3 a = n.cross(Math.abs(n.y) > 0.9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0)).normalize();
        Vec3 b = n.cross(a);
        for (int i = 0; i < 32; i++) {
            double t = Math.PI * 2 * i / 32;
            Vec3 dir = a.scale(Math.cos(t)).add(b.scale(Math.sin(t)));
            Vec3 pos = center.add(dir.scale(radius));
            level.sendParticles(p, pos.x, pos.y, pos.z, 0, dir.x, dir.y, dir.z, 0.25);
        }
    }

    public static void spark(ServerLevel level, Vec3 at, Vec3 direction) {
        for (int i = 0; i < 7; i++) {
            Vec3 jitter = new Vec3(level.random.nextGaussian(), level.random.nextGaussian(), level.random.nextGaussian()).scale(0.7);
            Vec3 dir = direction.normalize().add(jitter).normalize();
            SparkBoltEntity.spawn(level, at, dir, 2.0F + level.random.nextFloat() * 2.5F);
        }
        burst(level, ModContent.CE_SPARK.get(), at, 60, 0.3, 0.6);
        burst(level, ParticleTypes.FLASH, at, 1, 0, 0);
        ring(level, ModContent.CE_FLAME.get(), at, direction, 0.6);
        for (ServerPlayer p : level.players()) {
            double d = p.position().distanceTo(at);
            if (d < 24) Net.shake(p, (float) (1.0 - d / 24), 14);
        }
    }

    /** Сдирает траву и крошит камень вокруг точки толчка. */
    public static void breakGround(ServerLevel level, LivingEntity source, BlockPos feet, double radius) {
        boolean isPlayer = source instanceof ServerPlayer;
        boolean allowed = CEConfig.GROUND_DAMAGE.get()
                && (isPlayer ? ((ServerPlayer) source).mayBuild() : ForgeEventFactory.getMobGriefingEvent(level, source));
        int r = (int) Math.ceil(radius);
        for (BlockPos pos : BlockPos.betweenClosed(feet.offset(-r, -1, -r), feet.offset(r, 0, r))) {
            if (pos.distSqr(feet.below()) > radius * radius + 0.5) continue;
            BlockState state = level.getBlockState(pos);
            if (state.isAir()) continue;
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, state),
                    pos.getX() + 0.5, pos.getY() + 1.05, pos.getZ() + 0.5, 6, 0.3, 0.1, 0.3, 0.15);
            if (!allowed || level.random.nextFloat() > 0.55F) continue;
            if (isPlayer && !level.mayInteract((ServerPlayer) source, pos)) continue;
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

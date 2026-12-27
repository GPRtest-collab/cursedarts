package dev.cursedarts.core;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Разрушения в стиле аниме: кратеры и пробитые стены. Работает только с Anime Style. */
public final class Impact {
    private static final float MAX_HARDNESS = 3.0F;

    public static boolean enabled(ServerLevel level) {
        return WorldSettings.get(level.getServer()).animeStyle;
    }

    /** Ломает один блок, если это разрешено и он не слишком крепкий. */
    public static boolean smash(ServerLevel level, LivingEntity source, BlockPos pos, float dropChance) {
        if (!enabled(level) || !Effects.canGrief(level, source)) return false;
        BlockState state = level.getBlockState(pos);
        float hardness = state.getDestroySpeed(level, pos);
        if (state.isAir() || state.hasBlockEntity() || hardness < 0 || hardness > MAX_HARDNESS || !state.getFluidState().isEmpty()) return false;
        if (source instanceof ServerPlayer p && !level.mayInteract(p, pos)) return false;
        return level.destroyBlock(pos, level.random.nextFloat() < dropChance, source);
    }

    public static void crater(ServerLevel level, LivingEntity source, BlockPos center, double radius) {
        if (!enabled(level)) return;
        int r = (int) Math.ceil(radius);
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-r, -r, -r), center.offset(r, 0, r))) {
            double dx = pos.getX() - center.getX(), dz = pos.getZ() - center.getZ();
            double dy = (pos.getY() - center.getY()) * 2.0; // кратер плоский
            if (dx * dx + dy * dy + dz * dz <= radius * radius) smash(level, source, pos.immutable(), 0.1F);
        }
        Effects.sound(source, SoundEvents.GENERIC_EXPLODE, 1.0F, 0.8F);
    }

    /** Отправляет цель в полёт: следующие несколько тиков она проламывает блоки на пути. */
    public static void launch(LivingEntity target, LivingEntity by, Vec3 dir, double speed) {
        Vec3 v = new Vec3(dir.x, 0.15, dir.z).normalize().scale(speed);
        target.setDeltaMovement(v);
        target.hurtMarked = true;
        CompoundTag tag = target.getPersistentData();
        tag.putInt("cursedarts_fly", 10);
        tag.putDouble("cursedarts_vx", v.x);
        tag.putDouble("cursedarts_vz", v.z);
        tag.putInt("cursedarts_by", by.getId());
    }

    public static void tick(LivingEntity e) {
        CompoundTag tag = e.getPersistentData();
        int left = tag.getInt("cursedarts_fly");
        if (left <= 0) return;
        tag.putInt("cursedarts_fly", left - 1);
        ServerLevel level = (ServerLevel) e.level();
        LivingEntity by = level.getEntity(tag.getInt("cursedarts_by")) instanceof LivingEntity l ? l : e;
        Vec3 v = new Vec3(tag.getDouble("cursedarts_vx"), 0, tag.getDouble("cursedarts_vz"));
        AABB next = e.getBoundingBox().move(v.scale(0.8)).inflate(0.1, 0, 0.1);
        boolean broke = false;
        for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(next.minX, next.minY + 0.1, next.minZ),
                BlockPos.containing(next.maxX, next.maxY, next.maxZ))) {
            broke |= smash(level, by, pos.immutable(), 0.2F);
        }
        if (broke) {
            e.setDeltaMovement(v.x, e.getDeltaMovement().y, v.z);
            e.hurtMarked = true;
            tag.putDouble("cursedarts_vx", v.x * 0.85);
            tag.putDouble("cursedarts_vz", v.z * 0.85);
        }
    }
}

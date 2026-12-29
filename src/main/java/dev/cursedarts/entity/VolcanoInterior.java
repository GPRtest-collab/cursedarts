package dev.cursedarts.entity;

import dev.cursedarts.core.ModContent;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;

import java.util.LinkedHashMap;
import java.util.Map;

/** Пещера Coffin of the Iron Mountain из обычных кубиков: камень, пятна магмы, столбы лавы и огонь. */
final class VolcanoInterior {
    static Map<BlockPos, BlockState> plan(BlockPos base, float radius) {
        Map<BlockPos, BlockState> plan = new LinkedHashMap<>();
        RandomSource random = RandomSource.create(base.asLong());
        int r = (int) Math.ceil(radius) + 1;
        for (BlockPos p : BlockPos.betweenClosed(base.offset(-r, -1, -r), base.offset(r, r, r))) {
            int dx = p.getX() - base.getX(), dy = p.getY() - base.getY(), dz = p.getZ() - base.getZ();
            double flat = Math.sqrt(dx * dx + dz * dz), dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (dy == -1) {
                if (flat < radius - 1.5) plan.put(p.immutable(), rock(dx, 0, dz, true));
            } else if (dist < radius - 0.5) {
                boolean wall = dist >= radius - 1.5;
                boolean bump = !wall && dist >= radius - 2.5 && cell(dx, dy, dz, 7) < 0.22F;
                if (wall || bump) plan.put(p.immutable(), rock(dx, dy, dz, false));
            }
        }
        // столбы лавы от пола до свода
        for (int i = 0; i < 6; i++) {
            float angle = Mth.TWO_PI * i / 6 + 0.4F;
            float distance = radius * (i % 2 == 0 ? 0.45F : 0.66F);
            int x = Math.round(Mth.cos(angle) * distance), z = Math.round(Mth.sin(angle) * distance);
            for (int y = 0; x * x + y * y + z * z < (radius - 1.5F) * (radius - 1.5F); y++) {
                plan.put(base.offset(x, y, z), ModContent.DOMAIN_LAVA.get().defaultBlockState());
            }
        }
        for (int i = 0; i < 18; i++) { // костры на полу
            float angle = random.nextFloat() * Mth.TWO_PI, distance = 2.5F + random.nextFloat() * (radius - 5);
            BlockPos at = base.offset(Math.round(Mth.cos(angle) * distance), 0, Math.round(Mth.sin(angle) * distance));
            plan.putIfAbsent(at, ModContent.DOMAIN_FIRE.get().defaultBlockState());
        }
        return plan;
    }

    /** Одинаковое число для всех блоков клетки 2x2x2, чтобы пятна были крупными. */
    private static float cell(int x, int y, int z, int salt) {
        return Mth.frac(Mth.sin((x >> 1) * 127.1F + (y >> 1) * 311.7F + (z >> 1) * 74.7F + salt) * 4375.85F);
    }

    private static BlockState rock(int x, int y, int z, boolean floor) {
        if (cell(x, y, z, 1) < 0.3F) return ModContent.DOMAIN_MAGMA.get().defaultBlockState();
        boolean light = cell(x, y, z, 3) < (floor ? 0.75F : 0.25F);
        return (light ? ModContent.DOMAIN_STONE : ModContent.DOMAIN_ROCK).get().defaultBlockState();
    }
}

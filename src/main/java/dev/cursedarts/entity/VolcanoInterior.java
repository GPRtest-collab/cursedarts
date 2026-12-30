package dev.cursedarts.entity;

import dev.cursedarts.core.ModContent;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Пещера Coffin of the Iron Mountain из обычных кубиков: камень, пятна магмы, столбы лавы и огонь.
 * У каждого блока своё время появления, отсчитанное от смыкания купола.
 */
final class VolcanoInterior {
    static final int PAUSE = 6;    // темнота и тишина после смыкания
    static final int IGNITE = 8;   // магма в трещинах разгорается позже камня
    static final int BURSTS = 14;  // всплески лавы
    static final int BURSTS_END = 30;
    static final int PILLARS = 22; // колонны растут снизу вверх
    static final int WALLS = 28;
    static final int FIRES = 44;
    static final int INTRO = 46;

    /** early: чем блок выглядит первые IGNITE тиков. */
    record Step(BlockState state, BlockState early, int at) {
        BlockState stateAt(int t) {
            return t < at ? null : t < at + IGNITE ? early : state;
        }
    }

    static Map<BlockPos, Step> plan(BlockPos base, float radius) {
        Map<BlockPos, Step> plan = new LinkedHashMap<>();
        RandomSource random = RandomSource.create(base.asLong());
        BlockState magma = ModContent.DOMAIN_MAGMA.get().defaultBlockState();
        int r = (int) Math.ceil(radius) + 1;
        for (BlockPos p : BlockPos.betweenClosed(base.offset(-r, -1, -r), base.offset(r, r, r))) {
            int dx = p.getX() - base.getX(), dy = p.getY() - base.getY(), dz = p.getZ() - base.getZ();
            double flat = Math.sqrt(dx * dx + dz * dz), dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (dy == -1) { // пол расходится волной от центра
                if (flat >= radius - 1.5) continue;
                BlockState state = rock(dx, 0, dz, true);
                BlockState early = state == magma ? ModContent.DOMAIN_ROCK.get().defaultBlockState() : state;
                plan.put(p.immutable(), new Step(state, early, PAUSE + (int) (flat / radius * 14)));
            } else if (dist < radius - 0.5) {
                boolean wall = dist >= radius - 1.5;
                boolean bump = !wall && dist >= radius - 2.5 && cell(dx, dy, dz, 7) < 0.22F;
                if (!wall && !bump) continue;
                // двенадцать колонн по краям поднимаются первыми, стены заполняют промежутки
                float sector = Mth.TWO_PI / 12;
                float angle = (float) Math.atan2(dz, dx) + Mth.TWO_PI;
                float off = angle % sector;
                boolean pillar = flat > radius * 0.55 && Math.min(off, sector - off) * flat <= 1.1;
                BlockState state = pillar && dy % 3 == 2 ? magma : rock(dx, dy, dz, false);
                put(plan, p.immutable(), state, (pillar ? PILLARS : WALLS) + dy);
            }
        }
        // столбы лавы от пола до свода
        for (int i = 0; i < 6; i++) {
            float angle = Mth.TWO_PI * i / 6 + 0.4F;
            float distance = radius * (i % 2 == 0 ? 0.45F : 0.66F);
            int x = Math.round(Mth.cos(angle) * distance), z = Math.round(Mth.sin(angle) * distance);
            for (int y = 0; x * x + y * y + z * z < (radius - 1.5F) * (radius - 1.5F); y++) {
                put(plan, base.offset(x, y, z), ModContent.DOMAIN_LAVA.get().defaultBlockState(), PILLARS + y);
            }
        }
        for (int i = 0; i < 18; i++) { // костры на полу
            float angle = random.nextFloat() * Mth.TWO_PI, distance = 2.5F + random.nextFloat() * (radius - 5);
            BlockPos at = base.offset(Math.round(Mth.cos(angle) * distance), 0, Math.round(Mth.sin(angle) * distance));
            plan.putIfAbsent(at, new Step(ModContent.DOMAIN_FIRE.get().defaultBlockState(),
                    ModContent.DOMAIN_FIRE.get().defaultBlockState(), FIRES));
        }
        return plan;
    }

    private static void put(Map<BlockPos, Step> plan, BlockPos pos, BlockState state, int at) {
        plan.put(pos, new Step(state, state, at));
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

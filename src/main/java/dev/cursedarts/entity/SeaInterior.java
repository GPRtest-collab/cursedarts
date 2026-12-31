package dev.cursedarts.entity;

import dev.cursedarts.core.ModContent;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Пляж Horizon of the Captivating Skandha: песок за спиной, настоящее море впереди слева,
 * пальмы справа и небо по куполу. Порядок в карте важен: сначала стены и дно, вода в конце.
 */
final class SeaInterior {
    private static final int BOTTOM = -9;

    /** Куда смотрит море: вперёд и влево от раскрывшего. */
    static Vec3 seaward(float yaw) {
        Vec3 f = Vec3.directionFromRotation(0, yaw);
        Vec3 left = new Vec3(f.z, 0, -f.x);
        return f.add(left).normalize();
    }

    static Map<BlockPos, BlockState> plan(BlockPos base, float radius, float yaw) {
        Map<BlockPos, BlockState> plan = new LinkedHashMap<>();
        Map<BlockPos, BlockState> water = new LinkedHashMap<>();
        BlockState sand = ModContent.SEA_SAND.get().defaultBlockState();
        BlockState deep = ModContent.SEA_DEEP.get().defaultBlockState();
        BlockState skin = ModContent.DOMAIN_BARRIER.get().defaultBlockState(); // снаружи купол весь чёрный
        Vec3 sea = seaward(yaw);
        Vec3 f = Vec3.directionFromRotation(0, yaw);
        Vec3 right = new Vec3(-f.z, 0, f.x);
        int r = (int) Math.ceil(radius) + 1;
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                double flat = Math.sqrt(dx * dx + dz * dz);
                if (flat >= radius + 0.7) continue;
                plan.put(base.offset(dx, BOTTOM - 1, dz), skin);
                if (flat >= radius - 0.5) { // внешняя скорлупа под полом
                    for (int dy = BOTTOM; dy <= -1; dy++) plan.put(base.offset(dx, dy, dz), skin);
                    continue;
                }
                if (flat >= radius - 1.5) { // синяя стенка чаши изнутри
                    for (int dy = BOTTOM; dy <= -1; dy++) plan.put(base.offset(dx, dy, dz), deep);
                    continue;
                }
                double u = dx * sea.x + dz * sea.z;
                int depth = u > 0.6 ? Math.min(7, 1 + (int) ((u - 0.6) / 1.4)) : 0;
                for (int dy = BOTTOM; dy < -depth; dy++) plan.put(base.offset(dx, dy, dz), sand);
                for (int dy = -depth; dy <= -1; dy++) water.put(base.offset(dx, dy, dz), Blocks.WATER.defaultBlockState());
                if (depth == 0 && u < -4) { // песчаный склон позади
                    int height = Math.min(5, (int) ((-4 - u) / 2.8));
                    for (int dy = 0; dy < height; dy++) {
                        if (dx * dx + dy * dy + dz * dz < (radius - 1.5) * (radius - 1.5)) plan.put(base.offset(dx, dy, dz), sand);
                    }
                }
            }
        }
        sky(plan, base, radius);
        jungle(plan, base, radius, sea, right);
        lights(plan, water, base, radius);
        plan.putAll(water);
        return plan;
    }

    /** Невидимые источники света по всему объёму: светящееся небо одно не добивает до середины. */
    private static void lights(Map<BlockPos, BlockState> plan, Map<BlockPos, BlockState> water, BlockPos base, float radius) {
        BlockState dry = Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, 12);
        BlockState wet = dry.setValue(BlockStateProperties.WATERLOGGED, true);
        int r = (int) Math.ceil(radius);
        for (int dx = -r / 4 * 4; dx <= r; dx += 4) {
            for (int dz = -r / 4 * 4; dz <= r; dz += 4) {
                for (int dy = -7; dy <= r; dy += 4) {
                    if (dx * dx + dy * dy + dz * dz >= (radius - 1.5) * (radius - 1.5)) continue;
                    BlockPos pos = base.offset(dx, dy, dz);
                    if (water.containsKey(pos)) water.put(pos, wet);
                    else if (dy >= 0) plan.putIfAbsent(pos, dry);
                }
            }
        }
    }

    private static void sky(Map<BlockPos, BlockState> plan, BlockPos base, float radius) {
        BlockState blue = ModContent.SEA_SKY.get().defaultBlockState();
        BlockState cloud = ModContent.SEA_CLOUD.get().defaultBlockState();
        int r = (int) Math.ceil(radius) + 1;
        for (int dy = 0; dy <= r; dy++) {
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
                    if (dist >= radius - 0.5 || dist < radius - 1.5) continue;
                    // пухлые облака: несколько волн, чтобы получались комки, а не шум
                    double n = Math.sin(dx * 0.55 + dy * 0.2) + Math.sin(dz * 0.47 - dy * 0.35) + Math.sin((dx + dz) * 0.29 + dy * 0.9);
                    plan.put(base.offset(dx, dy, dz), n > 1.35 && dy > 2 ? cloud : blue);
                }
            }
        }
    }

    private static void jungle(Map<BlockPos, BlockState> plan, BlockPos base, float radius, Vec3 sea, Vec3 right) {
        RandomSource random = RandomSource.create(base.asLong());
        BlockState trunk = ModContent.SEA_TRUNK.get().defaultBlockState();
        BlockState leaves = ModContent.SEA_LEAVES.get().defaultBlockState();
        int r = (int) Math.ceil(radius);
        for (int dx = -r; dx <= r; dx++) { // заросли у правого края
            for (int dz = -r; dz <= r; dz++) {
                double flat = Math.sqrt(dx * dx + dz * dz);
                if (flat < radius * 0.62 || dx * right.x + dz * right.z < radius * 0.3 || dx * sea.x + dz * sea.z > 0.5) continue;
                int height = 1 + random.nextInt(4);
                for (int dy = 0; dy < height; dy++) put(plan, base, radius, dx, dy, dz, leaves);
            }
        }
        int palms = 0;
        for (int attempt = 0; attempt < 600 && palms < 15; attempt++) {
            int dx = random.nextInt(r * 2) - r, dz = random.nextInt(r * 2) - r;
            double flat = Math.sqrt(dx * dx + dz * dz);
            if (flat < radius * 0.35 || flat > radius * 0.72) continue;
            if (dx * right.x + dz * right.z < radius * 0.2 || dx * sea.x + dz * sea.z > 0) continue;
            palms++;
            int height = 6 + random.nextInt(4);
            int x = dx, z = dz;
            for (int dy = 0; dy < height; dy++) { // ствол клонится к морю
                double lean = 2.5 * dy * dy / (double) (height * height);
                int nx = dx + (int) Math.round(sea.x * lean), nz = dz + (int) Math.round(sea.z * lean);
                if (nx != x || nz != z) put(plan, base, radius, x, dy, z, trunk);
                x = nx;
                z = nz;
                put(plan, base, radius, x, dy, z, trunk);
            }
            put(plan, base, radius, x, height, z, leaves);
            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {-1, -1}, {1, -1}, {-1, 1}}) {
                int length = d[0] != 0 && d[1] != 0 ? 2 : 3;
                for (int i = 1; i <= length; i++) {
                    put(plan, base, radius, x + d[0] * i, height - (i == length ? 1 : 0), z + d[1] * i, leaves);
                }
            }
        }
    }

    private static void put(Map<BlockPos, BlockState> plan, BlockPos base, float radius, int dx, int dy, int dz, BlockState state) {
        if (Math.sqrt(dx * dx + dy * dy + dz * dz) < radius - 1.5) plan.put(base.offset(dx, dy, dz), state);
    }
}

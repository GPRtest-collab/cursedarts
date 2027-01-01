package dev.cursedarts.client;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Поверхность оболочки по форме предмета. Силуэт делится на мелкие клетки, расширяется на несколько клеток,
 * и рисуются только наружные грани: слои не накладываются сами на себя и нет тёмных швов.
 * Координаты в пикселях модели (1/16 блока), четыре вершины на грань.
 */
final class ShellMesh {
    private static final float CELL = 0.25F;
    private static final Map<String, List<float[]>> CACHE = new HashMap<>();

    static void clear() { CACHE.clear(); }

    /** Плоский предмет (меч, топор): форма берётся из непрозрачных пикселей его текстуры. */
    static List<float[]> sprite(ResourceLocation name, int grow) {
        return CACHE.computeIfAbsent(name + "#" + grow, k -> {
            ResourceLocation file = new ResourceLocation(name.getNamespace(), "textures/" + name.getPath() + ".png");
            try (InputStream in = Minecraft.getInstance().getResourceManager().open(file); NativeImage image = NativeImage.read(in)) {
                int w = image.getWidth(), h = Math.min(image.getHeight(), w);
                int per = Math.max(1, 64 / w); // клеток на пиксель текстуры
                boolean[][] mask = new boolean[w * per][h * per];
                for (int x = 0; x < w * per; x++) {
                    for (int y = 0; y < h * per; y++) mask[x][y] = (image.getPixelRGBA(x / per, h - 1 - y / per) >>> 24) > 25;
                }
                return mesh(mask, 16F / (w * per), 0, 0, 7.5F, 8.5F, grow);
            } catch (java.io.IOException e) {
                return List.of();
            }
        });
    }

    /** Трезубец: те же коробки, из которых состоит его ванильная модель. */
    static List<float[]> trident(int grow) {
        return CACHE.computeIfAbsent("trident#" + grow, k -> {
            // x0, y0, x1, y1: древко, перекладина, три зубца
            float[][] parts = {{-0.5F, 2, 0.5F, 27}, {-1.5F, 0, 1.5F, 2}, {-2.5F, -3, -1.5F, 1}, {-0.5F, -4, 0.5F, 0}, {1.5F, -3, 2.5F, 1}};
            boolean[][] mask = new boolean[(int) (5 / CELL)][(int) (31 / CELL)];
            for (float[] p : parts) {
                for (int x = (int) ((p[0] + 2.5F) / CELL); x < (int) ((p[2] + 2.5F) / CELL); x++) {
                    for (int y = (int) ((p[1] + 4) / CELL); y < (int) ((p[3] + 4) / CELL); y++) mask[x][y] = true;
                }
            }
            return mesh(mask, CELL, -2.5F, -4, -0.5F, 0.5F, grow);
        });
    }

    private static List<float[]> mesh(boolean[][] source, float cell, float left, float bottom, float back, float front, int grow) {
        int w = source.length + grow * 2, h = source[0].length + grow * 2;
        boolean[][] m = new boolean[w][h];
        for (int x = 0; x < source.length; x++) {
            for (int y = 0; y < source[0].length; y++) {
                if (!source[x][y]) continue;
                for (int dx = 0; dx <= grow * 2; dx++) {
                    for (int dy = 0; dy <= grow * 2; dy++) m[x + dx][y + dy] = true;
                }
            }
        }
        float ox = left - grow * cell, oy = bottom - grow * cell;
        float z0 = back - grow * cell, z1 = front + grow * cell;
        List<float[]> quads = new ArrayList<>();
        // лицевая и обратная стороны полосами по строкам
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                if (!m[x][y]) continue;
                int end = x;
                while (end < w && m[end][y]) end++;
                float a = ox + x * cell, b = ox + end * cell, c = oy + y * cell, d = c + cell;
                quads.add(new float[]{a, c, z1, b, c, z1, b, d, z1, a, d, z1});
                quads.add(new float[]{a, d, z0, b, d, z0, b, c, z0, a, c, z0});
                x = end;
            }
        }
        // торцы сверху и снизу
        for (int side = -1; side <= 1; side += 2) {
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    if (!edge(m, x, y, 0, side)) continue;
                    int end = x;
                    while (end < w && edge(m, end, y, 0, side)) end++;
                    float a = ox + x * cell, b = ox + end * cell, c = oy + (side > 0 ? y + 1 : y) * cell;
                    quads.add(new float[]{a, c, z0, b, c, z0, b, c, z1, a, c, z1});
                    x = end;
                }
            }
            // торцы слева и справа
            for (int x = 0; x < w; x++) {
                for (int y = 0; y < h; y++) {
                    if (!edge(m, x, y, side, 0)) continue;
                    int end = y;
                    while (end < h && edge(m, x, end, side, 0)) end++;
                    float a = ox + (side > 0 ? x + 1 : x) * cell, c = oy + y * cell, d = oy + end * cell;
                    quads.add(new float[]{a, c, z0, a, d, z0, a, d, z1, a, c, z1});
                    y = end;
                }
            }
        }
        return quads;
    }

    /** Клетка занята, а соседняя в этом направлении пуста. */
    private static boolean edge(boolean[][] m, int x, int y, int dx, int dy) {
        if (!m[x][y]) return false;
        int nx = x + dx, ny = y + dy;
        return nx < 0 || ny < 0 || nx >= m.length || ny >= m[0].length || !m[nx][ny];
    }
}

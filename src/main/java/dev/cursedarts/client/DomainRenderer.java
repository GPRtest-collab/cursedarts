package dev.cursedarts.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.cursedarts.entity.DomainEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;

/** Интерьер территории: святилище из обычных блоков, лужа с отражением; у открытой — красный круг. */
final class DomainRenderer extends EntityRenderer<DomainEntity> {
    private record Piece(int x, int y, int z, BlockState state) {}

    private static final List<Piece> SHRINE = buildShrine();
    private final BlockRenderDispatcher blocks;

    DomainRenderer(EntityRendererProvider.Context context) {
        super(context);
        blocks = context.getBlockRenderDispatcher();
    }

    /** Собственный дизайн: помост на ступенях, колонны, двухъярусная крыша, фонари и алтарь. */
    private static List<Piece> buildShrine() {
        List<Piece> s = new ArrayList<>();
        for (int x = -3; x <= 3; x++) for (int z = -2; z <= 2; z++) add(s, x, 0, z, Blocks.POLISHED_BLACKSTONE_BRICKS);
        for (int x = -1; x <= 1; x++) add(s, x, 0, 3, Blocks.BLACKSTONE_SLAB);
        for (int x : new int[]{-3, 3}) {
            for (int z : new int[]{-2, 2}) for (int y = 1; y <= 3; y++) add(s, x, y, z, Blocks.STRIPPED_CRIMSON_STEM);
            add(s, x, 1, 3, Blocks.CHISELED_POLISHED_BLACKSTONE);
            add(s, x, 2, 3, Blocks.SOUL_LANTERN);
        }
        for (int x = -2; x <= 2; x++) for (int y = 1; y <= 3; y++) add(s, x, y, -2, Blocks.CRIMSON_PLANKS);
        for (int x = -4; x <= 4; x++) for (int z = -3; z <= 3; z++) add(s, x, 4, z, Blocks.DEEPSLATE_TILE_SLAB);
        for (int x = -2; x <= 2; x++) for (int z = -1; z <= 1; z++) add(s, x, 5, z, Math.abs(x) == 2 ? Blocks.RED_NETHER_BRICKS : Blocks.NETHER_BRICKS);
        for (int x = -3; x <= 3; x++) for (int z = -2; z <= 2; z++) add(s, x, 6, z, Blocks.DEEPSLATE_TILE_SLAB);
        for (int x = -1; x <= 1; x++) add(s, x, 7, 0, Blocks.POLISHED_BLACKSTONE_BRICK_SLAB);
        add(s, 0, 8, 0, Blocks.LIGHTNING_ROD);
        add(s, -4, 5, 0, Blocks.SHROOMLIGHT);
        add(s, 4, 5, 0, Blocks.SHROOMLIGHT);
        add(s, 0, 1, -1, Blocks.GILDED_BLACKSTONE);
        add(s, 0, 2, -1, Blocks.REDSTONE_BLOCK);
        add(s, -1, 1, -1, Blocks.RED_CANDLE);
        add(s, 1, 1, -1, Blocks.RED_CANDLE);
        return s;
    }

    private static void add(List<Piece> list, int x, int y, int z, Block block) {
        list.add(new Piece(x, y, z, block.defaultBlockState()));
    }

    @Override
    public void render(DomainEntity domain, float yaw, float partial, PoseStack pose, MultiBufferSource buffer, int light) {
        float age = domain.tickCount + partial;
        float distance = domain.open() ? 7 : domain.radius() - 6;
        if (domain.clashTheme() >= 0) {
            clash(domain, age, pose, buffer);
            return;
        }
        if (domain.theme() == 1) {
            gamble(domain, age, pose, buffer);
            return;
        }
        if (domain.theme() == 2) {
            volcano(domain, age, pose, buffer);
            return;
        }

        if (domain.open()) {
            // круг расходится до границы и медленно гаснет
            float grow = Math.min(1, age / 30F);
            float fade = Math.max(0.12F, 1 - Math.max(0, age - 40) / 60F);
            VertexConsumer c = buffer.getBuffer(BoltRenderType.SHELL);
            annulus(c, pose.last().pose(), domain.radius() * grow, 1.6F, 0.04F, 0.9F, 0.05F, 0.08F, 0.8F * fade);
            disc(c, pose.last().pose(), domain.radius() * grow, 0.03F, 0.6F, 0.0F, 0.02F, 0.22F * fade);
        } else if (age > DomainEntity.BUILD_TICKS * 0.6F) {
            puddle(domain, age - DomainEntity.BUILD_TICKS * 0.6F, pose, buffer);
        }

        // святилище поднимается из пола позади владельца и слегка "отражается" под ним
        float rise = Mth.clamp((age - 12) / 30F, 0, 1);
        if (rise <= 0) return;
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-domain.facing()));
        pose.translate(0, 0, -distance);
        structure(pose, buffer, (rise - 1) * 9);
        pose.popPose();
    }

    /**
     * Территория Idle Death Gamble: белая пустота. Сначала с двух сторон проносятся ряды турникетов,
     * потом из центра разъезжаются три ряда и встают квадратом; над ними барабаны.
     */
    private void gamble(DomainEntity domain, float age, PoseStack pose, MultiBufferSource buffer) {
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-domain.facing()));
        if (age < 48) { // интро
            float width = 4.2F;
            float fade = 1 - Mth.clamp((age - 36) / 12F, 0, 1); // в конце ряды плавно уходят в пол
            float limit = domain.radius() - 1.5F;
            for (int side = -1; side <= 1; side += 2) {
                for (int i = 0; i < 12; i++) {
                    float z = Math.floorMod((int) ((i * 2.4F - age * 1.5F) * 100), 2880) / 100F - 14.4F;
                    // у края купола стойка сжимается и пропадает, не пробивая барьер
                    float far = Mth.sqrt(width * width + (Math.abs(z) + 1) * (Math.abs(z) + 1));
                    float size = fade * Mth.clamp((limit - far) / 3F, 0, 1);
                    if (size <= 0.02F) continue;
                    pose.pushPose();
                    pose.translate(side * width, 0, z);
                    pose.scale(size, size, size);
                    pylon(pose, buffer, 0, 0, i);
                    pose.popPose();
                }
            }
            VertexConsumer c = buffer.getBuffer(BoltRenderType.SHELL);
            Matrix4f m = pose.last().pose();
            for (int i = 0; i < 28; i++) { // линии скорости
                float x = Mth.sin(i * 12.9F) * 7, y = 0.1F + (i % 7) * 0.7F;
                float z = Math.floorMod((int) ((i * 3.7F - age * 2.6F) * 100), 1400) / 100F - 9F;
                quad(c, m, x, z, x + 0.05F, z + 3.5F, y, 0.45F, 0.47F, 0.52F, 0.55F);
            }
        } else {
            float t = Math.min(1, (age - 48) / 14F);
            float distance = Math.min(domain.radius() - 4, 7.5F) * (1 - (1 - t) * (1 - t) * (1 - t));
            int reels = domain.reels();
            int[] digits = {reels / 100 % 10, reels / 10 % 10, reels % 10};
            float[] yaws = {90, 0, -90};
            for (int side = 0; side < 3; side++) {
                pose.pushPose();
                pose.mulPose(Axis.YP.rotationDegrees(yaws[side]));
                for (int i = -2; i <= 2; i++) pylon(pose, buffer, i * 1.7F, distance, i + 2);
                if (t >= 1) reel(pose, buffer, distance + 0.6F, digits[side]);
                pose.popPose();
            }
        }
        pose.popPose();
    }

    /** Жерло вулкана: скальные стены с прожилками магмы, озёра лавы и конус за спиной хозяина. */
    private void volcano(DomainEntity domain, float age, PoseStack pose, MultiBufferSource buffer) {
        if (age < DomainEntity.BUILD_TICKS * 0.6F) return;
        float radius = domain.radius() - 0.7F;
        var camera = net.minecraft.client.Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        if (camera.distanceTo(domain.position()) < domain.radius()) rocks(radius, age, pose, buffer);
        VertexConsumer c = buffer.getBuffer(BoltRenderType.SHELL);
        Matrix4f m = pose.last().pose();
        disc(c, m, radius, 0.015F, 0.16F, 0.05F, 0.02F, 0.8F);
        for (int i = 0; i < 9; i++) { // лавовые озёра
            float ox = Mth.sin(i * 2.4F + 1) * radius * 0.65F, oz = Mth.cos(i * 4.1F) * radius * 0.65F;
            float size = 0.9F + (i % 3) * 0.6F + Mth.sin(age * 0.1F + i) * 0.15F;
            pose.pushPose();
            pose.translate(ox, i * 0.001F, oz);
            disc(c, pose.last().pose(), size, 0.03F, 1.0F, 0.38F, 0.02F, 0.9F);
            disc(c, pose.last().pose(), size * 0.5F, 0.04F, 1.0F, 0.8F, 0.2F, 0.9F);
            pose.popPose();
        }
        float rise = Mth.clamp((age - 24) / 30F, 0, 1);
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-domain.facing()));
        pose.translate(0, (rise - 1) * 5, -(domain.radius() - 6));
        for (int layer = 0; layer < 5; layer++) {
            float size = 5.5F - layer;
            box(pose, buffer, 0, layer * 0.9F, 0, size, 0.9F, size * 0.8F,
                    (layer % 2 == 0 ? Blocks.BASALT : Blocks.BLACKSTONE).defaultBlockState());
        }
        box(pose, buffer, 0, 4.5F, 0, 1.2F, 0.3F, 1.0F, Blocks.MAGMA_BLOCK.defaultBlockState());
        box(pose, buffer, 0, 1.0F, 2.25F - 0.1F, 0.5F, 2.8F, 0.15F, Blocks.MAGMA_BLOCK.defaultBlockState());
        pose.popPose();
    }

    private static void rocks(float radius, float age, PoseStack pose, MultiBufferSource buffer) {
        VertexConsumer c = buffer.getBuffer(BoltRenderType.CORE);
        Matrix4f m = pose.last().pose();
        for (int i = 0; i < 40; i++) {
            for (int j = 0; j < 12; j++) {
                float noise = Mth.frac(Mth.sin(i * 127.1F + j * 311.7F) * 4375.85F);
                boolean vein = noise > 0.86F;
                float glow = vein ? 0.8F + Mth.sin(age * 0.15F + i + j) * 0.2F : 0;
                float shade = 0.05F + noise * 0.1F + (j < 3 ? 0.04F : 0);
                float r = vein ? glow : shade * 1.3F, g = vein ? glow * 0.3F : shade * 0.6F, b = vein ? 0.02F : shade * 0.45F;
                ring(c, m, radius, i, j, r, g, b);
                ring(c, m, radius, i + 1, j, r, g, b);
                ring(c, m, radius, i + 1, j + 1, r, g, b);
                ring(c, m, radius, i, j + 1, r, g, b);
            }
        }
    }

    /** Точка неровной каменной стены; соседние клетки получают одну и ту же. */
    private static void ring(VertexConsumer c, Matrix4f m, float radius, int i, int j, float r, float g, float b) {
        int wrapped = i % 40;
        float bump = radius * (1 - Mth.frac(Mth.sin(wrapped * 12.9F + j * 78.2F) * 437.5F) * 0.09F);
        float yaw = Mth.TWO_PI * wrapped / 40, pitch = Mth.HALF_PI * j / 12;
        vertex(c, m, Mth.cos(yaw) * Mth.cos(pitch) * bump, Mth.sin(pitch) * bump, Mth.sin(yaw) * Mth.cos(pitch) * bump, r, g, b, 1);
    }

    /** Столкновение: каждая половина показывает территорию своего хозяина, между ними разлом. */
    private void clash(DomainEntity domain, float age, PoseStack pose, MultiBufferSource buffer) {
        float radius = domain.radius() - 1;
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-domain.facing())); // +z смотрит на соперника
        half(domain, domain.theme(), radius, pose, buffer);
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(180));
        half(domain, domain.clashTheme(), radius, pose, buffer);
        pose.popPose();
        VertexConsumer c = buffer.getBuffer(BoltRenderType.SHELL);
        Matrix4f m = pose.last().pose();
        for (int i = 0; i < 24; i++) {
            float x0 = -radius + i * radius / 12, x1 = x0 + radius / 12;
            float h0 = 2.5F + Mth.sin(age * 0.5F + i * 1.7F), h1 = 2.5F + Mth.sin(age * 0.5F + (i + 1) * 1.7F);
            vertex(c, m, x0, 0, 0, 1, 1, 1, 0.75F);
            vertex(c, m, x1, 0, 0, 1, 1, 1, 0.75F);
            vertex(c, m, x1, h1, 0, 0.6F, 0.3F, 1.0F, 0);
            vertex(c, m, x0, h0, 0, 0.6F, 0.3F, 1.0F, 0);
        }
        pose.popPose();
    }

    /** Половина зала со стороны -z. */
    private void half(DomainEntity domain, int theme, float radius, PoseStack pose, MultiBufferSource buffer) {
        VertexConsumer c = buffer.getBuffer(BoltRenderType.SHELL);
        Matrix4f m = pose.last().pose();
        float r = theme == 1 ? 0.85F : theme == 2 ? 0.55F : 0.22F, g = theme == 1 ? 0.83F : theme == 2 ? 0.18F : 0.0F, b = theme == 1 ? 0.75F : 0.02F;
        for (int i = 0; i < 24; i++) {
            float a0 = Mth.PI + i * Mth.PI / 24, a1 = Mth.PI + (i + 1) * Mth.PI / 24;
            vertex(c, m, 0, 0.02F, 0, r, g, b, 0.7F);
            vertex(c, m, Mth.cos(a0) * radius, 0.02F, Mth.sin(a0) * radius, r, g, b, 0.7F);
            vertex(c, m, Mth.cos(a1) * radius, 0.02F, Mth.sin(a1) * radius, r, g, b, 0.7F);
            vertex(c, m, 0, 0.02F, 0, r, g, b, 0.7F);
        }
        if (theme == 1) { // два ряда турникетов по бокам и барабаны в глубине
            for (int i = 0; i < 4; i++) {
                pylon(pose, buffer, -4.5F, -2 - i * 2.3F, i);
                pylon(pose, buffer, 4.5F, -2 - i * 2.3F, i);
            }
            int reels = domain.reels();
            int[] digits = {reels / 100 % 10, reels / 10 % 10, reels % 10};
            pose.pushPose();
            pose.mulPose(Axis.YP.rotationDegrees(180));
            for (int i = 0; i < 3; i++) {
                pose.pushPose();
                pose.translate((i - 1) * -2, 0, 0);
                reel(pose, buffer, radius - 2.5F, digits[i]);
                pose.popPose();
            }
            pose.popPose();
        } else if (theme == 2) {
            for (int layer = 0; layer < 4; layer++) {
                box(pose, buffer, 0, layer * 0.9F, -(radius - 5), 4.5F - layer, 0.9F, 4.0F - layer,
                        (layer == 3 ? Blocks.MAGMA_BLOCK : Blocks.BASALT).defaultBlockState());
            }
        } else {
            pose.pushPose();
            pose.translate(0, 0, -(radius - 5));
            structure(pose, buffer, 0);
            pose.popPose();
        }
    }

    /** Стойка турникета из железа: тёмная крышка и огонёк. */
    private void pylon(PoseStack pose, MultiBufferSource buffer, float x, float z, int index) {
        box(pose, buffer, x, 0, z, 0.45F, 1.05F, 1.9F, Blocks.IRON_BLOCK.defaultBlockState());
        box(pose, buffer, x, 1.05F, z, 0.5F, 0.14F, 1.96F, Blocks.BLACK_CONCRETE.defaultBlockState());
        box(pose, buffer, x, 0.75F, z - 0.97F, 0.22F, 0.18F, 0.06F,
                (index % 2 == 0 ? Blocks.LIME_CONCRETE : Blocks.SEA_LANTERN).defaultBlockState());
    }

    private void reel(PoseStack pose, MultiBufferSource buffer, float z, int digit) {
        BlockState[] symbols = {Blocks.EMERALD_BLOCK.defaultBlockState(), Blocks.DIAMOND_BLOCK.defaultBlockState(),
                Blocks.REDSTONE_BLOCK.defaultBlockState(), Blocks.LAPIS_BLOCK.defaultBlockState(), Blocks.GOLD_BLOCK.defaultBlockState(),
                Blocks.AMETHYST_BLOCK.defaultBlockState(), Blocks.COPPER_BLOCK.defaultBlockState()};
        box(pose, buffer, 0, 2.6F, z + 0.12F, 1.7F, 1.7F, 0.1F, Blocks.BLACK_CONCRETE.defaultBlockState());
        box(pose, buffer, 0, 2.85F, z, 1.2F, 1.2F, 0.12F, symbols[Math.floorMod(digit - 1, symbols.length)]);
    }

    /** Блок произвольных размеров: x и z по центру, y по низу. */
    private void box(PoseStack pose, MultiBufferSource buffer, float x, float y, float z, float sx, float sy, float sz, BlockState state) {
        pose.pushPose();
        pose.translate(x - sx / 2, y, z - sz / 2);
        pose.scale(sx, sy, sz);
        blocks.renderSingleBlock(state, pose, buffer, 0xF000F0, OverlayTexture.NO_OVERLAY);
        pose.popPose();
    }

    private void structure(PoseStack pose, MultiBufferSource buffer, float sink) {
        for (Piece p : SHRINE) {
            if (p.y() + sink < 0) continue; // ещё под полом
            pose.pushPose();
            pose.translate(p.x() - 0.5, p.y() + sink, p.z() - 0.5);
            blocks.renderSingleBlock(p.state(), pose, buffer, 0xF000F0, OverlayTexture.NO_OVERLAY);
            pose.popPose();
        }
    }

    private void puddle(DomainEntity domain, float age, PoseStack pose, MultiBufferSource buffer) {
        float appear = Math.min(1, age / 20F);
        float radius = domain.radius() - 1;
        VertexConsumer c = buffer.getBuffer(BoltRenderType.SHELL);
        Matrix4f m = pose.last().pose();
        disc(c, m, radius * appear, 0.02F, 0.22F, 0.0F, 0.02F, 0.72F * appear);

        // отражение святилища: тёмный перевёрнутый силуэт, растянутый по поверхности воды
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-domain.facing()));
        pose.translate(0, 0.035, -(radius - 5));
        Matrix4f mm = pose.last().pose();
        for (Piece p : SHRINE) {
            if (p.z() < 0 && p.y() < 4) continue;
            float wave = Mth.sin(age * 0.12F + p.y() * 1.3F) * 0.12F;
            float z = 2.5F + p.y() * 0.75F;
            quad(c, mm, p.x() - 0.5F + wave, z, p.x() + 0.5F + wave, z + 0.75F, p.y() * 0.001F,
                    0.02F, 0.0F, 0.0F, 0.4F * appear);
        }
        pose.popPose();

        for (int i = 0; i < 6; i++) { // круги на воде
            float phase = (age * 0.02F + i / 6F) % 1F;
            float ox = Mth.sin(i * 2.4F) * radius * 0.5F, oz = Mth.cos(i * 4.1F) * radius * 0.5F;
            pose.pushPose();
            pose.translate(ox, 0, oz);
            annulus(c, pose.last().pose(), 0.3F + phase * 2.5F, 0.12F, 0.05F, 1.0F, 0.45F, 0.45F, 0.35F * (1 - phase) * appear);
            pose.popPose();
        }
    }

    private static void vertex(VertexConsumer c, Matrix4f m, float x, float y, float z, float r, float g, float b, float a) {
        c.vertex(m, x, y, z).color(r, g, b, a).endVertex();
    }

    private static void quad(VertexConsumer c, Matrix4f m, float x0, float z0, float x1, float z1, float y,
                             float r, float g, float b, float a) {
        vertex(c, m, x0, y, z0, r, g, b, a);
        vertex(c, m, x1, y, z0, r, g, b, a);
        vertex(c, m, x1, y, z1, r, g, b, a);
        vertex(c, m, x0, y, z1, r, g, b, a);
    }

    private static void annulus(VertexConsumer c, Matrix4f m, float radius, float width, float y,
                                float r, float g, float b, float a) {
        float inner = Math.max(0, radius - width);
        for (int i = 0; i < 64; i++) {
            float t0 = Mth.TWO_PI * i / 64, t1 = Mth.TWO_PI * (i + 1) / 64;
            vertex(c, m, Mth.cos(t0) * radius, y, Mth.sin(t0) * radius, r, g, b, a);
            vertex(c, m, Mth.cos(t1) * radius, y, Mth.sin(t1) * radius, r, g, b, a);
            vertex(c, m, Mth.cos(t1) * inner, y, Mth.sin(t1) * inner, r, g, b, 0);
            vertex(c, m, Mth.cos(t0) * inner, y, Mth.sin(t0) * inner, r, g, b, 0);
        }
    }

    private static void disc(VertexConsumer c, Matrix4f m, float radius, float y, float r, float g, float b, float a) {
        for (int i = 0; i < 64; i++) {
            float t0 = Mth.TWO_PI * i / 64, t1 = Mth.TWO_PI * (i + 1) / 64;
            vertex(c, m, 0, y, 0, r, g, b, a);
            vertex(c, m, Mth.cos(t0) * radius, y, Mth.sin(t0) * radius, r, g, b, a);
            vertex(c, m, Mth.cos(t1) * radius, y, Mth.sin(t1) * radius, r, g, b, a);
            vertex(c, m, 0, y, 0, r, g, b, a);
        }
    }

    @Override
    public ResourceLocation getTextureLocation(DomainEntity entity) { return TextureAtlas.LOCATION_BLOCKS; }
}

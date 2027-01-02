package dev.cursedarts.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BiomeColors;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.client.extensions.common.IClientFluidTypeExtensions;
import dev.cursedarts.entity.ShikigamiEntity;
import dev.cursedarts.entity.WaveEntity;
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

/** Вода и сикигами Disaster Tides из обычных блоков. */
final class WaterRenderers {
    private static final int BRIGHT = 0xF000F0;

    private static void block(BlockRenderDispatcher blocks, PoseStack pose, MultiBufferSource buffer, Block block, int light,
                              float x, float y, float z, float sx, float sy, float sz) {
        pose.pushPose();
        pose.translate(x - sx / 2, y, z - sz / 2);
        pose.scale(sx, sy, sz);
        blocks.renderSingleBlock(block.defaultBlockState(), pose, buffer, light, OverlayTexture.NO_OVERLAY);
        pose.popPose();
    }

    static final class Shikigami extends EntityRenderer<ShikigamiEntity> {
        private final BlockRenderDispatcher blocks;

        Shikigami(EntityRendererProvider.Context context) {
            super(context);
            blocks = context.getBlockRenderDispatcher();
        }

        @Override
        public void render(ShikigamiEntity fish, float yaw, float partial, PoseStack pose, MultiBufferSource buffer, int light) {
            float age = fish.tickCount + partial;
            float wag = Mth.sin(age * 1.4F);
            pose.pushPose();
            pose.mulPose(Axis.YP.rotationDegrees(-fish.getYRot())); // +z смотрит вперёд
            pose.mulPose(Axis.XP.rotationDegrees(fish.getXRot()));
            block(blocks, pose, buffer, Blocks.PRISMARINE_BRICKS, BRIGHT, 0, -0.13F, 0.05F, 0.24F, 0.26F, 0.42F);
            block(blocks, pose, buffer, Blocks.DARK_PRISMARINE, BRIGHT, 0, -0.1F, 0.33F, 0.2F, 0.08F, 0.18F); // верхняя челюсть
            block(blocks, pose, buffer, Blocks.QUARTZ_BLOCK, BRIGHT, 0, -0.14F, 0.34F, 0.17F, 0.04F, 0.14F); // зубы
            block(blocks, pose, buffer, Blocks.SEA_LANTERN, BRIGHT, 0.11F, 0, 0.19F, 0.05F, 0.06F, 0.06F);
            block(blocks, pose, buffer, Blocks.SEA_LANTERN, BRIGHT, -0.11F, 0, 0.19F, 0.05F, 0.06F, 0.06F);
            block(blocks, pose, buffer, Blocks.DARK_PRISMARINE, BRIGHT, 0, 0.11F, 0, 0.05F, 0.14F, 0.18F); // спинной плавник
            pose.translate(0, 0, -0.16F);
            pose.mulPose(Axis.YP.rotationDegrees(wag * 30));
            block(blocks, pose, buffer, Blocks.PRISMARINE, BRIGHT, 0, -0.08F, -0.1F, 0.12F, 0.16F, 0.2F);
            block(blocks, pose, buffer, Blocks.DARK_PRISMARINE, BRIGHT, 0, -0.15F, -0.25F, 0.05F, 0.3F, 0.12F);
            pose.popPose();
        }

        @Override
        public ResourceLocation getTextureLocation(ShikigamiEntity fish) { return TextureAtlas.LOCATION_BLOCKS; }
    }

    static final class Wave extends EntityRenderer<WaveEntity> {
        private final BlockRenderDispatcher blocks;

        Wave(EntityRendererProvider.Context context) {
            super(context);
            blocks = context.getBlockRenderDispatcher();
        }

        @Override
        public void render(WaveEntity wave, float yaw, float partial, PoseStack pose, MultiBufferSource buffer, int light) {
            float age = wave.tickCount + partial;
            float grow = Math.min(1, age / 3F) * Math.min(1, Math.max(0, (WaveEntity.LIFE + 1 - age) / 4F));
            if (grow <= 0.05F) return;
            pose.pushPose();
            pose.mulPose(Axis.YP.rotationDegrees(-wave.getYRot()));
            pose.translate(0, 0, age * 0.5F);
            water(wave, pose, buffer, age, grow, light);
            pose.popPose();
        }

        /** Одно тело воды с настоящей анимированной текстурой: рисуются только наружные грани. */
        private static void water(WaveEntity wave, PoseStack pose, MultiBufferSource buffer, float age, float grow, int light) {
            var fluid = IClientFluidTypeExtensions.of(Fluids.WATER);
            TextureAtlasSprite sprite = Minecraft.getInstance().getTextureAtlas(TextureAtlas.LOCATION_BLOCKS).apply(fluid.getStillTexture());
            int color = BiomeColors.getAverageWaterColor(wave.level(), wave.blockPosition());
            VertexConsumer c = buffer.getBuffer(RenderType.entityTranslucentCull(TextureAtlas.LOCATION_BLOCKS));
            float[] depth = {-1.25F, -0.55F, 0.15F, 0.6F, 0.95F};
            float[] profile = {0.35F, 0.75F, 1.0F, 0.8F}; // задний скат, тело, гребень, завиток
            int width = 7;
            float[][] h = new float[width][4];
            for (int i = 0; i < width; i++) {
                float top = (2.3F - Math.abs(i - 3) * 0.2F + Mth.sin(age * 1.1F + i * 1.9F) * 0.3F) * grow;
                for (int j = 0; j < 4; j++) h[i][j] = top * profile[j];
            }
            for (int i = 0; i < width; i++) {
                float x0 = (i - 3.5F) * 0.72F, x1 = x0 + 0.72F;
                for (int j = 0; j < 4; j++) {
                    float z0 = depth[j], z1 = depth[j + 1], top = h[i][j];
                    boolean foam = j >= 2;
                    int tint = foam && j == 3 ? 0xE8F4FF : color;
                    // верх
                    quad(c, pose, sprite, tint, light, 0, 1, 0, x0, top, z0, x0, top, z1, x1, top, z1, x1, top, z0, x1 - x0, z1 - z0);
                    // грани только там, где сосед ниже
                    float back = j == 0 ? 0 : h[i][j - 1], front = j == 3 ? 0 : h[i][j + 1];
                    float left = i == 0 ? 0 : h[i - 1][j], right = i == width - 1 ? 0 : h[i + 1][j];
                    if (back < top) quad(c, pose, sprite, color, light, 0, 0, -1, x0, top, z0, x1, top, z0, x1, back, z0, x0, back, z0, x1 - x0, top - back);
                    if (front < top) quad(c, pose, sprite, color, light, 0, 0, 1, x1, top, z1, x0, top, z1, x0, front, z1, x1, front, z1, x1 - x0, top - front);
                    if (left < top) quad(c, pose, sprite, color, light, -1, 0, 0, x0, top, z1, x0, top, z0, x0, left, z0, x0, left, z1, z1 - z0, top - left);
                    if (right < top) quad(c, pose, sprite, color, light, 1, 0, 0, x1, top, z0, x1, top, z1, x1, right, z1, x1, right, z0, z1 - z0, top - right);
                }
            }
        }

        private static void quad(VertexConsumer c, PoseStack pose, TextureAtlasSprite sprite, int color, int light, float nx, float ny, float nz,
                                 float ax, float ay, float az, float bx, float by, float bz, float cx, float cy, float cz,
                                 float dx, float dy, float dz, float w, float h) {
            float u0 = sprite.getU(0), v0 = sprite.getV(0);
            float u1 = sprite.getU(16 * Math.min(1, w)), v1 = sprite.getV(16 * Math.min(1, h / 2));
            float r = (color >> 16 & 255) / 255F, g = (color >> 8 & 255) / 255F, b = (color & 255) / 255F;
            float[][] v = {{ax, ay, az, u0, v0}, {bx, by, bz, u1, v0}, {cx, cy, cz, u1, v1}, {dx, dy, dz, u0, v1}};
            var last = pose.last();
            for (float[] p : v) {
                c.vertex(last.pose(), p[0], p[1], p[2]).color(r, g, b, 0.85F).uv(p[3], p[4])
                        .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(last.normal(), nx, ny, nz).endVertex();
            }
        }

        @Override
        public ResourceLocation getTextureLocation(WaveEntity wave) { return TextureAtlas.LOCATION_BLOCKS; }
    }
}

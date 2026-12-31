package dev.cursedarts.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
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
            for (int i = 0; i < 7; i++) {
                float x = (i - 3) * 0.72F;
                float h = (2.3F - Math.abs(i - 3) * 0.2F + Mth.sin(age * 1.1F + i * 1.9F) * 0.3F) * grow;
                block(blocks, pose, buffer, Blocks.BLUE_STAINED_GLASS, light, x, 0, -0.2F, 0.72F, h * 0.75F, 0.8F);
                block(blocks, pose, buffer, Blocks.LIGHT_BLUE_STAINED_GLASS, light, x, 0, 0.35F, 0.7F, h, 0.45F);
                block(blocks, pose, buffer, Blocks.WHITE_STAINED_GLASS, light, x, h - 0.1F, 0.6F, 0.7F, 0.28F * grow, 0.5F);
                block(blocks, pose, buffer, Blocks.BLUE_STAINED_GLASS, light, x, 0, -0.9F, 0.7F, h * 0.35F, 0.7F);
            }
            pose.popPose();
        }

        @Override
        public ResourceLocation getTextureLocation(WaveEntity wave) { return TextureAtlas.LOCATION_BLOCKS; }
    }
}

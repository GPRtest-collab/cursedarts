package dev.cursedarts.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.cursedarts.entity.EmberEntity;
import dev.cursedarts.entity.MeteorEntity;
import dev.cursedarts.entity.VolcanoEntity;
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

import java.util.ArrayList;
import java.util.List;

/** Огонь Disaster Flames из обычных блоков. */
final class FlameRenderers {
    private static final int BRIGHT = 0xF000F0;

    private static void block(BlockRenderDispatcher blocks, PoseStack pose, MultiBufferSource buffer, Block block,
                              float x, float y, float z, float sx, float sy, float sz) {
        pose.pushPose();
        pose.translate(x - sx / 2, y, z - sz / 2);
        pose.scale(sx, sy, sz);
        blocks.renderSingleBlock(block.defaultBlockState(), pose, buffer, BRIGHT, OverlayTexture.NO_OVERLAY);
        pose.popPose();
    }

    static final class Ember extends EntityRenderer<EmberEntity> {
        private final BlockRenderDispatcher blocks;

        Ember(EntityRendererProvider.Context context) {
            super(context);
            blocks = context.getBlockRenderDispatcher();
        }

        @Override
        public void render(EmberEntity ember, float yaw, float partial, PoseStack pose, MultiBufferSource buffer, int light) {
            float age = ember.tickCount + partial;
            pose.pushPose();
            pose.mulPose(Axis.YP.rotationDegrees(age * 29));
            if (ember.drop()) { // капля лавы из жерла
                block(blocks, pose, buffer, Blocks.MAGMA_BLOCK, 0, 0, 0, 0.22F, 0.22F, 0.22F);
                pose.popPose();
                return;
            }
            block(blocks, pose, buffer, Blocks.SHROOMLIGHT, 0, 0, 0, 0.14F, 0.11F, 0.18F);
            float flap = Mth.sin(age * 2.2F) * 0.04F; // крылышки
            block(blocks, pose, buffer, Blocks.MAGMA_BLOCK, 0.11F, 0.08F + flap, 0, 0.09F, 0.02F, 0.1F);
            block(blocks, pose, buffer, Blocks.MAGMA_BLOCK, -0.11F, 0.08F + flap, 0, 0.09F, 0.02F, 0.1F);
            pose.popPose();
        }

        @Override
        public ResourceLocation getTextureLocation(EmberEntity ember) { return TextureAtlas.LOCATION_BLOCKS; }
    }

    static final class Volcano extends EntityRenderer<VolcanoEntity> {
        private final BlockRenderDispatcher blocks;

        Volcano(EntityRendererProvider.Context context) {
            super(context);
            blocks = context.getBlockRenderDispatcher();
        }

        @Override
        public void render(VolcanoEntity volcano, float yaw, float partial, PoseStack pose, MultiBufferSource buffer, int light) {
            float age = volcano.tickCount + partial;
            float out = Math.min(1, age / 3F); // выскакивает за три тика
            float jolt = age >= 3 && age < 7 ? Mth.sin((age - 3) / 4F * Mth.PI) * 0.18F : 0;
            pose.pushPose();
            pose.mulPose(volcano.face().getRotation()); // ось Y смотрит от поверхности
            pose.translate(0, (out - 1) * 0.75F + jolt, 0);
            block(blocks, pose, buffer, Blocks.BASALT, 0, 0, 0, 1.4F, 0.25F, 1.4F);
            block(blocks, pose, buffer, Blocks.BLACKSTONE, 0, 0.25F, 0, 1.0F, 0.25F, 1.0F);
            block(blocks, pose, buffer, Blocks.BASALT, 0, 0.5F, 0, 0.7F, 0.2F, 0.7F);
            block(blocks, pose, buffer, Blocks.MAGMA_BLOCK, 0, 0.7F, 0, 0.45F, 0.06F + Mth.sin(age * 0.5F) * 0.02F, 0.45F);
            pose.popPose();
        }

        @Override
        public ResourceLocation getTextureLocation(VolcanoEntity volcano) { return TextureAtlas.LOCATION_BLOCKS; }
    }

    static final class Meteor extends EntityRenderer<MeteorEntity> {
        private record Cube(int x, int y, int z, Block block) {}
        private static final List<Cube> SPHERE = sphere();
        private final BlockRenderDispatcher blocks;

        Meteor(EntityRendererProvider.Context context) {
            super(context);
            blocks = context.getBlockRenderDispatcher();
        }

        private static List<Cube> sphere() {
            List<Cube> list = new ArrayList<>();
            for (int x = -4; x <= 4; x++) for (int y = -4; y <= 4; y++) for (int z = -4; z <= 4; z++) {
                double d = Math.sqrt(x * x + y * y + z * z);
                if (d > 4.3 || d < 3.3) continue;
                int hash = Math.floorMod(x * 31 + y * 57 + z * 13 + x * y * z, 7);
                list.add(new Cube(x, y, z, hash == 0 ? Blocks.BLACKSTONE : hash == 1 ? Blocks.BASALT : Blocks.MAGMA_BLOCK));
            }
            return list;
        }

        @Override
        public void render(MeteorEntity meteor, float yaw, float partial, PoseStack pose, MultiBufferSource buffer, int light) {
            float age = meteor.tickCount + partial;
            float size = meteor.falling() ? 0.9F : 0.9F * Math.min(1, 0.1F + age / MeteorEntity.CAST_TICKS);
            pose.pushPose();
            pose.mulPose(Axis.YP.rotationDegrees(age * 3));
            pose.mulPose(Axis.XP.rotationDegrees(age * 2));
            pose.scale(size, size, size);
            for (Cube c : SPHERE) {
                pose.pushPose();
                pose.translate(c.x() - 0.5F, c.y() - 0.5F, c.z() - 0.5F);
                blocks.renderSingleBlock(c.block().defaultBlockState(), pose, buffer, BRIGHT, OverlayTexture.NO_OVERLAY);
                pose.popPose();
            }
            pose.popPose();
        }

        @Override
        public boolean shouldRender(MeteorEntity meteor, net.minecraft.client.renderer.culling.Frustum frustum, double x, double y, double z) {
            return true;
        }

        @Override
        public ResourceLocation getTextureLocation(MeteorEntity meteor) { return TextureAtlas.LOCATION_BLOCKS; }
    }
}

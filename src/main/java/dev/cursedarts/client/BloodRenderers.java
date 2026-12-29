package dev.cursedarts.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.cursedarts.entity.BloodBeamEntity;
import dev.cursedarts.entity.BloodDiscEntity;
import dev.cursedarts.entity.BloodOrbEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/** Кровь в стиле Minecraft: светящийся редстоун кубиком, диском и лучом. */
final class BloodRenderers {
    private static void redstone(BlockRenderDispatcher blocks, PoseStack pose, MultiBufferSource buffer, float sx, float sy, float sz) {
        pose.pushPose();
        pose.scale(sx, sy, sz);
        pose.translate(-0.5, -0.5, -0.5);
        blocks.renderSingleBlock(Blocks.REDSTONE_BLOCK.defaultBlockState(), pose, buffer, 0xF000F0, OverlayTexture.NO_OVERLAY);
        pose.popPose();
    }

    static final class Orb extends EntityRenderer<BloodOrbEntity> {
        private final BlockRenderDispatcher blocks;

        Orb(EntityRendererProvider.Context context) {
            super(context);
            blocks = context.getBlockRenderDispatcher();
        }

        @Override
        public void render(BloodOrbEntity orb, float yaw, float partial, PoseStack pose, MultiBufferSource buffer, int light) {
            float age = orb.tickCount + partial;
            float size = 0.24F + Mth.sin(age * 0.3F) * 0.02F;
            pose.pushPose();
            pose.translate(0, 0.15, 0);
            pose.mulPose(Axis.YP.rotationDegrees(age * 11));
            pose.mulPose(Axis.XP.rotationDegrees(age * 7));
            redstone(blocks, pose, buffer, size, size, size);
            pose.popPose();
        }

        @Override
        public ResourceLocation getTextureLocation(BloodOrbEntity orb) { return TextureAtlas.LOCATION_BLOCKS; }
    }

    static final class Disc extends EntityRenderer<BloodDiscEntity> {
        private final BlockRenderDispatcher blocks;

        Disc(EntityRendererProvider.Context context) {
            super(context);
            blocks = context.getBlockRenderDispatcher();
        }

        @Override
        public void render(BloodDiscEntity disc, float yaw, float partial, PoseStack pose, MultiBufferSource buffer, int light) {
            float spin = (disc.tickCount + partial) * 47;
            pose.pushPose();
            pose.translate(0, 0.3, 0);
            pose.mulPose(Axis.YP.rotationDegrees(spin));
            redstone(blocks, pose, buffer, 1.0F, 0.12F, 1.0F);
            pose.mulPose(Axis.YP.rotationDegrees(45));
            redstone(blocks, pose, buffer, 1.0F, 0.1F, 1.0F);
            pose.popPose();
        }

        @Override
        public ResourceLocation getTextureLocation(BloodDiscEntity disc) { return TextureAtlas.LOCATION_BLOCKS; }
    }

    static final class Beam extends EntityRenderer<BloodBeamEntity> {
        Beam(EntityRendererProvider.Context context) { super(context); }

        @Override
        public void render(BloodBeamEntity beam, float yaw, float partial, PoseStack pose, MultiBufferSource buffer, int light) {
            Entity owner = beam.owner();
            float length = beam.length();
            if (owner == null || length <= 0) return;
            // направление берём у владельца каждый кадр, чтобы струя поворачивалась плавно
            Vec3 look = owner.getViewVector(partial);
            Vec3 from = BloodBeamEntity.start(owner, owner.getEyePosition(partial), look)
                    .subtract(beam.getPosition(partial));
            Vec3 side = look.cross(new Vec3(0, 1, 0));
            if (side.lengthSqr() < 1.0E-4) side = new Vec3(1, 0, 0);
            side = side.normalize();
            Vec3 up = side.cross(look).normalize();
            float age = beam.tickCount + partial;
            double width = beam.stream() ? 0.07 + Mth.sin(age * 1.9F) * 0.012 : 0.14 * Math.max(0.2, 1 - age / 7);
            VertexConsumer c = buffer.getBuffer(BoltRenderType.SHELL);
            Matrix4f m = pose.last().pose();
            Vec3 to = from.add(look.scale(length));
            prism(c, m, from, to, side.scale(width), up.scale(width), 0.55F, 0.0F, 0.03F, 0.9F);
            prism(c, m, from, to, side.scale(width * 0.45), up.scale(width * 0.45), 1.0F, 0.15F, 0.18F, 1.0F);
        }

        private static void prism(VertexConsumer c, Matrix4f m, Vec3 from, Vec3 to, Vec3 side, Vec3 up,
                                  float r, float g, float b, float a) {
            Vec3[] ring = {side.add(up), up.subtract(side), side.add(up).scale(-1), side.subtract(up)};
            for (int i = 0; i < 4; i++) {
                Vec3 p = ring[i], q = ring[(i + 1) % 4];
                vertex(c, m, from.add(p), r, g, b, a);
                vertex(c, m, from.add(q), r, g, b, a);
                vertex(c, m, to.add(q), r, g, b, a);
                vertex(c, m, to.add(p), r, g, b, a);
            }
        }

        private static void vertex(VertexConsumer c, Matrix4f m, Vec3 v, float r, float g, float b, float a) {
            c.vertex(m, (float) v.x, (float) v.y, (float) v.z).color(r, g, b, a).endVertex();
        }

        @Override
        public ResourceLocation getTextureLocation(BloodBeamEntity beam) { return TextureAtlas.LOCATION_BLOCKS; }
    }
}

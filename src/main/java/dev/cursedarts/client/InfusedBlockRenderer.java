package dev.cursedarts.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.cursedarts.entity.InfusedBlockEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;

final class InfusedBlockRenderer extends EntityRenderer<InfusedBlockEntity> {
    private final BlockRenderDispatcher blocks;

    InfusedBlockRenderer(EntityRendererProvider.Context context) {
        super(context);
        blocks = context.getBlockRenderDispatcher();
    }

    @Override
    public void render(InfusedBlockEntity entity, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffer, int light) {
        float spin = (entity.tickCount + partialTick) * 25;
        pose.pushPose();
        pose.translate(0, 0.2, 0);
        pose.mulPose(Axis.YP.rotationDegrees(spin));
        pose.mulPose(Axis.XP.rotationDegrees(spin * 0.7F));
        pose.scale(0.4F, 0.4F, 0.4F);
        pose.translate(-0.5, -0.5, -0.5);
        blocks.renderSingleBlock(entity.getBlockState(), pose, buffer, light, OverlayTexture.NO_OVERLAY);
        pose.popPose();
        super.render(entity, yaw, partialTick, pose, buffer, light);
    }

    @Override
    public ResourceLocation getTextureLocation(InfusedBlockEntity entity) { return TextureAtlas.LOCATION_BLOCKS; }
}

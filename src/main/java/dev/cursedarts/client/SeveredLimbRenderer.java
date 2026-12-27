package dev.cursedarts.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.cursedarts.entity.SeveredLimbEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.resources.ResourceLocation;

/** Конечность из модели игрока с его же скином, лежащая на земле. */
final class SeveredLimbRenderer extends EntityRenderer<SeveredLimbEntity> {
    private static final String[][] PARTS = {{"right_arm", "right_sleeve"}, {"left_arm", "left_sleeve"},
            {"right_leg", "right_pants"}, {"left_leg", "left_pants"}};
    private final ModelPart wide, slim;

    SeveredLimbRenderer(EntityRendererProvider.Context context) {
        super(context);
        wide = context.bakeLayer(ModelLayers.PLAYER);
        slim = context.bakeLayer(ModelLayers.PLAYER_SLIM);
    }

    @Override
    public ResourceLocation getTextureLocation(SeveredLimbEntity limb) {
        var level = Minecraft.getInstance().level;
        if (level != null && level.getPlayerByUUID(limb.owner()) instanceof AbstractClientPlayer p) return p.getSkinTextureLocation();
        return DefaultPlayerSkin.getDefaultSkin(limb.owner());
    }

    @Override
    public void render(SeveredLimbEntity limb, float yaw, float partial, PoseStack pose, MultiBufferSource buffer, int light) {
        var level = Minecraft.getInstance().level;
        boolean thin = level != null && level.getPlayerByUUID(limb.owner()) instanceof AbstractClientPlayer p
                && "slim".equals(p.getModelName());
        ModelPart root = thin ? slim : wide;
        VertexConsumer c = buffer.getBuffer(RenderType.entityCutoutNoCull(getTextureLocation(limb)));
        pose.pushPose();
        pose.translate(0, 2.2 / 16, 0);
        pose.mulPose(Axis.YP.rotationDegrees(limb.getYRot()));
        pose.mulPose(Axis.XP.rotationDegrees(90)); // кладём набок
        pose.translate(0, -5.0 / 16, 0);
        for (String name : PARTS[Math.floorMod(limb.limb(), 4)]) {
            ModelPart part = root.getChild(name);
            part.setPos(0, 0, 0);
            part.setRotation(0, 0, 0);
            part.render(pose, c, light, OverlayTexture.NO_OVERLAY);
        }
        pose.popPose();
        super.render(limb, yaw, partial, pose, buffer, light);
    }
}

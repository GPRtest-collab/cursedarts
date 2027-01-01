package dev.cursedarts.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.cursedarts.CursedArts;
import dev.cursedarts.core.Weapons;
import dev.cursedarts.net.Net;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.item.TridentItem;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.List;

/** Та же оболочка CE, что и на конечностях, но вокруг напитанного оружия. */
@Mod.EventBusSubscriber(modid = CursedArts.MODID, value = Dist.CLIENT)
public final class WeaponAura {
    /** Заряд напитанного предмета в этой руке (правой или левой) или 0. */
    private static int charge(AbstractClientPlayer player, Net.Visual v, boolean right) {
        boolean main = right == (player.getMainArm() == HumanoidArm.RIGHT);
        return main ? v.weaponMain() : v.weaponOff();
    }

    private static ItemStack stack(AbstractClientPlayer player, boolean right) {
        boolean main = right == (player.getMainArm() == HumanoidArm.RIGHT);
        return main ? player.getMainHandItem() : player.getOffhandItem();
    }

    /** В этой руке напитанный предмет: шлейф за такой рукой не тянется. */
    static boolean holds(AbstractClientPlayer player, Net.Visual v, boolean right) {
        return charge(player, v, right) > 0 && Weapons.imbuable(stack(player, right));
    }

    static final class Layer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
        Layer(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent) {
            super(parent);
        }

        @Override
        public void render(PoseStack pose, MultiBufferSource buffer, int light, AbstractClientPlayer player, float limbSwing,
                           float limbSwingAmount, float partialTick, float ageInTicks, float netHeadYaw, float headPitch) {
            Net.Visual v = ClientHandler.VISUALS.get(player.getId());
            if (v == null || player.isInvisible()) return;
            float time = player.level().getGameTime() % 100000 + partialTick;
            for (boolean right : new boolean[]{true, false}) {
                int charge = charge(player, v, right);
                ItemStack stack = stack(player, right);
                if (charge <= 0 || !Weapons.imbuable(stack)) continue;
                // те же преобразования, что у ванильной отрисовки предмета в руке
                pose.pushPose();
                getParentModel().translateToHand(right ? HumanoidArm.RIGHT : HumanoidArm.LEFT, pose);
                pose.mulPose(Axis.XP.rotationDegrees(-90));
                pose.mulPose(Axis.YP.rotationDegrees(180));
                pose.translate((right ? 1 : -1) / 16F, 0.125F, -0.625F);
                around(pose, buffer, player, stack, right ? ItemDisplayContext.THIRD_PERSON_RIGHT_HAND
                        : ItemDisplayContext.THIRD_PERSON_LEFT_HAND, !right, v.color(), charge / 100F, time);
                pose.popPose();
            }
        }
    }

    /** Оболочка на оружии от первого лица. */
    @SubscribeEvent
    public static void firstPerson(RenderHandEvent event) {
        var player = Minecraft.getInstance().player;
        if (player == null) return;
        Net.Visual v = ClientHandler.VISUALS.get(player.getId());
        if (v == null || player.isInvisible() || player.isScoping()) return;
        boolean main = event.getHand() == InteractionHand.MAIN_HAND;
        boolean right = main == (player.getMainArm() == HumanoidArm.RIGHT);
        int charge = main ? v.weaponMain() : v.weaponOff();
        ItemStack stack = event.getItemStack();
        if (charge <= 0 || !Weapons.imbuable(stack)) return;

        int side = right ? 1 : -1;
        float equip = event.getEquipProgress(), swing = event.getSwingProgress();
        boolean using = player.isUsingItem() && player.getUsedItemHand() == event.getHand();
        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        // повторяем положение предмета из ItemInHandRenderer
        if (!using) {
            pose.translate(side * -0.4F * Mth.sin(Mth.sqrt(swing) * Mth.PI),
                    0.2F * Mth.sin(Mth.sqrt(swing) * Mth.TWO_PI), -0.2F * Mth.sin(swing * Mth.PI));
        }
        pose.translate(side * 0.56F, -0.52F - equip * 0.6F, -0.72F);
        if (!using) {
            float first = Mth.sin(swing * swing * Mth.PI), second = Mth.sin(Mth.sqrt(swing) * Mth.PI);
            pose.mulPose(Axis.YP.rotationDegrees(side * (45 - first * 20)));
            pose.mulPose(Axis.ZP.rotationDegrees(side * second * -20));
            pose.mulPose(Axis.XP.rotationDegrees(second * -80));
            pose.mulPose(Axis.YP.rotationDegrees(side * -45));
        }
        around(pose, event.getMultiBufferSource(), player, stack, right ? ItemDisplayContext.FIRST_PERSON_RIGHT_HAND
                : ItemDisplayContext.FIRST_PERSON_LEFT_HAND, !right, v.color(), charge / 100F, player.tickCount + event.getPartialTick());
        pose.popPose();
    }

    private static void around(PoseStack pose, MultiBufferSource buffer, AbstractClientPlayer player, ItemStack stack,
                               ItemDisplayContext context, boolean leftHand, int color, float strength, float time) {
        pose.pushPose();
        BakedModel model = Minecraft.getInstance().getItemRenderer().getModel(stack, player.level(), player, player.getId());
        model.applyTransform(context, pose, leftHand);
        pose.translate(-0.5F, -0.5F, -0.5F);
        VertexConsumer c = buffer.getBuffer(BoltRenderType.SHELL);
        if (stack.getItem() instanceof ShieldItem) {
            pose.scale(1, -1, -1);
            box(c, pose, -6, -11, -2, 6, 11, -1, color, strength, time);
        } else {
            // оболочка повторяет форму предмета: внутренний слой плотнее, внешний шире и прозрачнее
            float pulse = Mth.sin(time * 0.9F) * 0.04F;
            boolean trident = stack.getItem() instanceof TridentItem;
            if (trident) pose.scale(1, -1, -1);
            for (int layer = 0; layer < 2; layer++) {
                int grow = layer == 0 ? 1 : 3;
                float alpha = layer == 0 ? 0.22F + 0.28F * strength + pulse : 0.08F + 0.14F * strength - pulse;
                List<float[]> quads = trident ? ShellMesh.trident(grow) : ShellMesh.sprite(model.getParticleIcon().contents().name(), grow);
                emit(c, pose, quads, color, alpha);
            }
        }
        pose.popPose();
    }

    private static void emit(VertexConsumer c, PoseStack pose, List<float[]> quads, int color, float alpha) {
        float r = (color >> 16 & 255) / 255F, g = (color >> 8 & 255) / 255F, b = (color & 255) / 255F;
        var m = pose.last().pose();
        for (float[] q : quads) {
            for (int i = 0; i < 12; i += 3) c.vertex(m, q[i] / 16, q[i + 1] / 16, q[i + 2] / 16).color(r, g, b, alpha).endVertex();
        }
    }

    /** Два пульсирующих слоя вокруг коробки, с теми же размерами и прозрачностью, что у рук и ног. */
    private static void box(VertexConsumer c, PoseStack pose, float x0, float y0, float z0, float x1, float y1, float z1,
                            int color, float strength, float time) {
        float pulse = Mth.sin(time * 0.9F) * 0.15F;
        var m = pose.last().pose();
        float a = 0.35F + pulse;
        Aura.shell(c, m, x0 - a, y0 - a, z0 - a, x1 + a, y1 + a, z1 + a, color, 0.22F + 0.28F * strength);
        float o = 0.9F - pulse;
        Aura.shell(c, m, x0 - o, y0 - o, z0 - o, x1 + o, y1 + o, z1 + o, color, 0.08F + 0.14F * strength);
    }
}

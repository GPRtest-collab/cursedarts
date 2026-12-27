package dev.cursedarts.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.cursedarts.CursedArts;
import dev.cursedarts.core.BodyPart;
import dev.cursedarts.net.Net;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = CursedArts.MODID, value = Dist.CLIENT)
public final class ClientEvents {
    private static final int[] LAST = new int[BodyPart.values().length];

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        if (ClientHandler.shakeTicks > 0) ClientHandler.shakeTicks--;
        if (ClientHandler.pendingSettings != null && mc.screen == null) {
            mc.setScreen(new SettingsScreen(ClientHandler.pendingSettings));
            ClientHandler.pendingSettings = null;
        }

        boolean sneaking = mc.player.isShiftKeyDown();
        KeyMapping[] charge = {ClientSetup.RIGHT, ClientSetup.LEFT, ClientSetup.LEGS};
        for (int i = 0; i < charge.length; i++) {
            int mode = charge[i].isDown() ? (sneaking ? -1 : 1) : 0;
            if (mode != LAST[i]) {
                LAST[i] = mode;
                Net.toServer(new Net.Charge(i, mode));
            }
        }
        while (ClientSetup.CYCLE.consumeClick()) Net.toServer(new Net.Action(Net.CYCLE, sneaking));
        while (ClientSetup.DOMAIN.consumeClick()) Net.toServer(new Net.Action(Net.DOMAIN, sneaking));
        while (ClientSetup.LEAP.consumeClick()) Net.toServer(new Net.Action(Net.LEAP, sneaking));
        while (ClientSetup.TECHNIQUE.consumeClick()) Net.toServer(new Net.Action(Net.TECHNIQUE, sneaking));
        while (ClientSetup.GRAB.consumeClick()) Net.toServer(new Net.Action(Net.GRAB_THROW, sneaking));
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut e) {
        java.util.Arrays.fill(LAST, 0);
        ClientHandler.HELD.clear();
        ClientHandler.VISUALS.clear();
        ClientHandler.pendingSettings = null;
        Aura.clear();
        ClientHandler.shakeTicks = 0;
    }

    @SubscribeEvent
    public static void camera(ViewportEvent.ComputeCameraAngles e) {
        if (ClientHandler.shakeTicks <= 0) return;
        float t = ClientHandler.shakeTicks - (float) e.getPartialTick();
        float amp = ClientHandler.shakeStrength * Math.max(0, t) / 14F * 4F;
        e.setRoll(e.getRoll() + (float) Math.sin(t * 2.7) * amp);
        e.setPitch(e.getPitch() + (float) Math.cos(t * 3.9) * amp * 0.6F);
    }

    /** Блок в руке от первого лица. */
    @SubscribeEvent
    public static void hand(RenderHandEvent e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || e.getHand() != InteractionHand.MAIN_HAND) return;
        BlockState state = ClientHandler.HELD.get(mc.player.getId());
        if (state == null) return;
        PoseStack pose = e.getPoseStack();
        pose.pushPose();
        pose.translate(0.55, -0.45, -0.9);
        pose.mulPose(Axis.YP.rotationDegrees(45));
        pose.scale(0.3F, 0.3F, 0.3F);
        pose.translate(-0.5, -0.5, -0.5);
        mc.getBlockRenderer().renderSingleBlock(state, pose, e.getMultiBufferSource(), e.getPackedLight(), OverlayTexture.NO_OVERLAY);
        pose.popPose();
    }
}

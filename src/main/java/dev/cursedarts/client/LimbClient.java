package dev.cursedarts.client;

import dev.cursedarts.CursedArts;
import dev.cursedarts.net.Net;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.MovementInputUpdateEvent;
import net.minecraftforge.client.event.RenderArmEvent;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.event.RenderPlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Скрывает отрубленные конечности на игроке и мешает прыгать без ног. */
@Mod.EventBusSubscriber(modid = CursedArts.MODID, value = Dist.CLIENT)
public final class LimbClient {
    static int mask(int entity) {
        Net.Visual v = ClientHandler.VISUALS.get(entity);
        return v == null ? 0 : v.lost();
    }

    private static void hide(PlayerModel<?> model, int mask) {
        model.rightArm.skipDraw = model.rightSleeve.skipDraw = (mask & 1) != 0;
        model.leftArm.skipDraw = model.leftSleeve.skipDraw = (mask & 2) != 0;
        model.rightLeg.skipDraw = model.rightPants.skipDraw = (mask & 4) != 0;
        model.leftLeg.skipDraw = model.leftPants.skipDraw = (mask & 8) != 0;
    }

    @SubscribeEvent
    public static void before(RenderPlayerEvent.Pre e) {
        hide(e.getRenderer().getModel(), mask(e.getEntity().getId()));
    }

    @SubscribeEvent
    public static void after(RenderPlayerEvent.Post e) {
        hide(e.getRenderer().getModel(), 0);
    }

    @SubscribeEvent
    public static void arm(RenderArmEvent e) {
        int bit = e.getArm() == HumanoidArm.RIGHT ? 1 : 2;
        if ((mask(e.getPlayer().getId()) & bit) != 0) e.setCanceled(true);
    }

    @SubscribeEvent
    public static void hand(RenderHandEvent e) {
        var player = Minecraft.getInstance().player;
        if (player == null) return;
        HumanoidArm arm = e.getHand() == InteractionHand.MAIN_HAND ? player.getMainArm() : player.getMainArm().getOpposite();
        if ((mask(player.getId()) & (arm == HumanoidArm.RIGHT ? 1 : 2)) != 0) e.setCanceled(true);
    }

    @SubscribeEvent
    public static void movement(MovementInputUpdateEvent e) {
        int mask = mask(e.getEntity().getId());
        if ((mask & 12) == 0) return;
        e.getEntity().setSprinting(false);
        if ((mask & 12) == 12) e.getInput().jumping = false;
    }
}

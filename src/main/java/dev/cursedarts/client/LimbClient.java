package dev.cursedarts.client;

import dev.cursedarts.CursedArts;
import dev.cursedarts.net.Net;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.MovementInputUpdateEvent;
import net.minecraftforge.client.event.RenderArmEvent;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.event.RenderPlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/** Скрывает отрубленные конечности на игроке и мешает прыгать без ног. */
@Mod.EventBusSubscriber(modid = CursedArts.MODID, value = Dist.CLIENT)
public final class LimbClient {
    static int mask(int entity) {
        Net.Visual v = ClientHandler.VISUALS.get(entity);
        return v == null ? 0 : v.lost();
    }

    private static void hide(ModelPart part, boolean hidden) {
        part.skipDraw = hidden;
        // нулевой размер прячет и предмет в руке, и работает с чужими рендерерами
        part.xScale = part.yScale = part.zScale = hidden ? 0 : 1;
    }

    private static void hide(HumanoidModel<?> model, int mask) {
        hide(model.rightArm, (mask & 1) != 0);
        hide(model.leftArm, (mask & 2) != 0);
        hide(model.rightLeg, (mask & 4) != 0);
        hide(model.leftLeg, (mask & 8) != 0);
        if (model instanceof PlayerModel<?> player) {
            hide(player.rightSleeve, (mask & 1) != 0);
            hide(player.leftSleeve, (mask & 2) != 0);
            hide(player.rightPants, (mask & 4) != 0);
            hide(player.leftPants, (mask & 8) != 0);
        }
    }

    /** Модели брони спрятаны внутри слоя; достаём их по типу, не завися от имён полей. */
    private static final Map<Object, List<HumanoidModel<?>>> ARMOR = new WeakHashMap<>();

    private static List<HumanoidModel<?>> armor(LivingEntityRenderer<?, ?> renderer) {
        return ARMOR.computeIfAbsent(renderer, key -> {
            List<HumanoidModel<?>> models = new ArrayList<>();
            try {
                for (Field field : LivingEntityRenderer.class.getDeclaredFields()) {
                    if (field.getType() != List.class) continue;
                    field.setAccessible(true);
                    for (Object layer : (List<?>) field.get(renderer)) {
                        if (!(layer instanceof HumanoidArmorLayer)) continue;
                        for (Field inner : HumanoidArmorLayer.class.getDeclaredFields()) {
                            if (!HumanoidModel.class.isAssignableFrom(inner.getType())) continue;
                            inner.setAccessible(true);
                            models.add((HumanoidModel<?>) inner.get(layer));
                        }
                    }
                }
            } catch (ReflectiveOperationException ignored) {
                // без брони тоже не страшно
            }
            return models;
        });
    }

    private static void apply(LivingEntityRenderer<?, ?> renderer, HumanoidModel<?> model, int mask) {
        hide(model, mask);
        armor(renderer).forEach(piece -> hide(piece, mask));
    }

    @SubscribeEvent
    public static void before(RenderPlayerEvent.Pre e) {
        apply(e.getRenderer(), e.getRenderer().getModel(), mask(e.getEntity().getId()));
    }

    @SubscribeEvent
    public static void after(RenderPlayerEvent.Post e) {
        apply(e.getRenderer(), e.getRenderer().getModel(), 0);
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

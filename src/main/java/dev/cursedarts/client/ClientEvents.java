package dev.cursedarts.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.cursedarts.CursedArts;
import dev.cursedarts.core.BodyPart;
import dev.cursedarts.core.CEOptions;
import dev.cursedarts.core.ModContent;
import dev.cursedarts.entity.DomainEntity;
import dev.cursedarts.net.Net;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.MovementInputUpdateEvent;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = CursedArts.MODID, value = Dist.CLIENT)
public final class ClientEvents {
    private static final int[] LAST = new int[BodyPart.values().length];
    private static boolean guarding, techniqueHeld, healing;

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
        if (ClientSetup.GUARD.isDown() != guarding) {
            guarding = !guarding;
            Net.toServer(new Net.Action(guarding ? Net.GUARD_ON : Net.GUARD_OFF, sneaking));
        }
        if (ClientSetup.RCT.isDown() != healing) {
            healing = !healing;
            Net.toServer(new Net.Action(healing ? Net.RCT_ON : Net.RCT_OFF, sneaking));
        }
        trampoline(mc);
        ambientParticles(mc);
        while (ClientSetup.CYCLE.consumeClick()) Net.toServer(new Net.Action(Net.CYCLE, sneaking));
        while (ClientSetup.DOMAIN.consumeClick()) Net.toServer(new Net.Action(Net.DOMAIN, sneaking));
        while (ClientSetup.LEAP.consumeClick()) Net.toServer(new Net.Action(Net.LEAP, sneaking));
        // нажатие и отпускание: некоторые приёмы удерживаются (повторы клавиатуры не считаем)
        while (ClientSetup.TECHNIQUE.consumeClick()) {
            if (!techniqueHeld) Net.toServer(new Net.Action(Net.TECHNIQUE, sneaking));
            techniqueHeld = true;
        }
        if (techniqueHeld && !ClientSetup.TECHNIQUE.isDown()) {
            techniqueHeld = false;
            Net.toServer(new Net.Action(Net.TECH_RELEASE, sneaking));
        }
        while (ClientSetup.GRAB.consumeClick()) Net.toServer(new Net.Action(Net.GRAB_THROW, sneaking));
    }

    private static int bounceWait;

    /** Падая на висящие двери, игрок подлетает вверх (движением управляет клиент). */
    private static void trampoline(Minecraft mc) {
        if (bounceWait > 0) { bounceWait--; return; }
        var player = mc.player;
        var velocity = player.getDeltaMovement();
        if (player.onGround() || velocity.y >= -0.05 || player.getAbilities().flying) return;
        for (var doors : mc.level.getEntitiesOfClass(dev.cursedarts.entity.DoorsEntity.class, player.getBoundingBox().inflate(2))) {
            double dx = doors.getX() - player.getX(), dz = doors.getZ() - player.getZ(), dy = player.getY() - doors.getY();
            if (doors.state() != dev.cursedarts.entity.DoorsEntity.TRAMPOLINE || dx * dx + dz * dz > 2.6 || dy < 0 || dy > 1.0) continue;
            player.setDeltaMovement(velocity.x, 1.15, velocity.z);
            Net.toServer(new Net.Action(Net.TRAMPOLINE, false));
            bounceWait = 10;
            return;
        }
    }

    /** Обводка выделенных Boogie Woogie целей цветом своей CE (вызывается во время прохода обводки). */
    @SubscribeEvent
    public static void outline(net.minecraftforge.client.event.RenderLivingEvent.Pre<?, ?> e) {
        var data = ClientHandler.data;
        int id = e.getEntity().getId();
        if (id != data.sel1() && id != data.sel2()) return;
        int color = data.color();
        Minecraft.getInstance().renderBuffers().outlineBufferSource().setColor(color >> 16 & 255, color >> 8 & 255, color & 255, 255);
    }

    /** Частицы, исходящие от напитанных частей тела. */
    private static void ambientParticles(Minecraft mc) {
        if (mc.level == null || mc.isPaused()) return;
        var random = mc.level.random;
        for (var player : mc.level.players()) {
            Net.Visual v = ClientHandler.VISUALS.get(player.getId());
            if (v == null || player.isInvisible()) continue;
            boolean self = player == mc.player && mc.options.getCameraType().isFirstPerson();
            double yaw = Math.toRadians(player.yBodyRot);
            double rx = -Math.cos(yaw), rz = -Math.sin(yaw);
            boolean full = v.right() >= 75 && v.left() >= 75 && v.legs() >= 75;
            float[] charge = {v.right(), v.left(), v.legs()};
            double[] side = {0.42, -0.42, 0};
            double[] height = {0.85, 0.85, 0.25};
            for (int i = 0; i < 3; i++) {
                if (charge[i] < 15 || random.nextFloat() > charge[i] / (self ? 320F : 140F)) continue;
                mc.level.addParticle(new CEOptions(ModContent.CE_SPARK.get(), v.color()),
                        player.getX() + rx * side[i] + (random.nextDouble() - 0.5) * 0.25,
                        player.getY() + height[i] + (random.nextDouble() - 0.5) * 0.3,
                        player.getZ() + rz * side[i] + (random.nextDouble() - 0.5) * 0.25,
                        (random.nextDouble() - 0.5) * 0.04, 0.05 + random.nextDouble() * 0.05, (random.nextDouble() - 0.5) * 0.04);
            }
            if (full && !self) { // всё тело: энергия поднимается спиралью
                for (int i = 0; i < 3; i++) {
                    double angle = player.tickCount * 0.45 + i * Math.PI * 2 / 3;
                    double h = (player.tickCount * 0.09 + i * 0.6) % 2.0;
                    mc.level.addParticle(new CEOptions(ModContent.CE_FLAME.get(), v.color()),
                            player.getX() + Math.cos(angle) * 0.55, player.getY() + h, player.getZ() + Math.sin(angle) * 0.55,
                            0, 0.04, 0);
                }
            }
        }
    }

    /** Тема закрытой территории, внутри которой стоит игрок, или -1. */
    private static int insideDomain(Minecraft mc) {
        if (mc.level == null || mc.player == null) return -1;
        for (var e : mc.level.entitiesForRendering()) {
            if (e instanceof DomainEntity d && !d.open() && d.tickCount > 20 && d.distanceTo(mc.player) < d.radius()) {
                if (d.clashTheme() < 0) return d.theme();
                var dir = net.minecraft.world.phys.Vec3.directionFromRotation(0, d.facing());
                return mc.player.position().subtract(d.position()).dot(dir) > 0 ? d.clashTheme() : d.theme();
            }
        }
        return -1;
    }

    @SubscribeEvent
    public static void fogColor(ViewportEvent.ComputeFogColor e) {
        int theme = insideDomain(Minecraft.getInstance());
        if (theme < 0) return;
        e.setRed(theme == 1 ? 0.92F : 0.22F);
        e.setGreen(theme == 1 ? 0.93F : 0.01F);
        e.setBlue(theme == 1 ? 0.95F : 0.02F);
    }

    @SubscribeEvent
    public static void fog(ViewportEvent.RenderFog e) {
        if (insideDomain(Minecraft.getInstance()) < 0) return;
        e.setNearPlaneDistance(4);
        e.setFarPlaneDistance(36);
        e.setCanceled(true);
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut e) {
        java.util.Arrays.fill(LAST, 0);
        guarding = false;
        techniqueHeld = false;
        healing = false;
        ClientHandler.POSES.clear();
        ClientHandler.HELD.clear();
        ClientHandler.VISUALS.clear();
        ClientHandler.pendingSettings = null;
        Aura.clear();
        ClientHandler.shakeTicks = 0;
    }

    /** Пока натянута стрела или разведены двери: только шагом, без бега и прыжков. */
    @SubscribeEvent
    public static void movement(MovementInputUpdateEvent e) {
        if (ClientHandler.POSES.getOrDefault(e.getEntity().getId(), 0) < 2) return;
        if (!e.getEntity().isShiftKeyDown()) {
            e.getInput().leftImpulse *= 0.3F;
            e.getInput().forwardImpulse *= 0.3F;
        }
        e.getInput().jumping = false;
        e.getEntity().setSprinting(false);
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

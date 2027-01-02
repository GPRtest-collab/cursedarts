package dev.cursedarts.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.cursedarts.CursedArts;
import dev.cursedarts.core.BodyPart;
import dev.cursedarts.core.CEOptions;
import dev.cursedarts.core.Limbs;
import dev.cursedarts.core.SimpleDomain;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Pose;
import java.util.HashSet;
import java.util.Set;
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
    private static boolean guarding, techniqueHeld, healing, simpleHeld;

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
        ownOutline(mc);
        crawl(mc);
        simpleDomainRim(mc);
        while (ClientSetup.CYCLE.consumeClick()) Net.toServer(new Net.Action(Net.CYCLE, sneaking));
        while (ClientSetup.DOMAIN.consumeClick()) Net.toServer(new Net.Action(Net.DOMAIN, sneaking));
        while (ClientSetup.SIMPLE.consumeClick()) {
            if (!simpleHeld) Net.toServer(new Net.Action(Net.SIMPLE, sneaking));
            simpleHeld = true;
        }
        if (simpleHeld && !ClientSetup.SIMPLE.isDown()) {
            simpleHeld = false;
            Net.toServer(new Net.Action(Net.SIMPLE_RELEASE, sneaking));
        }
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

    /** Общие флаги сущности всегда идут первым синхронизируемым полем; бит 6 - свечение. */
    private static final EntityDataAccessor<Byte> SHARED_FLAGS = new EntityDataAccessor<>(0, EntityDataSerializers.BYTE);
    private static final Set<Integer> OUTLINED = new HashSet<>();
    private static final Set<Integer> CRAWLING = new HashSet<>();

    /** Обводка выделенных целей включается только у нас: сервер и другие игроки о ней не знают. */
    private static void ownOutline(Minecraft mc) {
        if (mc.level == null) return;
        for (var it = OUTLINED.iterator(); it.hasNext(); ) {
            int id = it.next();
            if (selected(id)) continue;
            Entity e = mc.level.getEntity(id);
            if (e != null) glowBit(e, false);
            it.remove();
        }
        for (int id : ClientHandler.data.selected()) {
            Entity e = mc.level.getEntity(id);
            if (e == null || e.isCurrentlyGlowing()) continue;
            glowBit(e, true);
            OUTLINED.add(id);
        }
    }

    private static boolean selected(int id) {
        for (int other : ClientHandler.data.selected()) if (other == id) return true;
        return false;
    }

    private static void glowBit(Entity e, boolean on) {
        byte flags = e.getEntityData().get(SHARED_FLAGS);
        e.getEntityData().set(SHARED_FLAGS, (byte) (on ? flags | 64 : flags & ~64));
    }

    /** Без обеих ног тело лежит: позу нужно выставить и на клиенте. */
    private static void crawl(Minecraft mc) {
        if (mc.level == null) return;
        for (var player : mc.level.players()) {
            int mask = LimbClient.mask(player.getId());
            boolean legless = (mask & 1 << Limbs.RIGHT_LEG) != 0 && (mask & 1 << Limbs.LEFT_LEG) != 0;
            if (legless) {
                player.setForcedPose(Pose.SWIMMING);
                CRAWLING.add(player.getId());
            } else if (CRAWLING.remove(player.getId())) {
                player.setForcedPose(null);
            }
        }
    }

    /** Сервер может перезаписать флаги между тиками, поэтому повторяем перед кадром. */
    @SubscribeEvent
    public static void frame(TickEvent.RenderTickEvent e) {
        if (e.phase == TickEvent.Phase.START) ownOutline(Minecraft.getInstance());
    }

    /** Квадрат на месте будущего жерла. Рисуется только у того, кто его ставит. */
    @SubscribeEvent
    public static void volcanoPreview(net.minecraftforge.client.event.RenderLevelStageEvent e) {
        Minecraft mc = Minecraft.getInstance();
        if (e.getStage() != net.minecraftforge.client.event.RenderLevelStageEvent.Stage.AFTER_PARTICLES || mc.player == null) return;
        int held = ClientHandler.POSES.getOrDefault(mc.player.getId(), 0);
        boolean ice = held == 9; // Ice Spike: тот же квадрат, только бело-голубой
        if (held != 5 && !ice) return;
        net.minecraft.world.phys.Vec3 spot;
        net.minecraft.core.Direction face = net.minecraft.core.Direction.UP;
        if (ice) {
            spot = dev.cursedarts.technique.IceFormation.aimFloor(mc.player);
            if (spot == null) return;
        } else {
            if (!(mc.player.pick(24, e.getPartialTick(), false) instanceof net.minecraft.world.phys.BlockHitResult hit)
                    || hit.getType() == net.minecraft.world.phys.HitResult.Type.MISS) return;
            spot = hit.getLocation();
            face = hit.getDirection();
        }
        var at = spot.subtract(e.getCamera().getPosition());
        var buffers = mc.renderBuffers().bufferSource();
        var pose = e.getPoseStack();
        pose.pushPose();
        pose.translate(at.x, at.y, at.z);
        pose.mulPose(face.getRotation()); // ось Y смотрит от поверхности
        var c = buffers.getBuffer(BoltRenderType.SHELL);
        var m = pose.last().pose();
        float outer = 0.7F, inner = 0.58F; // основание 1.4 блока
        float pulse = 0.75F + net.minecraft.util.Mth.sin((mc.player.tickCount + e.getPartialTick()) * 0.35F) * 0.2F;
        int rim = ice ? 0x66C8FF : 0xFF730D, core = ice ? 0xF4FCFF : 0xFF730D;
        flat(c, m, -outer, -outer, outer, -inner, 0.02F, rim, pulse);
        flat(c, m, -outer, inner, outer, outer, 0.02F, rim, pulse);
        flat(c, m, -outer, -inner, -inner, inner, 0.02F, rim, pulse);
        flat(c, m, inner, -inner, outer, inner, 0.02F, rim, pulse);
        flat(c, m, -inner, -inner, inner, inner, 0.015F, rim, 0.18F);
        flat(c, m, -0.22F, -0.22F, 0.22F, 0.22F, 0.025F, core, pulse);
        pose.popPose();
        buffers.endBatch(BoltRenderType.SHELL);
    }

    private static void flat(com.mojang.blaze3d.vertex.VertexConsumer c, org.joml.Matrix4f m,
                             float x0, float z0, float x1, float z1, float y, int rgb, float alpha) {
        float r = (rgb >> 16 & 255) / 255F, g = (rgb >> 8 & 255) / 255F, b = (rgb & 255) / 255F;
        c.vertex(m, x0, y, z0).color(r, g, b, alpha).endVertex();
        c.vertex(m, x0, y, z1).color(r, g, b, alpha).endVertex();
        c.vertex(m, x1, y, z1).color(r, g, b, alpha).endVertex();
        c.vertex(m, x1, y, z0).color(r, g, b, alpha).endVertex();
    }

    /** Круг простой территории игрока: готовый или ещё раскрывающийся. */
    private static Net.Visual circle(net.minecraft.world.entity.player.Player player) {
        Net.Visual v = ClientHandler.VISUALS.get(player.getId());
        return v != null && (v.flags() & 5) != 0 && !player.isInvisible() ? v : null;
    }

    private static float circleRadius(net.minecraft.world.entity.player.Player player, Net.Visual v, float partial) {
        if ((v.flags() & 1) != 0) return SimpleDomain.RADIUS;
        Long start = ClientHandler.CASTS.get(player.getId());
        if (start == null) return 0;
        float t = Math.max(0, Math.min(1, (player.level().getGameTime() - start + partial) / SimpleDomain.CAST_TICKS));
        return SimpleDomain.RADIUS * t * (2 - t); // быстро пошёл и мягко остановился
    }

    private static void simpleDomainRim(Minecraft mc) {
        if (mc.level == null || mc.isPaused()) return;
        var random = mc.level.random;
        for (var player : mc.level.players()) {
            Net.Visual v = circle(player);
            if (v == null) continue;
            float radius = circleRadius(player, v, 0);
            for (int i = 0; i < 3; i++) {
                double angle = random.nextDouble() * Math.PI * 2;
                mc.level.addParticle(new CEOptions(ModContent.CE_FLAME.get(), v.color()),
                        v.circleX() + Math.cos(angle) * radius, v.circleY() + 0.05, v.circleZ() + Math.sin(angle) * radius,
                        0, 0.015, 0);
            }
        }
    }

    /** Слабый круг простой территории с обводкой цвета CE. Стоит там, где его раскрыли. */
    @SubscribeEvent
    public static void simpleDomainCircle(net.minecraftforge.client.event.RenderLevelStageEvent e) {
        Minecraft mc = Minecraft.getInstance();
        if (e.getStage() != net.minecraftforge.client.event.RenderLevelStageEvent.Stage.AFTER_PARTICLES || mc.level == null) return;
        var camera = e.getCamera().getPosition();
        var buffers = mc.renderBuffers().bufferSource();
        boolean drawn = false;
        for (var player : mc.level.players()) {
            Net.Visual v = circle(player);
            if (v == null) continue;
            int color = v.color();
            float r = (color >> 16 & 255) / 255F, g = (color >> 8 & 255) / 255F, b = (color & 255) / 255F;
            float radius = circleRadius(player, v, e.getPartialTick());
            float inner = Math.max(0, radius - 0.15F);
            var pose = e.getPoseStack();
            pose.pushPose();
            pose.translate(v.circleX() - camera.x, v.circleY() + 0.03 - camera.y, v.circleZ() - camera.z);
            var c = buffers.getBuffer(BoltRenderType.SHELL);
            var m = pose.last().pose();
            for (int i = 0; i < 48; i++) {
                float a0 = (float) (Math.PI * 2 * i / 48), a1 = (float) (Math.PI * 2 * (i + 1) / 48);
                float x0 = (float) Math.cos(a0), z0 = (float) Math.sin(a0), x1 = (float) Math.cos(a1), z1 = (float) Math.sin(a1);
                // заливка
                c.vertex(m, 0, 0, 0).color(r, g, b, 0.05F).endVertex();
                c.vertex(m, x0 * inner, 0, z0 * inner).color(r, g, b, 0.14F).endVertex();
                c.vertex(m, x1 * inner, 0, z1 * inner).color(r, g, b, 0.14F).endVertex();
                c.vertex(m, 0, 0, 0).color(r, g, b, 0.05F).endVertex();
                // обводка
                c.vertex(m, x0 * inner, 0.005F, z0 * inner).color(r, g, b, 0.75F).endVertex();
                c.vertex(m, x0 * radius, 0.005F, z0 * radius).color(r, g, b, 0.75F).endVertex();
                c.vertex(m, x1 * radius, 0.005F, z1 * radius).color(r, g, b, 0.75F).endVertex();
                c.vertex(m, x1 * inner, 0.005F, z1 * inner).color(r, g, b, 0.75F).endVertex();
            }
            pose.popPose();
            drawn = true;
        }
        if (drawn) buffers.endBatch(BoltRenderType.SHELL);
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
        if (!selected(e.getEntity().getId())) return;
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

    /** 0..1: насколько вулкан уже разгорелся (пока идёт интро, вокруг темно). */
    private static float volcanoGlow;

    /** Тема закрытой территории, внутри которой стоит игрок, или -1. */
    private static int insideDomain(Minecraft mc) {
        if (mc.level == null || mc.player == null) return -1;
        for (var e : mc.level.entitiesForRendering()) {
            if (e instanceof DomainEntity d && !d.open() && d.tickCount > 20 && d.distanceTo(mc.player) < d.radius()) {
                volcanoGlow = d.clashTheme() >= 0 ? 1
                        : Math.max(0, Math.min(1, (d.tickCount - DomainEntity.BUILD_TICKS - 8) / 36F));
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
        float shade = theme == 1 ? 1 : 0; // сфера изнутри чисто белая или чисто чёрная
        if (theme == 3) { // под водой остаётся обычная водяная дымка
            if (e.getCamera().getFluidInCamera() != net.minecraft.world.level.material.FogType.NONE) return;
            e.setRed(0.42F);
            e.setGreen(0.7F);
            e.setBlue(0.95F);
            return;
        }
        e.setRed(theme == 2 ? 0.22F * volcanoGlow : shade);
        e.setGreen(theme == 2 ? 0.05F * volcanoGlow : shade);
        e.setBlue(theme == 2 ? 0.01F * volcanoGlow : shade);
    }

    @SubscribeEvent
    public static void fog(ViewportEvent.RenderFog e) {
        int theme = insideDomain(Minecraft.getInstance());
        if (theme < 0 || theme == 3 && e.getCamera().getFluidInCamera() != net.minecraft.world.level.material.FogType.NONE) return;
        e.setNearPlaneDistance(theme == 3 ? 48 : theme == 2 ? 16 : 4);
        e.setFarPlaneDistance(theme == 3 ? 128 : theme == 2 ? 56 : 36);
        e.setCanceled(true);
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut e) {
        java.util.Arrays.fill(LAST, 0);
        guarding = false;
        techniqueHeld = false;
        healing = false;
        simpleHeld = false;
        ClientHandler.CASTS.clear();
        ClientHandler.POSES.clear();
        ClientHandler.HELD.clear();
        ClientHandler.VISUALS.clear();
        ClientHandler.pendingSettings = null;
        Aura.clear();
        ClientHandler.shakeTicks = 0;
        OUTLINED.clear();
        CRAWLING.clear();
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

package dev.cursedarts.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.cursedarts.CursedArts;
import dev.cursedarts.net.Net;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderArmEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/** Оболочка CE, закреплённая на конечностях, и тянущийся за ними шлейф. */
@Mod.EventBusSubscriber(modid = CursedArts.MODID, value = Dist.CLIENT)
public final class Aura {
    private static final float LIFE = 7; // сколько тиков живёт точка шлейфа
    private static final float MIN_CHARGE = 8;

    private record Sample(Vec3 pos, float time, int color, float strength) {}

    private static final Map<Integer, Deque<Sample>> TRAILS = new HashMap<>();

    static void clear() { TRAILS.clear(); }

    private static void sample(int entity, int limb, Vec3 pos, float time, int color, float strength) {
        Deque<Sample> trail = TRAILS.computeIfAbsent(entity * 4 + limb, k -> new ArrayDeque<>());
        Sample last = trail.peekLast();
        if (last != null && (time - last.time() < 0.25F && time >= last.time())) return;
        if (last != null && (time < last.time() || last.pos().distanceToSqr(pos) > 36)) trail.clear(); // телепорт
        trail.addLast(new Sample(pos, time, color, strength));
    }

    /** Коробка вокруг конечности в координатах части модели (пиксели / 16). */
    static void shell(VertexConsumer c, Matrix4f m, float x0, float y0, float z0, float x1, float y1, float z1,
                              int color, float alpha) {
        float r = (color >> 16 & 255) / 255F, g = (color >> 8 & 255) / 255F, b = (color & 255) / 255F;
        float[][] v = {{x0, y0, z0}, {x1, y0, z0}, {x1, y1, z0}, {x0, y1, z0}, {x0, y0, z1}, {x1, y0, z1}, {x1, y1, z1}, {x0, y1, z1}};
        int[][] faces = {{0, 1, 2, 3}, {5, 4, 7, 6}, {4, 0, 3, 7}, {1, 5, 6, 2}, {4, 5, 1, 0}, {3, 2, 6, 7}};
        for (int[] face : faces) {
            for (int i : face) c.vertex(m, v[i][0] / 16, v[i][1] / 16, v[i][2] / 16).color(r, g, b, alpha).endVertex();
        }
    }

    /** minX/maxX кости в пикселях; y0..y1 вдоль конечности (оболочка только на кисти/стопе и предплечье). */
    private static void limbShell(PoseStack pose, MultiBufferSource buffer, float minX, float maxX, float y0, float y1,
                                  int color, float strength, float time) {
        float pulse = Mth.sin(time * 0.9F) * 0.15F;
        VertexConsumer c = buffer.getBuffer(BoltRenderType.SHELL);
        Matrix4f m = pose.last().pose();
        float a = 0.35F + pulse;
        shell(c, m, minX - a, y0 - a, -2 - a, maxX + a, y1 + a, 2 + a, color, 0.22F + 0.28F * strength);
        float o = 0.9F - pulse;
        shell(c, m, minX - o, y0 + 1 - o, -2 - o, maxX + o, y1 + o, 2 + o, color, 0.08F + 0.14F * strength);
    }

    /** full: тело покрыто целиком, оболочка тянется на всю длину руки. */
    private static void arm(PoseStack pose, MultiBufferSource buffer, boolean right, int color, float charge, float time, boolean full) {
        limbShell(pose, buffer, right ? -3 : -1, right ? 1 : 3, full ? -2 : 4, 10, color, charge / 100F, time);
    }

    private static boolean full(Net.Visual v) {
        return v.rct() || v.right() >= 75 && v.left() >= 75 && v.legs() >= 75;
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
            PlayerModel<AbstractClientPlayer> model = getParentModel();
            float time = player.level().getGameTime() % 100000 + partialTick;
            ModelPart[] parts = {model.rightArm, model.leftArm, model.rightLeg, model.leftLeg};
            float[] charge = {v.right(), v.left(), v.legs(), v.legs()};
            boolean full = full(v);
            if (full) { // тело покрыто целиком
                pose.pushPose();
                model.body.translateAndRotate(pose);
                limbShell(pose, buffer, -4, 4, 0, 12, v.color(), 0.8F, time);
                pose.popPose();
                pose.pushPose();
                model.head.translateAndRotate(pose);
                VertexConsumer c = buffer.getBuffer(BoltRenderType.SHELL);
                float grow = 0.7F + Mth.sin(time * 0.7F) * 0.2F;
                shell(c, pose.last().pose(), -4 - grow, -8 - grow, -4 - grow, 4 + grow, grow, 4 + grow, v.color(), 0.2F);
                pose.popPose();
            }
            if (v.rct()) java.util.Arrays.fill(charge, 80); // RCT обволакивает всё тело белым
            for (int i = 0; i < 4; i++) {
                if (charge[i] < MIN_CHARGE || (v.lost() & 1 << i) != 0) continue;
                pose.pushPose();
                parts[i].translateAndRotate(pose);
                if (i < 2) arm(pose, buffer, i == 0, v.color(), charge[i], time, full);
                else limbShell(pose, buffer, -2, 2, full ? 0 : 6, 12, v.color(), charge[i] / 100F, time);
                pose.popPose();
                // в интерфейсе (инвентарь) координаты не мировые, поэтому шлейф не пишем
                if (Minecraft.getInstance().screen == null) {
                    sample(player.getId(), i, limbEnd(player, parts[i], i, partialTick), time, v.color(), charge[i] / 100F);
                    // второй шлейф тянется за остриём напитанного клинка
                    if (i < 2 && WeaponAura.blade(player, v, i == 0)) {
                        sample(-player.getId() - 1, i, limbEnd(player, parts[i], i, partialTick, 6, -14), time, v.color(), charge[i] / 100F);
                    }
                }
            }
        }
    }

    /** Мировая позиция кисти или стопы по повороту части модели. */
    private static Vec3 limbEnd(AbstractClientPlayer player, ModelPart part, int limb, float partialTick) {
        return limbEnd(player, part, limb, partialTick, limb < 2 ? 9 : 11, 0);
    }

    private static Vec3 limbEnd(AbstractClientPlayer player, ModelPart part, int limb, float partialTick, float down, float forward) {
        float yaw = Mth.rotLerp(partialTick, player.yBodyRotO, player.yBodyRot);
        Vector3f tip = new Vector3f(limb == 0 ? -1 : limb == 1 ? 1 : 0, down, forward);
        tip.rotateX(part.xRot).rotateY(part.yRot).rotateZ(part.zRot).add(part.x, part.y, part.z).div(16);
        tip.add(0, -1.501F, 0).mul(0.9375F);
        tip.set(-tip.x, -tip.y, tip.z).rotateY((180 - yaw) * Mth.DEG_TO_RAD);
        return player.getPosition(partialTick).add(tip.x, tip.y - (player.isCrouching() ? 0.125 : 0), tip.z);
    }

    /** Оболочка на руке от первого лица. */
    @SubscribeEvent
    public static void firstPersonArm(RenderArmEvent event) {
        Net.Visual v = ClientHandler.VISUALS.get(event.getPlayer().getId());
        if (v == null) return;
        boolean right = event.getArm() == HumanoidArm.RIGHT;
        float charge = right ? v.right() : v.left();
        if (charge < MIN_CHARGE) return;
        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        pose.translate((right ? -5 : 5) / 16F, 2 / 16F, 0);
        pose.mulPose(com.mojang.math.Axis.ZP.rotation(right ? 0.1F : -0.1F));
        arm(pose, event.getMultiBufferSource(), right, v.color(), charge, event.getPlayer().tickCount, full(v));
        pose.popPose();
    }

    @SubscribeEvent
    public static void renderTrails(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        float partial = event.getPartialTick();
        float time = mc.level.getGameTime() % 100000 + partial;
        Camera camera = event.getCamera();
        if (mc.options.getCameraType().isFirstPerson()) firstPersonSamples(mc, camera, partial, time);
        heldArrows(mc, event.getPoseStack(), camera, partial);
        if (TRAILS.isEmpty()) return;

        Vec3 cam = camera.getPosition();
        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        pose.translate(-cam.x, -cam.y, -cam.z);
        Matrix4f m = pose.last().pose();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        VertexConsumer c = buffers.getBuffer(BoltRenderType.SHELL);
        for (Iterator<Deque<Sample>> it = TRAILS.values().iterator(); it.hasNext(); ) {
            Deque<Sample> trail = it.next();
            while (!trail.isEmpty() && (time - trail.peekFirst().time() > LIFE || time < trail.peekFirst().time())) trail.removeFirst();
            if (trail.isEmpty()) {
                it.remove();
                continue;
            }
            Sample prev = null;
            for (Sample s : trail) {
                if (prev != null) ribbon(c, m, cam, prev, s, time);
                prev = s;
            }
        }
        buffers.endBatch(BoltRenderType.SHELL);
        pose.popPose();
    }

    private static void heldArrows(Minecraft mc, PoseStack pose, Camera camera, float partial) {
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        boolean any = false;
        for (var player : mc.level.players()) {
            if (ClientHandler.POSES.getOrDefault(player.getId(), 0) != 2 || player.isInvisible()) continue;
            boolean self = player == mc.player && mc.options.getCameraType().isFirstPerson();
            Vec3 look = player.getViewVector(partial);
            Vec3 side = look.cross(new Vec3(0, 1, 0)).normalize();
            Vec3 at = player.getEyePosition(partial).add(look.scale(self ? 1.3 : 0.9))
                    .add(side.scale(self ? 0.18 : 0.1)).add(0, self ? -0.3 : -0.35, 0).subtract(camera.getPosition());
            pose.pushPose();
            pose.translate(at.x, at.y, at.z);
            ShapeRenderers.heldArrow(pose, buffers, look.toVector3f(), self ? 0.55F : 1.0F);
            pose.popPose();
            any = true;
            if (!mc.isPaused() && mc.level.random.nextFloat() < 0.3F) {
                Vec3 p = at.add(camera.getPosition()).add(look.scale(0.5));
                mc.level.addParticle(net.minecraft.core.particles.ParticleTypes.SMALL_FLAME, p.x, p.y, p.z, 0, 0.01, 0);
            }
        }
        if (any) buffers.endBatch(BoltRenderType.GLOW);
    }

    private static void firstPersonSamples(Minecraft mc, Camera camera, float partial, float time) {
        Net.Visual v = ClientHandler.VISUALS.get(mc.player.getId());
        if (v == null) return;
        Vec3 look = new Vec3(camera.getLookVector());
        Vec3 up = new Vec3(camera.getUpVector());
        Vec3 right = look.cross(up);
        float swing = Mth.sin(mc.player.getAttackAnim(partial) * Mth.PI);
        for (int i = 0; i < 2; i++) {
            float charge = i == 0 ? v.right() : v.left();
            if (charge < MIN_CHARGE) continue;
            double side = (i == 0 ? 0.55 : -0.55) * (1 - 0.6 * swing);
            Vec3 pos = mc.player.getEyePosition(partial).add(look.scale(0.9 + 0.5 * swing)).add(right.scale(side)).add(up.scale(-0.5 + 0.2 * swing));
            sample(mc.player.getId(), i, pos, time, v.color(), charge / 100F * 0.6F);
            if (WeaponAura.blade(mc.player, v, i == 0)) {
                sample(-mc.player.getId() - 1, i, pos.add(up.scale(0.4)).add(look.scale(0.25)), time, v.color(), charge / 100F * 0.6F);
            }
        }
    }

    private static void ribbon(VertexConsumer c, Matrix4f m, Vec3 cam, Sample a, Sample b, float time) {
        Vec3 dir = b.pos().subtract(a.pos());
        if (dir.lengthSqr() < 1.0E-5) return;
        Vec3 side = dir.cross(cam.subtract(a.pos())).normalize();
        float fa = Math.max(0, 1 - (time - a.time()) / LIFE), fb = Math.max(0, 1 - (time - b.time()) / LIFE);
        double wa = 0.11 * fa, wb = 0.11 * fb;
        vertex(c, m, a.pos().add(side.scale(wa)), a, fa);
        vertex(c, m, a.pos().subtract(side.scale(wa)), a, fa);
        vertex(c, m, b.pos().subtract(side.scale(wb)), b, fb);
        vertex(c, m, b.pos().add(side.scale(wb)), b, fb);
    }

    private static void vertex(VertexConsumer c, Matrix4f m, Vec3 p, Sample s, float fade) {
        c.vertex(m, (float) p.x, (float) p.y, (float) p.z)
                .color((s.color() >> 16 & 255) / 255F, (s.color() >> 8 & 255) / 255F, (s.color() & 255) / 255F, fade * s.strength() * 0.7F)
                .endVertex();
    }
}

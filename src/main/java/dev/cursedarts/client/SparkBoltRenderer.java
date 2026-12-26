package dev.cursedarts.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.cursedarts.entity.SparkBoltEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

final class SparkBoltRenderer extends EntityRenderer<SparkBoltEntity> {
    private record Segment(Vector3f from, Vector3f to, float width) {}

    SparkBoltRenderer(EntityRendererProvider.Context context) { super(context); }

    @Override
    public void render(SparkBoltEntity bolt, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffer, int light) {
        float life = 1 - (bolt.tickCount + partialTick) / SparkBoltEntity.LIFETIME;
        if (life <= 0) return;
        // форма перещёлкивается каждые 2 тика
        Random random = new Random(bolt.getId() * 31L + bolt.tickCount / 2);
        List<Segment> segments = new ArrayList<>();
        branch(segments, random, new Vector3f(), new Vector3f(bolt.offset()), 0.07F * life + 0.015F, 0);

        Matrix4f m = pose.last().pose();
        VertexConsumer core = buffer.getBuffer(BoltRenderType.CORE);
        for (Segment s : segments) prism(core, m, s, s.width(), 0.04F, 0.0F, 0.09F, 1.0F);
        VertexConsumer glow = buffer.getBuffer(BoltRenderType.GLOW);
        for (Segment s : segments) {
            prism(glow, m, s, s.width() * 2.0F, 0.1F, 0.95F, 0.85F, 0.35F * life);
            prism(glow, m, s, s.width() * 3.2F, 0.45F, 0.2F, 1.0F, 0.15F * life);
        }
    }

    private static void branch(List<Segment> out, Random r, Vector3f start, Vector3f end, float width, int depth) {
        int steps = depth == 0 ? 8 : 4;
        float length = start.distance(end);
        Vector3f prev = start;
        for (int i = 1; i <= steps; i++) {
            Vector3f next = new Vector3f(start).lerp(end, i / (float) steps);
            if (i < steps) next.add(jitter(r, length * 0.12F));
            float w = width * (1 - 0.7F * i / steps);
            out.add(new Segment(prev, next, w));
            if (depth < 2 && i < steps && r.nextFloat() < 0.3F) {
                Vector3f tip = new Vector3f(end).sub(start).mul(0.35F).add(next).add(jitter(r, length * 0.3F));
                branch(out, r, next, tip, w * 0.7F, depth + 1);
            }
            prev = next;
        }
    }

    private static Vector3f jitter(Random r, float s) {
        return new Vector3f((float) r.nextGaussian() * s, (float) r.nextGaussian() * s, (float) r.nextGaussian() * s);
    }

    /** Отрезок молнии как четырёхгранная призма, видимая с любой стороны. */
    private static void prism(VertexConsumer c, Matrix4f m, Segment s, float width, float red, float green, float blue, float alpha) {
        Vector3f dir = new Vector3f(s.to()).sub(s.from());
        if (dir.lengthSquared() < 1.0E-6F) return;
        dir.normalize();
        Vector3f a = new Vector3f(dir).cross(Math.abs(dir.y) > 0.9F ? new Vector3f(1, 0, 0) : new Vector3f(0, 1, 0)).normalize().mul(width / 2);
        Vector3f b = new Vector3f(dir).cross(a);
        Vector3f[] ring = {new Vector3f(a).add(b), new Vector3f(b).sub(a), new Vector3f(a).add(b).negate(), new Vector3f(a).sub(b)};
        for (int i = 0; i < 4; i++) {
            Vector3f p = ring[i], q = ring[(i + 1) % 4];
            vertex(c, m, s.from(), p, red, green, blue, alpha);
            vertex(c, m, s.from(), q, red, green, blue, alpha);
            vertex(c, m, s.to(), q, red, green, blue, alpha);
            vertex(c, m, s.to(), p, red, green, blue, alpha);
        }
    }

    private static void vertex(VertexConsumer c, Matrix4f m, Vector3f base, Vector3f off, float r, float g, float b, float a) {
        c.vertex(m, base.x + off.x, base.y + off.y, base.z + off.z).color(r, g, b, a).endVertex();
    }

    @Override
    public ResourceLocation getTextureLocation(SparkBoltEntity entity) { return TextureAtlas.LOCATION_BLOCKS; }
}

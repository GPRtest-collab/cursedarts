package dev.cursedarts.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.cursedarts.entity.DomainEntity;
import dev.cursedarts.entity.FlameArrowEntity;
import dev.cursedarts.entity.RingEntity;
import dev.cursedarts.entity.SlashEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Процедурные формы без текстур: волна воздуха, разрез, огненная стрела, купол территории. */
final class ShapeRenderers {
    private abstract static class Base<T extends Entity> extends EntityRenderer<T> {
        Base(EntityRendererProvider.Context context) { super(context); }

        @Override
        public ResourceLocation getTextureLocation(T entity) { return TextureAtlas.LOCATION_BLOCKS; }
    }

    private static void v(VertexConsumer c, Matrix4f m, Vector3f p, float r, float g, float b, float a) {
        c.vertex(m, p.x, p.y, p.z).color(r, g, b, a).endVertex();
    }

    /** Два вектора, перпендикулярных заданному направлению. */
    private static Vector3f[] basis(Vector3f normal) {
        Vector3f n = new Vector3f(normal).normalize();
        Vector3f a = new Vector3f(n).cross(Math.abs(n.y) > 0.9F ? new Vector3f(1, 0, 0) : new Vector3f(0, 1, 0)).normalize();
        return new Vector3f[]{a, new Vector3f(n).cross(a).normalize()};
    }

    static final class Ring extends Base<RingEntity> {
        Ring(EntityRendererProvider.Context context) { super(context); }

        @Override
        public void render(RingEntity ring, float yaw, float partial, PoseStack pose, MultiBufferSource buffer, int light) {
            float t = Math.min(1, (ring.tickCount + partial) / RingEntity.LIFETIME);
            float radius = ring.radius() * (0.2F + 0.8F * (1 - (1 - t) * (1 - t)));
            float width = radius * 0.22F * (1 - t * 0.6F);
            float alpha = 0.75F * (1 - t);
            Vector3f[] axes = basis(ring.normal());
            VertexConsumer c = buffer.getBuffer(BoltRenderType.SHELL);
            Matrix4f m = pose.last().pose();
            int steps = 48;
            for (int i = 0; i < steps; i++) {
                Vector3f d0 = dir(axes, i, steps), d1 = dir(axes, i + 1, steps);
                // мягкие края: прозрачно изнутри и снаружи, плотнее посередине
                for (int side = -1; side <= 1; side += 2) {
                    v(c, m, new Vector3f(d0).mul(radius), 1, 1, 1, alpha);
                    v(c, m, new Vector3f(d1).mul(radius), 1, 1, 1, alpha);
                    v(c, m, new Vector3f(d1).mul(radius + side * width), 1, 1, 1, 0);
                    v(c, m, new Vector3f(d0).mul(radius + side * width), 1, 1, 1, 0);
                }
            }
        }

        private static Vector3f dir(Vector3f[] axes, int i, int steps) {
            float angle = (float) (Math.PI * 2 * i / steps);
            return new Vector3f(axes[0]).mul((float) Math.cos(angle)).add(new Vector3f(axes[1]).mul((float) Math.sin(angle)));
        }
    }

    static final class Slash extends Base<SlashEntity> {
        Slash(EntityRendererProvider.Context context) { super(context); }

        @Override
        public void render(SlashEntity slash, float yaw, float partial, PoseStack pose, MultiBufferSource buffer, int light) {
            float age = (slash.tickCount + partial) / Math.max(1, slash.life());
            if (age >= 1) return;
            Vector3f forward = new Vector3f(slash.facing()).normalize();
            Vector3f[] axes = basis(forward);
            float roll = (float) Math.toRadians(slash.roll());
            Vector3f along = new Vector3f(axes[0]).mul((float) Math.cos(roll)).add(new Vector3f(axes[1]).mul((float) Math.sin(roll)));
            Vector3f thick = new Vector3f(forward).cross(along).normalize();
            float half = slash.width() / 2 * Math.min(1, 0.3F + age * 3);
            float alpha = slash.moving() ? 1 : 1 - age;
            Matrix4f m = pose.last().pose();
            blade(buffer.getBuffer(BoltRenderType.SHELL), m, along, thick, forward, half, 0.11F, 0.02F, 0, 0, 0.85F * alpha);
            blade(buffer.getBuffer(BoltRenderType.GLOW), m, along, thick, forward, half * 0.92F, 0.05F, 1, 1, 1, alpha);
        }

        /** Изогнутое лезвие, сужающееся к концам. */
        private static void blade(VertexConsumer c, Matrix4f m, Vector3f along, Vector3f thick, Vector3f forward,
                                  float half, float width, float r, float g, float b, float a) {
            int steps = 12;
            for (int i = 0; i < steps; i++) {
                float t0 = i / (float) steps * 2 - 1, t1 = (i + 1) / (float) steps * 2 - 1;
                Vector3f p0 = point(along, forward, half, t0), p1 = point(along, forward, half, t1);
                Vector3f w0 = new Vector3f(thick).mul(width * (1 - t0 * t0)), w1 = new Vector3f(thick).mul(width * (1 - t1 * t1));
                v(c, m, new Vector3f(p0).add(w0), r, g, b, a);
                v(c, m, new Vector3f(p1).add(w1), r, g, b, a);
                v(c, m, new Vector3f(p1).sub(w1), r, g, b, a);
                v(c, m, new Vector3f(p0).sub(w0), r, g, b, a);
            }
        }

        private static Vector3f point(Vector3f along, Vector3f forward, float half, float t) {
            return new Vector3f(along).mul(half * t).add(new Vector3f(forward).mul(-half * 0.3F * t * t));
        }
    }

    static final class Arrow extends Base<FlameArrowEntity> {
        Arrow(EntityRendererProvider.Context context) { super(context); }

        @Override
        public void render(FlameArrowEntity arrow, float yaw, float partial, PoseStack pose, MultiBufferSource buffer, int light) {
            Vector3f dir = arrow.getDeltaMovement().toVector3f();
            if (dir.lengthSquared() < 1.0E-4F) return;
            dir.normalize();
            Vector3f[] axes = basis(dir);
            VertexConsumer c = buffer.getBuffer(BoltRenderType.GLOW);
            Matrix4f m = pose.last().pose();
            spindle(c, m, dir, axes, 1.4F, 0.14F, 1.0F, 0.85F, 0.4F, 0.9F);
            spindle(c, m, dir, axes, 1.9F, 0.34F, 1.0F, 0.35F, 0.05F, 0.45F);
        }

        private static void spindle(VertexConsumer c, Matrix4f m, Vector3f dir, Vector3f[] axes, float length, float width,
                                    float r, float g, float b, float a) {
            Vector3f head = new Vector3f(dir).mul(length / 2), tail = new Vector3f(dir).mul(-length);
            Vector3f[] ring = {new Vector3f(axes[0]).mul(width), new Vector3f(axes[1]).mul(width),
                    new Vector3f(axes[0]).mul(-width), new Vector3f(axes[1]).mul(-width)};
            for (int i = 0; i < 4; i++) {
                Vector3f p = ring[i], q = ring[(i + 1) % 4];
                v(c, m, head, r, g, b, a);
                v(c, m, p, r, g, b, a);
                v(c, m, tail, r, g, b, 0);
                v(c, m, q, r, g, b, a);
            }
        }
    }

    static final class Sphere extends Base<DomainEntity> {
        Sphere(EntityRendererProvider.Context context) { super(context); }

        @Override
        public void render(DomainEntity domain, float yaw, float partial, PoseStack pose, MultiBufferSource buffer, int light) {
            float grow = Math.min(1, (domain.tickCount + partial) / 12F);
            float radius = domain.radius() * grow;
            int color = domain.color();
            float r = (color >> 16 & 255) / 255F, g = (color >> 8 & 255) / 255F, b = (color & 255) / 255F;
            Matrix4f m = pose.last().pose();
            VertexConsumer c = buffer.getBuffer(BoltRenderType.SHELL);
            int lat = 16, lon = 32;
            for (int i = 0; i < lat; i++) {
                for (int j = 0; j < lon; j++) {
                    v(c, m, point(radius, i, j, lat, lon), r, g, b, 0.82F);
                    v(c, m, point(radius, i, j + 1, lat, lon), r, g, b, 0.82F);
                    v(c, m, point(radius, i + 1, j + 1, lat, lon), r, g, b, 0.82F);
                    v(c, m, point(radius, i + 1, j, lat, lon), r, g, b, 0.82F);
                }
            }
        }

        private static Vector3f point(float radius, int i, int j, int lat, int lon) {
            double theta = Math.PI * i / lat, phi = Math.PI * 2 * j / lon;
            return new Vector3f((float) (Math.sin(theta) * Math.cos(phi)), (float) Math.cos(theta),
                    (float) (Math.sin(theta) * Math.sin(phi))).mul(radius);
        }
    }
}

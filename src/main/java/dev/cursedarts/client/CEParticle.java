package dev.cursedarts.client;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.*;
import dev.cursedarts.core.CEOptions;

final class CEParticle extends TextureSheetParticle {
    private final SpriteSet sprites;
    private final float startSize;

    private CEParticle(ClientLevel level, double x, double y, double z, double dx, double dy, double dz,
                       SpriteSet sprites, boolean spark) {
        super(level, x, y, z);
        this.sprites = sprites;
        xd = dx;
        yd = dy;
        zd = dz;
        hasPhysics = false;
        lifetime = spark ? 5 + random.nextInt(6) : 10 + random.nextInt(10);
        friction = spark ? 0.78F : 0.9F;
        gravity = spark ? 0 : -0.06F; // пламя тянется вверх
        startSize = spark ? 0.12F + random.nextFloat() * 0.1F : 0.09F + random.nextFloat() * 0.08F;
        quadSize = startSize;
        setSpriteFromAge(sprites);
    }

    @Override
    public void tick() {
        super.tick();
        setSpriteFromAge(sprites);
        quadSize = startSize * (1 - 0.6F * age / lifetime);
        alpha = 1 - (float) age / lifetime * 0.7F;
    }

    @Override
    public ParticleRenderType getRenderType() { return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT; }

    @Override
    protected int getLightColor(float partialTick) { return 0xF000F0; }

    record Provider(SpriteSet sprites, boolean spark) implements ParticleProvider<CEOptions> {
        @Override
        public Particle createParticle(CEOptions type, ClientLevel level, double x, double y, double z,
                                       double dx, double dy, double dz) {
            CEParticle p = new CEParticle(level, x, y, z, dx, dy, dz, sprites, spark);
            p.setColor((type.color() >> 16 & 255) / 255F, (type.color() >> 8 & 255) / 255F, (type.color() & 255) / 255F);
            return p;
        }
    }
}

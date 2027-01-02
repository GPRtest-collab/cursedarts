package dev.cursedarts.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.cursedarts.CursedArts;
import dev.cursedarts.core.ModContent;
import dev.kosmx.playerAnim.api.layered.ModifierLayer;
import dev.kosmx.playerAnim.minecraftApi.PlayerAnimationFactory;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.event.RegisterParticleProvidersEvent;
import net.minecraftforge.client.settings.KeyConflictContext;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import org.lwjgl.glfw.GLFW;

@Mod.EventBusSubscriber(modid = CursedArts.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class ClientSetup {
    static final KeyMapping RIGHT = key("right_arm", GLFW.GLFW_KEY_R);
    static final KeyMapping LEFT = key("left_arm", GLFW.GLFW_KEY_Z);
    static final KeyMapping LEGS = key("legs", GLFW.GLFW_KEY_C);
    static final KeyMapping GUARD = key("guard", GLFW.GLFW_KEY_V);
    static final KeyMapping LEAP = key("dash", GLFW.GLFW_KEY_LEFT_ALT);
    static final KeyMapping TECHNIQUE = key("technique", GLFW.GLFW_KEY_B);
    static final KeyMapping GRAB = key("grab", GLFW.GLFW_KEY_G);
    static final KeyMapping CYCLE = key("cycle", GLFW.GLFW_KEY_X);
    static final KeyMapping DOMAIN = key("domain", GLFW.GLFW_KEY_Y);
    static final KeyMapping RCT = key("rct", GLFW.GLFW_KEY_H);
    static final KeyMapping SIMPLE = key("simple_domain", GLFW.GLFW_KEY_U);

    private static KeyMapping key(String name, int code) {
        return new KeyMapping("key.cursedarts." + name, KeyConflictContext.IN_GAME,
                InputConstants.Type.KEYSYM, code, "key.categories.cursedarts");
    }

    @SubscribeEvent
    public static void keys(RegisterKeyMappingsEvent e) {
        e.register(RIGHT);
        e.register(LEFT);
        e.register(LEGS);
        e.register(LEAP);
        e.register(TECHNIQUE);
        e.register(GRAB);
        e.register(GUARD);
        e.register(CYCLE);
        e.register(DOMAIN);
        e.register(RCT);
        e.register(SIMPLE);
    }

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent e) {
        PlayerAnimationFactory.ANIMATION_DATA_FACTORY.registerFactory(CursedArts.id("animation"), 1000,
                player -> new ModifierLayer<>());
        PlayerAnimationFactory.ANIMATION_DATA_FACTORY.registerFactory(CursedArts.id("guard"), 900,
                player -> new ModifierLayer<>());
    }

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers e) {
        e.registerEntityRenderer(ModContent.INFUSED_BLOCK.get(), InfusedBlockRenderer::new);
        e.registerEntityRenderer(ModContent.SPARK_BOLT.get(), SparkBoltRenderer::new);
        e.registerEntityRenderer(ModContent.RING.get(), ShapeRenderers.Ring::new);
        e.registerEntityRenderer(ModContent.SLASH.get(), ShapeRenderers.Slash::new);
        e.registerEntityRenderer(ModContent.FLAME_ARROW.get(), ShapeRenderers.Arrow::new);
        e.registerEntityRenderer(ModContent.DOMAIN.get(), DomainRenderer::new);
        e.registerEntityRenderer(ModContent.PACHINKO_BALL.get(), GambleRenderers.Ball::new);
        e.registerEntityRenderer(ModContent.DOORS.get(), GambleRenderers.Doors::new);
        e.registerEntityRenderer(ModContent.SEVERED_LIMB.get(), SeveredLimbRenderer::new);
        e.registerEntityRenderer(ModContent.BLOOD_ORB.get(), BloodRenderers.Orb::new);
        e.registerEntityRenderer(ModContent.BLOOD_BEAM.get(), BloodRenderers.Beam::new);
        e.registerEntityRenderer(ModContent.BLOOD_DISC.get(), BloodRenderers.Disc::new);
        e.registerEntityRenderer(ModContent.EMBER.get(), FlameRenderers.Ember::new);
        e.registerEntityRenderer(ModContent.VOLCANO.get(), FlameRenderers.Volcano::new);
        e.registerEntityRenderer(ModContent.METEOR.get(), FlameRenderers.Meteor::new);
        e.registerEntityRenderer(ModContent.SHIKIGAMI.get(), WaterRenderers.Shikigami::new);
        e.registerEntityRenderer(ModContent.WAVE.get(), WaterRenderers.Wave::new);
        e.registerEntityRenderer(ModContent.ICE.get(), IceRenderer::new);
    }

    @SubscribeEvent
    public static void layers(EntityRenderersEvent.AddLayers e) {
        for (String skin : e.getSkins()) {
            PlayerRenderer renderer = e.getSkin(skin);
            if (renderer != null) {
                renderer.addLayer(new HeldBlockLayer(renderer));
                renderer.addLayer(new Aura.Layer(renderer));
                renderer.addLayer(new WeaponAura.Layer(renderer));
            }
        }
    }

    @SubscribeEvent
    public static void baked(net.minecraftforge.client.event.ModelEvent.BakingCompleted e) {
        ShellMesh.clear(); // после смены ресурспака формы оружия читаются заново
    }

    @SubscribeEvent
    public static void particles(RegisterParticleProvidersEvent e) {
        e.registerSpriteSet(ModContent.CE_FLAME.get(), sprites -> new CEParticle.Provider(sprites, false));
        e.registerSpriteSet(ModContent.CE_SPARK.get(), sprites -> new CEParticle.Provider(sprites, true));
    }

    @SubscribeEvent
    public static void overlays(RegisterGuiOverlaysEvent e) {
        e.registerAboveAll("ce_hud", Hud::render);
    }
}

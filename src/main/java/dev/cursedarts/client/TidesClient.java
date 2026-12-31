package dev.cursedarts.client;

import dev.cursedarts.CursedArts;
import dev.cursedarts.net.Net;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.MovementInputUpdateEvent;
import net.minecraftforge.client.event.RenderPlayerEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Vector3f;

/** Раздутая голова и струя Pressurized Surge, а ещё бег по воде с энергией в ногах. */
@Mod.EventBusSubscriber(modid = CursedArts.MODID, value = Dist.CLIENT)
public final class TidesClient {
    private static final DustParticleOptions WATER = new DustParticleOptions(new Vector3f(0.15F, 0.45F, 1.0F), 1.3F);
    private static final DustParticleOptions FOAM = new DustParticleOptions(new Vector3f(0.75F, 0.9F, 1.0F), 0.9F);

    private static boolean spraying(Net.Visual v) { return v != null && (v.flags() & 8) != 0; }

    private static void head(HumanoidModel<?> model, float scale) {
        for (ModelPart part : new ModelPart[]{model.head, model.hat}) part.xScale = part.yScale = part.zScale = scale;
    }

    private static void scale(RenderPlayerEvent e, float scale) {
        head(e.getRenderer().getModel(), scale);
        LimbClient.armor(e.getRenderer()).forEach(piece -> head(piece, scale));
    }

    @SubscribeEvent
    public static void before(RenderPlayerEvent.Pre e) {
        Net.Visual v = ClientHandler.VISUALS.get(e.getEntity().getId());
        scale(e, v == null ? 1 : 1 + v.surge() / 100F * 0.7F);
    }

    @SubscribeEvent
    public static void after(RenderPlayerEvent.Post e) { scale(e, 1); }

    @SubscribeEvent
    public static void movement(MovementInputUpdateEvent e) {
        if (spraying(ClientHandler.VISUALS.get(e.getEntity().getId()))) e.getEntity().setSprinting(false);
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.isPaused()) return;
        waterWalk(mc.player);
        for (Player player : mc.level.players()) {
            if (spraying(ClientHandler.VISUALS.get(player.getId()))) stream(player);
        }
    }

    /** Пока в ногах достаточно энергии, вода держит как пол. Shift позволяет нырнуть. */
    private static void waterWalk(LocalPlayer p) {
        if (ClientHandler.data.legs() < 75 || p.isShiftKeyDown() || p.getAbilities().flying || p.isSpectator() || p.isPassenger()) return;
        Vec3 motion = p.getDeltaMovement();
        if (motion.y > 0.05) return; // прыжок
        BlockPos pos = BlockPos.containing(p.getX(), p.getY() - 0.15, p.getZ());
        FluidState fluid = p.level().getFluidState(pos);
        if (!fluid.is(FluidTags.WATER) || p.level().getFluidState(pos.above()).is(FluidTags.WATER)) return;
        double surface = pos.getY() + fluid.getHeight(p.level(), pos);
        boolean onTop = p.getY() >= surface - 0.3 && p.getY() <= surface + 0.1;
        boolean crossed = p.yo >= surface - 0.05 && p.getY() < surface;
        if (!onTop && !crossed) return;
        p.setPos(p.getX(), surface, p.getZ());
        p.setDeltaMovement(motion.x, 0, motion.z);
        p.setOnGround(true);
        p.fallDistance = 0;
        if ((motion.x * motion.x + motion.z * motion.z) > 0.005 && p.tickCount % 3 == 0) {
            p.level().addParticle(ParticleTypes.SPLASH, p.getX(), surface + 0.05, p.getZ(), 0, 0, 0);
        }
    }

    private static void stream(Player player) {
        Vec3 look = player.getViewVector(1);
        Vec3 mouth = player.getEyePosition().add(look.scale(0.4)).add(0, -0.2, 0);
        var random = player.getRandom();
        for (double d = random.nextDouble() * 0.2; d < 10; d += 0.2) {
            Vec3 at = mouth.add(look.scale(d));
            if (player.level().getBlockState(BlockPos.containing(at)).isSolid()) break;
            double spread = 0.05 + d * 0.025;
            player.level().addParticle(random.nextInt(4) == 0 ? FOAM : WATER,
                    at.x + (random.nextDouble() - 0.5) * spread, at.y + (random.nextDouble() - 0.5) * spread,
                    at.z + (random.nextDouble() - 0.5) * spread, 0, 0, 0);
            if (random.nextInt(8) == 0) player.level().addParticle(ParticleTypes.SPLASH, at.x, at.y, at.z, 0, 0, 0);
        }
    }
}

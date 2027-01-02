package dev.cursedarts.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.cursedarts.CursedArts;
import dev.cursedarts.entity.IceEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.MovementInputUpdateEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Лёд Ice Formation из обычных блоков. */
@Mod.EventBusSubscriber(modid = CursedArts.MODID, value = Dist.CLIENT)
public final class IceRenderer extends EntityRenderer<IceEntity> {
    private static final int BRIGHT = 0xF000F0;
    private final BlockRenderDispatcher blocks;

    IceRenderer(EntityRendererProvider.Context context) {
        super(context);
        blocks = context.getBlockRenderDispatcher();
    }

    /** Замороженный игрок не может ни идти, ни прыгать. */
    @SubscribeEvent
    public static void input(MovementInputUpdateEvent e) {
        var player = e.getEntity();
        if (player.level().getEntitiesOfClass(IceEntity.class, player.getBoundingBox().inflate(3),
                i -> i.kind() == IceEntity.SHELL && i.link() == player.getId()).isEmpty()) return;
        var input = e.getInput();
        input.forwardImpulse = 0;
        input.leftImpulse = 0;
        input.jumping = false;
        input.shiftKeyDown = false;
    }

    private void cube(PoseStack pose, MultiBufferSource buffer, Block block, float x, float y, float z, float sx, float sy, float sz) {
        pose.pushPose();
        pose.translate(x - sx / 2, y, z - sz / 2);
        pose.scale(sx, sy, sz);
        blocks.renderSingleBlock(block.defaultBlockState(), pose, buffer, BRIGHT, OverlayTexture.NO_OVERLAY);
        pose.popPose();
    }

    /** Шип от основания вверх: ступени всё тоньше. */
    private void spike(PoseStack pose, MultiBufferSource buffer, float height, float width) {
        int parts = 5;
        for (int i = 0; i < parts; i++) {
            float w = width * (1 - i / (float) parts * 0.85F);
            cube(pose, buffer, i == parts - 1 ? Blocks.BLUE_ICE : Blocks.PACKED_ICE, 0, height * i / parts, 0, w, height / parts, w);
        }
    }

    /** Куски льда разлетаются, падают на пол, лежат и постепенно исчезают. floor: высота пола от точки разлёта. */
    private void debris(PoseStack pose, MultiBufferSource buffer, RandomSource r, float t, int count, float spread, float lift, float floor) {
        for (int i = 0; i < count; i++) {
            double angle = r.nextDouble() * Math.PI * 2;
            float speed = spread * (0.4F + r.nextFloat()), up = lift * (0.5F + r.nextFloat());
            // у каждого куска своё время: все успевают сойти на нет до удаления сущности
            float shrink = Mth.clamp((18 + r.nextFloat() * 8 - t) / 9F, 0, 1);
            float size = (0.12F + r.nextFloat() * 0.22F) * shrink;
            float spin = r.nextFloat() * 360, tip = r.nextFloat() * 360;
            if (size <= 0) continue;
            float landed = (up + Mth.sqrt(up * up - 0.088F * floor)) / 0.044F; // когда кусок долетит до пола
            float flight = Math.min(t, landed);
            pose.pushPose();
            pose.translate(Math.cos(angle) * speed * flight, up * flight - 0.022F * flight * flight + size / 2, Math.sin(angle) * speed * flight);
            pose.mulPose(Axis.YP.rotationDegrees(spin + flight * 25));
            pose.mulPose(Axis.XP.rotationDegrees(tip + flight * 31));
            cube(pose, buffer, i % 2 == 0 ? Blocks.PACKED_ICE : Blocks.BLUE_ICE, 0, -size * 0.8F, 0, size, size * 1.6F, size);
            pose.popPose();
        }
    }

    /** Глыбы инея. При раскалывании осколки летят из тех же мест, где стояли глыбы. */
    private void rime(IceEntity ice, PoseStack pose, MultiBufferSource buffer, float since, float up, boolean broken) {
        RandomSource r = RandomSource.create(ice.getId() * 341873L); // та же раскладка, что и у целых глыб
        RandomSource pieces = RandomSource.create(ice.getId() * 7919L);
        int count = Math.min(40, (int) (ice.size() * ice.size() * 3) + 4);
        for (int i = 0; i < count; i++) {
            double angle = r.nextDouble() * Math.PI * 2, dist = Math.sqrt(r.nextDouble()) * ice.size();
            float h = 0.5F + r.nextFloat() * 1.1F, w = 0.3F + r.nextFloat() * 0.4F;
            float turn = r.nextFloat() * 90, lean = (r.nextFloat() - 0.5F) * 35;
            pose.pushPose();
            pose.translate(Math.cos(angle) * dist, -0.1, Math.sin(angle) * dist);
            if (broken) {
                pose.translate(0, h / 3, 0); // из середины глыбы
                debris(pose, buffer, pieces, since, 3, 0.045F, 0.24F, -h / 3);
            } else {
                pose.mulPose(Axis.YP.rotationDegrees(turn));
                pose.mulPose(Axis.XP.rotationDegrees(lean));
                cube(pose, buffer, i % 3 == 0 ? Blocks.BLUE_ICE : i % 3 == 1 ? Blocks.PACKED_ICE : Blocks.ICE, 0, 0, 0, w, h * up, w);
            }
            pose.popPose();
        }
    }

    /** Вечная мерзлота: всё стоит строго на замёрзших блоках. */
    private void field(IceEntity ice, float partial, float since, PoseStack pose, MultiBufferSource buffer) {
        Vec3 here = ice.getPosition(partial);
        var center = ice.blockPosition();
        float radius = Math.max(1, ice.size());
        for (var tile : ice.tiles.entrySet()) {
            var pos = tile.getKey();
            RandomSource r = RandomSource.create(pos.asLong() * 341873L);
            float dist = (float) Math.sqrt(Math.pow(pos.getX() - center.getX(), 2) + Math.pow(pos.getZ() - center.getZ(), 2));
            boolean edge = dist > radius - 1.3F, crystal = edge || r.nextInt(9) == 0;
            pose.pushPose();
            pose.translate(pos.getX() + 0.5 - here.x, pos.getY() + 1 - here.y, pos.getZ() + 0.5 - here.z);
            if (ice.state() == IceEntity.BURST) {
                if (r.nextInt(edge ? 1 : 3) == 0) debris(pose, buffer, r, since, edge ? 3 : 2, 0.05F, 0.3F, 0);
            } else {
                if (crystal) {
                    float up = Mth.clamp((ice.tickCount - tile.getValue() + partial) / 4F, 0, 1);
                    if (up > 0) {
                        float h = (edge ? 0.55F + r.nextFloat() * 0.55F : 0.25F + r.nextFloat() * 0.25F) * up;
                        pose.translate((r.nextFloat() - 0.5F) * 0.35F, 0, (r.nextFloat() - 0.5F) * 0.35F);
                        pose.mulPose(Axis.YP.rotationDegrees(r.nextFloat() * 90));
                        pose.mulPose(Axis.XP.rotationDegrees((r.nextFloat() - 0.5F) * 20));
                        spike(pose, buffer, h, edge ? 0.3F : 0.2F);
                    }
                }
            }
            pose.popPose();
        }
    }

    @Override
    public void render(IceEntity ice, float yaw, float partial, PoseStack pose, MultiBufferSource buffer, int light) {
        float age = ice.tickCount + partial;
        float since = ice.tickCount - ice.clientStateStart + partial;
        pose.pushPose();
        if (ice.state() == IceEntity.BURST && ice.kind() != IceEntity.SHELL && ice.kind() != IceEntity.FIELD) {
            RandomSource r = RandomSource.create(ice.getId() * 7919L);
            switch (ice.kind()) {
                case IceEntity.SPIKE -> {
                    pose.translate(0, 1, 0);
                    debris(pose, buffer, r, since, 26, 0.11F, 0.3F, -1);
                }
                case IceEntity.RIME -> rime(ice, pose, buffer, since, 1, true);
                default -> debris(pose, buffer, r, since, 14, 0.09F, 0.2F, -1.6F); // шип разбивается в воздухе: куски падают вниз
            }
            pose.popPose();
            return;
        }
        switch (ice.kind()) {
            case IceEntity.SHELL -> {
                if (ice.linked() instanceof LivingEntity target) {
                    follow(pose, ice, target.getPosition(partial), partial);
                    float w = target.getBbWidth() + 0.45F, h = target.getBbHeight() + 0.25F;
                    // от первого лица свой же блок не должен закрывать весь экран
                    boolean self = target == Minecraft.getInstance().player && Minecraft.getInstance().options.getCameraType().isFirstPerson();
                    if (self) h = target.getBbHeight() * 0.5F;
                    cube(pose, buffer, Blocks.ICE, 0, -0.02F, 0, w, h, w);
                }
            }
            case IceEntity.RIME -> {
                if (ice.state() == 1) rime(ice, pose, buffer, since, Math.min(1, since / 2F), false);
            }
            case IceEntity.SPIKE -> {
                float up = Math.min(1, age / 2.5F);
                spike(pose, buffer, 2.4F * up, 0.75F);
                for (int i = 0; i < 8; i++) {
                    pose.pushPose();
                    pose.mulPose(Axis.YP.rotationDegrees(i * 45 + 20));
                    pose.translate(0.4, 0, 0);
                    pose.mulPose(Axis.ZP.rotationDegrees(-28));
                    spike(pose, buffer, (0.8F + i % 2 * 0.4F) * up, 0.35F);
                    pose.popPose();
                }
            }
            case IceEntity.SHARD -> {
                Vec3 dir = ice.dir();
                boolean floating = ice.state() == IceEntity.FLOATING;
                if (floating) { // стоит остриём вверх и кренится против движения, как будто плывёт следом
                    double mx = ice.getX() - ice.xo, mz = ice.getZ() - ice.zo;
                    dir = new Vec3(-mx * 1.4 + Math.sin(age * 0.07) * 0.1, 1, -mz * 1.4 + Math.cos(age * 0.09) * 0.1).normalize();
                }
                pose.mulPose(Axis.YP.rotationDegrees((float) Math.toDegrees(Math.atan2(dir.x, dir.z))));
                pose.mulPose(Axis.XP.rotationDegrees(90 + (float) -Math.toDegrees(Math.asin(Mth.clamp(dir.y, -1, 1)))));
                if (floating) pose.mulPose(Axis.YP.rotationDegrees(age * 3));
                // середина шипа в точке сущности: воткнувшись, он входит наполовину
                pose.translate(0, -0.7, 0);
                spike(pose, buffer, 1.4F, 0.32F);
                cube(pose, buffer, Blocks.PACKED_ICE, 0, -0.25F, 0, 0.18F, 0.25F, 0.18F);
            }
            default -> field(ice, partial, since, pose, buffer);
        }
        pose.popPose();
    }

    /** Рисуем не там, где сущность по данным сервера, а там, где сейчас тот, за кем она следует. */
    private static void follow(PoseStack pose, IceEntity ice, Vec3 at, float partial) {
        Vec3 here = ice.getPosition(partial);
        pose.translate(at.x - here.x, at.y - here.y, at.z - here.z);
    }

    @Override
    public ResourceLocation getTextureLocation(IceEntity ice) { return TextureAtlas.LOCATION_BLOCKS; }
}

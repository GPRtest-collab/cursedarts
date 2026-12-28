package dev.cursedarts.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.cursedarts.entity.DoorsEntity;
import dev.cursedarts.entity.PachinkoBallEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

/** Шарики и двери Idle Death Gamble из обычных блоков. */
final class GambleRenderers {
    static final class Ball extends EntityRenderer<PachinkoBallEntity> {
        private final BlockRenderDispatcher blocks;

        Ball(EntityRendererProvider.Context context) {
            super(context);
            blocks = context.getBlockRenderDispatcher();
        }

        @Override
        public void render(PachinkoBallEntity ball, float yaw, float partial, PoseStack pose, MultiBufferSource buffer, int light) {
            float spin = (ball.tickCount + partial) * 35;
            pose.pushPose();
            pose.translate(0, 0.1, 0);
            pose.mulPose(Axis.YP.rotationDegrees(spin));
            pose.mulPose(Axis.XP.rotationDegrees(spin * 0.7F));
            pose.scale(0.2F, 0.2F, 0.2F);
            pose.translate(-0.5, -0.5, -0.5);
            blocks.renderSingleBlock((ball.gold() ? Blocks.GOLD_BLOCK : Blocks.IRON_BLOCK).defaultBlockState(),
                    pose, buffer, 0xF000F0, OverlayTexture.NO_OVERLAY);
            pose.popPose();
        }

        @Override
        public ResourceLocation getTextureLocation(PachinkoBallEntity ball) { return TextureAtlas.LOCATION_BLOCKS; }
    }

    static final class Doors extends EntityRenderer<DoorsEntity> {
        private static final float SPREAD = 2.4F, CLOSED = 0.03F, SIZE = 1.35F;
        private final BlockRenderDispatcher blocks;

        Doors(EntityRendererProvider.Context context) {
            super(context);
            blocks = context.getBlockRenderDispatcher();
        }

        @Override
        public void render(DoorsEntity doors, float yaw, float partial, PoseStack pose, MultiBufferSource buffer, int light) {
            float gap = SPREAD, height = 1.0F, broken = 0;
            float age = doors.tickCount + partial - doors.clientStateStart;
            if (doors.state() == DoorsEntity.SLAM) {
                float t = Mth.clamp(age / DoorsEntity.SLAM_TICKS, 0, 1);
                gap = Mth.lerp(t * t, SPREAD, CLOSED); // разгон к удару
            } else if (doors.state() == DoorsEntity.TRAMPOLINE) {
                gap = CLOSED;
                height = Mth.lerp(Math.min(1, age / 5F), 1.0F, 0.6F);
            } else if (doors.state() == DoorsEntity.BROKEN) {
                gap = CLOSED;
                height = 0.6F;
                broken = Mth.clamp(age / 8F, 0, 1);
                if (broken >= 1) return;
            }
            float appear = Math.min(1, (doors.tickCount + partial) / 5F);
            pose.pushPose();
            pose.translate(0, height, 0);
            pose.mulPose(Axis.YP.rotationDegrees(-doors.facing()));
            for (int side = -1; side <= 1; side += 2) {
                pose.pushPose();
                // внутренний край двери; обе лежат в одной горизонтальной плоскости
                pose.translate(side * (gap + broken * 1.6F), -broken * 0.7F, 0);
                pose.mulPose(Axis.ZP.rotationDegrees(-side * broken * 70));
                float size = SIZE * appear * (1 - broken);
                pose.scale(size, SIZE * (1 - broken), size);
                if (doors.gold()) {
                    pose.translate(side < 0 ? -1 : 0, 0, -1);
                    pose.scale(1, 3 / 16F, 2);
                    blocks.renderSingleBlock(Blocks.GOLD_BLOCK.defaultBlockState(), pose, buffer, 0xF000F0, OverlayTexture.NO_OVERLAY);
                } else {
                    // дверь на восток занимает x = 0..3/16, высота по y; кладём на бок: y становится z
                    pose.translate(side < 0 ? -1 : 0, 0, -1);
                    pose.mulPose(Axis.ZP.rotationDegrees(90)); // толщина смотрит вверх, высота вперёд
                    pose.mulPose(Axis.XP.rotationDegrees(90));
                    BlockState door = Blocks.IRON_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.EAST);
                    blocks.renderSingleBlock(door, pose, buffer, light, OverlayTexture.NO_OVERLAY);
                    pose.translate(0, 1, 0);
                    blocks.renderSingleBlock(door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER), pose, buffer, light,
                            OverlayTexture.NO_OVERLAY);
                }
                pose.popPose();
            }
            pose.popPose();
        }

        @Override
        public ResourceLocation getTextureLocation(DoorsEntity doors) { return TextureAtlas.LOCATION_BLOCKS; }
    }
}

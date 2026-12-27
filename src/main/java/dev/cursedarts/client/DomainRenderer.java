package dev.cursedarts.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.cursedarts.entity.DomainEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;

/** Интерьер территории: святилище из обычных блоков, лужа с отражением; у открытой — красный круг. */
final class DomainRenderer extends EntityRenderer<DomainEntity> {
    private record Piece(int x, int y, int z, BlockState state) {}

    private static final List<Piece> SHRINE = buildShrine();
    private final BlockRenderDispatcher blocks;

    DomainRenderer(EntityRendererProvider.Context context) {
        super(context);
        blocks = context.getBlockRenderDispatcher();
    }

    /** Собственный дизайн: помост на ступенях, колонны, двухъярусная крыша, фонари и алтарь. */
    private static List<Piece> buildShrine() {
        List<Piece> s = new ArrayList<>();
        for (int x = -3; x <= 3; x++) for (int z = -2; z <= 2; z++) add(s, x, 0, z, Blocks.POLISHED_BLACKSTONE_BRICKS);
        for (int x = -1; x <= 1; x++) add(s, x, 0, 3, Blocks.BLACKSTONE_SLAB);
        for (int x : new int[]{-3, 3}) {
            for (int z : new int[]{-2, 2}) for (int y = 1; y <= 3; y++) add(s, x, y, z, Blocks.STRIPPED_CRIMSON_STEM);
            add(s, x, 1, 3, Blocks.CHISELED_POLISHED_BLACKSTONE);
            add(s, x, 2, 3, Blocks.SOUL_LANTERN);
        }
        for (int x = -2; x <= 2; x++) for (int y = 1; y <= 3; y++) add(s, x, y, -2, Blocks.CRIMSON_PLANKS);
        for (int x = -4; x <= 4; x++) for (int z = -3; z <= 3; z++) add(s, x, 4, z, Blocks.DEEPSLATE_TILE_SLAB);
        for (int x = -2; x <= 2; x++) for (int z = -1; z <= 1; z++) add(s, x, 5, z, Math.abs(x) == 2 ? Blocks.RED_NETHER_BRICKS : Blocks.NETHER_BRICKS);
        for (int x = -3; x <= 3; x++) for (int z = -2; z <= 2; z++) add(s, x, 6, z, Blocks.DEEPSLATE_TILE_SLAB);
        for (int x = -1; x <= 1; x++) add(s, x, 7, 0, Blocks.POLISHED_BLACKSTONE_BRICK_SLAB);
        add(s, 0, 8, 0, Blocks.LIGHTNING_ROD);
        add(s, -4, 5, 0, Blocks.SHROOMLIGHT);
        add(s, 4, 5, 0, Blocks.SHROOMLIGHT);
        add(s, 0, 1, -1, Blocks.GILDED_BLACKSTONE);
        add(s, 0, 2, -1, Blocks.REDSTONE_BLOCK);
        add(s, -1, 1, -1, Blocks.RED_CANDLE);
        add(s, 1, 1, -1, Blocks.RED_CANDLE);
        return s;
    }

    private static void add(List<Piece> list, int x, int y, int z, Block block) {
        list.add(new Piece(x, y, z, block.defaultBlockState()));
    }

    @Override
    public void render(DomainEntity domain, float yaw, float partial, PoseStack pose, MultiBufferSource buffer, int light) {
        float age = domain.tickCount + partial;
        float distance = domain.open() ? 7 : domain.radius() - 6;
        if (domain.theme() == 1) {
            gamble(domain, age, distance, pose, buffer);
            return;
        }

        if (domain.open()) {
            // круг расходится до границы и медленно гаснет
            float grow = Math.min(1, age / 30F);
            float fade = Math.max(0.12F, 1 - Math.max(0, age - 40) / 60F);
            VertexConsumer c = buffer.getBuffer(BoltRenderType.SHELL);
            annulus(c, pose.last().pose(), domain.radius() * grow, 1.6F, 0.04F, 0.9F, 0.05F, 0.08F, 0.8F * fade);
            disc(c, pose.last().pose(), domain.radius() * grow, 0.03F, 0.6F, 0.0F, 0.02F, 0.22F * fade);
        } else if (age > DomainEntity.BUILD_TICKS * 0.6F) {
            puddle(domain, age - DomainEntity.BUILD_TICKS * 0.6F, pose, buffer);
        }

        // святилище поднимается из пола позади владельца и слегка "отражается" под ним
        float rise = Mth.clamp((age - 12) / 30F, 0, 1);
        if (rise <= 0) return;
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-domain.facing()));
        pose.translate(0, 0, -distance);
        structure(pose, buffer, (rise - 1) * 9);
        pose.popPose();
    }

    /** Территория Idle Death Gamble: золотой зал и огромный игровой автомат за спиной. */
    private void gamble(DomainEntity domain, float age, float distance, PoseStack pose, MultiBufferSource buffer) {
        float appear = Mth.clamp((age - DomainEntity.BUILD_TICKS * 0.6F) / 20F, 0, 1);
        if (appear > 0) {
            VertexConsumer c = buffer.getBuffer(BoltRenderType.SHELL);
            Matrix4f m = pose.last().pose();
            float radius = domain.radius() - 1;
            disc(c, m, radius * appear, 0.02F, 0.30F, 0.16F, 0.02F, 0.6F * appear);
            for (int i = 1; i <= 4; i++) { // бегущие золотые кольца
                float phase = (age * 0.015F + i / 4F) % 1F;
                annulus(c, m, 1 + phase * (radius - 1), 0.18F, 0.04F, 1.0F, 0.82F, 0.25F, 0.55F * (1 - phase) * appear);
            }
        }
        float rise = Mth.clamp((age - 12) / 30F, 0, 1);
        if (rise <= 0) return;
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-domain.facing()));
        pose.translate(0, (rise - 1) * 9, -distance);
        BlockState gold = Blocks.GOLD_BLOCK.defaultBlockState();
        BlockState dark = Blocks.POLISHED_BLACKSTONE.defaultBlockState();
        for (int x = -5; x <= 5; x++) {
            for (int y = 0; y <= 6; y++) {
                if (y + (rise - 1) * 9 < 0) continue;
                boolean window = y >= 2 && y <= 4 && Math.abs(x) <= 4 && x % 2 == 0 && Math.abs(x) != 4;
                if (!window) block(pose, buffer, x, y, 0, 1, Math.abs(x) == 5 || y == 0 || y == 6 ? gold : dark);
            }
        }
        for (int x = -5; x <= 5; x++) { // гирлянда
            boolean on = ((int) (age / 4) + x) % 2 == 0;
            block(pose, buffer, x, 7, 0, 1, (on ? Blocks.SHROOMLIGHT : Blocks.PEARLESCENT_FROGLIGHT).defaultBlockState());
        }
        BlockState[] symbols = {Blocks.EMERALD_BLOCK.defaultBlockState(), Blocks.DIAMOND_BLOCK.defaultBlockState(),
                Blocks.REDSTONE_BLOCK.defaultBlockState(), Blocks.LAPIS_BLOCK.defaultBlockState(), Blocks.GOLD_BLOCK.defaultBlockState(),
                Blocks.AMETHYST_BLOCK.defaultBlockState(), Blocks.SEA_LANTERN.defaultBlockState()};
        int reels = domain.reels();
        int[] digits = {reels / 100 % 10, reels / 10 % 10, reels % 10};
        for (int i = 0; i < 3; i++) {
            float x = (i - 1) * 2;
            for (int y = 2; y <= 4; y++) { // в каждом окне три символа, средний — выпавший
                int symbol = Math.floorMod(digits[i] - 1 + y - 3, symbols.length);
                block(pose, buffer, x, y + 0.1F, 0, 0.8F, symbols[symbol]);
            }
        }
        for (int x : new int[]{-2, 0, 2}) block(pose, buffer, x, 3.25F, 0.55F, 0.25F, Blocks.GLOWSTONE.defaultBlockState());
        pose.popPose();
    }

    private void block(PoseStack pose, MultiBufferSource buffer, float x, float y, float z, float size, BlockState state) {
        pose.pushPose();
        pose.translate(x, y, z);
        pose.scale(size, size, size);
        pose.translate(-0.5, 0, -0.5);
        blocks.renderSingleBlock(state, pose, buffer, 0xF000F0, OverlayTexture.NO_OVERLAY);
        pose.popPose();
    }

    private void structure(PoseStack pose, MultiBufferSource buffer, float sink) {
        for (Piece p : SHRINE) {
            if (p.y() + sink < 0) continue; // ещё под полом
            pose.pushPose();
            pose.translate(p.x() - 0.5, p.y() + sink, p.z() - 0.5);
            blocks.renderSingleBlock(p.state(), pose, buffer, 0xF000F0, OverlayTexture.NO_OVERLAY);
            pose.popPose();
        }
    }

    private void puddle(DomainEntity domain, float age, PoseStack pose, MultiBufferSource buffer) {
        float appear = Math.min(1, age / 20F);
        float radius = domain.radius() - 1;
        VertexConsumer c = buffer.getBuffer(BoltRenderType.SHELL);
        Matrix4f m = pose.last().pose();
        disc(c, m, radius * appear, 0.02F, 0.22F, 0.0F, 0.02F, 0.72F * appear);

        // отражение святилища: тёмный перевёрнутый силуэт, растянутый по поверхности воды
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-domain.facing()));
        pose.translate(0, 0.035, -(radius - 5));
        Matrix4f mm = pose.last().pose();
        for (Piece p : SHRINE) {
            if (p.z() < 0 && p.y() < 4) continue;
            float wave = Mth.sin(age * 0.12F + p.y() * 1.3F) * 0.12F;
            float z = 2.5F + p.y() * 0.75F;
            quad(c, mm, p.x() - 0.5F + wave, z, p.x() + 0.5F + wave, z + 0.75F, p.y() * 0.001F,
                    0.02F, 0.0F, 0.0F, 0.4F * appear);
        }
        pose.popPose();

        for (int i = 0; i < 6; i++) { // круги на воде
            float phase = (age * 0.02F + i / 6F) % 1F;
            float ox = Mth.sin(i * 2.4F) * radius * 0.5F, oz = Mth.cos(i * 4.1F) * radius * 0.5F;
            pose.pushPose();
            pose.translate(ox, 0, oz);
            annulus(c, pose.last().pose(), 0.3F + phase * 2.5F, 0.12F, 0.05F, 1.0F, 0.45F, 0.45F, 0.35F * (1 - phase) * appear);
            pose.popPose();
        }
    }

    private static void vertex(VertexConsumer c, Matrix4f m, float x, float y, float z, float r, float g, float b, float a) {
        c.vertex(m, x, y, z).color(r, g, b, a).endVertex();
    }

    private static void quad(VertexConsumer c, Matrix4f m, float x0, float z0, float x1, float z1, float y,
                             float r, float g, float b, float a) {
        vertex(c, m, x0, y, z0, r, g, b, a);
        vertex(c, m, x1, y, z0, r, g, b, a);
        vertex(c, m, x1, y, z1, r, g, b, a);
        vertex(c, m, x0, y, z1, r, g, b, a);
    }

    private static void annulus(VertexConsumer c, Matrix4f m, float radius, float width, float y,
                                float r, float g, float b, float a) {
        float inner = Math.max(0, radius - width);
        for (int i = 0; i < 64; i++) {
            float t0 = Mth.TWO_PI * i / 64, t1 = Mth.TWO_PI * (i + 1) / 64;
            vertex(c, m, Mth.cos(t0) * radius, y, Mth.sin(t0) * radius, r, g, b, a);
            vertex(c, m, Mth.cos(t1) * radius, y, Mth.sin(t1) * radius, r, g, b, a);
            vertex(c, m, Mth.cos(t1) * inner, y, Mth.sin(t1) * inner, r, g, b, 0);
            vertex(c, m, Mth.cos(t0) * inner, y, Mth.sin(t0) * inner, r, g, b, 0);
        }
    }

    private static void disc(VertexConsumer c, Matrix4f m, float radius, float y, float r, float g, float b, float a) {
        for (int i = 0; i < 64; i++) {
            float t0 = Mth.TWO_PI * i / 64, t1 = Mth.TWO_PI * (i + 1) / 64;
            vertex(c, m, 0, y, 0, r, g, b, a);
            vertex(c, m, Mth.cos(t0) * radius, y, Mth.sin(t0) * radius, r, g, b, a);
            vertex(c, m, Mth.cos(t1) * radius, y, Mth.sin(t1) * radius, r, g, b, a);
            vertex(c, m, 0, y, 0, r, g, b, a);
        }
    }

    @Override
    public ResourceLocation getTextureLocation(DomainEntity entity) { return TextureAtlas.LOCATION_BLOCKS; }
}

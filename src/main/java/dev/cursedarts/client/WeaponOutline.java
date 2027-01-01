package dev.cursedarts.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.cursedarts.CursedArts;
import dev.cursedarts.core.ModContent;
import dev.cursedarts.core.Weapons;
import dev.cursedarts.net.Net;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ModelEvent;
import net.minecraftforge.client.model.BakedModelWrapper;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Светящаяся обводка цвета CE вокруг напитанного меча, топора, катаны и ножен. */
@Mod.EventBusSubscriber(modid = CursedArts.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class WeaponOutline {
    private static final Map<String, Halo> CACHE = new HashMap<>();

    @SubscribeEvent
    public static void models(ModelEvent.ModifyBakingResult e) {
        CACHE.clear();
        List<ResourceLocation> items = new ArrayList<>();
        for (String tier : new String[]{"wooden", "stone", "iron", "golden", "diamond", "netherite"}) {
            items.add(new ResourceLocation(tier + "_sword"));
            items.add(new ResourceLocation(tier + "_axe"));
        }
        items.add(ForgeRegistries.ITEMS.getKey(ModContent.KATANA.get()));
        items.add(ForgeRegistries.ITEMS.getKey(ModContent.SAYA.get()));
        for (ResourceLocation id : items) {
            e.getModels().computeIfPresent(new ModelResourceLocation(id, "inventory"), (key, model) -> new Imbued(model));
        }
    }

    private static final class Imbued extends BakedModelWrapper<BakedModel> {
        private final ItemOverrides overrides = new ItemOverrides() {
            @Override
            public BakedModel resolve(BakedModel model, ItemStack stack, @Nullable ClientLevel level, @Nullable LivingEntity entity, int seed) {
                BakedModel base = originalModel.getOverrides().resolve(originalModel, stack, level, entity, seed);
                if (base == null) base = originalModel;
                int color = glow(stack, entity);
                return color < 0 ? base : new Glowing(base, halo(base, color));
            }
        };

        Imbued(BakedModel original) {
            super(original);
        }

        @Override
        public ItemOverrides getOverrides() {
            return overrides;
        }
    }

    /** Цвет обводки или -1, если этот предмет в руке не напитан. */
    private static int glow(ItemStack stack, @Nullable LivingEntity entity) {
        if (entity == null) return -1;
        Net.Visual v = ClientHandler.VISUALS.get(entity.getId());
        if (v == null) return -1;
        if (v.weaponMain() >= Weapons.MIN && ItemStack.matches(stack, entity.getMainHandItem())) return v.color();
        if (v.weaponOff() >= Weapons.MIN && ItemStack.matches(stack, entity.getOffhandItem())) return v.color();
        return -1;
    }

    private static final class Glowing extends BakedModelWrapper<BakedModel> {
        private final Halo halo;

        Glowing(BakedModel base, Halo halo) {
            super(base);
            this.halo = halo;
        }

        @Override
        public BakedModel applyTransform(ItemDisplayContext context, PoseStack pose, boolean leftHand) {
            originalModel.applyTransform(context, pose, leftHand);
            return this;
        }

        @Override
        public List<BakedModel> getRenderPasses(ItemStack stack, boolean fabulous) {
            return List.of(originalModel, halo);
        }
    }

    /** Только пиксели вокруг силуэта предмета, отдельным проходом. */
    private static final class Halo extends BakedModelWrapper<BakedModel> {
        private final List<BakedQuad> quads;

        Halo(BakedModel base, List<BakedQuad> quads) {
            super(base);
            this.quads = quads;
        }

        @Override
        public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random) {
            return side == null ? quads : List.of();
        }

        @Override
        public List<RenderType> getRenderTypes(ItemStack stack, boolean fabulous) {
            return List.of(Sheets.cutoutBlockSheet());
        }
    }

    private static Halo halo(BakedModel model, int color) {
        ResourceLocation name = model.getParticleIcon().contents().name();
        return CACHE.computeIfAbsent(name + "#" + color, k -> new Halo(model, build(name, color)));
    }

    private static List<BakedQuad> build(ResourceLocation name, int color) {
        List<BakedQuad> quads = new ArrayList<>();
        ResourceLocation file = new ResourceLocation(name.getNamespace(), "textures/" + name.getPath() + ".png");
        TextureAtlasSprite white = Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(CursedArts.id("block/ce_white"));
        try (InputStream in = Minecraft.getInstance().getResourceManager().open(file); NativeImage image = NativeImage.read(in)) {
            int w = image.getWidth(), h = Math.min(image.getHeight(), w);
            int reach = w >= 32 ? 2 : 1;
            for (int y = -reach; y < h + reach; y++) {
                for (int x = -reach; x < w + reach; x++) {
                    if (solid(image, x, y, w, h) || !near(image, x, y, w, h, reach)) continue;
                    float x0 = (float) x / w, x1 = (float) (x + 1) / w, y0 = 1 - (float) (y + 1) / h, y1 = 1 - (float) y / h;
                    quads.add(quad(white, color, x0, y0, x1, y1, 8.5F / 16, true));
                    quads.add(quad(white, color, x0, y0, x1, y1, 7.5F / 16, false));
                }
            }
        } catch (java.io.IOException ignored) {
            // без картинки обводки просто не будет
        }
        return quads;
    }

    private static boolean solid(NativeImage image, int x, int y, int w, int h) {
        return x >= 0 && y >= 0 && x < w && y < h && (image.getPixelRGBA(x, y) >>> 24) > 25;
    }

    private static boolean near(NativeImage image, int x, int y, int w, int h, int reach) {
        for (int dy = -reach; dy <= reach; dy++) {
            for (int dx = -reach; dx <= reach; dx++) {
                if (Math.abs(dx) + Math.abs(dy) <= reach && solid(image, x + dx, y + dy, w, h)) return true;
            }
        }
        return false;
    }

    private static BakedQuad quad(TextureAtlasSprite sprite, int color, float x0, float y0, float x1, float y1, float z, boolean front) {
        int abgr = 0xFF000000 | (color & 0xFF) << 16 | color & 0xFF00 | color >> 16 & 0xFF;
        float[][] corners = front ? new float[][]{{x0, y1}, {x0, y0}, {x1, y0}, {x1, y1}}
                : new float[][]{{x1, y1}, {x1, y0}, {x0, y0}, {x0, y1}};
        int[] data = new int[32];
        for (int i = 0; i < 4; i++) {
            int o = i * 8;
            data[o] = Float.floatToRawIntBits(corners[i][0]);
            data[o + 1] = Float.floatToRawIntBits(corners[i][1]);
            data[o + 2] = Float.floatToRawIntBits(z);
            data[o + 3] = abgr;
            data[o + 4] = Float.floatToRawIntBits(sprite.getU(8));
            data[o + 5] = Float.floatToRawIntBits(sprite.getV(8));
            data[o + 6] = 0xF000F0; // полная яркость
            data[o + 7] = front ? 0x007F0000 : 0x00810000;
        }
        return new BakedQuad(data, -1, front ? Direction.SOUTH : Direction.NORTH, sprite, false);
    }
}

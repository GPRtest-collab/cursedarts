package dev.cursedarts.core;

import com.mojang.serialization.Codec;
import dev.cursedarts.CursedArts;
import dev.cursedarts.entity.*;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class ModContent {
    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, CursedArts.MODID);
    private static final DeferredRegister<ParticleType<?>> PARTICLES = DeferredRegister.create(ForgeRegistries.PARTICLE_TYPES, CursedArts.MODID);
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, CursedArts.MODID);
    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, CursedArts.MODID);

    public static final RegistryObject<Block> DOMAIN_BARRIER = BLOCKS.register("domain_barrier",
            () -> new DomainBarrierBlock(BlockBehaviour.Properties.of().strength(-1.0F, 3600000.0F).noLootTable()
                    .sound(SoundType.GLASS).lightLevel(s -> 9).isValidSpawn((s, l, p, t) -> false)
                    .pushReaction(PushReaction.BLOCK)));

    public static final RegistryObject<Block> DOMAIN_BARRIER_WHITE = BLOCKS.register("domain_barrier_white",
            () -> new DomainBarrierBlock(BlockBehaviour.Properties.of().strength(-1.0F, 3600000.0F).noLootTable()
                    .sound(SoundType.GLASS).lightLevel(s -> 15).emissiveRendering((s, l, p) -> true).isValidSpawn((s, l, p, t) -> false)
                    .pushReaction(PushReaction.BLOCK)));
    public static final RegistryObject<Block> DOMAIN_ROCK = scenery("domain_rock", 0);
    public static final RegistryObject<Block> DOMAIN_STONE = scenery("domain_stone", 0);
    public static final RegistryObject<Block> DOMAIN_MAGMA = scenery("domain_magma", 9);
    public static final RegistryObject<Block> DOMAIN_LAVA = BLOCKS.register("domain_lava",
            () -> new DomainLavaBlock(BlockBehaviour.Properties.of().strength(-1.0F, 3600000.0F).noLootTable()
                    .noCollission().noOcclusion().lightLevel(s -> 15).emissiveRendering((s, l, p) -> true)
                    .pushReaction(PushReaction.BLOCK)));
    public static final RegistryObject<Block> EMBER_FIRE = BLOCKS.register("ember_fire",
            () -> new EmberFireBlock(BlockBehaviour.Properties.of().instabreak().noLootTable().replaceable()
                    .noCollission().noOcclusion().lightLevel(s -> 7).sound(SoundType.WOOL)
                    .pushReaction(PushReaction.DESTROY)));
    public static final RegistryObject<Block> DOMAIN_FIRE = BLOCKS.register("domain_fire",
            () -> new DomainFireBlock(BlockBehaviour.Properties.of().strength(-1.0F, 3600000.0F).noLootTable()
                    .noCollission().noOcclusion().lightLevel(s -> 15).emissiveRendering((s, l, p) -> true)
                    .pushReaction(PushReaction.BLOCK)));

    public static final RegistryObject<Block> SEA_SAND = scenery("sea_sand", 0);
    public static final RegistryObject<Block> SEA_DEEP = scenery("sea_deep", 0);
    public static final RegistryObject<Block> SEA_SKY = scenery("sea_sky", 8);
    public static final RegistryObject<Block> SEA_CLOUD = scenery("sea_cloud", 8);
    public static final RegistryObject<Block> SEA_TRUNK = scenery("sea_trunk", 0);
    public static final RegistryObject<Block> SEA_LEAVES = BLOCKS.register("sea_leaves",
            () -> new DomainBarrierBlock(BlockBehaviour.Properties.of().strength(-1.0F, 3600000.0F).noLootTable()
                    .sound(SoundType.GRASS).noOcclusion().isValidSpawn((s, l, p, t) -> false).pushReaction(PushReaction.BLOCK)));

    /** Декорации территории: неломаемые и исчезают вместе с ней. Светящиеся рисуются в полную яркость. */
    private static RegistryObject<Block> scenery(String name, int light) {
        return BLOCKS.register(name, () -> {
            BlockBehaviour.Properties props = BlockBehaviour.Properties.of().strength(-1.0F, 3600000.0F).noLootTable()
                    .sound(SoundType.STONE).lightLevel(s -> light).isValidSpawn((s, l, p, t) -> false)
                    .pushReaction(PushReaction.BLOCK);
            if (light > 0) props.emissiveRendering((s, l, p) -> true);
            return new DomainBarrierBlock(props);
        });
    }

    public static final RegistryObject<EntityType<SeveredLimbEntity>> SEVERED_LIMB =
            entity("severed_limb", SeveredLimbEntity::new, 0.3F, 2, false);

    public static final RegistryObject<EntityType<InfusedBlockEntity>> INFUSED_BLOCK =
            entity("infused_block", InfusedBlockEntity::new, 0.4F, 1, true);
    public static final RegistryObject<EntityType<SparkBoltEntity>> SPARK_BOLT = entity("spark_bolt", SparkBoltEntity::new, 0.1F, 20, false);
    public static final RegistryObject<EntityType<RingEntity>> RING = entity("air_ring", RingEntity::new, 0.1F, 20, false);
    public static final RegistryObject<EntityType<SlashEntity>> SLASH = entity("slash", SlashEntity::new, 0.1F, 10, false);
    public static final RegistryObject<EntityType<FlameArrowEntity>> FLAME_ARROW = entity("flame_arrow", FlameArrowEntity::new, 0.3F, 1, false);
    public static final RegistryObject<EntityType<DomainEntity>> DOMAIN = entity("domain", DomainEntity::new, 0.1F, 20, false);

    public static final RegistryObject<EntityType<PachinkoBallEntity>> PACHINKO_BALL =
            entity("pachinko_ball", PachinkoBallEntity::new, 0.2F, 2, false);
    public static final RegistryObject<EntityType<DoorsEntity>> DOORS = entity("doors", DoorsEntity::new, 0.1F, 1, false);

    public static final RegistryObject<EntityType<BloodOrbEntity>> BLOOD_ORB = entity("blood_orb", BloodOrbEntity::new, 0.3F, 1, false);
    public static final RegistryObject<EntityType<BloodBeamEntity>> BLOOD_BEAM = entity("blood_beam", BloodBeamEntity::new, 0.1F, 1, false);
    public static final RegistryObject<EntityType<BloodDiscEntity>> BLOOD_DISC = entity("blood_disc", BloodDiscEntity::new, 0.6F, 1, false);

    public static final RegistryObject<EntityType<EmberEntity>> EMBER = entity("ember", EmberEntity::new, 0.2F, 1, false);
    public static final RegistryObject<EntityType<VolcanoEntity>> VOLCANO = entity("volcano", VolcanoEntity::new, 0.6F, 10, false);
    public static final RegistryObject<EntityType<MeteorEntity>> METEOR = entity("meteor", MeteorEntity::new, 1.0F, 1, false);
    public static final RegistryObject<EntityType<ShikigamiEntity>> SHIKIGAMI = entity("shikigami", ShikigamiEntity::new, 0.4F, 1, false);
    public static final RegistryObject<EntityType<WaveEntity>> WAVE = entity("tidal_wave", WaveEntity::new, 1.0F, 10, false);

    public static final RegistryObject<ParticleType<CEOptions>> CE_FLAME = particle("ce_flame");
    public static final RegistryObject<ParticleType<CEOptions>> CE_SPARK = particle("ce_spark");

    public static final RegistryObject<Item> BOOGIE_WOOGIE_SEAL = seal("boogie_woogie");
    public static final RegistryObject<Item> SHRINE_SEAL = seal("shrine");
    public static final RegistryObject<Item> IDLE_DEATH_GAMBLE_SEAL = seal("idle_death_gamble");
    public static final RegistryObject<Item> BLOOD_MANIPULATION_SEAL = seal("blood_manipulation");
    public static final RegistryObject<Item> DISASTER_FLAMES_SEAL = seal("disaster_flames");
    public static final RegistryObject<Item> DISASTER_TIDES_SEAL = seal("disaster_tides");

    public static final RegistryObject<Item> KATANA = ITEMS.register("katana", () -> new KatanaItem(new Item.Properties()));
    public static final RegistryObject<Item> SAYA = ITEMS.register("saya", () -> new SayaItem(new Item.Properties().stacksTo(1)));

    private static <T extends Entity> RegistryObject<EntityType<T>> entity(String name, EntityType.EntityFactory<T> factory,
                                                                          float size, int interval, boolean save) {
        return ENTITIES.register(name, () -> {
            EntityType.Builder<T> b = EntityType.Builder.of(factory, MobCategory.MISC)
                    .sized(size, size).clientTrackingRange(8).updateInterval(interval);
            if (!save) b.noSave();
            return b.build(name);
        });
    }

    private static RegistryObject<ParticleType<CEOptions>> particle(String name) {
        return PARTICLES.register(name, () -> new ParticleType<CEOptions>(true, CEOptions.DESERIALIZER) {
            @Override
            public Codec<CEOptions> codec() {
                ParticleType<CEOptions> self = this;
                return Codec.INT.xmap(c -> new CEOptions(self, c), CEOptions::color);
            }
        });
    }

    private static RegistryObject<Item> seal(String technique) {
        return ITEMS.register(technique + "_seal", () -> new TechniqueSealItem(technique, new Item.Properties().stacksTo(1)));
    }

    public static void register(IEventBus bus) {
        ENTITIES.register(bus);
        PARTICLES.register(bus);
        ITEMS.register(bus);
        BLOCKS.register(bus);
        bus.addListener((BuildCreativeModeTabContentsEvent e) -> {
            if (e.getTabKey() == CreativeModeTabs.COMBAT) {
                e.accept(KATANA);
                e.accept(SAYA);
            }
            if (e.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) {
                e.accept(BOOGIE_WOOGIE_SEAL);
                e.accept(SHRINE_SEAL);
                e.accept(IDLE_DEATH_GAMBLE_SEAL);
                e.accept(BLOOD_MANIPULATION_SEAL);
                e.accept(DISASTER_FLAMES_SEAL);
                e.accept(DISASTER_TIDES_SEAL);
            }
        });
    }
}

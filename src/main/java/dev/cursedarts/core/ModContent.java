package dev.cursedarts.core;

import dev.cursedarts.CursedArts;
import dev.cursedarts.entity.InfusedBlockEntity;
import dev.cursedarts.entity.SparkBoltEntity;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.SimpleParticleType;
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

    public static final RegistryObject<EntityType<InfusedBlockEntity>> INFUSED_BLOCK = ENTITIES.register("infused_block",
            () -> EntityType.Builder.<InfusedBlockEntity>of(InfusedBlockEntity::new, MobCategory.MISC)
                    .sized(0.4F, 0.4F).clientTrackingRange(8).updateInterval(1).build("infused_block"));
    public static final RegistryObject<EntityType<SparkBoltEntity>> SPARK_BOLT = ENTITIES.register("spark_bolt",
            () -> EntityType.Builder.<SparkBoltEntity>of(SparkBoltEntity::new, MobCategory.MISC)
                    .sized(0.1F, 0.1F).clientTrackingRange(8).updateInterval(20).noSave().build("spark_bolt"));

    public static final RegistryObject<SimpleParticleType> CE_FLAME = PARTICLES.register("ce_flame", () -> new SimpleParticleType(false));
    public static final RegistryObject<SimpleParticleType> CE_SPARK = PARTICLES.register("ce_spark", () -> new SimpleParticleType(true));

    public static final RegistryObject<Item> CLAP_SEAL = ITEMS.register("clap_seal",
            () -> new TechniqueSealItem("clapshift", new Item.Properties().stacksTo(1)));

    public static void register(IEventBus bus) {
        ENTITIES.register(bus);
        PARTICLES.register(bus);
        ITEMS.register(bus);
        bus.addListener((BuildCreativeModeTabContentsEvent e) -> {
            if (e.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) e.accept(CLAP_SEAL);
        });
    }
}

package dev.cursedarts;

import dev.cursedarts.core.CEConfig;
import dev.cursedarts.core.ModContent;
import dev.cursedarts.net.Net;
import dev.cursedarts.technique.Techniques;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;

@Mod(CursedArts.MODID)
public class CursedArts {
    public static final String MODID = "cursedarts";

    public CursedArts() {
        IEventBus bus = FMLJavaModLoadingContext.get().getModEventBus();
        ModContent.register(bus);
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON, CEConfig.SPEC);
        Techniques.bootstrap();
        Net.register();
        SelfTest.registerIfRequested();
    }

    public static ResourceLocation id(String path) {
        return new ResourceLocation(MODID, path);
    }
}

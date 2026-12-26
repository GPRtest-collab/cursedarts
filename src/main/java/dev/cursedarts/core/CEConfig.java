package dev.cursedarts.core;

import net.minecraftforge.common.ForgeConfigSpec;

public final class CEConfig {
    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.DoubleValue SPARK_CHANCE, MOB_TECHNIQUE_CHANCE, MOB_REINFORCE_CHANCE;
    public static final ForgeConfigSpec.IntValue MAX_CE;
    public static final ForgeConfigSpec.BooleanValue GROUND_DAMAGE;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();
        MAX_CE = b.comment("Запас проклятой энергии").defineInRange("maxCe", 300, 100, 10000);
        SPARK_CHANCE = b.comment("Базовый шанс чёрного разряда").defineInRange("sparkChance", 0.05, 0.0, 1.0);
        MOB_TECHNIQUE_CHANCE = b.comment("Шанс, что враждебный моб получит технику").defineInRange("mobTechniqueChance", 0.05, 0.0, 1.0);
        MOB_REINFORCE_CHANCE = b.comment("Шанс, что враждебный моб будет усиливать удары CE").defineInRange("mobReinforceChance", 0.08, 0.0, 1.0);
        GROUND_DAMAGE = b.comment("Повреждать ли землю при рывках").define("groundDamage", true);
        SPEC = b.build();
    }
}

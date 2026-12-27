package dev.cursedarts.core;

import net.minecraftforge.common.ForgeConfigSpec;

public final class CEConfig {
    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.DoubleValue SPARK_CHANCE, MOB_BOOGIE_CHANCE, MOB_SHRINE_CHANCE, MOB_GAMBLE_CHANCE, MOB_REINFORCE_CHANCE, CHARGE_COST;
    public static final ForgeConfigSpec.IntValue MAX_CE;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();
        MAX_CE = b.comment("Запас проклятой энергии (без Realistic Death)").defineInRange("maxCe", 300, 100, 2000);
        CHARGE_COST = b.comment("Сколько CE стоит 1 единица заряда части тела (полный заряд = 100 единиц)").defineInRange("chargeCost", 0.35, 0.05, 5.0);
        SPARK_CHANCE = b.comment("Базовый шанс Black Flash").defineInRange("sparkChance", 0.05, 0.0, 1.0);
        MOB_BOOGIE_CHANCE = b.comment("Шанс, что враждебный моб получит Boogie Woogie").defineInRange("mobChanceBoogieWoogie", 0.30, 0.0, 1.0);
        MOB_SHRINE_CHANCE = b.comment("Шанс, что враждебный моб получит Shrine").defineInRange("mobChanceShrine", 0.03, 0.0, 1.0);
        MOB_GAMBLE_CHANCE = b.comment("Шанс, что враждебный моб получит Idle Death Gamble").defineInRange("mobChanceIdleDeathGamble", 0.07, 0.0, 1.0);
        MOB_REINFORCE_CHANCE = b.comment("Шанс, что враждебный моб будет усиливать удары CE").defineInRange("mobChanceReinforce", 0.05, 0.0, 1.0);
        SPEC = b.build();
    }
}

package dev.cursedarts.core;

import net.minecraftforge.common.ForgeConfigSpec;

public final class CEConfig {
    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.DoubleValue CE_REGEN, SPARK_CHANCE, MOB_BOOGIE_CHANCE, MOB_SHRINE_CHANCE, MOB_GAMBLE_CHANCE, MOB_BLOOD_CHANCE, MOB_FLAMES_CHANCE, MOB_TIDES_CHANCE, MOB_ICE_CHANCE, MOB_CURSE_CHANCE, CHARGE_COST;
    public static final ForgeConfigSpec.IntValue MAX_CE;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();
        MAX_CE = b.comment("Запас проклятой энергии (без Realistic Death)").defineInRange("maxCe", 300, 100, 2000);
        CHARGE_COST = b.comment("Сколько CE стоит 1 единица заряда части тела (полный заряд = 100 единиц)").defineInRange("chargeCost", 0.35, 0.05, 5.0);
        CE_REGEN = b.comment("Восстановление CE, процентов от запаса в секунду").defineInRange("ceRegenPercentPerSecond", 0.8, 0.0, 100.0);
        SPARK_CHANCE = b.comment("Базовый шанс Black Flash").defineInRange("sparkChance", 0.05, 0.0, 1.0);
        MOB_BOOGIE_CHANCE = b.comment("Проклятие с Boogie Woogie").defineInRange("curseBoogieWoogie", 0.12, 0.0, 1.0);
        MOB_SHRINE_CHANCE = b.comment("Проклятие с Shrine").defineInRange("curseShrine", 0.02, 0.0, 1.0);
        MOB_GAMBLE_CHANCE = b.comment("Проклятие с Idle Death Gamble").defineInRange("curseIdleDeathGamble", 0.05, 0.0, 1.0);
        MOB_BLOOD_CHANCE = b.comment("Проклятие с Blood Manipulation").defineInRange("curseBloodManipulation", 0.04, 0.0, 1.0);
        MOB_TIDES_CHANCE = b.comment("Проклятие с Disaster Tides").defineInRange("curseDisasterTides", 0.03, 0.0, 1.0);
        MOB_ICE_CHANCE = b.comment("Проклятие с Ice Formation").defineInRange("curseIceFormation", 0.03, 0.0, 1.0);
        MOB_FLAMES_CHANCE = b.comment("Проклятие с Disaster Flames").defineInRange("curseDisasterFlames", 0.03, 0.0, 1.0);
        MOB_CURSE_CHANCE = b.comment("Обычное проклятие без техники").defineInRange("cursePlain", 0.25, 0.0, 1.0);
        SPEC = b.build();
    }
}

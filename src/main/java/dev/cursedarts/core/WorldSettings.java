package dev.cursedarts.core;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;

/** Настройки конкретного мира, задаются в меню при первом входе. */
public final class WorldSettings extends SavedData {
    public boolean configured;
    public boolean mobTechniques = true;
    public boolean groundDamage = true;
    public boolean realisticDeath = false;
    public boolean animeStyle = false;
    public boolean realisticUnlock = false;
    public boolean curseNames = false;
    public boolean tooltips = true;

    public static WorldSettings get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(WorldSettings::load, WorldSettings::new, "cursedarts_settings");
    }

    public static boolean canEdit(ServerPlayer p) {
        return p.hasPermissions(2) || p.server.isSingleplayerOwner(p.getGameProfile());
    }

    private static WorldSettings load(CompoundTag tag) {
        WorldSettings s = new WorldSettings();
        s.configured = tag.getBoolean("configured");
        s.mobTechniques = tag.getBoolean("mobTechniques");
        s.groundDamage = tag.getBoolean("groundDamage");
        s.realisticDeath = tag.getBoolean("realisticDeath");
        s.animeStyle = tag.getBoolean("animeStyle");
        s.realisticUnlock = tag.getBoolean("realisticUnlock");
        s.curseNames = tag.getBoolean("curseNames");
        s.tooltips = !tag.contains("tooltips") || tag.getBoolean("tooltips");
        return s;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        tag.putBoolean("configured", configured);
        tag.putBoolean("mobTechniques", mobTechniques);
        tag.putBoolean("groundDamage", groundDamage);
        tag.putBoolean("realisticDeath", realisticDeath);
        tag.putBoolean("animeStyle", animeStyle);
        tag.putBoolean("realisticUnlock", realisticUnlock);
        tag.putBoolean("curseNames", curseNames);
        tag.putBoolean("tooltips", tooltips);
        return tag;
    }
}

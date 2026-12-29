package dev.cursedarts.core;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/** Всё состояние CE живёт в persistent data сущности, поэтому сохраняется само и работает и для мобов. */
public final class CEData {
    public static final int PART_MAX = 100;
    public static final int FULL_COVER = 75;
    public static final int DEFAULT_BLUE = 0x2FA8FF;
    public static final int CURSE_PURPLE = 0x8A2BE2;
    private static final String KEY = "cursedarts";
    private final CompoundTag tag;

    private CEData(CompoundTag tag) { this.tag = tag; }

    public static CEData of(LivingEntity e) {
        CompoundTag root = e.getPersistentData();
        if (!root.contains(KEY)) {
            CompoundTag t = new CompoundTag();
            t.putFloat("ce", CEConfig.MAX_CE.get());
            root.put(KEY, t);
        }
        return new CEData(root.getCompound(KEY));
    }

    /** Переносит постоянные свойства на новое тело после смерти или выхода из Края. */
    public static void copy(LivingEntity from, LivingEntity to) {
        CEData a = of(from), b = of(to);
        b.setTechnique(a.technique());
        b.setFlag("rct", a.flag("rct"));
        b.setFlag("domainUnlocked", a.flag("domainUnlocked"));
        b.setInt("flashes", a.getInt("flashes"));
        b.setInt("bestLevel", a.getInt("bestLevel"));
        b.setCurse(a.curse());
        b.setColor(a.color());
        b.setPoints(a.points());
        b.setMaxCe(a.maxCe());
        b.setCe(a.ce());
    }

    public float maxCe() {
        float v = tag.getFloat("maxCe");
        return v > 0 ? v : CEConfig.MAX_CE.get();
    }
    public void setMaxCe(float v) { tag.putFloat("maxCe", v); }

    public float ce() { return tag.getFloat("ce"); }
    public void setCe(float v) { tag.putFloat("ce", Math.max(0, Math.min(v, maxCe()))); }

    /** Трата CE: заодно тренирует носителя. */
    public void spend(float amount) {
        setCe(ce() - amount);
        setPoints(points() + amount * 0.25F);
    }

    public float points() { return tag.getFloat("points"); }
    public void setPoints(float v) { tag.putFloat("points", Math.max(0, v)); }

    public boolean curse() { return tag.getBoolean("curse"); }
    public void setCurse(boolean v) { tag.putBoolean("curse", v); }

    public int color() {
        int c = tag.getInt("color");
        return c != 0 ? c : DEFAULT_BLUE;
    }
    public boolean hasColor() { return tag.getInt("color") != 0; }
    public void setColor(int c) { tag.putInt("color", c); }

    public float charge(BodyPart p) { return tag.getFloat("p_" + p.name()); }
    public void setCharge(BodyPart p, float v) { tag.putFloat("p_" + p.name(), Math.max(0, Math.min(v, PART_MAX))); }

    public boolean fullyCovered() {
        for (BodyPart p : BodyPart.values()) if (charge(p) < FULL_COVER) return false;
        return true;
    }

    /** Игровое время, когда в часть тела в последний раз вливали энергию. */
    public long investedAt(BodyPart p) { return tag.getLong("t_" + p.name()); }
    public void setInvestedAt(BodyPart p, long t) { tag.putLong("t_" + p.name(), t); }

    public String technique() {
        String t = tag.getString("technique");
        return t.equals("clapshift") ? "boogie_woogie" : t; // миры из версии 0.1
    }
    public void setTechnique(String id) { tag.putString("technique", id); }

    public int heldBlockId() { return tag.getInt("held"); }
    public BlockState heldBlock() { return Block.stateById(heldBlockId()); }
    public boolean holdingBlock() { return heldBlockId() != 0; }
    public void setHeldBlock(BlockState s) { tag.putInt("held", s == null ? 0 : Block.getId(s)); }

    public int getInt(String k) { return tag.getInt(k); }
    public void setInt(String k, int v) { tag.putInt(k, v); }
    public long getLong(String k) { return tag.getLong(k); }
    public void setLong(String k, long v) { tag.putLong(k, v); }
    public boolean flag(String k) { return tag.getBoolean(k); }
    public void setFlag(String k, boolean v) { tag.putBoolean(k, v); }
}

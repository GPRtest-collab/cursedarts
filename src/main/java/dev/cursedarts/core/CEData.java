package dev.cursedarts.core;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/** Всё состояние CE живёт в persistent data сущности, поэтому сохраняется само и работает и для мобов. */
public final class CEData {
    public static final int PART_MAX = 100;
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

    public static void copy(LivingEntity from, LivingEntity to) {
        String technique = of(from).technique();
        of(to).setTechnique(technique);
    }

    public float ce() { return tag.getFloat("ce"); }
    public void setCe(float v) { tag.putFloat("ce", Math.max(0, Math.min(v, CEConfig.MAX_CE.get()))); }

    public float charge(BodyPart p) { return tag.getFloat("p_" + p.name()); }
    public void setCharge(BodyPart p, float v) { tag.putFloat("p_" + p.name(), Math.max(0, Math.min(v, PART_MAX))); }

    /** Игровое время, когда в часть тела в последний раз вливали энергию. */
    public long investedAt(BodyPart p) { return tag.getLong("t_" + p.name()); }
    public void setInvestedAt(BodyPart p, long t) { tag.putLong("t_" + p.name(), t); }

    public String technique() { return tag.getString("technique"); }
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

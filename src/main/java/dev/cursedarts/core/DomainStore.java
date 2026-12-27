package dev.cursedarts.core;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;

import java.util.*;

/**
 * Блоки, спрятанные расширениями территорий. Хранится в файле мира, поэтому ландшафт
 * вернётся даже после вылета игры.
 */
public final class DomainStore extends SavedData {
    private static final String NAME = "cursedarts_domains";
    /** 2 = отправить клиентам, 16 = не обновлять соседей (ничего не осыпается и не течёт). */
    private static final int FLAGS = 2 | 16;

    private record Entry(UUID domain, BlockState state) {}

    private final Map<BlockPos, Entry> hidden = new HashMap<>();

    public static DomainStore get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(tag -> load(level, tag), DomainStore::new, NAME);
    }

    public boolean contains(BlockPos pos) { return hidden.containsKey(pos); }

    public Set<UUID> domains() {
        Set<UUID> ids = new HashSet<>();
        for (Entry e : hidden.values()) ids.add(e.domain());
        return ids;
    }

    /** Заменяет блок временным. Сундуки и прочие блоки с содержимым, а также бедрок не трогаем. */
    public boolean replace(ServerLevel level, UUID domain, BlockPos pos, BlockState with) {
        if (level.isOutsideBuildHeight(pos) || hidden.containsKey(pos)) return false;
        BlockState old = level.getBlockState(pos);
        if (old.hasBlockEntity() || old.getDestroySpeed(level, pos) < 0) return false;
        BlockPos fixed = pos.immutable();
        hidden.put(fixed, new Entry(domain, old));
        level.setBlock(fixed, with, FLAGS);
        setDirty();
        return true;
    }

    /** Возвращает всё, что спрятала территория. */
    public void restore(ServerLevel level, UUID domain) {
        List<Map.Entry<BlockPos, Entry>> list = new ArrayList<>();
        for (var e : hidden.entrySet()) if (e.getValue().domain().equals(domain)) list.add(e);
        if (list.isEmpty()) return;
        list.sort(Comparator.comparingInt(e -> e.getKey().getY())); // снизу вверх, чтобы песку было на что лечь
        AABB area = null;
        List<BlockPos> done = new ArrayList<>();
        for (var e : list) {
            BlockPos pos = e.getKey();
            BlockState now = level.getBlockState(pos);
            // то, что поставили внутри территории, выпадает предметом
            if (!now.isAir() && !(now.getBlock() instanceof DomainBarrierBlock) && now.getFluidState().isEmpty()) {
                Block.dropResources(now, level, pos);
                level.setBlock(pos, Blocks.AIR.defaultBlockState(), FLAGS);
            }
            level.setBlock(pos, e.getValue().state(), FLAGS);
            done.add(pos);
            AABB box = new AABB(pos);
            area = area == null ? box : area.minmax(box);
        }
        done.forEach(hidden::remove);
        setDirty();
        // никого не замуровываем
        for (LivingEntity living : level.getEntitiesOfClass(LivingEntity.class, area.inflate(1))) {
            double y = living.getY();
            int lift = 0;
            while (lift < 24 && !level.noCollision(living, living.getBoundingBox().move(0, lift, 0))) lift++;
            if (lift > 0 && lift < 24) living.teleportTo(living.getX(), Math.floor(y) + lift, living.getZ());
        }
    }

    public void restoreAll(ServerLevel level) {
        for (UUID id : domains()) restore(level, id);
    }

    private static DomainStore load(ServerLevel level, CompoundTag tag) {
        DomainStore store = new DomainStore();
        var blocks = level.holderLookup(Registries.BLOCK);
        for (Tag t : tag.getList("blocks", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            store.hidden.put(BlockPos.of(c.getLong("pos")),
                    new Entry(c.getUUID("domain"), NbtUtils.readBlockState(blocks, c.getCompound("state"))));
        }
        return store;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag list = new ListTag();
        hidden.forEach((pos, e) -> {
            CompoundTag c = new CompoundTag();
            c.putLong("pos", pos.asLong());
            c.putUUID("domain", e.domain());
            c.put("state", NbtUtils.writeBlockState(e.state()));
            list.add(c);
        });
        tag.put("blocks", list);
        return tag;
    }
}

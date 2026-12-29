package dev.cursedarts.technique.domain;

import dev.cursedarts.entity.DomainEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;

import java.util.List;

/** Основа расширения территории: барьер и гарантированное попадание. Новая территория = новый наследник. */
public abstract class Domain {
    public abstract float radius();
    public abstract int duration();
    public abstract float cost();
    public abstract int color();

    /** Ключ названия: domain.cursedarts.<id>. */
    public abstract String id();

    /** Перезарядка в тиках, считая от раскрытия. */
    public int cooldown() { return 1200; }

    /** Оформление интерьера: 0 святилище, 1 игровой зал, 2 вулкан. */
    public int theme() { return 0; }

    /** Есть ли открытый вариант (без барьера). */
    public boolean canBeOpen() { return false; }
    public float openRadius() { return radius() * 1.7F; }

    /** Как часто срабатывает гарантированное попадание, в тиках. */
    public int interval() { return 10; }

    public abstract void sureHit(ServerLevel level, DomainEntity domain, LivingEntity owner, List<LivingEntity> targets);
}

package dev.cursedarts.technique;

import dev.cursedarts.technique.domain.Domain;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;

import java.util.List;

/** Чтобы добавить новую технику: реализуй интерфейс и зарегистрируй в Techniques.bootstrap(). */
public interface Technique {
    String id();

    /** Приёмы техники, переключаются клавишей. Имена берутся из lang: ability.cursedarts.<имя>. */
    List<String> abilities();

    /** Нажатие клавиши техники игроком. */
    void use(ServerPlayer player, int ability, boolean sneaking);

    /** Применение мобом по цели. */
    void useByMob(Mob mob, LivingEntity target);

    /** Клавишу отпустили, пока приём удерживался (hold — номер позы удержания). */
    default void release(ServerPlayer player, int hold) {}

    /** Расширение территории, если оно у техники есть. */
    default Domain domain() { return null; }
}

package dev.cursedarts.technique;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;

/** Чтобы добавить новую технику: реализуй интерфейс и зарегистрируй в Techniques.bootstrap(). */
public interface Technique {
    String id();

    /** Нажатие клавиши техники игроком. */
    void use(ServerPlayer player, boolean sneaking);

    /** Применение мобом по цели. */
    void useByMob(Mob mob, LivingEntity target);
}

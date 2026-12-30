package dev.cursedarts.core;

import dev.cursedarts.entity.DomainEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/** Лава внутри территории: сквозь неё можно пройти, но она жжёт всех, кроме хозяина территории. */
public class DomainLavaBlock extends DomainBarrierBlock {
    public DomainLavaBlock(Properties props) { super(props); }

    @Override
    @SuppressWarnings("deprecation")
    public void entityInside(BlockState state, Level level, BlockPos pos, Entity entity) {
        if (!(level instanceof ServerLevel server) || !(entity instanceof LivingEntity living)) return;
        var domain = DomainStore.get(server).domainAt(pos);
        if (domain != null && server.getEntity(domain) instanceof DomainEntity d && d.isOwner(living)) return;
        living.lavaHurt();
    }
}

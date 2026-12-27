package dev.cursedarts.core;

import dev.cursedarts.entity.DomainEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.AABB;

/**
 * Временный блок купола. Ставится только в воздух. Если территории, которой он принадлежит,
 * больше нет (в том числе после перезапуска мира), он исчезает сам.
 */
public class DomainBarrierBlock extends Block {
    public static final BooleanProperty FRONT = BooleanProperty.create("front");

    public DomainBarrierBlock(Properties props) {
        super(props);
        registerDefaultState(stateDefinition.any().setValue(FRONT, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FRONT);
    }

    @Override
    public void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        if (!level.isClientSide) level.scheduleTick(pos, this, 4 + level.random.nextInt(4));
    }

    @Override
    public void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        boolean claimed = !level.getEntitiesOfClass(DomainEntity.class, new AABB(pos).inflate(40), d -> d.owns(pos)).isEmpty();
        if (!claimed) {
            level.removeBlock(pos, false);
            return;
        }
        if (state.getValue(FRONT)) level.setBlock(pos, state.setValue(FRONT, false), 2); // белый фронт чернеет
        level.scheduleTick(pos, this, 20 + random.nextInt(10));
    }
}

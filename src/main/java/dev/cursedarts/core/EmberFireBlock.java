package dev.cursedarts.core;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Слабый огонь на полу: не расползается, ничего не сжигает и сам гаснет через несколько секунд. */
public class EmberFireBlock extends Block {
    private static final VoxelShape FLAT = box(0, 0, 0, 16, 1, 16);

    public EmberFireBlock(Properties props) { super(props); }

    /** Поджигает свободное место над твёрдым полом рядом с точкой. */
    public static boolean ignite(ServerLevel level, BlockPos around) {
        // огоньки не ставим вплотную друг к другу, чтобы пол не превращался в костёр
        for (BlockPos near : BlockPos.betweenClosed(around.offset(-1, -1, -1), around.offset(1, 1, 1))) {
            if (level.getBlockState(near).is(ModContent.EMBER_FIRE.get())) return false;
        }
        for (int dy = 1; dy >= -2; dy--) {
            BlockPos pos = around.offset(0, dy, 0);
            BlockPos below = pos.below();
            if (level.getBlockState(pos).isAir() && level.getBlockState(below).isFaceSturdy(level, below, Direction.UP)) {
                return level.setBlockAndUpdate(pos, ModContent.EMBER_FIRE.get().defaultBlockState());
            }
        }
        return false;
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) { return FLAT; }

    @Override
    public void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        if (!level.isClientSide) level.scheduleTick(pos, this, 50 + level.random.nextInt(30));
    }

    @Override
    public void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        level.removeBlock(pos, false);
    }

    @Override
    @SuppressWarnings("deprecation")
    public BlockState updateShape(BlockState state, Direction from, BlockState neighbor, LevelAccessor level,
                                  BlockPos pos, BlockPos neighborPos) {
        if (from == Direction.DOWN && !neighbor.isFaceSturdy(level, neighborPos, Direction.UP)) return Blocks.AIR.defaultBlockState();
        return state;
    }

    @Override
    @SuppressWarnings("deprecation")
    public void entityInside(BlockState state, Level level, BlockPos pos, Entity entity) {
        if (level.isClientSide || !(entity instanceof LivingEntity living) || living.fireImmune()) return;
        if (living.getRemainingFireTicks() < 40) living.setSecondsOnFire(2);
        living.hurt(level.damageSources().inFire(), 1);
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (random.nextInt(12) == 0) {
            level.addParticle(ParticleTypes.SMOKE, pos.getX() + random.nextDouble(), pos.getY() + 0.5,
                    pos.getZ() + random.nextDouble(), 0, 0.02, 0);
        }
    }
}

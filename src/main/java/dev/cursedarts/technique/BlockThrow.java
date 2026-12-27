package dev.cursedarts.technique;

import dev.cursedarts.core.*;
import dev.cursedarts.entity.InfusedBlockEntity;
import dev.cursedarts.net.Net;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.ForgeHooks;
import net.minecraftforge.event.ForgeEventFactory;

/** Взять блок и метнуть. CE нужна только чтобы напитать его для свапа. */
public final class BlockThrow {
    private static final float MIN_CHARGE = 15;
    private static final float INFUSE_COST = 10;

    public static boolean canTake(ServerLevel level, BlockPos pos, BlockState state) {
        float hardness = state.getDestroySpeed(level, pos);
        return !state.isAir() && !state.hasBlockEntity() && state.getFluidState().isEmpty()
                && state.isCollisionShapeFullBlock(level, pos) && hardness >= 0 && hardness < 50;
    }

    public static void grabOrThrow(ServerPlayer player) {
        CEData data = CEData.of(player);
        ServerLevel level = player.serverLevel();
        BodyPart arm = player.getMainArm() == HumanoidArm.RIGHT ? BodyPart.RIGHT_ARM : BodyPart.LEFT_ARM;
        if (data.holdingBlock()) {
            // блок "запоминает" энергию только если рука с ним напитана
            float charge = data.charge(arm);
            boolean infused = charge >= MIN_CHARGE;
            if (infused) data.setCharge(arm, charge - INFUSE_COST);
            Vec3 look = player.getLookAngle();
            spawn(level, player, data.heldBlock(), player.getEyePosition().add(look.scale(0.6)).add(0, -0.3, 0),
                    look, 1.1F + (infused ? charge / 100F : 0), infused ? charge : 0, infused);
            data.setHeldBlock(null);
            Net.animate(player, "throw");
            Net.syncVisual(player);
            return;
        }
        HitResult hit = player.pick(player.getBlockReach(), 1.0F, false);
        if (!(hit instanceof BlockHitResult block) || hit.getType() != HitResult.Type.BLOCK) return;
        BlockPos pos = block.getBlockPos();
        BlockState state = level.getBlockState(pos);
        if (!player.mayBuild() || !level.mayInteract(player, pos) || !canTake(level, pos, state)) return;
        if (ForgeHooks.onBlockBreakEvent(level, player.gameMode.getGameModeForPlayer(), player, pos) == -1) return;

        level.removeBlock(pos, false);
        data.setHeldBlock(state);
        Effects.sound(player, state.getSoundType().getBreakSound(), 1.0F, 1.2F);
        Net.animate(player, "grab");
        Net.syncVisual(player);
    }

    public static boolean mobThrow(Mob mob, LivingEntity target) {
        ServerLevel level = (ServerLevel) mob.level();
        BlockPos below = mob.blockPosition().below();
        BlockState state = level.getBlockState(below);
        if (!ForgeEventFactory.getMobGriefingEvent(level, mob) || !canTake(level, below, state)) return false;
        Vec3 from = mob.getEyePosition();
        Vec3 aim = target.getEyePosition().subtract(from);
        level.removeBlock(below, false);
        InfusedBlockEntity thrown = spawn(level, mob, state, from.add(aim.normalize().scale(0.8)),
                aim.normalize().add(0, aim.length() * 0.012, 0), 1.3F, 50, true);
        Net.animate(mob, "throw");
        // через несколько тиков моб может переместиться к летящему блоку
        CEData data = CEData.of(mob);
        data.setInt("followBlock", thrown.getId());
        data.setLong("followAt", level.getGameTime() + 6);
        return true;
    }

    private static InfusedBlockEntity spawn(ServerLevel level, LivingEntity owner, BlockState state, Vec3 at,
                                            Vec3 direction, float speed, float power, boolean infused) {
        InfusedBlockEntity entity = new InfusedBlockEntity(ModContent.INFUSED_BLOCK.get(), level);
        entity.setOwner(owner);
        entity.setBlockState(state);
        entity.setPower(power);
        entity.setInfused(infused);
        entity.setColor(CEData.of(owner).color());
        entity.setPos(at);
        entity.shoot(direction.x, direction.y, direction.z, speed, 0);
        level.addFreshEntity(entity);
        Effects.sound(owner, SoundEvents.SNOWBALL_THROW, 1.0F, 0.6F);
        return entity;
    }

    public static void dropHeld(ServerPlayer player) {
        CEData data = CEData.of(player);
        if (!data.holdingBlock()) return;
        Block block = data.heldBlock().getBlock();
        player.spawnAtLocation(new ItemStack(block));
        data.setHeldBlock(null);
    }
}

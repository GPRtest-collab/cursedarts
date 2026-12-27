package dev.cursedarts.entity;

import dev.cursedarts.core.CEData;
import dev.cursedarts.core.CEOptions;
import dev.cursedarts.core.ModContent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.ThrowableProjectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraftforge.common.util.BlockSnapshot;
import net.minecraftforge.event.ForgeEventFactory;
import net.minecraftforge.network.NetworkHooks;

public class InfusedBlockEntity extends ThrowableProjectile {
    private static final EntityDataAccessor<BlockState> STATE =
            SynchedEntityData.defineId(InfusedBlockEntity.class, EntityDataSerializers.BLOCK_STATE);
    private static final EntityDataAccessor<Boolean> INFUSED =
            SynchedEntityData.defineId(InfusedBlockEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> COLOR =
            SynchedEntityData.defineId(InfusedBlockEntity.class, EntityDataSerializers.INT);
    private float power;

    public InfusedBlockEntity(EntityType<? extends InfusedBlockEntity> type, Level level) {
        super(type, level);
    }

    @Override
    protected void defineSynchedData() {
        entityData.define(STATE, Blocks.STONE.defaultBlockState());
        entityData.define(INFUSED, false);
        entityData.define(COLOR, CEData.DEFAULT_BLUE);
    }

    public BlockState getBlockState() { return entityData.get(STATE); }
    public void setBlockState(BlockState s) { entityData.set(STATE, s); }
    public void setPower(float p) { power = p; }
    public void setColor(int c) { entityData.set(COLOR, c); }
    public int color() { return entityData.get(COLOR); }
    public boolean infused() { return entityData.get(INFUSED); }
    public void setInfused(boolean v) { entityData.set(INFUSED, v); }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide && infused()) {
            level().addParticle(new CEOptions(ModContent.CE_FLAME.get(), color()), getX(), getY() + 0.2, getZ(), 0, 0, 0);
            if (tickCount % 3 == 0) level().addParticle(new CEOptions(ModContent.CE_SPARK.get(), color()), getX(), getY() + 0.2, getZ(),
                    random.nextGaussian() * 0.1, random.nextGaussian() * 0.1, random.nextGaussian() * 0.1);
        } else if (!level().isClientSide && tickCount > 200) {
            drop();
        }
    }

    @Override
    protected void onHitEntity(EntityHitResult result) {
        super.onHitEntity(result);
        if (level().isClientSide) return;
        Entity target = result.getEntity();
        float hardness = Math.min(10, Math.max(0, getBlockState().getDestroySpeed(level(), blockPosition())));
        target.hurt(damageSources().thrown(this, getOwner()), 3 + hardness + power * 0.05F);
        shatter();
        if (!tryPlace(target.blockPosition(), BlockHitResult.miss(position(), net.minecraft.core.Direction.UP, target.blockPosition()))) drop();
    }

    @Override
    protected void onHitBlock(BlockHitResult result) {
        super.onHitBlock(result);
        if (level().isClientSide) return;
        shatter();
        if (!tryPlace(result.getBlockPos().relative(result.getDirection()), result)) drop();
    }

    private void shatter() {
        ((ServerLevel) level()).sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, getBlockState()),
                getX(), getY() + 0.2, getZ(), 30, 0.25, 0.25, 0.25, 0.15);
        playSound(getBlockState().getSoundType().getPlaceSound(), 1.0F, 0.9F);
    }

    /** Ставит блок обратно в мир с учётом приватов и защиты. */
    private boolean tryPlace(BlockPos pos, BlockHitResult hit) {
        if (isRemoved()) return true;
        BlockState state = getBlockState();
        Entity owner = getOwner();
        if (!level().getBlockState(pos).canBeReplaced() || !state.canSurvive(level(), pos)) return false;
        if (owner instanceof ServerPlayer p && (!p.mayBuild() || !level().mayInteract(p, pos))) return false;
        BlockSnapshot snapshot = BlockSnapshot.create(level().dimension(), level(), pos);
        level().setBlockAndUpdate(pos, state);
        if (ForgeEventFactory.onBlockPlace(owner, snapshot, hit.getDirection())) {
            snapshot.restore(true, false);
            return false;
        }
        discard();
        return true;
    }

    private void drop() {
        if (isRemoved()) return;
        spawnAtLocation(new ItemStack(getBlockState().getBlock()));
        discard();
    }

    @Override
    protected float getGravity() { return 0.035F; }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.put("state", NbtUtils.writeBlockState(getBlockState()));
        tag.putFloat("power", power);
        tag.putBoolean("infused", infused());
        tag.putInt("color", color());
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        setBlockState(NbtUtils.readBlockState(level().holderLookup(Registries.BLOCK), tag.getCompound("state")));
        power = tag.getFloat("power");
        setInfused(tag.getBoolean("infused"));
        setColor(tag.getInt("color"));
    }

    @Override
    public Packet<ClientGamePacketListener> getAddEntityPacket() {
        return NetworkHooks.getEntitySpawningPacket(this);
    }
}

package dev.cursedarts.technique;

import dev.cursedarts.core.*;
import dev.cursedarts.entity.IceEntity;
import dev.cursedarts.net.Net;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** Ice Formation (Ураумэ): морозный выдох, ледяные шипы и вечная мерзлота. */
public class IceFormation implements Technique {
    public static final int CALM_HOLD = 8, SPIKE_HOLD = 9, FROST_HOLD = 10;
    private static final int CALM_MAX = 40; // туман не дольше двух секунд
    private static final double CALM_RANGE = 7;
    private static final float ARM = 15;

    @Override
    public String id() { return "ice_formation"; }

    @Override
    public List<String> abilities() {
        return List.of("frost_step", "frost_calm", "ice_spike", "ice_strike", "permafrost", "cold_touch");
    }

    private static void say(ServerPlayer p, String key) { Tips.show(p, key); }

    /** Рукой касаются пола: она цела, в ней есть CE и под ногами опора. */
    private static boolean touchFloor(ServerPlayer p) {
        if (Limbs.armless(p) || CEData.of(p).charge(BodyPart.RIGHT_ARM) < ARM) { say(p, "need_right_arm"); return false; }
        if (!p.onGround()) { say(p, "need_floor"); return false; }
        return true;
    }

    private static void spendArm(CEData data, float charge) {
        data.setCharge(BodyPart.RIGHT_ARM, Math.max(0, data.charge(BodyPart.RIGHT_ARM) - charge));
    }

    @Override
    public void use(ServerPlayer player, int ability, boolean sneaking) {
        CEData data = CEData.of(player);
        ServerLevel level = player.serverLevel();
        long now = level.getGameTime();
        switch (ability) {
            case 0 -> {
                boolean on = !data.flag("frostStep");
                data.setFlag("frostStep", on);
                say(player, on ? "frost_step_on" : "frost_step_off");
            }
            case 1 -> {
                if (now < data.getLong("ice_cd_calm")) return;
                if (data.ce() < 10) { say(player, "no_ce"); return; }
                data.setInt("calm", 0);
                data.setFlag("calmAimed", false);
                data.setInt("hold", CALM_HOLD);
                Net.syncVisual(player);
            }
            case 2 -> {
                if (now < data.getLong("ice_cd_spike") || !touchFloor(player)) return;
                if (data.ce() < 15) { say(player, "no_ce"); return; }
                data.setInt("hold", SPIKE_HOLD);
                Net.syncVisual(player);
            }
            case 3 -> {
                IceEntity shard = IceEntity.floating(level, player);
                if (shard != null) { // второе нажатие: бросок
                    shard.launch();
                    Net.animate(player, "punch_right");
                    return;
                }
                if (now < data.getLong("ice_cd_strike") || !touchFloor(player)) return;
                if (data.ce() < 15) { say(player, "no_ce"); return; }
                data.spend(15);
                spendArm(data, 10);
                IceEntity.shard(level, player);
                Net.animate(player, "ice_touch");
                data.setLong("ice_cd_strike", now + 20);
            }
            case 4 -> {
                if (now < data.getLong("ice_cd_frost") || !touchFloor(player)) return;
                if (data.ce() < 40) { say(player, "no_ce"); return; }
                data.setInt("hold", FROST_HOLD);
                Net.syncVisual(player);
            }
            case 5 -> Touch.toggle(player);
            default -> {}
        }
    }

    @Override
    public void release(ServerPlayer player, int hold) {
        CEData data = CEData.of(player);
        ServerLevel level = player.serverLevel();
        long now = level.getGameTime();
        if (hold == SPIKE_HOLD) {
            Vec3 floor = aimFloor(player);
            if (floor == null) { say(player, "need_floor"); return; }
            if (!touchFloor(player) || data.ce() < 15) return;
            data.spend(15);
            spendArm(data, 10);
            IceEntity.spike(level, player, floor);
            Net.animate(player, "ice_touch");
            data.setLong("ice_cd_spike", now + 30);
        } else if (hold == FROST_HOLD) {
            if (!touchFloor(player) || data.ce() < 40) return;
            float charge = data.charge(BodyPart.RIGHT_ARM);
            data.spend(40);
            spendArm(data, charge);
            IceEntity.field(level, player, 3 + charge / 100F * 6); // чем полнее рука, тем шире
            Net.animate(player, "ice_touch");
            data.setLong("ice_cd_frost", now + 300);
        } else if (hold == CALM_HOLD) {
            data.setLong("ice_cd_calm", now + 80);
        }
    }

    /** Пол там, куда смотрит игрок: под точкой прицела. */
    public static Vec3 aimFloor(LivingEntity user) {
        HitResult hit = user.pick(20, 1, false);
        Vec3 at = hit.getLocation();
        if (hit instanceof BlockHitResult block && hit.getType() != HitResult.Type.MISS && block.getDirection() != Direction.UP) {
            at = at.add(Vec3.atLowerCornerOf(block.getDirection().getNormal()).scale(0.3));
        }
        BlockHitResult down = user.level().clip(new ClipContext(at.add(0, 0.2, 0), at.add(0, -6, 0),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, user));
        return down.getType() == HitResult.Type.MISS ? null : down.getLocation();
    }

    /** Тик игрока: выдох, подсказка прицела и лёд под ногами на воде. */
    public static void tick(ServerPlayer p) {
        CEData data = CEData.of(p);
        if (!"ice_formation".equals(data.technique())) return;
        ServerLevel level = p.serverLevel();
        long now = level.getGameTime();
        int hold = data.getInt("hold");
        if (hold == CALM_HOLD) {
            int age = data.getInt("calm") + 1;
            data.setInt("calm", age);
            if (age > CALM_MAX || data.ce() < 1.2F) {
                data.setInt("hold", 0);
                data.setLong("ice_cd_calm", now + 80);
                Net.syncVisual(p);
            } else if (age > 3) { // рука успевает дойти до рта
                data.spend(1.2F);
                mist(level, p, age);
            }
        } else if (hold == FROST_HOLD && now % 4 == 0) {
            Effects.burst(level, ParticleTypes.SNOWFLAKE, p.position().add(0, 0.2, 0), 8, 0.6, 0.02);
        }
        if (data.flag("frostStep")) frostStep(level, p, data);
    }

    private static void mist(ServerLevel level, LivingEntity user, int age) {
        Vec3 look = user.getLookAngle();
        Vec3 mouth = user.getEyePosition().add(look.scale(0.35)).add(0, -0.2, 0);
        BlockHitResult wall = level.clip(new ClipContext(mouth, mouth.add(look.scale(CALM_RANGE)),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, user));
        double reach = wall.getType() == HitResult.Type.MISS ? CALM_RANGE : wall.getLocation().distanceTo(mouth);
        // облачко расширяется от губ
        for (int i = 0; i < 14; i++) {
            var r = user.getRandom();
            Vec3 v = look.add((r.nextDouble() - 0.5) * 0.35, (r.nextDouble() - 0.5) * 0.25, (r.nextDouble() - 0.5) * 0.35)
                    .normalize().scale(0.25 + r.nextDouble() * 0.2);
            level.sendParticles(i % 2 == 0 ? ParticleTypes.SNOWFLAKE : ParticleTypes.CLOUD, mouth.x, mouth.y, mouth.z, 0, v.x, v.y, v.z, 1);
        }
        if (age % 6 == 0) level.playSound(null, mouth.x, mouth.y, mouth.z, SoundEvents.POWDER_SNOW_STEP, user.getSoundSource(), 1.2F, 0.6F);

        boolean caught = false;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(mouth, mouth.add(look.scale(reach))).inflate(1.5),
                e -> e != user && e.isAlive() && !e.isAlliedTo(user))) {
            Vec3 to = e.getBoundingBox().getCenter().subtract(mouth);
            double along = to.dot(look);
            if (along < 0 || along > reach + e.getBbWidth() / 2
                    || to.subtract(look.scale(along)).length() > 0.4 + along * 0.18 + e.getBbWidth() / 2) continue;
            caught = true;
            CEData data = CEData.of(e);
            long now = level.getGameTime();
            int exposure = now - data.getLong("mistAt") > 10 ? 0 : data.getInt("mist");
            data.setLong("mistAt", now);
            data.setInt("mist", exposure + 1);
            Effects.burst(level, ParticleTypes.SNOWFLAKE, e.getBoundingBox().getCenter(), 2, 0.3, 0.01);
            if (exposure >= 20) { // больше секунды в тумане
                data.setInt("mist", 0);
                Frost.freeze(e, user);
            }
        }
        sweep(level, user, mouth, caught);
    }

    /** Иней на полу вдоль всего пути взгляда: при развороте между тиками промежутки тоже заполняются. */
    private static void sweep(ServerLevel level, LivingEntity user, Vec3 mouth, boolean caught) {
        CEData data = CEData.of(user);
        float yaw = user.getYRot(), pitch = user.getXRot();
        boolean aimed = data.flag("calmAimed");
        float turn = aimed ? Mth.wrapDegrees(yaw - data.getInt("calmYaw")) : 0;
        float tilt = aimed ? pitch - data.getInt("calmPitch") : 0;
        data.setFlag("calmAimed", true);
        data.setInt("calmYaw", Math.round(yaw));
        data.setInt("calmPitch", Math.round(pitch));
        if (caught) return;
        int steps = Mth.clamp((int) (Math.max(Math.abs(turn), Math.abs(tilt)) / 12) + 1, 1, 8);
        for (int i = 0; i < steps; i++) {
            float back = i / (float) steps;
            Vec3 dir = Vec3.directionFromRotation(pitch - tilt * back, yaw - turn * back);
            BlockHitResult hit = level.clip(new ClipContext(mouth, mouth.add(dir.scale(CALM_RANGE)),
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, user));
            if (hit.getType() != HitResult.Type.MISS && hit.getDirection() == Direction.UP
                    && !level.getFluidState(hit.getBlockPos()).is(FluidTags.WATER)) {
                IceEntity.rime(level, user, hit.getLocation());
            }
        }
    }

    /** Лёд под ногами на поверхности воды. Под водой не намерзает. */
    private static void frostStep(ServerLevel level, ServerPlayer p, CEData data) {
        if (data.charge(BodyPart.LEGS) < ARM || p.isEyeInFluid(FluidTags.WATER) || p.isSwimming() || p.getAbilities().flying) return;
        BlockPos feet = BlockPos.containing(p.getX(), p.getY() - 0.2, p.getZ());
        BlockPos water = level.getFluidState(feet).is(FluidTags.WATER) ? feet
                : level.getBlockState(feet).isAir() && level.getFluidState(feet.below()).is(FluidTags.WATER) ? feet.below() : null;
        if (water == null || !level.getBlockState(water.above()).isAir()) return;
        var ice = Blocks.FROSTED_ICE.defaultBlockState();
        for (BlockPos pos : BlockPos.betweenClosed(water.offset(-2, 0, -2), water.offset(2, 0, 2))) {
            if (pos.distSqr(water) > 5 || !level.getBlockState(pos.above()).isAir()) continue;
            var state = level.getBlockState(pos);
            if (!state.is(Blocks.WATER) || !state.getFluidState().isSource() || !level.isUnobstructed(ice, pos, net.minecraft.world.phys.shapes.CollisionContext.empty())) continue;
            level.setBlockAndUpdate(pos, ice);
            level.sendParticles(ParticleTypes.SNOWFLAKE, pos.getX() + 0.5, pos.getY() + 1.05, pos.getZ() + 0.5, 3, 0.3, 0.05, 0.3, 0.02);
            level.scheduleTick(pos.immutable(), Blocks.FROSTED_ICE, 60 + p.getRandom().nextInt(60));
        }
        // стоящего в воде по пояс поднимаем на лёд
        if (p.getY() < water.getY() + 1 && level.getBlockState(water).is(Blocks.FROSTED_ICE) && p.getY() > water.getY()) {
            p.teleportTo(p.getX(), water.getY() + 1.01, p.getZ());
        }
    }

    @Override
    public void useByMob(Mob mob, LivingEntity target) {
        ServerLevel level = (ServerLevel) mob.level();
        Vec3 to = target.getEyePosition().subtract(mob.getEyePosition());
        mob.setYRot((float) Math.toDegrees(Math.atan2(-to.x, to.z)));
        mob.setYHeadRot(mob.getYRot());
        mob.setXRot((float) -Math.toDegrees(Math.atan2(to.y, to.horizontalDistance())));
        float roll = mob.getRandom().nextFloat();
        IceEntity shard = IceEntity.floating(level, mob);
        if (shard != null) {
            shard.launchAt(target.getBoundingBox().getCenter());
        } else if (roll < 0.4F) {
            IceEntity.spike(level, mob, target.position());
        } else if (roll < 0.7F) {
            IceEntity.shard(level, mob);
        } else { // морозный выдох под ноги: через пару секунд вырастут глыбы
            IceEntity.rime(level, mob, target.position());
        }
        Net.animate(mob, "punch_right");
    }
}

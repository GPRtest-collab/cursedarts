package dev.cursedarts.core;

import dev.cursedarts.CursedArts;
import dev.cursedarts.entity.SeveredLimbEntity;
import dev.cursedarts.net.Net;
import net.minecraft.advancements.Advancement;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Отрубленные конечности и обратная проклятая техника (RCT). */
public final class Limbs {
    public static final int RIGHT_ARM = 0, LEFT_ARM = 1, RIGHT_LEG = 2, LEFT_LEG = 3;
    public static final int RCT_COLOR = 0xFFFFFF;
    public static final DustParticleOptions BLOOD = new DustParticleOptions(new Vector3f(0.55F, 0.0F, 0.02F), 1.2F);
    private static final UUID SPEED_ID = UUID.fromString("1f5a0d1e-7b0a-4a53-9a0e-2a6f8c3d9b11");
    private static final UUID DAMAGE_ID = UUID.fromString("9d2c7a44-3c1b-4e0a-8a51-6b1e0f7d2c22");
    private static final float RCT_COST = 2.5F;

    public static int mask(LivingEntity e) { return CEData.of(e).getInt("lost"); }
    public static boolean lost(LivingEntity e, int limb) { return (mask(e) & 1 << limb) != 0; }
    public static boolean armless(LivingEntity e) { return lost(e, RIGHT_ARM) && lost(e, LEFT_ARM); }
    public static int legsLost(LivingEntity e) { return (lost(e, RIGHT_LEG) ? 1 : 0) + (lost(e, LEFT_LEG) ? 1 : 0); }

    private static int mainArm(LivingEntity e) { return e.getMainArm() == HumanoidArm.RIGHT ? RIGHT_ARM : LEFT_ARM; }

    /** Отрубает случайную ещё целую конечность. */
    public static void sever(ServerPlayer p) {
        List<Integer> whole = new ArrayList<>();
        for (int i = 0; i < 4; i++) if (!lost(p, i)) whole.add(i);
        sever(p, whole);
    }

    /** Отрубает одну из ещё целых рук. */
    public static void severArm(ServerPlayer p) {
        List<Integer> arms = new ArrayList<>();
        for (int i = RIGHT_ARM; i <= LEFT_ARM; i++) if (!lost(p, i)) arms.add(i);
        sever(p, arms);
    }

    private static void sever(ServerPlayer p, List<Integer> whole) {
        if (whole.isEmpty()) return;
        int limb = whole.get(p.getRandom().nextInt(whole.size()));
        CEData data = CEData.of(p);
        data.setInt("lost", mask(p) | 1 << limb);
        data.setLong("bleedUntil", p.level().getGameTime() + 100);
        SeveredLimbEntity.spawn(p.serverLevel(), p, limb);
        // то, что было в руке, падает вместе с ней
        if (limb == mainArm(p) && !p.getMainHandItem().isEmpty()) {
            p.drop(p.getMainHandItem().copy(), false);
            p.getInventory().removeItem(p.getMainHandItem());
        } else if (limb < 2 && limb != mainArm(p) && !p.getOffhandItem().isEmpty()) {
            p.drop(p.getOffhandItem().copy(), false);
            p.getInventory().offhand.set(0, ItemStack.EMPTY);
        }
        Effects.burst(p.serverLevel(), BLOOD, stump(p, limb), 40, 0.15, 0.1);
        Effects.sound(p, SoundEvents.PLAYER_ATTACK_SWEEP, 1.2F, 0.5F);
        Effects.sound(p, SoundEvents.SLIME_BLOCK_BREAK, 1.2F, 0.6F);
        p.displayClientMessage(Component.translatable("message.cursedarts.limb_lost",
                Component.translatable("limb.cursedarts." + limb)), true);
        update(p);
        Net.syncVisual(p);
    }

    public static Vec3 stump(LivingEntity e, int limb) {
        double yaw = Math.toRadians(e.yBodyRot);
        double side = limb == RIGHT_ARM || limb == RIGHT_LEG ? 1 : -1;
        double width = limb < 2 ? 0.38 : 0.13;
        return e.position().add(-Math.cos(yaw) * side * width, limb < 2 ? 1.3 : 0.65, -Math.sin(yaw) * side * width);
    }

    public static void restoreAll(ServerPlayer p) {
        if (mask(p) == 0) return;
        CEData.of(p).setInt("lost", 0);
        CEData.of(p).setLong("bleedUntil", 0);
        Effects.burst(p.serverLevel(), Effects.spark(RCT_COLOR), p.position().add(0, 1, 0), 30, 0.4, 0.1);
        p.displayClientMessage(Component.translatable("message.cursedarts.limbs_restored"), true);
        update(p);
        Net.syncVisual(p);
    }

    private static void restoreOne(ServerPlayer p) {
        for (int i = 0; i < 4; i++) {
            if (!lost(p, i)) continue;
            CEData.of(p).setInt("lost", mask(p) & ~(1 << i));
            CEData.of(p).setLong("bleedUntil", 0);
            Effects.burst(p.serverLevel(), Effects.spark(RCT_COLOR), stump(p, i), 30, 0.15, 0.15);
            Effects.sound(p, SoundEvents.BEACON_ACTIVATE, 0.8F, 1.8F);
            update(p);
            Net.syncVisual(p);
            return;
        }
    }

    /** Штрафы: хромота без ног, слабый удар без ведущей руки. */
    public static void update(ServerPlayer p) {
        int legs = legsLost(p);
        modifier(p.getAttribute(Attributes.MOVEMENT_SPEED), SPEED_ID, legs == 1 ? -0.4 : 0); // без обеих ног замедляет само ползание
        if (legs == 2) p.setForcedPose(net.minecraft.world.entity.Pose.SWIMMING);
        else if (p.getForcedPose() == net.minecraft.world.entity.Pose.SWIMMING) p.setForcedPose(null);
        modifier(p.getAttribute(Attributes.ATTACK_DAMAGE), DAMAGE_ID, lost(p, mainArm(p)) ? -0.4 : 0);
    }

    private static void modifier(AttributeInstance attribute, UUID id, double amount) {
        if (attribute == null) return;
        AttributeModifier old = attribute.getModifier(id);
        if (old != null && old.getAmount() == amount) return;
        attribute.removeModifier(id);
        if (amount != 0) {
            attribute.addTransientModifier(new AttributeModifier(id, "cursedarts limbs", amount, AttributeModifier.Operation.MULTIPLY_TOTAL));
        }
    }

    public static boolean learned(LivingEntity e) { return CEData.of(e).flag("rct"); }

    public static void learn(ServerPlayer p) {
        if (learned(p)) return;
        CEData.of(p).setFlag("rct", true);
        Advancement advancement = p.server.getAdvancements().getAdvancement(CursedArts.id("rct"));
        if (advancement != null) p.getAdvancements().award(advancement, "learned");
        Effects.sound(p, SoundEvents.TOTEM_USE, 0.7F, 1.4F);
        Effects.burst(p.serverLevel(), Effects.spark(RCT_COLOR), p.position().add(0, 1, 0), 60, 0.5, 0.3);
        p.sendSystemMessage(Component.translatable("message.cursedarts.rct_learned"));
    }

    public static boolean rctActive(LivingEntity e) { return CEData.of(e).flag("rctActive"); }

    public static void hold(ServerPlayer p, boolean on) {
        CEData.of(p).setFlag("rctHeld", on);
        if (on && !learned(p)) Tips.show(p, "rct_unknown");
        else if (on && mask(p) == 0 && p.getHealth() >= p.getMaxHealth()) {
            Tips.show(p, "rct_healthy");
        }
    }

    public static void tick(ServerPlayer p) {
        CEData data = CEData.of(p);
        long now = p.level().getGameTime();
        // выжил на волоске: тело само понимает, как обращать энергию
        if (p.hurtTime > 0 && p.isAlive() && p.getHealth() <= 2 && !p.isCreative()) learn(p);

        if (now % 20 == 0 || legsLost(p) == 2 && p.getForcedPose() == null) update(p);
        if (now < data.getLong("bleedUntil") && now % 4 == 0) {
            for (int i = 0; i < 4; i++) if (lost(p, i)) Effects.burst(p.serverLevel(), BLOOD, stump(p, i), 4, 0.06, 0.02);
        }
        if (lost(p, RIGHT_ARM)) data.setCharge(BodyPart.RIGHT_ARM, 0);
        if (lost(p, LEFT_ARM)) data.setCharge(BodyPart.LEFT_ARM, 0);
        if (legsLost(p) == 2) data.setCharge(BodyPart.LEGS, 0);
        // вторая рука пропала: в ней ничего не удержать
        int off = 1 - mainArm(p);
        if (lost(p, off) && !p.getOffhandItem().isEmpty()) {
            p.drop(p.getOffhandItem().copy(), false);
            p.getInventory().offhand.set(0, ItemStack.EMPTY);
        }

        boolean jackpot = Jackpot.active(p); // в джекпоте RCT работает сама
        if (jackpot && mask(p) != 0 && now % 10 == 0) restoreOne(p);

        boolean active = data.flag("rctHeld") && learned(p) && p.isAlive() && !Guard.ceLocked(p)
                && data.ce() >= RCT_COST && (mask(p) != 0 || p.getHealth() < p.getMaxHealth());
        data.setFlag("rctActive", active);
        if (!active) {
            data.setInt("rctLimb", 0);
            return;
        }
        data.spend(RCT_COST);
        if (now % (jackpot ? 3 : 8) == 0) p.heal(1);
        if (now % 3 == 0) Effects.burst(p.serverLevel(), Effects.flame(RCT_COLOR), p.position().add(0, 1, 0), 2, 0.3, 0.03);
        if (now % 20 == 0) Effects.sound(p, SoundEvents.BEACON_AMBIENT, 0.8F, 1.8F);
        if (mask(p) != 0) {
            int progress = data.getInt("rctLimb") + 1;
            if (progress >= (jackpot ? 12 : 50)) {
                restoreOne(p);
                progress = 0;
            }
            data.setInt("rctLimb", progress);
        }
    }
}

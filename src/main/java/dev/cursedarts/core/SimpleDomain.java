package dev.cursedarts.core;

import dev.cursedarts.net.Net;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;

/** Простая территория: круг под ногами гасит гарантированное попадание, пока в ногах есть CE. */
public final class SimpleDomain {
    private static final float MIN_CHARGE = 20;
    private static final float DRAIN = 0.4F; // полных ног хватает секунд на двенадцать

    public static boolean active(LivingEntity e) { return CEData.of(e).flag("simple"); }

    public static void toggle(ServerPlayer p) {
        if (active(p)) {
            set(p, false);
            return;
        }
        if (CEData.of(p).charge(BodyPart.LEGS) < MIN_CHARGE) {
            p.displayClientMessage(Component.translatable("message.cursedarts.need_legs"), true);
            return;
        }
        set(p, true);
        Effects.sound(p, SoundEvents.AMETHYST_BLOCK_RESONATE, 1.5F, 0.8F);
    }

    private static void set(ServerPlayer p, boolean on) {
        CEData.of(p).setFlag("simple", on);
        p.displayClientMessage(Component.translatable("message.cursedarts.simple_" + (on ? "on" : "off")), true);
        Net.syncVisual(p);
    }

    public static void tick(ServerPlayer p) {
        if (!active(p)) return;
        CEData data = CEData.of(p);
        data.setCharge(BodyPart.LEGS, data.charge(BodyPart.LEGS) - DRAIN);
        data.setInvestedAt(BodyPart.LEGS, p.level().getGameTime());
        if (data.charge(BodyPart.LEGS) <= 0 || !p.isAlive()) set(p, false);
    }

    /** true, если попадание территории погашено. Каждое гашение стоит заряда ног. */
    public static boolean block(LivingEntity e) {
        if (!active(e)) return false;
        CEData data = CEData.of(e);
        data.setCharge(BodyPart.LEGS, data.charge(BodyPart.LEGS) - 3);
        Effects.burst((net.minecraft.server.level.ServerLevel) e.level(), Effects.spark(data.color()),
                e.position().add(0, 1, 0), 10, 0.8, 0.1);
        return true;
    }
}

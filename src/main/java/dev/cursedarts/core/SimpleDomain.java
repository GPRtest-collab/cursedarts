package dev.cursedarts.core;

import dev.cursedarts.CursedArts;
import dev.cursedarts.entity.DomainEntity;
import dev.cursedarts.net.Net;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingKnockBackEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Простая территория: раскрывается, пока держат клавишу, стоит на месте и гасит гарантированное попадание,
 * пока хозяин внутри круга и в ногах есть CE.
 */
@Mod.EventBusSubscriber(modid = CursedArts.MODID)
public final class SimpleDomain {
    public static final int CAST_TICKS = 40;
    public static final float RADIUS = 2.5F;
    private static final float MIN_CHARGE = 20;
    private static final float DRAIN = 0.4F; // полных ног хватает секунд на двенадцать
    private static final double CAST_SLACK = 0.8; // насколько можно сместиться, пока круг раскрывается

    public static boolean active(LivingEntity e) { return CEData.of(e).flag("simple"); }

    public static boolean casting(LivingEntity e) { return CEData.of(e).getLong("simpleCast") != 0; }

    /** Сколько тиков уже раскрывается. */
    public static int castTicks(LivingEntity e) {
        long start = CEData.of(e).getLong("simpleCast");
        return start == 0 ? 0 : (int) (e.level().getGameTime() - start);
    }

    /** Точка на полу, где стоит круг. */
    public static Vec3 anchor(LivingEntity e) {
        CEData d = CEData.of(e);
        return new Vec3(Double.longBitsToDouble(d.getLong("simpleX")), Double.longBitsToDouble(d.getLong("simpleY")),
                Double.longBitsToDouble(d.getLong("simpleZ")));
    }

    /** Нажатие: начать раскрытие, а если круг уже стоит, снять его. */
    public static void press(ServerPlayer p) {
        if (active(p)) {
            collapse(p, "simple_off");
            return;
        }
        CEData data = CEData.of(p);
        if (data.charge(BodyPart.LEGS) < MIN_CHARGE) {
            say(p, "need_legs");
            return;
        }
        if (!p.onGround()) return;
        data.setLong("simpleX", Double.doubleToLongBits(p.getX()));
        data.setLong("simpleY", Double.doubleToLongBits(p.getY()));
        data.setLong("simpleZ", Double.doubleToLongBits(p.getZ()));
        data.setLong("simpleCast", p.level().getGameTime());
        Effects.sound(p, SoundEvents.AMETHYST_BLOCK_CHIME, 1.5F, 0.6F);
        Net.syncVisual(p);
    }

    /** Отпустили раньше времени. */
    public static void release(ServerPlayer p) {
        if (casting(p)) interrupt(p);
    }

    private static void interrupt(ServerPlayer p) {
        CEData.of(p).setLong("simpleCast", 0);
        say(p, "simple_cancelled");
        Net.syncVisual(p);
    }

    private static void collapse(ServerPlayer p, String message) {
        CEData.of(p).setFlag("simple", false);
        say(p, message);
        Vec3 center = anchor(p);
        for (int i = 0; i < 40; i++) {
            double angle = Math.PI * 2 * i / 40;
            Effects.burst(p.serverLevel(), Effects.spark(CEData.of(p).color()),
                    center.add(Math.cos(angle) * RADIUS, 0.1, Math.sin(angle) * RADIUS), 1, 0.05, 0.1);
        }
        Effects.sound(p, SoundEvents.GLASS_BREAK, 0.8F, 1.7F);
        Net.syncVisual(p);
    }

    public static void reset(LivingEntity e) {
        CEData.of(e).setFlag("simple", false);
        CEData.of(e).setLong("simpleCast", 0);
    }

    private static boolean left(LivingEntity e, double radius) {
        Vec3 from = e.position().subtract(anchor(e));
        return from.x * from.x + from.z * from.z > radius * radius || Math.abs(from.y) > 2.5;
    }

    public static void tick(ServerPlayer p) {
        CEData data = CEData.of(p);
        if (casting(p)) {
            if (!p.isAlive() || left(p, CAST_SLACK) || data.charge(BodyPart.LEGS) < MIN_CHARGE) {
                interrupt(p);
                return;
            }
            data.setInvestedAt(BodyPart.LEGS, p.level().getGameTime());
            if (castTicks(p) >= CAST_TICKS) {
                data.setLong("simpleCast", 0);
                data.setFlag("simple", true);
                say(p, "simple_on");
                Effects.sound(p, SoundEvents.AMETHYST_BLOCK_RESONATE, 1.5F, 0.8F);
                Net.syncVisual(p);
            }
            return;
        }
        if (!active(p)) return;
        data.setCharge(BodyPart.LEGS, data.charge(BodyPart.LEGS) - DRAIN);
        data.setInvestedAt(BodyPart.LEGS, p.level().getGameTime());
        if (left(p, RADIUS) || !p.isAlive()) collapse(p, "simple_left");
        else if (data.charge(BodyPart.LEGS) <= 0) collapse(p, "simple_off");
    }

    /** true, если попадание территории погашено. Каждое гашение стоит заряда ног. */
    public static boolean block(LivingEntity e) {
        if (!active(e) || left(e, RADIUS)) return false;
        CEData data = CEData.of(e);
        data.setCharge(BodyPart.LEGS, data.charge(BodyPart.LEGS) - 3);
        Effects.burst((ServerLevel) e.level(), Effects.spark(data.color()), e.position().add(0, 1, 0), 10, 0.8, 0.1);
        return true;
    }

    /**
     * Чужая атака срывает раскрытие. Удары самой территории не срывают,
     * иначе внутри неё круг было бы не поставить.
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDamage(LivingDamageEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || !casting(p) || event.getAmount() <= 0) return;
        if (event.getSource().getDirectEntity() instanceof DomainEntity) {
            CEData.of(p).setLong("sureHitAt", p.level().getGameTime());
        } else if (event.getSource().getEntity() != null) {
            interrupt(p);
        }
    }

    @SubscribeEvent
    public static void onKnockback(LivingKnockBackEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || !casting(p)) return;
        if (CEData.of(p).getLong("sureHitAt") == p.level().getGameTime()) event.setCanceled(true);
        else interrupt(p);
    }

    private static void say(ServerPlayer p, String key) {
        p.displayClientMessage(Component.translatable("message.cursedarts." + key), true);
    }
}

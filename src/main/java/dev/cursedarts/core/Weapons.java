package dev.cursedarts.core;

import dev.cursedarts.CursedArts;
import dev.cursedarts.net.Net;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.TieredItem;
import net.minecraft.world.item.Tiers;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.ShieldBlockEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Оружие напитывается только через руку: пока она залита CE полностью, энергия переходит в предмет в ней
 * и держится, пока в руке остаётся не меньше 75%.
 */
@Mod.EventBusSubscriber(modid = CursedArts.MODID)
public final class Weapons {
    private static final float FILL = CEData.PART_MAX, KEEP = CEData.FULL_COVER;

    public static boolean imbuable(ItemStack s) {
        return s.getItem() instanceof SwordItem || s.getItem() instanceof AxeItem || s.getItem() instanceof TridentItem
                || s.getItem() instanceof ShieldItem;
    }

    /** Дерево и камень «захлёбываются» энергией. */
    public static boolean weak(ItemStack s) {
        return s.getItem() instanceof TieredItem t && (t.getTier() == Tiers.WOOD || t.getTier() == Tiers.STONE);
    }

    private static float efficiency(ItemStack s) {
        if (weak(s)) return 0.6F;
        return s.getItem() instanceof TieredItem t && t.getTier() == Tiers.IRON ? 1.25F : 1.0F;
    }

    /** Клинки и топоры: с ними удар кулаком не получается. */
    public static boolean blade(ItemStack s) {
        return imbuable(s) && !(s.getItem() instanceof ShieldItem);
    }

    /** Часть тела, которая держит предмет. */
    public static BodyPart arm(LivingEntity e, InteractionHand hand) {
        boolean right = (hand == InteractionHand.MAIN_HAND) == (e.getMainArm() == HumanoidArm.RIGHT);
        return right ? BodyPart.RIGHT_ARM : BodyPart.LEFT_ARM;
    }

    private static String key(InteractionHand hand) {
        return hand == InteractionHand.MAIN_HAND ? "wMain" : "wOff";
    }

    /** Заряд напитанного предмета (это заряд его руки) или 0, если предмет не напитан. */
    public static float charge(LivingEntity e, InteractionHand hand) {
        ItemStack stack = e.getItemInHand(hand);
        CEData data = CEData.of(e);
        float arm = data.charge(arm(e, hand));
        boolean same = data.getInt(key(hand)) == BuiltInRegistries.ITEM.getId(stack.getItem());
        if (!imbuable(stack) || arm < (same ? KEEP : FILL)) {
            data.setInt(key(hand), 0);
            return 0;
        }
        data.setInt(key(hand), BuiltInRegistries.ITEM.getId(stack.getItem()));
        return arm;
    }

    private static void drain(LivingEntity e, InteractionHand hand, float amount) {
        CEData data = CEData.of(e);
        data.setCharge(arm(e, hand), Math.max(0, data.charge(arm(e, hand)) - amount));
    }

    public static void tick(ServerPlayer p) {
        for (InteractionHand hand : InteractionHand.values()) charge(p, hand);
    }

    public static boolean armed(LivingEntity e) {
        return blade(e.getMainHandItem()) && charge(e, InteractionHand.MAIN_HAND) > 0;
    }

    /** Удар напитанным оружием: часть энергии бьёт, часть уходит в рассечение и проходит сквозь защиту. */
    public static Combat.Hit hit(LivingEntity attacker, LivingEntity target, float damage) {
        CEData data = CEData.of(attacker);
        ServerLevel level = (ServerLevel) attacker.level();
        ItemStack weapon = attacker.getMainHandItem();
        float charge = charge(attacker, InteractionHand.MAIN_HAND);
        float power = charge * efficiency(weapon);
        long now = level.getGameTime();

        float chance = CEConfig.SPARK_CHANCE.get().floatValue() + charge / 100F * 0.08F;
        if (now - data.investedAt(arm(attacker, InteractionHand.MAIN_HAND)) <= 30) chance *= 2;
        if (now < data.getLong("zoneUntil")) chance += 0.10F;
        boolean spark = attacker.getRandom().nextFloat() < chance;

        float result = damage + power * 0.065F;
        float pierce = power * 0.045F;
        drain(attacker, InteractionHand.MAIN_HAND, CEData.PART_MAX);
        data.setInt("wMain", 0);

        Vec3 dir = target.position().subtract(attacker.position()).normalize();
        Vec3 at = target.position().add(0, target.getBbHeight() * 0.6, 0).subtract(dir.scale(target.getBbWidth() * 0.5));
        target.knockback(0.3 + charge / 200.0, -dir.x, -dir.z);
        level.sendParticles(ParticleTypes.SWEEP_ATTACK, at.x, at.y, at.z, 1, 0, 0, 0, 0);

        if (spark) {
            result *= 2.5F;
            Combat.blackFlash(attacker, target, at, dir);
        } else {
            Effects.burst(level, Effects.flame(data.color()), at, 18, 0.25, 0.12);
            Effects.burst(level, Effects.spark(data.color()), at, 18, 0.15, 0.45);
            Effects.sound(target, SoundEvents.PLAYER_ATTACK_SWEEP, 1.0F, 1.2F);
        }
        data.setInt("wPierce", Math.round(pierce * 100));

        if (weak(weapon)) { // дерево и камень не выдерживают энергии
            weapon.hurtAndBreak(Math.max(8, weapon.getMaxDamage() / 6), attacker, a -> a.broadcastBreakEvent(EquipmentSlot.MAINHAND));
            Effects.sound(target, SoundEvents.ITEM_BREAK, 0.8F, 0.6F);
            if (attacker instanceof ServerPlayer p) p.displayClientMessage(Component.translatable("message.cursedarts.weapon_choke"), true);
        }
        Net.animate(attacker, weapon.getItem() instanceof AxeItem ? "axe_chop"
                : weapon.getItem() instanceof TridentItem ? "trident_sweep" : combo(data) ? "sword_backhand" : "sword_cut");
        return new Combat.Hit(result, true, spark);
    }

    /** Удары мечом чередуются: сверху наискось и обратный горизонтальный. */
    private static boolean combo(CEData data) {
        boolean back = data.flag("backhand");
        data.setFlag("backhand", !back);
        return back;
    }

    /** Блок клинком: урон принимает на себя прочность меча. Возвращает оставшийся урон или -1, если блок пробит. */
    static float bladeGuard(LivingEntity victim, float amount, boolean cursed) {
        CEData data = CEData.of(victim);
        ItemStack sword = victim.getMainHandItem();
        float imbued = charge(victim, InteractionHand.MAIN_HAND);
        float arms = Math.max(data.charge(BodyPart.RIGHT_ARM), data.charge(BodyPart.LEFT_ARM));
        if (cursed && arms < 15) return -1;

        int wear = Math.max(1, Math.round(amount));
        if (weak(sword) && imbued > 0) wear += sword.getMaxDamage() / 8;
        sword.hurtAndBreak(wear, victim, v -> v.broadcastBreakEvent(EquipmentSlot.MAINHAND));

        if (imbued > 0) {
            drain(victim, InteractionHand.MAIN_HAND, cursed ? 25 : 6);
            return cursed ? amount * 0.25F : 0;
        }
        return cursed ? amount * 0.4F : amount * 0.25F;
    }

    /** Напитанный щит парирует, а напитанный клинок частично прорубает чужой щит. */
    @SubscribeEvent
    public static void onShield(ShieldBlockEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide) return;
        InteractionHand hand = victim.getUsedItemHand();
        float charge = charge(victim, hand);
        var direct = event.getDamageSource().getDirectEntity();
        if (charge > 0) {
            boolean parry = victim.getTicksUsingItem() <= 15; // щит поднят в последний момент
            drain(victim, hand, parry ? 15 : 8);
            event.setShieldTakesDamage(false);
            if (direct instanceof LivingEntity attacker) {
                Vec3 away = attacker.position().subtract(victim.position()).normalize();
                attacker.knockback(parry ? 1.3 : 0.5, -away.x, -away.z);
                if (parry) {
                    attacker.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 30, 2));
                    attacker.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 40, 0));
                }
            }
            Effects.burst((ServerLevel) victim.level(), Effects.spark(CEData.of(victim).color()),
                    victim.getEyePosition().add(victim.getLookAngle().scale(0.7)).add(0, -0.4, 0), parry ? 30 : 10, 0.2, 0.4);
            if (parry) Effects.sound(victim, SoundEvents.ANVIL_LAND, 0.5F, 1.9F);
        } else if (direct instanceof LivingEntity attacker && armed(attacker)) {
            event.setBlockedDamage(event.getOriginalBlockedDamage() * 0.7F);
        }
    }

    /** Рассекающая часть удара добавляется уже после брони. */
    @SubscribeEvent
    public static void afterArmor(LivingDamageEvent event) {
        if (!(event.getSource().getDirectEntity() instanceof LivingEntity attacker)) return;
        CEData data = CEData.of(attacker);
        int pierce = data.getInt("wPierce");
        if (pierce == 0) return;
        data.setInt("wPierce", 0);
        event.setAmount(event.getAmount() + pierce / 100F);
    }
}

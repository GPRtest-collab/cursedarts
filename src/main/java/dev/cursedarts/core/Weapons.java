package dev.cursedarts.core;

import dev.cursedarts.CursedArts;
import dev.cursedarts.net.Net;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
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

/** Напитывание оружия проклятой энергией, ножны и иай. */
@Mod.EventBusSubscriber(modid = CursedArts.MODID)
public final class Weapons {
    public static final float MIN = 15;
    /** Окно удара после выхватывания напитанной катаны: 0.25-0.45 секунды. */
    public static final int IAI_FROM = 5, IAI_TO = 9;

    public static boolean imbuable(ItemStack s) {
        return s.getItem() instanceof SwordItem || s.getItem() instanceof AxeItem || s.getItem() instanceof TridentItem
                || s.getItem() instanceof ShieldItem || s.getItem() instanceof SayaItem && SayaItem.filled(s);
    }

    /** Дерево и камень «захлёбываются» энергией. */
    public static boolean weak(ItemStack s) {
        return s.getItem() instanceof TieredItem t && (t.getTier() == Tiers.WOOD || t.getTier() == Tiers.STONE);
    }

    private static float efficiency(ItemStack s) {
        if (weak(s)) return 0.6F;
        return s.getItem() instanceof TieredItem t && t.getTier() == Tiers.IRON ? 1.25F : 1.0F;
    }

    private static String key(InteractionHand hand) {
        return hand == InteractionHand.MAIN_HAND ? "wMain" : "wOff";
    }

    public static float charge(LivingEntity e, InteractionHand hand) {
        return CEData.of(e).getInt(key(hand)) / 10F;
    }

    public static void setCharge(LivingEntity e, InteractionHand hand, float value) {
        CEData data = CEData.of(e);
        float v = Math.max(0, Math.min(CEData.PART_MAX, value));
        data.setInt(key(hand), Math.round(v * 10));
        if (v > 0) { // запоминаем, какой именно предмет напитан
            data.setInt(key(hand) + "Item", BuiltInRegistries.ITEM.getId(e.getItemInHand(hand).getItem()));
            if (e instanceof Player p) data.setInt(key(hand) + "Slot", hand == InteractionHand.MAIN_HAND ? p.getInventory().selected : 0);
        }
    }

    public static void tick(ServerPlayer p) {
        CEData data = CEData.of(p);
        long now = p.level().getGameTime();
        float cost = CEConfig.CHARGE_COST.get().floatValue();
        int mode = Guard.ceLocked(p) ? 0 : data.getInt("wMode");

        for (InteractionHand hand : InteractionHand.values()) {
            float charge = charge(p, hand);
            if (charge <= 0) continue;
            ItemStack stack = p.getItemInHand(hand);
            boolean same = BuiltInRegistries.ITEM.getId(stack.getItem()) == data.getInt(key(hand) + "Item")
                    && (hand == InteractionHand.OFF_HAND || p.getInventory().selected == data.getInt(key(hand) + "Slot"));
            if (!same || !imbuable(stack)) { // оружие убрали: энергия возвращается
                data.setCe(data.ce() + charge * cost);
                setCharge(p, hand, 0);
            } else if (mode == 0 && now - data.getLong("wInvestedAt") > 160) {
                float back = Math.min(0.5F, charge);
                setCharge(p, hand, charge - back);
                data.setCe(data.ce() + back * cost);
            }
        }

        if (mode != 0) {
            // сначала оружие в правой руке, когда оно полное - щит или ножны в левой
            InteractionHand hand = null;
            for (InteractionHand h : InteractionHand.values()) {
                if (!imbuable(p.getItemInHand(h))) continue;
                if (mode > 0 ? charge(p, h) < CEData.PART_MAX : charge(p, h) > 0) {
                    hand = h;
                    break;
                }
            }
            if (hand != null) {
                float charge = charge(p, hand);
                if (mode > 0) {
                    float add = Math.min(5, Math.min(CEData.PART_MAX - charge, data.ce() / cost));
                    if (add > 0.05F) {
                        setCharge(p, hand, charge + add);
                        data.spend(add * cost);
                        data.setLong("wInvestedAt", now);
                        if (charge < CEData.PART_MAX && charge + add >= CEData.PART_MAX) {
                            Effects.sound(p, SoundEvents.AMETHYST_BLOCK_CHIME, 1.2F, 1.4F);
                        }
                    }
                } else {
                    float back = Math.min(6, charge);
                    setCharge(p, hand, charge - back);
                    data.setCe(data.ce() + back * cost);
                }
            }
        }

        // щит и трезубец рисуются своими моделями, поэтому вместо обводки от них идут искры
        if (now % 3 == 0) {
            for (InteractionHand hand : InteractionHand.values()) {
                ItemStack stack = p.getItemInHand(hand);
                if (charge(p, hand) < MIN || !(stack.getItem() instanceof ShieldItem || stack.getItem() instanceof TridentItem)) continue;
                Vec3 look = p.getViewVector(1);
                Vec3 side = look.cross(new Vec3(0, 1, 0)).normalize().scale(hand == InteractionHand.MAIN_HAND ? 0.45 : -0.45);
                Effects.burst(p.serverLevel(), Effects.spark(data.color()),
                        p.position().add(0, 0.9, 0).add(side).add(look.x * 0.35, 0, look.z * 0.35), 2, 0.15, 0.02);
            }
        }
    }

    public static void sheathe(Player player) {
        player.getCooldowns().addCooldown(ModContent.KATANA.get(), 8);
        player.getCooldowns().addCooldown(ModContent.SAYA.get(), 8);
        if (player.level().isClientSide) return;
        ItemStack katana = player.getMainHandItem();
        ItemStack saya = player.getOffhandItem().copy();
        saya.getOrCreateTag().put(SayaItem.KATANA, katana.save(new CompoundTag()));
        float charge = charge(player, InteractionHand.MAIN_HAND);
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        player.setItemInHand(InteractionHand.OFF_HAND, saya);
        setCharge(player, InteractionHand.MAIN_HAND, 0);
        setCharge(player, InteractionHand.OFF_HAND, charge);
        Effects.sound(player, SoundEvents.ARMOR_EQUIP_IRON, 0.8F, 1.5F);
        Net.animate(player, "sheathe");
    }

    public static void draw(Player player) {
        player.getCooldowns().addCooldown(ModContent.KATANA.get(), 8);
        player.getCooldowns().addCooldown(ModContent.SAYA.get(), 8);
        if (player.level().isClientSide) return;
        ItemStack saya = player.getOffhandItem().copy();
        ItemStack katana = ItemStack.of(saya.getOrCreateTag().getCompound(SayaItem.KATANA));
        saya.removeTagKey(SayaItem.KATANA);
        float charge = charge(player, InteractionHand.OFF_HAND);
        setCharge(player, InteractionHand.OFF_HAND, 0);
        player.setItemInHand(InteractionHand.OFF_HAND, saya);
        player.setItemInHand(InteractionHand.MAIN_HAND, katana);
        setCharge(player, InteractionHand.MAIN_HAND, charge);
        CEData.of(player).setLong("drawAt", charge >= MIN ? player.level().getGameTime() : 0);
        Effects.sound(player, SoundEvents.TRIDENT_RIPTIDE_1, 0.4F, 1.9F);
        Effects.sound(player, SoundEvents.ARMOR_EQUIP_IRON, 0.8F, 1.9F);
        Net.animate(player, "draw");
    }

    /** Удар попадает в окно иай: напитанный клинок только что выхвачен из ножен. */
    public static boolean iaiReady(LivingEntity e) {
        long at = CEData.of(e).getLong("drawAt");
        long passed = e.level().getGameTime() - at;
        return at != 0 && passed >= IAI_FROM && passed <= IAI_TO && e.getMainHandItem().getItem() instanceof KatanaItem
                && charge(e, InteractionHand.MAIN_HAND) >= MIN;
    }

    public static boolean armed(LivingEntity e) {
        ItemStack s = e.getMainHandItem();
        return imbuable(s) && !(s.getItem() instanceof ShieldItem) && !(s.getItem() instanceof SayaItem)
                && charge(e, InteractionHand.MAIN_HAND) >= MIN;
    }

    /** Удар напитанным оружием: часть энергии бьёт, часть уходит в рассечение и проходит сквозь защиту. */
    public static Combat.Hit hit(LivingEntity attacker, LivingEntity target, float damage) {
        CEData data = CEData.of(attacker);
        ServerLevel level = (ServerLevel) attacker.level();
        ItemStack weapon = attacker.getMainHandItem();
        float charge = charge(attacker, InteractionHand.MAIN_HAND);
        float power = charge * efficiency(weapon);
        boolean iai = iaiReady(attacker);
        data.setLong("drawAt", 0);
        long now = level.getGameTime();

        float chance = CEConfig.SPARK_CHANCE.get().floatValue() + charge / 100F * 0.08F;
        if (now - data.getLong("wInvestedAt") <= 30) chance *= 2;
        if (now < data.getLong("zoneUntil")) chance += 0.10F;
        boolean spark = attacker.getRandom().nextFloat() < chance;

        float result = damage + power * 0.065F;
        float pierce = power * 0.045F;
        setCharge(attacker, InteractionHand.MAIN_HAND, 0);

        Vec3 dir = target.position().subtract(attacker.position()).normalize();
        Vec3 at = target.position().add(0, target.getBbHeight() * 0.6, 0).subtract(dir.scale(target.getBbWidth() * 0.5));
        if (iai) {
            result += 3 + charge * 0.05F;
            pierce += 2;
            target.knockback(1.6, -dir.x, -dir.z);
            Effects.airRing(level, at, dir, 1.8F);
            Effects.burst(level, Effects.spark(0xFFFFFF), at, 30, 0.35, 0.5);
            Effects.sound(target, SoundEvents.PLAYER_ATTACK_SWEEP, 1.5F, 0.6F);
            Effects.sound(target, SoundEvents.TRIDENT_HIT, 1.0F, 1.5F);
        } else {
            target.knockback(0.3 + charge / 200.0, -dir.x, -dir.z);
        }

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
        Net.animate(attacker, "slash_right");
        return new Combat.Hit(result, true, spark);
    }

    /** Блок клинком: урон принимает на себя прочность меча. Возвращает оставшийся урон или -1, если блок пробит. */
    static float bladeGuard(LivingEntity victim, float amount, boolean cursed) {
        CEData data = CEData.of(victim);
        ItemStack sword = victim.getMainHandItem();
        float imbued = charge(victim, InteractionHand.MAIN_HAND);
        float arms = Math.max(data.charge(BodyPart.RIGHT_ARM), data.charge(BodyPart.LEFT_ARM));
        if (cursed && imbued < MIN && arms < MIN) return -1;

        int wear = Math.max(1, Math.round(amount));
        if (weak(sword) && imbued >= MIN) wear += sword.getMaxDamage() / 8;
        sword.hurtAndBreak(wear, victim, v -> v.broadcastBreakEvent(EquipmentSlot.MAINHAND));

        if (imbued >= MIN) {
            setCharge(victim, InteractionHand.MAIN_HAND, imbued - (cursed ? 25 : 6));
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
        if (charge >= MIN) {
            boolean parry = victim.getTicksUsingItem() <= 15; // щит поднят в последний момент
            setCharge(victim, hand, charge - (parry ? 15 : 8));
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

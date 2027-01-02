package dev.cursedarts.core;

import dev.cursedarts.CursedArts;
import dev.cursedarts.entity.DomainEntity;
import dev.cursedarts.entity.SlashEntity;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SwordItem;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingEntityUseItemEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.entity.player.PlayerWakeUpEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = CursedArts.MODID)
public final class LimbEvents {
    /** Шанс отрубить конечность: только острое. */
    private static float chance(DamageSource source) {
        Entity direct = source.getDirectEntity();
        if (direct instanceof SlashEntity) return 0.2F;
        if (direct instanceof dev.cursedarts.entity.BloodDiscEntity) return 0.25F;
        if (direct instanceof DomainEntity domain) return domain.theme() == 0 ? 0.03F : 0;
        if (direct instanceof ThrownTrident) return 0.18F;
        if (!(direct instanceof LivingEntity attacker)) return 0;
        if (source.is(DamageTypes.INDIRECT_MAGIC)) { // Cleave
            return "shrine".equals(CEData.of(attacker).technique()) ? 0.35F : 0;
        }
        if (source.is(DamageTypes.PLAYER_ATTACK) || source.is(DamageTypes.MOB_ATTACK)) {
            if (!Touch.active(attacker).isEmpty() && CEData.of(attacker).flag("cutHit")) return 0.2F;
            Item item = attacker.getMainHandItem().getItem();
            return item instanceof SwordItem || item instanceof AxeItem ? 0.2F : 0;
        }
        return 0;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDamage(LivingDamageEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || p.isCreative()) return;
        if (event.getAmount() < 2 || event.getAmount() >= p.getHealth()) return;
        if (event.getSource().getDirectEntity() instanceof dev.cursedarts.entity.BloodBeamEntity beam) {
            // сильный выстрел Piercing Blood может оторвать руку
            if (!beam.stream() && p.getRandom().nextFloat() < 0.25F) Limbs.severArm(p);
            return;
        }
        float chance = chance(event.getSource());
        if (chance <= 0) return;
        CEData data = CEData.of(p);
        // каждый острый удар без потери повышает шанс следующего
        int streak = data.getInt("cutStreak");
        if (p.getRandom().nextFloat() < chance + (chance >= 0.1F ? streak * 0.06F : 0)) {
            data.setInt("cutStreak", 0);
            Limbs.sever(p);
        } else {
            data.setInt("cutStreak", streak + 1);
        }
    }

    /** Джекпот: тело чинится быстрее, чем его ломают. */
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onJackpotDamage(LivingDamageEvent event) {
        LivingEntity victim = event.getEntity();
        if (!Jackpot.active(victim) || event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return;
        float amount = event.getAmount() * (victim instanceof ServerPlayer ? 0.5F : 0.35F);
        event.setAmount(Math.max(0, Math.min(amount, victim.getHealth() - 1)));
    }

    @SubscribeEvent
    public static void onAttack(AttackEntityEvent event) {
        if (!event.getEntity().level().isClientSide && Limbs.armless(event.getEntity())) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onLeftClick(PlayerInteractEvent.LeftClickBlock event) {
        if (!event.getLevel().isClientSide && Limbs.armless(event.getEntity())) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onBreakSpeed(PlayerEvent.BreakSpeed event) {
        if (!event.getEntity().level().isClientSide && Limbs.armless(event.getEntity())) event.setCanceled(true);
    }

    /** Выспался в кровати: всё на месте. */
    @SubscribeEvent
    public static void onWake(PlayerWakeUpEvent event) {
        if (event.getEntity() instanceof ServerPlayer p && p.isSleepingLongEnough()) Limbs.restoreAll(p);
    }

    @SubscribeEvent
    public static void onEat(LivingEntityUseItemEvent.Finish event) {
        if (event.getEntity() instanceof ServerPlayer p
                && (event.getItem().is(Items.GOLDEN_APPLE) || event.getItem().is(Items.ENCHANTED_GOLDEN_APPLE))) {
            Limbs.restoreAll(p);
        }
    }
}

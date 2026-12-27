package dev.cursedarts.core;

import dev.cursedarts.CursedArts;
import dev.cursedarts.entity.DomainEntity;
import dev.cursedarts.entity.SlashEntity;
import net.minecraft.server.level.ServerPlayer;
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
        if (direct instanceof SlashEntity) return 0.15F;
        if (direct instanceof DomainEntity domain) return domain.theme() == 0 ? 0.03F : 0;
        if (direct instanceof ThrownTrident) return 0.08F;
        if (!(direct instanceof LivingEntity attacker)) return 0;
        if (source.is(DamageTypes.INDIRECT_MAGIC)) { // Cleave
            return "shrine".equals(CEData.of(attacker).technique()) ? 0.3F : 0;
        }
        if (source.is(DamageTypes.PLAYER_ATTACK) || source.is(DamageTypes.MOB_ATTACK)) {
            Item item = attacker.getMainHandItem().getItem();
            return item instanceof SwordItem || item instanceof AxeItem ? 0.07F : 0;
        }
        return 0;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDamage(LivingDamageEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || p.isCreative()) return;
        if (event.getAmount() < 2 || event.getAmount() >= p.getHealth()) return;
        if (p.getRandom().nextFloat() < chance(event.getSource())) Limbs.sever(p);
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

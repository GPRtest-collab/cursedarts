package dev.cursedarts.technique;

import dev.cursedarts.core.*;
import dev.cursedarts.entity.InfusedBlockEntity;
import dev.cursedarts.technique.domain.Domains;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;

public final class MobAbilities {
    /** Один раз на моба решает, есть ли у него техника или усиление. */
    public static void roll(Mob mob) {
        if (!(mob instanceof Enemy) || !mob.canChangeDimensions()) return; // боссов не трогаем
        CEData data = CEData.of(mob);
        if (data.flag("rolled") || mob.getServer() == null) return;
        data.setFlag("rolled", true);
        float r = mob.getRandom().nextFloat();
        data.setColor(CEData.CURSE_PURPLE);
        boolean allowed = WorldSettings.get(mob.getServer()).mobTechniques;
        double shrine = allowed ? CEConfig.MOB_SHRINE_CHANCE.get() : 0;
        double boogie = allowed ? CEConfig.MOB_BOOGIE_CHANCE.get() : 0;
        double gamble = allowed ? CEConfig.MOB_GAMBLE_CHANCE.get() : 0;
        double blood = allowed ? CEConfig.MOB_BLOOD_CHANCE.get() : 0;
        double flames = allowed ? CEConfig.MOB_FLAMES_CHANCE.get() : 0;
        double tides = allowed ? CEConfig.MOB_TIDES_CHANCE.get() : 0;
        double frost = allowed ? CEConfig.MOB_ICE_CHANCE.get() : 0;
        if (r < shrine) data.setTechnique("shrine");
        else if (r < shrine + gamble) data.setTechnique("idle_death_gamble");
        else if (r < shrine + gamble + boogie) data.setTechnique("boogie_woogie");
        else if (r < shrine + gamble + boogie + blood) data.setTechnique("blood_manipulation");
        else if (r < shrine + gamble + boogie + blood + flames) data.setTechnique("disaster_flames");
        else if (r < shrine + gamble + boogie + blood + flames + tides) data.setTechnique("disaster_tides");
        else if (r < shrine + gamble + boogie + blood + flames + tides + frost) data.setTechnique("ice_formation");
        else if (r >= shrine + gamble + boogie + blood + flames + tides + frost + CEConfig.MOB_CURSE_CHANCE.get()) return;
        data.setFlag("reinforced", true);
        AttributeInstance health = mob.getAttribute(Attributes.MAX_HEALTH);
        if (health != null) {
            health.addPermanentModifier(new AttributeModifier("cursedarts curse", 8, AttributeModifier.Operation.ADDITION));
            mob.setHealth(mob.getMaxHealth());
        }
    }

    /** Подпись над проклятием показывается только если включено в настройках мира. */
    private static void name(Mob mob, CEData data) {
        if (mob.getServer() == null) return;
        boolean show = WorldSettings.get(mob.getServer()).curseNames;
        Component current = mob.getCustomName();
        boolean ours = current != null && current.getContents() instanceof TranslatableContents text
                && text.getKey().startsWith("entity.cursedarts.curse");
        if (show && current == null) {
            mob.setCustomName(data.technique().isEmpty() ? Component.translatable("entity.cursedarts.curse")
                    : Component.translatable("entity.cursedarts.curse_with",
                    Component.translatable("technique.cursedarts." + data.technique())));
        } else if (!show && ours) {
            mob.setCustomName(null);
        }
    }

    public static void tick(Mob mob) {
        CEData data = CEData.of(mob);
        String id = data.technique();
        if (!id.isEmpty() && mob.getServer() != null && !WorldSettings.get(mob.getServer()).mobTechniques) id = "";
        boolean reinforced = data.flag("reinforced") || !id.isEmpty();
        if (!reinforced || Frost.frozen(mob)) return;
        ServerLevel level = (ServerLevel) mob.level();
        long now = level.getGameTime();
        if (now % 20 == 0) name(mob, data);
        Jackpot.tick(mob, false);

        // территория: в ответ на чужую или когда прижало
        long domainAt = data.getLong("domainAt");
        if (domainAt != 0 && now >= domainAt && !id.isEmpty()) {
            data.setLong("domainAt", 0);
            Domains.mobExpand(mob);
        } else if (domainAt == 0 && !data.flag("usedDomain") && !data.flag("triedDomain") && !id.isEmpty()
                && mob.getTarget() != null && mob.getHealth() < mob.getMaxHealth() * 0.6F) {
            data.setFlag("triedDomain", true);
            if (mob.getRandom().nextFloat() < 0.35F) data.setLong("domainAt", now + 1);
        }

        if (now % 4 == 0) {
            Effects.burst(level, Effects.flame(data.color()), mob.position().add(0, mob.getBbHeight() * 0.5, 0),
                    2, mob.getBbWidth() * 0.4, 0.01);
        }
        LivingEntity target = mob.getTarget();
        if (target == null || !target.isAlive()) return;

        // перед ударом моб вливает CE в руку
        if (data.charge(BodyPart.RIGHT_ARM) == 0 && now >= data.getLong("reinforceAt") && mob.distanceTo(target) < 5) {
            data.setCharge(BodyPart.RIGHT_ARM, 50);
            data.setInvestedAt(BodyPart.RIGHT_ARM, now);
            data.setLong("reinforceAt", now + 80);
        }

        long followAt = data.getLong("followAt");
        if (followAt != 0 && now >= followAt) {
            data.setLong("followAt", 0);
            if (level.getEntity(data.getInt("followBlock")) instanceof InfusedBlockEntity block && id.equals("boogie_woogie")) {
                BoogieWoogie.swap(mob, block, data.color());
            }
        }

        Technique technique = Techniques.get(id);
        if (technique == null || now < data.getLong("cooldown")) return;
        if (mob.distanceTo(target) > 20 || !mob.hasLineOfSight(target)) return;
        data.setLong("cooldown", now + 100 + mob.getRandom().nextInt(80));
        technique.useByMob(mob, target);
    }
}

package dev.cursedarts.client;

import dev.cursedarts.CursedArts;
import dev.cursedarts.net.Net;
import dev.kosmx.playerAnim.api.firstPerson.FirstPersonConfiguration;
import dev.kosmx.playerAnim.api.firstPerson.FirstPersonMode;
import dev.kosmx.playerAnim.api.layered.IAnimation;
import dev.kosmx.playerAnim.api.layered.KeyframeAnimationPlayer;
import dev.kosmx.playerAnim.api.layered.ModifierLayer;
import dev.kosmx.playerAnim.api.layered.modifier.AbstractFadeModifier;
import dev.kosmx.playerAnim.core.data.KeyframeAnimation;
import dev.kosmx.playerAnim.core.util.Ease;
import dev.kosmx.playerAnim.minecraftApi.PlayerAnimationAccess;
import dev.kosmx.playerAnim.minecraftApi.PlayerAnimationRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.util.HashMap;
import java.util.Map;

public final class ClientHandler {
    static Net.Sync data = new Net.Sync(0, 1, 0, 0, 0, "", 0, false, 0x2FA8FF, 0, new int[0]);
    static final Map<Integer, Net.Visual> VISUALS = new HashMap<>();
    static Net.Settings pendingSettings;
    static final Map<Integer, Long> CASTS = new HashMap<>();
    static final Map<Integer, Integer> POSES = new HashMap<>();
    static final Map<Integer, BlockState> HELD = new HashMap<>();
    static float shakeStrength;
    static int shakeTicks;

    public static void sync(Net.Sync m) { data = m; }

    public static void visual(Net.Visual m) {
        VISUALS.put(m.entity(), m);
        var level = Minecraft.getInstance().level;
        if ((m.flags() & 4) == 0) CASTS.remove(m.entity()); // начало раскрытия запоминаем по своим часам
        else if (level != null) CASTS.putIfAbsent(m.entity(), level.getGameTime() - m.cast());
        pose(m);
        if (m.heldBlock() == 0) HELD.remove(m.entity());
        else HELD.put(m.entity(), Block.stateById(m.heldBlock()));
    }

    /** Меню открывается из клиентского тика, когда закончится экран загрузки. */
    public static void openSettings(Net.Settings m) { pendingSettings = m; }

    public static void shake(Net.Shake m) {
        shakeStrength = m.strength();
        shakeTicks = m.ticks();
    }

    /** Позы удержания (блок, стрела Fuga, двери) живут отдельным слоем, пока их подтверждает сервер. */
    @SuppressWarnings("unchecked")
    private static void pose(Net.Visual m) {
        if (m.pose() == POSES.getOrDefault(m.entity(), 0) || Minecraft.getInstance().level == null) return;
        if (!(Minecraft.getInstance().level.getEntity(m.entity()) instanceof AbstractClientPlayer player)) return;
        ModifierLayer<IAnimation> layer = (ModifierLayer<IAnimation>) PlayerAnimationAccess
                .getPlayerAssociatedData(player).get(CursedArts.id("guard"));
        if (layer == null) return;
        String name = m.pose() == 1 ? "guard" : m.pose() == Net.BLADE_GUARD ? "blade_guard" : m.pose() == 2 ? "bow_hold" : m.pose() == 3 ? "doors_hold" : m.pose() == 4 ? "pierce_hold"
                : m.pose() == 8 ? "calm_hold" : m.pose() == 9 || m.pose() == 10 ? "floor_hold"
                : m.pose() == 5 ? "volcano_hold" : m.pose() == 6 ? "meteor_hold" : null;
        KeyframeAnimation anim = name == null ? null : PlayerAnimationRegistry.getAnimation(CursedArts.id(name));
        POSES.put(m.entity(), m.pose());
        layer.replaceAnimationWithFade(AbstractFadeModifier.standardFadeIn(3, Ease.INOUTSINE), anim == null ? null
                : new KeyframeAnimationPlayer(anim)
                        .setFirstPersonMode(FirstPersonMode.THIRD_PERSON_MODEL)
                        // выдох в ладонь и касание пола от первого лица не должны закрывать обзор
                        .setFirstPersonConfiguration(new FirstPersonConfiguration(m.pose() < 8 || m.pose() > 10, true, false, false)));
    }

    @SuppressWarnings("unchecked")
    public static void animate(Net.Animate m) {
        if (Minecraft.getInstance().level == null) return;
        Entity e = Minecraft.getInstance().level.getEntity(m.entity());
        if (e instanceof net.minecraft.world.entity.Mob mob) {
            mob.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
            return;
        }
        if (!(e instanceof AbstractClientPlayer player)) return;
        ModifierLayer<IAnimation> layer = (ModifierLayer<IAnimation>) PlayerAnimationAccess
                .getPlayerAssociatedData(player).get(CursedArts.id("animation"));
        KeyframeAnimation anim = PlayerAnimationRegistry.getAnimation(CursedArts.id(m.name()));
        if (layer == null || anim == null) return;
        layer.replaceAnimationWithFade(AbstractFadeModifier.standardFadeIn(2, Ease.INOUTSINE),
                new KeyframeAnimationPlayer(anim)
                        .setFirstPersonMode(FirstPersonMode.THIRD_PERSON_MODEL)
                        .setFirstPersonConfiguration(new FirstPersonConfiguration(true, true, true, true)));
    }
}

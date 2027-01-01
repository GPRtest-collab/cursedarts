package dev.cursedarts.net;

import dev.cursedarts.CursedArts;
import dev.cursedarts.client.ClientHandler;
import dev.cursedarts.core.*;
import dev.cursedarts.entity.DoorsEntity;
import dev.cursedarts.technique.BlockThrow;
import dev.cursedarts.technique.Technique;
import dev.cursedarts.technique.Techniques;
import dev.cursedarts.technique.domain.Domains;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.Optional;
import java.util.function.Supplier;

public final class Net {
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            CursedArts.id("main"), () -> "12", "12"::equals, "12"::equals);

    public record Charge(int part, int mode) {}
    public record Action(int action, boolean sneaking) {}
    public record Sync(float ce, float maxCe, float right, float left, float legs, String technique, int ability,
                       boolean curse, int color, int jackpot, int[] selected) {}
    public record Visual(int entity, int heldBlock, float right, float left, float legs, int color, int pose, int lost, boolean rct, int flags,
                         int cast, double circleX, double circleY, double circleZ, int surge,
                         int weaponMain, int weaponOff) {}
    public record Animate(int entity, String name) {}
    public record Shake(float strength, int ticks) {}
    /** open=true: сервер просит открыть меню; от клиента: сохранить. */
    public record Settings(boolean mobTechniques, boolean groundDamage, boolean realisticDeath, boolean animeStyle,
                           boolean realisticUnlock, boolean curseNames, boolean tooltips) {}

    public static final int LEAP = 0, TECHNIQUE = 1, GRAB_THROW = 2, CYCLE = 3, DOMAIN = 4, GUARD_ON = 5, GUARD_OFF = 6, TECH_RELEASE = 7, RCT_ON = 8, RCT_OFF = 9, TRAMPOLINE = 10, SIMPLE = 11, SIMPLE_RELEASE = 12, WEAPON_ON = 13, WEAPON_OFF = 14;

    public static final int BLADE_GUARD = 20;

    public static void register() {
        Optional<NetworkDirection> toServer = Optional.of(NetworkDirection.PLAY_TO_SERVER);
        Optional<NetworkDirection> toClient = Optional.of(NetworkDirection.PLAY_TO_CLIENT);
        CHANNEL.registerMessage(0, Charge.class,
                (m, b) -> { b.writeVarInt(m.part()); b.writeVarInt(m.mode()); },
                b -> new Charge(b.readVarInt(), b.readVarInt()), Net::onCharge, toServer);
        CHANNEL.registerMessage(1, Action.class,
                (m, b) -> { b.writeVarInt(m.action()); b.writeBoolean(m.sneaking()); },
                b -> new Action(b.readVarInt(), b.readBoolean()), Net::onAction, toServer);
        CHANNEL.registerMessage(2, Sync.class,
                (m, b) -> { b.writeFloat(m.ce()); b.writeFloat(m.maxCe()); b.writeFloat(m.right());
                    b.writeFloat(m.left()); b.writeFloat(m.legs()); b.writeUtf(m.technique()); b.writeVarInt(m.ability());
                    b.writeBoolean(m.curse()); b.writeInt(m.color()); b.writeVarInt(m.jackpot()); b.writeVarIntArray(m.selected()); },
                b -> new Sync(b.readFloat(), b.readFloat(), b.readFloat(), b.readFloat(), b.readFloat(), b.readUtf(),
                        b.readVarInt(), b.readBoolean(), b.readInt(), b.readVarInt(), b.readVarIntArray()),
                (m, c) -> client(c, () -> ClientHandler.sync(m)), toClient);
        CHANNEL.registerMessage(3, Visual.class,
                (m, b) -> { b.writeVarInt(m.entity()); b.writeVarInt(m.heldBlock()); b.writeFloat(m.right());
                    b.writeFloat(m.left()); b.writeFloat(m.legs()); b.writeInt(m.color()); b.writeVarInt(m.pose()); b.writeVarInt(m.lost()); b.writeBoolean(m.rct()); b.writeVarInt(m.flags());
                    b.writeVarInt(m.cast()); b.writeDouble(m.circleX()); b.writeDouble(m.circleY()); b.writeDouble(m.circleZ()); b.writeVarInt(m.surge());
                    b.writeVarInt(m.weaponMain()); b.writeVarInt(m.weaponOff()); },
                b -> new Visual(b.readVarInt(), b.readVarInt(), b.readFloat(), b.readFloat(), b.readFloat(), b.readInt(), b.readVarInt(), b.readVarInt(), b.readBoolean(), b.readVarInt(),
                        b.readVarInt(), b.readDouble(), b.readDouble(), b.readDouble(), b.readVarInt(), b.readVarInt(), b.readVarInt()),
                (m, c) -> client(c, () -> ClientHandler.visual(m)), toClient);
        CHANNEL.registerMessage(4, Animate.class,
                (m, b) -> { b.writeVarInt(m.entity()); b.writeUtf(m.name()); },
                b -> new Animate(b.readVarInt(), b.readUtf()),
                (m, c) -> client(c, () -> ClientHandler.animate(m)), toClient);
        CHANNEL.registerMessage(5, Shake.class,
                (m, b) -> { b.writeFloat(m.strength()); b.writeVarInt(m.ticks()); },
                b -> new Shake(b.readFloat(), b.readVarInt()),
                (m, c) -> client(c, () -> ClientHandler.shake(m)), toClient);
        CHANNEL.registerMessage(6, Settings.class,
                (m, b) -> { b.writeBoolean(m.mobTechniques()); b.writeBoolean(m.groundDamage()); b.writeBoolean(m.realisticDeath()); b.writeBoolean(m.animeStyle());
                    b.writeBoolean(m.realisticUnlock()); b.writeBoolean(m.curseNames()); b.writeBoolean(m.tooltips()); },
                b -> new Settings(b.readBoolean(), b.readBoolean(), b.readBoolean(), b.readBoolean(), b.readBoolean(), b.readBoolean(),
                        b.readBoolean()), Net::onSettings);
    }

    private static void client(Supplier<NetworkEvent.Context> ctx, Runnable task) {
        ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> task.run()));
        ctx.get().setPacketHandled(true);
    }

    private static void onSettings(Settings m, Supplier<NetworkEvent.Context> ctx) {
        if (ctx.get().getDirection() == NetworkDirection.PLAY_TO_CLIENT) {
            client(ctx, () -> ClientHandler.openSettings(m));
            return;
        }
        ctx.get().enqueueWork(() -> {
            ServerPlayer p = ctx.get().getSender();
            if (p == null || !WorldSettings.canEdit(p)) return;
            WorldSettings s = WorldSettings.get(p.server);
            s.configured = true;
            s.mobTechniques = m.mobTechniques();
            s.groundDamage = m.groundDamage();
            s.realisticDeath = m.realisticDeath();
            s.animeStyle = m.animeStyle();
            s.realisticUnlock = m.realisticUnlock();
            s.curseNames = m.curseNames();
            s.tooltips = m.tooltips();
            s.setDirty();
            p.server.getPlayerList().getPlayers().forEach(Progression::update);
            p.sendSystemMessage(Component.translatable("message.cursedarts.settings_saved"));
        });
        ctx.get().setPacketHandled(true);
    }

    private static void onCharge(Charge m, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer p = ctx.get().getSender();
            if (p == null || m.part() < 0 || m.part() >= BodyPart.values().length) return;
            ServerEvents.setCharging(p, BodyPart.values()[m.part()], Math.max(-1, Math.min(1, m.mode())));
        });
        ctx.get().setPacketHandled(true);
    }

    private static void onAction(Action m, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer p = ctx.get().getSender();
            if (p == null || p.isSpectator() || !p.isAlive()) return;
            CEData data = CEData.of(p);
            Technique t = Techniques.get(data.technique());
            if (m.action() == GUARD_OFF) { Guard.set(p, false); return; }
            if (m.action() == GUARD_ON) { Guard.set(p, true); return; }
            if (m.action() == RCT_ON || m.action() == RCT_OFF) { Limbs.hold(p, m.action() == RCT_ON); return; }
            if (m.action() == WEAPON_ON) { data.setInt("wMode", m.sneaking() ? -1 : 1); return; }
            if (m.action() == WEAPON_OFF) { data.setInt("wMode", 0); return; }
            if (m.action() == SIMPLE_RELEASE) { SimpleDomain.release(p); return; }
            if (m.action() == TRAMPOLINE) { trampoline(p); return; }
            if (m.action() == TECH_RELEASE) {
                int hold = data.getInt("hold");
                if (hold == 0) return;
                data.setInt("hold", 0);
                if (t != null && !Guard.ceLocked(p)) t.release(p, hold);
                syncVisual(p);
                return;
            }
            // после пробитого блока энергией ненадолго не воспользоваться
            if (Guard.ceLocked(p)) return;
            switch (m.action()) {
                case LEAP -> { if (Limbs.legsLost(p) == 0) Movement.leap(p); }
                case TECHNIQUE -> {
                    if (t != null && data.getInt("hold") == 0 && !data.flag("guard")) t.use(p, data.getInt("ability") % t.abilities().size(), m.sneaking());
                }
                case CYCLE -> {
                    if (t == null || data.getInt("hold") != 0) return;
                    int next = Math.floorMod(data.getInt("ability") + (m.sneaking() ? -1 : 1), t.abilities().size());
                    data.setInt("ability", next);
                    p.displayClientMessage(Component.translatable("ability.cursedarts." + t.abilities().get(next)), true);
                }
                case DOMAIN -> Domains.toggle(p, m.sneaking());
                case SIMPLE -> SimpleDomain.press(p);
                case GRAB_THROW -> BlockThrow.grabOrThrow(p);
                default -> {}
            }
        });
        ctx.get().setPacketHandled(true);
    }

    /** Клиент подпрыгнул на дверях: ломаем их и прощаем падение. */
    private static void trampoline(ServerPlayer p) {
        for (DoorsEntity doors : p.level().getEntitiesOfClass(DoorsEntity.class, p.getBoundingBox().inflate(2.5),
                d -> d.state() == DoorsEntity.TRAMPOLINE)) {
            doors.bounce();
            CEData data = CEData.of(p);
            data.setLong("leapStart", p.level().getGameTime());
            data.setInt("leapPower", 40);
            p.fallDistance = 0;
            return;
        }
    }

    public static void toServer(Object msg) { CHANNEL.sendToServer(msg); }

    public static void openSettings(ServerPlayer p) {
        WorldSettings s = WorldSettings.get(p.server);
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), new Settings(s.mobTechniques, s.groundDamage, s.realisticDeath, s.animeStyle,
                s.realisticUnlock, s.curseNames, s.tooltips));
    }

    public static void sync(ServerPlayer p) {
        CEData d = CEData.of(p);
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), new Sync(d.ce(), d.maxCe(),
                d.charge(BodyPart.RIGHT_ARM), d.charge(BodyPart.LEFT_ARM), d.charge(BodyPart.LEGS), d.technique(),
                d.getInt("ability"), d.curse(), d.color(), Jackpot.left(p),
                Selection.ids(p)));
    }

    public static void syncVisual(LivingEntity e) {
        CEData d = CEData.of(e);
        var circle = SimpleDomain.anchor(e);
        CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> e), new Visual(e.getId(), d.heldBlockId(),
                d.charge(BodyPart.RIGHT_ARM), d.charge(BodyPart.LEFT_ARM), d.charge(BodyPart.LEGS),
                Limbs.rctActive(e) ? Limbs.RCT_COLOR : d.color(), d.flag("guard") ? (e.getMainHandItem().getItem() instanceof net.minecraft.world.item.SwordItem ? BLADE_GUARD : 1) : d.getInt("hold"),
                Limbs.mask(e), Limbs.rctActive(e),
                (SimpleDomain.active(e) ? 1 : 0) | (Touch.active(e).isEmpty() ? 0 : 2) | (SimpleDomain.casting(e) ? 4 : 0)
                        | (d.getInt("spray") > 0 ? 8 : 0),
                SimpleDomain.castTicks(e), circle.x, circle.y, circle.z, d.getInt("surge"),
                (int) Weapons.charge(e, net.minecraft.world.InteractionHand.MAIN_HAND),
                (int) Weapons.charge(e, net.minecraft.world.InteractionHand.OFF_HAND)));
    }

    public static void animate(LivingEntity e, String name) {
        CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> e), new Animate(e.getId(), name));
    }

    public static void shake(ServerPlayer p, float strength, int ticks) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), new Shake(strength, ticks));
    }
}

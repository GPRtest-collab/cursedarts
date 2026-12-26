package dev.cursedarts.net;

import dev.cursedarts.CursedArts;
import dev.cursedarts.client.ClientHandler;
import dev.cursedarts.core.*;
import dev.cursedarts.technique.BlockThrow;
import dev.cursedarts.technique.Technique;
import dev.cursedarts.technique.Techniques;
import net.minecraft.network.FriendlyByteBuf;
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
            CursedArts.id("main"), () -> "1", "1"::equals, "1"::equals);

    public record Charge(int part, int mode) {}
    public record Action(int action, boolean sneaking) {}
    public record Sync(float ce, float maxCe, float right, float left, float legs, String technique) {}
    public record Visual(int entity, int heldBlock) {}
    public record Animate(int entity, String name) {}
    public record Shake(float strength, int ticks) {}

    public static final int LEAP = 0, TECHNIQUE = 1, GRAB_THROW = 2;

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
                    b.writeFloat(m.left()); b.writeFloat(m.legs()); b.writeUtf(m.technique()); },
                b -> new Sync(b.readFloat(), b.readFloat(), b.readFloat(), b.readFloat(), b.readFloat(), b.readUtf()),
                (m, c) -> client(c, () -> ClientHandler.sync(m)), toClient);
        CHANNEL.registerMessage(3, Visual.class,
                (m, b) -> { b.writeVarInt(m.entity()); b.writeVarInt(m.heldBlock()); },
                b -> new Visual(b.readVarInt(), b.readVarInt()),
                (m, c) -> client(c, () -> ClientHandler.visual(m)), toClient);
        CHANNEL.registerMessage(4, Animate.class,
                (m, b) -> { b.writeVarInt(m.entity()); b.writeUtf(m.name()); },
                b -> new Animate(b.readVarInt(), b.readUtf()),
                (m, c) -> client(c, () -> ClientHandler.animate(m)), toClient);
        CHANNEL.registerMessage(5, Shake.class,
                (m, b) -> { b.writeFloat(m.strength()); b.writeVarInt(m.ticks()); },
                b -> new Shake(b.readFloat(), b.readVarInt()),
                (m, c) -> client(c, () -> ClientHandler.shake(m)), toClient);
    }

    private static void client(Supplier<NetworkEvent.Context> ctx, Runnable task) {
        ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> task.run()));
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
            switch (m.action()) {
                case LEAP -> Movement.leap(p);
                case TECHNIQUE -> {
                    Technique t = Techniques.get(CEData.of(p).technique());
                    if (t != null) t.use(p, m.sneaking());
                }
                case GRAB_THROW -> BlockThrow.grabOrThrow(p);
                default -> {}
            }
        });
        ctx.get().setPacketHandled(true);
    }

    public static void toServer(Object msg) { CHANNEL.sendToServer(msg); }

    public static void sync(ServerPlayer p) {
        CEData d = CEData.of(p);
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), new Sync(d.ce(), CEConfig.MAX_CE.get(),
                d.charge(BodyPart.RIGHT_ARM), d.charge(BodyPart.LEFT_ARM), d.charge(BodyPart.LEGS), d.technique()));
    }

    public static void syncVisual(LivingEntity e) {
        CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> e), new Visual(e.getId(), CEData.of(e).heldBlockId()));
    }

    public static void animate(LivingEntity e, String name) {
        CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> e), new Animate(e.getId(), name));
    }

    public static void shake(ServerPlayer p, float strength, int ticks) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), new Shake(strength, ticks));
    }
}

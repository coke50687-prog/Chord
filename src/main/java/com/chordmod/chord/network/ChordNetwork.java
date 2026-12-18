package com.chordmod.chord.network;

import com.chordmod.chord.ChordMod;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

public final class ChordNetwork {
    public static final String PROTOCOL_VERSION = "2.0.0";

    public static final SimpleChannel CHANNEL = NetworkRegistry.ChannelBuilder
            .named(new ResourceLocation(ChordMod.MOD_ID, "fx"))
            .networkProtocolVersion(() -> PROTOCOL_VERSION)
            .clientAcceptedVersions(PROTOCOL_VERSION::equals)
            .serverAcceptedVersions(PROTOCOL_VERSION::equals)
            .simpleChannel();

    private ChordNetwork() {
    }

    public static void register() {
        CHANNEL.messageBuilder(S2CChordFxPacket.class, 0)
                .encoder(S2CChordFxPacket::encode)
                .decoder(S2CChordFxPacket::decode)
                .consumerMainThread(S2CChordFxPacket::handle)
                .add();
        CHANNEL.messageBuilder(S2CChordHudStatePacket.class, 1)
                .encoder(S2CChordHudStatePacket::encode)
                .decoder(S2CChordHudStatePacket::decode)
                .consumerMainThread(S2CChordHudStatePacket::handle)
                .add();
    }

    public static void sendFxNearby(ServerLevel level, Vec3 pos, S2CChordFxPacket packet) {
        if (level == null || pos == null || packet == null) {
            return;
        }
        CHANNEL.send(PacketDistributor.NEAR.with(() ->
                        new PacketDistributor.TargetPoint(pos.x, pos.y, pos.z, 64.0D, level.dimension())),
                packet);
    }

    public static void sendToPlayer(ServerPlayer player, Object packet) {
        if (player == null || packet == null) {
            return;
        }
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), packet);
    }
}

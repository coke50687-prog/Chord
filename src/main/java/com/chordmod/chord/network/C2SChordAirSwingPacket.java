package com.chordmod.chord.network;

import com.chordmod.chord.core.ChordPipelineEngine;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Client-to-server request for an empty-hand / air melee swing.
 *
 * <p>The packet intentionally carries no authoritative direction or weapon state:
 * the server re-reads {@code player.getLookAngle()} and {@code player.getMainHandItem()}
 * in {@link ChordPipelineEngine#onAirSwingRequest(ServerPlayer)}.</p>
 */
public final class C2SChordAirSwingPacket {
    public C2SChordAirSwingPacket() {
    }

    public C2SChordAirSwingPacket(FriendlyByteBuf buf) {
        // No payload; retained for the SimpleChannel decoder contract.
    }

    public void encode(FriendlyByteBuf buf) {
        // No payload.
    }

    public static C2SChordAirSwingPacket decode(FriendlyByteBuf buf) {
        return new C2SChordAirSwingPacket(buf);
    }

    public static void handle(C2SChordAirSwingPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        if (ctx.getDirection().getReceptionSide().isServer()) {
            ServerPlayer sender = ctx.getSender();
            if (sender != null) {
                ctx.enqueueWork(() -> ChordPipelineEngine.onAirSwingRequest(sender));
            }
        }
        ctx.setPacketHandled(true);
    }
}

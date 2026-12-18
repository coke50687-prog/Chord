package com.chordmod.chord.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Server-to-client HUD state packet for the global Overdrive ("满弦") gauge.
 */
public final class S2CChordHudStatePacket {
    public final boolean unlocked;
    public final float chargeRatio;
    public final boolean overdriveActive;
    public final int activeTicksRemaining;
    public final int maxActiveTicks;

    public S2CChordHudStatePacket(boolean unlocked, float chargeRatio, boolean overdriveActive,
                                  int activeTicksRemaining, int maxActiveTicks) {
        this.unlocked = unlocked;
        this.chargeRatio = chargeRatio;
        this.overdriveActive = overdriveActive;
        this.activeTicksRemaining = activeTicksRemaining;
        this.maxActiveTicks = maxActiveTicks;
    }

    public S2CChordHudStatePacket(FriendlyByteBuf buf) {
        this(
                buf.readBoolean(),
                buf.readFloat(),
                buf.readBoolean(),
                buf.readInt(),
                buf.readInt()
        );
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeBoolean(unlocked);
        buf.writeFloat(chargeRatio);
        buf.writeBoolean(overdriveActive);
        buf.writeInt(activeTicksRemaining);
        buf.writeInt(maxActiveTicks);
    }

    public static S2CChordHudStatePacket decode(FriendlyByteBuf buf) {
        return new S2CChordHudStatePacket(buf);
    }

    public static void handle(S2CChordHudStatePacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        if (ctx.getDirection().getReceptionSide().isClient()) {
            ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> ChordClientBridge.dispatchHud(msg)));
        }
        ctx.setPacketHandled(true);
    }
}

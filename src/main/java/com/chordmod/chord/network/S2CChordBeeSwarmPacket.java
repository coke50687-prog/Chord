package com.chordmod.chord.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Supplier;

/**
 * v0.7.0 server-to-client lightweight bee swarm snapshot (protocol 2.2.0, message id 3).
 * A single packet carries at most {@link #MAX_BEES} entries to prevent packet bloat.
 */
public final class S2CChordBeeSwarmPacket {
    public static final int MAX_BEES = 64;

    public static final class BeeSnapshot {
        public final int id;
        public final float x;
        public final float y;
        public final float z;
        public final float yaw;
        public final float pitch;
        public final boolean angry;

        public BeeSnapshot(int id, float x, float y, float z, float yaw, float pitch, boolean angry) {
            this.id = id;
            this.x = x;
            this.y = y;
            this.z = z;
            this.yaw = yaw;
            this.pitch = pitch;
            this.angry = angry;
        }

        public int id() {
            return id;
        }

        public float x() {
            return x;
        }

        public float y() {
            return y;
        }

        public float z() {
            return z;
        }

        public float yaw() {
            return yaw;
        }

        public float pitch() {
            return pitch;
        }

        public boolean angry() {
            return angry;
        }
    }

    public final List<BeeSnapshot> bees;

    public S2CChordBeeSwarmPacket(List<BeeSnapshot> bees) {
        if (bees == null || bees.isEmpty()) {
            this.bees = List.of();
        } else {
            List<BeeSnapshot> copy = new ArrayList<>(Math.min(bees.size(), MAX_BEES));
            for (BeeSnapshot bee : bees) {
                if (bee == null) {
                    continue;
                }
                copy.add(bee);
                if (copy.size() >= MAX_BEES) {
                    break;
                }
            }
            this.bees = Collections.unmodifiableList(copy);
        }
    }

    public static S2CChordBeeSwarmPacket empty() {
        return new S2CChordBeeSwarmPacket(List.of());
    }

    public List<BeeSnapshot> bees() {
        return bees;
    }

    public boolean isEmpty() {
        return bees.isEmpty();
    }

    public void encode(FriendlyByteBuf buf) {
        int count = Math.min(bees.size(), MAX_BEES);
        buf.writeInt(count);
        for (int i = 0; i < count; i++) {
            BeeSnapshot bee = bees.get(i);
            buf.writeInt(bee.id);
            buf.writeFloat(bee.x);
            buf.writeFloat(bee.y);
            buf.writeFloat(bee.z);
            buf.writeFloat(bee.yaw);
            buf.writeFloat(bee.pitch);
            buf.writeBoolean(bee.angry);
        }
    }

    public static S2CChordBeeSwarmPacket decode(FriendlyByteBuf buf) {
        int count = Math.max(0, Math.min(MAX_BEES, buf.readInt()));
        List<BeeSnapshot> list = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            int id = buf.readInt();
            float x = buf.readFloat();
            float y = buf.readFloat();
            float z = buf.readFloat();
            float yaw = buf.readFloat();
            float pitch = buf.readFloat();
            boolean angry = buf.readBoolean();
            list.add(new BeeSnapshot(id, x, y, z, yaw, pitch, angry));
        }
        return new S2CChordBeeSwarmPacket(list);
    }

    public static void handle(S2CChordBeeSwarmPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        if (ctx.getDirection().getReceptionSide().isClient()) {
            ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> ChordClientBridge.dispatchBeeSwarm(msg)));
        }
        ctx.setPacketHandled(true);
    }
}

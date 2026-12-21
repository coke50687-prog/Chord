package com.chordmod.chord.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * v0.10.0 server-to-client persistent companion snapshot (protocol 2.6.0, message id 4).
 *
 * <p>A single bounded snapshot carries the owner identity, server tick and state version plus
 * four groups of persistent objects: yoyos/counterweights, lunar chakram idle array and
 * in-flight blades, the star-chain flail head, and the prism ribbon head/history/mark.
 * One-shot events such as element bursts and sheath chimes remain on {@link S2CChordFxPacket}.</p>
 */
public final class S2CChordCompanionSnapshotPacket {
    public static final int CURRENT_STATE_VERSION = 1;
    public static final int MAX_YOYOS = 2;
    public static final int MAX_COUNTERWEIGHTS = 2;
    public static final int MAX_CHAKRAM_BLADES = 8;
    public static final int MAX_RIBBON_SAMPLES = 24;
    public static final int NO_TARGET = -1;

    public static final class YoyoSnapshot {
        public final int id;
        public final int styleOrdinal;
        public final float x;
        public final float y;
        public final float z;
        public final float yaw;
        public final int ageTicks;

        public YoyoSnapshot(int id, int styleOrdinal, float x, float y, float z,
                            float yaw, int ageTicks) {
            this.id = id;
            this.styleOrdinal = styleOrdinal;
            this.x = x;
            this.y = y;
            this.z = z;
            this.yaw = yaw;
            this.ageTicks = ageTicks;
        }

        public int id() { return id; }
        public int styleOrdinal() { return styleOrdinal; }
        public float x() { return x; }
        public float y() { return y; }
        public float z() { return z; }
        public float yaw() { return yaw; }
        public int ageTicks() { return ageTicks; }
    }

    public static final class CounterweightSnapshot {
        public final int id;
        public final int slotIndex;
        public final float phase;
        public final float x;
        public final float y;
        public final float z;

        public CounterweightSnapshot(int id, int slotIndex, float phase,
                                     float x, float y, float z) {
            this.id = id;
            this.slotIndex = slotIndex;
            this.phase = phase;
            this.x = x;
            this.y = y;
            this.z = z;
        }

        public int id() { return id; }
        public int slotIndex() { return slotIndex; }
        public float phase() { return phase; }
        public float x() { return x; }
        public float y() { return y; }
        public float z() { return z; }
    }

    public static final class ChakramBladeSnapshot {
        public final int id;
        public final int instanceVersion;
        public final float x;
        public final float y;
        public final float z;
        public final float vx;
        public final float vy;
        public final float vz;
        public final byte phase;
        public final boolean returning;
        public final int ageTicks;
        public final int targetId;

        public ChakramBladeSnapshot(int id, int instanceVersion,
                                    float x, float y, float z,
                                    float vx, float vy, float vz,
                                    byte phase, boolean returning, int ageTicks, int targetId) {
            this.id = id;
            this.instanceVersion = instanceVersion;
            this.x = x;
            this.y = y;
            this.z = z;
            this.vx = vx;
            this.vy = vy;
            this.vz = vz;
            this.phase = phase;
            this.returning = returning;
            this.ageTicks = ageTicks;
            this.targetId = targetId;
        }

        public int id() { return id; }
        public int instanceVersion() { return instanceVersion; }
        public float x() { return x; }
        public float y() { return y; }
        public float z() { return z; }
        public float vx() { return vx; }
        public float vy() { return vy; }
        public float vz() { return vz; }
        public byte phase() { return phase; }
        public boolean returning() { return returning; }
        public int ageTicks() { return ageTicks; }
        public int targetId() { return targetId; }
    }

    public static final class ChakramState {
        public final int idleLayers;
        public final float idlePhase;
        public final int decayRemainingTicks;
        public final List<ChakramBladeSnapshot> blades;

        public ChakramState(int idleLayers, float idlePhase, int decayRemainingTicks,
                            @Nullable List<ChakramBladeSnapshot> blades) {
            this.idleLayers = Math.max(0, Math.min(MAX_CHAKRAM_BLADES, idleLayers));
            this.idlePhase = idlePhase;
            this.decayRemainingTicks = Math.max(0, decayRemainingTicks);
            this.blades = bounded(blades, MAX_CHAKRAM_BLADES);
        }

        public static ChakramState empty() {
            return new ChakramState(0, 0.0F, 0, List.of());
        }

        public int idleLayers() { return idleLayers; }
        public float idlePhase() { return idlePhase; }
        public int decayRemainingTicks() { return decayRemainingTicks; }
        public List<ChakramBladeSnapshot> blades() { return blades; }
    }

    public static final class FlailState {
        public final boolean active;
        public final float x;
        public final float y;
        public final float z;
        public final float vx;
        public final float vy;
        public final float vz;
        public final byte state;
        public final float ropeLength;
        public final boolean tautPulse;
        public final int ageTicks;
        public final int targetId;

        public FlailState(boolean active,
                          float x, float y, float z,
                          float vx, float vy, float vz,
                          byte state, float ropeLength, boolean tautPulse,
                          int ageTicks, int targetId) {
            this.active = active;
            this.x = x;
            this.y = y;
            this.z = z;
            this.vx = vx;
            this.vy = vy;
            this.vz = vz;
            this.state = state;
            this.ropeLength = ropeLength;
            this.tautPulse = tautPulse;
            this.ageTicks = ageTicks;
            this.targetId = targetId;
        }

        public static FlailState empty() {
            return new FlailState(false, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F,
                    (byte) 0, 0.0F, false, 0, NO_TARGET);
        }

        public boolean active() { return active; }
        public float x() { return x; }
        public float y() { return y; }
        public float z() { return z; }
        public float vx() { return vx; }
        public float vy() { return vy; }
        public float vz() { return vz; }
        public byte state() { return state; }
        public float ropeLength() { return ropeLength; }
        public boolean tautPulse() { return tautPulse; }
        public int ageTicks() { return ageTicks; }
        public int targetId() { return targetId; }
    }

    public static final class RibbonSample {
        public final float x;
        public final float y;
        public final float z;
        public final int ageTicks;

        public RibbonSample(float x, float y, float z, int ageTicks) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.ageTicks = ageTicks;
        }

        public float x() { return x; }
        public float y() { return y; }
        public float z() { return z; }
        public int ageTicks() { return ageTicks; }
    }

    public static final class RibbonState {
        public final boolean active;
        public final float x;
        public final float y;
        public final float z;
        public final float vx;
        public final float vy;
        public final float vz;
        public final byte phase;
        public final List<RibbonSample> samples;
        public final boolean markActive;
        public final int markTargetId;
        public final int markHue;
        public final int markExpireTick;

        public RibbonState(boolean active,
                           float x, float y, float z,
                           float vx, float vy, float vz,
                           byte phase, @Nullable List<RibbonSample> samples,
                           boolean markActive, int markTargetId, int markHue, int markExpireTick) {
            this.active = active;
            this.x = x;
            this.y = y;
            this.z = z;
            this.vx = vx;
            this.vy = vy;
            this.vz = vz;
            this.phase = phase;
            this.samples = bounded(samples, MAX_RIBBON_SAMPLES);
            this.markActive = markActive;
            this.markTargetId = markActive ? markTargetId : NO_TARGET;
            this.markHue = markHue;
            this.markExpireTick = Math.max(0, markExpireTick);
        }

        public static RibbonState empty() {
            return new RibbonState(false, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F,
                    (byte) 0, List.of(), false, NO_TARGET, 0, 0);
        }

        public boolean active() { return active; }
        public float x() { return x; }
        public float y() { return y; }
        public float z() { return z; }
        public float vx() { return vx; }
        public float vy() { return vy; }
        public float vz() { return vz; }
        public byte phase() { return phase; }
        public List<RibbonSample> samples() { return samples; }
        public boolean markActive() { return markActive; }
        public int markTargetId() { return markTargetId; }
        public int markHue() { return markHue; }
        public int markExpireTick() { return markExpireTick; }
    }

    public final UUID ownerId;
    public final int ownerEntityId;
    public final long serverTick;
    public final int stateVersion;
    public final List<YoyoSnapshot> yoyos;
    public final List<CounterweightSnapshot> counterweights;
    public final ChakramState chakram;
    public final FlailState flail;
    public final RibbonState ribbon;

    public S2CChordCompanionSnapshotPacket(UUID ownerId, int ownerEntityId,
                                           long serverTick, int stateVersion,
                                           @Nullable List<YoyoSnapshot> yoyos,
                                           @Nullable List<CounterweightSnapshot> counterweights,
                                           @Nullable ChakramState chakram,
                                           @Nullable FlailState flail,
                                           @Nullable RibbonState ribbon) {
        this.ownerId = ownerId == null ? new UUID(0L, 0L) : ownerId;
        this.ownerEntityId = ownerEntityId;
        this.serverTick = Math.max(0L, serverTick);
        this.stateVersion = Math.max(0, stateVersion);
        this.yoyos = bounded(yoyos, MAX_YOYOS);
        this.counterweights = bounded(counterweights, MAX_COUNTERWEIGHTS);
        this.chakram = chakram == null ? ChakramState.empty() : chakram;
        this.flail = flail == null ? FlailState.empty() : flail;
        this.ribbon = ribbon == null ? RibbonState.empty() : ribbon;
    }

    public static S2CChordCompanionSnapshotPacket empty(UUID ownerId, int ownerEntityId,
                                                        long serverTick, int stateVersion) {
        return new S2CChordCompanionSnapshotPacket(ownerId, ownerEntityId, serverTick,
                stateVersion, List.of(), List.of(), ChakramState.empty(), FlailState.empty(),
                RibbonState.empty());
    }

    public static S2CChordCompanionSnapshotPacket destroyed(UUID ownerId, int ownerEntityId,
                                                            long serverTick, int stateVersion) {
        return empty(ownerId, ownerEntityId, serverTick, stateVersion);
    }

    /** True when every persistent object group is empty; used for destruction broadcasts. */
    public boolean isEmpty() {
        return yoyos.isEmpty()
                && counterweights.isEmpty()
                && chakram.idleLayers == 0
                && chakram.blades.isEmpty()
                && !flail.active
                && !ribbon.active
                && !ribbon.markActive
                && ribbon.samples.isEmpty();
    }

    /**
     * Monotonic per-owner cache guard: an older server tick or a smaller same-tick state
     * version is rejected so late packets can never resurrect a destroyed companion.
     */
    public static boolean shouldAcceptForCache(@Nullable S2CChordCompanionSnapshotPacket current,
                                               @Nullable S2CChordCompanionSnapshotPacket incoming) {
        if (incoming == null) {
            return false;
        }
        if (current == null) {
            return true;
        }
        if (!current.ownerId.equals(incoming.ownerId)) {
            return true;
        }
        if (incoming.serverTick != current.serverTick) {
            return incoming.serverTick > current.serverTick;
        }
        return incoming.stateVersion >= current.stateVersion;
    }

    private static <T> List<T> bounded(@Nullable List<T> source, int max) {
        if (source == null || source.isEmpty() || max <= 0) {
            return List.of();
        }
        List<T> copy = new ArrayList<>(Math.min(source.size(), max));
        for (T value : source) {
            if (value == null) {
                continue;
            }
            copy.add(value);
            if (copy.size() >= max) {
                break;
            }
        }
        return Collections.unmodifiableList(copy);
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeUUID(ownerId);
        buf.writeInt(ownerEntityId);
        buf.writeLong(serverTick);
        buf.writeInt(stateVersion);

        buf.writeInt(yoyos.size());
        for (YoyoSnapshot yoyo : yoyos) {
            buf.writeInt(yoyo.id);
            buf.writeInt(yoyo.styleOrdinal);
            buf.writeFloat(yoyo.x);
            buf.writeFloat(yoyo.y);
            buf.writeFloat(yoyo.z);
            buf.writeFloat(yoyo.yaw);
            buf.writeInt(yoyo.ageTicks);
        }

        buf.writeInt(counterweights.size());
        for (CounterweightSnapshot weight : counterweights) {
            buf.writeInt(weight.id);
            buf.writeInt(weight.slotIndex);
            buf.writeFloat(weight.phase);
            buf.writeFloat(weight.x);
            buf.writeFloat(weight.y);
            buf.writeFloat(weight.z);
        }

        buf.writeInt(chakram.idleLayers);
        buf.writeFloat(chakram.idlePhase);
        buf.writeInt(chakram.decayRemainingTicks);
        buf.writeInt(chakram.blades.size());
        for (ChakramBladeSnapshot blade : chakram.blades) {
            buf.writeInt(blade.id);
            buf.writeInt(blade.instanceVersion);
            buf.writeFloat(blade.x);
            buf.writeFloat(blade.y);
            buf.writeFloat(blade.z);
            buf.writeFloat(blade.vx);
            buf.writeFloat(blade.vy);
            buf.writeFloat(blade.vz);
            buf.writeByte(blade.phase);
            buf.writeBoolean(blade.returning);
            buf.writeInt(blade.ageTicks);
            buf.writeInt(blade.targetId);
        }

        buf.writeBoolean(flail.active);
        buf.writeFloat(flail.x);
        buf.writeFloat(flail.y);
        buf.writeFloat(flail.z);
        buf.writeFloat(flail.vx);
        buf.writeFloat(flail.vy);
        buf.writeFloat(flail.vz);
        buf.writeByte(flail.state);
        buf.writeFloat(flail.ropeLength);
        buf.writeBoolean(flail.tautPulse);
        buf.writeInt(flail.ageTicks);
        buf.writeInt(flail.targetId);

        buf.writeBoolean(ribbon.active);
        buf.writeFloat(ribbon.x);
        buf.writeFloat(ribbon.y);
        buf.writeFloat(ribbon.z);
        buf.writeFloat(ribbon.vx);
        buf.writeFloat(ribbon.vy);
        buf.writeFloat(ribbon.vz);
        buf.writeByte(ribbon.phase);
        buf.writeInt(ribbon.samples.size());
        for (RibbonSample sample : ribbon.samples) {
            buf.writeFloat(sample.x);
            buf.writeFloat(sample.y);
            buf.writeFloat(sample.z);
            buf.writeInt(sample.ageTicks);
        }
        buf.writeBoolean(ribbon.markActive);
        buf.writeInt(ribbon.markTargetId);
        buf.writeInt(ribbon.markHue);
        buf.writeInt(ribbon.markExpireTick);
    }

    public static S2CChordCompanionSnapshotPacket decode(FriendlyByteBuf buf) {
        UUID ownerId = buf.readUUID();
        int ownerEntityId = buf.readInt();
        long serverTick = buf.readLong();
        int stateVersion = buf.readInt();

        int yoyoCount = Math.max(0, Math.min(MAX_YOYOS, buf.readInt()));
        List<YoyoSnapshot> yoyos = new ArrayList<>(yoyoCount);
        for (int i = 0; i < yoyoCount; i++) {
            yoyos.add(new YoyoSnapshot(buf.readInt(), buf.readInt(),
                    buf.readFloat(), buf.readFloat(), buf.readFloat(),
                    buf.readFloat(), buf.readInt()));
        }

        int weightCount = Math.max(0, Math.min(MAX_COUNTERWEIGHTS, buf.readInt()));
        List<CounterweightSnapshot> weights = new ArrayList<>(weightCount);
        for (int i = 0; i < weightCount; i++) {
            weights.add(new CounterweightSnapshot(buf.readInt(), buf.readInt(),
                    buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat()));
        }

        int idleLayers = buf.readInt();
        float idlePhase = buf.readFloat();
        int decayRemaining = buf.readInt();
        int bladeCount = Math.max(0, Math.min(MAX_CHAKRAM_BLADES, buf.readInt()));
        List<ChakramBladeSnapshot> blades = new ArrayList<>(bladeCount);
        for (int i = 0; i < bladeCount; i++) {
            blades.add(new ChakramBladeSnapshot(buf.readInt(), buf.readInt(),
                    buf.readFloat(), buf.readFloat(), buf.readFloat(),
                    buf.readFloat(), buf.readFloat(), buf.readFloat(),
                    buf.readByte(), buf.readBoolean(), buf.readInt(), buf.readInt()));
        }
        ChakramState chakram = new ChakramState(idleLayers, idlePhase, decayRemaining, blades);

        boolean flailActive = buf.readBoolean();
        FlailState flail = new FlailState(flailActive,
                buf.readFloat(), buf.readFloat(), buf.readFloat(),
                buf.readFloat(), buf.readFloat(), buf.readFloat(),
                buf.readByte(), buf.readFloat(), buf.readBoolean(),
                buf.readInt(), buf.readInt());

        boolean ribbonActive = buf.readBoolean();
        float rx = buf.readFloat();
        float ry = buf.readFloat();
        float rz = buf.readFloat();
        float rvx = buf.readFloat();
        float rvy = buf.readFloat();
        float rvz = buf.readFloat();
        byte rPhase = buf.readByte();
        int sampleCount = Math.max(0, Math.min(MAX_RIBBON_SAMPLES, buf.readInt()));
        List<RibbonSample> samples = new ArrayList<>(sampleCount);
        for (int i = 0; i < sampleCount; i++) {
            samples.add(new RibbonSample(buf.readFloat(), buf.readFloat(), buf.readFloat(),
                    buf.readInt()));
        }
        boolean markActive = buf.readBoolean();
        int markTargetId = buf.readInt();
        int markHue = buf.readInt();
        int markExpireTick = buf.readInt();
        RibbonState ribbon = new RibbonState(ribbonActive, rx, ry, rz, rvx, rvy, rvz,
                rPhase, samples, markActive, markTargetId, markHue, markExpireTick);

        return new S2CChordCompanionSnapshotPacket(ownerId, ownerEntityId, serverTick,
                stateVersion, yoyos, weights, chakram, flail, ribbon);
    }

    public static void handle(S2CChordCompanionSnapshotPacket msg,
                              Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        if (ctx.getDirection().getReceptionSide().isClient()) {
            ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> ChordClientBridge.dispatchCompanionSnapshot(msg)));
        }
        ctx.setPacketHandled(true);
    }
}

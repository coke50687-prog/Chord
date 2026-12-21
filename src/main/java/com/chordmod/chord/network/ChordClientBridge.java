package com.chordmod.chord.network;

import javax.annotation.Nullable;
import java.util.Collections;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * Server-safe static bridge between network packets and the optional client renderer.
 * The client module installs a handler via {@link #setFxHandler(Consumer)}.
 */
public final class ChordClientBridge {
    private static volatile Consumer<S2CChordFxPacket> fxHandler;
    private static volatile Consumer<S2CChordHudStatePacket> hudHandler;
    private static volatile Consumer<S2CChordBeeSwarmPacket> beeSwarmHandler;
    private static volatile Consumer<S2CChordCompanionSnapshotPacket> companionHandler;
    private static final Map<UUID, S2CChordCompanionSnapshotPacket> COMPANION_CACHE =
            new ConcurrentHashMap<>();

    // Keep a bounded high-water mark after removing visible state.
    private static final Map<UUID, S2CChordCompanionSnapshotPacket> destroyed = new java.util.LinkedHashMap<>();

    private ChordClientBridge() {
    }

    public static void setFxHandler(Consumer<S2CChordFxPacket> handler) {
        fxHandler = handler;
    }

    public static void dispatchFx(S2CChordFxPacket packet) {
        if (packet == null) {
            return;
        }
        Consumer<S2CChordFxPacket> handler = fxHandler;
        if (handler != null) {
            handler.accept(packet);
        }
    }

    public static void setHudHandler(Consumer<S2CChordHudStatePacket> handler) {
        hudHandler = handler;
    }

    public static void dispatchHud(S2CChordHudStatePacket packet) {
        if (packet == null) {
            return;
        }
        Consumer<S2CChordHudStatePacket> handler = hudHandler;
        if (handler != null) {
            handler.accept(packet);
        }
    }

    public static void setBeeSwarmHandler(Consumer<S2CChordBeeSwarmPacket> handler) {
        beeSwarmHandler = handler;
    }

    public static void dispatchBeeSwarm(S2CChordBeeSwarmPacket packet) {
        if (packet == null) {
            return;
        }
        Consumer<S2CChordBeeSwarmPacket> handler = beeSwarmHandler;
        if (handler != null) {
            handler.accept(packet);
        }
    }

    public static void setCompanionSnapshotHandler(
            Consumer<S2CChordCompanionSnapshotPacket> handler) {
        companionHandler = handler;
    }

    /**
     * Stores the latest accepted companion snapshot for client-side interpolation and
     * forwards it to the optional renderer handler. Older ticks/versions are rejected and
     * empty snapshots remove the owner from the cache.
     */
    public static void dispatchCompanionSnapshot(S2CChordCompanionSnapshotPacket packet) {
        if (packet == null) {
            return;
        }
        S2CChordCompanionSnapshotPacket current = COMPANION_CACHE.getOrDefault(packet.ownerId, destroyed.get(packet.ownerId));
        if (!S2CChordCompanionSnapshotPacket.shouldAcceptForCache(current, packet)) {
            return;
        }
        if (packet.isEmpty()) {
            COMPANION_CACHE.remove(packet.ownerId);
            destroyed.put(packet.ownerId, packet);
            if (destroyed.size() > 512) destroyed.remove(destroyed.keySet().iterator().next());
        } else {
            destroyed.remove(packet.ownerId);
            COMPANION_CACHE.put(packet.ownerId, packet);
        }
        Consumer<S2CChordCompanionSnapshotPacket> handler = companionHandler;
        if (handler != null) {
            handler.accept(packet);
        }
    }

    @Nullable
    public static S2CChordCompanionSnapshotPacket getCompanionSnapshot(UUID ownerId) {
        return ownerId == null ? null : COMPANION_CACHE.get(ownerId);
    }

    public static Map<UUID, S2CChordCompanionSnapshotPacket> getCompanionSnapshots() {
        return Collections.unmodifiableMap(COMPANION_CACHE);
    }

    public static void forgetCompanion(UUID owner) {
        COMPANION_CACHE.remove(owner);
    }

    public static void clearCompanionSnapshots() {
        destroyed.clear();
        COMPANION_CACHE.clear();
    }
}

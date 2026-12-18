package com.chordmod.chord.network;

import java.util.function.Consumer;

/**
 * Server-safe static bridge between network packets and the optional client renderer.
 * The client module installs a handler via {@link #setFxHandler(Consumer)}.
 */
public final class ChordClientBridge {
    private static volatile Consumer<S2CChordFxPacket> fxHandler;
    private static volatile Consumer<S2CChordHudStatePacket> hudHandler;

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
}

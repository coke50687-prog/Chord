package com.chordmod.chord.client;

import com.chordmod.chord.ChordMod;
import com.chordmod.chord.network.ChordClientBridge;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.IEventBus;

public final class ChordClientSetup {
    private ChordClientSetup() {}

    public static void init(IEventBus modBus) {
        ChordClientBridge.setFxHandler(ChordFxRenderer::onFxPacket);
        ChordClientBridge.setHudHandler(ChordOverdriveHud::onHudState);
        MinecraftForge.EVENT_BUS.register(ChordOverdriveHud.class);
        MinecraftForge.EVENT_BUS.register(ChordFxRenderer.class);
        MinecraftForge.EVENT_BUS.register(ChordTooltipHandler.class);
        ChordMod.LOGGER.info("[Chord] Client FX renderer & tooltip initialized.");
    }
}

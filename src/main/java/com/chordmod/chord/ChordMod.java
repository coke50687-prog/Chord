package com.chordmod.chord;

import com.chordmod.chord.config.ChordConfig;
import com.chordmod.chord.core.ChordAvatarManager;
import com.chordmod.chord.core.ChordBellManager;
import com.chordmod.chord.core.ChordBeeSwarmManager;
import com.chordmod.chord.core.ChordCompanionManager;
import com.chordmod.chord.core.ChordControlManager;
import com.chordmod.chord.core.ChordEcosystemManager;
import com.chordmod.chord.core.ChordFlailManager;
import com.chordmod.chord.core.ChordLootHandler;
import com.chordmod.chord.core.ChordPipelineEngine;
import com.chordmod.chord.core.ChordOverdriveManager;
import com.chordmod.chord.core.ChordRevenantManager;
import com.chordmod.chord.core.ChordSandstormManager;
import com.chordmod.chord.core.ChordSunderManager;
import com.chordmod.chord.core.ChordTieredBladeManager;
import com.chordmod.chord.core.ChordV090BladeManager;
import com.chordmod.chord.network.ChordNetwork;
import com.chordmod.chord.registry.ChordCommands;
import com.chordmod.chord.registry.ChordEntities;
import com.chordmod.chord.registry.ChordItems;
import com.mojang.logging.LogUtils;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;
import org.slf4j.Logger;

@Mod(ChordMod.MOD_ID)
public class ChordMod {
    public static final String MOD_ID = "chord";
    public static final Logger LOGGER = LogUtils.getLogger();

    public ChordMod() {
        ChordConfig.register();
        IEventBus modBus = FMLJavaModLoadingContext.get().getModEventBus();
        ChordItems.register(modBus);
        ChordEntities.register(modBus);
        ChordNetwork.register();
        MinecraftForge.EVENT_BUS.register(ChordOverdriveManager.class);
        MinecraftForge.EVENT_BUS.register(ChordPipelineEngine.class);
        MinecraftForge.EVENT_BUS.register(ChordAvatarManager.class);
        MinecraftForge.EVENT_BUS.register(ChordBellManager.class);
        MinecraftForge.EVENT_BUS.register(ChordLootHandler.class);
        MinecraftForge.EVENT_BUS.register(ChordCommands.class);
        MinecraftForge.EVENT_BUS.register(ChordRevenantManager.class);
        MinecraftForge.EVENT_BUS.register(ChordEcosystemManager.class);
        MinecraftForge.EVENT_BUS.register(ChordBeeSwarmManager.class);
        MinecraftForge.EVENT_BUS.register(ChordSunderManager.class);
        MinecraftForge.EVENT_BUS.register(ChordControlManager.class);
        MinecraftForge.EVENT_BUS.register(ChordSandstormManager.class);
        MinecraftForge.EVENT_BUS.register(ChordTieredBladeManager.class);
        MinecraftForge.EVENT_BUS.register(ChordV090BladeManager.class);
        MinecraftForge.EVENT_BUS.register(ChordCompanionManager.class);
        MinecraftForge.EVENT_BUS.register(ChordFlailManager.class);
        initClientSafely(modBus);
    }

    /**
     * Optional client setup hook. The client class may not exist yet (or may be excluded
     * on a dedicated server), so it is loaded reflectively and failures are ignored.
     */
    private static void initClientSafely(IEventBus modBus) {
        if (FMLEnvironment.dist != Dist.CLIENT) {
            return;
        }
        try {
            Class<?> setupClass = Class.forName("com.chordmod.chord.client.ChordClientSetup");
            setupClass.getMethod("init", IEventBus.class).invoke(null, modBus);
        } catch (ClassNotFoundException ignored) {
            // Client module not present yet; continue without client rendering.
        } catch (Throwable t) {
            LOGGER.error("[Chord] Failed to initialize client setup", t);
        }
    }
}

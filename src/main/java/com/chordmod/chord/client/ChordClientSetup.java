package com.chordmod.chord.client;

import com.chordmod.chord.ChordMod;
import com.chordmod.chord.network.ChordClientBridge;
import com.chordmod.chord.core.ChordCuriosHelper;
import com.chordmod.chord.core.ChordRelicType;
import com.chordmod.chord.core.ChordV090BladeManager;
import com.chordmod.chord.network.C2SChordAirSwingPacket;
import com.chordmod.chord.network.ChordNetwork;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.phys.HitResult;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.IEventBus;

public final class ChordClientSetup {
    private ChordClientSetup() {}

    private static int readyTick = -1, sentTick = -1;

    // Forge posts LeftClickEmpty immediately AFTER vanilla resets attack strength.
    private static void beforeAttack(InputEvent.InteractionKeyMappingTriggered event) {
        if (!event.isAttack()) return;
        var mc = Minecraft.getInstance();
        var player = mc.player;
        if (player == null) {
            readyTick = -1;
            return;
        }
        var chain = ChordCuriosHelper.getOrderedChordChain(player);
        ChordRelicType first = chain.isEmpty() ? null : chain.get(0);
        // v0.9.0 P0: Terra Blade empty swings bypass the 0.85/0.80 charge gate; the server
        // still enforces its independent 8t dedup + combo state.
        float minCharge = first == ChordRelicType.TERRA_BLADE
                ? 0.0F : ChordV090BladeManager.airSwingChargeThreshold(first);
        readyTick = !player.isSpectator() && mc.hitResult != null
                && mc.hitResult.getType() == HitResult.Type.MISS
                && player.getAttackStrengthScale(0.5F) >= minCharge ? player.tickCount : -1;
    }

    private static void emptyAttack(PlayerInteractEvent.LeftClickEmpty event) {
        var mc = Minecraft.getInstance();
        var player = mc.player;
        if (player == null || player != event.getEntity() || player.isSpectator()
                || mc.hitResult == null || mc.hitResult.getType() != HitResult.Type.MISS
                || readyTick != player.tickCount || sentTick == player.tickCount) return;
        readyTick = -1;
        var chain = ChordCuriosHelper.getOrderedChordChain(player);
        if (chain.isEmpty() || !chain.get(0).isAirSwingStarter()) return;
        var stack = player.getMainHandItem();
        var item = stack.getItem();
        if (!(item instanceof SwordItem || item instanceof AxeItem || item instanceof TridentItem)
                && !chain.contains(ChordRelicType.SEVERED_COURT)
                && stack.getAttributeModifiers(EquipmentSlot.MAINHAND).get(Attributes.ATTACK_DAMAGE)
                    .stream().noneMatch(mod -> mod.getAmount() > 0)) return;
        sentTick = player.tickCount;
        ChordNetwork.CHANNEL.sendToServer(new C2SChordAirSwingPacket());
    }

    private static void registerRenderers(net.minecraftforge.client.event.EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(com.chordmod.chord.registry.ChordEntities.REVENANT.get(), ChordRevenantRenderer::new);
    }

    public static void init(IEventBus modBus) {
        modBus.addListener(ChordObjMeshRegistry::register);
        MinecraftForge.EVENT_BUS.addListener(ChordZenithSwordPool::onTags);
        MinecraftForge.EVENT_BUS.addListener(ChordZenithSwordPool::refresh);
        MinecraftForge.EVENT_BUS.addListener(ChordClientSetup::beforeAttack);
        MinecraftForge.EVENT_BUS.addListener(ChordClientSetup::emptyAttack);
        modBus.addListener(ChordClientSetup::registerRenderers);
        ChordClientBridge.setBeeSwarmHandler(ChordBeeSwarmRenderer::onBeeSwarm);
        MinecraftForge.EVENT_BUS.register(ChordBeeSwarmRenderer.class);
        ChordClientBridge.setFxHandler(ChordFxRenderer::onFxPacket);
        ChordClientBridge.setHudHandler(ChordOverdriveHud::onHudState);
        MinecraftForge.EVENT_BUS.register(ChordOverdriveHud.class);
        MinecraftForge.EVENT_BUS.register(ChordFxRenderer.class);
        MinecraftForge.EVENT_BUS.register(ChordTooltipHandler.class);
        ChordMod.LOGGER.info("[Chord] Client FX renderer & tooltip initialized.");
    }
}

package com.chordmod.chord.client;

import com.chordmod.chord.core.ChordRelicType;
import com.chordmod.chord.config.ChordConfig;
import com.chordmod.chord.core.ChordCuriosHelper;
import com.chordmod.chord.network.S2CChordHudStatePacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import static java.lang.Math.*;

public final class ChordOverdriveHud {
    private static S2CChordHudStatePacket state;
    private static int syncedAt;

    public static void onHudState(S2CChordHudStatePacket packet) {
        state = packet;
        syncedAt = Minecraft.getInstance().gui.getGuiTicks();
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        state = null;
    }

    @SubscribeEvent
    public static void render(RenderGuiOverlayEvent.Post event) {
        if (!VanillaGuiOverlay.HOTBAR.id().equals(event.getOverlay().id()) || !ChordConfig.clientHudEnabled()) return;
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui || state == null || !state.unlocked) return;
        var chain = ChordCuriosHelper.getOrderedChordChain(mc.player);
        if (chain.isEmpty()) return;

        GuiGraphics g = event.getGuiGraphics();
        int x = g.guiWidth()-73+ChordConfig.clientHudOffsetX(), y = g.guiHeight()/2+26+ChordConfig.clientHudOffsetY();
        double time = mc.gui.getGuiTicks()+event.getPartialTick();
        boolean active = state.overdriveActive;
        boolean court = active && state.activeDomainOrdinal == ChordRelicType.SEVERED_COURT.ordinal();
        int strings = max(2,min(12,state.maxCharge));
        int spacing = strings > 8 ? 3 : 4;
        double ratio = state.chargeRatio;
        if (active) ratio -= max(0,time-syncedAt)/max(1,state.maxActiveTicks);
        int width = active ? max(1,min(52,(int)ceil(52*ratio))) : 52;
        for (int i=0; i<strings; i++) {
            int rgb = chain.get(i % chain.size()).primaryColor() & 0xFFFFFF;
            if (court) rgb = 0x920A23 + ((int)(48+47*sin(time*.55-i)) << 16);
            boolean lit = active || ratio*strings+1e-5 >= i+1;
            int ink = lit ? 0xEF000000 | rgb : 0x61CBD4DF;
            int row = y+i*spacing;
            double vibration = court ? 1.4*sin(time*1.5+i*2) : active ? 1.25*sin(time*.63+i) : 0;
            // Draw contiguous runs together so a resting string costs one fill.
            int start = 0, dy = 0;
            for (int j=1; j<=width; j++) {
                int next = active ? (int)round(vibration*sin((court ? 4 : 2)*PI*j/width)) : 0;
                if (dy == next && j != width) continue;
                int h = row+dy;
                if (court) g.fill(x+start,h-1,x+j,h+2,0xEB09040D);
                else if (lit) g.fill(x+start,h-1,x+j,h+2,0x30000000 | rgb);
                g.fill(x+start,h,x+j,h+1,ink);
                start = j;
                dy = next;
            }
            if (lit && !active) {
                int glint = x+(int)((time*1.4+13*i)%50);
                g.fill(glint,row,glint+2,row+1,0xDBFFFFFF);
            }
            pin(g,x-2,row,ink);
            pin(g,x+width+1,row,ink);
        }
    }

    private static void pin(GuiGraphics g, int x, int y, int color) {
        g.fill(x-1,y,x+2,y+1,color);
        g.fill(x,y-1,x+1,y+2,color);
    }
}

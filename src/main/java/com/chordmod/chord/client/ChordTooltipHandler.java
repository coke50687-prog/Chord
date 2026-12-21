package com.chordmod.chord.client;

import com.chordmod.chord.core.ChordCuriosHelper;
import com.chordmod.chord.core.ChordRelicItem;
import com.chordmod.chord.core.ChordRelicType;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.util.ArrayList;

public final class ChordTooltipHandler {
    @SubscribeEvent
    public static void tooltip(ItemTooltipEvent event) {
        if (event.getItemStack().getItem() instanceof com.chordmod.chord.core.ChordOverdriveKeyItem) {
            var lines = new ArrayList<Component>();
            lines.add(Component.translatable("chord.summary.overdrive_key").withStyle(Style.EMPTY.withColor(0xFFDB89)));
            lines.add(Component.translatable("chord.tooltip.overdrive").withStyle(Style.EMPTY.withColor(0xD4BCFF)));
            lines.add(Component.translatable("chord.tooltip.hide").withStyle(Style.EMPTY.withColor(0xAAC3D6)));
            event.getToolTip().addAll(Math.min(1, event.getToolTip().size()), lines);
            return;
        }
        if (!(event.getItemStack().getItem() instanceof ChordRelicItem relic)) return;
        var type = relic.getRelicType();
        var lines = new ArrayList<Component>();
        lines.add(Component.literal(type.symbol() + " ")
                .append(Component.translatable(type.domain().translationKey())).append(" · ")
                .append(Component.translatable(type.branchTranslationKey()))
                .withStyle(Style.EMPTY.withColor(type.domain().primaryColor())));
        if (type.isDomainKeystone()) {
            lines.add(Component.translatable("chord.tooltip.keystone").withStyle(Style.EMPTY.withColor(0xFF596C).withBold(true)));
            lines.add(Component.translatable("chord.tooltip.unarmed").withStyle(Style.EMPTY.withColor(0xFFB7BC)));
        } else if (type.isBlade()) {
            var blade = Component.translatable("chord.tooltip.blade");
            if (type.isAirSwingStarter()) blade.append(Component.translatable("chord.tooltip.air_swing"));
            lines.add(blade.withStyle(Style.EMPTY.withColor(0xFAD59F)));
        }
        if (type.isAnimal()) {
            lines.add(Component.translatable("chord.tooltip.animal").withStyle(Style.EMPTY.withColor(0xFFCE78)));
        }
        if (type.isDesert()) {
            lines.add(Component.translatable("chord.tooltip.desert").withStyle(Style.EMPTY.withColor(0xF2C86B)));
        }
        lines.add(Component.translatable(type.summaryTranslationKey())
                .withStyle(Style.EMPTY.withColor(0xE6DDD2)));

        var player = Minecraft.getInstance().player;
        if (player != null) {
            var chain = Component.translatable("chord.tooltip.chain").withStyle(Style.EMPTY.withColor(0xAAAEC8));
            ChordRelicType previous = null;
            boolean tint = false, resonance = false;
            int count = 0;
            for (var node : ChordCuriosHelper.getRawChordSlots(player)) {
                if (node == null) continue;
                if (previous != null) {
                    if (count % 4 == 0) {
                        lines.add(chain);
                        chain = Component.literal("  ↳ ").withStyle(Style.EMPTY.withColor(0xAAAEC8));
                    } else chain.append(" → ");
                    tint |= previous.domain() != node.domain();
                    resonance |= previous.domain() == node.domain();
                }
                chain.append(Component.literal("[" + node.symbol())
                        .append(Component.translatable(node.branchTranslationKey())).append("]")
                        .withStyle(Style.EMPTY.withColor(node.primaryColor()).withBold(node == type)));
                count++;
                previous = node;
            }
            lines.add(previous == null ? Component.translatable("chord.tooltip.empty")
                    .withStyle(Style.EMPTY.withColor(0xB4C4DD)) : chain);
            if (tint) lines.add(Component.translatable("chord.tooltip.tint").withStyle(Style.EMPTY.withColor(0x9FE8DA)));
            if (resonance) lines.add(Component.translatable("chord.tooltip.resonance").withStyle(Style.EMPTY.withColor(0xFFDA99)));
        }
        event.getToolTip().addAll(Math.min(1, event.getToolTip().size()), lines);
    }
}

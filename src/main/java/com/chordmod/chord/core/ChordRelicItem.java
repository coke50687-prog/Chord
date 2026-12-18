package com.chordmod.chord.core;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;

/**
 * Base item class for Chord relics. Client-side tooltips are intentionally handled
 * by the client module via ItemTooltipEvent.
 */
public class ChordRelicItem extends Item {
    private final ChordRelicType relicType;

    public ChordRelicItem(ChordRelicType relicType) {
        super(new Item.Properties().stacksTo(1).rarity(Rarity.RARE));
        this.relicType = relicType;
    }

    public ChordRelicType getRelicType() {
        return relicType;
    }

    public ChordDomain getDomain() {
        return relicType.domain();
    }
}

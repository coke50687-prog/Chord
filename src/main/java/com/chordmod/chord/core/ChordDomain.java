package com.chordmod.chord.core;

import javax.annotation.Nullable;

/**
 * The seven chord domains of Chord (v0.3.0+; v0.7.0 added {@link #ABYSSAL}).
 *
 * Translation keys used by this enum:
 * chord.domain.celestial / chord.domain.botanic (display: 生命系 / Life)
 * chord.domain.elemental / chord.domain.mecha
 * chord.domain.xia (display: 「侠」 / Xia) / chord.domain.radiant (display: 辉光系 / Radiant)
 * chord.domain.abyssal (display: 深渊系 / Abyssal)
 */
public enum ChordDomain {
    CELESTIAL("celestial", 0xF5D76E, 0xA882FF, "✦"),
    BOTANIC("botanic", 0x5CE18A, 0xFFB7D5, "✿"),
    ELEMENTAL("elemental", 0x62D8FF, 0xFF7CE5, "◇"),
    MECHA("mecha", 0x38E4D8, 0xFFB347, "◈"),
    XIA("xia", 0xE8C87E, 0x262B35, "墨"),
    RADIANT("radiant", 0xFFF3C4, 0xFFCB6B, "☀"),
    ABYSSAL("abyssal", 0x9B5CFF, 0x22122E, "渊");

    private final String id;
    private final int primaryColor;
    private final int secondaryColor;
    private final String symbol;

    ChordDomain(String id, int primaryColor, int secondaryColor, String symbol) {
        this.id = id;
        this.primaryColor = primaryColor;
        this.secondaryColor = secondaryColor;
        this.symbol = symbol;
    }

    public String id() {
        return id;
    }

    public int primaryColor() {
        return primaryColor;
    }

    public int secondaryColor() {
        return secondaryColor;
    }

    public String symbol() {
        return symbol;
    }

    public String translationKey() {
        return "chord.domain." + id;
    }

    @Nullable
    public static ChordDomain byId(String id) {
        if (id == null) {
            return null;
        }
        for (ChordDomain domain : values()) {
            if (domain.id.equals(id)) {
                return domain;
            }
        }
        return null;
    }

    @Nullable
    public static ChordDomain byOrdinal(int ordinal) {
        ChordDomain[] values = values();
        if (ordinal < 0 || ordinal >= values.length) {
            return null;
        }
        return values[ordinal];
    }
}

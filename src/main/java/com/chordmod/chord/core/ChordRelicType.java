package com.chordmod.chord.core;

import javax.annotation.Nullable;

/**
 * Metadata for the complete thirty chord relics (6 domains x 5 relics each, v0.5.0).
 *
 * Translation keys used by this enum (all must be provided by the client resource owner):
 * item.chord.* / chord.branch.<domain>.<subBranch> / chord.summary.<id>
 */
public enum ChordRelicType {
    STARFALL_PENDANT("starfall_pendant", ChordDomain.CELESTIAL, "starfall", 0xF5D76E, 0xA882FF, "★"),
    SPIRIT_SEED("spirit_seed", ChordDomain.BOTANIC, "spirit_tree", 0x5CE18A, 0xFFB7D5, "✿"),
    REFRACTING_PRISM("refracting_prism", ChordDomain.ELEMENTAL, "prism", 0x62D8FF, 0xFF7CE5, "◇"),
    BIT_FUNNEL("bit_funnel", ChordDomain.MECHA, "funnel", 0x38E4D8, 0xFFB347, "◈"),
    METRONOME("metronome", ChordDomain.MECHA, "metronome", 0x4BE8DF, 0xFFC45E, "♩"),
    HOURGLASS("hourglass", ChordDomain.CELESTIAL, "hourglass", 0xF2D37E, 0xC3A2FF, "⌛"),
    SINGULARITY("singularity", ChordDomain.CELESTIAL, "singularity", 0x9B7CFF, 0xF5D76E, "◎"),
    DANDELION_SPORE("dandelion_spore", ChordDomain.BOTANIC, "dandelion", 0x98F5A8, 0xFFF2B2, "❀"),
    FROST_CLUSTER("frost_cluster", ChordDomain.ELEMENTAL, "frost", 0x8BE9FF, 0xDCEFFF, "❄"),
    TESLA_COIL("tesla_coil", ChordDomain.MECHA, "tesla", 0x45E6FF, 0xB39CFF, "⚡"),
    INK_SLASH("ink_slash", ChordDomain.XIA, "ink_slash", 0xE8C87E, 0x262B35, "墨"),
    MYRIAD_SWORDS("myriad_swords", ChordDomain.XIA, "myriad_swords", 0x9EF0E6, 0xE8C87E, "剑"),
    TAIJI_ARRAY("taiji_array", ChordDomain.XIA, "taiji_array", 0xF0EFE8, 0x1D222B, "☯"),
    DIVINE_AVATAR("divine_avatar", ChordDomain.RADIANT, "divine_avatar", 0xFFF3C4, 0xFFCB6B, "☀"),
    DIMENSION_CUT("dimension_cut", ChordDomain.CELESTIAL, "dimension_cut", 0xE8F6FF, 0xA882FF, "✕"),
    EXPANDING_RING("expanding_ring", ChordDomain.MECHA, "expanding_ring", 0x4CE8FF, 0x8C7BFF, "◯"),
    BURST_ORB("burst_orb", ChordDomain.ELEMENTAL, "burst_orb", 0xFF8C6B, 0xFFE082, "◉"),
    SEAL_TALISMAN("seal_talisman", ChordDomain.XIA, "seal_talisman", 0xF0C878, 0xE64539, "符"),
    HEAVENLY_TRIBULATION("heavenly_tribulation", ChordDomain.XIA, "heavenly_tribulation", 0xC69CFF, 0xFFD97D, "劫"),
    SUPERNOVA("supernova", ChordDomain.CELESTIAL, "supernova", 0xFFE9A8, 0xFF9F5A, "✵"),
    CRESCENT_BLADE("crescent_blade", ChordDomain.MECHA, "crescent_blade", 0x4CF0FF, 0xFFB85C, "☾"),
    CYCLONE_DISC("cyclone_disc", ChordDomain.ELEMENTAL, "cyclone_disc", 0x5CE6FF, 0x7E9BFF, "☸"),
    CRIMSON_BLOSSOM("crimson_blossom", ChordDomain.BOTANIC, "crimson_blossom", 0xFF5E8A, 0xFFD4E2, "❁"),
    JUDGMENT_SWORD("judgment_sword", ChordDomain.RADIANT, "judgment_sword", 0xFFF4C8, 0xFFC857, "†"),
    AURORA_VORTEX("aurora_vortex", ChordDomain.BOTANIC, "aurora_vortex", 0x62F5B8, 0xFF8CE8, "✽"),
    ASTRAL_ORBIT("astral_orbit", ChordDomain.BOTANIC, "astral_orbit", 0x8FFFB5, 0xFFE89E, "✹"),
    CROSS_BEAM("cross_beam", ChordDomain.ELEMENTAL, "cross_beam", 0x7CE8FF, 0xFFF2A8, "✚"),
    HOLY_PILLAR("holy_pillar", ChordDomain.RADIANT, "holy_pillar", 0xFFF8D6, 0xFFD470, "❖"),
    SKY_FRACTURE("sky_fracture", ChordDomain.RADIANT, "sky_fracture", 0xE8F4FF, 0xFFC978, "⚔"),
    ETHEREAL_BLADES("ethereal_blades", ChordDomain.RADIANT, "ethereal_blades", 0xFFF0D4, 0xA6E8FF, "✧");

    private final String id;
    private final ChordDomain domain;
    private final String subBranchId;
    private final int primaryColor;
    private final int secondaryColor;
    private final String symbol;

    ChordRelicType(String id, ChordDomain domain, String subBranchId, int primaryColor, int secondaryColor, String symbol) {
        this.id = id;
        this.domain = domain;
        this.subBranchId = subBranchId;
        this.primaryColor = primaryColor;
        this.secondaryColor = secondaryColor;
        this.symbol = symbol;
    }

    public String id() {
        return id;
    }

    public ChordDomain domain() {
        return domain;
    }

    public String subBranchId() {
        return subBranchId;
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

    public String itemTranslationKey() {
        return "item.chord." + id;
    }

    public String branchTranslationKey() {
        return "chord.branch." + domain.id() + "." + subBranchId;
    }

    public String summaryTranslationKey() {
        return "chord.summary." + id;
    }

    @Nullable
    public static ChordRelicType byId(String id) {
        if (id == null) {
            return null;
        }
        for (ChordRelicType relic : values()) {
            if (relic.id.equals(id)) {
                return relic;
            }
        }
        return null;
    }

    @Nullable
    public static ChordRelicType byOrdinal(int ordinal) {
        ChordRelicType[] values = values();
        if (ordinal < 0 || ordinal >= values.length) {
            return null;
        }
        return values[ordinal];
    }
}

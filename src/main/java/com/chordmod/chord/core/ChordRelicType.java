package com.chordmod.chord.core;

import javax.annotation.Nullable;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Metadata for the complete sixty-four chord relics (v1.0.0 "发布前精修").
 *
 * Translation keys used by this enum (all must be provided by the client resource owner):
 * item.chord.* / chord.branch.<domain>.<subBranch> / chord.summary.<id>
 */
public enum ChordRelicType {
    STARFALL_PENDANT("starfall_pendant", ChordDomain.CELESTIAL, "starfall", 0xF5D76E, 0xA882FF, "★", false, false, false),
    SPIRIT_SEED("spirit_seed", ChordDomain.BOTANIC, "spirit_tree", 0x5CE18A, 0xFFB7D5, "✿", false, false, false),
    REFRACTING_PRISM("refracting_prism", ChordDomain.ELEMENTAL, "prism", 0x62D8FF, 0xFF7CE5, "◇", false, false, false),
    BIT_FUNNEL("bit_funnel", ChordDomain.MECHA, "funnel", 0x38E4D8, 0xFFB347, "◈", false, false, false),
    METRONOME("metronome", ChordDomain.MECHA, "metronome", 0x4BE8DF, 0xFFC45E, "♩", false, false, false),
    HOURGLASS("hourglass", ChordDomain.CELESTIAL, "hourglass", 0xF2D37E, 0xC3A2FF, "⌛", false, false, false),
    SINGULARITY("singularity", ChordDomain.CELESTIAL, "singularity", 0x9B7CFF, 0xF5D76E, "◎", false, false, false),
    DANDELION_SPORE("dandelion_spore", ChordDomain.BOTANIC, "dandelion", 0x98F5A8, 0xFFF2B2, "❀", false, false, false),
    FROST_CLUSTER("frost_cluster", ChordDomain.ELEMENTAL, "frost", 0x8BE9FF, 0xDCEFFF, "❄", false, false, false),
    TESLA_COIL("tesla_coil", ChordDomain.MECHA, "tesla", 0x45E6FF, 0xB39CFF, "⚡", false, false, false),
    INK_SLASH("ink_slash", ChordDomain.XIA, "ink_slash", 0xE8C87E, 0x262B35, "墨", true, true, false),
    MYRIAD_SWORDS("myriad_swords", ChordDomain.XIA, "myriad_swords", 0x9EF0E6, 0xE8C87E, "剑", true, false, false),
    TAIJI_ARRAY("taiji_array", ChordDomain.XIA, "taiji_array", 0xF0EFE8, 0x1D222B, "☯", false, false, false),
    DIVINE_AVATAR("divine_avatar", ChordDomain.RADIANT, "divine_avatar", 0xFFF3C4, 0xFFCB6B, "☀", false, false, false),
    DIMENSION_CUT("dimension_cut", ChordDomain.CELESTIAL, "dimension_cut", 0xE8F6FF, 0xA882FF, "✕", true, false, false),
    EXPANDING_RING("expanding_ring", ChordDomain.MECHA, "expanding_ring", 0x4CE8FF, 0x8C7BFF, "◯", false, false, false),
    BURST_ORB("burst_orb", ChordDomain.ELEMENTAL, "burst_orb", 0xFF8C6B, 0xFFE082, "◉", false, false, false),
    SEAL_TALISMAN("seal_talisman", ChordDomain.XIA, "seal_talisman", 0xF0C878, 0xE64539, "符", false, false, false),
    HEAVENLY_TRIBULATION("heavenly_tribulation", ChordDomain.XIA, "heavenly_tribulation", 0xC69CFF, 0xFFD97D, "劫", false, false, false),
    SUPERNOVA("supernova", ChordDomain.CELESTIAL, "supernova", 0xFFE9A8, 0xFF9F5A, "✵", false, false, false),
    CRESCENT_BLADE("crescent_blade", ChordDomain.MECHA, "crescent_blade", 0x4CF0FF, 0xFFB85C, "☾", true, true, false),
    CYCLONE_DISC("cyclone_disc", ChordDomain.ELEMENTAL, "cyclone_disc", 0x5CE6FF, 0x7E9BFF, "☸", false, false, false),
    CRIMSON_BLOSSOM("crimson_blossom", ChordDomain.BOTANIC, "crimson_blossom", 0xFF5E8A, 0xFFD4E2, "❁", false, false, false),
    JUDGMENT_SWORD("judgment_sword", ChordDomain.RADIANT, "judgment_sword", 0xFFF4C8, 0xFFC857, "†", true, false, false),
    AURORA_VORTEX("aurora_vortex", ChordDomain.BOTANIC, "aurora_vortex", 0x62F5B8, 0xFF8CE8, "✽", false, false, false),
    ASTRAL_ORBIT("astral_orbit", ChordDomain.BOTANIC, "astral_orbit", 0x8FFFB5, 0xFFE89E, "✹", false, false, false),
    CROSS_BEAM("cross_beam", ChordDomain.ELEMENTAL, "cross_beam", 0x7CE8FF, 0xFFF2A8, "✚", false, false, false),
    HOLY_PILLAR("holy_pillar", ChordDomain.RADIANT, "holy_pillar", 0xFFF8D6, 0xFFD470, "❖", false, false, false),
    ETHEREAL_BLADES("ethereal_blades", ChordDomain.RADIANT, "ethereal_blades", 0xFFF0D4, 0xA6E8FF, "✧", true, false, false),

    // ------------------------------------------------------------------
    // v0.6.0 "Blades & Domains" (8 new relics)
    // ------------------------------------------------------------------
    SEVERED_COURT("severed_court", ChordDomain.XIA, "severed_court", 0xD93848, 0x1A151D, "庭",
            false, true, true, "blade_leader"),
    HOLLOW_SPINDLE("hollow_spindle", ChordDomain.CELESTIAL, "hollow_spindle", 0x9E5BFF, 0xFF4D7A, "纺",
            false, false, false),
    RIME_CLEAVE("rime_cleave", ChordDomain.ELEMENTAL, "rime_cleave", 0x9CEBFF, 0xEAF8FF, "霜",
            true, true, false),
    CRIMSON_BRAND("crimson_brand", ChordDomain.XIA, "crimson_brand", 0xE63946, 0x2A1018, "血",
            true, true, false),
    VERDANT_GALE("verdant_gale", ChordDomain.BOTANIC, "verdant_gale", 0x5EE88D, 0xD4FF94, "叶",
            true, true, false),
    STARLIGHT_FLURRY("starlight_flurry", ChordDomain.RADIANT, "starlight_flurry", 0xFFF3D6, 0x80E8FF, "芒",
            true, true, false),
    CHROMA_SABER("chroma_saber", ChordDomain.MECHA, "chroma_saber", 0x52F0FF, 0xFF5EE8, "虹",
            true, true, false),
    UMBRAL_QUARTET("umbral_quartet", ChordDomain.CELESTIAL, "umbral_quartet", 0x8B5CFF, 0x1D1629, "夜",
            true, true, false),

    // ------------------------------------------------------------------
    // v0.7.0 "万灵与兽潮" (7 new relics, appended after v0.6.0 ordinals)
    // ------------------------------------------------------------------
    SPORE_LANTERN("spore_lantern", ChordDomain.BOTANIC, "spore_lantern", 0x7EF59A, 0xFFF099, "孢",
            false, false, false),
    GRAVE_PACT("grave_pact", ChordDomain.ABYSSAL, "grave_pact", 0x52E58E, 0x1A1324, "契",
            false, false, false),
    ABYSSAL_TENDRIL("abyssal_tendril", ChordDomain.ABYSSAL, "abyssal_tendril", 0x3AD9B0, 0x2A143D, "渊",
            false, false, false, "animal"),
    CRIMSON_RETURN("crimson_return", ChordDomain.ABYSSAL, "crimson_return", 0xE63B5B, 0x1E121B, "蝠",
            false, false, false, "animal"),
    NECTAR_STING("nectar_sting", ChordDomain.BOTANIC, "nectar_sting", 0xFFD84D, 0x453014, "针",
            false, false, false, "animal"),
    FURY_HIVE("fury_hive", ChordDomain.BOTANIC, "fury_hive", 0xFF9F2E, 0xD93030, "巢",
            false, false, false, "animal"),
    SUNDER_PLUME("sunder_plume", ChordDomain.RADIANT, "sunder_plume", 0xFFF3C8, 0xA8E0FF, "翎",
            false, false, false, "animal"),

    // ------------------------------------------------------------------
    // v0.8.0 "沙暴与恐慑" (7 new relics, appended after v0.7.0 ordinals)
    // ------------------------------------------------------------------
    SANDMAW_JAWS("sandmaw_jaws", ChordDomain.ELEMENTAL, "sandmaw_jaws", 0xE8C268, 0xF7EFE0, "颚",
            false, true, false, "animal", "desert"),
    QUICKSAND_VORTEX("quicksand_vortex", ChordDomain.ELEMENTAL, "quicksand_vortex", 0xD9A243, 0x593B16, "沙",
            false, false, false, "desert"),
    DREAD_VISAGE("dread_visage", ChordDomain.ABYSSAL, "dread_visage", 0x8E3DFF, 0x220A2E, "怖",
            true, true, false),
    CRIMSON_TETHER("crimson_tether", ChordDomain.ABYSSAL, "crimson_tether", 0xD92647, 0x2B0914, "锁",
            false, false, false),
    THUNDERCLAP_PALM("thunderclap_palm", ChordDomain.XIA, "thunderclap_palm", 0xF7F8FC, 0xFFCF70, "掌",
            false, false, false),
    GLACIER_SURGE("glacier_surge", ChordDomain.ELEMENTAL, "glacier_surge", 0x72E4FF, 0xE8FAFF, "潮",
            false, false, false),
    MAGMA_CRATER("magma_crater", ChordDomain.ELEMENTAL, "magma_crater", 0xFF6B2B, 0x1D161A, "熔",
            false, false, false),

    // ------------------------------------------------------------------
    // v0.8.1 "阶梯刃" (3 new #blade relics, appended after v0.8.0 ordinals)
    // ------------------------------------------------------------------
    BREAKER_CLEAVE("breaker_cleave", ChordDomain.ELEMENTAL, "breaker", 0xEEF6FF, 0xA8D8FF, "劈",
            true, true, false),
    EXCALIBUR_ARC("excalibur_arc", ChordDomain.RADIANT, "excalibur", 0xFFE48A, 0xFFF8E0, "圣",
            true, true, false),
    TRUE_UMBRAL_DISC("true_umbral_disc", ChordDomain.CELESTIAL, "true_umbral", 0x45F2A8, 0x2A1238, "轮",
            true, true, false),

    // ------------------------------------------------------------------
    // v0.9.0 "万剑终章" (7 new #blade relics, appended after v0.8.1 ordinals)
    // ------------------------------------------------------------------
    TRUE_EXCALIBUR_ARC("true_excalibur_arc", ChordDomain.RADIANT, "true_excalibur", 0xFF8EC8, 0xFFE48A, "辉",
            true, true, false),
    TERRA_BLADE("terra_blade", ChordDomain.BOTANIC, "terra", 0x4BF5A8, 0x38C6FF, "泰",
            true, true, false),
    HORSEMAN_BLADE("horseman_blade", ChordDomain.ABYSSAL, "horseman", 0xFF7B24, 0x4A1858, "爵",
            true, true, false),
    FESTIVE_BLADE("festive_blade", ChordDomain.RADIANT, "festive", 0xFFD94A, 0xE63946, "诞",
            true, true, false, "candy_world"),
    STAR_WRATH("star_wrath", ChordDomain.CELESTIAL, "star_wrath", 0xFF66B2, 0xFFB84D, "怒",
            true, true, false),
    MEOW_PRISM("meow_prism", ChordDomain.CELESTIAL, "meow", 0xFF7AE5, 0x5CE1FF, "喵",
            true, true, false, "animal", "candy_world"),
    ZENITH_CHORUS("zenith_chorus", ChordDomain.CELESTIAL, "zenith", 0x7DF9FF, 0xFFE066, "顶",
            true, true, false),

    // ------------------------------------------------------------------
    // v0.10.0 "共鸣伴生与弦音连枷" (3 new non-blade companions, appended after v0.9.0 ordinals)
    // ------------------------------------------------------------------
    YOYO_GLOVE("yoyo_glove", ChordDomain.MECHA, "yoyo", 0x38E4D8, 0xFFB347, "悠",
            false, true, false),
    LUNAR_CHAKRAM("lunar_chakram", ChordDomain.CELESTIAL, "chakram", 0xE6F4FF, 0x7DF9FF, "月",
            false, false, false),
    PRISM_RIBBON("prism_ribbon", ChordDomain.CELESTIAL, "prism_ribbon", 0xFF8EF0, 0x7DF9FF, "织",
            false, false, false, "candy_world");

    private final String id;
    private final ChordDomain domain;
    private final String subBranchId;
    private final int primaryColor;
    private final int secondaryColor;
    private final String symbol;
    private final boolean blade;
    private final boolean airSwingStarter;
    private final boolean domainKeystone;
    private final Set<String> tags;

    ChordRelicType(String id, ChordDomain domain, String subBranchId, int primaryColor, int secondaryColor, String symbol,
                   boolean blade, boolean airSwingStarter, boolean domainKeystone, String... extraTags) {
        this.id = id;
        this.domain = domain;
        this.subBranchId = subBranchId;
        this.primaryColor = primaryColor;
        this.secondaryColor = secondaryColor;
        this.symbol = symbol;
        this.blade = blade;
        this.airSwingStarter = airSwingStarter;
        this.domainKeystone = domainKeystone;
        LinkedHashSet<String> tagSet = new LinkedHashSet<>();
        if (blade) {
            tagSet.add("blade");
        }
        if (airSwingStarter) {
            tagSet.add("air_swing_starter");
        }
        if (domainKeystone) {
            tagSet.add("domain_keystone");
        }
        if (extraTags != null) {
            Collections.addAll(tagSet, extraTags);
        }
        this.tags = Collections.unmodifiableSet(tagSet);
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

    /** Whether this relic belongs to the {@code #chord:blade} "刃" family. */
    public boolean isBlade() {
        return blade;
    }

    /** Whether this relic can lead a chain from a charged melee air swing. */
    public boolean isAirSwingStarter() {
        return airSwingStarter;
    }

    /** Whether reaching max charge makes this relic take over the Overdrive window as a domain. */
    public boolean isDomainKeystone() {
        return domainKeystone;
    }

    /** Immutable multi-tag metadata set (for example {@code "blade"}, {@code "domain_keystone"}). */
    public Set<String> tags() {
        return tags;
    }

    public boolean hasTag(String tag) {
        return tag != null && tags.contains(tag);
    }

    /** Whether this relic carries the v0.7.0 {@code #chord:animal} multi-tag. */
    public boolean isAnimal() {
        return hasTag("animal");
    }

    /** Whether this relic carries the v0.8.0 {@code #chord:desert} multi-tag. */
    public boolean isDesert() {
        return hasTag("desert");
    }

    /** Whether this relic carries the v0.9.0 {@code #chord:candy_world} multi-tag. */
    public boolean isCandyWorld() {
        return hasTag("candy_world");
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

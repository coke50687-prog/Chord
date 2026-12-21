package com.chordmod.chord.registry;

import com.chordmod.chord.ChordMod;
import com.chordmod.chord.core.ChordDomain;
import com.chordmod.chord.core.ChordFlailItem;
import com.chordmod.chord.core.ChordOverdriveKeyItem;
import com.chordmod.chord.core.ChordRelicItem;
import com.chordmod.chord.core.ChordRelicType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * Item and creative tab registration.
 * Translation keys used here: itemGroup.chord and item.chord.*
 */
public final class ChordItems {
    public static final DeferredRegister<Item> ITEMS =
            DeferredRegister.create(ForgeRegistries.ITEMS, ChordMod.MOD_ID);
    public static final DeferredRegister<CreativeModeTab> CREATIVE_TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, ChordMod.MOD_ID);

    public static final RegistryObject<Item> STARFALL_PENDANT = ITEMS.register("starfall_pendant",
            () -> new ChordRelicItem(ChordRelicType.STARFALL_PENDANT));
    public static final RegistryObject<Item> SPIRIT_SEED = ITEMS.register("spirit_seed",
            () -> new ChordRelicItem(ChordRelicType.SPIRIT_SEED));
    public static final RegistryObject<Item> REFRACTING_PRISM = ITEMS.register("refracting_prism",
            () -> new ChordRelicItem(ChordRelicType.REFRACTING_PRISM));
    public static final RegistryObject<Item> BIT_FUNNEL = ITEMS.register("bit_funnel",
            () -> new ChordRelicItem(ChordRelicType.BIT_FUNNEL));
    public static final RegistryObject<Item> METRONOME = ITEMS.register("metronome",
            () -> new ChordRelicItem(ChordRelicType.METRONOME));
    public static final RegistryObject<Item> HOURGLASS = ITEMS.register("hourglass",
            () -> new ChordRelicItem(ChordRelicType.HOURGLASS));
    public static final RegistryObject<Item> SINGULARITY = ITEMS.register("singularity",
            () -> new ChordRelicItem(ChordRelicType.SINGULARITY));
    public static final RegistryObject<Item> DANDELION_SPORE = ITEMS.register("dandelion_spore",
            () -> new ChordRelicItem(ChordRelicType.DANDELION_SPORE));
    public static final RegistryObject<Item> FROST_CLUSTER = ITEMS.register("frost_cluster",
            () -> new ChordRelicItem(ChordRelicType.FROST_CLUSTER));
    public static final RegistryObject<Item> TESLA_COIL = ITEMS.register("tesla_coil",
            () -> new ChordRelicItem(ChordRelicType.TESLA_COIL));
    public static final RegistryObject<Item> INK_SLASH = ITEMS.register("ink_slash",
            () -> new ChordRelicItem(ChordRelicType.INK_SLASH));
    public static final RegistryObject<Item> MYRIAD_SWORDS = ITEMS.register("myriad_swords",
            () -> new ChordRelicItem(ChordRelicType.MYRIAD_SWORDS));
    public static final RegistryObject<Item> TAIJI_ARRAY = ITEMS.register("taiji_array",
            () -> new ChordRelicItem(ChordRelicType.TAIJI_ARRAY));
    public static final RegistryObject<Item> DIVINE_AVATAR = ITEMS.register("divine_avatar",
            () -> new ChordRelicItem(ChordRelicType.DIVINE_AVATAR));
    public static final RegistryObject<Item> DIMENSION_CUT = ITEMS.register("dimension_cut",
            () -> new ChordRelicItem(ChordRelicType.DIMENSION_CUT));
    public static final RegistryObject<Item> EXPANDING_RING = ITEMS.register("expanding_ring",
            () -> new ChordRelicItem(ChordRelicType.EXPANDING_RING));
    public static final RegistryObject<Item> BURST_ORB = ITEMS.register("burst_orb",
            () -> new ChordRelicItem(ChordRelicType.BURST_ORB));
    public static final RegistryObject<Item> SEAL_TALISMAN = ITEMS.register("seal_talisman",
            () -> new ChordRelicItem(ChordRelicType.SEAL_TALISMAN));
    public static final RegistryObject<Item> HEAVENLY_TRIBULATION = ITEMS.register("heavenly_tribulation",
            () -> new ChordRelicItem(ChordRelicType.HEAVENLY_TRIBULATION));
    public static final RegistryObject<Item> SUPERNOVA = ITEMS.register("supernova",
            () -> new ChordRelicItem(ChordRelicType.SUPERNOVA));
    public static final RegistryObject<Item> CRESCENT_BLADE = ITEMS.register("crescent_blade",
            () -> new ChordRelicItem(ChordRelicType.CRESCENT_BLADE));
    public static final RegistryObject<Item> CYCLONE_DISC = ITEMS.register("cyclone_disc",
            () -> new ChordRelicItem(ChordRelicType.CYCLONE_DISC));
    public static final RegistryObject<Item> CRIMSON_BLOSSOM = ITEMS.register("crimson_blossom",
            () -> new ChordRelicItem(ChordRelicType.CRIMSON_BLOSSOM));
    public static final RegistryObject<Item> JUDGMENT_SWORD = ITEMS.register("judgment_sword",
            () -> new ChordRelicItem(ChordRelicType.JUDGMENT_SWORD));
    public static final RegistryObject<Item> AURORA_VORTEX = ITEMS.register("aurora_vortex",
            () -> new ChordRelicItem(ChordRelicType.AURORA_VORTEX));
    public static final RegistryObject<Item> ASTRAL_ORBIT = ITEMS.register("astral_orbit",
            () -> new ChordRelicItem(ChordRelicType.ASTRAL_ORBIT));
    public static final RegistryObject<Item> CROSS_BEAM = ITEMS.register("cross_beam",
            () -> new ChordRelicItem(ChordRelicType.CROSS_BEAM));
    public static final RegistryObject<Item> HOLY_PILLAR = ITEMS.register("holy_pillar",
            () -> new ChordRelicItem(ChordRelicType.HOLY_PILLAR));
    public static final RegistryObject<Item> ETHEREAL_BLADES = ITEMS.register("ethereal_blades",
            () -> new ChordRelicItem(ChordRelicType.ETHEREAL_BLADES));
    // v0.6.0 "Blades & Domains"
    public static final RegistryObject<Item> SEVERED_COURT = ITEMS.register("severed_court",
            () -> new ChordRelicItem(ChordRelicType.SEVERED_COURT));
    public static final RegistryObject<Item> HOLLOW_SPINDLE = ITEMS.register("hollow_spindle",
            () -> new ChordRelicItem(ChordRelicType.HOLLOW_SPINDLE));
    public static final RegistryObject<Item> RIME_CLEAVE = ITEMS.register("rime_cleave",
            () -> new ChordRelicItem(ChordRelicType.RIME_CLEAVE));
    public static final RegistryObject<Item> CRIMSON_BRAND = ITEMS.register("crimson_brand",
            () -> new ChordRelicItem(ChordRelicType.CRIMSON_BRAND));
    public static final RegistryObject<Item> VERDANT_GALE = ITEMS.register("verdant_gale",
            () -> new ChordRelicItem(ChordRelicType.VERDANT_GALE));
    public static final RegistryObject<Item> STARLIGHT_FLURRY = ITEMS.register("starlight_flurry",
            () -> new ChordRelicItem(ChordRelicType.STARLIGHT_FLURRY));
    public static final RegistryObject<Item> CHROMA_SABER = ITEMS.register("chroma_saber",
            () -> new ChordRelicItem(ChordRelicType.CHROMA_SABER));
    public static final RegistryObject<Item> UMBRAL_QUARTET = ITEMS.register("umbral_quartet",
            () -> new ChordRelicItem(ChordRelicType.UMBRAL_QUARTET));
    // v0.7.0 "万灵与兽潮"
    public static final RegistryObject<Item> SPORE_LANTERN = ITEMS.register("spore_lantern",
            () -> new ChordRelicItem(ChordRelicType.SPORE_LANTERN));
    public static final RegistryObject<Item> GRAVE_PACT = ITEMS.register("grave_pact",
            () -> new ChordRelicItem(ChordRelicType.GRAVE_PACT));
    public static final RegistryObject<Item> ABYSSAL_TENDRIL = ITEMS.register("abyssal_tendril",
            () -> new ChordRelicItem(ChordRelicType.ABYSSAL_TENDRIL));
    public static final RegistryObject<Item> CRIMSON_RETURN = ITEMS.register("crimson_return",
            () -> new ChordRelicItem(ChordRelicType.CRIMSON_RETURN));
    public static final RegistryObject<Item> NECTAR_STING = ITEMS.register("nectar_sting",
            () -> new ChordRelicItem(ChordRelicType.NECTAR_STING));
    public static final RegistryObject<Item> FURY_HIVE = ITEMS.register("fury_hive",
            () -> new ChordRelicItem(ChordRelicType.FURY_HIVE));
    public static final RegistryObject<Item> SUNDER_PLUME = ITEMS.register("sunder_plume",
            () -> new ChordRelicItem(ChordRelicType.SUNDER_PLUME));
    // v0.8.0 "沙暴与恐慑"
    public static final RegistryObject<Item> SANDMAW_JAWS = ITEMS.register("sandmaw_jaws",
            () -> new ChordRelicItem(ChordRelicType.SANDMAW_JAWS));
    public static final RegistryObject<Item> QUICKSAND_VORTEX = ITEMS.register("quicksand_vortex",
            () -> new ChordRelicItem(ChordRelicType.QUICKSAND_VORTEX));
    public static final RegistryObject<Item> DREAD_VISAGE = ITEMS.register("dread_visage",
            () -> new ChordRelicItem(ChordRelicType.DREAD_VISAGE));
    public static final RegistryObject<Item> CRIMSON_TETHER = ITEMS.register("crimson_tether",
            () -> new ChordRelicItem(ChordRelicType.CRIMSON_TETHER));
    public static final RegistryObject<Item> THUNDERCLAP_PALM = ITEMS.register("thunderclap_palm",
            () -> new ChordRelicItem(ChordRelicType.THUNDERCLAP_PALM));
    public static final RegistryObject<Item> GLACIER_SURGE = ITEMS.register("glacier_surge",
            () -> new ChordRelicItem(ChordRelicType.GLACIER_SURGE));
    public static final RegistryObject<Item> MAGMA_CRATER = ITEMS.register("magma_crater",
            () -> new ChordRelicItem(ChordRelicType.MAGMA_CRATER));
    // v0.8.1 "阶梯刃"
    public static final RegistryObject<Item> BREAKER_CLEAVE = ITEMS.register("breaker_cleave",
            () -> new ChordRelicItem(ChordRelicType.BREAKER_CLEAVE));
    public static final RegistryObject<Item> EXCALIBUR_ARC = ITEMS.register("excalibur_arc",
            () -> new ChordRelicItem(ChordRelicType.EXCALIBUR_ARC));
    public static final RegistryObject<Item> TRUE_UMBRAL_DISC = ITEMS.register("true_umbral_disc",
            () -> new ChordRelicItem(ChordRelicType.TRUE_UMBRAL_DISC));
    // v0.9.0 "万剑终章"
    public static final RegistryObject<Item> TRUE_EXCALIBUR_ARC = ITEMS.register("true_excalibur_arc",
            () -> new ChordRelicItem(ChordRelicType.TRUE_EXCALIBUR_ARC));
    public static final RegistryObject<Item> TERRA_BLADE = ITEMS.register("terra_blade",
            () -> new ChordRelicItem(ChordRelicType.TERRA_BLADE));
    public static final RegistryObject<Item> HORSEMAN_BLADE = ITEMS.register("horseman_blade",
            () -> new ChordRelicItem(ChordRelicType.HORSEMAN_BLADE));
    public static final RegistryObject<Item> FESTIVE_BLADE = ITEMS.register("festive_blade",
            () -> new ChordRelicItem(ChordRelicType.FESTIVE_BLADE));
    public static final RegistryObject<Item> STAR_WRATH = ITEMS.register("star_wrath",
            () -> new ChordRelicItem(ChordRelicType.STAR_WRATH));
    public static final RegistryObject<Item> MEOW_PRISM = ITEMS.register("meow_prism",
            () -> new ChordRelicItem(ChordRelicType.MEOW_PRISM));
    public static final RegistryObject<Item> ZENITH_CHORUS = ITEMS.register("zenith_chorus",
            () -> new ChordRelicItem(ChordRelicType.ZENITH_CHORUS));
    // v0.10.0 "共鸣伴生与弦音连枷"
    public static final RegistryObject<Item> YOYO_GLOVE = ITEMS.register("yoyo_glove",
            () -> new ChordRelicItem(ChordRelicType.YOYO_GLOVE));
    public static final RegistryObject<Item> LUNAR_CHAKRAM = ITEMS.register("lunar_chakram",
            () -> new ChordRelicItem(ChordRelicType.LUNAR_CHAKRAM));
    public static final RegistryObject<Item> PRISM_RIBBON = ITEMS.register("prism_ribbon",
            () -> new ChordRelicItem(ChordRelicType.PRISM_RIBBON));
    public static final RegistryObject<Item> STAR_CHAIN_FLAIL = ITEMS.register("star_chain_flail",
            ChordFlailItem::new);
    public static final RegistryObject<Item> OVERDRIVE_KEY = ITEMS.register("overdrive_key",
            ChordOverdriveKeyItem::new);

    public static final RegistryObject<CreativeModeTab> CHORD_TAB = CREATIVE_TABS.register("chord",
            () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.chord"))
                    .icon(() -> new ItemStack(STARFALL_PENDANT.get()))
                    .displayItems((parameters, output) -> {
                        // v0.7.0: automatically ordered across all seven domains.
                        for (ChordDomain domain : ChordDomain.values()) {
                            for (ChordRelicType type : ChordRelicType.values()) {
                                if (type.domain() != domain) {
                                    continue;
                                }
                                Item item = relicItem(type);
                                if (item != null) {
                                    output.accept(item);
                                }
                            }
                        }
                        // Full-Chord Overdrive key
                        output.accept(OVERDRIVE_KEY.get());
                        // v0.10.0 main-hand mechanics item (not a Curios relic)
                        output.accept(STAR_CHAIN_FLAIL.get());
                    })
                    .build());

    private ChordItems() {
    }

    public static void register(IEventBus modBus) {
        ITEMS.register(modBus);
        CREATIVE_TABS.register(modBus);
    }

    public static Item relicItem(ChordRelicType type) {
        if (type == null) {
            return null;
        }
        return ForgeRegistries.ITEMS.getValue(new ResourceLocation(ChordMod.MOD_ID, type.id()));
    }
}

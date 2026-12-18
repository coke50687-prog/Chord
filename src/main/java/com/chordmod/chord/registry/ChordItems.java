package com.chordmod.chord.registry;

import com.chordmod.chord.ChordMod;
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
    public static final RegistryObject<Item> SKY_FRACTURE = ITEMS.register("sky_fracture",
            () -> new ChordRelicItem(ChordRelicType.SKY_FRACTURE));
    public static final RegistryObject<Item> ETHEREAL_BLADES = ITEMS.register("ethereal_blades",
            () -> new ChordRelicItem(ChordRelicType.ETHEREAL_BLADES));
    public static final RegistryObject<Item> OVERDRIVE_KEY = ITEMS.register("overdrive_key",
            ChordOverdriveKeyItem::new);

    public static final RegistryObject<CreativeModeTab> CHORD_TAB = CREATIVE_TABS.register("chord",
            () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.chord"))
                    .icon(() -> new ItemStack(STARFALL_PENDANT.get()))
                    .displayItems((parameters, output) -> {
                        // Celestial (星穹 5)
                        output.accept(STARFALL_PENDANT.get());
                        output.accept(HOURGLASS.get());
                        output.accept(SINGULARITY.get());
                        output.accept(DIMENSION_CUT.get());
                        output.accept(SUPERNOVA.get());
                        // Botanic (生命 5)
                        output.accept(SPIRIT_SEED.get());
                        output.accept(DANDELION_SPORE.get());
                        output.accept(CRIMSON_BLOSSOM.get());
                        output.accept(AURORA_VORTEX.get());
                        output.accept(ASTRAL_ORBIT.get());
                        // Elemental (元素 5)
                        output.accept(REFRACTING_PRISM.get());
                        output.accept(FROST_CLUSTER.get());
                        output.accept(BURST_ORB.get());
                        output.accept(CYCLONE_DISC.get());
                        output.accept(CROSS_BEAM.get());
                        // Mecha (机械 5)
                        output.accept(BIT_FUNNEL.get());
                        output.accept(METRONOME.get());
                        output.accept(TESLA_COIL.get());
                        output.accept(EXPANDING_RING.get());
                        output.accept(CRESCENT_BLADE.get());
                        // Xia (「侠」5)
                        output.accept(INK_SLASH.get());
                        output.accept(MYRIAD_SWORDS.get());
                        output.accept(TAIJI_ARRAY.get());
                        output.accept(SEAL_TALISMAN.get());
                        output.accept(HEAVENLY_TRIBULATION.get());
                        // Radiant (辉光 5)
                        output.accept(DIVINE_AVATAR.get());
                        output.accept(JUDGMENT_SWORD.get());
                        output.accept(HOLY_PILLAR.get());
                        output.accept(SKY_FRACTURE.get());
                        output.accept(ETHEREAL_BLADES.get());
                        // Full-Chord Overdrive key
                        output.accept(OVERDRIVE_KEY.get());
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

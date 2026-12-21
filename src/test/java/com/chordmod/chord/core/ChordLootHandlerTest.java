package com.chordmod.chord.core;

import com.chordmod.chord.config.ChordConfig;
import net.minecraft.resources.ResourceLocation;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * Unit tests for v1.0.1 survival acquisition rules (modded chest matching & mob/boss drops).
 */
public class ChordLootHandlerTest {

    @Test
    public void matchesVanillaAndModdedExplorationChestsWhenEnabled() {
        assertTrue(ChordLootHandler.matchesChestTable(
                new ResourceLocation("minecraft", "chests/simple_dungeon"), true));
        assertTrue(ChordLootHandler.matchesChestTable(
                new ResourceLocation("minecraft", "chests/shipwreck_treasure"), true));
        assertTrue(ChordLootHandler.matchesChestTable(
                new ResourceLocation("dungeons_arise", "chests/foundry/foundry_treasure"), true));
        assertTrue(ChordLootHandler.matchesChestTable(
                new ResourceLocation("betterdungeons", "chests/zombie_dungeon/chest"), true));
        assertTrue(ChordLootHandler.matchesChestTable(
                new ResourceLocation("twilightforest", "structures/chests/tower_library"), true));
        assertTrue(ChordLootHandler.matchesChestTable(
                new ResourceLocation("cataclysm", "chests/soul_black_smith"), true));
    }

    @Test
    public void excludesVillageStarterBonusAndNonChestTables() {
        assertFalse(ChordLootHandler.matchesChestTable(null, true));
        assertFalse(ChordLootHandler.matchesChestTable(
                new ResourceLocation("minecraft", "chests/spawn_bonus_chest"), true));
        assertFalse(ChordLootHandler.matchesChestTable(
                new ResourceLocation("minecraft", "chests/village/village_weaponsmith"), true));
        assertFalse(ChordLootHandler.matchesChestTable(
                new ResourceLocation("towns_and_towers", "chests/village/tavern"), true));
        assertFalse(ChordLootHandler.matchesChestTable(
                new ResourceLocation("somemod", "chests/starter_kit"), true));
        assertFalse(ChordLootHandler.matchesChestTable(
                new ResourceLocation("minecraft", "entities/zombie"), true));
        assertFalse(ChordLootHandler.matchesChestTable(
                new ResourceLocation("minecraft", "blocks/chest"), true));
    }

    @Test
    public void restrictsToCoreVanillaTablesWhenModdedChestsDisabled() {
        assertTrue(ChordLootHandler.matchesChestTable(
                new ResourceLocation("minecraft", "chests/end_city_treasure"), false));
        assertFalse(ChordLootHandler.matchesChestTable(
                new ResourceLocation("dungeons_arise", "chests/foundry/foundry_treasure"), false));
        assertFalse(ChordLootHandler.matchesChestTable(
                new ResourceLocation("minecraft", "chests/shipwreck_treasure"), false));
    }

    @Test
    public void computesMobAndBossDropChancesWithLootingAndClamping() {
        assertEquals(0.008D, ChordLootHandler.computeMobDropChance(false, 0.75D, 0.008D, 0), 1e-6);
        assertEquals(0.017D, ChordLootHandler.computeMobDropChance(false, 0.75D, 0.008D, 3), 1e-6);
        assertEquals(0.75D, ChordLootHandler.computeMobDropChance(true, 0.75D, 0.008D, 0), 1e-6);
        assertEquals(0.90D, ChordLootHandler.computeMobDropChance(true, 0.75D, 0.008D, 3), 1e-6);
        assertEquals(1.0D, ChordLootHandler.computeMobDropChance(true, 0.95D, 0.008D, 5), 1e-6);
        assertEquals(0.0D, ChordLootHandler.computeMobDropChance(false, 0.75D, 0.0D, 3), 1e-6);
    }

    @Test
    public void exposesSafeDefaultsForNewLootConfigOptions() {
        assertTrue(ChordConfig.enableChestLoot());
        assertTrue(ChordConfig.includeModdedChests());
        assertTrue(ChordConfig.enableMobDrops());
        assertEquals(0.18D, ChordConfig.chestLootChance(), 1e-6);
        assertEquals(0.008D, ChordConfig.mobDropChance(), 1e-6);
        assertEquals(0.75D, ChordConfig.bossDropChance(), 1e-6);
    }
}

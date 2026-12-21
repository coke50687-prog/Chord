package com.chordmod.chord.core;

import com.chordmod.chord.config.ChordConfig;
import com.chordmod.chord.registry.ChordItems;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.entries.LootItem;
import net.minecraft.world.level.storage.loot.predicates.LootItemRandomChanceCondition;
import net.minecraft.world.level.storage.loot.providers.number.ConstantValue;
import net.minecraftforge.event.LootTableLoadEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.util.Set;

/**
 * Optional vanilla exploration chest loot injection for Chord relics.
 *
 * <p>Enabled by default and fully switchable through {@code [loot]} config for modpack
 * authors. Each matched table receives one named pool with a single random-chance roll,
 * containing every Chord relic (weight 2, automatically covering all 64 relics) and the
 * Overdrive Key (weight 3).</p>
 */
public final class ChordLootHandler {
    private static final String POOL_NAME = "chord_relic_chest_pool";
    private static final int RELIC_WEIGHT = 2;
    private static final int OVERDRIVE_KEY_WEIGHT = 3;

    private static final Set<ResourceLocation> EXPLORATION_CHEST_TABLES = Set.of(
            new ResourceLocation("minecraft", "chests/simple_dungeon"),
            new ResourceLocation("minecraft", "chests/abandoned_mineshaft"),
            new ResourceLocation("minecraft", "chests/desert_pyramid"),
            new ResourceLocation("minecraft", "chests/jungle_temple"),
            new ResourceLocation("minecraft", "chests/woodland_mansion"),
            new ResourceLocation("minecraft", "chests/stronghold_corridor"),
            new ResourceLocation("minecraft", "chests/end_city_treasure"),
            new ResourceLocation("minecraft", "chests/ancient_city"),
            new ResourceLocation("minecraft", "chests/bastion_treasure"),
            new ResourceLocation("minecraft", "chests/ruined_portal")
    );

    private ChordLootHandler() {
    }

    @SubscribeEvent
    public static void onLootTableLoad(LootTableLoadEvent event) {
        if (!ChordConfig.enableChestLoot()) {
            return;
        }
        if (event == null || event.getTable() == null || !EXPLORATION_CHEST_TABLES.contains(event.getName())) {
            return;
        }

        LootPool.Builder pool = LootPool.lootPool()
                .name(POOL_NAME)
                .setRolls(ConstantValue.exactly(1.0F))
                .when(LootItemRandomChanceCondition.randomChance((float) ChordConfig.chestLootChance()));

        for (ChordRelicType relic : ChordRelicType.values()) {
            Item item = ChordItems.relicItem(relic);
            if (item != null) {
                pool.add(LootItem.lootTableItem(item).setWeight(RELIC_WEIGHT));
            }
        }
        Item overdriveKey = ChordItems.OVERDRIVE_KEY.get();
        if (overdriveKey != null) {
            pool.add(LootItem.lootTableItem(overdriveKey).setWeight(OVERDRIVE_KEY_WEIGHT));
        }
        event.getTable().addPool(pool.build());
    }
}

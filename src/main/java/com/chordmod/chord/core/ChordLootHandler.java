package com.chordmod.chord.core;

import com.chordmod.chord.config.ChordConfig;
import com.chordmod.chord.registry.ChordItems;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.ElderGuardian;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.entries.LootItem;
import net.minecraft.world.level.storage.loot.predicates.LootItemRandomChanceCondition;
import net.minecraft.world.level.storage.loot.providers.number.ConstantValue;
import net.minecraftforge.event.LootTableLoadEvent;
import net.minecraftforge.event.entity.living.LivingDropsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Survival acquisition handler for Chord relics, Star Chain Flail, and Overdrive Key.
 *
 * <p>Supports two independent, modpack-configurable channels (in addition to survival crafting):</p>
 * <ul>
 *     <li><b>Exploration &amp; Modded Chests</b>: Automatically injects a weighted Chord loot pool
 *     into vanilla and modded {@code *:chests/*} loot tables (excluding starter/bonus/village chests),
 *     or strictly the 10 core vanilla exploration chests when {@code includeModdedChests = false}.</li>
 *     <li><b>Player-Slain Mob &amp; Boss Drops</b>: Hostile mobs ({@link Enemy}) and bosses
 *     ({@code #forge:bosses} plus vanilla bosses) slain directly by a player roll for a random
 *     Chord relic drop, scaled modestly by Looting.</li>
 * </ul>
 */
public final class ChordLootHandler {
    private static final String POOL_NAME = "chord_relic_chest_pool";
    private static final int RELIC_WEIGHT = 2;
    private static final int FLAIL_WEIGHT = 2;
    private static final int OVERDRIVE_KEY_WEIGHT = 3;

    private static final double MOB_LOOTING_BONUS = 0.003D;
    private static final double BOSS_LOOTING_BONUS = 0.05D;

    private static volatile TagKey<EntityType<?>> forgeBossesTag;

    private static final Set<String> VANILLA_EXPLORATION_CHEST_IDS = Set.of(
            "minecraft:chests/simple_dungeon",
            "minecraft:chests/abandoned_mineshaft",
            "minecraft:chests/desert_pyramid",
            "minecraft:chests/jungle_temple",
            "minecraft:chests/woodland_mansion",
            "minecraft:chests/stronghold_corridor",
            "minecraft:chests/end_city_treasure",
            "minecraft:chests/ancient_city",
            "minecraft:chests/bastion_treasure",
            "minecraft:chests/ruined_portal"
    );

    private static final List<String> EXCLUDED_CHEST_PATH_TOKENS = List.of(
            "spawn_bonus_chest",
            "bonus_chest",
            "village/",
            "/village",
            "starter",
            "empty"
    );

    private ChordLootHandler() {
    }

    /**
     * Pure predicate determining whether a loot table should receive the Chord chest pool.
     */
    public static boolean matchesChestTable(@Nullable ResourceLocation tableId, boolean includeModdedChests) {
        if (tableId == null) {
            return false;
        }
        if (VANILLA_EXPLORATION_CHEST_IDS.contains(tableId.toString())) {
            return true;
        }
        if (!includeModdedChests) {
            return false;
        }
        String path = tableId.getPath();
        if (path == null || path.isEmpty()) {
            return false;
        }
        String lower = path.toLowerCase(Locale.ROOT);
        if (!lower.startsWith("chests/") && !lower.contains("/chests/")) {
            return false;
        }
        for (String excluded : EXCLUDED_CHEST_PATH_TOKENS) {
            if (lower.contains(excluded)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Pure chance calculation for player-slain mob/boss drops, clamped to {@code [0.0, 1.0]}.
     */
    public static double computeMobDropChance(
            boolean isBoss,
            double bossBaseChance,
            double mobBaseChance,
            int lootingLevel) {
        double base = isBoss ? bossBaseChance : mobBaseChance;
        if (base <= 0.0D) {
            return 0.0D;
        }
        int safeLooting = Math.max(0, lootingLevel);
        double bonus = (isBoss ? BOSS_LOOTING_BONUS : MOB_LOOTING_BONUS) * safeLooting;
        return Math.min(1.0D, Math.max(0.0D, base + bonus));
    }

    @SubscribeEvent
    public static void onLootTableLoad(LootTableLoadEvent event) {
        if (!ChordConfig.enableChestLoot()) {
            return;
        }
        if (event == null || event.getTable() == null) {
            return;
        }
        if (!matchesChestTable(event.getName(), ChordConfig.includeModdedChests())) {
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
        Item flail = ChordItems.STAR_CHAIN_FLAIL.get();
        if (flail != null) {
            pool.add(LootItem.lootTableItem(flail).setWeight(FLAIL_WEIGHT));
        }
        Item overdriveKey = ChordItems.OVERDRIVE_KEY.get();
        if (overdriveKey != null) {
            pool.add(LootItem.lootTableItem(overdriveKey).setWeight(OVERDRIVE_KEY_WEIGHT));
        }
        event.getTable().addPool(pool.build());
    }

    @SubscribeEvent
    public static void onLivingDrops(LivingDropsEvent event) {
        if (event == null || !ChordConfig.enableMobDrops()) {
            return;
        }
        LivingEntity victim = event.getEntity();
        if (victim == null || victim.level().isClientSide() || victim instanceof Player) {
            return;
        }
        // Prevent infinite farming from Grave Pact summoned revenants
        if (victim.getPersistentData().getBoolean(ChordRevenantManager.TAG_REVENANT)) {
            return;
        }
        // Require direct player kill to avoid passive grinder exploits
        if (event.getSource() == null || !(event.getSource().getEntity() instanceof Player)) {
            return;
        }

        boolean boss = isBossEntity(victim);
        if (!boss && !(victim instanceof Enemy)) {
            return;
        }

        double chance = computeMobDropChance(
                boss,
                ChordConfig.bossDropChance(),
                ChordConfig.mobDropChance(),
                event.getLootingLevel());
        if (chance <= 0.0D) {
            return;
        }

        RandomSource random = victim.getRandom();
        if (random.nextDouble() >= chance) {
            return;
        }

        Item chosen = rollRandomDropItem(random);
        if (chosen == null) {
            return;
        }

        ItemEntity drop = new ItemEntity(
                victim.level(),
                victim.getX(),
                victim.getY() + 0.35D,
                victim.getZ(),
                new ItemStack(chosen));
        event.getDrops().add(drop);
    }

    private static boolean isBossEntity(LivingEntity entity) {
        if (entity instanceof EnderDragon
                || entity instanceof WitherBoss
                || entity instanceof Warden
                || entity instanceof ElderGuardian) {
            return true;
        }
        TagKey<EntityType<?>> tag = forgeBossesTag;
        if (tag == null) {
            tag = TagKey.create(Registries.ENTITY_TYPE, new ResourceLocation("forge", "bosses"));
            forgeBossesTag = tag;
        }
        return entity.getType().is(tag);
    }

    @Nullable
    private static Item rollRandomDropItem(RandomSource random) {
        List<Item> items = new ArrayList<>();
        List<Integer> weights = new ArrayList<>();
        int totalWeight = 0;

        for (ChordRelicType relic : ChordRelicType.values()) {
            if (!ChordConfig.isRelicEnabled(relic)) {
                continue;
            }
            Item item = ChordItems.relicItem(relic);
            if (item != null) {
                items.add(item);
                weights.add(RELIC_WEIGHT);
                totalWeight += RELIC_WEIGHT;
            }
        }
        Item flail = ChordItems.STAR_CHAIN_FLAIL.get();
        if (flail != null) {
            items.add(flail);
            weights.add(FLAIL_WEIGHT);
            totalWeight += FLAIL_WEIGHT;
        }
        Item overdriveKey = ChordItems.OVERDRIVE_KEY.get();
        if (overdriveKey != null) {
            items.add(overdriveKey);
            weights.add(OVERDRIVE_KEY_WEIGHT);
            totalWeight += OVERDRIVE_KEY_WEIGHT;
        }
        if (totalWeight <= 0) {
            return null;
        }

        int roll = random.nextInt(totalWeight);
        int acc = 0;
        for (int i = 0; i < items.size(); i++) {
            acc += weights.get(i);
            if (roll < acc) {
                return items.get(i);
            }
        }
        return items.get(items.size() - 1);
    }
}

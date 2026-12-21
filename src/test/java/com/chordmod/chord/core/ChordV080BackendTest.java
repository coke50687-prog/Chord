package com.chordmod.chord.core;

import com.chordmod.chord.config.ChordConfig;
import com.chordmod.chord.network.ChordNetwork;
import com.chordmod.chord.network.S2CChordFxPacket;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Predicate;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * Lightweight pure JUnit4 tests for the v0.8.0 "沙暴与恐慑" backend contracts.
 * No Minecraft server/client bootstrap is required.
 */
public class ChordV080BackendTest {
    private static final UUID OWNER_A = UUID.fromString("aaaaaaaa-1111-2222-3333-444444444444");
    private static final UUID OWNER_B = UUID.fromString("bbbbbbbb-1111-2222-3333-444444444444");
    private static final Predicate<ChordRelicType> ALL_ENABLED = relic -> true;

    @Test
    public void fiftyTwoRelicsTagsAndNetworkContractMatchV080() {
        assertEquals(64, ChordRelicType.values().length);
        assertEquals(ChordRelicType.SUNDER_PLUME, ChordRelicType.values()[43]);
        assertEquals(ChordRelicType.SANDMAW_JAWS, ChordRelicType.values()[44]);
        assertEquals(ChordRelicType.QUICKSAND_VORTEX, ChordRelicType.values()[45]);
        assertEquals(ChordRelicType.DREAD_VISAGE, ChordRelicType.values()[46]);
        assertEquals(ChordRelicType.CRIMSON_TETHER, ChordRelicType.values()[47]);
        assertEquals(ChordRelicType.THUNDERCLAP_PALM, ChordRelicType.values()[48]);
        assertEquals(ChordRelicType.GLACIER_SURGE, ChordRelicType.values()[49]);
        assertEquals(ChordRelicType.MAGMA_CRATER, ChordRelicType.values()[50]);

        ChordRelicType jaws = ChordRelicType.SANDMAW_JAWS;
        assertEquals("sandmaw_jaws", jaws.id());
        assertEquals(ChordDomain.ELEMENTAL, jaws.domain());
        assertEquals("sandmaw_jaws", jaws.subBranchId());
        assertEquals(0xE8C268, jaws.primaryColor());
        assertEquals(0xF7EFE0, jaws.secondaryColor());
        assertEquals("颚", jaws.symbol());
        assertFalse(jaws.isBlade());
        assertTrue(jaws.isAirSwingStarter());
        assertFalse(jaws.isDomainKeystone());
        assertTrue(jaws.isAnimal());
        assertTrue(jaws.isDesert());

        ChordRelicType vortex = ChordRelicType.QUICKSAND_VORTEX;
        assertEquals("quicksand_vortex", vortex.id());
        assertEquals(0xD9A243, vortex.primaryColor());
        assertEquals(0x593B16, vortex.secondaryColor());
        assertEquals("沙", vortex.symbol());
        assertFalse(vortex.isBlade());
        assertFalse(vortex.isAnimal());
        assertTrue(vortex.isDesert());

        ChordRelicType visage = ChordRelicType.DREAD_VISAGE;
        assertEquals(ChordDomain.ABYSSAL, visage.domain());
        assertEquals(0x8E3DFF, visage.primaryColor());
        assertEquals(0x220A2E, visage.secondaryColor());
        assertEquals("怖", visage.symbol());
        assertTrue(visage.isBlade());
        assertTrue(visage.isAirSwingStarter());
        assertFalse(visage.isDesert());

        ChordRelicType tether = ChordRelicType.CRIMSON_TETHER;
        assertEquals(ChordDomain.ABYSSAL, tether.domain());
        assertEquals(0xD92647, tether.primaryColor());
        assertEquals(0x2B0914, tether.secondaryColor());
        assertEquals("锁", tether.symbol());
        assertFalse(tether.isBlade());

        ChordRelicType palm = ChordRelicType.THUNDERCLAP_PALM;
        assertEquals(ChordDomain.XIA, palm.domain());
        assertEquals(0xF7F8FC, palm.primaryColor());
        assertEquals(0xFFCF70, palm.secondaryColor());
        assertEquals("掌", palm.symbol());
        assertFalse(palm.isBlade());

        ChordRelicType glacier = ChordRelicType.GLACIER_SURGE;
        assertEquals(ChordDomain.ELEMENTAL, glacier.domain());
        assertEquals(0x72E4FF, glacier.primaryColor());
        assertEquals(0xE8FAFF, glacier.secondaryColor());
        assertEquals("潮", glacier.symbol());
        assertFalse(glacier.isBlade());

        ChordRelicType magma = ChordRelicType.MAGMA_CRATER;
        assertEquals(ChordDomain.ELEMENTAL, magma.domain());
        assertEquals(0xFF6B2B, magma.primaryColor());
        assertEquals(0x1D161A, magma.secondaryColor());
        assertEquals("熔", magma.symbol());
        assertFalse(magma.isBlade());

        int animalCount = 0;
        int desertCount = 0;
        int bladeCount = 0;
        for (ChordRelicType type : ChordRelicType.values()) {
            if (type.isAnimal()) animalCount++;
            if (type.isDesert()) desertCount++;
            if (type.isBlade()) bladeCount++;
            assertNotNull(type.id(), ChordRelicType.byId(type.id()));
        }
        assertEquals(7, animalCount);
        assertEquals(2, desertCount);
        assertEquals(23, bladeCount);

        assertEquals("2.6.0", ChordNetwork.PROTOCOL_VERSION);
        assertEquals(63, S2CChordFxPacket.FX_SANDMAW_CLAMP);
        assertEquals(64, S2CChordFxPacket.FX_SANDMAW_ERUPT);
        assertEquals(65, S2CChordFxPacket.FX_QUICKSAND_VORTEX);
        assertEquals(66, S2CChordFxPacket.FX_DREAD_VISAGE);
        assertEquals(67, S2CChordFxPacket.FX_FEAR_MARK);
        assertEquals(68, S2CChordFxPacket.FX_CRIMSON_TETHER_LINK);
        assertEquals(69, S2CChordFxPacket.FX_CRIMSON_TETHER_SLAM);
        assertEquals(70, S2CChordFxPacket.FX_THUNDERCLAP_PALM);
        assertEquals(71, S2CChordFxPacket.FX_PALM_IMPACT);
        assertEquals(72, S2CChordFxPacket.FX_GLACIER_SURGE);
        assertEquals(73, S2CChordFxPacket.FX_MAGMA_CRATER);
    }

    @Test
    public void fearAndSilenceImmunityAndCreeperDefuseLogic() {
        // Per-target control immunity window.
        assertFalse(ChordControlManager.canApplyControl(100L, 120L, false));
        assertTrue(ChordControlManager.canApplyControl(120L, 120L, false));
        assertFalse(ChordControlManager.canApplyControl(200L, 0L, true));
        assertTrue(ChordControlManager.isBossOrSealImmune(null));
        assertTrue(ChordControlManager.isControlImmune(null));

        // Boss degradation: bosses always resolve to debuff+mark, never displacement/fear chase.
        assertFalse(ChordControlManager.canApplyControl(Long.MAX_VALUE, Long.MIN_VALUE, true));
        assertEquals(ChordControlManager.FearMode.BOSS_DEBUFF_MARK,
                ChordControlManager.resolveFearMode(50L, 0L, true));
        assertEquals(ChordControlManager.FearMode.FEAR_CHASE,
                ChordControlManager.resolveFearMode(50L, 50L, false));
        assertEquals(ChordControlManager.FearMode.IMMUNE,
                ChordControlManager.resolveFearMode(50L, 51L, false));

        // Flee point is horizontal and exactly the configured distance away from the fear origin.
        Vec3 entity = new Vec3(2.0D, 64.0D, 0.0D);
        Vec3 origin = new Vec3(0.0D, 64.0D, 0.0D);
        Vec3 flee = ChordControlManager.computeFleePoint(entity, origin, 8.0D);
        assertEquals(10.0D, flee.x, 1.0E-6D);
        assertEquals(64.0D, flee.y, 1.0E-6D);
        assertEquals(0.0D, flee.z, 1.0E-6D);
        // Zero horizontal delta still yields a deterministic non-empty flee direction.
        Vec3 samePos = ChordControlManager.computeFleePoint(origin, origin, 8.0D);
        assertEquals(8.0D, Math.sqrt(samePos.distanceToSqr(origin)), 1.0E-6D);

        // White-list silence classification.
        assertEquals(ChordControlManager.SilenceTargetKind.NONE,
                ChordControlManager.classifySilenceTarget(false, false, false, false));
        assertEquals(ChordControlManager.SilenceTargetKind.CREEPER,
                ChordControlManager.classifySilenceTarget(true, true, true));
        assertEquals(ChordControlManager.SilenceTargetKind.SPELLCASTER,
                ChordControlManager.classifySilenceTarget(false, true, true));
        assertEquals(ChordControlManager.SilenceTargetKind.RANGED_ITEM_USER,
                ChordControlManager.classifySilenceTarget(false, true, false));
        assertEquals(ChordControlManager.SilenceTargetKind.GENERIC_HOSTILE,
                ChordControlManager.classifySilenceTarget(false, false, false));

        // Already ignited / swelling Creepers are defused while silenced, never while unsilenced.
        assertTrue(ChordControlManager.shouldDefuseCreeper(true, true, 0));
        assertTrue(ChordControlManager.shouldDefuseCreeper(true, false, 1));
        assertFalse(ChordControlManager.shouldDefuseCreeper(false, true, 1));
        assertFalse(ChordControlManager.shouldDefuseCreeper(true, false, -1));
        assertEquals(-1, ChordControlManager.resolveCreeperSwellDir(true, 1));
        assertEquals(-1, ChordControlManager.resolveCreeperSwellDir(true, 0));
        assertEquals(1, ChordControlManager.resolveCreeperSwellDir(false, 1));

        assertEquals(80, ChordConfig.dreadVisageFearDurationTicks());
        assertEquals(160, ChordConfig.dreadVisageFearImmunityTicks());
        assertEquals(50, ChordConfig.thunderclapPalmSilenceDurationTicks());
        assertEquals(140, ChordConfig.thunderclapPalmSilenceImmunityTicks());
        assertEquals(8.0D, ChordConfig.fearFleeDistance(), 1.0E-6D);
        assertEquals(6, ChordConfig.fearRepathIntervalTicks());
    }

    @Test
    public void thunderclapPalmSweptCollisionSettlesOnceAndTimeoutRelays() {
        Vec3 from = new Vec3(0.0D, 1.0D, 0.0D);
        Vec3 to = new Vec3(4.0D, 1.0D, 0.0D);
        AABB nearMob = new AABB(1.9D, 0.0D, -0.5D, 2.7D, 2.0D, 0.5D);
        AABB farMob = new AABB(3.1D, 0.0D, -0.5D, 3.9D, 2.0D, 0.5D);

        // Nearest entity along the swept segment wins.
        ChordSandstormManager.SweptCollision entityFirst =
                ChordSandstormManager.resolveSweptCollision(from, to, null,
                        List.of(nearMob, farMob));
        assertTrue(entityFirst.hit());
        assertEquals(ChordSandstormManager.SweptHitType.ENTITY, entityFirst.type);
        assertEquals(0, entityFirst.entityIndex);
        assertTrue(entityFirst.t > 0.0D && entityFirst.t < 1.0D);

        // Wall earlier than any mob wins; wall later than mob loses.
        Vec3 earlyWall = new Vec3(1.0D, 1.0D, 0.0D);
        Vec3 lateWall = new Vec3(3.8D, 1.0D, 0.0D);
        ChordSandstormManager.SweptCollision wallFirst =
                ChordSandstormManager.resolveSweptCollision(from, to, earlyWall,
                        List.of(nearMob, farMob));
        assertEquals(ChordSandstormManager.SweptHitType.BLOCK, wallFirst.type);
        assertEquals(wallFirst.t, 0.25D, 1.0E-6D);

        ChordSandstormManager.SweptCollision mobBeforeLateWall =
                ChordSandstormManager.resolveSweptCollision(from, to, lateWall,
                        List.of(nearMob, farMob));
        assertEquals(ChordSandstormManager.SweptHitType.ENTITY, mobBeforeLateWall.type);
        assertEquals(0, mobBeforeLateWall.entityIndex);

        // No obstacle -> no collision, then the flight can settle once at the landing point.
        ChordSandstormManager.SweptCollision miss =
                ChordSandstormManager.resolveSweptCollision(from, to, null, List.of());
        assertFalse(miss.hit());
        assertEquals(ChordSandstormManager.SweptHitType.NONE, miss.type);

        // Single-settlement guard: a second collision callback in the same flight is rejected.
        AtomicBoolean settled = new AtomicBoolean(false);
        assertTrue(ChordSandstormManager.settleOnce(settled));
        assertFalse(ChordSandstormManager.settleOnce(settled));

        // Timeout / near-stopped ground landing ends the flight so the dispatcher gets one advance.
        assertTrue(ChordSandstormManager.shouldFinishSlapFlight(0, 0.5D, false));
        assertTrue(ChordSandstormManager.shouldFinishSlapFlight(5, 0.001D, true));
        assertFalse(ChordSandstormManager.shouldFinishSlapFlight(5, 0.25D, true));
        assertFalse(ChordSandstormManager.shouldFinishSlapFlight(5, 0.001D, false));

        assertEquals(14, ChordConfig.thunderclapPalmFlightTicks());
        assertEquals(30, ChordConfig.thunderclapPalmImpactStunTicks());
        assertEquals(10, ChordConfig.thunderclapPalmChainBudget());
    }

    @Test
    public void quicksandVortexSinglePerPlayerPullLimitsAndFallDistancePreserved() {
        ChordSandstormManager.VortexEntry first = new ChordSandstormManager.VortexEntry(
                1, OWNER_A, null, Vec3.ZERO, 5.5D, 100, 12, 24, null, 1.0F, 6.0F);
        ChordSandstormManager.VortexEntry second = new ChordSandstormManager.VortexEntry(
                2, OWNER_A, null, Vec3.ZERO, 5.5D, 100, 12, 24, null, 1.0F, 6.0F);
        ChordSandstormManager.VortexEntry otherPlayer = new ChordSandstormManager.VortexEntry(
                3, OWNER_B, null, Vec3.ZERO, 5.5D, 100, 12, 24, null, 1.0F, 6.0F);
        java.util.Map<UUID, ChordSandstormManager.VortexEntry> map =
                new java.util.LinkedHashMap<>();

        assertNull(ChordSandstormManager.replacePlayerVortex(map, OWNER_A, first));
        assertTrue(first.active);
        assertEquals(1, map.size());
        // New pit for the same player immediately invalidates and replaces the old pit.
        assertEquals(first, ChordSandstormManager.replacePlayerVortex(map, OWNER_A, second));
        assertFalse(first.active);
        assertTrue(second.active);
        assertEquals(1, map.size());
        assertEquals(second, map.get(OWNER_A));
        // Other players have independent one-pit slots.
        assertNull(ChordSandstormManager.replacePlayerVortex(map, OWNER_B, otherPlayer));
        assertEquals(2, map.size());
        assertTrue(second.active);
        assertTrue(otherPlayer.active);
        assertEquals(second, ChordSandstormManager.replacePlayerVortex(map, OWNER_A, null));
        assertFalse(second.active);
        assertEquals(1, map.size());

        // Pull velocity is clamped horizontally and vertically even with huge inputs.
        Vec3 clamped = ChordSandstormManager.clampPullVelocity(
                new Vec3(4.0D, 3.0D, 4.0D), new Vec3(9.0D, 9.0D, 9.0D),
                0.32D, 0.32D, true, false);
        double horizontal = Math.sqrt(clamped.x * clamped.x + clamped.z * clamped.z);
        assertTrue(horizontal <= 0.32D + 1.0E-6D);
        assertTrue(clamped.y <= 0.0D + 1.0E-6D);
        assertTrue(Math.abs(clamped.y) <= 0.32D + 1.0E-6D);

        // Flying mobs get a gentle clamped downward bias, never extreme downward velocity.
        Vec3 flying = ChordSandstormManager.clampPullVelocity(
                Vec3.ZERO, new Vec3(0.05D, 0.0D, 0.0D), 0.32D, 0.12D, true, true);
        assertTrue(flying.y < 0.0D);
        assertTrue(flying.y >= -0.12D - 1.0E-6D);

        // Vortex pull preserves fallDistance instead of repeatedly clearing it to zero.
        double fallDistance = 7.25D;
        ChordSandstormManager.VortexPullResult result = ChordSandstormManager.computeVortexPull(
                new Vec3(0.0D, 0.4D, 0.0D), new Vec3(4.0D, 64.0D, 0.0D),
                Vec3.ZERO, fallDistance, 0.32D, 0.32D, 0.085D, true, false);
        assertEquals(fallDistance, result.fallDistance, 0.0D);
        double resultHorizontal = Math.sqrt(result.velocity.x * result.velocity.x
                + result.velocity.z * result.velocity.z);
        assertTrue(resultHorizontal <= 0.32D + 1.0E-6D);
        assertTrue(result.velocity.y <= 0.0D);
        assertTrue(result.velocity.x < 0.0D);

        assertEquals(5.5D, ChordConfig.quicksandVortexRadius(), 1.0E-6D);
        assertEquals(100, ChordConfig.quicksandVortexDurationTicks());
        assertEquals(12, ChordConfig.quicksandVortexPulseIntervalTicks());
        assertEquals(24, ChordConfig.quicksandVortexFxIntervalTicks());
        assertEquals(12, ChordConfig.quicksandVortexChainBudget());
        assertEquals(10, ChordConfig.quicksandVortexMaxDispatches());
    }

    @Test
    public void sandstormTetherPalmUseTicketsValidateSourceAndSharedRootBudget() throws Exception {
        List<ChordRelicType> chain = List.of(
                ChordRelicType.SANDMAW_JAWS,
                ChordRelicType.QUICKSAND_VORTEX,
                ChordRelicType.DREAD_VISAGE,
                ChordRelicType.CRIMSON_TETHER,
                ChordRelicType.THUNDERCLAP_PALM,
                ChordRelicType.GLACIER_SURGE,
                ChordRelicType.MAGMA_CRATER);
        for (int slot = 0; slot < chain.size(); slot++) {
            ChordRelicType source = chain.get(slot);
            ChordChainTicket ticket = ChordChainDispatcher.issueFromChain(
                    OWNER_A, null, chain, slot, 0, 500L + slot, 12,
                    1.0F, 1.0F, 6.0F, 1.0F, 1.0F,
                    source.primaryColor(), source.domain().ordinal(),
                    true, true, false);
            assertNotNull(ticket);
            assertEquals(slot, ticket.sourceIndex());
            assertEquals(slot + 1, ticket.nextIndex());
            assertTrue(source.id(), ticket.rootBudget().remainingBranches() > 0);
            assertTrue(source.id(), ChordChainDispatcher.validateSource(
                    ticket, chain, ChordConfig::isRelicEnabled));
            List<ChordRelicType> swappedSource = new java.util.ArrayList<>(chain);
            swappedSource.set(slot, ChordRelicType.SUNDER_PLUME);
            assertFalse(source.id(), ChordChainDispatcher.validateSource(
                    ticket, swappedSource, ChordConfig::isRelicEnabled));
            if (slot + 1 < chain.size()) {
                List<ChordRelicType> swappedSuffix = new java.util.ArrayList<>(chain);
                swappedSuffix.set(slot + 1, ChordRelicType.FURY_HIVE);
                assertTrue(source.id(), ChordChainDispatcher.resolveValidSuffix(
                        ticket, swappedSuffix, ChordConfig::isRelicEnabled).isEmpty());
            }
        }

        // Shared root budget: two async legs draw from the same root allowance and never exceed it.
        ChordChainTicket shared = ChordChainDispatcher.issueFromChain(
                OWNER_A, null, chain, 1, 0, 700L, 12,
                1.0F, 1.0F, 6.0F, 1.0F, 1.0F,
                ChordRelicType.QUICKSAND_VORTEX.primaryColor(),
                ChordRelicType.QUICKSAND_VORTEX.domain().ordinal(),
                true, true, false);
        ChordChainTicket.RootBudget budget = shared.rootBudget();
        assertEquals(12, budget.remainingBranches());
        assertEquals(4, budget.reserve(4));
        assertEquals(4, budget.reserve(4));
        assertEquals(4, budget.reserve(4));
        assertEquals(0, budget.reserve(4));
        assertEquals(0, budget.remainingBranches());

        // Tether collision multiplier grows with target count.
        assertEquals(1.0D, ChordSandstormManager.computeTetherCollisionMultiplier(1, 0.35D), 1.0E-6D);
        assertEquals(1.35D, ChordSandstormManager.computeTetherCollisionMultiplier(2, 0.35D), 1.0E-6D);
        assertEquals(2.05D, ChordSandstormManager.computeTetherCollisionMultiplier(4, 0.35D), 1.0E-6D);

        assertEquals(9.0D, ChordConfig.crimsonTetherRadius(), 1.0E-6D);
        assertEquals(4, ChordConfig.crimsonTetherMaxTargets());
        assertEquals(14, ChordConfig.crimsonTetherDelayTicks());
        assertEquals(12, ChordConfig.crimsonTetherChainBudget());
        assertEquals(0.35D, ChordConfig.crimsonTetherCollisionBonusPerExtra(), 1.0E-6D);

        // New primitives must never recover slots via indexOf.
        for (String fileName : List.of("ChordControlManager.java",
                "ChordSandstormManager.java")) {
            String source = Files.readString(
                    Path.of("src/main/java/com/chordmod/chord/core", fileName),
                    StandardCharsets.UTF_8);
            assertFalse(fileName, source.contains("indexOf"));
            assertFalse(fileName, source.contains("lastIndexOf"));
        }
        String sandstormSource = Files.readString(
                Path.of("src/main/java/com/chordmod/chord/core/ChordSandstormManager.java"),
                StandardCharsets.UTF_8);
        assertTrue(sandstormSource.contains("ChordChainDispatcher.validateSource"));
        assertTrue(sandstormSource.contains("ChordChainDispatcher.advance"));
        assertTrue(Files.exists(Path.of("src/main/resources/data/chord/tags/items/desert.json")));
        String desertTag = Files.readString(
                Path.of("src/main/resources/data/chord/tags/items/desert.json"),
                StandardCharsets.UTF_8);
        assertTrue(desertTag.contains("chord:sandmaw_jaws"));
        assertTrue(desertTag.contains("chord:quicksand_vortex"));
        String bladeTag = Files.readString(
                Path.of("src/main/resources/data/chord/tags/items/blade.json"),
                StandardCharsets.UTF_8);
        assertFalse(bladeTag.contains("chord:sandmaw_jaws"));
        assertTrue(bladeTag.contains("chord:dread_visage"));
        String animalTag = Files.readString(
                Path.of("src/main/resources/data/chord/tags/items/animal.json"),
                StandardCharsets.UTF_8);
        assertTrue(animalTag.contains("chord:sandmaw_jaws"));
        for (ChordRelicType relic : List.of(
                ChordRelicType.SANDMAW_JAWS, ChordRelicType.QUICKSAND_VORTEX,
                ChordRelicType.DREAD_VISAGE, ChordRelicType.CRIMSON_TETHER,
                ChordRelicType.THUNDERCLAP_PALM, ChordRelicType.GLACIER_SURGE,
                ChordRelicType.MAGMA_CRATER)) {
            assertTrue(relic.id(), Files.exists(Path.of(
                    "src/main/resources/data/chord/recipes/" + relic.id() + ".json")));
        }
        // Guard against missing Curios slot tags: every ChordRelicType must be equippable.
        String curiosTag = Files.readString(
                Path.of("src/main/resources/data/curios/tags/items/chord.json"),
                StandardCharsets.UTF_8);
        for (ChordRelicType relic : ChordRelicType.values()) {
            assertTrue("Missing Curios slot tag for " + relic.id(),
                    curiosTag.contains("\"chord:" + relic.id() + "\""));
        }
    }
}

package com.chordmod.chord.core;

import com.chordmod.chord.config.ChordConfig;
import com.chordmod.chord.network.ChordClientBridge;
import com.chordmod.chord.network.ChordNetwork;
import com.chordmod.chord.network.S2CChordBeeSwarmPacket;
import com.chordmod.chord.network.S2CChordFxPacket;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * Lightweight unit tests for the v0.7.0 backend contracts and safety red lines.
 * No Minecraft server/client bootstrap is required.
 */
public class ChordV070BackendTest {

    @Test
    public void domainsAndFortyFiveRelicMetadataMatchContract() {
        assertEquals(7, ChordDomain.values().length);
        ChordDomain abyssal = ChordDomain.ABYSSAL;
        assertEquals(ChordDomain.values()[6], abyssal);
        assertEquals("abyssal", abyssal.id());
        assertEquals(0x9B5CFF, abyssal.primaryColor());
        assertEquals(0x22122E, abyssal.secondaryColor());
        assertEquals("渊", abyssal.symbol());
        assertEquals("chord.domain.abyssal", abyssal.translationKey());

        assertEquals(64, ChordRelicType.values().length);
        assertEquals(ChordRelicType.UMBRAL_QUARTET, ChordRelicType.values()[36]);
        assertEquals(ChordRelicType.SPORE_LANTERN, ChordRelicType.values()[37]);
        assertEquals(ChordRelicType.GRAVE_PACT, ChordRelicType.values()[38]);
        assertEquals(ChordRelicType.ABYSSAL_TENDRIL, ChordRelicType.values()[39]);
        assertEquals(ChordRelicType.CRIMSON_RETURN, ChordRelicType.values()[40]);
        assertEquals(ChordRelicType.NECTAR_STING, ChordRelicType.values()[41]);
        assertEquals(ChordRelicType.FURY_HIVE, ChordRelicType.values()[42]);
        assertEquals(ChordRelicType.SUNDER_PLUME, ChordRelicType.values()[43]);
        assertEquals(ChordRelicType.SANDMAW_JAWS, ChordRelicType.values()[44]);
        assertEquals(ChordRelicType.QUICKSAND_VORTEX, ChordRelicType.values()[45]);
        assertEquals(ChordRelicType.DREAD_VISAGE, ChordRelicType.values()[46]);
        assertEquals(ChordRelicType.CRIMSON_TETHER, ChordRelicType.values()[47]);
        assertEquals(ChordRelicType.THUNDERCLAP_PALM, ChordRelicType.values()[48]);
        assertEquals(ChordRelicType.GLACIER_SURGE, ChordRelicType.values()[49]);
        assertEquals(ChordRelicType.MAGMA_CRATER, ChordRelicType.values()[50]);

        ChordRelicType spore = ChordRelicType.SPORE_LANTERN;
        assertEquals("spore_lantern", spore.id());
        assertEquals(ChordDomain.BOTANIC, spore.domain());
        assertEquals(0x7EF59A, spore.primaryColor());
        assertEquals(0xFFF099, spore.secondaryColor());
        assertEquals("孢", spore.symbol());
        assertFalse(spore.isAnimal());

        ChordRelicType grave = ChordRelicType.GRAVE_PACT;
        assertEquals("grave_pact", grave.id());
        assertEquals(ChordDomain.ABYSSAL, grave.domain());
        assertEquals(0x52E58E, grave.primaryColor());
        assertEquals(0x1A1324, grave.secondaryColor());
        assertEquals("契", grave.symbol());
        assertFalse(grave.isAnimal());

        ChordRelicType tendril = ChordRelicType.ABYSSAL_TENDRIL;
        assertEquals(ChordDomain.ABYSSAL, tendril.domain());
        assertEquals(0x3AD9B0, tendril.primaryColor());
        assertEquals(0x2A143D, tendril.secondaryColor());
        assertEquals("渊", tendril.symbol());
        assertTrue(tendril.isAnimal());

        ChordRelicType bat = ChordRelicType.CRIMSON_RETURN;
        assertEquals(ChordDomain.ABYSSAL, bat.domain());
        assertEquals(0xE63B5B, bat.primaryColor());
        assertEquals(0x1E121B, bat.secondaryColor());
        assertEquals("蝠", bat.symbol());
        assertTrue(bat.isAnimal());

        ChordRelicType nectar = ChordRelicType.NECTAR_STING;
        assertEquals(ChordDomain.BOTANIC, nectar.domain());
        assertEquals(0xFFD84D, nectar.primaryColor());
        assertEquals(0x453014, nectar.secondaryColor());
        assertEquals("针", nectar.symbol());
        assertTrue(nectar.isAnimal());

        ChordRelicType hive = ChordRelicType.FURY_HIVE;
        assertEquals(ChordDomain.BOTANIC, hive.domain());
        assertEquals(0xFF9F2E, hive.primaryColor());
        assertEquals(0xD93030, hive.secondaryColor());
        assertEquals("巢", hive.symbol());
        assertTrue(hive.isAnimal());

        ChordRelicType plume = ChordRelicType.SUNDER_PLUME;
        assertEquals(ChordDomain.RADIANT, plume.domain());
        assertEquals(0xFFF3C8, plume.primaryColor());
        assertEquals(0xA8E0FF, plume.secondaryColor());
        assertEquals("翎", plume.symbol());
        assertTrue(plume.isAnimal());

        int animalCount = 0;
        for (ChordRelicType type : ChordRelicType.values()) {
            if (type.isAnimal()) {
                animalCount++;
            }
        }
        assertEquals(7, animalCount);

        for (ChordRelicType type : List.of(spore, grave, tendril, bat, nectar, hive, plume)) {
            assertFalse(type.isBlade());
            assertFalse(type.isAirSwingStarter());
            assertFalse(type.isDomainKeystone());
            assertNotNull(ChordRelicType.byId(type.id()));
        }
    }

    @Test
    public void networkProtocolFxFiftyOneToSixtyTwoAndBeePacketContract() {
        assertEquals("2.6.0", ChordNetwork.PROTOCOL_VERSION);
        assertEquals(51, S2CChordFxPacket.FX_SPORE_LANTERN_IDLE);
        assertEquals(52, S2CChordFxPacket.FX_SPORE_LANTERN_POP);
        assertEquals(53, S2CChordFxPacket.FX_GRAVE_PACT_CLAW);
        assertEquals(54, S2CChordFxPacket.FX_GRAVE_PACT_RISE);
        assertEquals(55, S2CChordFxPacket.FX_GRAVE_PACT_AURA);
        assertEquals(56, S2CChordFxPacket.FX_ABYSSAL_TENDRIL_IDLE);
        assertEquals(57, S2CChordFxPacket.FX_ABYSSAL_TENDRIL_SLAM);
        assertEquals(58, S2CChordFxPacket.FX_CRIMSON_RETURN_BAT);
        assertEquals(59, S2CChordFxPacket.FX_BEE_SWARM_STING);
        assertEquals(60, S2CChordFxPacket.FX_FURY_HIVE_BURST);
        assertEquals(61, S2CChordFxPacket.FX_SUNDER_PLUME_DIVE);
        assertEquals(62, S2CChordFxPacket.FX_SUNDER_PLUME_MARK);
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

        assertEquals(64, S2CChordBeeSwarmPacket.MAX_BEES);
        List<S2CChordBeeSwarmPacket.BeeSnapshot> many = new ArrayList<>();
        for (int i = 0; i < 90; i++) {
            many.add(new S2CChordBeeSwarmPacket.BeeSnapshot(i, i, i, i, 0.0F, 0.0F, (i & 1) == 0));
        }
        S2CChordBeeSwarmPacket packet = new S2CChordBeeSwarmPacket(many);
        assertEquals(64, packet.bees.size());
        assertEquals(0, packet.bees.get(0).id());
        assertTrue(packet.bees.get(0).angry());
        assertEquals(63, packet.bees.get(63).id());

        assertTrue(new S2CChordBeeSwarmPacket(null).isEmpty());
        assertTrue(S2CChordBeeSwarmPacket.empty().isEmpty());

        AtomicBoolean called = new AtomicBoolean(false);
        ChordClientBridge.setBeeSwarmHandler(p -> called.set(true));
        ChordClientBridge.dispatchBeeSwarm(S2CChordBeeSwarmPacket.empty());
        assertTrue(called.get());
        ChordClientBridge.dispatchBeeSwarm(null);
        ChordClientBridge.setBeeSwarmHandler(null);
    }

    @Test
    public void furyHiveOnlySplitsOnEffectiveNormalStingDeathAndRespectsCap() {
        ChordBeeSwarmManager.RemovalReason sting =
                ChordBeeSwarmManager.RemovalReason.EFFECTIVE_STING;
        assertEquals(2, ChordBeeSwarmManager.computeSplitCount(false, sting, true, 3, 18));
        // Angry bees are generation one and must never split again.
        assertEquals(0, ChordBeeSwarmManager.computeSplitCount(true, sting, true, 3, 18));
        // Timeout / cleanup / unequip / offline / server stop never split.
        for (ChordBeeSwarmManager.RemovalReason reason : List.of(
                ChordBeeSwarmManager.RemovalReason.TIMEOUT,
                ChordBeeSwarmManager.RemovalReason.CLEANUP,
                ChordBeeSwarmManager.RemovalReason.UNEQUIP,
                ChordBeeSwarmManager.RemovalReason.OWNER_OFFLINE,
                ChordBeeSwarmManager.RemovalReason.SERVER_STOP)) {
            assertEquals(reason.name(), 0,
                    ChordBeeSwarmManager.computeSplitCount(false, reason, true, 3, 18));
        }
        // No Fury Hive equipped -> no split.
        assertEquals(0, ChordBeeSwarmManager.computeSplitCount(false, sting, false, 3, 18));
        // Hard 18 cap.
        assertEquals(2, ChordBeeSwarmManager.computeSplitCount(false, sting, true, 16, 18));
        assertEquals(1, ChordBeeSwarmManager.computeSplitCount(false, sting, true, 17, 18));
        assertEquals(0, ChordBeeSwarmManager.computeSplitCount(false, sting, true, 18, 18));
        assertEquals(1, ChordBeeSwarmManager.clampSpawnCount(2, 17, 18));
        assertEquals(0, ChordBeeSwarmManager.clampSpawnCount(2, 18, 18));
        assertTrue(ChordBeeSwarmManager.shouldSplitOnRemoval(sting, false, true));
        assertFalse(ChordBeeSwarmManager.shouldSplitOnRemoval(
                ChordBeeSwarmManager.RemovalReason.CLEANUP, false, true));
        // Passive auto-spawn only triggers when Fury Hive is in slot 0 (primary position).
        assertTrue(ChordBeeSwarmManager.shouldPassiveHiveSpawn(
                List.of(ChordRelicType.FURY_HIVE, ChordRelicType.NECTAR_STING)));
        assertFalse(ChordBeeSwarmManager.shouldPassiveHiveSpawn(
                List.of(ChordRelicType.NECTAR_STING, ChordRelicType.FURY_HIVE)));
        assertFalse(ChordBeeSwarmManager.shouldPassiveHiveSpawn(List.of()));

        // Strictly unidirectional split downstream: never jumps back to an earlier Fury Hive.
        assertEquals(
                List.of(ChordRelicType.NECTAR_STING, ChordRelicType.FURY_HIVE),
                ChordBeeSwarmManager.resolveSplitDownstream(List.of(
                        ChordRelicType.FURY_HIVE, ChordRelicType.NECTAR_STING, ChordRelicType.FURY_HIVE)));
        assertEquals(
                List.of(),
                ChordBeeSwarmManager.resolveSplitDownstream(List.of(ChordRelicType.FURY_HIVE)));
        assertEquals(
                List.of(ChordRelicType.SUNDER_PLUME),
                ChordBeeSwarmManager.resolveSplitDownstream(List.of(ChordRelicType.SUNDER_PLUME)));

        // Strictly unidirectional spore detonation: trailing planted spores never jump back to slot 0.
        List<ChordRelicType> doubleSporeChain = List.of(
                ChordRelicType.SPORE_LANTERN, ChordRelicType.NECTAR_STING,
                ChordRelicType.FURY_HIVE, ChordRelicType.SPORE_LANTERN);
        assertEquals(
                List.of(ChordRelicType.NECTAR_STING, ChordRelicType.FURY_HIVE, ChordRelicType.SPORE_LANTERN),
                ChordEcosystemManager.resolveSporeDetonationDownstream(true, List.of(), doubleSporeChain));
        assertEquals(
                List.of(),
                ChordEcosystemManager.resolveSporeDetonationDownstream(false, List.of(), doubleSporeChain));
        assertEquals(
                List.of(ChordRelicType.SUNDER_PLUME),
                ChordEcosystemManager.resolveSporeDetonationDownstream(
                        false, List.of(ChordRelicType.SUNDER_PLUME),
                        List.of(ChordRelicType.SPORE_LANTERN, ChordRelicType.SPORE_LANTERN, ChordRelicType.SUNDER_PLUME)));
    }

    @Test
    public void sunderPlumeFixedUuidArmorShredAndSingleVulnerability() {
        assertEquals(UUID.fromString("a7c6d0f2-3b4e-5a6f-8c9d-0e1f2a3b4c5d"),
                ChordSunderManager.ARMOR_SHRED_UUID);
        assertEquals(-0.40D, ChordSunderManager.armorShredAmount(), 1.0E-6D);
        assertEquals(0.40D, ChordConfig.sunderPlumeArmorShred(), 1.0E-6D);
        assertEquals(0.20D, ChordConfig.sunderPlumeVulnerabilityBonus(), 1.0E-6D);
        assertEquals(1.20D, ChordConfig.sunderPlumeVulnerabilityMultiplier(), 1.0E-6D);
        assertEquals(80, ChordConfig.sunderPlumeMarkDurationTicks());

        assertEquals(120.0F,
                ChordSunderManager.amplifyVulnerableDamage(100.0F, true, false), 1.0E-4F);
        // Same event instance can only be amplified once.
        assertEquals(120.0F,
                ChordSunderManager.amplifyVulnerableDamage(120.0F, true, true), 1.0E-4F);
        assertEquals(100.0F,
                ChordSunderManager.amplifyVulnerableDamage(100.0F, false, false), 1.0E-4F);
        assertNotNull(ChordSunderManager.createArmorShredModifier());
        assertTrue(ChordSunderManager.isMarkActive(100L, 99L));
        assertFalse(ChordSunderManager.isMarkActive(100L, 100L));
    }

    @Test
    public void gravePactSafetyWhitelistAndSessionExpiryGate() {
        assertFalse(ChordConfig.gravePactAllowModMobs());
        assertEquals(4, ChordConfig.gravePactMaxServantsPerPlayer());
        assertEquals(18, ChordConfig.beeSwarmMaxPerPlayer());
        assertEquals(0.5D, ChordConfig.gravePactServantChainScale(), 1.0E-6D);
        assertEquals(4.0D, ChordConfig.gravePactInfectPerHit(), 1.0E-6D);
        assertEquals(24.0D, ChordConfig.gravePactOverflowThreshold(), 1.0E-6D);

        // Strategy A default: vanilla whitelist passes, unknown mod mob is rejected.
        assertTrue(ChordRevenantManager.canSameTypeRevive(
                true, false, false, false, false, false, true, false));
        assertFalse(ChordRevenantManager.canSameTypeRevive(
                false, false, false, false, false, false, true, false));
        // Explicit opt-in allows a standard non-blacklisted mob.
        assertTrue(ChordRevenantManager.canSameTypeRevive(
                false, false, false, false, false, false, true, true));
        // High-risk, boss, seal-immune, multipart, passenger and non-Mob are always rejected.
        assertFalse(ChordRevenantManager.canSameTypeRevive(
                false, true, false, false, false, false, true, true));
        assertFalse(ChordRevenantManager.canSameTypeRevive(
                true, false, true, false, false, false, true, true));
        assertFalse(ChordRevenantManager.canSameTypeRevive(
                true, false, false, true, false, false, true, true));
        assertFalse(ChordRevenantManager.canSameTypeRevive(
                true, false, false, false, true, false, true, true));
        assertFalse(ChordRevenantManager.canSameTypeRevive(
                true, false, false, false, false, true, true, true));
        assertFalse(ChordRevenantManager.canSameTypeRevive(
                true, false, false, false, false, false, false, true));

        assertEquals(0, ChordRevenantManager.tierForHealth(20.0F));
        assertEquals(1, ChordRevenantManager.tierForHealth(30.0F));
        assertEquals(1, ChordRevenantManager.tierForHealth(100.0F));
        assertEquals(2, ChordRevenantManager.tierForHealth(101.0F));
        assertEquals(0.85F, ChordRevenantManager.scaleForTier(0), 1.0E-6F);
        assertEquals(1.65F, ChordRevenantManager.scaleForTier(2), 1.0E-6F);
        assertEquals(1.0F, ChordRevenantManager.riseScaleForTier(0), 1.0E-6F);
        assertEquals(1.6F, ChordRevenantManager.riseScaleForTier(2), 1.0E-6F);

        UUID current = ChordRevenantManager.getServerSessionId();
        String stored = current.toString();
        assertNotNull(current);
        assertTrue(ChordRevenantManager.isSessionValid(stored, current));
        assertFalse(ChordRevenantManager.isSessionValid(UUID.randomUUID().toString(), current));
        assertFalse(ChordRevenantManager.isSessionValid(null, current));
        assertFalse(ChordRevenantManager.isSessionValid("", current));
        assertTrue(ChordRevenantManager.shouldDiscardStaleRevenant(
                true, UUID.randomUUID().toString(), current));
        assertFalse(ChordRevenantManager.shouldDiscardStaleRevenant(true, stored, current));
        assertFalse(ChordRevenantManager.shouldDiscardStaleRevenant(false, "stale", current));
        assertNull(ChordRelicType.byId("not_a_relic"));
    }
}

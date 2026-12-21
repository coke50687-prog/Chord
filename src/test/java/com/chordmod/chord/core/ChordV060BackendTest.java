package com.chordmod.chord.core;

import com.chordmod.chord.config.ChordConfig;
import com.chordmod.chord.network.ChordNetwork;
import com.chordmod.chord.network.S2CChordFxPacket;
import com.chordmod.chord.network.S2CChordHudStatePacket;
import org.junit.Test;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * Lightweight unit tests for the v0.6.0 backend contract and safety rules.
 * No Minecraft server/client bootstrap is required.
 */
public class ChordV060BackendTest {

    @Test
    public void relicMetadataAndBladeTagsMatchContract() {
        // v0.8.0 appends more relics after the stable v0.6.0 ordinals (38 -> 45 -> 52).
        assertTrue(ChordRelicType.values().length >= 45);

        // v1.0.0 removes SKY_FRACTURE, shifting later ordinals down by one.
        assertEquals(ChordRelicType.ETHEREAL_BLADES, ChordRelicType.values()[28]);
        assertEquals(ChordRelicType.SEVERED_COURT, ChordRelicType.values()[29]);
        assertEquals(ChordRelicType.UMBRAL_QUARTET, ChordRelicType.values()[36]);

        assertTrue(ChordRelicType.INK_SLASH.isBlade());
        assertTrue(ChordRelicType.INK_SLASH.isAirSwingStarter());
        assertTrue(ChordRelicType.CRESCENT_BLADE.isBlade());
        assertTrue(ChordRelicType.CRESCENT_BLADE.isAirSwingStarter());
        assertTrue(ChordRelicType.DIMENSION_CUT.isBlade());
        assertFalse(ChordRelicType.DIMENSION_CUT.isAirSwingStarter());
        assertTrue(ChordRelicType.MYRIAD_SWORDS.isBlade());
        assertTrue(ChordRelicType.ETHEREAL_BLADES.isBlade());
        assertTrue(ChordRelicType.JUDGMENT_SWORD.isBlade());

        ChordRelicType severed = ChordRelicType.SEVERED_COURT;
        assertEquals("severed_court", severed.id());
        assertEquals(ChordDomain.XIA, severed.domain());
        assertEquals(0xD93848, severed.primaryColor());
        assertEquals(0x1A151D, severed.secondaryColor());
        assertEquals("庭", severed.symbol());
        assertFalse(severed.isBlade());
        assertTrue(severed.isAirSwingStarter());
        assertTrue(severed.isDomainKeystone());
        assertTrue(severed.tags().contains("domain_keystone"));
        assertTrue(severed.tags().contains("blade_leader"));

        ChordRelicType spindle = ChordRelicType.HOLLOW_SPINDLE;
        assertEquals("hollow_spindle", spindle.id());
        assertEquals(0x9E5BFF, spindle.primaryColor());
        assertEquals(0xFF4D7A, spindle.secondaryColor());
        assertEquals("纺", spindle.symbol());
        assertFalse(spindle.isBlade());
        assertFalse(spindle.isAirSwingStarter());
        assertFalse(spindle.isDomainKeystone());

        ChordRelicType[] newBlades = {
                ChordRelicType.RIME_CLEAVE, ChordRelicType.CRIMSON_BRAND,
                ChordRelicType.VERDANT_GALE, ChordRelicType.STARLIGHT_FLURRY,
                ChordRelicType.CHROMA_SABER, ChordRelicType.UMBRAL_QUARTET
        };
        for (ChordRelicType blade : newBlades) {
            assertTrue(blade.id(), blade.isBlade());
            assertTrue(blade.id(), blade.isAirSwingStarter());
            assertFalse(blade.id(), blade.isDomainKeystone());
            assertTrue(blade.tags().contains("blade"));
        }

        int bladeCount = 0;
        for (ChordRelicType type : ChordRelicType.values()) {
            if (type.isBlade()) {
                bladeCount++;
            }
        }
        assertTrue(bladeCount >= 13);
    }

    @Test
    public void overdriveDefaultMaxChargeIsSix() {
        assertEquals(6, ChordConfig.maxCharge());
        assertEquals(6, ChordConfig.overdriveMaxCharge());
        assertEquals(1, ChordConfig.chargePerActiveHit());
        // Safety defaults pinned by the task contract.
        assertEquals(8, ChordConfig.spindleMaxStacks());
        assertEquals(60, ChordConfig.spindleDurationTicks());
        assertEquals(6, ChordConfig.spindleDerivedGainIntervalTicks());
        assertEquals(3, ChordConfig.spindleMaxGainPerRootAttack());
        assertEquals(0.28D, ChordConfig.severedCourtDamageMultiplier(), 1.0E-6D);
        assertEquals(1.65D, ChordConfig.crimsonBrandBonusMultiplier(), 1.0E-6D);
    }

    @Test
    public void spindleCapsAtEightLayersAndThreePerRootAttackAndFiresOnce() {
        // Direct active hit +2
        assertEquals(2, ChordSpindleManager.computeLayerGain(1, 2, 0, 3, 8));
        // Same rootAttackId already contributed 2 -> only 1 more allowed
        assertEquals(1, ChordSpindleManager.computeLayerGain(3, 1, 2, 3, 8));
        // Same rootAttackId at cap 3 -> zero
        assertEquals(0, ChordSpindleManager.computeLayerGain(3, 1, 3, 3, 8));
        // Layer cap 8 clamps the gain
        assertEquals(1, ChordSpindleManager.computeLayerGain(7, 2, 0, 3, 8));
        assertEquals(0, ChordSpindleManager.computeLayerGain(8, 2, 0, 3, 8));

        // Derived gain interval is at most once per 6 ticks.
        assertFalse(ChordSpindleManager.isDerivedGainReady(100L, 95L, 6));
        assertTrue(ChordSpindleManager.isDerivedGainReady(101L, 95L, 6));

        // Full-stack immediate release and 3.0s expiry share the same atomic one-shot guard.
        AtomicBoolean fired = new AtomicBoolean(false);
        assertTrue(ChordSpindleManager.tryMarkFired(fired));
        assertFalse(ChordSpindleManager.tryMarkFired(fired));
    }

    @Test
    public void severedCourtRoundRobinAndNoRechargeRules() {
        List<ChordRelicType> chain = List.of(
                ChordRelicType.INK_SLASH,
                ChordRelicType.METRONOME,
                ChordRelicType.CRIMSON_BRAND,
                ChordRelicType.HOLLOW_SPINDLE,
                ChordRelicType.RIME_CLEAVE,
                ChordRelicType.SEVERED_COURT
        );
        assertEquals(ChordRelicType.INK_SLASH,
                ChordOverdriveManager.pickRoundRobinBlade(chain, 0));
        assertEquals(ChordRelicType.CRIMSON_BRAND,
                ChordOverdriveManager.pickRoundRobinBlade(chain, 1));
        assertEquals(ChordRelicType.RIME_CLEAVE,
                ChordOverdriveManager.pickRoundRobinBlade(chain, 2));
        assertEquals(ChordRelicType.INK_SLASH,
                ChordOverdriveManager.pickRoundRobinBlade(chain, 3));
        assertNull(ChordOverdriveManager.pickRoundRobinBlade(
                List.of(ChordRelicType.METRONOME, ChordRelicType.SEVERED_COURT,
                        ChordRelicType.HOLLOW_SPINDLE), 0));

        // Overdrive only from active hit / air-swing first real hit.
        assertTrue(ChordSpindleManager.allowsOverdriveCharge(
                ChordPipelineEngine.TriggerSource.ACTIVE_HIT, false));
        assertTrue(ChordSpindleManager.allowsOverdriveCharge(
                ChordPipelineEngine.TriggerSource.AIR_SWING, false));
        assertFalse(ChordSpindleManager.allowsOverdriveCharge(
                ChordPipelineEngine.TriggerSource.METRONOME, false));
        assertFalse(ChordSpindleManager.allowsOverdriveCharge(
                ChordPipelineEngine.TriggerSource.DOMAIN_RESONANCE, false));
        assertFalse(ChordSpindleManager.allowsOverdriveCharge(
                ChordPipelineEngine.TriggerSource.ACTIVE_HIT, true));

        // Domain auto slash never feeds the Hollow Spindle.
        assertFalse(ChordSpindleManager.isChargeSourceAllowed(
                ChordPipelineEngine.TriggerSource.DOMAIN_RESONANCE, false));
        assertFalse(ChordSpindleManager.isChargeSourceAllowed(
                ChordPipelineEngine.TriggerSource.ACTIVE_HIT, true));
        assertTrue(ChordSpindleManager.isChargeSourceAllowed(
                ChordPipelineEngine.TriggerSource.ACTIVE_HIT, false));
        assertTrue(ChordSpindleManager.isChargeSourceAllowed(
                ChordPipelineEngine.TriggerSource.AIR_SWING, false));
    }

    @Test
    public void networkV21ContractAndHudCompatibility() {
        // v0.10.0 bumps the frozen network protocol to 2.6.0 (legacy FX ids 40..50 unchanged).
        assertEquals("2.6.0", ChordNetwork.PROTOCOL_VERSION);
        assertEquals(40, S2CChordFxPacket.FX_SEVERED_COURT_DOMAIN);
        assertEquals(41, S2CChordFxPacket.FX_SEVERED_COURT_SLASH);
        assertEquals(42, S2CChordFxPacket.FX_HOLLOW_SPINDLE_ORB);
        assertEquals(43, S2CChordFxPacket.FX_HOLLOW_SPINDLE_BEAM);
        assertEquals(44, S2CChordFxPacket.FX_RIME_CLEAVE);
        assertEquals(45, S2CChordFxPacket.FX_CRIMSON_BRAND_SLASH);
        assertEquals(46, S2CChordFxPacket.FX_CRIMSON_BRAND_BURST);
        assertEquals(47, S2CChordFxPacket.FX_VERDANT_GALE);
        assertEquals(48, S2CChordFxPacket.FX_STARLIGHT_FLURRY);
        assertEquals(49, S2CChordFxPacket.FX_CHROMA_SABER);
        assertEquals(50, S2CChordFxPacket.FX_UMBRAL_QUARTET);

        S2CChordHudStatePacket legacy = new S2CChordHudStatePacket(true, 0.5F, false, 0, 100);
        assertTrue(legacy.unlocked);
        assertEquals(0.5F, legacy.chargeRatio, 1.0E-6F);
        assertEquals(6, legacy.maxCharge);
        assertEquals((byte) -1, legacy.activeDomainOrdinal);

        S2CChordHudStatePacket domain = new S2CChordHudStatePacket(
                true, 1.0F, true, 80, 100, 6,
                (byte) ChordRelicType.SEVERED_COURT.ordinal());
        assertEquals(6, domain.maxCharge);
        assertEquals((byte) ChordRelicType.SEVERED_COURT.ordinal(), domain.activeDomainOrdinal);
        assertNotNull(domain);
    }
}

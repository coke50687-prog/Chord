package com.chordmod.chord;

import com.chordmod.chord.config.ChordConfig;
import com.chordmod.chord.core.ChordChainDispatcher;
import com.chordmod.chord.core.ChordChainTicket;
import com.chordmod.chord.core.ChordDomain;
import com.chordmod.chord.core.ChordRelicType;
import com.chordmod.chord.core.ChordTieredBladeManager;
import com.chordmod.chord.network.ChordNetwork;
import com.chordmod.chord.network.S2CChordFxPacket;
import net.minecraft.world.phys.Vec3;
import org.junit.Before;
import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * Pure JUnit4 tests for the v0.8.1 tiered #blade greatsword backend contracts.
 * No Minecraft server/client bootstrap is required.
 */
public class ChordV081BackendTest {
    private static final UUID OWNER_A = UUID.fromString("c0810000-1111-2222-3333-444444444444");
    private static final UUID TARGET_A = UUID.fromString("c0810000-aaaa-bbbb-cccc-000000000001");
    private static final UUID TARGET_B = UUID.fromString("c0810000-aaaa-bbbb-cccc-000000000002");

    @Before
    public void setUp() {
        ChordTieredBladeManager.clearRuntimeState();
    }

    @Test
    public void fiftyFiveRelicsTagsRecipesAndV081ContractMatch() throws Exception {
        assertEquals(64, ChordRelicType.values().length);
        assertEquals(ChordRelicType.BREAKER_CLEAVE, ChordRelicType.values()[51]);
        assertEquals(ChordRelicType.EXCALIBUR_ARC, ChordRelicType.values()[52]);
        assertEquals(ChordRelicType.TRUE_UMBRAL_DISC, ChordRelicType.values()[53]);

        assertNewBlade(ChordRelicType.BREAKER_CLEAVE, "breaker_cleave",
                ChordDomain.ELEMENTAL, "breaker", 0xEEF6FF, "劈");
        assertNewBlade(ChordRelicType.EXCALIBUR_ARC, "excalibur_arc",
                ChordDomain.RADIANT, "excalibur", 0xFFE48A, "圣");
        assertNewBlade(ChordRelicType.TRUE_UMBRAL_DISC, "true_umbral_disc",
                ChordDomain.CELESTIAL, "true_umbral", 0x45F2A8, "轮");

        int bladeCount = 0;
        for (ChordRelicType type : ChordRelicType.values()) {
            if (type.isBlade()) {
                bladeCount++;
            }
            assertNotNull(type.id(), ChordRelicType.byId(type.id()));
        }
        assertEquals(23, bladeCount);

        assertEquals("2.6.0", ChordNetwork.PROTOCOL_VERSION);
        assertEquals(74, S2CChordFxPacket.FX_BREAKER_CLEAVE_DROP);
        assertEquals(75, S2CChordFxPacket.FX_BREAKER_CLEAVE_FISSURE);
        assertEquals(76, S2CChordFxPacket.FX_EXCALIBUR_ARC);
        assertEquals(77, S2CChordFxPacket.FX_EXCALIBUR_AEGIS);
        assertEquals(78, S2CChordFxPacket.FX_TRUE_UMBRAL_RING);
        assertEquals(79, S2CChordFxPacket.FX_TRUE_UMBRAL_DISC);

        String curiosTag = readResource("data/curios/tags/items/chord.json");
        String relicsTag = readResource("data/chord/tags/items/relics.json");
        String bladeTag = readResource("data/chord/tags/items/blade.json");
        String elementalTag = readResource("data/chord/tags/items/domain/elemental.json");
        String radiantTag = readResource("data/chord/tags/items/domain/radiant.json");
        String celestialTag = readResource("data/chord/tags/items/domain/celestial.json");
        for (ChordRelicType relic : ChordRelicType.values()) {
            String entry = "\"chord:" + relic.id() + "\"";
            assertTrue("Missing Curios slot tag for " + relic.id(),
                    curiosTag.contains(entry));
            assertTrue("Missing #chord:relics entry for " + relic.id(),
                    relicsTag.contains(entry));
        }
        for (ChordRelicType blade : List.of(ChordRelicType.BREAKER_CLEAVE,
                ChordRelicType.EXCALIBUR_ARC, ChordRelicType.TRUE_UMBRAL_DISC)) {
            assertTrue("Missing #chord:blade entry for " + blade.id(),
                    bladeTag.contains("\"chord:" + blade.id() + "\""));
        }
        assertTrue(elementalTag.contains("\"chord:breaker_cleave\""));
        assertTrue(radiantTag.contains("\"chord:excalibur_arc\""));
        assertTrue(celestialTag.contains("\"chord:true_umbral_disc\""));

        for (ChordRelicType blade : List.of(ChordRelicType.BREAKER_CLEAVE,
                ChordRelicType.EXCALIBUR_ARC, ChordRelicType.TRUE_UMBRAL_DISC)) {
            assertTrue(blade.id(), Files.exists(Path.of(
                    "src/main/resources/data/chord/recipes/" + blade.id() + ".json")));
        }
        String trueUmbralRecipe = readResource("data/chord/recipes/true_umbral_disc.json");
        assertTrue(trueUmbralRecipe.contains("\"chord:umbral_quartet\""));
        assertTrue(trueUmbralRecipe.contains("minecraft:nether_star"));
        assertTrue(trueUmbralRecipe.contains("minecraft:emerald_block"));
        assertTrue(trueUmbralRecipe.contains("minecraft:amethyst_block"));

        assertEquals(70, ChordConfig.breakerCleaveCooldownTicks());
        assertEquals(12, ChordConfig.breakerCleaveMissCooldownTicks());
        assertEquals(0.80D, ChordConfig.breakerCleaveHighHealthThreshold(), 1.0E-6D);
        assertEquals(1.55D, ChordConfig.breakerCleaveHighHealthBonusMultiplier(), 1.0E-6D);
        assertEquals(6.5D, ChordConfig.breakerCleaveRange(), 1.0E-6D);
        assertEquals(1.8D, ChordConfig.breakerCleaveWidth(), 1.0E-6D);
        assertEquals(22, ChordConfig.breakerCleaveStunTicks());
        assertEquals(5.0D, ChordConfig.excaliburArcRadius(), 1.0E-6D);
        assertEquals(1.45D, ChordConfig.excaliburArcUndeadMultiplier(), 1.0E-6D);
        assertEquals(4.0D, ChordConfig.excaliburArcShieldAmount(), 1.0E-6D);
        assertEquals(60, ChordConfig.excaliburArcShieldDurationTicks());
        assertEquals(4.8D, ChordConfig.trueUmbralRingRadius(), 1.0E-6D);
        assertEquals(14.0D, ChordConfig.trueUmbralDiscRange(), 1.0E-6D);
        assertEquals(0.95D, ChordConfig.trueUmbralDiscStepSpeed(), 1.0E-6D);
        assertEquals(1.65D, ChordConfig.trueUmbralDiscRadius(), 1.0E-6D);
    }

    @Test
    public void breakerCleaveHitMissCooldownHighHealthAndFissureGeometry() {
        assertEquals(70, ChordTieredBladeManager.breakerCooldownTicks(true));
        assertEquals(12, ChordTieredBladeManager.breakerCooldownTicks(false));

        assertTrue(ChordTieredBladeManager.shouldBlockBreakerStart(100L, 105L, 0L));
        assertFalse(ChordTieredBladeManager.shouldBlockBreakerStart(105L, 105L, 0L));
        assertTrue(ChordTieredBladeManager.shouldBlockBreakerStart(100L, 0L, 170L));
        assertFalse(ChordTieredBladeManager.shouldBlockBreakerStart(170L, 0L, 170L));
        assertTrue(ChordTieredBladeManager.canStartBreakerCleave(OWNER_A, 100L));

        assertTrue(ChordTieredBladeManager.isHighHealthForBreaker(80.0F, 100.0F));
        assertTrue(ChordTieredBladeManager.isHighHealthForBreaker(85.0F, 100.0F));
        assertFalse(ChordTieredBladeManager.isHighHealthForBreaker(79.9F, 100.0F));
        assertFalse(ChordTieredBladeManager.isHighHealthForBreaker(0.0F, 0.0F));
        assertEquals(1.55F, ChordTieredBladeManager.breakerHitMultiplier(true), 1.0E-6F);
        assertEquals(1.0F, ChordTieredBladeManager.breakerHitMultiplier(false), 1.0E-6F);

        // Pre-damage health is evaluated before applying this hit's damage.
        float highDamage = ChordTieredBladeManager.computeBreakerHitDamage(
                10.0F, 80.0F, 100.0F, 1.0F, 1.0F, 1.0F, 1.0F);
        float lowDamage = ChordTieredBladeManager.computeBreakerHitDamage(
                10.0F, 79.9F, 100.0F, 1.0F, 1.0F, 1.0F, 1.0F);
        assertEquals(15.5F, highDamage, 1.0E-5F);
        assertEquals(10.0F, lowDamage, 1.0E-5F);
        assertEquals(1.55F, highDamage / lowDamage, 1.0E-5F);

        Vec3 origin = new Vec3(0.0D, 64.0D, 0.0D);
        Vec3 end = new Vec3(6.5D, 64.0D, 0.0D);
        assertTrue(ChordTieredBladeManager.isWithinBreakerFissure(
                new Vec3(3.25D, 65.0D, 0.8D), origin, end, 1.8D));
        assertFalse(ChordTieredBladeManager.isWithinBreakerFissure(
                new Vec3(3.25D, 65.0D, 0.95D), origin, end, 1.8D));
        assertFalse(ChordTieredBladeManager.isWithinBreakerFissure(
                new Vec3(6.6D, 64.0D, 0.0D), origin, end, 1.8D));
        assertFalse(ChordTieredBladeManager.isWithinBreakerFissure(
                new Vec3(-0.1D, 64.0D, 0.0D), origin, end, 1.8D));
        assertFalse(ChordTieredBladeManager.isWithinBreakerFissure(
                new Vec3(3.0D, 67.0D, 0.0D), origin, end, 1.8D));
    }

    @Test
    public void excaliburAegisRefreshExpiryDamageAndIndependentFromVanillaAbsorption() throws Exception {
        assertEquals(4.0F, ChordConfig.excaliburArcShieldAmount(), 1.0E-6F);
        assertEquals(60, ChordConfig.excaliburArcShieldDurationTicks());
        assertEquals(1.45F, ChordTieredBladeManager.excaliburUndeadMultiplier(true), 1.0E-6F);
        assertEquals(1.0F, ChordTieredBladeManager.excaliburUndeadMultiplier(false), 1.0E-6F);

        // Refresh resets to 4.0 and resets the 60-tick duration; it never stacks to 8.0.
        assertEquals(4.0F, ChordTieredBladeManager.refreshAegisShield(OWNER_A, 100L), 1.0E-6F);
        assertEquals(4.0F, ChordTieredBladeManager.getAegisAmount(OWNER_A, 100L), 1.0E-6F);
        assertEquals(4.0F, ChordTieredBladeManager.refreshAegisShield(OWNER_A, 120L), 1.0E-6F);
        assertEquals(4.0F, ChordTieredBladeManager.getAegisAmount(OWNER_A, 120L), 1.0E-6F);
        assertEquals(4.0F, ChordTieredBladeManager.getAegisAmount(OWNER_A, 179L), 1.0E-6F);
        assertEquals(0.0F, ChordTieredBladeManager.getAegisAmount(OWNER_A, 180L), 1.0E-6F);

        ChordTieredBladeManager.AegisAbsorption partial =
                ChordTieredBladeManager.computeAegisAbsorption(1.5F, 4.0F, 180L, 121L);
        assertEquals(1.5F, partial.absorbed, 1.0E-6F);
        assertEquals(0.0F, partial.remainingDamage, 1.0E-6F);
        assertEquals(2.5F, partial.remainingShield, 1.0E-6F);
        ChordTieredBladeManager.AegisAbsorption expired =
                ChordTieredBladeManager.computeAegisAbsorption(5.0F, 4.0F, 180L, 180L);
        assertEquals(0.0F, expired.absorbed, 1.0E-6F);
        assertEquals(5.0F, expired.remainingDamage, 1.0E-6F);
        assertEquals(0.0F, expired.remainingShield, 1.0E-6F);

        ChordTieredBladeManager.refreshAegisShield(OWNER_A, 200L);
        ChordTieredBladeManager.AegisAbsorption first =
                ChordTieredBladeManager.absorbAegis(OWNER_A, 1.5F, 201L);
        assertEquals(1.5F, first.absorbed, 1.0E-6F);
        assertEquals(0.0F, first.remainingDamage, 1.0E-6F);
        assertEquals(2.5F, first.remainingShield, 1.0E-6F);
        assertEquals(2.5F, ChordTieredBladeManager.getAegisAmount(OWNER_A, 201L), 1.0E-6F);

        ChordTieredBladeManager.AegisAbsorption second =
                ChordTieredBladeManager.absorbAegis(OWNER_A, 5.0F, 202L);
        assertEquals(2.5F, second.absorbed, 1.0E-6F);
        assertEquals(2.5F, second.remainingDamage, 1.0E-6F);
        assertEquals(0.0F, second.remainingShield, 1.0E-6F);
        assertEquals(0.0F, ChordTieredBladeManager.getAegisAmount(OWNER_A, 202L), 1.0E-6F);

        ChordTieredBladeManager.refreshAegisShield(OWNER_A, 300L);
        ChordTieredBladeManager.AegisAbsorption timedOut =
                ChordTieredBladeManager.absorbAegis(OWNER_A, 3.0F, 360L);
        assertEquals(0.0F, timedOut.absorbed, 1.0E-6F);
        assertEquals(3.0F, timedOut.remainingDamage, 1.0E-6F);
        assertEquals(0.0F, timedOut.remainingShield, 1.0E-6F);
        ChordTieredBladeManager.AegisAbsorption noShield =
                ChordTieredBladeManager.absorbAegis(OWNER_A, 2.0F, 361L);
        assertEquals(0.0F, noShield.absorbed, 1.0E-6F);
        assertEquals(2.0F, noShield.remainingDamage, 1.0E-6F);

        Vec3 center = new Vec3(0.0D, 64.0D, 0.0D);
        Vec3 forward = new Vec3(1.0D, 0.0D, 0.0D);
        assertTrue(ChordTieredBladeManager.isWithinExcaliburArc(
                new Vec3(3.0D, 65.0D, 0.5D), center, forward, 5.0D, 180.0D));
        assertTrue(ChordTieredBladeManager.isWithinExcaliburArc(
                new Vec3(2.0D, 64.0D, 2.0D), center, forward, 5.0D, 180.0D));
        assertFalse(ChordTieredBladeManager.isWithinExcaliburArc(
                new Vec3(-1.0D, 64.0D, 0.0D), center, forward, 5.0D, 180.0D));
        assertFalse(ChordTieredBladeManager.isWithinExcaliburArc(
                new Vec3(6.0D, 64.0D, 0.0D), center, forward, 5.0D, 180.0D));

        String managerSource = Files.readString(Path.of(
                "src/main/java/com/chordmod/chord/core/ChordTieredBladeManager.java"),
                StandardCharsets.UTF_8);
        assertTrue(managerSource.contains("LivingDamageEvent"));
        assertTrue(managerSource.contains("FX_EXCALIBUR_AEGIS"));
        assertFalse(managerSource.contains("getAbsorptionAmount"));
        assertFalse(managerSource.contains("setAbsorptionAmount"));
        assertFalse(managerSource.contains("absorptionAmount"));
    }

    @Test
    public void trueUmbralDiscSharedHitSetWallClipAndTicketCancel() throws Exception {
        Set<UUID> castHitSet = new HashSet<>();
        assertTrue(ChordTieredBladeManager.tryMarkUmbralHit(castHitSet, TARGET_A));
        // The immediate ring already hit TARGET_A, so the disc cannot hit it a second time.
        assertFalse(ChordTieredBladeManager.tryMarkUmbralHit(castHitSet, TARGET_A));
        assertTrue(ChordTieredBladeManager.tryMarkUmbralHit(castHitSet, TARGET_B));
        assertFalse(ChordTieredBladeManager.tryMarkUmbralHit(castHitSet, TARGET_B));
        assertEquals(2, castHitSet.size());

        ChordTieredBladeManager.DiscFlightPlan noWall =
                ChordTieredBladeManager.planUmbralDiscFlight(
                        new Vec3(0.0D, 64.0D, 0.0D), new Vec3(1.0D, 0.0D, 0.0D),
                        14.0D, 0.95D, null);
        assertFalse(noWall.blocked);
        assertEquals(14.0D, noWall.distance, 1.0E-6D);
        assertEquals(14.0D, noWall.end.x, 1.0E-6D);
        assertEquals(15, noWall.flightTicks);

        ChordTieredBladeManager.DiscFlightPlan wall =
                ChordTieredBladeManager.planUmbralDiscFlight(
                        new Vec3(0.0D, 64.0D, 0.0D), new Vec3(1.0D, 0.0D, 0.0D),
                        14.0D, 0.95D, new Vec3(5.0D, 64.0D, 0.0D));
        assertTrue(wall.blocked);
        assertEquals(5.0D, wall.distance, 1.0E-6D);
        assertEquals(5.0D, wall.end.x, 1.0E-6D);
        assertEquals(6, wall.flightTicks);

        ChordTieredBladeManager.DiscFlightPlan wallBeyondRange =
                ChordTieredBladeManager.planUmbralDiscFlight(
                        new Vec3(0.0D, 64.0D, 0.0D), new Vec3(1.0D, 0.0D, 0.0D),
                        14.0D, 0.95D, new Vec3(20.0D, 64.0D, 0.0D));
        assertFalse(wallBeyondRange.blocked);
        assertEquals(14.0D, wallBeyondRange.distance, 1.0E-6D);
        assertEquals(15, wallBeyondRange.flightTicks);

        List<ChordRelicType> chain = List.of(ChordRelicType.TRUE_UMBRAL_DISC,
                ChordRelicType.BREAKER_CLEAVE, ChordRelicType.EXCALIBUR_ARC);
        ChordChainTicket ticket = ChordChainDispatcher.issueFromChain(
                OWNER_A, null, chain, 0, 0, 900L, 10,
                1.0F, 1.0F, 6.0F, 1.0F, 1.0F,
                ChordRelicType.TRUE_UMBRAL_DISC.primaryColor(),
                ChordDomain.CELESTIAL.ordinal(), true, true, false);
        assertNotNull(ticket);
        assertTrue(ChordTieredBladeManager.isUmbralTicketValid(ticket, chain));
        assertTrue(ChordTieredBladeManager.isUmbralTicketValid(ticket, chain,
                relic -> true));

        // Removing or replacing the source relic (unequip / swap) invalidates the ticket.
        List<ChordRelicType> unequipped = List.of(ChordRelicType.BREAKER_CLEAVE,
                ChordRelicType.EXCALIBUR_ARC);
        assertFalse(ChordTieredBladeManager.isUmbralTicketValid(ticket, unequipped));
        List<ChordRelicType> replaced = List.of(ChordRelicType.UMBRAL_QUARTET,
                ChordRelicType.BREAKER_CLEAVE, ChordRelicType.EXCALIBUR_ARC);
        assertFalse(ChordTieredBladeManager.isUmbralTicketValid(ticket, replaced));
        assertFalse(ChordTieredBladeManager.isUmbralTicketValid(ticket, chain,
                relic -> relic != ChordRelicType.TRUE_UMBRAL_DISC));
        assertFalse(ChordTieredBladeManager.isUmbralTicketValid(null, chain));

        String managerSource = Files.readString(Path.of(
                "src/main/java/com/chordmod/chord/core/ChordTieredBladeManager.java"),
                StandardCharsets.UTF_8);
        assertTrue(managerSource.contains("ChordChainDispatcher.validateSource"));
        assertTrue(managerSource.contains("ChordChainDispatcher.advance"));
        assertFalse(managerSource.contains("indexOf"));
        assertFalse(managerSource.contains("lastIndexOf"));
    }

    private static void assertNewBlade(ChordRelicType type, String id, ChordDomain domain,
                                       String subBranch, int primaryColor, String symbol) {
        assertEquals(id, type.id());
        assertEquals(domain, type.domain());
        assertEquals(subBranch, type.subBranchId());
        assertEquals(primaryColor, type.primaryColor());
        assertEquals(symbol, type.symbol());
        assertTrue(type.isBlade());
        assertTrue(type.isAirSwingStarter());
        assertFalse(type.isDomainKeystone());
        assertTrue(type.hasTag("blade"));
        assertTrue(type.tags().contains("air_swing_starter"));
    }

    private static String readResource(String relativePath) throws Exception {
        return Files.readString(Path.of("src/main/resources", relativePath),
                StandardCharsets.UTF_8);
    }
}

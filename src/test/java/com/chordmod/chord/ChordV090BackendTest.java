package com.chordmod.chord;

import com.chordmod.chord.config.ChordConfig;
import com.chordmod.chord.core.AimBasis;
import com.chordmod.chord.core.ChainAnchor;
import com.chordmod.chord.core.ChordAimPolicy;
import com.chordmod.chord.core.ChordChainDispatcher;
import com.chordmod.chord.core.ChordChainTicket;
import com.chordmod.chord.core.ChordDomain;
import com.chordmod.chord.core.ChordRelicType;
import com.chordmod.chord.core.ChordTieredBladeManager;
import com.chordmod.chord.core.ChordV090BladeManager;
import com.chordmod.chord.network.ChordNetwork;
import com.chordmod.chord.network.S2CChordFxPacket;
import net.minecraft.util.RandomSource;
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
import java.util.function.Predicate;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

/**
 * Headless JUnit4 acceptance suite for v0.9.0 "万剑终章" backend + architecture red lines.
 */
public class ChordV090BackendTest {
    private static final UUID OWNER_A = UUID.fromString("c0900000-1111-2222-3333-444444444444");
    private static final UUID OWNER_B = UUID.fromString("c0900000-5555-6666-7777-888888888888");
    private static final UUID TARGET_A = UUID.fromString("c0900000-aaaa-bbbb-cccc-000000000001");
    private static final UUID TARGET_B = UUID.fromString("c0900000-aaaa-bbbb-cccc-000000000002");

    @Before
    public void setUp() {
        ChordV090BladeManager.clearRuntimeState();
        ChordTieredBladeManager.clearRuntimeState();
        ChordChainDispatcher.resetRuntimeState();
    }

    @Test
    public void sixtyTwoRelicsTagsRecipesConfigAndFxA80To95MatchV090() throws Exception {
        assertEquals(64, ChordRelicType.values().length);
        assertEquals(ChordRelicType.TRUE_EXCALIBUR_ARC, ChordRelicType.values()[54]);
        assertEquals(ChordRelicType.TERRA_BLADE, ChordRelicType.values()[55]);
        assertEquals(ChordRelicType.HORSEMAN_BLADE, ChordRelicType.values()[56]);
        assertEquals(ChordRelicType.FESTIVE_BLADE, ChordRelicType.values()[57]);
        assertEquals(ChordRelicType.STAR_WRATH, ChordRelicType.values()[58]);
        assertEquals(ChordRelicType.MEOW_PRISM, ChordRelicType.values()[59]);
        assertEquals(ChordRelicType.ZENITH_CHORUS, ChordRelicType.values()[60]);

        assertBlade(ChordRelicType.TRUE_EXCALIBUR_ARC, "true_excalibur_arc",
                ChordDomain.RADIANT, "true_excalibur", 0xFF8EC8, 0xFFE48A, "辉");
        assertBlade(ChordRelicType.TERRA_BLADE, "terra_blade",
                ChordDomain.BOTANIC, "terra", 0x4BF5A8, 0x38C6FF, "泰");
        assertBlade(ChordRelicType.HORSEMAN_BLADE, "horseman_blade",
                ChordDomain.ABYSSAL, "horseman", 0xFF7B24, 0x4A1858, "爵");
        assertBlade(ChordRelicType.FESTIVE_BLADE, "festive_blade",
                ChordDomain.RADIANT, "festive", 0xFFD94A, 0xE63946, "诞");
        assertBlade(ChordRelicType.STAR_WRATH, "star_wrath",
                ChordDomain.CELESTIAL, "star_wrath", 0xFF66B2, 0xFFB84D, "怒");
        assertBlade(ChordRelicType.MEOW_PRISM, "meow_prism",
                ChordDomain.CELESTIAL, "meow", 0xFF7AE5, 0x5CE1FF, "喵");
        assertBlade(ChordRelicType.ZENITH_CHORUS, "zenith_chorus",
                ChordDomain.CELESTIAL, "zenith", 0x7DF9FF, 0xFFE066, "顶");

        assertTrue(ChordRelicType.FESTIVE_BLADE.isCandyWorld());
        assertTrue(ChordRelicType.MEOW_PRISM.isCandyWorld());
        assertTrue(ChordRelicType.MEOW_PRISM.isAnimal());
        assertFalse(ChordRelicType.TERRA_BLADE.isCandyWorld());
        assertFalse(ChordRelicType.HORSEMAN_BLADE.isCandyWorld());

        int bladeCount = 0;
        int animalCount = 0;
        int candyCount = 0;
        for (ChordRelicType type : ChordRelicType.values()) {
            if (type.isBlade()) bladeCount++;
            if (type.isAnimal()) animalCount++;
            if (type.isCandyWorld()) candyCount++;
            assertNotNull(type.id(), ChordRelicType.byId(type.id()));
        }
        assertEquals(23, bladeCount);
        assertEquals(7, animalCount);
        assertEquals(3, candyCount);

        assertEquals("2.6.0", ChordNetwork.PROTOCOL_VERSION);
        assertEquals(80, S2CChordFxPacket.FX_TRUE_EXCALIBUR_ARC);
        assertEquals(81, S2CChordFxPacket.FX_TERRA_SLASH);
        assertEquals(82, S2CChordFxPacket.FX_TERRA_SPIN);
        assertEquals(83, S2CChordFxPacket.FX_TERRA_BEAM_SWORD);
        assertEquals(84, S2CChordFxPacket.FX_TERRA_CRESCENT);
        assertEquals(85, S2CChordFxPacket.FX_HORSEMAN_SLASH);
        assertEquals(86, S2CChordFxPacket.FX_HORSEMAN_PUMPKIN);
        assertEquals(87, S2CChordFxPacket.FX_HORSEMAN_IGNITE);
        assertEquals(88, S2CChordFxPacket.FX_FESTIVE_STAR);
        assertEquals(89, S2CChordFxPacket.FX_FESTIVE_BAUBLE);
        assertEquals(90, S2CChordFxPacket.FX_FESTIVE_SHATTER);
        assertEquals(91, S2CChordFxPacket.FX_STAR_WRATH_METEOR);
        assertEquals(92, S2CChordFxPacket.FX_STAR_WRATH_BURST);
        assertEquals(93, S2CChordFxPacket.FX_MEOW_TRAIL);
        assertEquals(94, S2CChordFxPacket.FX_MEOW_BOUNCE);
        assertEquals(95, S2CChordFxPacket.FX_ZENITH_ORBIT);

        String curiosTag = readResource("data/curios/tags/items/chord.json");
        String relicsTag = readResource("data/chord/tags/items/relics.json");
        String bladeTag = readResource("data/chord/tags/items/blade.json");
        String candyTag = readResource("data/chord/tags/items/candy_world.json");
        String animalTag = readResource("data/chord/tags/items/animal.json");
        String radiantTag = readResource("data/chord/tags/items/domain/radiant.json");
        String botanicTag = readResource("data/chord/tags/items/domain/botanic.json");
        String abyssalTag = readResource("data/chord/tags/items/domain/abyssal.json");
        String celestialTag = readResource("data/chord/tags/items/domain/celestial.json");
        for (ChordRelicType relic : ChordRelicType.values()) {
            String entry = "\"chord:" + relic.id() + "\"";
            assertTrue("Missing Curios slot tag for " + relic.id(), curiosTag.contains(entry));
            assertTrue("Missing #chord:relics entry for " + relic.id(),
                    relicsTag.contains(entry));
            if (relic.isBlade()) {
                assertTrue("Missing #chord:blade entry for " + relic.id(),
                        bladeTag.contains(entry));
            }
        }
        assertTrue(candyTag.contains("\"chord:festive_blade\""));
        assertTrue(candyTag.contains("\"chord:meow_prism\""));
        assertTrue(animalTag.contains("\"chord:meow_prism\""));
        assertTrue(radiantTag.contains("\"chord:true_excalibur_arc\""));
        assertTrue(radiantTag.contains("\"chord:festive_blade\""));
        assertTrue(botanicTag.contains("\"chord:terra_blade\""));
        assertTrue(abyssalTag.contains("\"chord:horseman_blade\""));
        assertTrue(celestialTag.contains("\"chord:star_wrath\""));
        assertTrue(celestialTag.contains("\"chord:meow_prism\""));
        assertTrue(celestialTag.contains("\"chord:zenith_chorus\""));

        for (ChordRelicType blade : List.of(
                ChordRelicType.TRUE_EXCALIBUR_ARC, ChordRelicType.TERRA_BLADE,
                ChordRelicType.HORSEMAN_BLADE, ChordRelicType.FESTIVE_BLADE,
                ChordRelicType.STAR_WRATH, ChordRelicType.MEOW_PRISM,
                ChordRelicType.ZENITH_CHORUS)) {
            assertTrue("Missing recipe for " + blade.id(), Files.exists(Path.of(
                    "src/main/resources/data/chord/recipes/" + blade.id() + ".json")));
        }
        String trueExcaliburRecipe = readResource("data/chord/recipes/true_excalibur_arc.json");
        assertTrue(trueExcaliburRecipe.contains("chord:excalibur_arc"));
        assertTrue(trueExcaliburRecipe.contains("minecraft:gold_block"));
        assertTrue(trueExcaliburRecipe.contains("minecraft:end_rod"));
        assertTrue(trueExcaliburRecipe.contains("minecraft:nether_star"));
        String terraRecipe = readResource("data/chord/recipes/terra_blade.json");
        assertTrue(terraRecipe.contains("chord:true_umbral_disc"));
        assertTrue(terraRecipe.contains("chord:true_excalibur_arc"));
        String starRecipe = readResource("data/chord/recipes/star_wrath.json");
        assertTrue(starRecipe.contains("chord:starfall_pendant"));
        String zenithRecipe = readResource("data/chord/recipes/zenith_chorus.json");
        for (String required : List.of("chord:terra_blade", "chord:star_wrath",
                "chord:meow_prism", "chord:horseman_blade", "chord:nectar_sting")) {
            assertTrue("Missing zenith ingredient " + required, zenithRecipe.contains(required));
        }
        for (ChordRelicType relic : ChordRelicType.values()) {
            if (zenithRecipe.contains("\"chord:" + relic.id() + "\"")) {
                assertNotNull(relic.id(), ChordRelicType.byId(relic.id()));
            }
        }

        assertEquals(7.5D, ChordConfig.trueExcaliburArcRadius(), 1.0E-6D);
        assertEquals(270.0D, ChordConfig.trueExcaliburArcArcDegrees(), 1.0E-6D);
        assertEquals(2.2D, ChordConfig.trueExcaliburArcThickness(), 1.0E-6D);
        assertEquals(1.50D, ChordConfig.trueExcaliburArcUndeadMultiplier(), 1.0E-6D);
        assertEquals(6.0D, ChordConfig.trueExcaliburArcShieldAmount(), 1.0E-6D);
        assertEquals(80, ChordConfig.trueExcaliburArcShieldDurationTicks());
        assertEquals(8, ChordConfig.terraBladeComboCooldownTicks());
        assertEquals(80, ChordConfig.terraBladeComboRetentionTicks());
        assertEquals(60, ChordConfig.horsemanPumpkinLifetimeTicks());
        assertEquals(2, ChordConfig.horsemanPumpkinMaxRetargets());
        assertEquals(14.0D, ChordConfig.horsemanPumpkinRetargetRadius(), 1.0E-6D);
        assertEquals(15, ChordConfig.horsemanPumpkinIgniteTicks());
        assertEquals(11.0D, ChordConfig.festiveStarRange(), 1.0E-6D);
        assertEquals(2.6D, ChordConfig.festiveBaubleInterval(), 1.0E-6D);
        assertEquals(4, ChordConfig.festiveBaubleTrailCount());
        assertEquals(3, ChordConfig.festiveTrailingBaubleCount());
        assertEquals(3, ChordConfig.starWrathMeteorCount());
        assertEquals(3, ChordConfig.starWrathMeteorIntervalTicks());
        assertEquals(2.0D, ChordConfig.starWrathMinClearance(), 1.0E-6D);
        assertEquals(4, ChordConfig.meowPrismMaxBounces());
        assertEquals(2, ChordConfig.meowPrismMaxBouncesPerTick());
        assertEquals(3, ChordConfig.zenithChorusSwordCount());
        assertTrue(ChordConfig.zenithChorusLaunchIntervalTicks() >= 2
                && ChordConfig.zenithChorusLaunchIntervalTicks() <= 3);

        // Architecture migration source checks.
        String engineSource = readJava("core/ChordPipelineEngine.java");
        assertTrue(engineSource.contains("ChordAimPolicy.FULL_3D"));
        assertTrue(engineSource.contains("ChordAimPolicy.GROUND_HORIZONTAL"));
        assertTrue(engineSource.contains("tryCommitTerraBeat"));
        assertTrue(engineSource.contains("TERRA_BLADE"));
        String managerSource = readJava("core/ChordV090BladeManager.java");
        assertTrue(managerSource.contains("stepBounceSegment"));
        assertTrue(managerSource.contains("GLASS_BREAK"));
        assertTrue(managerSource.contains("FX_ZENITH_ORBIT"));
        String clientSource = Files.readString(Path.of(
                "src/main/java/com/chordmod/chord/client/ChordClientSetup.java"),
                StandardCharsets.UTF_8);
        assertTrue(clientSource.contains("airSwingChargeThreshold"));
        String commandsSource = Files.readString(Path.of(
                "src/main/java/com/chordmod/chord/registry/ChordCommands.java"),
                StandardCharsets.UTF_8);
        assertTrue(commandsSource.contains("v090"));
        assertTrue(commandsSource.contains("终章"));
    }

    @Test
    public void aimPolicyVerticalFallbackAndOrthonormalBasis() {
        AimBasis up = ChordAimPolicy.resolve(ChordAimPolicy.FULL_3D,
                new Vec3(0.0D, 1.0D, 0.0D), 90.0F);
        assertTrue(up.isOrthonormal(1.0E-6D));
        assertEquals(1.0D, up.forward.y, 1.0E-6D);
        assertEquals(0.0D, up.forward.length() - 1.0D, 1.0E-6D);
        assertEquals(0.0D, up.right.y, 1.0E-6D);
        assertEquals(-1.0D, up.right.z, 1.0E-6D);
        assertEquals(0.0D, up.right.x, 1.0E-6D);
        assertEquals(1.0D, up.up.x, 1.0E-6D);

        AimBasis down = ChordAimPolicy.resolve(ChordAimPolicy.FULL_3D,
                new Vec3(0.0D, -1.0D, 0.0D), 45.0F);
        assertTrue(down.isOrthonormal(1.0E-6D));
        assertEquals(-1.0D, down.forward.y, 1.0E-6D);
        assertTrue(down.right.length() > 0.99D);
        assertEquals(0.0D, down.right.y, 1.0E-6D);

        // Nearly vertical input still recovers the frame from fallback yaw.
        AimBasis nearVertical = ChordAimPolicy.resolve(ChordAimPolicy.FULL_3D,
                new Vec3(1.0E-6D, 5.0D, 0.0D), 180.0F);
        assertTrue(nearVertical.isOrthonormal(1.0E-6D));
        assertTrue(nearVertical.right.lengthSqr() > 0.99D);
        assertEquals(1.0D, nearVertical.right.x, 1.0E-5D);

        AimBasis clamped = ChordAimPolicy.resolve(ChordAimPolicy.PITCH_CLAMPED,
                new Vec3(0.0D, 1.0D, 0.0D), 30.0F);
        assertTrue(clamped.isOrthonormal(1.0E-6D));
        assertTrue(Math.abs(clamped.pitchDeg) <= 50.0F + 1.0E-4F);
        assertEquals(Math.toRadians(50.0D), Math.asin(clamped.forward.y), 1.0E-5D);

        AimBasis ground = ChordAimPolicy.resolve(ChordAimPolicy.GROUND_HORIZONTAL,
                new Vec3(1.0D, 5.0D, 1.0D), 0.0F);
        assertTrue(ground.isOrthonormal(1.0E-6D));
        assertEquals(0.0D, ground.forward.y, 1.0E-6D);
        assertEquals(1.0D, ground.forward.length(), 1.0E-6D);

        AimBasis zero = ChordAimPolicy.resolve(ChordAimPolicy.FULL_3D, Vec3.ZERO, 40.0F);
        assertTrue(zero.isOrthonormal(1.0E-6D));
        assertEquals(0.0D, zero.forward.y, 1.0E-6D);
        assertTrue(zero.forward.z > 0.7D);
    }

    @Test
    public void chainAnchorThreeStatesAndZeroDistanceOverheadFallback() {
        Vec3 target = new Vec3(100.0D, 64.0D, 100.0D);
        ChainAnchor selfAnchor = ChainAnchor.targetSelf(target);
        assertEquals(ChainAnchor.AnchorKind.TARGET_SELF, selfAnchor.kind);
        ChainAnchor.BallisticLaunch overhead = ChainAnchor.resolveBallisticLaunch(
                selfAnchor, target, (Predicate<Vec3>) p -> true, RandomSource.create(42L));
        assertTrue(overhead.overheadFallback);
        assertFalse(overhead.ceilingClamped);
        double height = overhead.origin.y - target.y;
        double horizontal = Math.hypot(overhead.origin.x - target.x,
                overhead.origin.z - target.z);
        assertTrue(height >= 2.5D - 1.0E-6D && height <= 4.5D + 1.0E-6D);
        assertTrue(horizontal >= 1.2D - 1.0E-6D && horizontal <= 2.6D + 1.0E-6D);
        assertTrue(overhead.direction.dot(target.subtract(overhead.origin)) > 0.0D);
        assertEquals(overhead.distance, overhead.origin.distanceTo(target), 1.0E-6D);

        ChainAnchor.BallisticLaunch compressed = ChainAnchor.resolveBallisticLaunch(
                selfAnchor, target, (Predicate<Vec3>) p -> p.y <= 65.5D,
                RandomSource.create(43L));
        assertTrue(compressed.overheadFallback);
        assertTrue(compressed.ceilingClamped);
        assertTrue(compressed.origin.y - target.y <= 1.51D);
        assertTrue(compressed.origin.y > target.y);

        ChainAnchor impact = ChainAnchor.impactPoint(new Vec3(0.0D, 64.0D, 0.0D),
                new Vec3(5.0D, 64.0D, 0.0D));
        ChainAnchor.BallisticLaunch direct = ChainAnchor.resolveBallisticLaunch(
                impact, new Vec3(10.0D, 64.0D, 0.0D), (Predicate<Vec3>) p -> true,
                RandomSource.create(44L));
        assertFalse(direct.overheadFallback);
        assertEquals(0.0D, direct.origin.x, 1.0E-6D);
        assertEquals(1.0D, direct.direction.x, 1.0E-6D);
        assertEquals(10.0D, direct.distance, 1.0E-6D);

        ChainAnchor zeroImpact = ChainAnchor.impactPoint(target, target);
        ChainAnchor.BallisticLaunch degraded = ChainAnchor.resolveBallisticLaunch(
                zeroImpact, target, (Predicate<Vec3>) p -> true, RandomSource.create(45L));
        assertTrue(degraded.overheadFallback);
        assertTrue(Math.abs(degraded.origin.y - target.y) > 1.0E-6D);
        assertTrue(degraded.origin.y - target.y >= 2.5D - 1.0E-6D);

        ChainAnchor emitter = ChainAnchor.emitterPath(new Vec3(1.0D, 2.0D, 3.0D));
        ChainAnchor.BallisticLaunch emitted = ChainAnchor.resolveBallisticLaunch(
                emitter, new Vec3(11.0D, 2.0D, 3.0D), (Predicate<Vec3>) p -> true,
                RandomSource.create(46L));
        assertFalse(emitted.overheadFallback);
        assertEquals(1.0D, emitted.origin.x, 1.0E-6D);
        assertEquals(10.0D, emitted.distance, 1.0E-6D);

        List<ChordRelicType> chain = List.of(ChordRelicType.MEOW_PRISM,
                ChordRelicType.TERRA_BLADE);
        ChordChainTicket ticket = ChordChainDispatcher.issueFromChain(OWNER_A, null, chain,
                0, 0, 77L, 8, 1.0F, 1.0F, 6.0F, 1.0F, 1.0F, 0, 0,
                true, true, false);
        assertNotNull(ticket);
        assertNull(ticket.anchor());
        ChainAnchor anchor = ChainAnchor.targetSelf(target);
        ChordChainTicket anchored = ticket.withAnchor(anchor);
        assertSame(anchor, anchored.anchor());
        assertSame(anchor, anchored.deriveNext(1, 8, 1.0F, 1.0F, false, false, false).anchor());
        assertSame(anchor, anchored.advancePast(ChordRelicType.TERRA_BLADE, 8, 1.0F, 1.0F,
                false, false, false).anchor());
        assertEquals(8, ticket.rootBudget().remainingBranches());
        ChordChainTicket legacy = new ChordChainTicket(OWNER_A, null, 78L, chain, 0, 1, 0,
                8, 1.0F, 1.0F, 6.0F, 1.0F, 1.0F, 0, 0, false, false, false);
        assertNull(legacy.anchor());
        assertEquals(8, legacy.rootBudget().remainingBranches());
    }

    @Test
    public void terraBladeFourBeatCycleTimeoutDedupAndSharedVolleyBudget() {
        long t0 = 100L;
        assertEquals(0, ChordV090BladeManager.terraBeat(OWNER_A, t0));
        assertTrue(ChordV090BladeManager.canStartTerraCast(OWNER_A, t0));
        assertEquals(0, ChordV090BladeManager.tryCommitTerraBeat(OWNER_A, t0));
        assertEquals(-1, ChordV090BladeManager.tryCommitTerraBeat(OWNER_A, t0));
        assertEquals(-1, ChordV090BladeManager.tryCommitTerraBeat(OWNER_A, t0 + 7L));
        assertTrue(ChordV090BladeManager.canStartTerraCast(OWNER_A, t0 + 8L));
        assertEquals(1, ChordV090BladeManager.tryCommitTerraBeat(OWNER_A, t0 + 8L));
        assertEquals(2, ChordV090BladeManager.tryCommitTerraBeat(OWNER_A, t0 + 16L));
        assertEquals(3, ChordV090BladeManager.tryCommitTerraBeat(OWNER_A, t0 + 24L));
        assertEquals(0, ChordV090BladeManager.tryCommitTerraBeat(OWNER_A, t0 + 32L));
        assertEquals(0, ChordV090BladeManager.terraBeat(OWNER_B, t0));

        // 80t retention timeout resets the next beat to zero.
        assertEquals(0, ChordV090BladeManager.tryCommitTerraBeat(OWNER_B, 500L));
        assertEquals(1, ChordV090BladeManager.terraBeat(OWNER_B, 579L));
        assertEquals(0, ChordV090BladeManager.terraBeat(OWNER_B, 580L));
        assertEquals(0, ChordV090BladeManager.tryCommitTerraBeat(OWNER_B, 580L));

        assertEquals(S2CChordFxPacket.FX_TERRA_SLASH,
                ChordV090BladeManager.planTerraBeat(0).primaryFx);
        assertEquals(0, ChordV090BladeManager.planTerraBeat(0).slashSeed);
        assertEquals(1, ChordV090BladeManager.planTerraBeat(1).slashSeed);
        assertEquals(3, ChordV090BladeManager.planTerraBeat(2).beamCount);
        assertTrue(ChordV090BladeManager.planTerraBeat(2).spin);
        assertTrue(ChordV090BladeManager.planTerraBeat(3).crescent);
        assertEquals(S2CChordFxPacket.FX_TERRA_CRESCENT,
                ChordV090BladeManager.planTerraBeat(3).primaryFx);
        assertEquals(0.0F, ChordV090BladeManager.airSwingChargeThreshold(
                ChordRelicType.TERRA_BLADE), 1.0E-6F);
        assertTrue(ChordV090BladeManager.airSwingChargeThreshold(
                ChordRelicType.EXCALIBUR_ARC) > 0.80F);

        AimBasis basis = ChordAimPolicy.resolve(ChordAimPolicy.FULL_3D,
                new Vec3(0.0D, 0.0D, 1.0D), 0.0F);
        List<Vec3> beams = ChordV090BladeManager.fanBeamDirections(basis, 3, 46.0D);
        assertEquals(3, beams.size());
        for (Vec3 dir : beams) {
            assertEquals(1.0D, dir.length(), 1.0E-6D);
        }
        assertTrue(beams.get(1).dot(basis.forward) > 0.999D);
        assertTrue(beams.get(0).x * beams.get(2).x < 0.0D);

        // Beat 3's three beams share one RootBudget instance and never create extra roots.
        List<ChordRelicType> chain = List.of(ChordRelicType.TERRA_BLADE,
                ChordRelicType.STAR_WRATH, ChordRelicType.MEOW_PRISM,
                ChordRelicType.ZENITH_CHORUS);
        ChordChainTicket ticket = ChordChainDispatcher.issueFromChain(OWNER_A, null, chain,
                0, 0, 900L, 4, 1.0F, 1.0F, 6.0F, 1.0F, 1.0F, 0, 0,
                true, true, false);
        ChordChainTicket.RootBudget shared = ticket.rootBudget();
        assertSame(shared, ticket.rootBudget());
        assertEquals(1, ChordV090BladeManager.reserveSharedVolleyBudget(shared));
        assertEquals(1, ChordV090BladeManager.reserveSharedVolleyBudget(shared));
        assertEquals(1, ChordV090BladeManager.reserveSharedVolleyBudget(shared));
        assertEquals(1, shared.remainingBranches());
        assertEquals(9, shared.remainingDispatches());
        ChordChainTicket volley = ChordChainDispatcher.issueFromChain(OWNER_A, null, chain,
                0, 0, 901L, 2, 1.0F, 1.0F, 6.0F, 1.0F, 1.0F, 0, 0,
                true, true, false);
        assertEquals(1, ChordV090BladeManager.reserveSharedVolleyBudget(
                volley.rootBudget()));
        assertEquals(1, volley.rootBudget().remainingBranches());
        assertEquals(11, volley.rootBudget().remainingDispatches());
    }

    @Test
    public void meowBounceSweptReflectionCornerGuardAndDestroy() {
        ChordV090BladeManager.SweepProbe floorProbe = (from, to) -> {
            if (to.y > 0.0D) {
                return null;
            }
            double t = from.y / (from.y - to.y);
            Vec3 point = from.lerp(to, t);
            return new ChordV090BladeManager.SweepHit(point, new Vec3(0.0D, 1.0D, 0.0D));
        };
        Vec3 start = new Vec3(0.0D, 1.0D, 0.0D);
        Vec3 velocity = new Vec3(1.0D, -1.0D, 0.0D);
        double step = velocity.length();
        ChordV090BladeManager.BounceStepResult floor = ChordV090BladeManager
                .stepBounceSegment(start, velocity, step, floorProbe,
                        ChordV090BladeManager.MAX_BOUNCES_PER_TICK,
                        ChordV090BladeManager.BOUNCE_EPSILON);
        assertFalse(floor.destroyed);
        assertEquals(1, floor.bounces.size());
        assertEquals(0.0D, floor.bounces.get(0).normal.x, 1.0E-6D);
        assertEquals(1.0D, floor.bounces.get(0).normal.y, 1.0E-6D);
        Vec3 normal = floor.bounces.get(0).normal;
        Vec3 expected = velocity.subtract(normal.scale(2.0D * velocity.dot(normal)));
        assertEquals(expected.x, floor.velocity.x, 1.0E-6D);
        assertEquals(1.0D, floor.velocity.y, 1.0E-6D);
        assertEquals(velocity.length(), floor.velocity.length(), 1.0E-6D);
        assertEquals(ChordV090BladeManager.BOUNCE_EPSILON, floor.position.y, 1.0E-6D);

        ChordV090BladeManager.SweepProbe wallProbe = (from, to) -> {
            if (to.x < 0.5D) {
                return null;
            }
            double t = (0.5D - from.x) / (to.x - from.x);
            Vec3 point = from.lerp(to, t);
            return new ChordV090BladeManager.SweepHit(point, new Vec3(-1.0D, 0.0D, 0.0D));
        };
        ChordV090BladeManager.BounceStepResult wall = ChordV090BladeManager
                .stepBounceSegment(new Vec3(0.0D, 1.0D, 0.0D),
                        new Vec3(1.0D, 0.0D, 0.0D), 1.0D, wallProbe,
                        ChordV090BladeManager.MAX_BOUNCES_PER_TICK,
                        ChordV090BladeManager.BOUNCE_EPSILON);
        assertEquals(1, wall.bounces.size());
        assertEquals(-1.0D, wall.velocity.x, 1.0E-6D);
        assertEquals(0.47D, wall.bounces.get(0).point.x
                - ChordV090BladeManager.BOUNCE_EPSILON, 1.0E-6D);
        assertTrue(wall.position.x < 0.5D);

        // Consecutive zero-distance hits in a corner are destroyed immediately.
        ChordV090BladeManager.SweepProbe stuckProbe = (from, to) ->
                new ChordV090BladeManager.SweepHit(from, new Vec3(1.0D, 0.0D, 0.0D));
        ChordV090BladeManager.BounceStepResult stuck = ChordV090BladeManager
                .stepBounceSegment(Vec3.ZERO, new Vec3(1.0D, 0.0D, 0.0D), 1.0D,
                        stuckProbe, ChordV090BladeManager.MAX_BOUNCES_PER_TICK,
                        ChordV090BladeManager.BOUNCE_EPSILON);
        assertTrue(stuck.destroyed);
        assertEquals(0.0D, stuck.velocity.lengthSqr(), 1.0E-12D);
        assertTrue(stuck.bounces.size() >= 2);
        assertTrue(stuck.bounces.get(0).zeroDistance);
        assertTrue(stuck.bounces.get(stuck.bounces.size() - 1).zeroDistance);

        // Max two bounces per tick leaves the remaining step for the next tick.
        ChordV090BladeManager.SweepProbe zigzagProbe = (from, to) -> {
            Vec3 delta = to.subtract(from);
            if (delta.lengthSqr() < 1.0E-8D) {
                return null;
            }
            Vec3 point = from.add(delta.normalize().scale(0.5D));
            return new ChordV090BladeManager.SweepHit(point, new Vec3(0.0D, 1.0D, 0.0D));
        };
        ChordV090BladeManager.BounceStepResult capped = ChordV090BladeManager
                .stepBounceSegment(Vec3.ZERO, new Vec3(1.0D, 0.0D, 0.0D), 5.0D,
                        zigzagProbe, ChordV090BladeManager.MAX_BOUNCES_PER_TICK,
                        ChordV090BladeManager.BOUNCE_EPSILON);
        assertTrue(capped.bounceLimitReached);
        assertEquals(ChordV090BladeManager.MAX_BOUNCES_PER_TICK, capped.bounces.size());
        assertTrue(capped.remainingDistance > 0.0D);
        assertEquals(4, ChordConfig.meowPrismMaxBounces());
        assertEquals(2, ChordConfig.meowPrismMaxBouncesPerTick());
    }

    @Test
    public void starWrathCeilingCompressionHorsemanRetargetAndFestiveMutex() {
        Vec3 impact = new Vec3(0.0D, 64.0D, 0.0D);
        Vec3 fall = new Vec3(0.42D, -1.0D, 0.0D).normalize();
        ChordV090BladeManager.StarWrathMeteorPlan open =
                ChordV090BladeManager.planStarWrathMeteor(impact, fall, 13.0D, 2.0D,
                        null, 1);
        assertFalse(open.ceilingClamped);
        assertFalse(open.directBurst);
        assertEquals(13.0D, open.clearanceHeight, 1.0E-6D);
        assertEquals(1, open.colourStage);

        ChordV090BladeManager.StarWrathMeteorPlan ceiling =
                ChordV090BladeManager.planStarWrathMeteor(impact, fall, 13.0D, 2.0D,
                        p -> p.y > 68.0D, 2);
        assertTrue(ceiling.ceilingClamped);
        assertFalse(ceiling.directBurst);
        assertTrue(ceiling.clearanceHeight < 13.0D);
        assertTrue(ceiling.start.distanceTo(impact) < 13.0D);
        assertTrue(ceiling.clearanceHeight >= 2.0D);

        ChordV090BladeManager.StarWrathMeteorPlan low =
                ChordV090BladeManager.planStarWrathMeteor(impact, fall, 13.0D, 2.0D,
                        p -> p.y > 65.0D, 0);
        assertTrue(low.ceilingClamped);
        assertTrue(low.directBurst);
        assertTrue(low.clearanceHeight < 2.0D);
        assertTrue(low.start.distanceTo(impact) < 2.0D);

        assertTrue(ChordV090BladeManager.canRetargetHorseman(0, 2, 14.0D, 14.0D, true));
        assertTrue(ChordV090BladeManager.canRetargetHorseman(1, 2, 13.9D, 14.0D, true));
        assertFalse(ChordV090BladeManager.canRetargetHorseman(2, 2, 1.0D, 14.0D, true));
        assertFalse(ChordV090BladeManager.canRetargetHorseman(0, 2, 14.1D, 14.0D, true));
        assertFalse(ChordV090BladeManager.canRetargetHorseman(0, 2, 1.0D, 14.0D, false));
        assertTrue(ChordV090BladeManager.shouldDissipateHorseman(false, 1, 60, true));
        assertFalse(ChordV090BladeManager.shouldDissipateHorseman(true, 59, 60, true));
        assertTrue(ChordV090BladeManager.shouldDissipateHorseman(true, 60, 60, true));
        assertTrue(ChordV090BladeManager.shouldDissipateHorseman(true, 10, 60, false));
        assertEquals(10, ChordV090BladeManager.clampHorsemanIgniteTicks(5));
        assertEquals(15, ChordV090BladeManager.clampHorsemanIgniteTicks(15));
        assertEquals(20, ChordV090BladeManager.clampHorsemanIgniteTicks(25));
        Vec3 spawn = ChordV090BladeManager.computeHorsemanPumpkinSpawn(impact, 11.0D,
                4.0D, 0.0D);
        assertEquals(11.0D, spawn.y - impact.y, 1.0E-6D);
        assertEquals(4.0D, spawn.x - impact.x, 1.0E-6D);

        List<Double> drops = ChordV090BladeManager.festiveTrailDropDistances(11.0D, 2.6D, 4);
        assertEquals(4, drops.size());
        assertEquals(2.6D, drops.get(0), 1.0E-6D);
        assertEquals(10.4D, drops.get(3), 1.0E-6D);
        assertEquals(1, ChordV090BladeManager.festiveTrailDropDistances(5.0D, 2.6D, 4).size());
        List<Vec3> dropPoints = ChordV090BladeManager.planFestiveTrailDrops(
                Vec3.ZERO, new Vec3(0.0D, 0.0D, 1.0D), 11.0D, 2.6D, 4);
        assertEquals(4, dropPoints.size());
        assertEquals(2.6D, dropPoints.get(0).z, 1.0E-6D);

        ChordV090BladeManager.BaubleTrigger trigger =
                new ChordV090BladeManager.BaubleTrigger();
        assertEquals(ChordV090BladeManager.BaubleResolution.NONE,
                trigger.resolve(false, false));
        assertEquals(ChordV090BladeManager.BaubleResolution.ENTITY_HIT,
                trigger.resolve(true, true));
        assertTrue(trigger.isResolved());
        assertEquals(ChordV090BladeManager.BaubleResolution.NONE,
                trigger.resolve(false, true));
        ChordV090BladeManager.BaubleTrigger landing =
                new ChordV090BladeManager.BaubleTrigger();
        assertEquals(ChordV090BladeManager.BaubleResolution.LAND_EXPLODE,
                landing.resolve(false, true));
        assertEquals(ChordV090BladeManager.BaubleResolution.NONE,
                landing.resolve(true, false));
        float pitch = ChordV090BladeManager.festiveGlassPitch(RandomSource.create(7L));
        assertTrue(pitch >= 1.35F && pitch <= 1.65F);
    }

    @Test
    public void zenithOrbitSeedAndControlledSliceDeduplication() {
        int seed = ChordV090BladeManager.packZenithSeed(2, 1, 5);
        assertEquals(2, ChordV090BladeManager.unpackZenithSwordIndex(seed));
        assertEquals(1, ChordV090BladeManager.unpackZenithTiltIndex(seed));
        assertEquals(5, ChordV090BladeManager.unpackZenithBladeColorIndex(seed));
        int masked = ChordV090BladeManager.packZenithSeed(31, 31, 255);
        assertEquals(15, ChordV090BladeManager.unpackZenithSwordIndex(masked));
        assertEquals(15, ChordV090BladeManager.unpackZenithTiltIndex(masked));
        assertEquals(255, ChordV090BladeManager.unpackZenithBladeColorIndex(masked));
        assertTrue(ChordV090BladeManager.packZenithSeed(0, 0, 0)
                != ChordV090BladeManager.packZenithSeed(1, 0, 0));

        AimBasis basis = ChordAimPolicy.resolve(ChordAimPolicy.FULL_3D,
                new Vec3(1.0D, 0.0D, 0.0D), 0.0F);
        Vec3 origin = new Vec3(0.0D, 64.0D, 0.0D);
        Vec3 focus = new Vec3(12.0D, 64.0D, 0.0D);
        Vec3 p0 = ChordV090BladeManager.zenithEllipsePoint(origin, focus, basis,
                2.2D, 0, 0.0D);
        Vec3 p50 = ChordV090BladeManager.zenithEllipsePoint(origin, focus, basis,
                2.2D, 0, 0.5D);
        Vec3 p100 = ChordV090BladeManager.zenithEllipsePoint(origin, focus, basis,
                2.2D, 0, 1.0D);
        assertTrue(Double.isFinite(p0.x) && Double.isFinite(p0.y) && Double.isFinite(p0.z));
        assertEquals(0.0D, p0.distanceTo(p100), 1.0E-6D);
        assertTrue(p0.distanceTo(p50) > 1.0D);
        Vec3 otherTilt = ChordV090BladeManager.zenithEllipsePoint(origin, focus, basis,
                2.2D, 1, 0.25D);
        Vec3 firstTilt = ChordV090BladeManager.zenithEllipsePoint(origin, focus, basis,
                2.2D, 0, 0.25D);
        assertTrue(otherTilt.distanceTo(firstTilt) > 1.0E-3D);

        Set<ChordV090BladeManager.ZenithHitKey> hits = new HashSet<>();
        assertTrue(ChordV090BladeManager.tryMarkZenithSliceHit(hits, TARGET_A, 7));
        assertFalse(ChordV090BladeManager.tryMarkZenithSliceHit(hits, TARGET_A, 7));
        assertTrue(ChordV090BladeManager.tryMarkZenithSliceHit(hits, TARGET_A, 8));
        assertTrue(ChordV090BladeManager.tryMarkZenithSliceHit(hits, TARGET_B, 7));
        assertEquals(3, hits.size());
        assertEquals(1, ChordV090BladeManager.bladeColorIndex(
                List.of(ChordRelicType.STAR_WRATH, ChordRelicType.ZENITH_CHORUS),
                ChordRelicType.ZENITH_CHORUS));
        assertEquals(0, ChordV090BladeManager.bladeColorIndex(List.of(), null));
    }

    @Test
    public void trueExcaliburSweepGeometryAndStrongerShieldProtection() throws Exception {
        assertEquals(270.0D, ChordConfig.trueExcaliburArcArcDegrees(), 1.0E-6D);
        assertEquals(1.5F, ChordTieredBladeManager.trueExcaliburUndeadMultiplier(true),
                1.0E-6F);
        assertEquals(1.0F, ChordTieredBladeManager.trueExcaliburUndeadMultiplier(false),
                1.0E-6F);

        Vec3 center = Vec3.ZERO;
        AimBasis basis = ChordAimPolicy.resolve(ChordAimPolicy.FULL_3D,
                new Vec3(0.0D, 0.0D, 1.0D), 0.0F);
        // Forward point within radius and thickness.
        assertTrue(ChordTieredBladeManager.isWithinTrueExcaliburArc(
                new Vec3(0.0D, 0.0D, 7.0D), center, basis, 7.5D, 2.2D, 270.0D));
        // 270 degrees leaves a 90 degree rear dead zone around -forward.
        assertFalse(ChordTieredBladeManager.isWithinTrueExcaliburArc(
                new Vec3(0.0D, 0.0D, -4.0D), center, basis, 7.5D, 2.2D, 270.0D));
        // Side/rear boundary dot product at 135 degrees from forward is -0.7071.
        assertTrue(ChordTieredBladeManager.isWithinTrueExcaliburArc(
                new Vec3(5.0D, 0.0D, -5.0D), center, basis, 7.5D, 2.2D, 270.0D));
        assertFalse(ChordTieredBladeManager.isWithinTrueExcaliburArc(
                new Vec3(4.9D, 0.0D, -5.0D), center, basis, 7.5D, 2.2D, 270.0D));
        // Local plane thickness gate (<= 2.2 blocks along local up).
        assertTrue(ChordTieredBladeManager.isWithinTrueExcaliburArc(
                new Vec3(0.0D, 2.19D, 4.0D), center, basis, 7.5D, 2.2D, 270.0D));
        assertFalse(ChordTieredBladeManager.isWithinTrueExcaliburArc(
                new Vec3(0.0D, 2.21D, 4.0D), center, basis, 7.5D, 2.2D, 270.0D));
        // Radius gate.
        assertFalse(ChordTieredBladeManager.isWithinTrueExcaliburArc(
                new Vec3(0.0D, 0.0D, 7.6D), center, basis, 7.5D, 2.2D, 270.0D));

        // P1: 4.0f normal shield can never overwrite or shorten the 6.0f / 80t True shield.
        assertEquals(6.0F, ChordTieredBladeManager.refreshAegisShield(OWNER_A, 100L,
                6.0F, 80), 1.0E-6F);
        assertEquals(6.0F, ChordTieredBladeManager.getAegisAmount(OWNER_A, 150L),
                1.0E-6F);
        assertEquals(6.0F, ChordTieredBladeManager.refreshAegisShield(OWNER_A, 150L,
                4.0F, 60), 1.0E-6F);
        assertEquals(6.0F, ChordTieredBladeManager.getAegisAmount(OWNER_A, 179L),
                1.0E-6F);
        assertEquals(0.0F, ChordTieredBladeManager.getAegisAmount(OWNER_A, 180L),
                1.0E-6F);
        // Same-strength refresh may extend expiry but never shorten it.
        ChordTieredBladeManager.refreshAegisShield(OWNER_A, 200L, 4.0F, 60);
        ChordTieredBladeManager.refreshAegisShield(OWNER_A, 210L, 4.0F, 30);
        assertEquals(4.0F, ChordTieredBladeManager.getAegisAmount(OWNER_A, 259L),
                1.0E-6F);
        assertEquals(0.0F, ChordTieredBladeManager.getAegisAmount(OWNER_A, 260L),
                1.0E-6F);
        // Stronger refresh upgrades a weaker active shield.
        ChordTieredBladeManager.refreshAegisShield(OWNER_A, 300L, 4.0F, 60);
        ChordTieredBladeManager.refreshAegisShield(OWNER_A, 310L, 6.0F, 80);
        assertEquals(6.0F, ChordTieredBladeManager.getAegisAmount(OWNER_A, 389L),
                1.0E-6F);

        String managerSource = readJava("core/ChordTieredBladeManager.java");
        assertTrue(managerSource.contains("ChordAimPolicy.resolve(ChordAimPolicy.FULL_3D"));
        assertFalse(managerSource.contains("indexOf"));
        assertFalse(managerSource.contains("lastIndexOf"));
        assertFalse(managerSource.contains("getAbsorptionAmount"));
        assertFalse(managerSource.contains("setAbsorptionAmount"));
    }

    private static void assertBlade(ChordRelicType type, String id, ChordDomain domain,
                                    String subBranch, int primaryColor, int secondaryColor,
                                    String symbol) {
        assertEquals(id, type.id());
        assertEquals(domain, type.domain());
        assertEquals(subBranch, type.subBranchId());
        assertEquals(primaryColor, type.primaryColor());
        assertEquals(secondaryColor, type.secondaryColor());
        assertEquals(symbol, type.symbol());
        assertTrue(type.isBlade());
        assertTrue(type.isAirSwingStarter());
        assertFalse(type.isDomainKeystone());
        assertTrue(type.hasTag("blade"));
        assertTrue(type.hasTag("air_swing_starter"));
    }

    private static String readResource(String relativePath) throws Exception {
        return Files.readString(Path.of("src/main/resources", relativePath),
                StandardCharsets.UTF_8);
    }

    private static String readJava(String relativePath) throws Exception {
        return Files.readString(Path.of("src/main/java/com/chordmod/chord", relativePath),
                StandardCharsets.UTF_8);
    }
}

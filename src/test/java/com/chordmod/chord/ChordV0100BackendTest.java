package com.chordmod.chord;

import com.chordmod.chord.config.ChordConfig;
import com.chordmod.chord.core.ChainAnchor;
import com.chordmod.chord.core.ChordChainDispatcher;
import com.chordmod.chord.core.ChordChainTicket;
import com.chordmod.chord.core.ChordCompanionManager;
import com.chordmod.chord.core.ChordDomain;
import com.chordmod.chord.core.ChordFlailManager;
import com.chordmod.chord.core.ChordPipelineEngine;
import com.chordmod.chord.core.ChordRelicType;
import com.chordmod.chord.core.ChordSunderManager;
import com.chordmod.chord.network.ChordClientBridge;
import com.chordmod.chord.network.ChordNetwork;
import com.chordmod.chord.network.S2CChordCompanionSnapshotPacket;
import com.chordmod.chord.network.S2CChordFxPacket;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import org.junit.Before;
import org.junit.Test;

import java.io.BufferedReader;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * Headless JUnit4 acceptance suite for v0.10.0 "共鸣伴生与弦音连枷".
 * Covers proxy routing, flail/ribbon weapon equivalence, anchor traversal, companion caps and
 * timers, rope physics, snapshot codec/cache/cleanup, Curios tags and Sculta OBJ validation.
 */
public class ChordV0100BackendTest {
    private static final UUID OWNER_A = UUID.fromString("c1000000-1111-2222-3333-444444444444");
    private static final UUID OWNER_B = UUID.fromString("c1000000-5555-6666-7777-888888888888");

    @Before
    public void setUp() {
        ChordChainDispatcher.resetRuntimeState();
        ChordCompanionManager.clearRuntimeState();
        ChordFlailManager.clearRuntimeState();
        ChordClientBridge.clearCompanionSnapshots();
        ChordClientBridge.setCompanionSnapshotHandler(null);
    }

    // ------------------------------------------------------------------
    // Relics, protocol, data tags, recipes, models, lang
    // ------------------------------------------------------------------

    @Test
    public void v0100RelicsProtocolTagsRecipesLangAndFxA96To103Match() throws Exception {
        assertEquals(64, ChordRelicType.values().length);
        assertEquals(ChordRelicType.ZENITH_CHORUS, ChordRelicType.values()[60]);
        assertEquals(ChordRelicType.YOYO_GLOVE, ChordRelicType.values()[61]);
        assertEquals(ChordRelicType.LUNAR_CHAKRAM, ChordRelicType.values()[62]);
        assertEquals(ChordRelicType.PRISM_RIBBON, ChordRelicType.values()[63]);
        assertNull(ChordRelicType.byId("star_chain_flail"));

        assertCompanion(ChordRelicType.YOYO_GLOVE, "yoyo_glove", ChordDomain.MECHA, "yoyo",
                0x38E4D8, 0xFFB347, "悠", true, false);
        assertCompanion(ChordRelicType.LUNAR_CHAKRAM, "lunar_chakram", ChordDomain.CELESTIAL,
                "chakram", 0xE6F4FF, 0x7DF9FF, "月", false, false);
        assertCompanion(ChordRelicType.PRISM_RIBBON, "prism_ribbon", ChordDomain.CELESTIAL,
                "prism_ribbon", 0xFF8EF0, 0x7DF9FF, "织", false, true);

        assertEquals("2.6.0", ChordNetwork.PROTOCOL_VERSION);
        assertEquals(96, S2CChordFxPacket.FX_YOYO_ELEMENT_BURST);
        assertEquals(97, S2CChordFxPacket.FX_CHAKRAM_SHEATH_CHIME);
        assertEquals(98, S2CChordFxPacket.FX_FLAIL_TAUT_WAVE);
        assertEquals(99, S2CChordFxPacket.FX_RIBBON_FADE_IN);
        assertEquals(100, S2CChordFxPacket.FX_RIBBON_PIERCE);
        assertEquals(101, S2CChordFxPacket.FX_RIBBON_GLIDE_FADE);
        assertEquals(102, S2CChordFxPacket.FX_PRISM_RIBBON_MARK);
        assertEquals(103, S2CChordFxPacket.FX_FLAIL_RECALL_SWEEP);
        assertTrue(readJava("network/ChordNetwork.java")
                .contains("S2CChordCompanionSnapshotPacket.class, 4"));

        String curiosTag = readResource("data/curios/tags/items/chord.json");
        String relicsTag = readResource("data/chord/tags/items/relics.json");
        String mechaTag = readResource("data/chord/tags/items/domain/mecha.json");
        String celestialTag = readResource("data/chord/tags/items/domain/celestial.json");
        String candyTag = readResource("data/chord/tags/items/candy_world.json");
        for (ChordRelicType relic : ChordRelicType.values()) {
            String entry = "\"chord:" + relic.id() + "\"";
            assertTrue("Missing Curios tag entry: " + relic.id(), curiosTag.contains(entry));
            assertTrue("Missing relics tag entry: " + relic.id(), relicsTag.contains(entry));
        }
        assertTrue(curiosTag.contains("\"chord:yoyo_glove\""));
        assertTrue(curiosTag.contains("\"chord:lunar_chakram\""));
        assertTrue(curiosTag.contains("\"chord:prism_ribbon\""));
        assertFalse("Star Chain Flail must never enter Curios tag",
                curiosTag.contains("star_chain_flail"));
        assertTrue(relicsTag.contains("\"chord:yoyo_glove\""));
        assertTrue(relicsTag.contains("\"chord:lunar_chakram\""));
        assertTrue(relicsTag.contains("\"chord:prism_ribbon\""));
        assertTrue(mechaTag.contains("\"chord:yoyo_glove\""));
        assertTrue(celestialTag.contains("\"chord:lunar_chakram\""));
        assertTrue(celestialTag.contains("\"chord:prism_ribbon\""));
        assertTrue(candyTag.contains("\"chord:prism_ribbon\""));

        for (String id : List.of("yoyo_glove", "lunar_chakram", "prism_ribbon",
                "star_chain_flail")) {
            assertTrue("Missing recipe " + id, Files.exists(Path.of(
                    "src/main/resources/data/chord/recipes/" + id + ".json")));
            assertTrue("Missing item model " + id, Files.exists(Path.of(
                    "src/main/resources/assets/chord/models/item/" + id + ".json")));
            assertTrue("Missing placeholder texture " + id, Files.exists(Path.of(
                    "src/main/resources/assets/chord/textures/item/" + id + ".png")));
            StoredPng png = readPngHeader("textures/item/" + id + ".png");
            assertEquals(16, png.width);
            assertEquals(16, png.height);
        }
        assertTrue(Files.exists(Path.of(
                "src/main/resources/assets/chord/models/item/star_chain_flail_cast.json")));
        assertTrue(readJava("registry/ChordItems.java").contains("STAR_CHAIN_FLAIL"));
        assertTrue(readJava("registry/ChordItems.java").contains("ChordFlailItem::new"));
        assertTrue(readJava("core/ChordFlailItem.java")
                .contains("InteractionHand.MAIN_HAND"));
        assertTrue(readJava("core/ChordFlailItem.java")
                .contains("ChordFlailManager.toggle"));

        String zh = readResource("assets/chord/lang/zh_cn.json");
        String en = readResource("assets/chord/lang/en_us.json");
        for (String key : List.of("item.chord.yoyo_glove", "item.chord.lunar_chakram",
                "item.chord.prism_ribbon", "item.chord.star_chain_flail",
                "chord.branch.mecha.yoyo", "chord.branch.celestial.chakram",
                "chord.branch.celestial.prism_ribbon", "chord.branch.mecha.flail",
                "chord.summary.yoyo_glove", "chord.summary.lunar_chakram",
                "chord.summary.prism_ribbon", "chord.summary.star_chain_flail")) {
            assertTrue("Missing zh_cn key " + key, zh.contains("\"" + key + "\""));
            assertTrue("Missing en_us key " + key, en.contains("\"" + key + "\""));
        }
        assertNoBom("assets/chord/lang/zh_cn.json");
        assertNoBom("assets/chord/lang/en_us.json");
        assertNoBom("data/curios/tags/items/chord.json");
        assertNoBom("assets/chord/models/item/yoyo_glove.json");

        assertEquals(2, ChordConfig.yoyoGloveMaxYoyos());
        assertEquals(2, ChordConfig.yoyoGloveMaxCounterweights());
        assertEquals(8, ChordConfig.yoyoContactCooldownTicks());
        assertEquals(6, ChordConfig.lunarChakramMaxSecondary());
        assertEquals(100, ChordConfig.lunarChakramIdleDecayTicks());
        assertEquals(24, ChordConfig.lunarChakramForceRecallTicks());
        assertEquals(2.0D, ChordConfig.lunarChakramSheathDistance(), 1.0E-6D);
        assertEquals(120, ChordConfig.prismRibbonMarkDurationTicks());
        assertEquals(0.20D, ChordConfig.prismRibbonMarkDamageBonus(), 1.0E-6D);
        assertEquals(12.0D, ChordConfig.starChainFlailMaxRopeLength(), 1.0E-6D);
        assertEquals(280, ChordConfig.starChainFlailMaxLifetimeTicks());
        assertEquals(10, ChordConfig.starChainFlailPulseIntervalTicks());
        assertEquals(32.0D, ChordConfig.starChainFlailMaxTeleportDistance(), 1.0E-6D);
    }

    // ------------------------------------------------------------------
    // Proxy routing / flail + first-slot ribbon equivalence
    // ------------------------------------------------------------------

    @Test
    public void proxyRoutingEffectiveFirstDisabledAndDuplicateRibbon() throws Exception {
        java.util.function.Predicate<ChordRelicType> all = r -> true;
        assertEquals(ChordPipelineEngine.ProxyRoute.ROOT_CHAIN,
                ChordPipelineEngine.classifyProxyRoute(List.of(
                        ChordRelicType.STARFALL_PENDANT, ChordRelicType.PRISM_RIBBON), all));
        assertEquals(ChordPipelineEngine.ProxyRoute.RIBBON_MARK_ONLY,
                ChordPipelineEngine.classifyProxyRoute(List.of(
                        ChordRelicType.PRISM_RIBBON, ChordRelicType.STARFALL_PENDANT), all));
        assertEquals(ChordPipelineEngine.ProxyRoute.RIBBON_MARK_ONLY,
                ChordPipelineEngine.classifyProxyRoute(List.of(
                        ChordRelicType.PRISM_RIBBON, ChordRelicType.PRISM_RIBBON), all));
        assertEquals(ChordPipelineEngine.ProxyRoute.NONE,
                ChordPipelineEngine.classifyProxyRoute(List.of(), all));
        assertEquals(ChordPipelineEngine.ProxyRoute.NONE,
                ChordPipelineEngine.classifyProxyRoute(null, all));

        // Disabled first slot is filtered before deciding the effective first slot.
        assertEquals(ChordRelicType.STARFALL_PENDANT,
                ChordPipelineEngine.effectiveFirstRelic(List.of(
                        ChordRelicType.PRISM_RIBBON, ChordRelicType.STARFALL_PENDANT),
                        r -> r != ChordRelicType.PRISM_RIBBON));
        assertEquals(ChordPipelineEngine.ProxyRoute.ROOT_CHAIN,
                ChordPipelineEngine.classifyProxyRoute(List.of(
                        ChordRelicType.PRISM_RIBBON, ChordRelicType.STARFALL_PENDANT),
                        r -> r != ChordRelicType.PRISM_RIBBON));
        assertEquals(ChordPipelineEngine.ProxyRoute.NONE,
                ChordPipelineEngine.classifyProxyRoute(List.of(ChordRelicType.PRISM_RIBBON),
                        r -> false));
        assertEquals(ChordRelicType.LUNAR_CHAKRAM,
                ChordPipelineEngine.effectiveFirstRelic(List.of(
                        ChordRelicType.PRISM_RIBBON, ChordRelicType.LUNAR_CHAKRAM,
                        ChordRelicType.PRISM_RIBBON),
                        r -> r == ChordRelicType.LUNAR_CHAKRAM));

        // validateSource is not relaxed: negative/out-of-range source slots stay invalid.
        List<ChordRelicType> chain = List.of(ChordRelicType.STARFALL_PENDANT,
                ChordRelicType.PRISM_RIBBON);
        ChordChainTicket negative = new ChordChainTicket(OWNER_A, null, 7L, chain, -1, 0, 0,
                4, 1.0F, 1.0F, 6.0F, 1.0F, 1.0F, 0, 0, true, true, false);
        assertFalse(ChordChainDispatcher.validateSource(negative, chain, all));

        String engine = readJava("core/ChordPipelineEngine.java");
        assertTrue(engine.contains("getDirectEntity()"));
        assertTrue(engine.contains("onProxyOwnerAttack"));
        assertTrue(engine.contains("ProxyRoute.RIBBON_MARK_ONLY"));
        assertTrue(engine.contains("triggerFromEmitter"));
        assertTrue(engine.contains("options.anchor = ChainAnchor.emitterPath"));
        assertTrue(engine.contains("forbidOverdriveCharge = true"));
        assertTrue(engine.contains("forbidSpindleCharge = true"));
        assertFalse(engine.contains("sourceIndex = -1"));

        String flail = readJava("core/ChordFlailManager.java");
        assertTrue(flail.contains("routeWeaponEquivalent"));
        assertTrue(flail.contains("requestRibbonStrike"));
        assertTrue(flail.contains("triggerFromEmitter"));
        assertTrue(flail.contains("ChordFlailManager"));
        assertFalse(flail.contains("new ChordChainTicket"));
    }

    @Test
    public void flailFirstRibbonMarkEquivalentAndPendingRequestMerge() {
        assertEquals(ChordPipelineEngine.ProxyRoute.RIBBON_MARK_ONLY,
                ChordPipelineEngine.classifyProxyRoute(List.of(
                        ChordRelicType.PRISM_RIBBON, ChordRelicType.STARFALL_PENDANT),
                        r -> true));
        assertEquals(ChordPipelineEngine.ProxyRoute.ROOT_CHAIN,
                ChordPipelineEngine.classifyProxyRoute(List.of(
                        ChordRelicType.YOYO_GLOVE, ChordRelicType.PRISM_RIBBON),
                        r -> true));
        assertEquals(120, ChordCompanionManager.ribbonMarkDurationTicks());
        assertTrue(ChordCompanionManager.isRibbonMarkActive(120L, 119L));
        assertFalse(ChordCompanionManager.isRibbonMarkActive(120L, 120L));
        assertEquals(120.0F, ChordCompanionManager.ribbonDamageAgainstMark(100.0F, true),
                1.0E-4F);
        assertEquals(100.0F, ChordCompanionManager.ribbonDamageAgainstMark(100.0F, false),
                1.0E-4F);
        assertEquals(0, ChordCompanionManager.mergePendingRibbonRequests(0, false));
        assertEquals(1, ChordCompanionManager.mergePendingRibbonRequests(0, true));
        assertEquals(1, ChordCompanionManager.mergePendingRibbonRequests(1, true));
        assertEquals(1, ChordCompanionManager.mergePendingRibbonRequests(1, false));
        int glide = ChordCompanionManager.ribbonGlideTicks();
        assertTrue(glide >= 6 && glide <= 9);
    }

    // ------------------------------------------------------------------
    // ChainAnchor traversal
    // ------------------------------------------------------------------

    @Test
    public void chainAnchorCarriesEmitterImpactTargetThroughTickets() throws Exception {
        Vec3 emitter = new Vec3(1.0D, 2.0D, 3.0D);
        Vec3 impact = new Vec3(9.0D, 8.0D, 7.0D);
        ChainAnchor anchor = ChainAnchor.impactPoint(emitter, impact, 42);
        assertEquals(ChainAnchor.AnchorKind.IMPACT_POINT, anchor.kind());
        assertEquals(emitter, anchor.origin());
        assertEquals(emitter, anchor.emitterPos());
        assertEquals(impact, anchor.impact());
        assertEquals(impact, anchor.impactPos());
        assertEquals(42, anchor.targetEntityId());
        ChainAnchor legacy = ChainAnchor.emitterPath(emitter);
        assertEquals(-1, legacy.targetEntityId());
        assertEquals(emitter, legacy.emitterPos());
        assertEquals(emitter, legacy.impactPos());
        ChainAnchor targeted = legacy.withTargetEntity(7);
        assertEquals(7, targeted.targetEntityId());
        assertEquals(emitter, targeted.emitterPos());
        ChainAnchor moved = anchor.withEmitterPos(new Vec3(4.0D, 5.0D, 6.0D));
        assertEquals(new Vec3(4.0D, 5.0D, 6.0D), moved.emitterPos());
        assertEquals(impact, moved.impactPos());

        List<ChordRelicType> chain = List.of(ChordRelicType.YOYO_GLOVE,
                ChordRelicType.PRISM_RIBBON, ChordRelicType.STAR_WRATH);
        ChordChainTicket anchored = ChordChainDispatcher.issueRootFromSlot(OWNER_A, null, chain,
                0, 8, 1.0F, 1.0F, 6.0F, 1.0F, 1.0F, 0, 0,
                true, true, false, anchor);
        assertNotNull(anchored);
        assertTrue(anchored.anchor() == anchor);
        assertTrue(anchored.withAnchor(anchor).anchor() == anchor);
        assertTrue(anchored.deriveNext(1, 8, 1.0F, 1.0F, false, false, false)
                .anchor() == anchor);
        assertTrue(anchored.advancePast(ChordRelicType.PRISM_RIBBON, 8, 1.0F, 1.0F,
                false, false, false).anchor() == anchor);
        assertEquals(42, anchored.anchor().targetEntityId());
        ChordChainTicket legacyTicket = ChordChainDispatcher.issueFromChain(OWNER_A, null,
                chain, 0, 0, 5L, 8, 1.0F, 1.0F, 6.0F, 1.0F, 1.0F, 0, 0,
                true, true, false);
        assertNull(legacyTicket.anchor());

        String engine = readJava("core/ChordPipelineEngine.java");
        assertTrue(engine.contains("options.anchor = ticket.anchor()"));
        assertTrue(engine.contains("ctx.anchor"));
        assertTrue(engine.contains("applyChainAnchor"));
        assertTrue(engine.contains("ctx.anchor.targetEntityId()"));
        assertTrue(engine.contains("ChainContext root = new ChainContext"));
    }

    // ------------------------------------------------------------------
    // Yoyo contract
    // ------------------------------------------------------------------

    @Test
    public void yoyoBlindBoxTwoDistinctBallsTwoWeightsAndElementBudgets() {
        Set<Integer> allSeen = new HashSet<>();
        for (long seed = 1L; seed <= 200L; seed++) {
            List<ChordCompanionManager.YoyoStyle> styles =
                    ChordCompanionManager.rollYoyoStyles(RandomSource.create(seed));
            assertEquals(2, styles.size());
            assertNotNull(styles.get(0));
            assertNotNull(styles.get(1));
            assertFalse("Second yoyo style must differ from first",
                    styles.get(0) == styles.get(1));
            allSeen.add(styles.get(0).ordinal());
            allSeen.add(styles.get(1).ordinal());
            for (int draw = 0; draw < 8; draw++) {
                ChordCompanionManager.YoyoStyle second =
                        ChordCompanionManager.rollDistinctSecond(styles.get(0),
                                RandomSource.create(seed * 131L + draw));
                assertFalse(second == styles.get(0));
            }
        }
        assertEquals(5, ChordCompanionManager.YoyoStyle.values().length);
        assertEquals(5, allSeen.size());
        assertEquals(2, ChordCompanionManager.clampYoyoCount(5));
        assertEquals(2, ChordCompanionManager.clampCounterweightCount(5));
        assertEquals(0, ChordCompanionManager.clampYoyoCount(-1));
        assertEquals(0, ChordCompanionManager.clampCounterweightCount(-1));

        assertTrue(ChordCompanionManager.isYoyoContactReady(-1L, 100L));
        assertFalse(ChordCompanionManager.isYoyoContactReady(100L, 107L));
        assertTrue(ChordCompanionManager.isYoyoContactReady(100L, 108L));

        assertEquals(0.5F, ChordCompanionManager.applyCrimsonHealCap(1.5F, 1.0F), 1.0E-5F);
        assertEquals(0.0F, ChordCompanionManager.applyCrimsonHealCap(2.0F, 1.0F), 1.0E-5F);
        assertEquals(0.25F, ChordCompanionManager.applyCrimsonHealCap(0.0F, 0.25F), 1.0E-5F);

        // Breaker Prism (+15%) and Sunder Plume (+20%) same-category take higher + refresh time.
        ChordSunderManager.VulnerabilityResolution mergedHigh =
                ChordSunderManager.resolveVulnerabilityBonus(0.20F, 200L, 0.15F, 240L, 100L);
        assertEquals(0.20F, mergedHigh.bonus, 1.0E-6F);
        assertEquals(240L, mergedHigh.expireTick);
        ChordSunderManager.VulnerabilityResolution mergedRefresh =
                ChordSunderManager.resolveVulnerabilityBonus(0.15F, 200L, 0.20F, 160L, 100L);
        assertEquals(0.20F, mergedRefresh.bonus, 1.0E-6F);
        assertEquals(200L, mergedRefresh.expireTick);
        ChordSunderManager.VulnerabilityResolution expired =
                ChordSunderManager.resolveVulnerabilityBonus(0.25F, 90L, 0.15F, 150L, 100L);
        assertEquals(0.15F, expired.bonus, 1.0E-6F);
        assertEquals(150L, expired.expireTick);
    }

    // ------------------------------------------------------------------
    // Lunar Chakram contract
    // ------------------------------------------------------------------

    @Test
    public void lunarChakramSixCapDecay24tForceRecallSheathAndVersionGuards() {
        assertEquals(6, ChordCompanionManager.clampSecondaryChakrams(9));
        assertEquals(3, ChordCompanionManager.clampSecondaryChakrams(3));
        assertEquals(0, ChordCompanionManager.clampSecondaryChakrams(-2));
        assertEquals(6, ChordCompanionManager.addIdleLayers(4, 4));
        assertEquals(3, ChordCompanionManager.addIdleLayers(3, 0));
        assertTrue(ChordCompanionManager.shouldStartChakramDecay(6, 100L, 200L));
        assertFalse(ChordCompanionManager.shouldStartChakramDecay(6, 100L, 199L));
        assertFalse(ChordCompanionManager.shouldStartChakramDecay(0, 100L, 999L));
        assertTrue(ChordCompanionManager.shouldForceRecallChakram(100L, 124L));
        assertFalse(ChordCompanionManager.shouldForceRecallChakram(100L, 123L));
        assertTrue(ChordCompanionManager.shouldForceRecallByAge(24));
        assertFalse(ChordCompanionManager.shouldForceRecallByAge(23));

        int nearTrip = ChordCompanionManager.chakramRoundTripTicks(2.0D);
        int farTrip = ChordCompanionManager.chakramRoundTripTicks(10.0D);
        assertTrue("Closer target must round-trip faster", nearTrip < farTrip);
        assertTrue(nearTrip >= 4 && farTrip <= 24);
        assertTrue(ChordCompanionManager.isWithinSheathRange(1.99D));
        assertTrue(ChordCompanionManager.isWithinSheathRange(2.0D));
        assertFalse(ChordCompanionManager.isWithinSheathRange(2.01D));
        assertFalse(ChordCompanionManager.isWithinSheathRange(-0.1D));

        assertTrue(ChordCompanionManager.acceptReturnEvent(3, 3));
        assertFalse("Late return from old instance must not unlock the next cast",
                ChordCompanionManager.acceptReturnEvent(3, 2));
        assertFalse(ChordCompanionManager.acceptReturnEvent(0, 0));

        Set<Integer> volleySettled = new HashSet<>();
        assertTrue(ChordCompanionManager.markVolleyTarget(volleySettled, 55));
        assertFalse("Same volley target settles only once",
                ChordCompanionManager.markVolleyTarget(volleySettled, 55));
        assertTrue(ChordCompanionManager.markVolleyTarget(volleySettled, 56));
        assertEquals(12.5F, ChordCompanionManager.mergeSecondaryVolleyDamage(10.0F, 2.5F),
                1.0E-5F);
        assertEquals(10.0F, ChordCompanionManager.mergeSecondaryVolleyDamage(10.0F, -2.0F),
                1.0E-5F);
    }

    // ------------------------------------------------------------------
    // Star Chain Flail rope physics and cleanup helpers
    // ------------------------------------------------------------------

    @Test
    public void flailTwelveBlockRopeHangsDragsProjectsAndDedupesRecall() {
        assertEquals(12.0D, ChordFlailManager.MAX_ROPE_LENGTH, 1.0E-6D);
        assertEquals(280, ChordFlailManager.MAX_LIFETIME_TICKS);
        assertEquals(10, ChordFlailManager.PULSE_INTERVAL_TICKS);
        assertEquals(32.0D, ChordFlailManager.MAX_TELEPORT_DISTANCE, 1.0E-6D);

        // Pit hanging: gravity swings the head until the 12-block rope hangs taut.
        Vec3 hand = new Vec3(0.0D, 64.0D, 0.0D);
        Vec3 pos = hand;
        Vec3 vel = new Vec3(2.0D, 0.0D, 0.0D);
        boolean sawClamped = false;
        boolean sawTaut = false;
        double maxDistance = 0.0D;
        for (int i = 0; i < 320; i++) {
            ChordFlailManager.RopeStep step = ChordFlailManager.stepRope(pos, vel, hand,
                    ChordFlailManager.DEFAULT_GRAVITY, ChordFlailManager.MAX_ROPE_LENGTH);
            pos = step.position;
            vel = step.velocity;
            assertTrue(Double.isFinite(pos.x) && Double.isFinite(pos.y)
                    && Double.isFinite(pos.z));
            assertTrue("Rope must never exceed 12 blocks",
                    pos.distanceTo(hand) <= ChordFlailManager.MAX_ROPE_LENGTH + 1.0E-6D);
            maxDistance = Math.max(maxDistance, step.distance);
            sawClamped |= step.clamped;
            sawTaut |= step.taut;
        }
        assertTrue(sawClamped);
        assertTrue(sawTaut);
        assertTrue(pos.y < hand.y);
        assertEquals(ChordFlailManager.MAX_ROPE_LENGTH, maxDistance, 1.0E-6D);

        // Over-length projection keeps tangential swing velocity and drops outward radial velocity.
        Vec3 head = new Vec3(12.0D, 0.0D, 0.0D);
        Vec3 swingVel = new Vec3(3.0D, 2.0D, 0.0D);
        ChordFlailManager.RopeStep projected = ChordFlailManager.stepRope(head, swingVel,
                Vec3.ZERO, 0.045D, 12.0D);
        assertTrue(projected.clamped);
        assertTrue(projected.taut);
        assertTrue(projected.radialClipped > 0.0D);
        assertEquals(12.0D, projected.position.length(), 1.0E-6D);
        Vec3 radialDir = projected.position.normalize();
        assertTrue("Outward radial velocity must be removed",
                projected.velocity.dot(radialDir) <= 1.0E-6D);
        assertTrue("Tangential swing velocity must survive",
                Math.abs(projected.velocity.y) > 1.0D);

        // Owner walking away drags the head along the new hand anchor.
        Vec3 movedHand = new Vec3(20.0D, 0.0D, 0.0D);
        ChordFlailManager.RopeStep dragged = ChordFlailManager.stepRope(Vec3.ZERO,
                Vec3.ZERO, movedHand, 0.045D, 12.0D);
        assertTrue(dragged.clamped);
        assertEquals(12.0D, dragged.position.distanceTo(movedHand), 1.0E-6D);

        assertTrue(ChordFlailManager.shouldTautPulse(false, true, -1L, 100L));
        assertFalse(ChordFlailManager.shouldTautPulse(true, true, -1L, 101L));
        assertFalse(ChordFlailManager.shouldTautPulse(false, false, -1L, 101L));
        assertFalse(ChordFlailManager.shouldTautPulse(false, true, 100L, 105L, 10));
        assertTrue(ChordFlailManager.shouldTautPulse(false, true, 100L, 110L, 10));

        assertTrue(ChordFlailManager.shouldPulse(10L));
        assertTrue(ChordFlailManager.shouldPulse(20L));
        assertFalse(ChordFlailManager.shouldPulse(11L));
        assertFalse(ChordFlailManager.shouldPulse(0L));
        assertFalse(ChordFlailManager.shouldForceEnd(279L));
        assertTrue(ChordFlailManager.shouldForceEnd(280L));
        assertFalse(ChordFlailManager.exceedsTeleportDistance(Vec3.ZERO,
                new Vec3(32.0D, 0.0D, 0.0D)));
        assertTrue(ChordFlailManager.exceedsTeleportDistance(Vec3.ZERO,
                new Vec3(32.01D, 0.0D, 0.0D)));

        Set<Integer> recallSeen = new HashSet<>();
        assertEquals(3, ChordFlailManager.countDedupedRecallHits(recallSeen,
                List.of(1, 2, 1, 2, 3)));
        assertEquals(0, ChordFlailManager.countDedupedRecallHits(recallSeen,
                List.of(1, 2, 3)));
        assertTrue(ChordFlailManager.dedupeRecallTarget(recallSeen, 4));
        assertFalse(ChordFlailManager.dedupeRecallTarget(recallSeen, 4));

        assertFalse(ChordFlailManager.canActivate(false, true, true));
        assertFalse(ChordFlailManager.canActivate(true, false, true));
        assertFalse(ChordFlailManager.canActivate(true, true, false));
        assertTrue(ChordFlailManager.canActivate(true, true, true));
        assertTrue(ChordFlailManager.shouldClearForMainHandSwitch(true, false));
        assertFalse(ChordFlailManager.shouldClearForMainHandSwitch(true, true));
        assertFalse(ChordFlailManager.shouldClearForMainHandSwitch(false, false));
        assertEquals(0, ChordFlailManager.activeCountForTest());
    }

    // ------------------------------------------------------------------
    // Snapshot codec, cache and cleanup
    // ------------------------------------------------------------------

    @Test
    public void companionSnapshotCodecCacheRejectionAndCleanup() {
        S2CChordCompanionSnapshotPacket packet = sampleSnapshot(OWNER_A, 501, 1700L, 7);
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        packet.encode(buf);
        S2CChordCompanionSnapshotPacket decoded =
                S2CChordCompanionSnapshotPacket.decode(buf);
        assertEquals(OWNER_A, decoded.ownerId);
        assertEquals(501, decoded.ownerEntityId);
        assertEquals(1700L, decoded.serverTick);
        assertEquals(7, decoded.stateVersion);
        assertEquals(2, decoded.yoyos.size());
        assertEquals(0, decoded.yoyos.get(0).styleOrdinal);
        assertEquals(1, decoded.yoyos.get(1).styleOrdinal);
        assertEquals(2, decoded.counterweights.size());
        assertEquals(1.5F, decoded.counterweights.get(1).phase(), 1.0E-5F);
        assertEquals(6, decoded.chakram.idleLayers);
        assertEquals(1.25F, decoded.chakram.idlePhase, 1.0E-5F);
        assertEquals(70, decoded.chakram.decayRemainingTicks);
        assertEquals(2, decoded.chakram.blades.size());
        assertTrue(decoded.chakram.blades.get(1).returning());
        assertEquals(42, decoded.chakram.blades.get(1).targetId());
        assertTrue(decoded.flail.active);
        assertEquals(9.5F, decoded.flail.ropeLength, 1.0E-5F);
        assertTrue(decoded.flail.tautPulse);
        assertEquals(555, decoded.flail.targetId);
        assertTrue(decoded.ribbon.active);
        assertEquals(3, decoded.ribbon.samples.size());
        assertTrue(decoded.ribbon.markActive);
        assertEquals(777, decoded.ribbon.markTargetId);
        assertEquals(0xFF8EF0, decoded.ribbon.markHue);
        assertEquals(999, decoded.ribbon.markExpireTick);
        assertFalse(decoded.isEmpty());

        // Over-cap lists are defensively bounded on construction.
        List<S2CChordCompanionSnapshotPacket.YoyoSnapshot> manyYoyos = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            manyYoyos.add(new S2CChordCompanionSnapshotPacket.YoyoSnapshot(i, 0,
                    i, i, i, 0.0F, i));
        }
        S2CChordCompanionSnapshotPacket capped = new S2CChordCompanionSnapshotPacket(
                OWNER_A, 1, 1L, 1, manyYoyos, List.of(), null, null, null);
        assertEquals(S2CChordCompanionSnapshotPacket.MAX_YOYOS, capped.yoyos.size());

        S2CChordCompanionSnapshotPacket destroyed =
                S2CChordCompanionSnapshotPacket.destroyed(OWNER_A, 501, 1800L, 8);
        assertTrue(destroyed.isEmpty());
        assertTrue(S2CChordCompanionSnapshotPacket.shouldAcceptForCache(null, packet));
        assertFalse(S2CChordCompanionSnapshotPacket.shouldAcceptForCache(packet, null));
        assertTrue(S2CChordCompanionSnapshotPacket.shouldAcceptForCache(packet,
                sampleSnapshot(OWNER_A, 501, 1702L, 7)));
        assertFalse(S2CChordCompanionSnapshotPacket.shouldAcceptForCache(packet,
                sampleSnapshot(OWNER_A, 501, 1699L, 99)));
        assertTrue(S2CChordCompanionSnapshotPacket.shouldAcceptForCache(packet,
                sampleSnapshot(OWNER_A, 501, 1700L, 8)));
        assertFalse(S2CChordCompanionSnapshotPacket.shouldAcceptForCache(packet,
                sampleSnapshot(OWNER_A, 501, 1700L, 6)));
        assertTrue(S2CChordCompanionSnapshotPacket.shouldAcceptForCache(packet,
                sampleSnapshot(OWNER_B, 502, 1600L, 1)));

        AtomicInteger handled = new AtomicInteger();
        ChordClientBridge.setCompanionSnapshotHandler(p -> handled.incrementAndGet());
        ChordClientBridge.dispatchCompanionSnapshot(packet);
        assertEquals(1, handled.get());
        assertNotNull(ChordClientBridge.getCompanionSnapshot(OWNER_A));
        // Older tick/version is rejected before touching cache or renderer.
        ChordClientBridge.dispatchCompanionSnapshot(
                sampleSnapshot(OWNER_A, 501, 1699L, 1));
        assertEquals(1, handled.get());
        assertEquals(1700L,
                ChordClientBridge.getCompanionSnapshot(OWNER_A).serverTick);
        // Newer empty snapshot removes the cache entry and notifies renderer cleanup.
        S2CChordCompanionSnapshotPacket empty =
                S2CChordCompanionSnapshotPacket.destroyed(OWNER_A, 501, 1702L, 9);
        ChordClientBridge.dispatchCompanionSnapshot(empty);
        assertEquals(2, handled.get());
        ChordClientBridge.dispatchCompanionSnapshot(packet);
        assertEquals(2, handled.get());
        assertNull(ChordClientBridge.getCompanionSnapshot(OWNER_A));
        ChordClientBridge.dispatchCompanionSnapshot(null);
        assertEquals(2, handled.get());

        // Manager cleanup clears all runtime owners/marks.
        ChordCompanionManager.clearRuntimeState();
        ChordFlailManager.clearRuntimeState();
        assertEquals(0, ChordFlailManager.activeCountForTest());
        assertEquals(-1, ChordCompanionManager.ribbonMarkHue(OWNER_A));
        assertEquals(0L, ChordCompanionManager.ribbonMarkExpireTick(OWNER_A));
        assertNull(ChordCompanionManager.getMarkedTargetForTest(OWNER_A));
    }

    // ------------------------------------------------------------------
    // Sculta OBJ meshes
    // ------------------------------------------------------------------

    @Test
    public void scultaThreeObjMeshesMatchGroupTriBoundsWatertightAndParser() throws Exception {
        ObjStats yoyo = inspectObj("yoyo.obj", List.of("disc", "hub", "rim"), 80, 104);
        ObjStats chakram = inspectObj("chakram.obj",
                List.of("blade", "facet", "core"), 48, 64);
        ObjStats flail = inspectObj("flail_head.obj",
                List.of("shell", "core", "crown", "socket"), 96, 144);
        assertEquals(3, yoyo.groups.size());
        assertEquals(3, chakram.groups.size());
        assertEquals(4, flail.groups.size());

        String registry = readJava("client/ChordObjMeshRegistry.java");
        assertTrue(registry.contains("mesh(manager,\"yoyo\",\"disc\",\"hub\",\"rim\")"));
        assertTrue(registry.contains(
                "mesh(manager,\"chakram\",\"blade\",\"facet\",\"core\")"));
        assertTrue(registry.contains(
                "mesh(manager,\"flail_head\",\"shell\",\"core\",\"crown\",\"socket\")"));
        assertTrue(registry.contains("fallback") || registry.contains("return null")
                || registry.contains("ChordObjMesh yoyo"));

        // Exercise the real client OBJ parser (watertight/winding/polygon checks).
        Class<?> meshClass = Class.forName("com.chordmod.chord.client.ChordObjMesh");
        Method parse = meshClass.getDeclaredMethod("parse", BufferedReader.class);
        parse.setAccessible(true);
        for (String name : List.of("yoyo.obj", "chakram.obj", "flail_head.obj")) {
            Path path = Path.of("src/main/resources/assets/chord/fx_meshes", name);
            try (BufferedReader reader = Files.newBufferedReader(path,
                    StandardCharsets.UTF_8)) {
                assertNotNull("ChordObjMesh rejected " + name,
                        parse.invoke(null, reader));
            }
        }
    }

    // ------------------------------------------------------------------
    // helpers
    // ------------------------------------------------------------------

    private static void assertCompanion(ChordRelicType type, String id, ChordDomain domain,
                                        String subBranch, int primary, int secondary,
                                        String symbol, boolean airSwing,
                                        boolean candyWorld) {
        assertEquals(id, type.id());
        assertEquals(domain, type.domain());
        assertEquals(subBranch, type.subBranchId());
        assertEquals(primary, type.primaryColor());
        assertEquals(secondary, type.secondaryColor());
        assertEquals(symbol, type.symbol());
        assertFalse(type.isBlade());
        assertEquals(airSwing, type.isAirSwingStarter());
        assertFalse(type.isDomainKeystone());
        assertEquals(candyWorld, type.isCandyWorld());
        assertNotNull(ChordRelicType.byId(id));
        assertNull(ChordRelicType.byId("star_chain_flail"));
    }

    private static S2CChordCompanionSnapshotPacket sampleSnapshot(UUID ownerId, int entityId,
                                                                 long tick, int version) {
        List<S2CChordCompanionSnapshotPacket.YoyoSnapshot> yoyos = List.of(
                new S2CChordCompanionSnapshotPacket.YoyoSnapshot(11, 0, 1.0F, 2.0F, 3.0F,
                        45.0F, 10),
                new S2CChordCompanionSnapshotPacket.YoyoSnapshot(12, 1, 4.0F, 5.0F, 6.0F,
                        -30.0F, 12));
        List<S2CChordCompanionSnapshotPacket.CounterweightSnapshot> weights = List.of(
                new S2CChordCompanionSnapshotPacket.CounterweightSnapshot(21, 0, 0.25F,
                        1.0F, 1.0F, 1.0F),
                new S2CChordCompanionSnapshotPacket.CounterweightSnapshot(22, 1, 1.5F,
                        2.0F, 2.0F, 2.0F));
        List<S2CChordCompanionSnapshotPacket.ChakramBladeSnapshot> blades = List.of(
                new S2CChordCompanionSnapshotPacket.ChakramBladeSnapshot(31, 3,
                        5.0F, 6.0F, 7.0F, 0.1F, 0.2F, 0.3F, (byte) 2, false, 5, 42),
                new S2CChordCompanionSnapshotPacket.ChakramBladeSnapshot(32, 3,
                        8.0F, 9.0F, 10.0F, -0.1F, -0.2F, -0.3F, (byte) 4, true, 9, 42));
        S2CChordCompanionSnapshotPacket.ChakramState chakram =
                new S2CChordCompanionSnapshotPacket.ChakramState(6, 1.25F, 70, blades);
        S2CChordCompanionSnapshotPacket.FlailState flail =
                new S2CChordCompanionSnapshotPacket.FlailState(true,
                        11.0F, 12.0F, 13.0F, 0.4F, -0.5F, 0.6F, (byte) 1, 9.5F,
                        true, 20, 555);
        List<S2CChordCompanionSnapshotPacket.RibbonSample> samples = List.of(
                new S2CChordCompanionSnapshotPacket.RibbonSample(1.0F, 2.0F, 3.0F, 1),
                new S2CChordCompanionSnapshotPacket.RibbonSample(2.0F, 3.0F, 4.0F, 2),
                new S2CChordCompanionSnapshotPacket.RibbonSample(3.0F, 4.0F, 5.0F, 3));
        S2CChordCompanionSnapshotPacket.RibbonState ribbon =
                new S2CChordCompanionSnapshotPacket.RibbonState(true,
                        7.0F, 8.0F, 9.0F, 0.2F, 0.3F, 0.4F, (byte) 1, samples,
                        true, 777, 0xFF8EF0, 999);
        return new S2CChordCompanionSnapshotPacket(ownerId, entityId, tick, version,
                yoyos, weights, chakram, flail, ribbon);
    }

    private static final class ObjStats {
        final Set<String> groups = new HashSet<>();
        final Map<String, Double> groupVolume = new HashMap<>();
        int triangles;
        int vertices;
    }

    private static ObjStats inspectObj(String name, List<String> requiredGroups,
                                       int minTris, int maxTris) throws Exception {
        Path path = Path.of("src/main/resources/assets/chord/fx_meshes", name);
        assertTrue("Missing OBJ " + name, Files.exists(path));
        List<String> lines = Files.readAllLines(path, StandardCharsets.UTF_8);
        List<Vec3> verts = new ArrayList<>();
        Set<Long> directedEdges = new HashSet<>();
        Map<String, Double> volume = new HashMap<>();
        Set<String> groups = new HashSet<>();
        int triangles = 0;
        String group = "";
        for (String raw : lines) {
            String line = raw.split("#", 2)[0].trim();
            if (line.isEmpty()) {
                continue;
            }
            String[] f = line.split("\\s+");
            if (f[0].equals("o") || f[0].equals("g")) {
                group = f.length > 1 ? f[1] : "";
                groups.add(group);
            } else if (f[0].equals("v")) {
                double x = Double.parseDouble(f[1]);
                double y = Double.parseDouble(f[2]);
                double z = Double.parseDouble(f[3]);
                verts.add(new Vec3(x, z, -y));
            } else if (f[0].equals("f")) {
                int n = f.length - 1;
                assertTrue("Polygon too large in " + name, n >= 3 && n <= 4);
                int[] idx = new int[n];
                for (int i = 0; i < n; i++) {
                    String token = f[i + 1].split("/", 2)[0];
                    int v = Integer.parseInt(token);
                    v = v < 0 ? verts.size() + v : v - 1;
                    assertTrue(v >= 0 && v < verts.size());
                    idx[i] = v;
                }
                for (int i = 1; i < n - 1; i++) {
                    int a = idx[0], b = idx[i], c = idx[i + 1];
                    Vec3 va = verts.get(a), vb = verts.get(b), vc = verts.get(c);
                    Vec3 cross = vb.subtract(va).cross(vc.subtract(va));
                    assertTrue("Degenerate face in " + name, cross.length() > 1.0E-10D);
                    assertTrue("Directed edge reused in " + name,
                            directedEdges.add(edgeKey(a, b)));
                    assertTrue("Directed edge reused in " + name,
                            directedEdges.add(edgeKey(b, c)));
                    assertTrue("Directed edge reused in " + name,
                            directedEdges.add(edgeKey(c, a)));
                    volume.merge(group, va.dot(cross), Double::sum);
                    triangles++;
                }
            }
        }
        assertTrue("Non-manifold/open edge in " + name,
                directedEdges.stream().allMatch(e -> directedEdges.contains(
                        Long.rotateLeft(e, 32))));
        for (String required : requiredGroups) {
            assertTrue("Missing group " + required + " in " + name, groups.contains(required));
        }
        assertEquals("Unexpected groups in " + name, requiredGroups.size(), groups.size());
        for (String g : groups) {
            double v = volume.getOrDefault(g, 0.0D);
            assertTrue("Non-positive volume for group " + g + " in " + name, v > 0.0D);
        }
        assertTrue("Too few triangles in " + name, triangles >= minTris);
        assertTrue("Too many triangles in " + name, triangles <= maxTris);
        ObjStats stats = new ObjStats();
        stats.groups.addAll(groups);
        stats.groupVolume.putAll(volume);
        stats.triangles = triangles;
        stats.vertices = verts.size();
        return stats;
    }

    private static long edgeKey(int from, int to) {
        return (((long) from) << 32) ^ (to & 0xffffffffL);
    }

    private static final class StoredPng {
        final int width;
        final int height;

        StoredPng(int width, int height) {
            this.width = width;
            this.height = height;
        }
    }

    private static StoredPng readPngHeader(String relativeResource) throws Exception {
        byte[] bytes = Files.readAllBytes(Path.of("src/main/resources/assets/chord",
                relativeResource));
        assertTrue(bytes.length > 24);
        assertEquals((byte) 0x89, bytes[0]);
        assertEquals('P', bytes[1]);
        assertEquals('N', bytes[2]);
        assertEquals('G', bytes[3]);
        int width = ((bytes[16] & 0xFF) << 24) | ((bytes[17] & 0xFF) << 16)
                | ((bytes[18] & 0xFF) << 8) | (bytes[19] & 0xFF);
        int height = ((bytes[20] & 0xFF) << 24) | ((bytes[21] & 0xFF) << 16)
                | ((bytes[22] & 0xFF) << 8) | (bytes[23] & 0xFF);
        return new StoredPng(width, height);
    }

    private static void assertNoBom(String relativeResource) throws Exception {
        byte[] bytes = Files.readAllBytes(Path.of("src/main/resources", relativeResource));
        assertFalse("UTF-8 BOM found in " + relativeResource,
                bytes.length >= 3 && (bytes[0] & 0xFF) == 0xEF
                        && (bytes[1] & 0xFF) == 0xBB && (bytes[2] & 0xFF) == 0xBF);
    }

    private static String readResource(String relativePath) throws Exception {
        return Files.readString(Path.of("src/main/resources", relativePath),
                StandardCharsets.UTF_8);
    }

    private static String readJava(String relativePath) throws Exception {
        return Files.readString(Path.of("src/main/java/com/chordmod/chord", relativePath),
                StandardCharsets.UTF_8);
    }

    @Test
    public void companionRuntimeRegressionGuards() throws Exception {
        String manager = readJava("core/ChordCompanionManager.java");
        String engine = readJava("core/ChordPipelineEngine.java");
        String flail = readJava("core/ChordFlailManager.java");
        assertFalse(manager.contains(".phase + i * Math.PI"));
        assertTrue(manager.contains("chain.indexOf(ChordRelicType.PRISM_RIBBON)"));
        assertTrue(manager.contains("PlayerEvent.StartTracking"));
        assertTrue(manager.contains("LAST_SENT_NON_EMPTY.contains(ownerId)"));
        assertTrue(flail.contains("existing.heldStack == stack"));
        assertTrue(flail.contains("!ChordCompanionManager.hasRig(ownerId)"));
        assertTrue(engine.contains("float raidDamage = ctx.baseDamage * dmgMult;"));
        assertTrue(manager.contains("if (!blade.main && blade.ageTicks >= 40)"));
        String ticks = manager.substring(manager.indexOf("private static void tickYoyos"),
                manager.indexOf("private static void maybeBroadcast"));
        assertFalse(ticks.contains("sendDestroyedNearby("));
    }

    @Test
    public void companionItemLayersArePackaged() throws Exception {
        for (String id : List.of("star_chain_flail", "star_chain_flail_cast", "yoyo_glove",
                "prism_ribbon", "lunar_chakram")) {
            String root = "/assets/chord/";
            try (var input = getClass().getResourceAsStream(root+"textures/item/"+id+".png");
                 var model = getClass().getResourceAsStream(root+"models/item/"+id+".json")) {
                assertNotNull(id,input);
                assertNotNull(id,model);
                assertTrue(new String(model.readAllBytes(),StandardCharsets.UTF_8).contains("chord:item/"+id));
                var image=javax.imageio.ImageIO.read(input);
                assertEquals(16,image.getWidth());
                assertEquals(16,image.getHeight());
                var colors=new HashSet<Integer>();
                for (int x=0;x<16;x++) for (int y=0;y<16;y++) colors.add(image.getRGB(x,y));
                assertTrue(id,colors.size()>=8 && colors.contains(0));
            }
        }
    }

    @Test
    public void catenaryAndFrameNumerics() throws Exception {
        var geometry=Class.forName("com.chordmod.chord.client.ChordStrand");
        Method chain=geometry.getDeclaredMethod("chain",Vec3.class,Vec3.class,double.class,int.class);
        chain.setAccessible(true);
        for (Vec3 end : List.of(new Vec3(8,3,0),new Vec3(0,-6,0),new Vec3(.00002,4,0),
                new Vec3(12,0,0),new Vec3(13,0,0),Vec3.ZERO)) {
            Vec3[] path=(Vec3[])chain.invoke(null,Vec3.ZERO,end,12.,1024);
            assertEquals(Vec3.ZERO,path[0]);
            assertEquals(end,path[1024]);
            double length=0;
            for (int i=1;i<=1024;i++) length+=path[i-1].distanceTo(path[i]);
            assertEquals(Math.max(12,end.length()),length,.025);
        }
        Method transport=geometry.getDeclaredMethod("transport",Vec3.class,Vec3.class,Vec3.class);
        transport.setAccessible(true);
        Vec3 x=new Vec3(1,0,0),y=new Vec3(0,1,0);
        for (Vec3 next:List.of(x,x.scale(-1),y,new Vec3(.001,0,1).normalize())) {
            Vec3 n=(Vec3)transport.invoke(null,y,x,next);
            assertEquals(1,n.length(),1e-6);
            assertEquals(0,n.dot(next),1e-6);
        }
    }
}

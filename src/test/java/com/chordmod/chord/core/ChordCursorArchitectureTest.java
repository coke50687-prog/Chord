package com.chordmod.chord.core;

import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;
import static com.chordmod.chord.core.ChordRelicType.*;
import static org.junit.Assert.assertSame;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * Pure JUnit4 architecture tests for the external unified chain cursor.
 * Does not bootstrap Minecraft server/client state.
 */
public class ChordCursorArchitectureTest {
    private static final UUID OWNER = UUID.fromString("11111111-2222-3333-4444-555555555555");
    private static final Predicate<ChordRelicType> ALL_ENABLED = relic -> true;

    @Before
    public void setUp() {
        ChordChainDispatcher.resetRuntimeState();
    }

    private static ChordChainTicket ticket(long rootId, List<ChordRelicType> chain,
                                           int sourceIndex, int budget,
                                           boolean forbidOverdrive,
                                           boolean forbidSpindle,
                                           boolean forbidRevenant) {
        return ChordChainDispatcher.issueFromChain(OWNER, null, chain, sourceIndex, 0,
                rootId, budget, 1.0F, 1.0F, 6.0F, 1.0F, 1.0F, 0x123456,
                ChordDomain.BOTANIC.ordinal(), forbidOverdrive, forbidSpindle,
                forbidRevenant);
    }

    // ------------------------------------------------------------------
    // 1) Same-name multi-equip strictly advances by slot, never backwards
    // ------------------------------------------------------------------

    @Test
    public void sameNameMultiEquipAdvancesStrictlyBySlot() {
        UUID owner = OWNER;

        // Double Spore Lantern: the first spore must not bind to the trailing spore's slot.
        List<ChordRelicType> doubleSpore = List.of(
                ChordRelicType.SPORE_LANTERN,
                ChordRelicType.NECTAR_STING,
                ChordRelicType.SPORE_LANTERN,
                ChordRelicType.SUNDER_PLUME);
        ChordChainTicket sporeTicket = ticket(1L, doubleSpore, 0, 4, true, true, false);
        assertEquals(0, sporeTicket.sourceIndex());
        assertEquals(1, sporeTicket.nextIndex());
        assertEquals(List.of(ChordRelicType.NECTAR_STING,
                        ChordRelicType.SPORE_LANTERN,
                        ChordRelicType.SUNDER_PLUME),
                ChordChainDispatcher.resolveValidSuffix(sporeTicket, doubleSpore, ALL_ENABLED));
        ChordChainTicket pastSpore = sporeTicket.advancePast(ChordRelicType.SPORE_LANTERN,
                4, 1.0F, 1.0F, false, false, false);
        assertEquals(3, pastSpore.nextIndex());
        assertEquals(1, pastSpore.generation());
        assertEquals(List.of(ChordRelicType.SUNDER_PLUME), pastSpore.remainingChain());
        assertEquals(List.of(ChordRelicType.SUNDER_PLUME),
                ChordChainDispatcher.resolveValidSuffix(pastSpore, doubleSpore, ALL_ENABLED));
        // If there is no later same-name slot, the cursor stays put and never rewinds.
        ChordChainTicket pastAgain = pastSpore.advancePast(ChordRelicType.SPORE_LANTERN,
                4, 1.0F, 1.0F, false, false, false);
        assertEquals(3, pastAgain.nextIndex());
        assertEquals(0, pastAgain.sourceIndex());

        // Nectar -> Hive -> Nectar -> Hive.
        List<ChordRelicType> doubleHive = List.of(
                ChordRelicType.NECTAR_STING,
                ChordRelicType.FURY_HIVE,
                ChordRelicType.NECTAR_STING,
                ChordRelicType.FURY_HIVE);
        ChordChainTicket hiveTicket = ticket(2L, doubleHive, 0, 8, true, true, false);
        assertEquals(List.of(ChordRelicType.FURY_HIVE,
                        ChordRelicType.NECTAR_STING,
                        ChordRelicType.FURY_HIVE),
                ChordChainDispatcher.resolveValidSuffix(hiveTicket, doubleHive, ALL_ENABLED));
        ChordChainTicket afterFirstHive = hiveTicket.advancePast(ChordRelicType.FURY_HIVE,
                8, 1.0F, 0.35F, false, false, false);
        assertEquals(2, afterFirstHive.nextIndex());
        assertEquals(List.of(ChordRelicType.NECTAR_STING, ChordRelicType.FURY_HIVE),
                ChordChainDispatcher.resolveValidSuffix(afterFirstHive, doubleHive, ALL_ENABLED));
        ChordChainTicket afterSecondHive = afterFirstHive.advancePast(ChordRelicType.FURY_HIVE,
                8, 1.0F, 0.35F, false, false, false);
        assertEquals(4, afterSecondHive.nextIndex());
        assertFalse(afterSecondHive.hasNext());
        assertTrue(afterSecondHive.remainingChain().isEmpty());

        // Hive -> Nectar -> Heavenly.
        List<ChordRelicType> hiveNectarHeavenly = List.of(
                ChordRelicType.FURY_HIVE,
                ChordRelicType.NECTAR_STING,
                ChordRelicType.HEAVENLY_TRIBULATION);
        ChordChainTicket fromHive = ticket(3L, hiveNectarHeavenly, 0, 8, true, true, false);
        assertEquals(List.of(ChordRelicType.NECTAR_STING,
                        ChordRelicType.HEAVENLY_TRIBULATION),
                ChordChainDispatcher.resolveValidSuffix(fromHive, hiveNectarHeavenly, ALL_ENABLED));
        ChordChainTicket afterNectar = fromHive.advancePast(ChordRelicType.NECTAR_STING,
                8, 1.0F, 0.35F, false, false, false);
        assertEquals(2, afterNectar.nextIndex());
        assertEquals(List.of(ChordRelicType.HEAVENLY_TRIBULATION),
                ChordChainDispatcher.resolveValidSuffix(afterNectar, hiveNectarHeavenly, ALL_ENABLED));

        // Nectar -> Heavenly -> Hive.
        List<ChordRelicType> nectarHeavenlyHive = List.of(
                ChordRelicType.NECTAR_STING,
                ChordRelicType.HEAVENLY_TRIBULATION,
                ChordRelicType.FURY_HIVE);
        ChordChainTicket fromNectar = ticket(4L, nectarHeavenlyHive, 0, 8, true, true, false);
        assertEquals(List.of(ChordRelicType.HEAVENLY_TRIBULATION,
                        ChordRelicType.FURY_HIVE),
                ChordChainDispatcher.resolveValidSuffix(fromNectar, nectarHeavenlyHive, ALL_ENABLED));
        ChordChainTicket atEnd = fromNectar.advancePast(ChordRelicType.FURY_HIVE,
                8, 1.0F, 0.35F, false, false, false);
        assertEquals(3, atEnd.nextIndex());
        assertFalse(atEnd.hasNext());

        // Double Grave Pact: each pact records its own slot.
        List<ChordRelicType> doubleGrave = List.of(
                ChordRelicType.GRAVE_PACT,
                ChordRelicType.NECTAR_STING,
                ChordRelicType.GRAVE_PACT,
                ChordRelicType.SUNDER_PLUME);
        ChordChainTicket firstGrave = ticket(5L, doubleGrave, 0, 4, true, true, true);
        ChordChainTicket secondGrave = ticket(6L, doubleGrave, 2, 4, true, true, true);
        assertEquals(0, firstGrave.sourceIndex());
        assertEquals(1, firstGrave.nextIndex());
        assertEquals(2, secondGrave.sourceIndex());
        assertEquals(3, secondGrave.nextIndex());
        assertEquals(List.of(ChordRelicType.NECTAR_STING,
                        ChordRelicType.GRAVE_PACT,
                        ChordRelicType.SUNDER_PLUME),
                ChordChainDispatcher.resolveValidSuffix(firstGrave, doubleGrave, ALL_ENABLED));
        assertEquals(List.of(ChordRelicType.SUNDER_PLUME),
                ChordChainDispatcher.resolveValidSuffix(secondGrave, doubleGrave, ALL_ENABLED));
        // Starting at the second pact, looking for GRAVE_PACT must not jump back to slot 0.
        ChordChainTicket secondGravePast = secondGrave.advancePast(ChordRelicType.GRAVE_PACT,
                4, 0.5F, 1.0F, false, false, false);
        assertEquals(3, secondGravePast.nextIndex());
        assertEquals(2, secondGravePast.sourceIndex());

        // Double Hollow Spindle: independent tickets keep their own anchor index.
        List<ChordRelicType> doubleSpindle = List.of(
                ChordRelicType.HOLLOW_SPINDLE,
                ChordRelicType.FURY_HIVE,
                ChordRelicType.HOLLOW_SPINDLE,
                ChordRelicType.NECTAR_STING);
        ChordChainTicket firstSpindle = ticket(7L, doubleSpindle, 0, 6, true, true, true);
        ChordChainTicket secondSpindle = ticket(8L, doubleSpindle, 2, 6, true, true, true);
        assertEquals(List.of(ChordRelicType.FURY_HIVE,
                        ChordRelicType.HOLLOW_SPINDLE,
                        ChordRelicType.NECTAR_STING),
                ChordChainDispatcher.resolveValidSuffix(firstSpindle, doubleSpindle, ALL_ENABLED));
        assertEquals(List.of(ChordRelicType.NECTAR_STING),
                ChordChainDispatcher.resolveValidSuffix(secondSpindle, doubleSpindle, ALL_ENABLED));
        ChordChainTicket firstSpindlePast = firstSpindle.advancePast(ChordRelicType.HOLLOW_SPINDLE,
                6, 1.0F, 1.0F, false, false, false);
        assertEquals(3, firstSpindlePast.nextIndex());
        assertEquals(0, firstSpindlePast.sourceIndex());
        ChordChainTicket secondSpindlePast = secondSpindle.advancePast(ChordRelicType.HOLLOW_SPINDLE,
                6, 1.0F, 1.0F, false, false, false);
        assertEquals(3, secondSpindlePast.nextIndex());
        assertEquals(2, secondSpindlePast.sourceIndex());
    }

    // ------------------------------------------------------------------
    // 2) Ticket snapshot is immutable and tamper-proof
    // ------------------------------------------------------------------

    @Test
    public void ticketSnapshotIsImmutableAndDefensive() {
        List<ChordRelicType> mutable = new ArrayList<>(List.of(
                ChordRelicType.SPORE_LANTERN,
                ChordRelicType.NECTAR_STING));
        ChordChainTicket ticket = ticket(10L, mutable, 0, 4, false, false, false);
        mutable.add(ChordRelicType.FURY_HIVE);
        mutable.set(0, ChordRelicType.GRAVE_PACT);
        assertEquals(List.of(ChordRelicType.SPORE_LANTERN, ChordRelicType.NECTAR_STING),
                ticket.chainSnapshot());

        try {
            ticket.chainSnapshot().add(ChordRelicType.SUNDER_PLUME);
            fail("chainSnapshot must be unmodifiable");
        } catch (UnsupportedOperationException expected) {
            // expected
        }
        try {
            ticket.remainingChain().clear();
            fail("remainingChain must be unmodifiable");
        } catch (UnsupportedOperationException expected) {
            // expected
        }

        // Requesting an earlier index is clamped monotonically forward, never rewound.
        ChordChainTicket clamped = ticket.deriveNext(0, 3, 1.0F, 1.0F,
                false, false, false);
        assertEquals(1, clamped.nextIndex());
        ChordChainTicket derived = ticket.deriveNext(2, 3, 1.0F, 1.0F,
                false, false, false);
        assertEquals(List.of(ChordRelicType.SPORE_LANTERN, ChordRelicType.NECTAR_STING),
                derived.chainSnapshot());
        assertEquals(List.of(ChordRelicType.SPORE_LANTERN, ChordRelicType.NECTAR_STING),
                ticket.chainSnapshot());
        assertEquals(1, ticket.nextIndex());
        assertEquals(2, derived.nextIndex());
    }

    // ------------------------------------------------------------------
    // 3) Forbid guard rails only ever accumulate (OR merge)
    // ------------------------------------------------------------------

    @Test
    public void guardFlagsOnlyAccumulate() {
        ChordChainTicket base = ticket(11L, List.of(
                ChordRelicType.SPORE_LANTERN,
                ChordRelicType.GRAVE_PACT,
                ChordRelicType.FURY_HIVE), 0, 4, true, false, false);

        ChordChainTicket derived = base.deriveNext(1, 4, 1.0F, 1.0F,
                false, true, false);
        assertTrue(derived.forbidOverdriveCharge());
        assertTrue(derived.forbidSpindleCharge());
        assertFalse(derived.forbidRevenantInfect());

        ChordChainTicket advanced = derived.advancePast(ChordRelicType.GRAVE_PACT,
                4, 1.0F, 1.0F, false, false, true);
        assertTrue(advanced.forbidOverdriveCharge());
        assertTrue(advanced.forbidSpindleCharge());
        assertTrue(advanced.forbidRevenantInfect());

        ChordChainTicket neverCleared = advanced.deriveNext(2, 4, 1.0F, 1.0F,
                false, false, false);
        assertTrue(neverCleared.forbidOverdriveCharge());
        assertTrue(neverCleared.forbidSpindleCharge());
        assertTrue(neverCleared.forbidRevenantInfect());

        ChordChainTicket freshRoot = advanced.withFreshRoot(99L, 4);
        assertTrue(freshRoot.forbidOverdriveCharge());
        assertTrue(freshRoot.forbidSpindleCharge());
        assertTrue(freshRoot.forbidRevenantInfect());
        assertEquals(0, freshRoot.generation());
        assertEquals(99L, freshRoot.rootChainId());

        ChordChainTicket clean = ticket(12L, List.of(
                ChordRelicType.SPORE_LANTERN,
                ChordRelicType.FURY_HIVE), 0, 4, false, false, false);
        assertFalse(clean.forbidOverdriveCharge());
        assertFalse(clean.forbidSpindleCharge());
        assertFalse(clean.forbidRevenantInfect());
    }

    // ------------------------------------------------------------------
    // 4) Mid-swap / unequip / disable truncates slot by slot
    // ------------------------------------------------------------------

    @Test
    public void midSwapUnequipAndDisableTruncateAtExactSlot() {
        List<ChordRelicType> snapshot = List.of(
                ChordRelicType.SPORE_LANTERN,
                ChordRelicType.NECTAR_STING,
                ChordRelicType.FURY_HIVE,
                ChordRelicType.SUNDER_PLUME);
        ChordChainTicket ticket = ticket(20L, snapshot, 0, 4, true, true, false);

        // Unchanged chain keeps the whole suffix.
        assertEquals(List.of(ChordRelicType.NECTAR_STING,
                        ChordRelicType.FURY_HIVE,
                        ChordRelicType.SUNDER_PLUME),
                ChordChainDispatcher.resolveValidSuffix(ticket, snapshot, ALL_ENABLED));

        // Source slot removed/shifted -> all downstream cancelled.
        List<ChordRelicType> sourceRemoved = List.of(
                ChordRelicType.NECTAR_STING,
                ChordRelicType.FURY_HIVE,
                ChordRelicType.SUNDER_PLUME);
        assertTrue(ChordChainDispatcher.resolveValidSuffix(ticket, sourceRemoved, ALL_ENABLED).isEmpty());

        // Source slot replaced -> all downstream cancelled.
        List<ChordRelicType> sourceReplaced = List.of(
                ChordRelicType.GRAVE_PACT,
                ChordRelicType.NECTAR_STING,
                ChordRelicType.FURY_HIVE,
                ChordRelicType.SUNDER_PLUME);
        assertTrue(ChordChainDispatcher.resolveValidSuffix(ticket, sourceReplaced, ALL_ENABLED).isEmpty());

        // Middle slot replaced by a different relic -> truncates immediately.
        List<ChordRelicType> firstNextChanged = List.of(
                ChordRelicType.SPORE_LANTERN,
                ChordRelicType.GRAVE_PACT,
                ChordRelicType.FURY_HIVE,
                ChordRelicType.SUNDER_PLUME);
        assertTrue(ChordChainDispatcher.resolveValidSuffix(ticket, firstNextChanged, ALL_ENABLED).isEmpty());

        // Second downstream slot changed: earlier matching slot survives, new item inherits nothing.
        List<ChordRelicType> secondNextChanged = List.of(
                ChordRelicType.SPORE_LANTERN,
                ChordRelicType.NECTAR_STING,
                ChordRelicType.SPORE_LANTERN,
                ChordRelicType.SUNDER_PLUME);
        assertEquals(List.of(ChordRelicType.NECTAR_STING),
                ChordChainDispatcher.resolveValidSuffix(ticket, secondNextChanged, ALL_ENABLED));

        // Middle slot unequipped (indices shift) -> truncates.
        List<ChordRelicType> unequippedMiddle = List.of(
                ChordRelicType.SPORE_LANTERN,
                ChordRelicType.FURY_HIVE,
                ChordRelicType.SUNDER_PLUME);
        assertTrue(ChordChainDispatcher.resolveValidSuffix(ticket, unequippedMiddle, ALL_ENABLED).isEmpty());

        // Disabled downstream relic truncates at that slot.
        Predicate<ChordRelicType> hiveDisabled =
                relic -> relic != ChordRelicType.FURY_HIVE;
        assertEquals(List.of(ChordRelicType.NECTAR_STING),
                ChordChainDispatcher.resolveValidSuffix(ticket, snapshot, hiveDisabled));

        // Disabled source slot cancels the whole suffix.
        Predicate<ChordRelicType> sporeDisabled =
                relic -> relic != ChordRelicType.SPORE_LANTERN;
        assertTrue(ChordChainDispatcher.resolveValidSuffix(ticket, snapshot, sporeDisabled).isEmpty());

        // Null/inactive/over-generation inputs produce an empty suffix.
        assertTrue(ChordChainDispatcher.resolveValidSuffix(null, snapshot, ALL_ENABLED).isEmpty());
        assertTrue(ChordChainDispatcher.resolveValidSuffix(ticket, null, ALL_ENABLED).isEmpty());
        ChordChainTicket lastSlotTicket = ticket(21L, snapshot, 3, 4, true, true, false);
        assertFalse(lastSlotTicket.hasNext());
        assertTrue(ChordChainDispatcher.resolveValidSuffix(lastSlotTicket, snapshot, ALL_ENABLED).isEmpty());
    }

    // ------------------------------------------------------------------
    // 5) Async generation hard cap
    // ------------------------------------------------------------------

    @Test
    public void asyncGenerationHasHardCap() {
        assertEquals(6, ChordChainTicket.MAX_GENERATION);
        List<ChordRelicType> chain = List.of(
                ChordRelicType.SPORE_LANTERN,
                ChordRelicType.NECTAR_STING,
                ChordRelicType.FURY_HIVE);
        ChordChainTicket capped = new ChordChainTicket(OWNER, null, 30L, chain, 0, 1, 6,
                4, 1.0F, 1.0F, 6.0F, 1.0F, 1.0F, 0, 0, true, true, false);
        assertTrue(capped.isWithinGenerationLimit());
        assertEquals(6, capped.generation());

        ChordChainTicket over = capped.deriveNext(1, 4, 1.0F, 1.0F,
                false, false, false);
        assertEquals(7, over.generation());
        assertFalse(over.isWithinGenerationLimit());
        assertTrue(ChordChainDispatcher.resolveValidSuffix(over, chain, ALL_ENABLED).isEmpty());

        ChordChainTicket overByAdvance = capped.advancePast(ChordRelicType.NECTAR_STING,
                4, 1.0F, 1.0F, false, false, false);
        assertEquals(7, overByAdvance.generation());
        assertFalse(overByAdvance.isWithinGenerationLimit());

        ChordChainTicket negative = new ChordChainTicket(OWNER, null, 31L, chain, 0, 1, -5,
                4, 1.0F, 1.0F, 6.0F, 1.0F, 1.0F, 0, 0, false, false, false);
        assertEquals(0, negative.generation());
        assertTrue(negative.isWithinGenerationLimit());
    }

    // ------------------------------------------------------------------
    private static final List<ChordRelicType> TREE =
            List.of(SPORE_LANTERN, NECTAR_STING, FURY_HIVE, SPORE_LANTERN);

    private static ChordChainTicket child(ChordChainTicket parent, List<ChordRelicType> live, int depth) {
        int count = ChordChainDispatcher.resolveValidSuffix(parent, live, ALL_ENABLED).size();
        return ChordChainTicket.atSlot(OWNER, null, parent.rootBudget(), parent.chainSnapshot(),
                parent.nextIndex() + depth, parent.generation() + 1, parent.validEnd(count),
                1, 1, 6, 1, 1, 0, 0, true, true, false);
    }

    @Test
    public void descendantsShareAbsoluteSlotsAndAllowance() {
        var spore = ticket(100, TREE, 0, 12, true, true, false);
        var root = spore.rootBudget();
        assertEquals(0, spore.sourceIndex());
        assertEquals(4, root.reserve(4));
        var bee = child(spore, TREE, 0);
        assertEquals(1, bee.sourceIndex());
        assertEquals(4, bee.endExclusive());
        assertEquals(4, bee.rootBudget().reserve(4));
        var red = bee.advancePast(FURY_HIVE, 100, 1, 1, false, false, false);
        assertEquals(1, red.sourceIndex());
        assertEquals(3, red.nextIndex());
        assertEquals(4, red.endExclusive());
        assertEquals(4, red.rootBudget().reserve(4));
        var last = child(red, TREE, 0);
        assertEquals(3, last.sourceIndex());
        assertEquals(4, last.endExclusive());
        assertTrue(ChordChainDispatcher.validateSource(last, TREE, ALL_ENABLED));
        assertFalse(last.hasNext());
        assertSame(root, last.rootBudget());
        assertEquals(0, root.remainingBranches());
        assertEquals(9, root.remainingDispatches());
    }

    @Test
    public void redBeeChecksSkippedSlotsIncludingHive() {
        var chain = List.of(NECTAR_STING, HEAVENLY_TRIBULATION, FURY_HIVE, SPORE_LANTERN);
        var red = ticket(101, chain, 0, 16, true, true, false)
                .advancePast(FURY_HIVE, 16, 1, 1, false, false, false);
        for (int slot : List.of(1, 2)) {
            var changed = new ArrayList<>(chain);
            changed.set(slot, GRAVE_PACT);
            assertFalse(ChordChainDispatcher.validateSource(red, changed, ALL_ENABLED));
            assertTrue(ChordChainDispatcher.resolveValidSuffix(red, changed, ALL_ENABLED).isEmpty());
            assertFalse(ChordChainDispatcher.validateSource(red, chain, r -> r != chain.get(slot)));
        }
    }

    @Test
    public void restoredGearCannotExtendChild() {
        var parent = ticket(102, TREE, 0, 12, true, true, false);
        var bee = child(parent, List.of(SPORE_LANTERN, NECTAR_STING, GRAVE_PACT), 0);
        assertEquals(2, bee.endExclusive());
        assertFalse(bee.hasNext());
        assertTrue(ChordChainDispatcher.resolveValidSuffix(bee, TREE, ALL_ENABLED).isEmpty());
        assertEquals(2, bee.advancePast(FURY_HIVE, 99, 1, 1, false, false, false).nextIndex());
        assertEquals(2, bee.deriveNext(99, 99, 1, 1, false, false, false).nextIndex());
        assertEquals(2, bee.withFreshRoot(103, 12).endExclusive());
    }

    @Test
    public void exhaustedRootCannotRevive() {
        var old = ticket(104, TREE, 0, 5, true, true, false);
        var root = old.rootBudget();
        assertEquals(0, root.reserve(-1));
        assertEquals(0, root.reserve(0));
        assertEquals(2, root.reserve(2));
        assertEquals(3, root.reserve(5));
        for (int i = 0; i < 257; i++) {
            assertEquals(1, ticket(200 + i, TREE, 0, 1, true, true, false).rootBudget().reserve(1));
        }
        assertEquals(0, child(old, TREE, 0).rootBudget().reserve(1));
        assertEquals(10, root.remainingDispatches());
    }

    @Test
    public void callbackOrderCannotResizeRootOrBypassDispatchCap() {
        for (boolean beeFirst : List.of(true, false)) {
            var spore = ticket(beeFirst ? 105 : 106, TREE, 0, 12, true, true, false);
            var bee = child(spore, TREE, 0);
            for (var body : beeFirst ? List.of(bee, spore) : List.of(spore, bee)) {
                assertEquals(12, body.maxBranchBudget());
                int slice = body == bee ? 4 : 3;
                assertEquals(slice, body.rootBudget().reserve(slice));
            }
            assertEquals(5, spore.rootBudget().remainingBranches());
            assertEquals(5, bee.rootBudget().reserve(10));
        }
        var root = new ChordChainTicket.RootBudget(107, 100);
        for (int i = 0; i < 12; i++) assertEquals(1, root.reserve(1));
        assertEquals(0, root.reserve(1));
        assertEquals(88, root.remainingBranches());
    }

    @Test
    public void firstSpindleAnchorStaysFrozen() {
        var chain = List.of(HOLLOW_SPINDLE, HOLLOW_SPINDLE);
        var first = ticket(108, chain, 0, 4, true, true, false);
        var second = ticket(109, chain, 1, 4, true, true, false);
        var core = ChordSpindleManager.selectCore(null, first);
        assertSame(core, ChordSpindleManager.selectCore(core, second));
        assertSame(first, core.ticket);
        var changed = List.of(GRAVE_PACT, HOLLOW_SPINDLE);
        assertFalse(ChordChainDispatcher.validateSource(core.ticket, changed, ALL_ENABLED));
        assertTrue(ChordChainDispatcher.validateSource(second, changed, ALL_ENABLED));
        core.fired.set(true);
        assertSame(second, ChordSpindleManager.selectCore(core, second).ticket);
    }

    @Test
    public void infectionsIsolatePlayerSlotAndTicket() {
        var entries = new java.util.HashMap<ChordRevenantManager.InfectionKey,
                ChordRevenantManager.InfectionEntry>();
        var chain = List.of(GRAVE_PACT, GRAVE_PACT);
        UUID other = new UUID(0, 2);
        for (UUID owner : List.of(OWNER, other)) {
            for (int slot = 0; slot < 2; slot++) {
                var t = ChordChainDispatcher.issueFromChain(owner, null, chain, slot, 0,
                        110 + entries.size(), 4, 1, 1, 6, 1, 1, 0, 0, true, true, true);
                var entry = new ChordRevenantManager.InfectionEntry(null, owner, 100, t);
                entry.infectedHp = entries.size() + 1;
                entries.put(new ChordRevenantManager.InfectionKey(7, owner, slot), entry);
            }
        }
        assertEquals(4, entries.size());
        entries.forEach((key, entry) -> {
            assertEquals(key.ownerId(), entry.ticket.ownerId());
            assertEquals(key.sourceIndex(), entry.ticket.sourceIndex());
            assertEquals(entry.ticket.rootChainId() - 109, entry.infectedHp, 0.0);
        });
        entries.keySet().removeIf(k -> OWNER.equals(k.ownerId()));
        assertEquals(2, entries.size());
    }

    @Test
    public void clientAndDimensionGuardsPrecedeDeduplication() {
        assertFalse(ChordChainDispatcher.serverContext(true, OWNER, OWNER, "a", "a"));
        assertFalse(ChordChainDispatcher.serverContext(false, OWNER, OWNER, "a", "b"));
        assertFalse(ChordChainDispatcher.serverContext(false, OWNER, new UUID(0, 2), "a", "a"));
        assertTrue(ChordChainDispatcher.serverContext(false, OWNER, OWNER, "a", "a"));
        var t = ticket(120, TREE, 0, 12, true, true, false);
        assertFalse(ChordChainDispatcher.validateSource(t, TREE.subList(1, 4), ALL_ENABLED));
        assertTrue(ChordChainDispatcher.markEventOnce(91));
        assertFalse(ChordChainDispatcher.markEventOnce(91));
    }

    // ------------------------------------------------------------------
    // 7) Single-event deduplication with bounded cache
    // ------------------------------------------------------------------

    @Test
    public void markEventOnceDeduplicatesAndCapsCache() {
        assertTrue(ChordChainDispatcher.markEventOnce(42L));
        assertFalse(ChordChainDispatcher.markEventOnce(42L));
        assertTrue(ChordChainDispatcher.markEventOnce(43L));
        assertFalse(ChordChainDispatcher.markEventOnce(43L));

        ChordChainDispatcher.resetRuntimeState();
        for (int i = 0; i < ChordChainDispatcher.MAX_TRACKED_EVENTS; i++) {
            assertTrue(ChordChainDispatcher.markEventOnce(9000L + i));
        }
        assertEquals(ChordChainDispatcher.MAX_TRACKED_EVENTS,
                ChordChainDispatcher.trackedEventCount());
        assertTrue(ChordChainDispatcher.markEventOnce(99999L));
        assertEquals(ChordChainDispatcher.MAX_TRACKED_EVENTS,
                ChordChainDispatcher.trackedEventCount());
        // Oldest event key was evicted, so it may be accepted again.
        assertTrue(ChordChainDispatcher.markEventOnce(9000L));
        assertEquals(ChordChainDispatcher.MAX_TRACKED_EVENTS,
                ChordChainDispatcher.trackedEventCount());
    }
}

package com.chordmod.chord.core;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Immutable async-relay ticket issued at a concrete chain slot.
 *
 * <p>The ticket freezes the player's ordered relic chain snapshot and a single-direction
 * cursor ({@code nextIndex}). Every async/derived module carries its own ticket so the
 * original slot identity is never recovered through {@code indexOf}, duplicate relics
 * always advance in strict slot order, and chain mutations invalidate/truncate the suffix
 * before any downstream trigger fires.</p>
 */
public final class ChordChainTicket {
    /** Maximum async relay hops allowed after the root chain. */
    public static final int MAX_GENERATION = 6;

    private final UUID ownerId;
    @Nullable
    private final ResourceKey<Level> dimension;
    private final RootBudget rootBudget;
    private final int endExclusive;
    private final List<ChordRelicType> chainSnapshot;
    private final int sourceIndex;
    private final int nextIndex;
    private final int generation;
    private final float scale;
    private final float procMult;
    private final float baseDamage;
    private final float bonusDamageMultiplier;
    private final float bladeDamageMultiplier;
    private final int inheritedColor;
    private final int inheritedDomainOrdinal;
    private final boolean forbidOverdriveCharge;
    private final boolean forbidSpindleCharge;
    private final boolean forbidRevenantInfect;
    @Nullable
    private final ChainAnchor anchor;

    public ChordChainTicket(UUID ownerId,
                            @Nullable ResourceKey<Level> dimension,
                            long rootChainId,
                            List<ChordRelicType> chainSnapshot,
                            int sourceIndex,
                            int nextIndex,
                            int generation,
                            int maxBranchBudget,
                            float scale,
                            float procMult,
                            float baseDamage,
                            float bonusDamageMultiplier,
                            float bladeDamageMultiplier,
                            int inheritedColor,
                            int inheritedDomainOrdinal,
                            boolean forbidOverdriveCharge,
                            boolean forbidSpindleCharge,
                            boolean forbidRevenantInfect) {
        this(ownerId, dimension, new RootBudget(rootChainId, maxBranchBudget), chainSnapshot,
                sourceIndex, nextIndex, generation, Integer.MAX_VALUE, scale, procMult, baseDamage,
                bonusDamageMultiplier, bladeDamageMultiplier, inheritedColor, inheritedDomainOrdinal,
                forbidOverdriveCharge, forbidSpindleCharge, forbidRevenantInfect, null);
    }

    /**
     * v0.9.0 overload carrying an immutable spatial {@link ChainAnchor}; the original
     * constructor signature and budget semantics remain unchanged.
     */
    public ChordChainTicket(UUID ownerId,
                            @Nullable ResourceKey<Level> dimension,
                            long rootChainId,
                            List<ChordRelicType> chainSnapshot,
                            int sourceIndex,
                            int nextIndex,
                            int generation,
                            int maxBranchBudget,
                            float scale,
                            float procMult,
                            float baseDamage,
                            float bonusDamageMultiplier,
                            float bladeDamageMultiplier,
                            int inheritedColor,
                            int inheritedDomainOrdinal,
                            boolean forbidOverdriveCharge,
                            boolean forbidSpindleCharge,
                            boolean forbidRevenantInfect,
                            @Nullable ChainAnchor anchor) {
        this(ownerId, dimension, new RootBudget(rootChainId, maxBranchBudget), chainSnapshot,
                sourceIndex, nextIndex, generation, Integer.MAX_VALUE, scale, procMult, baseDamage,
                bonusDamageMultiplier, bladeDamageMultiplier, inheritedColor, inheritedDomainOrdinal,
                forbidOverdriveCharge, forbidSpindleCharge, forbidRevenantInfect, anchor);
    }

    public static final class RootBudget {
        private final long rootChainId;
        private final int maxBranchBudget;
        private final AtomicInteger remainingBranchBudget;
        private final AtomicInteger remainingDispatches = new AtomicInteger(12);

        RootBudget(long id, int branches) {
            rootChainId = id;
            maxBranchBudget = Math.max(0, branches);
            remainingBranchBudget = new AtomicInteger(maxBranchBudget);
        }

        public int remainingBranches() { return remainingBranchBudget.get(); }
        public int remainingDispatches() { return remainingDispatches.get(); }

        // Reserve both limits together. Zero means no dispatch.
        synchronized int reserve(int slice) {
            int granted = Math.min(slice, remainingBranchBudget.get());
            if (granted <= 0 || remainingDispatches.get() == 0) return 0;
            remainingDispatches.decrementAndGet();
            remainingBranchBudget.addAndGet(-granted);
            return granted;
        }
    }

    public RootBudget rootBudget() { return rootBudget; }
    public int endExclusive() { return endExclusive; }

    int validEnd(int validCount) {
        return Math.min(endExclusive, nextIndex + validCount);
    }

    static ChordChainTicket atSlot(UUID ownerId, ResourceKey<Level> dimension, RootBudget root,
                                    List<ChordRelicType> snapshot, int source, int generation,
                                    int end, float scale, float procMult, float damage, float bonus,
                                    float blade, int color, int domain, boolean overdrive,
                                    boolean spindle, boolean revenant) {
        return atSlot(ownerId, dimension, root, snapshot, source, generation, end,
                scale, procMult, damage, bonus, blade, color, domain,
                overdrive, spindle, revenant, null);
    }

    static ChordChainTicket atSlot(UUID ownerId, ResourceKey<Level> dimension, RootBudget root,
                                    List<ChordRelicType> snapshot, int source, int generation,
                                    int end, float scale, float procMult, float damage, float bonus,
                                    float blade, int color, int domain, boolean overdrive,
                                    boolean spindle, boolean revenant,
                                    @Nullable ChainAnchor anchor) {
        if (source < 0 || source >= end || source >= snapshot.size()) {
            throw new IllegalArgumentException("Source outside validated chain");
        }
        return new ChordChainTicket(ownerId, dimension, root, snapshot, source, source + 1,
                generation, end, scale, procMult, damage, bonus, blade, color, domain,
                overdrive, spindle, revenant, anchor);
    }

    private ChordChainTicket(UUID ownerId, @Nullable ResourceKey<Level> dimension, RootBudget rootBudget,
                     List<ChordRelicType> chainSnapshot, int sourceIndex, int nextIndex,
                     int generation, int endExclusive, float scale, float procMult, float baseDamage,
                     float bonusDamageMultiplier, float bladeDamageMultiplier, int inheritedColor,
                     int inheritedDomainOrdinal, boolean forbidOverdriveCharge,
                     boolean forbidSpindleCharge, boolean forbidRevenantInfect,
                     @Nullable ChainAnchor anchor) {
        this.ownerId = ownerId;
        this.dimension = dimension;
        this.rootBudget = rootBudget;
        this.chainSnapshot = chainSnapshot == null ? List.of() : List.copyOf(chainSnapshot);
        this.sourceIndex = sourceIndex < 0 ? -1 : sourceIndex;
        int size = this.chainSnapshot.size();
        this.nextIndex = Math.max(0, Math.min(size, nextIndex));
        this.generation = Math.max(0, generation);
        this.endExclusive = Math.max(this.nextIndex, Math.min(size, endExclusive));
        this.scale = scale;
        this.procMult = procMult;
        this.baseDamage = baseDamage;
        this.bonusDamageMultiplier = bonusDamageMultiplier;
        this.bladeDamageMultiplier = bladeDamageMultiplier;
        this.inheritedColor = inheritedColor;
        this.inheritedDomainOrdinal = inheritedDomainOrdinal;
        this.forbidOverdriveCharge = forbidOverdriveCharge;
        this.forbidSpindleCharge = forbidSpindleCharge;
        this.forbidRevenantInfect = forbidRevenantInfect;
        this.anchor = anchor;
    }

    public UUID ownerId() {
        return ownerId;
    }

    @Nullable
    public ResourceKey<Level> dimension() {
        return dimension;
    }

    public long rootChainId() {
        return rootBudget.rootChainId;
    }

    public List<ChordRelicType> chainSnapshot() {
        return chainSnapshot;
    }

    public int sourceIndex() {
        return sourceIndex;
    }

    public int nextIndex() {
        return nextIndex;
    }

    public int generation() {
        return generation;
    }

    public int maxBranchBudget() {
        return rootBudget.maxBranchBudget;
    }

    public float scale() {
        return scale;
    }

    public float procMult() {
        return procMult;
    }

    public float baseDamage() {
        return baseDamage;
    }

    public float bonusDamageMultiplier() {
        return bonusDamageMultiplier;
    }

    public float bladeDamageMultiplier() {
        return bladeDamageMultiplier;
    }

    public int inheritedColor() {
        return inheritedColor;
    }

    public int inheritedDomainOrdinal() {
        return inheritedDomainOrdinal;
    }

    public boolean forbidOverdriveCharge() {
        return forbidOverdriveCharge;
    }

    public boolean forbidSpindleCharge() {
        return forbidSpindleCharge;
    }

    public boolean forbidRevenantInfect() {
        return forbidRevenantInfect;
    }

    @Nullable
    public ChainAnchor anchor() {
        return anchor;
    }

    /** Returns a copy of this ticket with the supplied spatial anchor attached. */
    public ChordChainTicket withAnchor(@Nullable ChainAnchor newAnchor) {
        return new ChordChainTicket(ownerId, dimension, rootBudget, chainSnapshot,
                sourceIndex, nextIndex, generation, endExclusive, scale, procMult,
                baseDamage, bonusDamageMultiplier, bladeDamageMultiplier,
                inheritedColor, inheritedDomainOrdinal,
                forbidOverdriveCharge, forbidSpindleCharge, forbidRevenantInfect,
                newAnchor);
    }

    public boolean hasNext() {
        return nextIndex < endExclusive;
    }

    public boolean isWithinGenerationLimit() {
        return generation <= MAX_GENERATION;
    }

    /** Immutable suffix starting at {@link #nextIndex}. */
    public List<ChordRelicType> remainingChain() {
        return List.copyOf(chainSnapshot.subList(nextIndex, endExclusive));
    }

    /**
     * Derives the next async ticket with a strictly monotonic cursor and OR-merged guard rails.
     */
    public ChordChainTicket deriveNext(int requestedNextIndex,
                                       int newBudget,
                                       float newScale,
                                       float newProcMult,
                                       boolean addForbidOverdrive,
                                       boolean addForbidSpindle,
                                       boolean addForbidRevenant) {
        int resolvedNext = Math.max(this.nextIndex,
                Math.min(endExclusive, requestedNextIndex));
        return new ChordChainTicket(ownerId, dimension, rootBudget, chainSnapshot,
                sourceIndex, resolvedNext, generation + 1, endExclusive, newScale, newProcMult,
                baseDamage, bonusDamageMultiplier, bladeDamageMultiplier,
                inheritedColor, inheritedDomainOrdinal,
                forbidOverdriveCharge || addForbidOverdrive,
                forbidSpindleCharge || addForbidSpindle,
                forbidRevenantInfect || addForbidRevenant, anchor);
    }

    /**
     * Advances to the first occurrence of {@code relic} at or after {@link #nextIndex}.
     * If the relic does not appear later in the snapshot, the cursor stays put (never rewinds).
     */
    public ChordChainTicket advancePast(ChordRelicType relic,
                                        int newBudget,
                                        float newScale,
                                        float newProcMult,
                                        boolean addForbidOverdrive,
                                        boolean addForbidSpindle,
                                        boolean addForbidRevenant) {
        int resolvedNext = this.nextIndex;
        if (relic != null) {
            for (int i = this.nextIndex; i < endExclusive; i++) {
                if (chainSnapshot.get(i) == relic) {
                    resolvedNext = i + 1;
                    break;
                }
            }
        }
        return deriveNext(resolvedNext, newBudget, newScale, newProcMult,
                addForbidOverdrive, addForbidSpindle, addForbidRevenant);
    }

    /**
     * Reuses the slot snapshot and multipliers for a new independent root event (for example a
     * cooldown-ready revenant servant's next melee attack), resetting generation to zero.
     */
    ChordChainTicket withFreshRoot(long newRootChainId, int newBudget) {
        return new ChordChainTicket(ownerId, dimension, new RootBudget(newRootChainId, newBudget),
                chainSnapshot, sourceIndex, nextIndex, 0, endExclusive, scale, procMult,
                baseDamage, bonusDamageMultiplier, bladeDamageMultiplier,
                inheritedColor, inheritedDomainOrdinal,
                forbidOverdriveCharge, forbidSpindleCharge, forbidRevenantInfect, anchor);
    }
}

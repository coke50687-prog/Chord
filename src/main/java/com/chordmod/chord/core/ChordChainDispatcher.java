package com.chordmod.chord.core;

import com.chordmod.chord.config.ChordConfig;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;

/** Tickets own their root budgets. Only event deduplication is global. */
public final class ChordChainDispatcher {
    /** Hard cap of single-event deduplication keys. */
    public static final int MAX_TRACKED_EVENTS = 512;

    private static final LinkedHashMap<Long, Boolean> EVENT_ONCE = new LinkedHashMap<>();

    private ChordChainDispatcher() {
    }

    /**
     * Returns {@code true} only the first time {@code eventKey} is observed before eviction.
     */
    public static synchronized boolean markEventOnce(long eventKey) {
        if (EVENT_ONCE.containsKey(eventKey)) {
            return false;
        }
        EVENT_ONCE.put(eventKey, Boolean.TRUE);
        while (EVENT_ONCE.size() > MAX_TRACKED_EVENTS) {
            Iterator<Long> iterator = EVENT_ONCE.keySet().iterator();
            if (!iterator.hasNext()) {
                break;
            }
            iterator.next();
            iterator.remove();
        }
        return true;
    }

    /** Clears runtime pools on server start/stop and between unit tests. */
    public static synchronized void resetRuntimeState() {
        EVENT_ONCE.clear();
    }

    /** Visible for tests: current size of the bounded event deduplication cache. */
    public static synchronized int trackedEventCount() {
        return EVENT_ONCE.size();
    }

    static boolean serverContext(boolean clientSide, UUID expected, UUID actual,
                                 Object expectedDimension, Object actualDimension) {
        return !clientSide && expected != null && expected.equals(actual)
                && expectedDimension != null && expectedDimension.equals(actualDimension);
    }

    static boolean matchesOwner(ChordChainTicket ticket, ServerPlayer owner) {
        return ticket != null && owner != null && owner.isAlive() && !owner.isSpectator()
                && serverContext(owner.level().isClientSide(), ticket.ownerId(), owner.getUUID(),
                        ticket.dimension(), owner.level().dimension());
    }

    static boolean live(ChordChainTicket ticket, ServerPlayer owner) {
        return matchesOwner(ticket, owner) && validateSource(ticket,
                ChordCuriosHelper.getOrderedChordChain(owner), ChordConfig::isRelicEnabled);
    }

    public static boolean validateSource(@Nullable ChordChainTicket ticket,
                                         @Nullable List<ChordRelicType> currentChain,
                                         Predicate<ChordRelicType> enabledCheck) {
        if (ticket == null || currentChain == null || enabledCheck == null
                || ticket.sourceIndex() < 0 || ticket.sourceIndex() >= ticket.nextIndex()
                || ticket.nextIndex() > currentChain.size()) return false;
        for (int i = ticket.sourceIndex(); i < ticket.nextIndex(); i++) {
            ChordRelicType expected = ticket.chainSnapshot().get(i);
            if (currentChain.get(i) != expected || !enabledCheck.test(expected)) return false;
        }
        return true;
    }

    /**
     * Re-validates a ticket against the player's live ordered chain before any async trigger.
     *
     * <p>The source slot must still hold the same relic and be enabled; every following slot
     * must match the frozen snapshot AND be enabled. Any mismatch truncates the suffix
     * immediately, so newly swapped-in relics never inherit an old trigger.</p>
     */
    public static List<ChordRelicType> resolveValidSuffix(@Nullable ChordChainTicket ticket,
                                                          @Nullable List<ChordRelicType> currentChain,
                                                          Predicate<ChordRelicType> enabledCheck) {
        if (!validateSource(ticket, currentChain, enabledCheck)
                || !ticket.hasNext() || !ticket.isWithinGenerationLimit()) return List.of();
        List<ChordRelicType> snapshot = ticket.chainSnapshot();
        List<ChordRelicType> valid = new ArrayList<>();
        for (int i = ticket.nextIndex(); i < ticket.endExclusive(); i++) {
            if (i >= currentChain.size()) {
                break;
            }
            ChordRelicType expected = snapshot.get(i);
            ChordRelicType actual = currentChain.get(i);
            if (actual != expected || !enabledCheck.test(expected)) {
                break;
            }
            valid.add(expected);
        }
        return List.copyOf(valid);
    }

    /**
     * Pure ticket factory: freezes {@code chain} and places the cursor right after
     * {@code sourceIndex}.
     */
    public static ChordChainTicket issueFromChain(@Nullable UUID ownerId,
                                                  @Nullable ResourceKey<Level> dimension,
                                                  @Nullable List<ChordRelicType> chain,
                                                  int sourceIndex,
                                                  int generation,
                                                  long rootChainId,
                                                  int budget,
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
        return issueFromChain(ownerId, dimension, chain, sourceIndex, generation, rootChainId,
                budget, scale, procMult, baseDamage, bonusDamageMultiplier,
                bladeDamageMultiplier, inheritedColor, inheritedDomainOrdinal,
                forbidOverdriveCharge, forbidSpindleCharge, forbidRevenantInfect, null);
    }

    /**
     * v0.10.0 overload freezing an immutable spatial {@link ChainAnchor} into the ticket.
     */
    public static ChordChainTicket issueFromChain(@Nullable UUID ownerId,
                                                  @Nullable ResourceKey<Level> dimension,
                                                  @Nullable List<ChordRelicType> chain,
                                                  int sourceIndex,
                                                  int generation,
                                                  long rootChainId,
                                                  int budget,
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
        List<ChordRelicType> snapshot = chain == null ? List.of() : List.copyOf(chain);
        int normalizedSource = sourceIndex < 0 ? -1 : sourceIndex;
        int nextIndex = normalizedSource >= 0
                ? Math.min(snapshot.size(), normalizedSource + 1) : 0;
        return new ChordChainTicket(ownerId, dimension, rootChainId, snapshot,
                normalizedSource, nextIndex, generation, budget, scale, procMult,
                baseDamage, bonusDamageMultiplier, bladeDamageMultiplier,
                inheritedColor, inheritedDomainOrdinal,
                forbidOverdriveCharge, forbidSpindleCharge, forbidRevenantInfect, anchor);
    }

    @Nullable
    public static ChordChainTicket issueFromChain(@Nullable ServerPlayer owner,
                                                  @Nullable List<ChordRelicType> chain,
                                                  int sourceIndex,
                                                  int generation,
                                                  long rootChainId,
                                                  int budget,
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
        if (owner == null) {
            return null;
        }
        return issueFromChain(owner.getUUID(), owner.level().dimension(), chain, sourceIndex,
                generation, rootChainId, budget, scale, procMult, baseDamage,
                bonusDamageMultiplier, bladeDamageMultiplier, inheritedColor,
                inheritedDomainOrdinal, forbidOverdriveCharge, forbidSpindleCharge,
                forbidRevenantInfect);
    }

    @Nullable
    public static ChordChainTicket issueFromChain(@Nullable ServerPlayer owner,
                                                  @Nullable List<ChordRelicType> chain,
                                                  int sourceIndex,
                                                  int generation,
                                                  long rootChainId,
                                                  int budget,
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
        if (owner == null) {
            return null;
        }
        return issueFromChain(owner.getUUID(), owner.level().dimension(), chain, sourceIndex,
                generation, rootChainId, budget, scale, procMult, baseDamage,
                bonusDamageMultiplier, bladeDamageMultiplier, inheritedColor,
                inheritedDomainOrdinal, forbidOverdriveCharge, forbidSpindleCharge,
                forbidRevenantInfect, anchor);
    }

    /** Pure root-ticket factory using a freshly allocated root chain id. */
    public static ChordChainTicket issueRootFromSlot(@Nullable UUID ownerId,
                                                     @Nullable ResourceKey<Level> dimension,
                                                     @Nullable List<ChordRelicType> chain,
                                                     int slotIndex,
                                                     int budget,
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
        return issueRootFromSlot(ownerId, dimension, chain, slotIndex, budget, scale, procMult,
                baseDamage, bonusDamageMultiplier, bladeDamageMultiplier, inheritedColor,
                inheritedDomainOrdinal, forbidOverdriveCharge, forbidSpindleCharge,
                forbidRevenantInfect, null);
    }

    public static ChordChainTicket issueRootFromSlot(@Nullable UUID ownerId,
                                                     @Nullable ResourceKey<Level> dimension,
                                                     @Nullable List<ChordRelicType> chain,
                                                     int slotIndex,
                                                     int budget,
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
        long rootChainId = ChordPipelineEngine.nextRootChainId();
        return issueFromChain(ownerId, dimension, chain, slotIndex, 0, rootChainId, budget,
                scale, procMult, baseDamage, bonusDamageMultiplier, bladeDamageMultiplier,
                inheritedColor, inheritedDomainOrdinal, forbidOverdriveCharge,
                forbidSpindleCharge, forbidRevenantInfect, anchor);
    }

    @Nullable
    public static ChordChainTicket issueRootFromSlot(@Nullable ServerPlayer owner,
                                                     @Nullable List<ChordRelicType> chain,
                                                     int slotIndex,
                                                     int budget,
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
        if (owner == null) {
            return null;
        }
        return issueRootFromSlot(owner.getUUID(), owner.level().dimension(), chain, slotIndex,
                budget, scale, procMult, baseDamage, bonusDamageMultiplier,
                bladeDamageMultiplier, inheritedColor, inheritedDomainOrdinal,
                forbidOverdriveCharge, forbidSpindleCharge, forbidRevenantInfect);
    }

    @Nullable
    public static ChordChainTicket issueRootFromSlot(@Nullable ServerPlayer owner,
                                                     @Nullable List<ChordRelicType> chain,
                                                     int slotIndex,
                                                     int budget,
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
        if (owner == null) {
            return null;
        }
        return issueRootFromSlot(owner.getUUID(), owner.level().dimension(), chain, slotIndex,
                budget, scale, procMult, baseDamage, bonusDamageMultiplier,
                bladeDamageMultiplier, inheritedColor, inheritedDomainOrdinal,
                forbidOverdriveCharge, forbidSpindleCharge, forbidRevenantInfect, anchor);
    }

    /** Convenience root-ticket overload with neutral bonus/blade multipliers. */
    @Nullable
    public static ChordChainTicket issueRootFromSlot(@Nullable ServerPlayer owner,
                                                     @Nullable List<ChordRelicType> chain,
                                                     int slotIndex,
                                                     int budget,
                                                     float scale,
                                                     float procMult,
                                                     float baseDamage,
                                                     int inheritedColor,
                                                     int inheritedDomainOrdinal,
                                                     boolean forbidOverdriveCharge,
                                                     boolean forbidSpindleCharge,
                                                     boolean forbidRevenantInfect) {
        return issueRootFromSlot(owner, chain, slotIndex, budget, scale, procMult, baseDamage,
                1.0F, 1.0F, inheritedColor, inheritedDomainOrdinal, forbidOverdriveCharge,
                forbidSpindleCharge, forbidRevenantInfect);
    }

    /**
     * Unified async advance entry: validates ownership/dimension/generation, re-validates the
     * live chain suffix slot by slot, consumes the shared root budget, then dispatches the next
     * chain segment through {@link ChordPipelineEngine#dispatchFromTicket}.
     */
    public static boolean advance(@Nullable ChordChainTicket ticket,
                                  @Nullable ServerPlayer owner,
                                  @Nullable LivingEntity target,
                                  @Nullable Vec3 hitPos,
                                  int requestedBudgetSlice,
                                  float overrideBaseDamage) {
        if (!matchesOwner(ticket, owner) || hitPos == null || !ticket.isWithinGenerationLimit()
                || (target != null && target.level() != owner.level())) {
            return false;
        }
        List<ChordRelicType> currentChain = ChordCuriosHelper.getOrderedChordChain(owner);
        List<ChordRelicType> validSuffix = resolveValidSuffix(ticket, currentChain,
                ChordConfig::isRelicEnabled);
        if (validSuffix.isEmpty()) {
            return false;
        }
        int grantedBudget = ticket.rootBudget().reserve(requestedBudgetSlice);
        if (grantedBudget <= 0) {
            return false;
        }
        return ChordPipelineEngine.dispatchFromTicket(owner, validSuffix, target, hitPos,
                ticket, grantedBudget, overrideBaseDamage);
    }

    /**
     * Re-anchors a persisted template ticket to a fresh root budget/id for an independent
     * cooldown-ready servant attack, then advances it through the unified path.
     */
    public static boolean advanceWithFreshRoot(@Nullable ChordChainTicket template,
                                               @Nullable ServerPlayer owner,
                                               @Nullable LivingEntity target,
                                               @Nullable Vec3 hitPos,
                                               int freshBudget,
                                               float overrideBaseDamage) {
        if (template == null) {
            return false;
        }
        ChordChainTicket fresh = template.withFreshRoot(
                ChordPipelineEngine.nextRootChainId(), Math.max(0, freshBudget));
        return advance(fresh, owner, target, hitPos, freshBudget, overrideBaseDamage);
    }
}

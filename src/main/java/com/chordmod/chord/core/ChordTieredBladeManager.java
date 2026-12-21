package com.chordmod.chord.core;

import com.chordmod.chord.config.ChordConfig;
import com.chordmod.chord.network.ChordNetwork;
import com.chordmod.chord.network.S2CChordFxPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobType;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * v0.8.1 server-side manager for the three tiered #blade greatswords.
 *
 * <p>Breaker Cleave locks its direction/position at cast time and settles through a
 * {@link ChordChainTicket} after the five-tick drop, with hit/miss cooldown split,
 * pre-damage high-health bonus and shared stun immunity. Excalibur Arc owns an
 * independent four-point Aegis shield keyed by player UUID (never vanilla absorption)
 * that is refreshed without stacking and consumed in {@link LivingDamageEvent}.
 * True Umbral Disc creates one shared cast context with a single de-duplication set,
 * pre-clips its wheel against solid blocks, validates its ticket every tick and
 * advances downstream through the shared root budget.</p>
 */
public final class ChordTieredBladeManager {
    private static final double FISSURE_VERTICAL_TOLERANCE = 2.5D;
    private static final double ARC_VERTICAL_TOLERANCE = 2.6D;
    private static final float SHIELD_EPSILON = 1.0E-4F;

    private static final Map<UUID, BreakerState> BREAKER_STATES = new HashMap<>();
    private static final List<BreakerDrop> BREAKER_DROPS = new ArrayList<>();
    private static final List<UmbralCastContext> UMBRAL_CASTS = new ArrayList<>();
    private static final Map<UUID, AegisState> AEGIS_STATES = new HashMap<>();
    private static int nextBreakerDropId = 1;
    private static int nextUmbralCastId = 1;

    private ChordTieredBladeManager() {
    }

    // ------------------------------------------------------------------
    // Pure helpers (unit-testable, no server bootstrap)
    // ------------------------------------------------------------------

    public static int breakerCooldownTicks(boolean hitAnyEnemy) {
        return hitAnyEnemy
                ? Math.max(1, ChordConfig.breakerCleaveCooldownTicks())
                : Math.max(1, ChordConfig.breakerCleaveMissCooldownTicks());
    }

    public static boolean isHighHealthForBreaker(float currentHealth, float maxHealth) {
        if (maxHealth <= 0.0F || currentHealth < 0.0F) {
            return false;
        }
        return currentHealth / maxHealth >= (float) ChordConfig.breakerCleaveHighHealthThreshold();
    }

    public static float breakerHitMultiplier(boolean highHealth) {
        return highHealth ? (float) ChordConfig.breakerCleaveHighHealthBonusMultiplier() : 1.0F;
    }

    public static float computeBreakerHitDamage(float baseDamage, float currentHealth, float maxHealth,
                                                float damageMultiplier, float effScale,
                                                float dmgMult, float procMult) {
        float healthMultiplier = breakerHitMultiplier(
                isHighHealthForBreaker(currentHealth, maxHealth));
        return baseDamage * damageMultiplier * effScale * dmgMult * procMult * healthMultiplier;
    }

    public static boolean shouldBlockBreakerStart(long now, long startLockUntil, long cooldownUntil) {
        return now < startLockUntil || now < cooldownUntil;
    }

    public static boolean canStartBreakerCleave(@Nullable UUID ownerId, long now) {
        if (ownerId == null) {
            return false;
        }
        BreakerState state = BREAKER_STATES.get(ownerId);
        return state == null || !shouldBlockBreakerStart(now, state.startLockUntil, state.cooldownUntil);
    }

    public static boolean isWithinBreakerFissure(@Nullable Vec3 point, @Nullable Vec3 origin,
                                                  @Nullable Vec3 end, double width) {
        if (point == null || origin == null || end == null) {
            return false;
        }
        double halfWidth = Math.max(0.05D, width * 0.5D);
        double dx = end.x - origin.x;
        double dz = end.z - origin.z;
        double length = Math.sqrt(dx * dx + dz * dz);
        double px = point.x - origin.x;
        double pz = point.z - origin.z;
        if (Math.abs(point.y - origin.y) > FISSURE_VERTICAL_TOLERANCE) {
            return false;
        }
        if (length < 1.0E-6D) {
            return px * px + pz * pz <= halfWidth * halfWidth;
        }
        double dirX = dx / length;
        double dirZ = dz / length;
        double along = px * dirX + pz * dirZ;
        if (along < 0.0D || along > length) {
            return false;
        }
        double lateral = Math.abs(px * (-dirZ) + pz * dirX);
        return lateral <= halfWidth;
    }

    public static boolean isUndead(@Nullable LivingEntity target) {
        return target != null && target.getMobType() == MobType.UNDEAD;
    }

    public static float excaliburUndeadMultiplier(boolean undead) {
        return undead ? (float) ChordConfig.excaliburArcUndeadMultiplier() : 1.0F;
    }

    public static float trueExcaliburUndeadMultiplier(boolean undead) {
        return undead ? (float) ChordConfig.trueExcaliburArcUndeadMultiplier() : 1.0F;
    }

    public static boolean isWithinExcaliburArc(@Nullable Vec3 point, @Nullable Vec3 center,
                                               @Nullable Vec3 direction, double radius,
                                               double arcDegrees) {
        if (point == null || center == null || direction == null) {
            return false;
        }
        if (direction.lengthSqr() < 1.0E-6D) {
            return false;
        }
        AimBasis basis = ChordAimPolicy.resolve(ChordAimPolicy.FULL_3D, direction, 0.0F);
        return isWithinTrueExcaliburArc(point, center, basis, radius, ARC_VERTICAL_TOLERANCE, arcDegrees);
    }

    /**
     * v0.9.0 True Excalibur Arc local slash-plane projection: the point is projected into
     * the local (forward, right) plane of the aim basis, its radial distance must stay
     * within {@code radius}, its normal offset within {@code thickness}, and its projected
     * dot with local forward must be at least {@code cos(arcDegrees / 2)} (270 degrees ->
     * -0.70710678, matching the -0.7071 contract).
     */
    public static boolean isWithinTrueExcaliburArc(@Nullable Vec3 point, @Nullable Vec3 center,
                                                    @Nullable AimBasis basis, double radius,
                                                    double thickness, double arcDegrees) {
        if (point == null || center == null || basis == null) {
            return false;
        }
        Vec3 delta = point.subtract(center);
        double localForward = delta.dot(basis.forward);
        double localRight = delta.dot(basis.right);
        double localUp = delta.dot(basis.up);
        double normalSlab = Math.max(0.05D, thickness);
        if (Math.abs(localUp) > normalSlab + 1.0E-6D) {
            return false;
        }
        double r = Math.max(0.1D, radius);
        double radialSq = localForward * localForward + localRight * localRight;
        if (radialSq > r * r + 1.0E-6D) {
            return false;
        }
        if (radialSq < 1.0E-8D) {
            return true;
        }
        double radial = Math.sqrt(radialSq);
        double clampedArc = Math.max(1.0D, Math.min(360.0D, arcDegrees));
        double cosHalf = Math.cos(Math.toRadians(clampedArc * 0.5D));
        return (localForward / radial) >= cosHalf - 1.0E-6D;
    }

    public static boolean isWithinTrueExcaliburArc(@Nullable Vec3 point, @Nullable Vec3 center,
                                                    @Nullable Vec3 direction, double radius,
                                                    double thickness, double arcDegrees) {
        AimBasis basis = ChordAimPolicy.resolve(ChordAimPolicy.FULL_3D, direction, 0.0F);
        return isWithinTrueExcaliburArc(point, center, basis, radius, thickness, arcDegrees);
    }

    public static boolean isWithinTrueExcaliburArc(@Nullable Vec3 point, @Nullable Vec3 center,
                                                    @Nullable Vec3 direction, double radius,
                                                    double thickness) {
        return isWithinTrueExcaliburArc(point, center, direction, radius, thickness,
                ChordConfig.trueExcaliburArcArcDegrees());
    }

    public static List<LivingEntity> findTrueExcaliburArcTargets(ServerPlayer owner,
                                                                  ServerLevel level,
                                                                  Vec3 center,
                                                                  AimBasis basis,
                                                                  double radius,
                                                                  double thickness,
                                                                  double arcDegrees,
                                                                  @Nullable Set<UUID> swingDedup) {
        if (owner == null || level == null || level.isClientSide || center == null
                || basis == null) {
            return List.of();
        }
        double r = Math.max(0.1D, radius);
        double t = Math.max(0.05D, thickness);
        AABB box = new AABB(center.x - r, center.y - r - t, center.z - r,
                center.x + r, center.y + r + t, center.z + r);
        List<LivingEntity> result = new ArrayList<>();
        for (LivingEntity candidate : level.getEntitiesOfClass(LivingEntity.class, box,
                entity -> ChordPipelineEngine.isValidTargetForPlayer(owner, entity))) {
            if (isWithinTrueExcaliburArc(candidate.getBoundingBox().getCenter(), center,
                    basis, r, t, arcDegrees)
                    || isWithinTrueExcaliburArc(candidate.position(), center,
                    basis, r, t, arcDegrees)) {
                if (swingDedup != null && !swingDedup.add(candidate.getUUID())) {
                    continue;
                }
                result.add(candidate);
            }
        }
        result.sort(Comparator.comparingDouble(
                entity -> entity.getBoundingBox().getCenter().distanceToSqr(center)));
        return result;
    }

    public static List<LivingEntity> findTrueExcaliburArcTargets(ServerPlayer owner,
                                                                  ServerLevel level,
                                                                  Vec3 center,
                                                                  AimBasis basis,
                                                                  double radius,
                                                                  double thickness,
                                                                  double arcDegrees) {
        return findTrueExcaliburArcTargets(owner, level, center, basis, radius,
                thickness, arcDegrees, null);
    }

    public static AegisAbsorption computeAegisAbsorption(float incomingDamage, float currentShield,
                                                          long expireTick, long now) {
        float incoming = Math.max(0.0F, incomingDamage);
        float shield = Math.max(0.0F, currentShield);
        if (incoming <= 0.0F) {
            return new AegisAbsorption(0.0F, 0.0F, shield);
        }
        if (now >= expireTick || shield <= 0.0F) {
            return new AegisAbsorption(0.0F, incoming, 0.0F);
        }
        float absorbed = Math.min(incoming, shield);
        return new AegisAbsorption(absorbed, incoming - absorbed, Math.max(0.0F, shield - absorbed));
    }

    public static float refreshAegisShield(@Nullable UUID ownerId, long now) {
        return refreshAegisShield(ownerId, now,
                (float) ChordConfig.excaliburArcShieldAmount(),
                ChordConfig.excaliburArcShieldDurationTicks());
    }

    /**
     * Refreshes the independent Aegis shield with directional upgrade protection:
     * a weaker shield (for example the 4.0f normal Excalibur Arc shield) may never overwrite
     * or shorten a stronger active shield (for example the 6.0f True Excalibur Arc shield),
     * and an equal shield only extends the expiration horizon.
     */
    public static float refreshAegisShield(@Nullable UUID ownerId, long now,
                                           float amount, int durationTicks) {
        if (ownerId == null) {
            return 0.0F;
        }
        float newAmount = Float.isFinite(amount) ? Math.max(0.0F, amount) : 0.0F;
        int duration = Math.max(1, durationTicks);
        long newExpire = now + duration;
        AegisState existing = AEGIS_STATES.get(ownerId);
        if (existing != null && now < existing.expireTick
                && existing.amount > SHIELD_EPSILON) {
            if (newAmount + SHIELD_EPSILON < existing.amount) {
                // Protect the stronger active shield: ignore the weaker refresh.
                return existing.amount;
            }
            if (Math.abs(newAmount - existing.amount) <= SHIELD_EPSILON) {
                existing.expireTick = Math.max(existing.expireTick, newExpire);
                return existing.amount;
            }
            existing.amount = newAmount;
            existing.expireTick = Math.max(existing.expireTick, newExpire);
            return existing.amount;
        }
        AEGIS_STATES.put(ownerId, new AegisState(newAmount, newExpire));
        return newAmount;
    }

    /** Pure UUID overload for the True Excalibur 6.0f / 80t independent shield pool. */
    public static float refreshTrueExcaliburShield(@Nullable UUID ownerId, long now) {
        return refreshAegisShield(ownerId, now,
                (float) ChordConfig.trueExcaliburArcShieldAmount(),
                ChordConfig.trueExcaliburArcShieldDurationTicks());
    }

    /** Relic-aware pure shield refresh helper (True Excalibur vs normal Excalibur). */
    public static float refreshAegisShieldForRelic(@Nullable UUID ownerId, long now,
                                                   @Nullable ChordRelicType relic) {
        if (relic == ChordRelicType.TRUE_EXCALIBUR_ARC) {
            return refreshTrueExcaliburShield(ownerId, now);
        }
        return refreshAegisShield(ownerId, now);
    }

    public static float getAegisAmount(@Nullable UUID ownerId, long now) {
        if (ownerId == null) {
            return 0.0F;
        }
        AegisState state = AEGIS_STATES.get(ownerId);
        if (state == null) {
            return 0.0F;
        }
        if (now >= state.expireTick || state.amount <= SHIELD_EPSILON) {
            AEGIS_STATES.remove(ownerId);
            return 0.0F;
        }
        return state.amount;
    }

    public static AegisAbsorption absorbAegis(@Nullable UUID ownerId, float incomingDamage, long now) {
        float incoming = Math.max(0.0F, incomingDamage);
        if (ownerId == null) {
            return new AegisAbsorption(0.0F, incoming, 0.0F);
        }
        AegisState state = AEGIS_STATES.get(ownerId);
        if (state == null || now >= state.expireTick || state.amount <= SHIELD_EPSILON) {
            AEGIS_STATES.remove(ownerId);
            return new AegisAbsorption(0.0F, incoming, 0.0F);
        }
        AegisAbsorption result = computeAegisAbsorption(incoming, state.amount,
                state.expireTick, now);
        if (result.remainingShield <= SHIELD_EPSILON) {
            AEGIS_STATES.remove(ownerId);
        } else {
            state.amount = result.remainingShield;
        }
        return result;
    }

    public static boolean tryMarkUmbralHit(@Nullable Set<UUID> hitEntities, @Nullable UUID targetId) {
        return hitEntities != null && targetId != null && hitEntities.add(targetId);
    }

    public static DiscFlightPlan planUmbralDiscFlight(@Nullable Vec3 origin,
                                                       @Nullable Vec3 direction,
                                                       double maxRange,
                                                       double stepSpeed,
                                                       @Nullable Vec3 wallHit) {
        if (origin == null) {
            return new DiscFlightPlan(Vec3.ZERO, Vec3.ZERO, 0.0D, 1, false);
        }
        // v0.9.0: the wheel follows the unified FULL_3D aim policy instead of flattening pitch.
        Vec3 dir = ChordAimPolicy.resolve(ChordAimPolicy.FULL_3D, direction, 0.0F).forward;
        double range = Math.max(0.0D, maxRange);
        Vec3 end = origin.add(dir.scale(range));
        boolean blocked = false;
        if (wallHit != null && range > 0.0D) {
            double along = wallHit.subtract(origin).dot(dir);
            if (along >= 0.0D && along < range - 1.0E-6D) {
                end = origin.add(dir.scale(along));
                blocked = true;
            }
        }
        double distance = origin.distanceTo(end);
        double speed = Math.max(0.05D, stepSpeed);
        int flightTicks = Math.max(1, (int) Math.ceil(distance / speed));
        return new DiscFlightPlan(origin, end, distance, flightTicks, blocked);
    }

    public static boolean isUmbralTicketValid(@Nullable ChordChainTicket ticket,
                                              @Nullable List<ChordRelicType> liveChain) {
        return isUmbralTicketValid(ticket, liveChain, ChordConfig::isRelicEnabled);
    }

    public static boolean isUmbralTicketValid(@Nullable ChordChainTicket ticket,
                                              @Nullable List<ChordRelicType> liveChain,
                                              @Nullable Predicate<ChordRelicType> enabledCheck) {
        return ChordChainDispatcher.validateSource(ticket, liveChain, enabledCheck);
    }

    /**
     * Clears all runtime state. Also visible for pure unit tests.
     */
    public static void clearRuntimeState() {
        for (BreakerDrop drop : BREAKER_DROPS) {
            if (drop != null) {
                drop.active = false;
            }
        }
        BREAKER_DROPS.clear();
        for (UmbralCastContext cast : UMBRAL_CASTS) {
            if (cast != null) {
                cast.active = false;
            }
        }
        UMBRAL_CASTS.clear();
        BREAKER_STATES.clear();
        AEGIS_STATES.clear();
        nextBreakerDropId = 1;
        nextUmbralCastId = 1;
    }

    // ------------------------------------------------------------------
    // Breaker Cleave
    // ------------------------------------------------------------------

    public static boolean startBreakerCleave(ServerLevel level, ServerPlayer owner,
                                             @Nullable ChordChainTicket ticket,
                                             Vec3 origin, Vec3 end, float effScale,
                                             float dmgMult, float baseDamage,
                                             int inheritedColor, int inheritedDomainOrdinal,
                                             @Nullable Runnable onFirstHit) {
        if (level == null || level.isClientSide || owner == null || ticket == null
                || origin == null || end == null || !owner.isAlive() || owner.isSpectator()
                || !owner.level().dimension().equals(level.dimension())) {
            return false;
        }
        long now = ChordPipelineEngine.currentTick();
        UUID ownerId = owner.getUUID();
        if (!canStartBreakerCleave(ownerId, now)) {
            return false;
        }
        if (!ChordChainDispatcher.validateSource(ticket,
                ChordCuriosHelper.getOrderedChordChain(owner), ChordConfig::isRelicEnabled)) {
            return false;
        }
        int delay = Math.max(1, ChordConfig.breakerCleaveDropDelayTicks());
        BreakerState state = BREAKER_STATES.computeIfAbsent(ownerId, key -> new BreakerState());
        state.startLockUntil = now + delay + 1; // Keep the due tick locked through END settlement.
        int dyeColor = inheritedColor >= 0
                ? inheritedColor : ChordRelicType.BREAKER_CLEAVE.secondaryColor();
        S2CChordFxPacket packet = new S2CChordFxPacket(
                S2CChordFxPacket.FX_BREAKER_CLEAVE_DROP,
                origin.x, origin.y, origin.z,
                end.x, end.y, end.z,
                ChordRelicType.BREAKER_CLEAVE.primaryColor(), dyeColor,
                (byte) ChordRelicType.BREAKER_CLEAVE.domain().ordinal(),
                (byte) inheritedDomainOrdinal,
                Math.max(0.45F, effScale), 18, level.random.nextInt());
        ChordNetwork.sendFxNearby(level, origin, packet);
        playSound(level, origin, SoundEvents.TRIDENT_RIPTIDE_1, 0.6F, 1.15F);
        BreakerDrop drop = new BreakerDrop(nextBreakerDropId++, ownerId, level.dimension(),
                ticket, origin, end, effScale, dmgMult, baseDamage, ticket.procMult(),
                dyeColor, inheritedDomainOrdinal, now + delay, onFirstHit);
        BREAKER_DROPS.add(drop);
        return true;
    }

    private static void tickBreakerDrops(MinecraftServer server, long now) {
        if (BREAKER_DROPS.isEmpty()) {
            return;
        }
        for (BreakerDrop drop : new ArrayList<>(BREAKER_DROPS)) {
            if (drop == null || !drop.active || now < drop.dueTick) {
                continue;
            }
            drop.active = false;
            ServerPlayer owner = server.getPlayerList().getPlayer(drop.ownerId);
            if (owner == null || !owner.isAlive() || owner.isSpectator()
                    || !(owner.level() instanceof ServerLevel level)
                    || !level.dimension().equals(drop.dimension)) {
                continue;
            }
            if (!ChordChainDispatcher.validateSource(drop.ticket,
                    ChordCuriosHelper.getOrderedChordChain(owner), ChordConfig::isRelicEnabled)) {
                continue;
            }
            settleBreakerDrop(owner, level, drop, now);
        }
        BREAKER_DROPS.removeIf(drop -> drop == null || !drop.active);
    }

    private static void settleBreakerDrop(ServerPlayer owner, ServerLevel level,
                                          BreakerDrop drop, long now) {
        double width = Math.max(0.2D, ChordConfig.breakerCleaveWidth());
        List<LivingEntity> victims = findBreakerFissureTargets(owner, level,
                drop.origin, drop.end, width);
        float damageMultiplier = (float) ChordConfig.breakerCleaveDamageMultiplier();
        int hitCount = 0;
        LivingEntity primary = null;
        Vec3 primaryPos = drop.end;
        for (LivingEntity victim : victims) {
            if (victim == null || !victim.isAlive() || victim.level() != level) {
                continue;
            }
            float damage = computeBreakerHitDamage(drop.baseDamage,
                    victim.getHealth(), victim.getMaxHealth(), damageMultiplier,
                    drop.effScale, drop.dmgMult, drop.procMult);
            boolean hit = ChordPipelineEngine.dealEffectDamage(owner, victim, damage, true);
            if (!hit) {
                continue;
            }
            hitCount++;
            if (primary == null) {
                primary = victim;
                primaryPos = victim.getBoundingBox().getCenter();
            }
            if (victim.isAlive()) {
                ChordControlManager.applyStun(owner, victim,
                        ChordConfig.breakerCleaveStunTicks(),
                        ChordConfig.breakerCleaveStunImmunityTicks());
            }
        }
        if (hitCount > 0) {
            drop.notifyFirstHit();
        }
        S2CChordFxPacket fissure = new S2CChordFxPacket(
                S2CChordFxPacket.FX_BREAKER_CLEAVE_FISSURE,
                drop.origin.x, drop.origin.y, drop.origin.z,
                drop.end.x, drop.end.y, drop.end.z,
                ChordRelicType.BREAKER_CLEAVE.primaryColor(), drop.dyeColor,
                (byte) ChordRelicType.BREAKER_CLEAVE.domain().ordinal(),
                (byte) drop.inheritedDomainOrdinal,
                (float) width, 16, level.random.nextInt());
        ChordNetwork.sendFxNearby(level, drop.origin, fissure);
        playSound(level, drop.origin, SoundEvents.ANVIL_LAND, 0.65F, 0.75F);
        playSound(level, drop.origin, SoundEvents.PLAYER_ATTACK_SWEEP, 0.7F, 1.3F);

        BreakerState state = BREAKER_STATES.computeIfAbsent(drop.ownerId,
                key -> new BreakerState());
        state.cooldownUntil = now + breakerCooldownTicks(hitCount > 0);
        if (hitCount > 0) {
            ChordChainDispatcher.advance(drop.ticket, owner,
                    primary != null && primary.isAlive() ? primary : null, primaryPos,
                    Math.max(1, ChordConfig.procMaxSecondaryBranches() + 1),
                    drop.baseDamage);
        }
    }

    private static List<LivingEntity> findBreakerFissureTargets(ServerPlayer owner,
                                                                 ServerLevel level,
                                                                 Vec3 origin, Vec3 end,
                                                                 double width) {
        double halfWidth = Math.max(0.1D, width * 0.5D);
        AABB box = new AABB(
                Math.min(origin.x, end.x) - halfWidth - 0.5D,
                Math.min(origin.y, end.y) - 0.5D,
                Math.min(origin.z, end.z) - halfWidth - 0.5D,
                Math.max(origin.x, end.x) + halfWidth + 0.5D,
                Math.max(origin.y, end.y) + FISSURE_VERTICAL_TOLERANCE + 0.5D,
                Math.max(origin.z, end.z) + halfWidth + 0.5D);
        List<LivingEntity> result = new ArrayList<>();
        for (LivingEntity candidate : level.getEntitiesOfClass(LivingEntity.class, box,
                entity -> ChordPipelineEngine.isValidTargetForPlayer(owner, entity))) {
            if (isWithinBreakerFissure(candidate.getBoundingBox().getCenter(),
                    origin, end, width)
                    || isWithinBreakerFissure(candidate.position(), origin, end, width)) {
                result.add(candidate);
            }
        }
        result.sort(Comparator.comparingDouble(
                entity -> entity.getBoundingBox().getCenter().distanceToSqr(origin)));
        return result;
    }

    // ------------------------------------------------------------------
    // Excalibur Arc / independent Aegis shield
    // ------------------------------------------------------------------

    public static List<LivingEntity> findExcaliburArcTargets(ServerPlayer owner,
                                                              ServerLevel level,
                                                              Vec3 center, Vec3 direction,
                                                              double radius,
                                                              double arcDegrees) {
        if (owner == null || level == null || level.isClientSide || center == null
                || direction == null) {
            return List.of();
        }
        double r = Math.max(0.1D, radius);
        double verticalExtent = r + ARC_VERTICAL_TOLERANCE;
        AABB box = new AABB(
                center.x - r, center.y - verticalExtent, center.z - r,
                center.x + r, center.y + verticalExtent, center.z + r);
        List<LivingEntity> result = new ArrayList<>();
        for (LivingEntity candidate : level.getEntitiesOfClass(LivingEntity.class, box,
                entity -> ChordPipelineEngine.isValidTargetForPlayer(owner, entity))) {
            if (isWithinExcaliburArc(candidate.getBoundingBox().getCenter(), center,
                    direction, r, arcDegrees)
                    || isWithinExcaliburArc(candidate.position(), center, direction,
                    r, arcDegrees)) {
                result.add(candidate);
            }
        }
        result.sort(Comparator.comparingDouble(
                entity -> entity.getBoundingBox().getCenter().distanceToSqr(center)));
        return result;
    }

    public static void refreshExcaliburShield(ServerPlayer owner, float fxScale,
                                              byte inheritedDomainOrdinal) {
        if (owner == null || !owner.isAlive() || !(owner.level() instanceof ServerLevel level)
                || level.isClientSide) {
            return;
        }
        long now = ChordPipelineEngine.currentTick();
        UUID ownerId = owner.getUUID();
        float newAmount = Math.max(0.0F, (float) ChordConfig.excaliburArcShieldAmount());
        float before = getAegisAmount(ownerId, now);
        float effective = refreshAegisShield(ownerId, now);
        if (before > newAmount + SHIELD_EPSILON && effective > newAmount + SHIELD_EPSILON) {
            // A stronger True Excalibur shield is active: the weak 4.0f refresh must not
            // overwrite amount, expiry, visual owner or colour metadata.
            return;
        }
        AegisState state = AEGIS_STATES.get(ownerId);
        if (state != null) {
            state.fxScale = Math.max(0.5F, fxScale);
            state.inheritedDomainOrdinal = inheritedDomainOrdinal;
            state.trueExcalibur = false;
        }
        sendAegisFx(level, owner, Math.max(0.5F, fxScale), inheritedDomainOrdinal);
        playSound(level, owner.position(), SoundEvents.AMETHYST_BLOCK_CHIME, 0.55F, 1.55F);
    }

    /**
     * v0.9.0 True Excalibur independent shield pool: 6.0f / 80t by default.
     * The weaker normal Excalibur 4.0f refresh cannot overwrite or shorten it.
     */
    public static float refreshTrueExcaliburShield(ServerPlayer owner, float fxScale,
                                                   byte inheritedDomainOrdinal) {
        if (owner == null || !owner.isAlive() || !(owner.level() instanceof ServerLevel level)
                || level.isClientSide) {
            return 0.0F;
        }
        long now = ChordPipelineEngine.currentTick();
        float amount = refreshAegisShield(owner.getUUID(), now,
                (float) ChordConfig.trueExcaliburArcShieldAmount(),
                ChordConfig.trueExcaliburArcShieldDurationTicks());
        AegisState state = AEGIS_STATES.get(owner.getUUID());
        if (state != null) {
            state.fxScale = Math.max(0.5F, fxScale);
            state.inheritedDomainOrdinal = inheritedDomainOrdinal;
            state.trueExcalibur = true;
        }
        sendTrueAegisFx(level, owner, Math.max(0.5F, fxScale), inheritedDomainOrdinal);
        playSound(level, owner.position(), SoundEvents.AMETHYST_BLOCK_CHIME, 0.6F, 1.7F);
        return amount;
    }

    private static void sendAegisFx(ServerLevel level, ServerPlayer owner,
                                    float radius, byte inheritedDomainOrdinal) {
        Vec3 pos = owner.position();
        S2CChordFxPacket packet = new S2CChordFxPacket(
                S2CChordFxPacket.FX_EXCALIBUR_AEGIS,
                pos.x, pos.y, pos.z,
                pos.x, pos.y, pos.z,
                ChordRelicType.EXCALIBUR_ARC.primaryColor(),
                ChordRelicType.EXCALIBUR_ARC.secondaryColor(),
                (byte) ChordRelicType.EXCALIBUR_ARC.domain().ordinal(),
                inheritedDomainOrdinal,
                radius, 12, owner.getId());
        ChordNetwork.sendFxNearby(level, pos, packet);
    }

    private static void sendTrueAegisFx(ServerLevel level, ServerPlayer owner,
                                        float radius, byte inheritedDomainOrdinal) {
        Vec3 pos = owner.position();
        S2CChordFxPacket packet = new S2CChordFxPacket(
                S2CChordFxPacket.FX_EXCALIBUR_AEGIS,
                pos.x, pos.y, pos.z,
                pos.x, pos.y, pos.z,
                ChordRelicType.TRUE_EXCALIBUR_ARC.primaryColor(),
                ChordRelicType.TRUE_EXCALIBUR_ARC.secondaryColor(),
                (byte) ChordRelicType.TRUE_EXCALIBUR_ARC.domain().ordinal(),
                inheritedDomainOrdinal,
                radius, 12, owner.getId());
        ChordNetwork.sendFxNearby(level, pos, packet);
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onLivingDamage(LivingDamageEvent event) {
        if (event == null || event.isCanceled()) {
            return;
        }
        if (!(event.getEntity() instanceof ServerPlayer player)
                || player.level().isClientSide) {
            return;
        }
        float amount = event.getAmount();
        if (!player.serverLevel().getServer().isSameThread() || !Float.isFinite(amount) || amount <= 0.0F) {
            return;
        }
        long now = ChordPipelineEngine.currentTick();
        UUID ownerId = player.getUUID();
        AegisState state = AEGIS_STATES.get(ownerId);
        if (state == null || state.amount <= SHIELD_EPSILON || now >= state.expireTick) {
            AEGIS_STATES.remove(ownerId);
            return;
        }
        float fxScale = state.fxScale;
        byte inheritedDomainOrdinal = state.inheritedDomainOrdinal;
        AegisAbsorption absorption = absorbAegis(ownerId, amount, now);
        if (absorption.absorbed <= 0.0F) {
            return;
        }
        event.setAmount(absorption.remainingDamage);
        if (player.level() instanceof ServerLevel level) {
            sendAegisFx(level, player, fxScale, inheritedDomainOrdinal);
            playSound(level, player.position(), SoundEvents.AMETHYST_BLOCK_CHIME,
                    0.45F, 1.75F);
        }
    }

    // ------------------------------------------------------------------
    // True Umbral Disc
    // ------------------------------------------------------------------

    @Nullable
    public static UmbralCastContext startUmbralCast(ServerLevel level, ServerPlayer owner,
                                                    @Nullable ChordChainTicket ticket,
                                                    Vec3 center, Vec3 direction,
                                                    float effScale, float dmgMult,
                                                    float baseDamage,
                                                    int inheritedDomainOrdinal,
                                                    @Nullable Runnable onFirstHit) {
        if (level == null || level.isClientSide || owner == null || ticket == null
                || center == null || direction == null
                || !owner.isAlive() || owner.isSpectator()
                || !owner.level().dimension().equals(level.dimension())) {
            return null;
        }
        if (!isUmbralTicketValid(ticket, ChordCuriosHelper.getOrderedChordChain(owner))) {
            return null;
        }
        AimBasis aim = ChordAimPolicy.resolve(ChordAimPolicy.FULL_3D, direction,
                owner.getYRot());
        Vec3 dir = aim.forward;
        double range = Math.max(1.0D, ChordConfig.trueUmbralDiscRange());
        float step = (float) Math.max(0.05D, ChordConfig.trueUmbralDiscStepSpeed());
        Vec3 desiredEnd = center.add(dir.scale(range));
        BlockHitResult clip = level.clip(new ClipContext(center, desiredEnd,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, owner));
        Vec3 wallPoint = clip != null && clip.getType() == HitResult.Type.BLOCK
                ? clip.getLocation() : null;
        DiscFlightPlan plan = planUmbralDiscFlight(center, dir, range, step, wallPoint);
        float ringRadius = Math.max(0.5F,
                (float) (ChordConfig.trueUmbralRingRadius() * effScale));
        float discRadius = Math.max(0.3F,
                (float) (ChordConfig.trueUmbralDiscRadius() * effScale));
        int castId = nextUmbralCastId++;
        Vec3 lookPoint = center.add(dir.scale(ringRadius));
        S2CChordFxPacket ringPacket = new S2CChordFxPacket(
                S2CChordFxPacket.FX_TRUE_UMBRAL_RING,
                center.x, center.y, center.z,
                lookPoint.x, lookPoint.y, lookPoint.z,
                ChordRelicType.TRUE_UMBRAL_DISC.secondaryColor(),
                ChordRelicType.TRUE_UMBRAL_DISC.primaryColor(),
                (byte) ChordRelicType.TRUE_UMBRAL_DISC.domain().ordinal(),
                (byte) inheritedDomainOrdinal,
                ringRadius, 10, castId);
        S2CChordFxPacket discPacket = new S2CChordFxPacket(
                S2CChordFxPacket.FX_TRUE_UMBRAL_DISC,
                plan.origin.x, plan.origin.y, plan.origin.z,
                plan.end.x, plan.end.y, plan.end.z,
                ChordRelicType.TRUE_UMBRAL_DISC.primaryColor(),
                ChordRelicType.TRUE_UMBRAL_DISC.secondaryColor(),
                (byte) ChordRelicType.TRUE_UMBRAL_DISC.domain().ordinal(),
                (byte) inheritedDomainOrdinal,
                discRadius, plan.flightTicks, castId);
        ChordNetwork.sendFxNearby(level, center, ringPacket);
        ChordNetwork.sendFxNearby(level, center, discPacket);
        playSound(level, center, SoundEvents.PLAYER_ATTACK_SWEEP, 0.85F, 1.25F);
        playSound(level, center, SoundEvents.AMETHYST_BLOCK_RESONATE, 0.65F, 1.45F);
        UmbralCastContext cast = new UmbralCastContext(castId, owner.getUUID(),
                level.dimension(), ticket, plan, dir, step, discRadius, effScale,
                dmgMult, baseDamage, ticket.procMult(), onFirstHit);
        UMBRAL_CASTS.add(cast);
        return cast;
    }

    // The swept capsule extends beyond the clipped endpoint. Check the radial
    // path too, before reserving a UUID or dispatching a downstream ticket.
    static boolean umbralVisible(ServerLevel level, ServerPlayer owner, Vec3 from, Vec3 to,
                                  LivingEntity target) {
        Vec3 center = target.getBoundingBox().getCenter();
        Vec3 step = to.subtract(from);
        double fraction = step.lengthSqr() < 1.0E-8D ? 0.0D
                : Math.max(0, Math.min(1, center.subtract(from).dot(step) / step.lengthSqr()));
        Vec3 start = from.lerp(to, fraction * 0.9999D);
        return level.clip(new ClipContext(start, center, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, owner)).getType() == HitResult.Type.MISS;
    }

    private static void tickUmbralCasts(MinecraftServer server, long now) {
        if (UMBRAL_CASTS.isEmpty()) {
            return;
        }
        for (UmbralCastContext cast : new ArrayList<>(UMBRAL_CASTS)) {
            if (cast == null || !cast.active) {
                continue;
            }
            ServerPlayer owner = server.getPlayerList().getPlayer(cast.ownerId);
            if (owner == null || !owner.isAlive() || owner.isSpectator()
                    || !(owner.level() instanceof ServerLevel level)
                    || !level.dimension().equals(cast.dimension)) {
                cast.deactivate();
                continue;
            }
            if (!isUmbralTicketValid(cast.ticket,
                    ChordCuriosHelper.getOrderedChordChain(owner))) {
                cast.deactivate();
                continue;
            }
            if (cast.remainingTicks <= 0) {
                cast.deactivate();
                continue;
            }
            Vec3 from = cast.currentPos;
            double remainingDistance = from.distanceTo(cast.plan.end);
            if (remainingDistance <= 1.0E-4D) {
                cast.deactivate();
                continue;
            }
            double move = Math.min(cast.stepSpeed, remainingDistance);
            Vec3 to = from.add(cast.direction.scale(move));
            boolean terminateAfterSegment = false;
            BlockHitResult wallHit = level.clip(new ClipContext(from, to,
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, owner));
            if (wallHit != null && wallHit.getType() == HitResult.Type.BLOCK) {
                double along = wallHit.getLocation().subtract(from).dot(cast.direction);
                if (along <= 1.0E-4D) {
                    cast.deactivate();
                    continue;
                }
                if (along < move - 1.0E-4D) {
                    to = from.add(cast.direction.scale(along));
                    terminateAfterSegment = true;
                }
            }
            List<LivingEntity> victims = ChordPipelineEngine.findTargetsAlongSegmentForPlayer(
                    owner, level, from, to, cast.radius);
            for (LivingEntity victim : victims) {
                if (victim == null || !victim.isAlive() || victim.level() != level) {
                    continue;
                }
                if (!umbralVisible(level, owner, from, to, victim) || !cast.markHit(victim.getUUID())) {
                    continue;
                }
                float damage = cast.baseDamage
                        * (float) ChordConfig.trueUmbralDiscDamageMultiplier()
                        * cast.effScale * cast.dmgMult * cast.procMult;
                boolean hit = ChordPipelineEngine.dealEffectDamage(owner, victim, damage, true);
                if (!hit) {
                    continue;
                }
                cast.notifyFirstHit();
                ChordChainDispatcher.advance(cast.ticket, owner,
                        victim.isAlive() ? victim : null, victim.getBoundingBox().getCenter(),
                        1, cast.baseDamage);
            }
            cast.currentPos = to;
            cast.remainingTicks--;
            if (terminateAfterSegment
                    || cast.currentPos.distanceToSqr(cast.plan.end) <= 1.0E-6D
                    || cast.remainingTicks <= 0) {
                cast.deactivate();
            }
        }
        UMBRAL_CASTS.removeIf(cast -> cast == null || !cast.active);
    }

    // ------------------------------------------------------------------
    // Lifecycle / cleanup
    // ------------------------------------------------------------------

    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        clearRuntimeState();
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        clearRuntimeState();
    }

    @SubscribeEvent
    public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event != null && event.getEntity() instanceof ServerPlayer player) {
            clearOwner(player.getUUID());
        }
    }

    @SubscribeEvent
    public static void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event != null && event.getEntity() instanceof ServerPlayer player) {
            clearOwner(player.getUUID());
        }
    }

    @SubscribeEvent
    public static void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event != null && event.getEntity() instanceof ServerPlayer player) {
            clearOwner(player.getUUID());
        }
    }

    @SubscribeEvent
    public static void onLivingDeath(LivingDeathEvent event) {
        if (event != null && event.getEntity() instanceof ServerPlayer player
                && !player.level().isClientSide) {
            clearOwner(player.getUUID());
        }
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        MinecraftServer server = event.getServer();
        if (server == null) {
            return;
        }
        long now = ChordPipelineEngine.currentTick();
        tickBreakerDrops(server, now);
        tickUmbralCasts(server, now);
        cleanupExpiredAegis(now);
        pruneBreakerStates(now);
    }

    private static void cleanupExpiredAegis(long now) {
        if (AEGIS_STATES.isEmpty()) {
            return;
        }
        AEGIS_STATES.entrySet().removeIf(entry -> {
            AegisState state = entry.getValue();
            return state == null || now >= state.expireTick
                    || state.amount <= SHIELD_EPSILON;
        });
    }

    private static void pruneBreakerStates(long now) {
        if (BREAKER_STATES.isEmpty()) {
            return;
        }
        BREAKER_STATES.entrySet().removeIf(entry -> {
            BreakerState state = entry.getValue();
            return state == null || (!shouldBlockBreakerStart(now, state.startLockUntil,
                    state.cooldownUntil) && state.startLockUntil <= now
                    && state.cooldownUntil <= now);
        });
    }

    private static void clearOwner(@Nullable UUID ownerId) {
        if (ownerId == null) {
            return;
        }
        BREAKER_STATES.remove(ownerId);
        for (BreakerDrop drop : BREAKER_DROPS) {
            if (drop != null && ownerId.equals(drop.ownerId)) {
                drop.active = false;
            }
        }
        BREAKER_DROPS.removeIf(drop -> drop == null || !drop.active);
        for (UmbralCastContext cast : UMBRAL_CASTS) {
            if (cast != null && ownerId.equals(cast.ownerId)) {
                cast.deactivate();
            }
        }
        UMBRAL_CASTS.removeIf(cast -> cast == null || !cast.active);
        AEGIS_STATES.remove(ownerId);
    }

    private static Vec3 normalizeHorizontal(@Nullable Vec3 direction) {
        if (direction == null) {
            return new Vec3(0.0D, 0.0D, 1.0D);
        }
        Vec3 horizontal = new Vec3(direction.x, 0.0D, direction.z);
        if (horizontal.lengthSqr() < 1.0E-6D) {
            return new Vec3(0.0D, 0.0D, 1.0D);
        }
        return horizontal.normalize();
    }

    private static void playSound(ServerLevel level, Vec3 pos, SoundEvent sound,
                                   float volume, float pitch) {
        if (level == null || pos == null || sound == null) {
            return;
        }
        float adjusted = volume * (float) ChordConfig.soundVolumeMultiplier();
        if (adjusted <= 0.0F) {
            return;
        }
        level.playSound(null, pos.x, pos.y, pos.z, sound, SoundSource.PLAYERS, adjusted, pitch);
    }

    // ------------------------------------------------------------------
    // Public value types / internal runtime state
    // ------------------------------------------------------------------

    public static final class AegisAbsorption {
        public final float absorbed;
        public final float remainingDamage;
        public final float remainingShield;

        public AegisAbsorption(float absorbed, float remainingDamage, float remainingShield) {
            this.absorbed = absorbed;
            this.remainingDamage = remainingDamage;
            this.remainingShield = remainingShield;
        }
    }

    public static final class DiscFlightPlan {
        public final Vec3 origin;
        public final Vec3 end;
        public final double distance;
        public final int flightTicks;
        public final boolean blocked;

        public DiscFlightPlan(Vec3 origin, Vec3 end, double distance,
                              int flightTicks, boolean blocked) {
            this.origin = origin;
            this.end = end;
            this.distance = distance;
            this.flightTicks = flightTicks;
            this.blocked = blocked;
        }
    }

    public static final class UmbralCastContext {
        final int id;
        final UUID ownerId;
        final ResourceKey<Level> dimension;
        final ChordChainTicket ticket;
        final DiscFlightPlan plan;
        final Vec3 direction;
        final float stepSpeed;
        final float radius;
        final float effScale;
        final float dmgMult;
        final float baseDamage;
        final float procMult;
        @Nullable
        final Runnable onFirstHit;
        final Set<UUID> hitEntities = new HashSet<>();
        Vec3 currentPos;
        int remainingTicks;
        boolean active = true;
        boolean firstHitNotified = false;

        UmbralCastContext(int id, UUID ownerId, ResourceKey<Level> dimension,
                          ChordChainTicket ticket, DiscFlightPlan plan, Vec3 direction,
                          float stepSpeed, float radius, float effScale, float dmgMult,
                          float baseDamage, float procMult, @Nullable Runnable onFirstHit) {
            this.id = id;
            this.ownerId = ownerId;
            this.dimension = dimension;
            this.ticket = ticket;
            this.plan = plan;
            this.direction = direction;
            this.stepSpeed = stepSpeed;
            this.radius = radius;
            this.effScale = effScale;
            this.dmgMult = dmgMult;
            this.baseDamage = baseDamage;
            this.procMult = procMult;
            this.onFirstHit = onFirstHit;
            this.currentPos = plan.origin;
            this.remainingTicks = plan.flightTicks;
        }

        public boolean markHit(@Nullable UUID targetId) {
            return tryMarkUmbralHit(hitEntities, targetId);
        }

        public int markedHitCount() {
            return hitEntities.size();
        }

        void notifyFirstHit() {
            if (firstHitNotified) {
                return;
            }
            firstHitNotified = true;
            if (onFirstHit != null) {
                onFirstHit.run();
            }
        }

        void deactivate() {
            active = false;
        }
    }

    private static final class BreakerState {
        long startLockUntil = Long.MIN_VALUE;
        long cooldownUntil = Long.MIN_VALUE;
    }

    private static final class BreakerDrop {
        final int id;
        final UUID ownerId;
        final ResourceKey<Level> dimension;
        final ChordChainTicket ticket;
        final Vec3 origin;
        final Vec3 end;
        final float effScale;
        final float dmgMult;
        final float baseDamage;
        final float procMult;
        final int dyeColor;
        final int inheritedDomainOrdinal;
        final long dueTick;
        @Nullable
        final Runnable onFirstHit;
        boolean active = true;
        boolean firstHitNotified = false;

        BreakerDrop(int id, UUID ownerId, ResourceKey<Level> dimension,
                    ChordChainTicket ticket, Vec3 origin, Vec3 end, float effScale,
                    float dmgMult, float baseDamage, float procMult, int dyeColor,
                    int inheritedDomainOrdinal, long dueTick,
                    @Nullable Runnable onFirstHit) {
            this.id = id;
            this.ownerId = ownerId;
            this.dimension = dimension;
            this.ticket = ticket;
            this.origin = origin;
            this.end = end;
            this.effScale = effScale;
            this.dmgMult = dmgMult;
            this.baseDamage = baseDamage;
            this.procMult = procMult;
            this.dyeColor = dyeColor;
            this.inheritedDomainOrdinal = inheritedDomainOrdinal;
            this.dueTick = dueTick;
            this.onFirstHit = onFirstHit;
        }

        void notifyFirstHit() {
            if (firstHitNotified) {
                return;
            }
            firstHitNotified = true;
            if (onFirstHit != null) {
                onFirstHit.run();
            }
        }
    }

    private static final class AegisState {
        float amount;
        long expireTick;
        float fxScale = 1.25F;
        byte inheritedDomainOrdinal = -1;
        boolean trueExcalibur = false;

        AegisState(float amount, long expireTick) {
            this.amount = amount;
            this.expireTick = expireTick;
        }
    }
}

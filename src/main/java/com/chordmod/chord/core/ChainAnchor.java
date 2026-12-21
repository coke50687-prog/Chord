package com.chordmod.chord.core;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Immutable spatial anchor carried by {@link ChordChainTicket}.
 *
 * <p>The three-state anchor replaces client-side random spawn guesses with an explicit
 * server contract:</p>
 * <ul>
 *   <li>{@link AnchorKind#EMITTER_PATH}: a live cast / flying sword emits from its current
 *       path origin.</li>
 *   <li>{@link AnchorKind#IMPACT_POINT}: an instant effect has distinct origin and impact
 *       points; a non-zero impact point launches from {@code origin}.</li>
 *   <li>{@link AnchorKind#TARGET_SELF}: single-point anchoring; ballistic launch degrades to
 *       a server-generated overhead diving start so the client never rolls spawn positions.</li>
 * </ul>
 */
public final class ChainAnchor {
    public enum AnchorKind {
        EMITTER_PATH,
        IMPACT_POINT,
        TARGET_SELF
    }

    public static final double OVERHEAD_MIN_HEIGHT = 2.5D;
    public static final double OVERHEAD_MAX_HEIGHT = 4.5D;
    public static final double OVERHEAD_MIN_HORIZONTAL = 1.2D;
    public static final double OVERHEAD_MAX_HORIZONTAL = 2.6D;
    private static final double ZERO_DISTANCE_SQ = 1.0E-6D;
    private static final double CLEARANCE_STEP = 0.25D;
    private static final double MIN_OVERHEAD_HEIGHT = 0.5D;

    public final AnchorKind kind;
    public final Vec3 origin;
    public final Vec3 impact;
    /** Server entity id of the anchor's preferred target, or {@code -1} when absent. */
    public final int targetEntityId;

    public ChainAnchor(AnchorKind kind, Vec3 origin, @Nullable Vec3 impact) {
        this(kind, origin, impact, -1);
    }

    public ChainAnchor(AnchorKind kind, Vec3 origin, @Nullable Vec3 impact, int targetEntityId) {
        this.kind = kind == null ? AnchorKind.TARGET_SELF : kind;
        this.origin = finiteOrZero(origin);
        this.impact = impact == null ? this.origin : finiteOrZero(impact);
        this.targetEntityId = targetEntityId;
    }

    public static ChainAnchor emitterPath(@Nullable Vec3 origin) {
        Vec3 point = finiteOrZero(origin);
        return new ChainAnchor(AnchorKind.EMITTER_PATH, point, point);
    }

    public static ChainAnchor emitterPath(@Nullable Vec3 origin, int targetEntityId) {
        Vec3 point = finiteOrZero(origin);
        return new ChainAnchor(AnchorKind.EMITTER_PATH, point, point, targetEntityId);
    }

    public static ChainAnchor impactPoint(@Nullable Vec3 origin, @Nullable Vec3 impact) {
        Vec3 start = finiteOrZero(origin);
        return new ChainAnchor(AnchorKind.IMPACT_POINT, start,
                impact == null ? start : finiteOrZero(impact));
    }

    public static ChainAnchor impactPoint(@Nullable Vec3 origin, @Nullable Vec3 impact,
                                          int targetEntityId) {
        Vec3 start = finiteOrZero(origin);
        Vec3 end = impact == null ? start : finiteOrZero(impact);
        return new ChainAnchor(AnchorKind.IMPACT_POINT, start, end, targetEntityId);
    }

    public static ChainAnchor targetSelf(@Nullable Vec3 point) {
        Vec3 anchor = finiteOrZero(point);
        return new ChainAnchor(AnchorKind.TARGET_SELF, anchor, anchor);
    }

    public static ChainAnchor targetSelf(@Nullable Vec3 point, int targetEntityId) {
        Vec3 anchor = finiteOrZero(point);
        return new ChainAnchor(AnchorKind.TARGET_SELF, anchor, anchor, targetEntityId);
    }

    public AnchorKind kind() {
        return kind;
    }

    public Vec3 origin() {
        return origin;
    }

    public Vec3 impact() {
        return impact;
    }

    /** Emitter / launch origin carried through the whole chain. */
    public Vec3 emitterPos() {
        return origin;
    }

    /** Impact endpoint carried separately from the emitter origin. */
    public Vec3 impactPos() {
        return impact;
    }

    public int targetEntityId() {
        return targetEntityId;
    }

    /** Returns a copy carrying a preferred target entity id without touching positions. */
    public ChainAnchor withTargetEntity(int entityId) {
        return new ChainAnchor(kind, origin, impact, entityId);
    }

    /** Returns a copy with a new emitter origin while preserving the impact point and target. */
    public ChainAnchor withEmitterPos(@Nullable Vec3 newOrigin) {
        Vec3 point = finiteOrZero(newOrigin);
        return new ChainAnchor(kind, point,
                kind == AnchorKind.EMITTER_PATH ? point : impact, targetEntityId);
    }

    /**
     * Pure ballistic launch resolver using an injectable clearance predicate.
     * This overload is safe for headless unit tests.
     *
     * @param anchor         spatial anchor state
     * @param targetCenter   target aiming point (never null; zero is used as fallback)
     * @param clearanceProbe returns {@code true} when the candidate point is unobstructed;
     *                       may be {@code null} to skip block checks
     * @param random         deterministic server random source
     */
    public static BallisticLaunch resolveBallisticLaunch(@Nullable ChainAnchor anchor,
                                                         @Nullable Vec3 targetCenter,
                                                         @Nullable Predicate<Vec3> clearanceProbe,
                                                         @Nullable RandomSource random) {
        ChainAnchor safeAnchor = anchor == null
                ? targetSelf(Vec3.ZERO)
                : anchor;
        Vec3 target = finiteOrZero(targetCenter);
        boolean overhead = safeAnchor.kind == AnchorKind.TARGET_SELF
                || safeAnchor.origin.distanceToSqr(target) <= ZERO_DISTANCE_SQ
                || (safeAnchor.kind == AnchorKind.IMPACT_POINT
                && safeAnchor.origin.distanceToSqr(safeAnchor.impact) <= ZERO_DISTANCE_SQ);
        if (!overhead) {
            Vec3 delta = target.subtract(safeAnchor.origin);
            double distance = delta.length();
            Vec3 direction = distance <= 1.0E-6D
                    ? new Vec3(0.0D, -1.0D, 0.0D)
                    : delta.scale(1.0D / distance);
            return new BallisticLaunch(safeAnchor.origin, target, direction, distance,
                    false, false, 0.0D);
        }
        return buildOverheadLaunch(target, clearanceProbe, random);
    }

    /**
     * Server overload that performs real block clearance / ceiling probing with
     * {@link ClipContext.Block#COLLIDER}.
     */
    public static BallisticLaunch resolveBallisticLaunch(@Nullable ChainAnchor anchor,
                                                         @Nullable Vec3 targetCenter,
                                                         @Nullable ServerLevel level,
                                                         @Nullable RandomSource random) {
        if (level == null) {
            return resolveBallisticLaunch(anchor, targetCenter, (Predicate<Vec3>) null, random);
        }
        ChainAnchor safeAnchor = anchor == null ? targetSelf(Vec3.ZERO) : anchor;
        Vec3 target = finiteOrZero(targetCenter);
        boolean overhead = safeAnchor.kind == AnchorKind.TARGET_SELF
                || safeAnchor.origin.distanceToSqr(target) <= ZERO_DISTANCE_SQ
                || (safeAnchor.kind == AnchorKind.IMPACT_POINT
                && safeAnchor.origin.distanceToSqr(safeAnchor.impact) <= ZERO_DISTANCE_SQ);
        if (!overhead) {
            Vec3 delta = target.subtract(safeAnchor.origin);
            double distance = delta.length();
            Vec3 direction = distance <= 1.0E-6D
                    ? new Vec3(0.0D, -1.0D, 0.0D)
                    : delta.scale(1.0D / distance);
            return new BallisticLaunch(safeAnchor.origin, target, direction, distance,
                    false, false, 0.0D);
        }
        return buildOverheadLaunch(target, point -> isServerPointClear(level, target, point), random);
    }

    /**
     * Deferred-level overload for callers that resolve the server level lazily on the server
     * thread; a null supplier degrades to the pure no-block-check path.
     */
    public static BallisticLaunch resolveBallisticLaunch(@Nullable ChainAnchor anchor,
                                                         @Nullable Vec3 targetCenter,
                                                         @Nullable Supplier<ServerLevel> levelSupplier,
                                                         @Nullable RandomSource random) {
        ServerLevel level = null;
        if (levelSupplier != null) {
            try {
                level = levelSupplier.get();
            } catch (Throwable ignored) {
                level = null;
            }
        }
        return resolveBallisticLaunch(anchor, targetCenter, level, random);
    }

    private static boolean isServerPointClear(ServerLevel level, Vec3 target, Vec3 point) {
        if (!level.noCollision(new AABB(point, point).inflate(0.15D))) {
            return false;
        }
        // Also clip the column from the target up to the candidate so a free cell above
        // a roof cannot bypass the ceiling.
        if (target.distanceToSqr(point) > ZERO_DISTANCE_SQ) {
            HitResult hit = level.clip(new ClipContext(target, point,
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, null));
            return hit == null || hit.getType() == HitResult.Type.MISS;
        }
        return true;
    }

    private static BallisticLaunch buildOverheadLaunch(Vec3 target,
                                                       @Nullable Predicate<Vec3> clearanceProbe,
                                                       @Nullable RandomSource random) {
        RandomSource rng = random == null ? RandomSource.create() : random;
        double angle = rng.nextDouble() * Math.PI * 2.0D;
        double horizontal = OVERHEAD_MIN_HORIZONTAL
                + rng.nextDouble() * (OVERHEAD_MAX_HORIZONTAL - OVERHEAD_MIN_HORIZONTAL);
        double height = OVERHEAD_MIN_HEIGHT
                + rng.nextDouble() * (OVERHEAD_MAX_HEIGHT - OVERHEAD_MIN_HEIGHT);
        double offsetX = Math.cos(angle) * horizontal;
        double offsetZ = Math.sin(angle) * horizontal;
        Vec3 desired = target.add(offsetX, height, offsetZ);
        boolean clamped = false;
        Vec3 chosen = desired;
        if (!isClear(clearanceProbe, desired)) {
            clamped = true;
            boolean found = false;
            for (double h = height - CLEARANCE_STEP; h >= MIN_OVERHEAD_HEIGHT;
                 h -= CLEARANCE_STEP) {
                Vec3 candidate = target.add(offsetX, h, offsetZ);
                if (isClear(clearanceProbe, candidate)) {
                    chosen = candidate;
                    found = true;
                    break;
                }
            }
            if (!found) {
                // Extremely cramped space: try progressively closer overhead points.
                outer:
                for (double scale = 0.75D; scale >= 0.0D; scale -= 0.25D) {
                    for (double h = Math.min(height, 1.5D); h >= 0.25D; h -= CLEARANCE_STEP) {
                        Vec3 candidate = target.add(offsetX * scale, h, offsetZ * scale);
                        if (isClear(clearanceProbe, candidate)) {
                            chosen = candidate;
                            found = true;
                            break outer;
                        }
                    }
                }
            }
            if (!found) {
                chosen = target.add(0.0D, 0.1D, 0.0D);
            }
        }
        Vec3 delta = target.subtract(chosen);
        double distance = delta.length();
        Vec3 direction = distance <= 1.0E-6D
                ? new Vec3(0.0D, -1.0D, 0.0D)
                : delta.scale(1.0D / distance);
        return new BallisticLaunch(chosen, target, direction, distance,
                true, clamped, Math.max(0.0D, chosen.y - target.y));
    }

    private static boolean isClear(@Nullable Predicate<Vec3> clearanceProbe, Vec3 point) {
        if (clearanceProbe == null) {
            return true;
        }
        try {
            return clearanceProbe.test(point);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static Vec3 finiteOrZero(@Nullable Vec3 value) {
        if (value == null
                || !Double.isFinite(value.x)
                || !Double.isFinite(value.y)
                || !Double.isFinite(value.z)) {
            return Vec3.ZERO;
        }
        return value;
    }

    /** Immutable launch result returned by {@link #resolveBallisticLaunch}. */
    public static final class BallisticLaunch {
        public final Vec3 origin;
        public final Vec3 target;
        public final Vec3 direction;
        public final double distance;
        public final boolean overheadFallback;
        public final boolean ceilingClamped;
        public final double overheadHeight;

        public BallisticLaunch(Vec3 origin, Vec3 target, Vec3 direction, double distance,
                               boolean overheadFallback, boolean ceilingClamped,
                               double overheadHeight) {
            this.origin = origin;
            this.target = target;
            this.direction = direction;
            this.distance = distance;
            this.overheadFallback = overheadFallback;
            this.ceilingClamped = ceilingClamped;
            this.overheadHeight = overheadHeight;
        }

        public Vec3 origin() {
            return origin;
        }

        public Vec3 target() {
            return target;
        }

        public Vec3 direction() {
            return direction;
        }

        public double distance() {
            return distance;
        }

        public boolean overheadFallback() {
            return overheadFallback;
        }

        public boolean ceilingClamped() {
            return ceilingClamped;
        }

        public Vec3 start() {
            return origin;
        }

        public Vec3 launchOrigin() {
            return origin;
        }

        public Vec3 aimDirection() {
            return direction;
        }

        public boolean isOverheadFallback() {
            return overheadFallback;
        }
    }
}

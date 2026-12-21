package com.chordmod.chord.core;

import com.chordmod.chord.config.ChordConfig;
import com.chordmod.chord.network.ChordNetwork;
import com.chordmod.chord.network.S2CChordFxPacket;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Server-side v0.9.0 "万剑终章" manager and pure contract helpers for the seven new
 * {@code #blade} relics.
 *
 * <p>All timing / geometry helpers are pure static functions so the headless JUnit suite can
 * verify the red-line contracts without bootstrapping a Minecraft server. Runtime state is
 * cleared on server start/stop and player logout/dimension/respawn events.</p>
 */
public final class ChordV090BladeManager {
    public static final int TERRA_BEAT_COUNT = 4;
    public static final double BOUNCE_EPSILON = 0.03D;
    public static final int MAX_BOUNCES_PER_TICK = 2;
    public static final int MAX_MEOW_BOUNCES = 4;
    private static final double ZERO_DISTANCE_EPS = 1.0E-4D;

    private static final Map<UUID, TerraState> TERRA_STATES = new HashMap<>();
    private static final List<HorsemanPumpkin> PUMPKINS = new ArrayList<>();
    private static final List<FestiveBauble> BAUBLES = new ArrayList<>();
    private static final List<MeowProjectile> MEOWS = new ArrayList<>();
    private static final List<ZenithSwordState> ZENITH_SWORDS = new ArrayList<>();
    private static int nextTrackerId = 1;

    private ChordV090BladeManager() {
    }

    public static synchronized void clearRuntimeState() {
        TERRA_STATES.clear();
        PUMPKINS.clear();
        BAUBLES.clear();
        MEOWS.clear();
        ZENITH_SWORDS.clear();
        nextTrackerId = 1;
    }

    // ------------------------------------------------------------------
    // Shared aim / energy helpers
    // ------------------------------------------------------------------

    public static AimBasis aimBasis(ServerPlayer player, ChordAimPolicy policy) {
        Vec3 look = player == null ? new Vec3(0.0D, 0.0D, 1.0D) : player.getLookAngle();
        float fallbackYaw = player == null ? 0.0F : player.getYRot();
        return ChordAimPolicy.resolve(policy == null ? ChordAimPolicy.FULL_3D : policy,
                look, fallbackYaw);
    }

    /** Empty-swing charge threshold shared by client and server (Terra Blade bypasses 0.85/0.80). */
    public static float airSwingChargeThreshold(@Nullable ChordRelicType first) {
        return first == ChordRelicType.TERRA_BLADE ? 0.0F : 0.85F;
    }

    public static int reserveSharedVolleyBudget(@Nullable ChordChainTicket.RootBudget budget) {
        return budget == null ? 0 : budget.reserve(1);
    }

    // ------------------------------------------------------------------
    // 1) Terra Blade 4-beat combo state
    // ------------------------------------------------------------------

    public static synchronized int terraBeat(@Nullable UUID ownerId, long now) {
        if (ownerId == null) {
            return 0;
        }
        TerraState state = TERRA_STATES.get(ownerId);
        if (state == null) {
            return 0;
        }
        int retention = Math.max(1, ChordConfig.terraBladeComboRetentionTicks());
        if (state.hasCommit && now - state.lastCommitTick >= retention) {
            state.nextBeat = 0;
            state.hasCommit = false;
        }
        return Math.floorMod(state.nextBeat, TERRA_BEAT_COUNT);
    }

    public static synchronized boolean canStartTerraCast(@Nullable UUID ownerId, long now) {
        if (ownerId == null) {
            return false;
        }
        TerraState state = TERRA_STATES.get(ownerId);
        if (state == null || !state.hasAttempt) {
            return true;
        }
        int cooldown = Math.max(1, ChordConfig.terraBladeComboCooldownTicks());
        return now - state.lastAttemptTick >= cooldown;
    }

    /**
     * Commits one successful Terra Blade beat. Returns -1 when the per-player 8t dedup
     * cooldown blocks the cast; the beat cursor only advances on a non-negative return.
     */
    public static synchronized int tryCommitTerraBeat(@Nullable UUID ownerId, long now) {
        if (!canStartTerraCast(ownerId, now) || ownerId == null) {
            return -1;
        }
        int beat = terraBeat(ownerId, now);
        TerraState state = TERRA_STATES.computeIfAbsent(ownerId, key -> new TerraState());
        state.lastAttemptTick = now;
        state.hasAttempt = true;
        state.lastCommitTick = now;
        state.hasCommit = true;
        state.nextBeat = (beat + 1) % TERRA_BEAT_COUNT;
        return beat;
    }

    public static TerraBeatPlan planTerraBeat(int beat) {
        int normalized = Math.floorMod(beat, TERRA_BEAT_COUNT);
        return switch (normalized) {
            case 0 -> new TerraBeatPlan(0, 0, 0, false, false,
                    S2CChordFxPacket.FX_TERRA_SLASH, 1.0F);
            case 1 -> new TerraBeatPlan(1, 1, 0, false, false,
                    S2CChordFxPacket.FX_TERRA_SLASH, 1.00F);
            case 2 -> new TerraBeatPlan(2, -1, Math.max(1, ChordConfig.terraBladeBeamCount()),
                    true, false, S2CChordFxPacket.FX_TERRA_SPIN, 0.95F);
            default -> new TerraBeatPlan(3, -1, 0, false, true,
                    S2CChordFxPacket.FX_TERRA_CRESCENT, 1.25F);
        };
    }

    /**
     * Fan directions around the aim basis: the centre beam is forward, outer beams rotate
     * around {@code basis.up} at evenly spaced {@code spreadDegrees}.
     */
    public static List<Vec3> fanBeamDirections(AimBasis basis, int beamCount,
                                               double spreadDegrees) {
        if (basis == null || beamCount <= 0) {
            return List.of();
        }
        List<Vec3> result = new ArrayList<>(beamCount);
        if (beamCount == 1) {
            result.add(basis.forward);
            return result;
        }
        double half = Math.max(0.0D, spreadDegrees) * 0.5D;
        for (int i = 0; i < beamCount; i++) {
            double t = beamCount == 1 ? 0.5D : i / (double) (beamCount - 1);
            double angle = Math.toRadians(-half + 2.0D * half * t);
            Vec3 rotated = rotateAroundAxis(basis.forward, basis.up, angle);
            result.add(rotated.lengthSqr() < 1.0E-8D ? basis.forward : rotated.normalize());
        }
        return result;
    }

    public static Vec3 rotateAroundAxis(Vec3 vector, Vec3 axis, double angleRad) {
        if (vector == null || axis == null || axis.lengthSqr() < 1.0E-8D) {
            return vector == null ? Vec3.ZERO : vector;
        }
        Vec3 k = axis.normalize();
        double cos = Math.cos(angleRad);
        double sin = Math.sin(angleRad);
        return vector.scale(cos)
                .add(k.cross(vector).scale(sin))
                .add(k.scale(k.dot(vector) * (1.0D - cos)));
    }

    // ------------------------------------------------------------------
    // 2) Horseman Blade pumpkin constraints
    // ------------------------------------------------------------------

    public static boolean canRetargetHorseman(int retargetsUsed, int maxRetargets,
                                              double distance, double radius,
                                              boolean sameDimension) {
        if (!sameDimension || retargetsUsed < 0 || maxRetargets <= 0) {
            return false;
        }
        return retargetsUsed < maxRetargets
                && distance >= 0.0D
                && distance <= Math.max(0.0D, radius) + 1.0E-6D;
    }

    public static boolean shouldDissipateHorseman(boolean hasValidTarget, int ageTicks,
                                                  int maxLifetimeTicks, boolean sameDimension) {
        return !hasValidTarget
                || !sameDimension
                || ageTicks >= Math.max(1, maxLifetimeTicks);
    }

    public static int clampHorsemanIgniteTicks(int configuredTicks) {
        return Math.max(10, Math.min(20, configuredTicks));
    }

    public static Vec3 computeHorsemanPumpkinSpawn(Vec3 targetCenter, double height,
                                                   double horizontalOffset, double angleRad) {
        Vec3 center = targetCenter == null ? Vec3.ZERO : targetCenter;
        return center.add(Math.cos(angleRad) * horizontalOffset,
                Math.max(0.0D, height),
                Math.sin(angleRad) * horizontalOffset);
    }

    // ------------------------------------------------------------------
    // 3) Festive Blade bauble trajectory / mutual exclusion
    // ------------------------------------------------------------------

    public enum BaubleResolution {
        NONE,
        ENTITY_HIT,
        LAND_EXPLODE
    }

    /** One-shot resolved flag guaranteeing entity collision and landing explosion are exclusive. */
    public static final class BaubleTrigger {
        private boolean resolved;

        public BaubleTrigger() {
            this(false);
        }

        public BaubleTrigger(boolean alreadyResolved) {
            this.resolved = alreadyResolved;
        }

        public BaubleResolution resolve(boolean entityContact, boolean landed) {
            if (resolved) {
                return BaubleResolution.NONE;
            }
            if (entityContact) {
                resolved = true;
                return BaubleResolution.ENTITY_HIT;
            }
            if (landed) {
                resolved = true;
                return BaubleResolution.LAND_EXPLODE;
            }
            return BaubleResolution.NONE;
        }

        public boolean isResolved() {
            return resolved;
        }
    }

    public static int festiveTrailCount(double travelDistance, double interval, int maxCount) {
        return festiveTrailDropDistances(travelDistance, interval, maxCount).size();
    }

    public static List<Double> festiveTrailDropDistances(double travelDistance, double interval,
                                                          int maxCount) {
        List<Double> result = new ArrayList<>();
        double travel = Math.max(0.0D, travelDistance);
        double step = Math.max(0.1D, interval);
        int cap = Math.max(0, maxCount);
        for (int i = 1; i <= cap; i++) {
            double distance = step * i;
            if (distance > travel + 1.0E-6D) {
                break;
            }
            result.add(distance);
        }
        return List.copyOf(result);
    }

    public static List<Vec3> planFestiveTrailDrops(Vec3 origin, Vec3 direction,
                                                   double travelDistance, double interval,
                                                   int maxCount) {
        List<Vec3> drops = new ArrayList<>();
        if (origin == null || direction == null || direction.lengthSqr() < 1.0E-8D) {
            return List.of();
        }
        Vec3 dir = direction.normalize();
        for (double distance : festiveTrailDropDistances(travelDistance, interval, maxCount)) {
            drops.add(origin.add(dir.scale(distance)));
        }
        return List.copyOf(drops);
    }

    public static float festiveGlassPitch(RandomSource random) {
        double roll = random == null ? 0.5D : random.nextDouble();
        return (float) (1.35D + roll * 0.30D);
    }

    // ------------------------------------------------------------------
    // 4) Star Wrath ceiling compression
    // ------------------------------------------------------------------

    public static final double STAR_WRATH_MIN_SCATTER_RADIUS = 1.6D;
    public static final double STAR_WRATH_MAX_SCATTER_RADIUS = 2.4D;
    public static final double STAR_WRATH_MIN_SCATTER_SEPARATION = 1.2D;

    public static final class StarWrathMeteorPlan {
        public final Vec3 start;
        public final Vec3 impact;
        public final Vec3 fallDirection;
        public final double clearanceHeight;
        public final boolean ceilingClamped;
        public final boolean directBurst;
        public final int colourStage;

        public StarWrathMeteorPlan(Vec3 start, Vec3 impact, Vec3 fallDirection,
                                   double clearanceHeight, boolean ceilingClamped,
                                   boolean directBurst, int colourStage) {
            this.start = start;
            this.impact = impact;
            this.fallDirection = fallDirection;
            this.clearanceHeight = clearanceHeight;
            this.ceilingClamped = ceilingClamped;
            this.directBurst = directBurst;
            this.colourStage = colourStage;
        }
    }

    /**
     * Samples {@code count} ground impacts around {@code center}: every impact sits in the
     * 1.6..2.4 block annulus with a fresh random angle/distance, and no two impacts are
     * closer than 1.2 blocks so three meteors never stack on one point.
     */
    public static List<Vec3> planStarWrathImpacts(@Nullable Vec3 center, int count,
                                                  @Nullable RandomSource random) {
        Vec3 origin = center == null ? Vec3.ZERO : center;
        int total = Math.max(0, count);
        if (total == 0) {
            return List.of();
        }
        RandomSource rng = random == null ? RandomSource.create() : random;
        List<Vec3> impacts = new ArrayList<>(total);
        for (int i = 0; i < total; i++) {
            Vec3 chosen = null;
            for (int attempt = 0; attempt < 96; attempt++) {
                double angle = rng.nextDouble() * Math.PI * 2.0D;
                double radius = STAR_WRATH_MIN_SCATTER_RADIUS
                        + rng.nextDouble()
                        * (STAR_WRATH_MAX_SCATTER_RADIUS - STAR_WRATH_MIN_SCATTER_RADIUS);
                Vec3 candidate = origin.add(Math.cos(angle) * radius, 0.0D,
                        Math.sin(angle) * radius);
                if (isScatterSeparated(candidate, impacts)) {
                    chosen = candidate;
                    break;
                }
            }
            if (chosen == null) {
                double phase = rng.nextDouble() * Math.PI * 2.0D;
                for (int k = 0; k < total && chosen == null; k++) {
                    double angle = phase + (Math.PI * 2.0D * k / total);
                    Vec3 candidate = origin.add(Math.cos(angle) * 2.0D, 0.0D,
                            Math.sin(angle) * 2.0D);
                    if (isScatterSeparated(candidate, impacts)) {
                        chosen = candidate;
                    }
                }
            }
            if (chosen == null) {
                double angle = Math.PI * 2.0D * i / total;
                chosen = origin.add(Math.cos(angle) * 2.0D, 0.0D,
                        Math.sin(angle) * 2.0D);
            }
            impacts.add(chosen);
        }
        return List.copyOf(impacts);
    }

    private static boolean isScatterSeparated(Vec3 candidate, List<Vec3> existing) {
        double minSq = STAR_WRATH_MIN_SCATTER_SEPARATION * STAR_WRATH_MIN_SCATTER_SEPARATION;
        for (Vec3 other : existing) {
            if (candidate.distanceToSqr(other) < minSq) {
                return false;
            }
        }
        return true;
    }

    /**
     * Pure ceiling probe: walks from the impact point back along the diagonal fall line in
     * 0.25-block steps, compresses the high-altitude start to the first ceiling clearance,
     * and degrades to a direct short burst when clearance is below {@code minClearance}.
     */
    public static StarWrathMeteorPlan planStarWrathMeteor(Vec3 impact,
                                                           @Nullable Vec3 fallDirection,
                                                           double desiredHeight,
                                                           double minClearance,
                                                           @Nullable Predicate<Vec3> colliderProbe,
                                                           int colourStage) {
        Vec3 origin = impact == null ? Vec3.ZERO : impact;
        Vec3 fall = sanitizeDirection(fallDirection, new Vec3(0.0D, -1.0D, 0.0D));
        Vec3 upward = fall.scale(-1.0D);
        double maxHeight = Math.max(0.0D, desiredHeight);
        double clearance = maxHeight;
        boolean clamped = false;
        double step = 0.25D;
        for (double h = step; h <= maxHeight + 1.0E-6D; h += step) {
            Vec3 point = origin.add(upward.scale(h));
            if (colliderProbe != null && colliderProbe.test(point)) {
                clearance = Math.max(0.0D, h - step);
                clamped = true;
                break;
            }
        }
        boolean direct = clearance < Math.max(0.0D, minClearance) - 1.0E-6D;
        double effectiveHeight = direct ? Math.min(clearance, 0.75D) : clearance;
        Vec3 start = origin.add(upward.scale(Math.max(0.0D, effectiveHeight)));
        return new StarWrathMeteorPlan(start, origin, fall, clearance, clamped, direct,
                Math.max(0, colourStage));
    }

    public static StarWrathMeteorPlan planStarWrathMeteor(Vec3 impact,
                                                           @Nullable Vec3 fallDirection,
                                                           double desiredHeight,
                                                           double minClearance,
                                                           @Nullable Predicate<Vec3> colliderProbe) {
        return planStarWrathMeteor(impact, fallDirection, desiredHeight, minClearance,
                colliderProbe, 0);
    }

    public static StarWrathMeteorPlan planStarWrathMeteor(ServerLevel level, Vec3 impact,
                                                           @Nullable Vec3 fallDirection,
                                                           double desiredHeight,
                                                           double minClearance,
                                                           int colourStage) {
        if (level == null) {
            return planStarWrathMeteor(impact, fallDirection, desiredHeight, minClearance,
                    null, colourStage);
        }
        Vec3 origin = impact == null ? Vec3.ZERO : impact;
        Vec3 fall = sanitizeDirection(fallDirection, new Vec3(0.0D, -1.0D, 0.0D));
        Vec3 upward = fall.scale(-1.0D);
        double maxHeight = Math.max(0.0D, desiredHeight);
        Vec3 desiredStart = origin.add(upward.scale(maxHeight));
        HitResult hit = level.clip(new ClipContext(origin, desiredStart,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, null));
        double clearance = maxHeight;
        boolean clamped = false;
        if (hit != null && hit.getType() == HitResult.Type.BLOCK) {
            double along = hit.getLocation().subtract(origin).dot(upward);
            clearance = Math.max(0.0D, Math.min(maxHeight, along - 0.1D));
            clamped = true;
        }
        boolean direct = clearance < Math.max(0.0D, minClearance) - 1.0E-6D;
        double effectiveHeight = direct ? Math.min(clearance, 0.75D) : clearance;
        Vec3 start = origin.add(upward.scale(Math.max(0.0D, effectiveHeight)));
        return new StarWrathMeteorPlan(start, origin, fall, clearance, clamped, direct,
                Math.max(0, colourStage));
    }

    // ------------------------------------------------------------------
    // 5) Meow Prism pure swept bounce solver
    // ------------------------------------------------------------------

    @FunctionalInterface
    public interface SweepProbe {
        @Nullable
        SweepHit cast(Vec3 from, Vec3 to);
    }

    public static final class SweepHit {
        public final Vec3 point;
        public final Vec3 normal;

        public SweepHit(Vec3 point, Vec3 normal) {
            this.point = point == null ? Vec3.ZERO : point;
            Vec3 safeNormal = normal == null ? new Vec3(0.0D, 1.0D, 0.0D) : normal;
            this.normal = safeNormal.lengthSqr() < 1.0E-10D
                    ? new Vec3(0.0D, 1.0D, 0.0D) : safeNormal.normalize();
        }
    }

    public static final class BounceEvent {
        public final Vec3 point;
        public final Vec3 normal;
        public final int bounceIndex;
        public final boolean zeroDistance;

        public BounceEvent(Vec3 point, Vec3 normal, int bounceIndex, boolean zeroDistance) {
            this.point = point;
            this.normal = normal;
            this.bounceIndex = bounceIndex;
            this.zeroDistance = zeroDistance;
        }
    }

    public static final class BounceStepResult {
        public final Vec3 position;
        public final Vec3 velocity;
        public final List<BounceEvent> bounces;
        public final boolean destroyed;
        public final boolean bounceLimitReached;
        public final double remainingDistance;

        public BounceStepResult(Vec3 position, Vec3 velocity, List<BounceEvent> bounces,
                                boolean destroyed, boolean bounceLimitReached,
                                double remainingDistance) {
            this.position = position;
            this.velocity = velocity;
            this.bounces = List.copyOf(bounces);
            this.destroyed = destroyed;
            this.bounceLimitReached = bounceLimitReached;
            this.remainingDistance = remainingDistance;
        }
    }

    public static BounceStepResult stepBounceSegment(@Nullable Vec3 start,
                                                     @Nullable Vec3 velocity,
                                                     double stepDistance,
                                                     @Nullable SweepProbe probe,
                                                     int maxBouncesPerTick,
                                                     double epsilon) {
        Vec3 pos = start == null ? Vec3.ZERO : start;
        Vec3 vel = velocity == null ? Vec3.ZERO : velocity;
        double eps = Math.max(1.0E-5D, epsilon);
        int bounceCap = Math.max(1, maxBouncesPerTick);
        List<BounceEvent> events = new ArrayList<>();
        if (vel.lengthSqr() < 1.0E-12D || stepDistance <= 1.0E-9D) {
            return new BounceStepResult(pos, vel, events, false, false, 0.0D);
        }
        double remaining = stepDistance;
        int bouncesThisTick = 0;
        int consecutiveZero = 0;
        boolean destroyed = false;
        boolean limitReached = false;
        for (int guard = 0; guard < 64 && remaining > 1.0E-9D; guard++) {
            if (bouncesThisTick >= bounceCap) {
                limitReached = true;
                break;
            }
            Vec3 dir = vel.lengthSqr() < 1.0E-12D ? Vec3.ZERO : vel.normalize();
            if (dir.lengthSqr() < 1.0E-12D) {
                destroyed = true;
                break;
            }
            Vec3 to = pos.add(dir.scale(remaining));
            SweepHit hit = probe == null ? null : probe.cast(pos, to);
            if (hit == null) {
                pos = to;
                remaining = 0.0D;
                break;
            }
            Vec3 normal = hit.normal;
            if (normal.dot(dir) > 0.0D) {
                // Guarantee the normal faces the incoming trajectory.
                normal = normal.scale(-1.0D);
            }
            Vec3 hitPoint = hit.point;
            double along = hitPoint.subtract(pos).dot(dir);
            if (!Double.isFinite(along) || along < 0.0D) {
                hitPoint = pos;
                along = 0.0D;
            } else if (along > remaining) {
                along = remaining;
                hitPoint = pos.add(dir.scale(remaining));
            }
            boolean zeroDistance = along <= ZERO_DISTANCE_EPS;
            if (zeroDistance) {
                consecutiveZero++;
                if (consecutiveZero >= 2) {
                    // Continuous zero-distance corner/wall jam: destroy immediately.
                    events.add(new BounceEvent(hitPoint, normal, bouncesThisTick + 1, true));
                    pos = hitPoint;
                    vel = Vec3.ZERO;
                    remaining = 0.0D;
                    destroyed = true;
                    break;
                }
            } else {
                consecutiveZero = 0;
            }
            BounceEvent event = new BounceEvent(hitPoint, normal,
                    bouncesThisTick + 1, zeroDistance);
            events.add(event);
            // Reflect: v' = v - 2 (v . n) n, then push outward by epsilon.
            double dot = vel.dot(normal);
            Vec3 reflected = vel.subtract(normal.scale(2.0D * dot));
            if (reflected.lengthSqr() < 1.0E-12D) {
                pos = hitPoint.add(normal.scale(eps));
                vel = Vec3.ZERO;
                remaining = 0.0D;
                destroyed = true;
                break;
            }
            vel = reflected;
            pos = hitPoint.add(normal.scale(eps));
            remaining = Math.max(0.0D, remaining - along);
            bouncesThisTick++;
        }
        if (remaining > 1.0E-9D && bouncesThisTick >= bounceCap && !destroyed) {
            limitReached = true;
        }
        return new BounceStepResult(pos, vel, events, destroyed, limitReached, remaining);
    }

    public static BounceStepResult stepBounceSegment(@Nullable Vec3 start,
                                                     @Nullable Vec3 velocity,
                                                     double stepDistance,
                                                     @Nullable SweepProbe probe) {
        return stepBounceSegment(start, velocity, stepDistance, probe,
                MAX_BOUNCES_PER_TICK, BOUNCE_EPSILON);
    }

    // ------------------------------------------------------------------
    // 6) Zenith Chorus ellipse + dedup + seed packing
    // ------------------------------------------------------------------

    public static int packZenithSeed(int swordIndex, int tiltIndex, int bladeColorIndex) {
        return (Math.max(0, swordIndex) & 0x0F)
                | ((Math.max(0, tiltIndex) & 0x0F) << 4)
                | ((Math.max(0, bladeColorIndex) & 0xFF) << 8);
    }

    public static int unpackZenithSwordIndex(int seed) {
        return seed & 0x0F;
    }

    public static int unpackZenithTiltIndex(int seed) {
        return (seed >> 4) & 0x0F;
    }

    public static int unpackZenithBladeColorIndex(int seed) {
        return (seed >> 8) & 0xFF;
    }

    public static Vec3 zenithEllipsePoint(Vec3 origin, Vec3 focus, AimBasis basis,
                                           double orbitRadius, int swordIndex, double phase01) {
        if (origin == null || focus == null || basis == null) {
            return origin == null ? Vec3.ZERO : origin;
        }
        double phase = phase01 - Math.floor(phase01);
        double theta = phase * Math.PI * 2.0D;
        Vec3 axis = origin.add(focus).scale(0.5D);
        double half = origin.distanceTo(focus) * 0.5D;
        double tilt = Math.toRadians((Math.floorMod(swordIndex, 3)) * 120.0D + 15.0D);
        Vec3 lateral = basis.right.scale(Math.cos(tilt)).add(basis.up.scale(Math.sin(tilt)));
        double eccentricSign = (Math.floorMod(swordIndex, 2) == 0) ? 1.0D : -1.0D;
        Vec3 eccentricOffset = lateral.scale(orbitRadius * 0.35D * eccentricSign);
        double along = -Math.cos(theta) * half;
        double curve = Math.sin(theta) * Math.max(0.0D, orbitRadius);
        return axis.add(basis.forward.scale(along))
                .add(lateral.scale(curve))
                .add(eccentricOffset);
    }

    public static final class ZenithHitKey {
        public final UUID targetId;
        public final int segmentIndex;

        public ZenithHitKey(UUID targetId, int segmentIndex) {
            this.targetId = targetId;
            this.segmentIndex = segmentIndex;
        }

        @Override
        public boolean equals(Object other) {
            if (this == other) {
                return true;
            }
            if (!(other instanceof ZenithHitKey key)) {
                return false;
            }
            return segmentIndex == key.segmentIndex
                    && Objects.equals(targetId, key.targetId);
        }

        @Override
        public int hashCode() {
            return Objects.hash(targetId, segmentIndex);
        }
    }

    public static boolean tryMarkZenithSliceHit(@Nullable Set<ZenithHitKey> hits,
                                                @Nullable UUID targetId, int segmentIndex) {
        return hits != null && targetId != null
                && hits.add(new ZenithHitKey(targetId, segmentIndex));
    }

    public static int bladeColorIndex(@Nullable List<ChordRelicType> chain,
                                      @Nullable ChordRelicType current) {
        if (chain == null || chain.isEmpty()) {
            return current == null ? 0 : Math.max(0, current.ordinal()) & 0xFF;
        }
        int bladeIndex = 0;
        for (int i = 0; i < chain.size(); i++) {
            ChordRelicType relic = chain.get(i);
            if (relic == current) {
                return bladeIndex & 0xFF;
            }
            if (relic != null && relic.isBlade()) {
                bladeIndex++;
            }
        }
        return 0;
    }

    // ------------------------------------------------------------------
    // Runtime: Horseman pumpkin spawn
    // ------------------------------------------------------------------

    public static boolean spawnHorsemanPumpkin(ServerLevel level, ServerPlayer owner,
                                               @Nullable ChordChainTicket ticket,
                                               LivingEntity initialTarget,
                                               Vec3 targetCenter, float effScale,
                                               float dmgMult, float baseDamage) {
        if (level == null || level.isClientSide || owner == null
                || targetCenter == null || initialTarget == null
                || !initialTarget.isAlive() || initialTarget.level() != level) {
            return false;
        }
        RandomSource rng = level.random;
        double minHeight = Math.min(ChordConfig.horsemanPumpkinSpawnHeightMin(),
                ChordConfig.horsemanPumpkinSpawnHeightMax());
        double maxHeight = Math.max(ChordConfig.horsemanPumpkinSpawnHeightMin(),
                ChordConfig.horsemanPumpkinSpawnHeightMax());
        double height = minHeight + rng.nextDouble() * Math.max(0.0D, maxHeight - minHeight);
        double horizontal = 3.2D + rng.nextDouble() * 2.2D;
        double angle = rng.nextDouble() * Math.PI * 2.0D;
        Vec3 spawnPos = computeHorsemanPumpkinSpawn(targetCenter, height, horizontal, angle);
        HorsemanPumpkin pumpkin = new HorsemanPumpkin(nextTrackerId++, owner.getUUID(),
                level.dimension(), ticket, initialTarget, spawnPos, effScale,
                dmgMult, baseDamage, ticket == null ? 1.0F : ticket.procMult());
        PUMPKINS.add(pumpkin);
        S2CChordFxPacket packet = new S2CChordFxPacket(
                S2CChordFxPacket.FX_HORSEMAN_PUMPKIN,
                spawnPos.x, spawnPos.y, spawnPos.z,
                targetCenter.x, targetCenter.y, targetCenter.z,
                ChordRelicType.HORSEMAN_BLADE.primaryColor(),
                ChordRelicType.HORSEMAN_BLADE.secondaryColor(),
                (byte) ChordRelicType.HORSEMAN_BLADE.domain().ordinal(),
                (byte) -1,
                Math.max(0.6F, effScale), 6, pumpkin.trackerId);
        ChordNetwork.sendFxNearby(level, spawnPos, packet);
        playLevelSound(level, spawnPos, SoundEvents.BLAZE_SHOOT, 0.55F, 0.75F);
        return true;
    }

    // ------------------------------------------------------------------
    // Runtime: Festive star + baubles
    // ------------------------------------------------------------------

    public static int spawnFestiveFromStar(ServerLevel level, ServerPlayer owner,
                                           @Nullable ChordChainTicket ticket,
                                           Vec3 origin, AimBasis basis, float effScale,
                                           float dmgMult, float baseDamage) {
        if (level == null || level.isClientSide || owner == null || origin == null
                || basis == null) {
            return 0;
        }
        Vec3 dir = basis.forward;
        double maxRange = Math.max(1.0D, ChordConfig.festiveStarRange());
        BlockHitResult wall = level.clip(new ClipContext(origin,
                origin.add(dir.scale(maxRange)), ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, owner));
        double travel = maxRange;
        if (wall != null && wall.getType() == HitResult.Type.BLOCK) {
            double along = wall.getLocation().subtract(origin).dot(dir);
            travel = Math.max(0.0D, Math.min(maxRange, along - 0.05D));
        }
        Vec3 end = origin.add(dir.scale(travel));
        S2CChordFxPacket starPacket = new S2CChordFxPacket(
                S2CChordFxPacket.FX_FESTIVE_STAR,
                origin.x, origin.y, origin.z,
                end.x, end.y, end.z,
                ChordRelicType.FESTIVE_BLADE.primaryColor(),
                ChordRelicType.FESTIVE_BLADE.secondaryColor(),
                (byte) ChordRelicType.FESTIVE_BLADE.domain().ordinal(),
                (byte) -1,
                Math.max(0.5F, effScale),
                Math.max(1, (int) Math.ceil(travel / 1.4D)), level.random.nextInt());
        ChordNetwork.sendFxNearby(level, origin, starPacket);
        playLevelSound(level, origin, SoundEvents.AMETHYST_BLOCK_CHIME, 0.6F, 1.75F);

        List<LivingEntity> starVictims = ChordPipelineEngine.findTargetsAlongSegmentForPlayer(
                owner, level, origin, end, Math.max(0.4D, 0.9D * effScale));
        float starDamage = baseDamage * (float) ChordConfig.festiveStarDamageMultiplier()
                * effScale * dmgMult;
        for (LivingEntity victim : starVictims) {
            if (victim == null || !victim.isAlive()) {
                continue;
            }
            if (ChordPipelineEngine.dealEffectDamage(owner, victim, starDamage, true)
                    && ticket != null) {
                ChordChainDispatcher.advance(ticket, owner, victim,
                        victim.getBoundingBox().getCenter(), 1, baseDamage);
            }
        }
        if (travel <= 0.2D) {
            return 0;
        }
        List<Vec3> drops = planFestiveTrailDrops(origin, dir, travel,
                ChordConfig.festiveBaubleInterval(), ChordConfig.festiveBaubleTrailCount());
        int spawned = 0;
        for (int i = 0; i < drops.size(); i++) {
            Vec3 dropPoint = drops.get(i);
            Vec3 velocity = new Vec3(
                    basis.right.x * (level.random.nextDouble() - 0.5D) * 0.08D,
                    0.02D,
                    basis.right.z * (level.random.nextDouble() - 0.5D) * 0.08D);
            spawnBauble(level, owner, ticket, dropPoint, velocity, i & 3,
                    effScale, dmgMult, baseDamage);
            spawned++;
        }
        return spawned;
    }

    public static int spawnFestiveTrailing(ServerLevel level, ServerPlayer owner,
                                           @Nullable ChordChainTicket ticket,
                                           Vec3 targetCenter, float effScale,
                                           float dmgMult, float baseDamage) {
        if (level == null || level.isClientSide || owner == null || targetCenter == null) {
            return 0;
        }
        int count = Math.max(1, ChordConfig.festiveTrailingBaubleCount());
        double maxHeight = Math.max(0.4D, ChordConfig.festiveTrailingHeightMax());
        int spawned = 0;
        for (int i = 0; i < count; i++) {
            double angle = (Math.PI * 2.0D * i / count)
                    + level.random.nextDouble() * 0.8D;
            double radius = 0.6D + level.random.nextDouble() * 1.4D;
            double height = 0.4D + level.random.nextDouble() * Math.max(0.0D, maxHeight - 0.4D);
            Vec3 point = targetCenter.add(Math.cos(angle) * radius, height,
                    Math.sin(angle) * radius);
            Vec3 velocity = new Vec3(Math.cos(angle) * 0.06D, 0.0D,
                    Math.sin(angle) * 0.06D);
            spawnBauble(level, owner, ticket, point, velocity, i & 3,
                    effScale, dmgMult, baseDamage);
            spawned++;
        }
        return spawned;
    }

    private static void spawnBauble(ServerLevel level, ServerPlayer owner,
                                    @Nullable ChordChainTicket ticket, Vec3 position,
                                    Vec3 velocity, int colourIndex, float effScale,
                                    float dmgMult, float baseDamage) {
        Vec3 landing = predictBaubleLanding(level, owner, position);
        // The server applies gravity before each step: drop(n) = g*n*(n+1)/2 - vy*n.
        double gravity = ChordConfig.festiveBaubleGravity();
        int fallTicks = 1;
        while (fallTicks < 120 && gravity * fallTicks * (fallTicks + 1) * .5D
                - velocity.y * fallTicks < position.y - landing.y) fallTicks++;
        landing = landing.add(velocity.x * fallTicks, 0, velocity.z * fallTicks);
        FestiveBauble bauble = new FestiveBauble(owner.getUUID(), level.dimension(), ticket,
                position, velocity, colourIndex, effScale, dmgMult, baseDamage);
        BAUBLES.add(bauble);
        S2CChordFxPacket packet = new S2CChordFxPacket(
                S2CChordFxPacket.FX_FESTIVE_BAUBLE,
                position.x, position.y, position.z,
                landing.x, landing.y, landing.z,
                ChordRelicType.FESTIVE_BLADE.primaryColor(),
                ChordRelicType.FESTIVE_BLADE.secondaryColor(),
                (byte) ChordRelicType.FESTIVE_BLADE.domain().ordinal(),
                (byte) -1,
                Math.max(0.5F, effScale),
                fallTicks,
                colourIndex);
        ChordNetwork.sendFxNearby(level, position, packet);
    }

    private static Vec3 predictBaubleLanding(ServerLevel level, ServerPlayer owner, Vec3 from) {
        BlockHitResult hit = level.clip(new ClipContext(from,
                from.add(0.0D, -12.0D, 0.0D), ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, owner));
        if (hit != null && hit.getType() == HitResult.Type.BLOCK) {
            return hit.getLocation();
        }
        return from.add(0.0D, -8.0D, 0.0D);
    }

    // ------------------------------------------------------------------
    // Runtime: Meow Prism projectile
    // ------------------------------------------------------------------

    public static boolean launchMeowPrism(ServerLevel level, ServerPlayer owner,
                                          @Nullable ChordChainTicket ticket,
                                          Vec3 origin, Vec3 direction, float effScale,
                                          float dmgMult, float baseDamage) {
        if (level == null || level.isClientSide || owner == null || origin == null
                || direction == null || direction.lengthSqr() < 1.0E-8D) {
            return false;
        }
        Vec3 dir = direction.normalize();
        double speed = Math.max(0.1D, ChordConfig.meowPrismSpeed());
        Vec3 velocity = dir.scale(speed).add(0.0D, 0.02D, 0.0D);
        MeowProjectile projectile = new MeowProjectile(owner.getUUID(), level.dimension(),
                ticket, origin, velocity, effScale, dmgMult, baseDamage,
                ticket == null ? 1.0F : ticket.procMult());
        MEOWS.add(projectile);
        playLevelSound(level, origin, SoundEvents.CAT_AMBIENT, 0.65F, 1.15F);
        return true;
    }

    // ------------------------------------------------------------------
    // Runtime: Zenith Chorus returning sword
    // ------------------------------------------------------------------

    public static boolean launchZenithSword(ServerLevel level, ServerPlayer owner,
                                            @Nullable ChordChainTicket ticket,
                                            Vec3 origin, Vec3 focus, AimBasis basis,
                                            int swordIndex, int bladeColorIndex,
                                            float effScale, float dmgMult,
                                            float baseDamage) {
        if (level == null || level.isClientSide || owner == null || origin == null
                || focus == null || basis == null) {
            return false;
        }
        Vec3 safeOrigin = origin;
        Vec3 safeFocus = focus;
        double span = safeOrigin.distanceTo(safeFocus);
        if (span < 4.5D) {
            // Ensure trailing/close-range casts still trace a graceful 5.5-block ellipse
            // around the target instead of collapsing onto a single point.
            Vec3 mid = span < 1.0E-4D ? safeOrigin : safeOrigin.add(safeFocus).scale(0.5D);
            Vec3 dir = basis.forward.lengthSqr() > 1.0E-6D ? basis.forward.normalize() : new Vec3(0.0D, 0.0D, 1.0D);
            safeOrigin = mid.subtract(dir.scale(2.75D));
            safeFocus = mid.add(dir.scale(2.75D));
        }
        int orbitTicks = Math.max(6, ChordConfig.zenithChorusOrbitTicks());
        ZenithSwordState sword = new ZenithSwordState(owner.getUUID(), level.dimension(),
                ticket, safeOrigin, safeFocus, basis,
                Math.max(0.3D, ChordConfig.zenithChorusOrbitRadius()),
                swordIndex, bladeColorIndex, Math.max(2, orbitTicks * 2),
                effScale, dmgMult, baseDamage,
                ticket == null ? 1.0F : ticket.procMult());
        ZENITH_SWORDS.add(sword);
        int seed = packZenithSeed(swordIndex, swordIndex, bladeColorIndex);
        S2CChordFxPacket packet = new S2CChordFxPacket(
                S2CChordFxPacket.FX_ZENITH_ORBIT,
                safeOrigin.x, safeOrigin.y, safeOrigin.z,
                safeFocus.x, safeFocus.y, safeFocus.z,
                ChordRelicType.ZENITH_CHORUS.primaryColor(),
                ChordRelicType.ZENITH_CHORUS.secondaryColor(),
                (byte) ChordRelicType.ZENITH_CHORUS.domain().ordinal(),
                (byte) -1,
                Math.max(0.5F, effScale), sword.totalTicks, seed);
        ChordNetwork.sendFxNearby(level, safeOrigin, packet);
        playLevelSound(level, safeOrigin, SoundEvents.TRIDENT_RIPTIDE_2, 0.55F, 1.35F);
        return true;
    }

    // ------------------------------------------------------------------
    // Server tick runtime updates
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
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        MinecraftServer server = event.getServer();
        if (server == null) {
            return;
        }
        long now = ChordPipelineEngine.currentTick();
        tickPumpkins(server, now);
        tickBaubles(server, now);
        tickMeows(server, now);
        tickZenithSwords(server, now);
    }

    private static void tickPumpkins(MinecraftServer server, long now) {
        if (PUMPKINS.isEmpty()) {
            return;
        }
        for (HorsemanPumpkin pumpkin : new ArrayList<>(PUMPKINS)) {
            if (pumpkin == null || !pumpkin.active) {
                continue;
            }
            ServerPlayer owner = server.getPlayerList().getPlayer(pumpkin.ownerId);
            ServerLevel level = owner == null ? null : owner.serverLevel();
            if (owner == null || !owner.isAlive() || owner.isSpectator()
                    || level == null || !level.dimension().equals(pumpkin.dimension)) {
                pumpkin.active = false;
                continue;
            }
            if (!ticketValid(pumpkin.ticket, owner)) {
                pumpkin.active = false;
                continue;
            }
            pumpkin.age++;
            LivingEntity target = pumpkin.target;
            boolean sameDim = target != null && target.level() == level;
            if (!sameDim || !ChordPipelineEngine.isValidTargetForPlayer(owner, target)) {
                if (!sameDim && target != null
                        && target.level().dimension() != level.dimension()) {
                    // Cross-dimension tracking is strictly forbidden.
                    pumpkin.active = false;
                    continue;
                }
                LivingEntity replacement = findPumpkinTarget(owner, level, pumpkin.position,
                        ChordConfig.horsemanPumpkinRetargetRadius(), pumpkin.trackerId);
                boolean canRetarget = replacement != null && canRetargetHorseman(
                        pumpkin.retargetsUsed, ChordConfig.horsemanPumpkinMaxRetargets(),
                        replacement.getBoundingBox().getCenter().distanceTo(pumpkin.position),
                        ChordConfig.horsemanPumpkinRetargetRadius(), true);
                if (canRetarget) {
                    pumpkin.target = replacement;
                    pumpkin.retargetsUsed++;
                } else {
                    pumpkin.target = null;
                }
            }
            target = pumpkin.target;
            boolean hasValidTarget = target != null && target.isAlive() && target.level() == level;
            if (shouldDissipateHorseman(hasValidTarget, pumpkin.age,
                    ChordConfig.horsemanPumpkinLifetimeTicks(), sameDim)) {
                pumpkin.active = false;
                continue;
            }
            Vec3 targetCenter = target.getBoundingBox().getCenter();
            Vec3 previous = pumpkin.position;
            Vec3 delta = targetCenter.subtract(previous);
            double distance = delta.length();
            if (distance <= 1.35D) {
                impactHorsemanPumpkin(level, owner, pumpkin, target, targetCenter);
                pumpkin.active = false;
                continue;
            }
            double speed = Math.max(0.1D, ChordConfig.horsemanPumpkinSpeed());
            Vec3 next = previous.add(delta.scale(Math.min(1.0D, speed / distance)));
            pumpkin.position = next;
            S2CChordFxPacket packet = new S2CChordFxPacket(
                    S2CChordFxPacket.FX_HORSEMAN_PUMPKIN,
                    previous.x, previous.y, previous.z,
                    next.x, next.y, next.z,
                    ChordRelicType.HORSEMAN_BLADE.primaryColor(),
                    ChordRelicType.HORSEMAN_BLADE.secondaryColor(),
                    (byte) ChordRelicType.HORSEMAN_BLADE.domain().ordinal(),
                    (byte) -1,
                    Math.max(0.6F, pumpkin.effScale), 2, pumpkin.trackerId);
            ChordNetwork.sendFxNearby(level, next, packet);
        }
        PUMPKINS.removeIf(pumpkin -> pumpkin == null || !pumpkin.active);
    }

    private static void impactHorsemanPumpkin(ServerLevel level, ServerPlayer owner,
                                              HorsemanPumpkin pumpkin, LivingEntity primary,
                                              Vec3 impact) {
        S2CChordFxPacket ignite = new S2CChordFxPacket(
                S2CChordFxPacket.FX_HORSEMAN_IGNITE,
                impact.x, impact.y, impact.z,
                impact.x, impact.y, impact.z,
                ChordRelicType.HORSEMAN_BLADE.primaryColor(),
                ChordRelicType.HORSEMAN_BLADE.secondaryColor(),
                (byte) ChordRelicType.HORSEMAN_BLADE.domain().ordinal(),
                (byte) -1,
                Math.max(0.6F, pumpkin.effScale), 14, level.random.nextInt());
        ChordNetwork.sendFxNearby(level, impact, ignite);
        playLevelSound(level, impact, SoundEvents.GENERIC_EXPLODE, 0.55F, 1.25F);
        playLevelSound(level, impact, SoundEvents.BLAZE_SHOOT, 0.6F, 0.85F);
        double radius = Math.max(0.8D, ChordConfig.horsemanPumpkinRadius());
        float damage = pumpkin.baseDamage
                * (float) ChordConfig.horsemanPumpkinDamageMultiplier()
                * pumpkin.effScale * pumpkin.dmgMult * pumpkin.procMult;
        int igniteTicks = clampHorsemanIgniteTicks(ChordConfig.horsemanPumpkinIgniteTicks());
        List<LivingEntity> victims = new ArrayList<>(ChordPipelineEngine.findDomainTargets(
                owner, impact, radius, 8));
        if (primary != null && primary.isAlive()
                && !containsEntity(victims, primary)) {
            victims.add(0, primary);
        }
        for (LivingEntity victim : victims) {
            if (victim == null || !victim.isAlive()) {
                continue;
            }
            float scale = victim == primary ? 1.0F : 0.65F;
            if (ChordPipelineEngine.dealEffectDamage(owner, victim, damage * scale, true)) {
                if (victim.isAlive() && igniteTicks > 0) {
                    victim.setRemainingFireTicks(Math.max(victim.getRemainingFireTicks(),
                            igniteTicks));
                }
            }
        }
        if (pumpkin.ticket != null) {
            ChordChainDispatcher.advance(pumpkin.ticket, owner,
                    primary != null && primary.isAlive() ? primary : null, impact, 1,
                    pumpkin.baseDamage);
        }
    }

    private static boolean containsEntity(List<LivingEntity> list, LivingEntity entity) {
        for (LivingEntity candidate : list) {
            if (candidate == entity) {
                return true;
            }
        }
        return false;
    }

    @Nullable
    private static LivingEntity findPumpkinTarget(ServerPlayer owner, ServerLevel level,
                                                  Vec3 center, double radius, int seed) {
        List<LivingEntity> candidates = ChordPipelineEngine.findDomainTargets(owner, center,
                radius, 8);
        for (LivingEntity candidate : candidates) {
            if (candidate != null && candidate.isAlive() && candidate.level() == level) {
                return candidate;
            }
        }
        return null;
    }

    private static void tickBaubles(MinecraftServer server, long now) {
        if (BAUBLES.isEmpty()) {
            return;
        }
        double gravity = ChordConfig.festiveBaubleGravity();
        for (FestiveBauble bauble : new ArrayList<>(BAUBLES)) {
            if (bauble == null || !bauble.active) {
                continue;
            }
            ServerPlayer owner = server.getPlayerList().getPlayer(bauble.ownerId);
            ServerLevel level = owner == null ? null : owner.serverLevel();
            if (owner == null || !owner.isAlive() || owner.isSpectator()
                    || level == null || !level.dimension().equals(bauble.dimension)) {
                bauble.active = false;
                continue;
            }
            if (!ticketValid(bauble.ticket, owner)) {
                bauble.active = false;
                continue;
            }
            bauble.age++;
            if (bauble.age > 120) {
                bauble.active = false;
                continue;
            }
            Vec3 velocity = bauble.velocity.add(0.0D, -gravity, 0.0D);
            Vec3 next = bauble.position.add(velocity);
            BlockHitResult blockHit = level.clip(new ClipContext(bauble.position, next,
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, owner));
            boolean landed = blockHit != null && blockHit.getType() == HitResult.Type.BLOCK;
            Vec3 pathEnd = landed ? blockHit.getLocation() : next;
            LivingEntity entityContact = findBaubleEntityContact(owner, level,
                    bauble.position, pathEnd);
            BaubleResolution resolution = bauble.trigger.resolve(
                    entityContact != null, landed);
            if (resolution == BaubleResolution.NONE) {
                bauble.position = next;
                bauble.velocity = velocity;
                continue;
            }
            Vec3 impact = resolution == BaubleResolution.ENTITY_HIT
                    ? entityContact.getBoundingBox().getCenter()
                    : pathEnd;
            explodeBauble(level, owner, bauble, impact);
            bauble.active = false;
        }
        BAUBLES.removeIf(bauble -> bauble == null || !bauble.active);
    }

    @Nullable
    private static LivingEntity findBaubleEntityContact(ServerPlayer owner, ServerLevel level,
                                                        Vec3 from, Vec3 to) {
        Vec3 center = from.add(to).scale(0.5D);
        double margin = 0.85D;
        AABB searchBox = new AABB(
                Math.min(from.x, to.x) - margin,
                Math.min(from.y, to.y) - margin,
                Math.min(from.z, to.z) - margin,
                Math.max(from.x, to.x) + margin,
                Math.max(from.y, to.y) + margin,
                Math.max(from.z, to.z) + margin);
        for (LivingEntity candidate : level.getEntitiesOfClass(LivingEntity.class, searchBox,
                entity -> ChordPipelineEngine.isValidTargetForPlayer(owner, entity))) {
            if (candidate == null || !candidate.isAlive()) {
                continue;
            }
            AABB box = candidate.getBoundingBox().inflate(0.35D);
            if (box.contains(from) || box.contains(to)
                    || box.contains(center)) {
                return candidate;
            }
            double segmentDistance = distanceToSegmentSq(candidate.getBoundingBox().getCenter(),
                    from, to);
            if (segmentDistance <= 1.2D * 1.2D) {
                return candidate;
            }
        }
        return null;
    }

    private static void explodeBauble(ServerLevel level, ServerPlayer owner,
                                      FestiveBauble bauble, Vec3 impact) {
        int colour = bauble.colourIndex & 3;
        S2CChordFxPacket shatter = new S2CChordFxPacket(
                S2CChordFxPacket.FX_FESTIVE_SHATTER,
                impact.x, impact.y, impact.z,
                impact.x, impact.y, impact.z,
                ChordRelicType.FESTIVE_BLADE.primaryColor(),
                ChordRelicType.FESTIVE_BLADE.secondaryColor(),
                (byte) ChordRelicType.FESTIVE_BLADE.domain().ordinal(),
                (byte) -1,
                Math.max(0.5F, bauble.effScale), 12, colour);
        ChordNetwork.sendFxNearby(level, impact, shatter);
        float pitch = 1.35F + level.random.nextFloat() * 0.30F;
        playLevelSound(level, impact, SoundEvents.GLASS_BREAK, 0.8F, pitch);
        double radius = Math.max(0.6D, ChordConfig.festiveBaubleRadius() * bauble.effScale);
        float damage = bauble.baseDamage
                * (float) ChordConfig.festiveBaubleDamageMultiplier()
                * bauble.effScale * bauble.dmgMult * bauble.procMult;
        List<LivingEntity> victims = ChordPipelineEngine.findDomainTargets(owner, impact,
                radius, 8);
        for (LivingEntity victim : victims) {
            if (victim == null || !victim.isAlive()) {
                continue;
            }
            if (ChordPipelineEngine.dealEffectDamage(owner, victim, damage, true)
                    && bauble.ticket != null) {
                ChordChainDispatcher.advance(bauble.ticket, owner, victim,
                        victim.getBoundingBox().getCenter(), 1, bauble.baseDamage);
            }
        }
    }

    private static void tickMeows(MinecraftServer server, long now) {
        if (MEOWS.isEmpty()) {
            return;
        }
        double gravity = ChordConfig.meowPrismGravity();
        for (MeowProjectile projectile : new ArrayList<>(MEOWS)) {
            if (projectile == null || !projectile.active) {
                continue;
            }
            ServerPlayer owner = server.getPlayerList().getPlayer(projectile.ownerId);
            ServerLevel level = owner == null ? null : owner.serverLevel();
            if (owner == null || !owner.isAlive() || owner.isSpectator()
                    || level == null || !level.dimension().equals(projectile.dimension)) {
                projectile.active = false;
                continue;
            }
            if (!ticketValid(projectile.ticket, owner)) {
                projectile.active = false;
                continue;
            }
            projectile.age++;
            if (projectile.age > Math.max(1, ChordConfig.meowPrismMaxTicks())) {
                projectile.active = false;
                continue;
            }
            projectile.velocity = projectile.velocity.add(0.0D, -gravity, 0.0D);
            double step = projectile.velocity.length();
            if (step < 1.0E-5D) {
                projectile.active = false;
                continue;
            }
            Vec3 from = projectile.position;
            BounceStepResult result = stepBounceSegment(from, projectile.velocity, step,
                    (segmentFrom, segmentTo) -> clipSweep(level, owner, segmentFrom, segmentTo),
                    Math.min(Math.max(1, ChordConfig.meowPrismMaxBouncesPerTick()),
                            Math.max(1, ChordConfig.meowPrismMaxBounces() - projectile.totalBounces)),
                    BOUNCE_EPSILON);
            // Sweep the actual legs, never the chord through the inside of a corner.
            for (int leg = 0; leg <= result.bounces.size(); leg++) {
                Vec3 to = leg < result.bounces.size() ? result.bounces.get(leg).point : result.position;
                Vec3 start = from;
                from = to;
                if (start.distanceToSqr(to) <= 1.0E-6D) continue;
                S2CChordFxPacket trail = new S2CChordFxPacket(
                        S2CChordFxPacket.FX_MEOW_TRAIL,
                        start.x, start.y, start.z,
                        to.x, to.y, to.z,
                        ChordRelicType.MEOW_PRISM.primaryColor(),
                        ChordRelicType.MEOW_PRISM.secondaryColor(),
                        (byte) ChordRelicType.MEOW_PRISM.domain().ordinal(),
                        (byte) -1,
                        Math.max(0.5F, projectile.effScale), 2,
                        Math.min(4, projectile.totalBounces + leg));
                ChordNetwork.sendFxNearby(level, start, trail);
                List<LivingEntity> victims = ChordPipelineEngine.findTargetsAlongSegmentForPlayer(
                        owner, level, start, to,
                        Math.max(0.3D, ChordConfig.meowPrismRadius() * projectile.effScale));
                float damage = projectile.baseDamage
                        * (float) ChordConfig.meowPrismDamageMultiplier()
                        * projectile.effScale * projectile.dmgMult * projectile.procMult;
                for (LivingEntity victim : victims) {
                    if (victim == null || !victim.isAlive()) {
                        continue;
                    }
                    if (!projectile.flightHits.add(victim.getUUID())) {
                        continue;
                    }
                    if (ChordPipelineEngine.dealEffectDamage(owner, victim, damage, true)
                            && projectile.ticket != null) {
                        ChordChainDispatcher.advance(projectile.ticket, owner, victim,
                                victim.getBoundingBox().getCenter(), 1,
                                projectile.baseDamage);
                    }
                }
            }
            projectile.position = result.position;
            projectile.velocity = result.velocity;
            if (result.destroyed) {
                projectile.active = false;
                continue;
            }
            boolean terminate = false;
            for (BounceEvent bounce : result.bounces) {
                if (projectile.totalBounces >= Math.max(1, ChordConfig.meowPrismMaxBounces())) {
                    terminate = true;
                    break;
                }
                projectile.totalBounces++;
                int bounceIndex = Math.min(4, projectile.totalBounces - 1);
                float pitch = 0.95F + bounceIndex * 0.16F;
                playLevelSound(level, bounce.point,
                        (bounceIndex & 1) == 0 ? SoundEvents.CAT_PURREOW
                                : SoundEvents.CAT_AMBIENT, 0.7F, pitch);
                S2CChordFxPacket bounceFx = new S2CChordFxPacket(
                        S2CChordFxPacket.FX_MEOW_BOUNCE,
                        bounce.point.x, bounce.point.y, bounce.point.z,
                        bounce.point.x, bounce.point.y, bounce.point.z,
                        ChordRelicType.MEOW_PRISM.primaryColor(),
                        ChordRelicType.MEOW_PRISM.secondaryColor(),
                        (byte) ChordRelicType.MEOW_PRISM.domain().ordinal(),
                        (byte) -1,
                        Math.max(0.5F, projectile.effScale), 10, bounceIndex);
                ChordNetwork.sendFxNearby(level, bounce.point, bounceFx);
                double radius = Math.max(0.5D,
                        ChordConfig.meowPrismBounceRadius() * projectile.effScale);
                float bounceDamage = projectile.baseDamage
                        * (float) ChordConfig.meowPrismBounceDamageMultiplier()
                        * projectile.effScale * projectile.dmgMult * projectile.procMult;
                List<LivingEntity> victims = ChordPipelineEngine.findDomainTargets(owner,
                        bounce.point, radius, 6);
                for (LivingEntity victim : victims) {
                    if (victim == null || !victim.isAlive()) {
                        continue;
                    }
                    if (ChordPipelineEngine.dealEffectDamage(owner, victim, bounceDamage, true)
                            && projectile.ticket != null) {
                        ChordChainDispatcher.advance(projectile.ticket, owner, victim,
                                victim.getBoundingBox().getCenter(), 1,
                                projectile.baseDamage);
                    }
                }
                if (projectile.totalBounces >= Math.max(1,
                        ChordConfig.meowPrismMaxBounces())) {
                    terminate = true;
                }
            }
            if (terminate) {
                projectile.active = false;
            }
        }
        MEOWS.removeIf(projectile -> projectile == null || !projectile.active);
    }

    @Nullable
    private static SweepHit clipSweep(ServerLevel level, ServerPlayer owner,
                                      Vec3 from, Vec3 to) {
        BlockHitResult hit = level.clip(new ClipContext(from, to,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, owner));
        if (hit == null || hit.getType() != HitResult.Type.BLOCK) {
            return null;
        }
        Direction face = hit.getDirection();
        Vec3 normal = new Vec3(face.getStepX(), face.getStepY(), face.getStepZ());
        return new SweepHit(hit.getLocation(), normal);
    }

    private static void tickZenithSwords(MinecraftServer server, long now) {
        if (ZENITH_SWORDS.isEmpty()) {
            return;
        }
        int sliceInterval = Math.max(1, ChordConfig.zenithChorusSliceIntervalTicks());
        for (ZenithSwordState sword : new ArrayList<>(ZENITH_SWORDS)) {
            if (sword == null || !sword.active) {
                continue;
            }
            ServerPlayer owner = server.getPlayerList().getPlayer(sword.ownerId);
            ServerLevel level = owner == null ? null : owner.serverLevel();
            if (owner == null || !owner.isAlive() || owner.isSpectator()
                    || level == null || !level.dimension().equals(sword.dimension)) {
                sword.active = false;
                continue;
            }
            if (!ticketValid(sword.ticket, owner)) {
                sword.active = false;
                continue;
            }
            double phase = sword.age / (double) Math.max(1, sword.totalTicks);
            Vec3 pos = zenithEllipsePoint(sword.origin, sword.focus, sword.basis,
                    sword.orbitRadius, sword.swordIndex, phase);
            sword.prevPos = sword.position;
            sword.position = pos;
            if (sword.age % sliceInterval == 0) {
                sword.sampleIndex++;
                // Cap hits per sword per victim to at most 2 (outbound pass + return pass)
                // to prevent frame-damage stacking when triggered from trailing slots.
                int halfPass = phase < 0.5D ? 0 : 1;
                int segmentIndex = sword.swordIndex * 2 + halfPass;
                double radius = Math.max(0.3D,
                        ChordConfig.zenithChorusSliceRadius() * sword.effScale);
                List<LivingEntity> victims = ChordPipelineEngine.findDomainTargets(owner,
                        pos, radius, 6);
                float damage = sword.baseDamage
                        * (float) ChordConfig.zenithChorusDamageMultiplier()
                        * sword.effScale * sword.dmgMult * sword.procMult;
                for (LivingEntity victim : victims) {
                    if (victim == null || !victim.isAlive()) {
                        continue;
                    }
                    if (!tryMarkZenithSliceHit(sword.hitKeys, victim.getUUID(), segmentIndex)) {
                        continue;
                    }
                    if (ChordPipelineEngine.dealEffectDamage(owner, victim, damage, true)
                            && sword.ticket != null) {
                        ChordChainDispatcher.advance(sword.ticket, owner, victim,
                                victim.getBoundingBox().getCenter(), 1, sword.baseDamage);
                    }
                }
            }
            sword.age++;
            if (sword.age >= sword.totalTicks) {
                sword.active = false;
            }
        }
        ZENITH_SWORDS.removeIf(sword -> sword == null || !sword.active);
    }

    // ------------------------------------------------------------------
    // Runtime support / state holders
    // ------------------------------------------------------------------

    private static boolean ticketValid(@Nullable ChordChainTicket ticket, ServerPlayer owner) {
        return ticket == null || ChordChainDispatcher.validateSource(ticket,
                ChordCuriosHelper.getOrderedChordChain(owner), ChordConfig::isRelicEnabled);
    }

    private static void clearOwner(@Nullable UUID ownerId) {
        if (ownerId == null) {
            return;
        }
        TERRA_STATES.remove(ownerId);
        PUMPKINS.removeIf(pumpkin -> pumpkin == null || ownerId.equals(pumpkin.ownerId));
        BAUBLES.removeIf(bauble -> bauble == null || ownerId.equals(bauble.ownerId));
        MEOWS.removeIf(meow -> meow == null || ownerId.equals(meow.ownerId));
        ZENITH_SWORDS.removeIf(sword -> sword == null || ownerId.equals(sword.ownerId));
    }

    private static Vec3 sanitizeDirection(@Nullable Vec3 direction, Vec3 fallback) {
        if (direction == null || direction.lengthSqr() < 1.0E-10D) {
            return fallback;
        }
        return direction.normalize();
    }

    private static double distanceToSegmentSq(Vec3 point, Vec3 start, Vec3 end) {
        Vec3 segment = end.subtract(start);
        double lengthSq = segment.lengthSqr();
        if (lengthSq < 1.0E-8D) {
            return point.distanceToSqr(start);
        }
        double t = point.subtract(start).dot(segment) / lengthSq;
        t = Math.max(0.0D, Math.min(1.0D, t));
        return point.distanceToSqr(start.add(segment.scale(t)));
    }

    private static void playLevelSound(ServerLevel level, Vec3 pos, SoundEvent sound,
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

    public static final class TerraBeatPlan {
        public final int beat;
        public final int slashSeed;
        public final int beamCount;
        public final boolean spin;
        public final boolean crescent;
        public final byte primaryFx;
        public final float damageScale;

        TerraBeatPlan(int beat, int slashSeed, int beamCount, boolean spin,
                      boolean crescent, byte primaryFx, float damageScale) {
            this.beat = beat;
            this.slashSeed = slashSeed;
            this.beamCount = beamCount;
            this.spin = spin;
            this.crescent = crescent;
            this.primaryFx = primaryFx;
            this.damageScale = damageScale;
        }
    }

    private static final class TerraState {
        int nextBeat;
        long lastCommitTick;
        long lastAttemptTick;
        boolean hasCommit;
        boolean hasAttempt;
    }

    private static final class HorsemanPumpkin {
        final int trackerId;
        final UUID ownerId;
        final ResourceKey<Level> dimension;
        @Nullable
        final ChordChainTicket ticket;
        LivingEntity target;
        final float effScale;
        final float dmgMult;
        final float baseDamage;
        final float procMult;
        Vec3 position;
        int age;
        int retargetsUsed;
        boolean active = true;

        HorsemanPumpkin(int trackerId, UUID ownerId, ResourceKey<Level> dimension,
                        @Nullable ChordChainTicket ticket, LivingEntity target,
                        Vec3 position, float effScale, float dmgMult, float baseDamage,
                        float procMult) {
            this.trackerId = trackerId;
            this.ownerId = ownerId;
            this.dimension = dimension;
            this.ticket = ticket;
            this.target = target;
            this.position = position;
            this.effScale = effScale;
            this.dmgMult = dmgMult;
            this.baseDamage = baseDamage;
            this.procMult = procMult;
        }
    }

    private static final class FestiveBauble {
        final UUID ownerId;
        final ResourceKey<Level> dimension;
        @Nullable
        final ChordChainTicket ticket;
        Vec3 position;
        Vec3 velocity;
        final int colourIndex;
        final float effScale;
        final float dmgMult;
        final float baseDamage;
        final float procMult;
        final BaubleTrigger trigger = new BaubleTrigger();
        int age;
        boolean active = true;

        FestiveBauble(UUID ownerId, ResourceKey<Level> dimension,
                      @Nullable ChordChainTicket ticket, Vec3 position, Vec3 velocity,
                      int colourIndex, float effScale, float dmgMult, float baseDamage) {
            this.ownerId = ownerId;
            this.dimension = dimension;
            this.ticket = ticket;
            this.position = position;
            this.velocity = velocity;
            this.colourIndex = colourIndex;
            this.effScale = effScale;
            this.dmgMult = dmgMult;
            this.baseDamage = baseDamage;
            this.procMult = ticket == null ? 1.0F : ticket.procMult();
        }
    }

    private static final class MeowProjectile {
        final UUID ownerId;
        final ResourceKey<Level> dimension;
        @Nullable
        final ChordChainTicket ticket;
        Vec3 position;
        Vec3 velocity;
        final float effScale;
        final float dmgMult;
        final float baseDamage;
        final float procMult;
        final Set<UUID> flightHits = new HashSet<>();
        int totalBounces;
        int age;
        boolean active = true;

        MeowProjectile(UUID ownerId, ResourceKey<Level> dimension,
                       @Nullable ChordChainTicket ticket, Vec3 position, Vec3 velocity,
                       float effScale, float dmgMult, float baseDamage, float procMult) {
            this.ownerId = ownerId;
            this.dimension = dimension;
            this.ticket = ticket;
            this.position = position;
            this.velocity = velocity;
            this.effScale = effScale;
            this.dmgMult = dmgMult;
            this.baseDamage = baseDamage;
            this.procMult = procMult;
        }
    }

    private static final class ZenithSwordState {
        final UUID ownerId;
        final ResourceKey<Level> dimension;
        @Nullable
        final ChordChainTicket ticket;
        final Vec3 origin;
        final Vec3 focus;
        final AimBasis basis;
        final double orbitRadius;
        final int swordIndex;
        final int bladeColorIndex;
        final int totalTicks;
        final float effScale;
        final float dmgMult;
        final float baseDamage;
        final float procMult;
        final Set<ZenithHitKey> hitKeys = new HashSet<>();
        Vec3 position;
        Vec3 prevPos;
        int age;
        int sampleIndex;
        boolean active = true;

        ZenithSwordState(UUID ownerId, ResourceKey<Level> dimension,
                         @Nullable ChordChainTicket ticket, Vec3 origin, Vec3 focus,
                         AimBasis basis, double orbitRadius, int swordIndex,
                         int bladeColorIndex, int totalTicks, float effScale,
                         float dmgMult, float baseDamage, float procMult) {
            this.ownerId = ownerId;
            this.dimension = dimension;
            this.ticket = ticket;
            this.origin = origin;
            this.focus = focus;
            this.basis = basis;
            this.orbitRadius = orbitRadius;
            this.swordIndex = swordIndex;
            this.bladeColorIndex = bladeColorIndex;
            this.totalTicks = totalTicks;
            this.effScale = effScale;
            this.dmgMult = dmgMult;
            this.baseDamage = baseDamage;
            this.procMult = procMult;
            this.position = origin;
            this.prevPos = origin;
        }
    }
}

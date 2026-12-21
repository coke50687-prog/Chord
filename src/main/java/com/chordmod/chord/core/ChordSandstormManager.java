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
import net.minecraft.world.entity.FlyingMob;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * v0.8.0 sandstorm manager for Quicksand Vortex, Crimson Tether and Thunderclap Palm
 * bowl-flight tracking.
 *
 * <p>Every delayed / sustained / collision sub-trigger owns a {@link ChordChainTicket}
 * anchored at the concrete source slot. Source validation through
 * {@link ChordChainDispatcher#validateSource} happens before every pulse, collapse and
 * legacy continuation, and all downstream continuation flows through
 * {@link ChordChainDispatcher#advance} with the shared root budget.</p>
 */
public final class ChordSandstormManager {
    public enum SweptHitType {
        NONE,
        BLOCK,
        ENTITY
    }

    public static final class SweptCollision {
        public final SweptHitType type;
        public final double t;
        public final int entityIndex;
        public final Vec3 point;

        SweptCollision(SweptHitType type, double t, int entityIndex, Vec3 point) {
            this.type = type;
            this.t = t;
            this.entityIndex = entityIndex;
            this.point = point;
        }

        public boolean hit() {
            return type != SweptHitType.NONE;
        }

        static SweptCollision none(Vec3 fallback) {
            return new SweptCollision(SweptHitType.NONE, 1.0D, -1, fallback);
        }
    }

    public static final class VortexPullResult {
        public final Vec3 velocity;
        public final double fallDistance;

        public VortexPullResult(Vec3 velocity, double fallDistance) {
            this.velocity = velocity;
            this.fallDistance = fallDistance;
        }
    }

    static final class VortexEntry {
        final int id;
        final UUID ownerId;
        final ResourceKey<Level> dimension;
        final Vec3 center;
        final double radius;
        final int pulseIntervalTicks;
        final int fxIntervalTicks;
        final ChordChainTicket ticket;
        final float effScale;
        final float baseDamage;
        final float procMult;
        int remainingTicks;
        long nextPulseTick;
        long nextFxTick;
        int dispatches;
        boolean active = true;

        VortexEntry(int id, UUID ownerId, ResourceKey<Level> dimension, Vec3 center,
                    double radius, int durationTicks, int pulseIntervalTicks,
                    int fxIntervalTicks, ChordChainTicket ticket, float effScale,
                    float baseDamage) {
            this.id = id;
            this.ownerId = ownerId;
            this.dimension = dimension;
            this.center = center;
            this.radius = radius;
            this.remainingTicks = durationTicks;
            this.pulseIntervalTicks = Math.max(1, pulseIntervalTicks);
            this.fxIntervalTicks = Math.max(4, fxIntervalTicks);
            this.nextPulseTick = serverTick + this.pulseIntervalTicks;
            this.nextFxTick = serverTick + Math.min(24, this.fxIntervalTicks);
            this.ticket = ticket;
            this.effScale = effScale;
            this.baseDamage = baseDamage;
            this.procMult = ticket != null ? ticket.procMult() : 1.0F;
        }
    }

    private static final class TetherEntry {
        final int id;
        final UUID ownerId;
        final ResourceKey<Level> dimension;
        final List<LivingEntity> targets;
        final Vec3 anchor;
        final int delayTicks;
        final ChordChainTicket ticket;
        final float effScale;
        final float baseDamage;
        final float procMult;
        final long collapseTick;
        boolean active = true;

        TetherEntry(int id, UUID ownerId, ResourceKey<Level> dimension,
                    List<LivingEntity> targets, Vec3 anchor, int delayTicks,
                    ChordChainTicket ticket, float effScale, float baseDamage,
                    long collapseTick) {
            this.id = id;
            this.ownerId = ownerId;
            this.dimension = dimension;
            this.targets = targets;
            this.anchor = anchor;
            this.delayTicks = delayTicks;
            this.ticket = ticket;
            this.effScale = effScale;
            this.baseDamage = baseDamage;
            this.procMult = ticket != null ? ticket.procMult() : 1.0F;
            this.collapseTick = collapseTick;
        }
    }

    private static final class SlapFlightEntry {
        final int id;
        final UUID ownerId;
        final ResourceKey<Level> dimension;
        final LivingEntity target;
        final ChordChainTicket ticket;
        final float effScale;
        final float baseDamage;
        final float procMult;
        final AtomicBoolean settled = new AtomicBoolean(false);
        Vec3 lastPos;
        int flightTicks;

        SlapFlightEntry(int id, UUID ownerId, ResourceKey<Level> dimension,
                        LivingEntity target, ChordChainTicket ticket, float effScale,
                        float baseDamage, Vec3 lastPos, int flightTicks) {
            this.id = id;
            this.ownerId = ownerId;
            this.dimension = dimension;
            this.target = target;
            this.ticket = ticket;
            this.effScale = effScale;
            this.baseDamage = baseDamage;
            this.procMult = ticket != null ? ticket.procMult() : 1.0F;
            this.lastPos = lastPos;
            this.flightTicks = flightTicks;
        }
    }

    private static final Map<UUID, VortexEntry> VORTEXES = new LinkedHashMap<>();
    private static final Map<Integer, TetherEntry> TETHERS = new LinkedHashMap<>();
    private static final int MAX_ACTIVE_TETHERS_PER_PLAYER = 6;
    private static final List<SlapFlightEntry> SLAP_FLIGHTS = new ArrayList<>();
    private static long serverTick = 0L;
    private static int nextVortexId = 1;
    private static int nextTetherId = 1;
    private static int nextSlapId = 1;

    private ChordSandstormManager() {
    }

    // ------------------------------------------------------------------
    // Pure logic helpers (unit-testable)
    // ------------------------------------------------------------------

    /**
     * Enforces the hard one-vortex-per-player rule. The old pit is immediately marked
     * inactive and replaced, while different players keep independent pits.
     */
    @Nullable
    public static VortexEntry replacePlayerVortex(Map<UUID, VortexEntry> map, UUID ownerId,
                                                  @Nullable VortexEntry newEntry) {
        if (map == null || ownerId == null) {
            return null;
        }
        VortexEntry old = map.get(ownerId);
        if (old != null && old != newEntry) {
            old.active = false;
        }
        if (newEntry == null) {
            map.remove(ownerId);
        } else {
            newEntry.active = true;
            map.put(ownerId, newEntry);
        }
        return old;
    }

    public static Vec3 clampPullVelocity(Vec3 currentVelocity, Vec3 pullAccel,
                                          double maxHorizontalSpeed, double maxVerticalSpeed,
                                          boolean suppressUpwardMotion,
                                          boolean flyingGentleDown) {
        Vec3 current = currentVelocity == null ? Vec3.ZERO : currentVelocity;
        Vec3 pull = pullAccel == null ? Vec3.ZERO : pullAccel;
        double vx = current.x + pull.x;
        double vy = current.y + pull.y;
        double vz = current.z + pull.z;
        if (suppressUpwardMotion && vy > 0.0D) {
            vy = 0.0D;
        }
        if (flyingGentleDown) {
            vy = Math.min(vy, 0.0D) - 0.035D;
        }
        double maxHorizontal = Math.max(0.01D, maxHorizontalSpeed);
        double horizontal = Math.sqrt(vx * vx + vz * vz);
        if (horizontal > maxHorizontal) {
            double scale = maxHorizontal / horizontal;
            vx *= scale;
            vz *= scale;
        }
        double maxVertical = Math.max(0.01D, maxVerticalSpeed);
        vy = Math.max(-maxVertical, Math.min(maxVertical, vy));
        return new Vec3(vx, vy, vz);
    }

    /**
     * Computes one vortex tick's clamped pull velocity while explicitly preserving the
     * entity's current fall distance (never clearing it to zero).
     */
    public static VortexPullResult computeVortexPull(Vec3 currentVelocity, Vec3 entityPos,
                                                     Vec3 center, double currentFallDistance,
                                                     double maxHorizontalSpeed,
                                                     double maxVerticalSpeed,
                                                     double pullAccel,
                                                     boolean suppressUpwardMotion,
                                                     boolean flyingGentleDown) {
        Vec3 pull = Vec3.ZERO;
        if (entityPos != null && center != null) {
            double dx = center.x - entityPos.x;
            double dz = center.z - entityPos.z;
            double horizontal = Math.sqrt(dx * dx + dz * dz);
            if (horizontal > 0.05D && pullAccel > 0.0D) {
                double strength = Math.min(Math.max(0.0D, pullAccel), horizontal);
                pull = new Vec3(dx / horizontal * strength, 0.0D, dz / horizontal * strength);
            }
        }
        Vec3 velocity = clampPullVelocity(currentVelocity, pull, maxHorizontalSpeed,
                maxVerticalSpeed, suppressUpwardMotion, flyingGentleDown);
        return new VortexPullResult(velocity, currentFallDistance);
    }

    public static double computeTetherCollisionMultiplier(int targetCount, double perExtraBonus) {
        if (targetCount <= 1) {
            return 1.0D;
        }
        return 1.0D + Math.max(0.0D, perExtraBonus) * (targetCount - 1);
    }

    /**
     * Resolves the nearest single swept collision along {@code from -> to}. Both wall and
     * entity hits are considered together so the caller can settle exactly once.
     */
    public static SweptCollision resolveSweptCollision(@Nullable Vec3 from, @Nullable Vec3 to,
                                                       @Nullable Vec3 wallPoint,
                                                       @Nullable List<AABB> entityBoxes) {
        if (from == null || to == null) {
            return new SweptCollision(SweptHitType.NONE, 1.0D, -1, Vec3.ZERO);
        }
        Vec3 segment = to.subtract(from);
        double lengthSq = segment.lengthSqr();
        double bestT = Double.MAX_VALUE;
        SweptHitType bestType = SweptHitType.NONE;
        int bestIndex = -1;
        Vec3 bestPoint = to;
        if (wallPoint != null) {
            double t = lengthSq < 1.0E-9D ? 0.0D
                    : clamp01(wallPoint.subtract(from).dot(segment) / lengthSq);
            bestT = t;
            bestType = SweptHitType.BLOCK;
            bestPoint = wallPoint;
        }
        if (entityBoxes != null) {
            for (int i = 0; i < entityBoxes.size(); i++) {
                AABB box = entityBoxes.get(i);
                if (box == null) {
                    continue;
                }
                double t = segmentAabbT(from, segment, lengthSq, box);
                if (t < 0.0D || t > 1.0D) {
                    continue;
                }
                if (t < bestT - 1.0E-6D) {
                    bestT = t;
                    bestType = SweptHitType.ENTITY;
                    bestIndex = i;
                    bestPoint = from.add(segment.scale(t));
                }
            }
        }
        if (bestType == SweptHitType.NONE) {
            return SweptCollision.none(to);
        }
        return new SweptCollision(bestType, bestT, bestIndex, bestPoint);
    }

    private static double segmentAabbT(Vec3 origin, Vec3 segment, double lengthSq, AABB box) {
        if (lengthSq < 1.0E-9D) {
            return box.contains(origin) ? 0.0D : -1.0D;
        }
        double tMin = 0.0D;
        double tMax = 1.0D;
        double[] o = {origin.x, origin.y, origin.z};
        double[] d = {segment.x, segment.y, segment.z};
        double[] min = {box.minX, box.minY, box.minZ};
        double[] max = {box.maxX, box.maxY, box.maxZ};
        for (int axis = 0; axis < 3; axis++) {
            if (Math.abs(d[axis]) < 1.0E-12D) {
                if (o[axis] < min[axis] || o[axis] > max[axis]) {
                    return -1.0D;
                }
                continue;
            }
            double t1 = (min[axis] - o[axis]) / d[axis];
            double t2 = (max[axis] - o[axis]) / d[axis];
            if (t1 > t2) {
                double swap = t1;
                t1 = t2;
                t2 = swap;
            }
            tMin = Math.max(tMin, t1);
            tMax = Math.min(tMax, t2);
            if (tMin > tMax) {
                return -1.0D;
            }
        }
        return tMin;
    }

    public static boolean settleOnce(AtomicBoolean settled) {
        return settled != null && settled.compareAndSet(false, true);
    }

    public static boolean shouldFinishSlapFlight(int remainingTicks, double horizontalSpeedSq,
                                                 boolean onGround) {
        return remainingTicks <= 0 || (onGround && horizontalSpeedSq < 0.0036D);
    }

    private static double clamp01(double value) {
        return Math.max(0.0D, Math.min(1.0D, value));
    }

    // ------------------------------------------------------------------
    // Lifecycle
    // ------------------------------------------------------------------

    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        clearAll();
        serverTick = 0L;
        nextVortexId = 1;
        nextTetherId = 1;
        nextSlapId = 1;
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        clearAll();
        serverTick = 0L;
    }

    @SubscribeEvent
    public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            clearOwner(player.getUUID());
        }
    }

    @SubscribeEvent
    public static void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            clearOwner(player.getUUID());
        }
    }

    @SubscribeEvent
    public static void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            clearOwner(player.getUUID());
        }
    }

    @SubscribeEvent
    public static void onLivingDeath(LivingDeathEvent event) {
        if (event != null && event.getEntity() instanceof ServerPlayer player) {
            clearOwner(player.getUUID());
        }
    }

    private static void clearAll() {
        for (VortexEntry entry : VORTEXES.values()) {
            if (entry != null) {
                entry.active = false;
            }
        }
        VORTEXES.clear();
        for (TetherEntry entry : TETHERS.values()) {
            if (entry != null) {
                entry.active = false;
            }
        }
        TETHERS.clear();
        SLAP_FLIGHTS.clear();
    }

    private static void clearOwner(UUID ownerId) {
        if (ownerId == null) {
            return;
        }
        VortexEntry vortex = VORTEXES.remove(ownerId);
        if (vortex != null) {
            vortex.active = false;
        }
        Iterator<TetherEntry> tetherIt = TETHERS.values().iterator();
        while (tetherIt.hasNext()) {
            TetherEntry tether = tetherIt.next();
            if (tether != null && ownerId.equals(tether.ownerId)) {
                tether.active = false;
                tetherIt.remove();
            }
        }
        SLAP_FLIGHTS.removeIf(entry -> ownerId.equals(entry.ownerId));
    }

    private static void removeVortex(VortexEntry entry) {
        if (entry == null) {
            return;
        }
        entry.active = false;
        VortexEntry current = VORTEXES.get(entry.ownerId);
        if (current == entry) {
            VORTEXES.remove(entry.ownerId);
        }
    }

    private static void removeTether(TetherEntry entry) {
        if (entry == null) {
            return;
        }
        entry.active = false;
        TetherEntry current = TETHERS.get(entry.id);
        if (current == entry) {
            TETHERS.remove(entry.id);
        }
    }

    // ------------------------------------------------------------------
    // Quicksand Vortex
    // ------------------------------------------------------------------

    public static void deployVortex(ServerPlayer owner, Vec3 center, float effScale,
                                    float baseDamage, @Nullable ChordChainTicket ticket) {
        if (owner == null || center == null || ticket == null
                || !(owner.level() instanceof ServerLevel level) || level.isClientSide) {
            return;
        }
        List<ChordRelicType> chain = ChordCuriosHelper.getOrderedChordChain(owner);
        if (!ChordChainDispatcher.validateSource(ticket, chain, ChordConfig::isRelicEnabled)) {
            return;
        }
        int duration = Math.max(20, ChordConfig.quicksandVortexDurationTicks());
        int pulseInterval = Math.max(1, ChordConfig.quicksandVortexPulseIntervalTicks());
        int fxInterval = Math.max(4, ChordConfig.quicksandVortexFxIntervalTicks());
        VortexEntry entry = new VortexEntry(nextVortexId++, owner.getUUID(), level.dimension(),
                center, Math.max(1.0D, ChordConfig.quicksandVortexRadius()), duration,
                pulseInterval, fxInterval, ticket, effScale, baseDamage);
        replacePlayerVortex(VORTEXES, owner.getUUID(), entry);
        sendVortexFx(level, entry);
    }

    private static void sendVortexFx(ServerLevel level, VortexEntry entry) {
        S2CChordFxPacket packet = new S2CChordFxPacket(
                S2CChordFxPacket.FX_QUICKSAND_VORTEX,
                entry.center.x, entry.center.y, entry.center.z,
                entry.center.x, entry.center.y, entry.center.z,
                ChordRelicType.QUICKSAND_VORTEX.primaryColor(),
                ChordRelicType.QUICKSAND_VORTEX.secondaryColor(),
                (byte) ChordRelicType.QUICKSAND_VORTEX.domain().ordinal(), (byte) -1,
                (float) entry.radius, Math.max(1, Math.min(entry.remainingTicks,
                        entry.fxIntervalTicks + 10)), entry.id);
        ChordNetwork.sendFxNearby(level, entry.center, packet);
    }

    private static void tickVortexes(MinecraftServer server) {
        if (VORTEXES.isEmpty()) {
            return;
        }
        List<VortexEntry> snapshot = new ArrayList<>(VORTEXES.values());
        for (VortexEntry entry : snapshot) {
            if (entry == null || !entry.active || VORTEXES.get(entry.ownerId) != entry) {
                continue;
            }
            ServerPlayer owner = server.getPlayerList().getPlayer(entry.ownerId);
            if (owner == null || !owner.isAlive() || owner.isSpectator()
                    || !(owner.level() instanceof ServerLevel level)
                    || !level.dimension().equals(entry.dimension)) {
                removeVortex(entry);
                continue;
            }
            List<ChordRelicType> chain = ChordCuriosHelper.getOrderedChordChain(owner);
            if (!ChordChainDispatcher.validateSource(entry.ticket, chain,
                    ChordConfig::isRelicEnabled)) {
                // Gear swap / unequip / disabled relic immediately destroys the pit.
                removeVortex(entry);
                continue;
            }
            if (entry.remainingTicks <= 0) {
                removeVortex(entry);
                continue;
            }
            pullVortexVictims(owner, level, entry);

            if (serverTick >= entry.nextPulseTick) {
                entry.nextPulseTick = serverTick + entry.pulseIntervalTicks;
                if (!ChordChainDispatcher.validateSource(entry.ticket,
                        ChordCuriosHelper.getOrderedChordChain(owner),
                        ChordConfig::isRelicEnabled)) {
                    removeVortex(entry);
                    continue;
                }
                pulseVortex(owner, level, entry);
            }
            if (serverTick >= entry.nextFxTick) {
                entry.nextFxTick = serverTick + entry.fxIntervalTicks;
                sendVortexFx(level, entry);
            }
            entry.remainingTicks--;
            if (entry.remainingTicks <= 0) {
                removeVortex(entry);
            }
        }
    }

    private static void pullVortexVictims(ServerPlayer owner, ServerLevel level,
                                          VortexEntry entry) {
        double radius = entry.radius;
        AABB box = new AABB(
                entry.center.x - radius, entry.center.y - radius, entry.center.z - radius,
                entry.center.x + radius, entry.center.y + radius, entry.center.z + radius);
        double maxSpeed = Math.max(0.05D, ChordConfig.quicksandVortexMaxPullSpeed());
        double pullAccel = Math.max(0.01D, ChordConfig.quicksandVortexPullAccel());
        for (LivingEntity entity : level.getEntitiesOfClass(LivingEntity.class, box,
                e -> isValidVortexVictim(owner, e))) {
            if (ChordControlManager.isBossOrSealImmune(entity)) {
                continue;
            }
            Vec3 entityCenter = entity.getBoundingBox().getCenter();
            if (entityCenter.distanceToSqr(entry.center) > radius * radius) {
                continue;
            }
            boolean flying = entity instanceof FlyingMob || entity.isNoGravity();
            VortexPullResult result = computeVortexPull(entity.getDeltaMovement(),
                    entity.position(), entry.center, entity.fallDistance, maxSpeed,
                    maxSpeed, pullAccel, true, flying);
            Vec3 velocity = result.velocity;
            if (!level.noCollision(entity,
                    entity.getBoundingBox().move(velocity.x, 0.0D, velocity.z))) {
                velocity = new Vec3(0.0D, velocity.y, 0.0D);
            }
            entity.setDeltaMovement(velocity);
            entity.hurtMarked = true;
            entity.hasImpulse = true;
            // Deliberately never assign entity.fallDistance = 0; vanilla fall mechanics stay intact.
        }
    }

    private static void pulseVortex(ServerPlayer owner, ServerLevel level, VortexEntry entry) {
        double radius = entry.radius;
        AABB box = new AABB(
                entry.center.x - radius, entry.center.y - radius, entry.center.z - radius,
                entry.center.x + radius, entry.center.y + radius, entry.center.z + radius);
        List<LivingEntity> victims = new ArrayList<>(level.getEntitiesOfClass(LivingEntity.class,
                box, e -> isValidVortexVictim(owner, e)));
        victims.sort(Comparator.comparingDouble(
                e -> e.getBoundingBox().getCenter().distanceToSqr(entry.center)));
        float damage = entry.baseDamage * (float) ChordConfig.quicksandVortexDamageMultiplier()
                * entry.effScale;
        LivingEntity representative = null;
        for (LivingEntity victim : victims) {
            if (victim == null || !victim.isAlive()) {
                continue;
            }
            if (victim.getBoundingBox().getCenter().distanceToSqr(entry.center) > radius * radius) {
                continue;
            }
            ChordPipelineEngine.dealEffectDamage(owner, victim, damage, true);
            if (representative == null && victim.isAlive()) {
                representative = victim;
            }
        }
        if (representative != null && entry.dispatches < ChordConfig.quicksandVortexMaxDispatches()) {
            entry.dispatches++;
            int slice = Math.max(1, ChordConfig.quicksandVortexChainBudget() / 3);
            ChordChainDispatcher.advance(entry.ticket, owner, representative, entry.center,
                    slice, entry.baseDamage);
        }
    }

    private static boolean isValidVortexVictim(ServerPlayer owner, LivingEntity entity) {
        return ChordPipelineEngine.isValidTargetForPlayer(owner, entity);
    }

    // ------------------------------------------------------------------
    // Crimson Tether
    // ------------------------------------------------------------------

    public static boolean startTether(ServerPlayer owner, LivingEntity primary, Vec3 groundAnchor,
                                      float effScale, float baseDamage,
                                      @Nullable ChordChainTicket ticket) {
        if (owner == null || primary == null || groundAnchor == null || ticket == null
                || !(owner.level() instanceof ServerLevel level) || level.isClientSide
                || !primary.isAlive() || primary.level() != level) {
            return false;
        }
        List<ChordRelicType> chain = ChordCuriosHelper.getOrderedChordChain(owner);
        if (!ChordChainDispatcher.validateSource(ticket, chain, ChordConfig::isRelicEnabled)) {
            return false;
        }
        Vec3 primaryCenter = primary.getBoundingBox().getCenter();
        double radius = Math.max(1.0D, ChordConfig.crimsonTetherRadius());
        int maxTargets = Math.max(1, ChordConfig.crimsonTetherMaxTargets());
        AABB box = new AABB(
                primaryCenter.x - radius, primaryCenter.y - radius, primaryCenter.z - radius,
                primaryCenter.x + radius, primaryCenter.y + radius, primaryCenter.z + radius);
        List<LivingEntity> nearby = new ArrayList<>(level.getEntitiesOfClass(LivingEntity.class,
                box, e -> ChordPipelineEngine.isValidTargetForPlayer(owner, e)));
        nearby.sort(Comparator.comparingDouble(
                e -> e.getBoundingBox().getCenter().distanceToSqr(primaryCenter)));
        LinkedHashSet<LivingEntity> chosen = new LinkedHashSet<>();
        chosen.add(primary);
        for (LivingEntity candidate : nearby) {
            if (chosen.size() >= maxTargets) {
                break;
            }
            if (candidate != null && candidate.isAlive()
                    && candidate.getBoundingBox().getCenter().distanceToSqr(primaryCenter)
                    <= radius * radius) {
                chosen.add(candidate);
            }
        }
        if (chosen.isEmpty()) {
            return false;
        }
        List<LivingEntity> targets = new ArrayList<>(chosen);
        int delay = Math.max(2, ChordConfig.crimsonTetherDelayTicks());
        int linkIndex = 0;
        if (targets.size() == 1) {
            LivingEntity only = targets.get(0);
            sendTetherLinkFx(level, only.getBoundingBox().getCenter(), groundAnchor,
                    effScale, delay, linkIndex++);
        } else {
            for (LivingEntity target : targets) {
                if (target == primary) {
                    sendTetherLinkFx(level, target.getBoundingBox().getCenter(), groundAnchor,
                            effScale, delay, linkIndex++);
                } else {
                    sendTetherLinkFx(level, target.getBoundingBox().getCenter(), primaryCenter,
                            effScale, delay, linkIndex++);
                }
            }
        }
        // Allow concurrent casts (e.g. dual Crimson Tether slots) up to per-player cap.
        int ownedCount = 0;
        TetherEntry oldestOwned = null;
        for (TetherEntry existing : TETHERS.values()) {
            if (existing != null && existing.active && owner.getUUID().equals(existing.ownerId)) {
                ownedCount++;
                if (oldestOwned == null) {
                    oldestOwned = existing;
                }
            }
        }
        if (ownedCount >= MAX_ACTIVE_TETHERS_PER_PLAYER && oldestOwned != null) {
            removeTether(oldestOwned);
        }
        TetherEntry entry = new TetherEntry(nextTetherId++, owner.getUUID(), level.dimension(),
                targets, groundAnchor, delay, ticket, effScale, baseDamage,
                serverTick + delay);
        TETHERS.put(entry.id, entry);
        return true;
    }

    private static void sendTetherLinkFx(ServerLevel level, Vec3 from, Vec3 to,
                                         float scale, int duration, int seed) {
        S2CChordFxPacket packet = new S2CChordFxPacket(
                S2CChordFxPacket.FX_CRIMSON_TETHER_LINK,
                from.x, from.y, from.z, to.x, to.y, to.z,
                ChordRelicType.CRIMSON_TETHER.primaryColor(),
                ChordRelicType.CRIMSON_TETHER.secondaryColor(),
                (byte) ChordRelicType.CRIMSON_TETHER.domain().ordinal(), (byte) -1,
                scale, Math.max(4, duration), seed);
        ChordNetwork.sendFxNearby(level, from, packet);
    }

    private static void tickTethers(MinecraftServer server) {
        if (TETHERS.isEmpty()) {
            return;
        }
        List<TetherEntry> snapshot = new ArrayList<>(TETHERS.values());
        for (TetherEntry entry : snapshot) {
            if (entry == null || !entry.active || TETHERS.get(entry.id) != entry) {
                continue;
            }
            ServerPlayer owner = server.getPlayerList().getPlayer(entry.ownerId);
            if (owner == null || !owner.isAlive() || owner.isSpectator()
                    || !(owner.level() instanceof ServerLevel level)
                    || !level.dimension().equals(entry.dimension)) {
                removeTether(entry);
                continue;
            }
            if (!ChordChainDispatcher.validateSource(entry.ticket,
                    ChordCuriosHelper.getOrderedChordChain(owner),
                    ChordConfig::isRelicEnabled)) {
                removeTether(entry);
                continue;
            }
            if (serverTick < entry.collapseTick) {
                continue;
            }
            removeTether(entry);
            collapseTether(owner, level, entry);
        }
    }

    private static void collapseTether(ServerPlayer owner, ServerLevel level, TetherEntry entry) {
        List<LivingEntity> alive = new ArrayList<>();
        for (LivingEntity target : entry.targets) {
            if (target != null && target.isAlive() && target.level() == level) {
                alive.add(target);
            }
        }
        Vec3 center = entry.anchor;
        if (!alive.isEmpty()) {
            double sx = 0.0D;
            double sy = 0.0D;
            double sz = 0.0D;
            for (LivingEntity target : alive) {
                Vec3 c = target.getBoundingBox().getCenter();
                sx += c.x;
                sy += c.y;
                sz += c.z;
            }
            center = new Vec3(sx / alive.size(), sy / alive.size(), sz / alive.size());
        }
        if (!ChordChainDispatcher.validateSource(entry.ticket,
                ChordCuriosHelper.getOrderedChordChain(owner),
                ChordConfig::isRelicEnabled)) {
            return;
        }
        double collisionMult = computeTetherCollisionMultiplier(alive.size(),
                ChordConfig.crimsonTetherCollisionBonusPerExtra());
        float damage = entry.baseDamage * (float) ChordConfig.crimsonTetherDamageMultiplier()
                * entry.effScale * (float) collisionMult;
        double pullSpeed = Math.max(0.1D, ChordConfig.crimsonTetherPullSpeed());
        LivingEntity representative = null;
        for (LivingEntity target : alive) {
            Vec3 targetCenter = target.getBoundingBox().getCenter();
            if (!ChordControlManager.isBossOrSealImmune(target)) {
                Vec3 delta = center.subtract(targetCenter);
                Vec3 horizontal = new Vec3(delta.x, 0.0D, delta.z);
                if (horizontal.lengthSqr() > 1.0E-6D) {
                    double distance = horizontal.length();
                    Vec3 pull = horizontal.normalize().scale(Math.min(pullSpeed, distance));
                    if (level.noCollision(target,
                            target.getBoundingBox().move(pull.x, 0.0D, pull.z))) {
                        double nextY = Math.min(target.getDeltaMovement().y, 0.12D);
                        target.setDeltaMovement(pull.x, nextY, pull.z);
                        target.hurtMarked = true;
                        target.hasImpulse = true;
                    }
                }
            }
            ChordPipelineEngine.dealEffectDamage(owner, target, damage, true);
            if (target.isAlive()) {
                ChordControlManager.applyStun(owner, target,
                        ChordConfig.crimsonTetherStunTicks(),
                        ChordConfig.crimsonTetherStunImmunityTicks());
            }
            if (representative == null || target == entry.targets.get(0)) {
                representative = target;
            }
        }
        sendTetherSlamFx(level, center, entry);
        playSound(level, center, SoundEvents.GENERIC_EXPLODE, 0.45F, 1.35F);
        playSound(level, center, SoundEvents.ANVIL_LAND, 0.45F, 1.1F);
        ChordChainDispatcher.advance(entry.ticket, owner,
                representative != null && representative.isAlive() ? representative : null,
                center, Math.max(1, ChordConfig.crimsonTetherChainBudget()), entry.baseDamage);
    }

    private static void sendTetherSlamFx(ServerLevel level, Vec3 center, TetherEntry entry) {
        S2CChordFxPacket packet = new S2CChordFxPacket(
                S2CChordFxPacket.FX_CRIMSON_TETHER_SLAM,
                center.x, center.y, center.z, center.x, center.y, center.z,
                ChordRelicType.CRIMSON_TETHER.primaryColor(),
                ChordRelicType.CRIMSON_TETHER.secondaryColor(),
                (byte) ChordRelicType.CRIMSON_TETHER.domain().ordinal(), (byte) -1,
                entry.effScale, 18, entry.id);
        ChordNetwork.sendFxNearby(level, center, packet);
    }

    // ------------------------------------------------------------------
    // Thunderclap Palm bowl flight (wall dunk / bowling)
    // ------------------------------------------------------------------

    public static boolean startSlapFlight(ServerPlayer owner, LivingEntity target,
                                          Vec3 horizontalDirection, float effScale,
                                          float baseDamage,
                                          @Nullable ChordChainTicket ticket) {
        if (owner == null || target == null || horizontalDirection == null || ticket == null
                || !(owner.level() instanceof ServerLevel level) || level.isClientSide
                || !target.isAlive() || target.level() != level
                || ChordControlManager.isControlImmune(target)) {
            return false;
        }
        List<ChordRelicType> chain = ChordCuriosHelper.getOrderedChordChain(owner);
        if (!ChordChainDispatcher.validateSource(ticket, chain, ChordConfig::isRelicEnabled)) {
            return false;
        }
        Vec3 direction = new Vec3(horizontalDirection.x, 0.0D, horizontalDirection.z);
        if (direction.lengthSqr() < 1.0E-4D) {
            Vec3 look = owner.getLookAngle();
            direction = new Vec3(look.x, 0.0D, look.z);
        }
        if (direction.lengthSqr() < 1.0E-4D) {
            direction = new Vec3(0.0D, 0.0D, 1.0D);
        }
        direction = direction.normalize();
        double launchSpeed = Math.max(0.2D, ChordConfig.thunderclapPalmLaunchSpeed());
        double launchVertical = Math.max(0.0D, ChordConfig.thunderclapPalmLaunchVertical());
        target.setDeltaMovement(direction.x * launchSpeed, launchVertical,
                direction.z * launchSpeed);
        target.hurtMarked = true;
        target.hasImpulse = true;
        // Deduplicate by target entity instead of wiping other targets launched by the same player.
        SLAP_FLIGHTS.removeIf(entry -> entry != null && entry.target == target);
        int flightTicks = Math.max(4, ChordConfig.thunderclapPalmFlightTicks());
        SLAP_FLIGHTS.add(new SlapFlightEntry(nextSlapId++, owner.getUUID(), level.dimension(),
                target, ticket, effScale, baseDamage, target.position(), flightTicks));
        return true;
    }

    private static void tickSlapFlights(MinecraftServer server) {
        if (SLAP_FLIGHTS.isEmpty()) {
            return;
        }
        // Damage and synchronous dispatch can remove or replace a flight reentrantly.
        for (SlapFlightEntry entry : new ArrayList<>(SLAP_FLIGHTS)) {
            if (!SLAP_FLIGHTS.contains(entry)) continue;
            if (entry == null) {
                SLAP_FLIGHTS.remove(entry);
                continue;
            }
            ServerPlayer owner = server.getPlayerList().getPlayer(entry.ownerId);
            if (owner == null || !owner.isAlive() || owner.isSpectator()
                    || !(owner.level() instanceof ServerLevel level)
                    || !level.dimension().equals(entry.dimension)) {
                SLAP_FLIGHTS.remove(entry);
                continue;
            }
            if (!ChordChainDispatcher.validateSource(entry.ticket,
                    ChordCuriosHelper.getOrderedChordChain(owner),
                    ChordConfig::isRelicEnabled)) {
                SLAP_FLIGHTS.remove(entry);
                continue;
            }
            LivingEntity target = entry.target;
            if (target == null || !target.isAlive() || target.isRemoved()
                    || target.level() != level) {
                settleSlapTimeout(entry, owner, null, entry.lastPos);
                SLAP_FLIGHTS.remove(entry);
                continue;
            }
            Vec3 from = entry.lastPos;
            Vec3 to = target.position();
            double halfHeight = target.getBbHeight() * 0.5D;
            Vec3 fromCenter = from.add(0.0D, halfHeight, 0.0D);
            Vec3 toCenter = to.add(0.0D, halfHeight, 0.0D);
            BlockHitResult wallHit = level.clip(new ClipContext(fromCenter, toCenter,
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, target));
            Vec3 wallPoint = wallHit.getType() == HitResult.Type.BLOCK
                    ? wallHit.getLocation() : null;
            if (wallPoint == null && target.horizontalCollision) {
                wallPoint = toCenter;
            }

            List<LivingEntity> nearby = new ArrayList<>();
            List<AABB> boxes = new ArrayList<>();
            AABB sweepBox = new AABB(
                    Math.min(from.x, to.x) - 1.4D, Math.min(from.y, to.y) - 1.2D,
                    Math.min(from.z, to.z) - 1.4D,
                    Math.max(from.x, to.x) + 1.4D, Math.max(from.y, to.y) + 1.2D,
                    Math.max(from.z, to.z) + 1.4D);
            for (LivingEntity candidate : level.getEntitiesOfClass(LivingEntity.class,
                    sweepBox, e -> e != target && ChordPipelineEngine.isValidTargetForPlayer(owner, e))) {
                nearby.add(candidate);
                boxes.add(candidate.getBoundingBox().inflate(0.45D));
            }
            SweptCollision collision = resolveSweptCollision(fromCenter, toCenter, wallPoint, boxes);
            if (collision.hit()) {
                LivingEntity other = collision.type == SweptHitType.ENTITY
                        && collision.entityIndex >= 0
                        && collision.entityIndex < nearby.size()
                        ? nearby.get(collision.entityIndex) : null;
                Vec3 impact = collision.point != null ? collision.point : toCenter;
                settleSlapCollision(entry, owner, level, target, other, impact);
                SLAP_FLIGHTS.remove(entry);
                continue;
            }

            entry.flightTicks--;
            double horizontalSq = target.getDeltaMovement().horizontalDistanceSqr();
            if (shouldFinishSlapFlight(entry.flightTicks, horizontalSq, target.onGround())) {
                settleSlapTimeout(entry, owner, target, to);
                SLAP_FLIGHTS.remove(entry);
                continue;
            }
            entry.lastPos = to;
        }
    }

    private static void settleSlapCollision(SlapFlightEntry entry, ServerPlayer owner,
                                            ServerLevel level, LivingEntity target,
                                            @Nullable LivingEntity other, Vec3 impact) {
        if (!settleOnce(entry.settled)) {
            return;
        }
        float heavy = entry.baseDamage
                * (float) ChordConfig.thunderclapPalmSlapDamageMultiplier()
                * entry.effScale * entry.procMult;
        LivingEntity representative = null;
        if (target != null && target.isAlive()) {
            ChordPipelineEngine.dealEffectDamage(owner, target, heavy, true);
            ChordControlManager.applyStun(owner, target,
                    ChordConfig.thunderclapPalmImpactStunTicks(),
                    ChordConfig.thunderclapPalmStunImmunityTicks());
            if (target.isAlive()) {
                representative = target;
            }
        }
        if (other != null && other.isAlive() && other != target
                && other.level() == level) {
            float collateral = heavy
                    * (float) ChordConfig.thunderclapPalmCollateralMultiplier();
            ChordPipelineEngine.dealEffectDamage(owner, other, collateral, true);
            ChordControlManager.applyStun(owner, other,
                    ChordConfig.thunderclapPalmImpactStunTicks(),
                    ChordConfig.thunderclapPalmStunImmunityTicks());
            if (representative == null && other.isAlive()) {
                representative = other;
            }
        }
        sendPalmImpactFx(level, entry.lastPos, impact, entry.effScale, entry.id);
        playSound(level, impact, SoundEvents.ANVIL_LAND, 0.55F, 1.45F);
        playSound(level, impact, SoundEvents.BELL_BLOCK, 0.55F, 1.65F);
        ChordChainDispatcher.advance(entry.ticket, owner, representative, impact,
                Math.max(1, ChordConfig.thunderclapPalmChainBudget()), entry.baseDamage);
    }

    private static void settleSlapTimeout(SlapFlightEntry entry, ServerPlayer owner,
                                          @Nullable LivingEntity target, Vec3 landing) {
        if (!settleOnce(entry.settled)) {
            return;
        }
        ChordChainDispatcher.advance(entry.ticket, owner,
                target != null && target.isAlive() ? target : null,
                landing, Math.max(1, ChordConfig.thunderclapPalmChainBudget()),
                entry.baseDamage);
    }

    private static void sendPalmImpactFx(ServerLevel level, Vec3 from, Vec3 to,
                                         float scale, int seed) {
        S2CChordFxPacket packet = new S2CChordFxPacket(
                S2CChordFxPacket.FX_PALM_IMPACT,
                from.x, from.y, from.z, to.x, to.y, to.z,
                ChordRelicType.THUNDERCLAP_PALM.primaryColor(),
                ChordRelicType.THUNDERCLAP_PALM.secondaryColor(),
                (byte) ChordRelicType.THUNDERCLAP_PALM.domain().ordinal(), (byte) -1,
                scale, 20, seed);
        ChordNetwork.sendFxNearby(level, from, packet);
    }

    // ------------------------------------------------------------------
    // Tick + sound helper
    // ------------------------------------------------------------------

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        serverTick++;
        MinecraftServer server = event.getServer();
        if (server == null) {
            return;
        }
        tickVortexes(server);
        tickTethers(server);
        tickSlapFlights(server);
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
}

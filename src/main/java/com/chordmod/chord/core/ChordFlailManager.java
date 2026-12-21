package com.chordmod.chord.core;

import com.chordmod.chord.config.ChordConfig;
import com.chordmod.chord.network.ChordNetwork;
import com.chordmod.chord.network.S2CChordCompanionSnapshotPacket;
import com.chordmod.chord.network.S2CChordFxPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * v0.10.0 server-authoritative Star Chain Flail manager.
 *
 * <p>A single active flail head per player follows a 12-block unilateral rope constraint with
 * gravity, radial projection preserving tangential swing velocity, drag-follow when the owner
 * walks away, slack-to-taut "string vibration" FX with cooldown, 10-tick pulse judging, 280t
 * lifetime and a deduplicated active-recall sweep. The flail obeys the weapon-equivalence
 * rule: non-ribbon first slot starts a full chain via {@code triggerFromEmitter}; ribbon first
 * only submits a mark/ribbon request.</p>
 */
public final class ChordFlailManager {
    public static final double MAX_ROPE_LENGTH = 12.0D;
    public static final int MAX_LIFETIME_TICKS = 280;
    public static final int PULSE_INTERVAL_TICKS = 10;
    public static final int TAUT_PULSE_COOLDOWN_TICKS = 10;
    public static final double MAX_TELEPORT_DISTANCE = 32.0D;
    public static final double DEFAULT_GRAVITY = 0.045D;
    public static final double TAUT_EPSILON = 0.05D;
    public static final double HEAD_RADIUS = 0.34D;

    private static final Map<UUID, FlailRig> RIGS = new HashMap<>();
    private static long serverTick = 0L;

    private ChordFlailManager() {
    }

    // ------------------------------------------------------------------
    // Pure physics and contract helpers (unit-testable)
    // ------------------------------------------------------------------

    public static final class RopeStep {
        public final Vec3 position;
        public final Vec3 velocity;
        public final double distance;
        public final boolean taut;
        public final boolean clamped;
        public final double radialClipped;

        public RopeStep(Vec3 position, Vec3 velocity, double distance,
                        boolean taut, boolean clamped, double radialClipped) {
            this.position = position;
            this.velocity = velocity;
            this.distance = distance;
            this.taut = taut;
            this.clamped = clamped;
            this.radialClipped = radialClipped;
        }

        public Vec3 position() { return position; }
        public Vec3 velocity() { return velocity; }
        public double distance() { return distance; }
        public boolean taut() { return taut; }
        public boolean clamped() { return clamped; }
        public double radialClipped() { return radialClipped; }
    }

    /**
     * One physics tick of the flail head: gravity, integration, then unilateral 12-block rope
     * projection. Outward radial velocity is removed so tangential swing survives.
     */
    public static RopeStep stepRope(@Nullable Vec3 head, @Nullable Vec3 velocity,
                                    @Nullable Vec3 hand, double gravity, double maxLength) {
        Vec3 safeHead = head == null ? Vec3.ZERO : head;
        Vec3 safeVel = velocity == null ? Vec3.ZERO : velocity;
        Vec3 safeHand = hand == null ? Vec3.ZERO : hand;
        double limit = Math.max(0.5D, maxLength);
        Vec3 nextVel = safeVel.add(0.0D, -Math.max(0.0D, gravity), 0.0D);
        Vec3 nextPos = safeHead.add(nextVel);
        Vec3 delta = nextPos.subtract(safeHand);
        double distance = delta.length();
        boolean clamped = false;
        boolean taut = false;
        double clipped = 0.0D;
        if (distance > limit) {
            Vec3 direction = delta.scale(1.0D / distance);
            double outward = nextVel.dot(direction);
            if (outward > 0.0D) {
                nextVel = nextVel.subtract(direction.scale(outward));
                clipped = outward;
            }
            nextPos = safeHand.add(direction.scale(limit));
            distance = limit;
            clamped = true;
            taut = true;
        } else {
            taut = distance >= limit - TAUT_EPSILON;
        }
        return new RopeStep(nextPos, nextVel, distance, taut, clamped, clipped);
    }

    public static boolean shouldTautPulse(boolean wasTaut, boolean nowTaut,
                                          long lastPulseTick, long now, int cooldownTicks) {
        if (wasTaut || !nowTaut) {
            return false;
        }
        return lastPulseTick < 0L || now - lastPulseTick >= Math.max(1, cooldownTicks);
    }

    public static boolean shouldTautPulse(boolean wasTaut, boolean nowTaut,
                                          long lastPulseTick, long now) {
        return shouldTautPulse(wasTaut, nowTaut, lastPulseTick, now,
                TAUT_PULSE_COOLDOWN_TICKS);
    }

    public static boolean shouldPulse(long ageTicks) {
        return ageTicks > 0L && ageTicks % PULSE_INTERVAL_TICKS == 0L;
    }

    public static boolean shouldForceEnd(long ageTicks) {
        return ageTicks >= MAX_LIFETIME_TICKS;
    }

    public static boolean exceedsTeleportDistance(@Nullable Vec3 ownerPos,
                                                  @Nullable Vec3 headPos) {
        if (ownerPos == null || headPos == null) {
            return false;
        }
        return ownerPos.distanceToSqr(headPos)
                > MAX_TELEPORT_DISTANCE * MAX_TELEPORT_DISTANCE;
    }

    /** Returns true only the first time a target id enters the current recall sweep. */
    public static boolean dedupeRecallTarget(Set<Integer> seen, int targetId) {
        return seen != null && seen.add(targetId);
    }

    public static int countDedupedRecallHits(Set<Integer> seen, Iterable<Integer> targetIds) {
        if (seen == null || targetIds == null) {
            return 0;
        }
        int hits = 0;
        for (Integer id : targetIds) {
            if (id != null && dedupeRecallTarget(seen, id)) {
                hits++;
            }
        }
        return hits;
    }

    public static boolean canActivate(boolean mainHand, boolean ownerAlive,
                                      boolean holdingFlail) {
        return mainHand && ownerAlive && holdingFlail;
    }

    public static boolean shouldClearForMainHandSwitch(boolean active, boolean holdingFlail) {
        return active && !holdingFlail;
    }

    public static double ropeLength(@Nullable Vec3 head, @Nullable Vec3 hand) {
        if (head == null || hand == null) {
            return 0.0D;
        }
        return head.distanceTo(hand);
    }

    // ------------------------------------------------------------------
    // Lifecycle events
    // ------------------------------------------------------------------

    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        clearAll();
        serverTick = 0L;
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        clearAll();
        serverTick = 0L;
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        serverTick++;
        MinecraftServer server = event.getServer();
        if (server == null || RIGS.isEmpty()) {
            return;
        }
        List<UUID> owners = new ArrayList<>(RIGS.keySet());
        for (UUID ownerId : owners) {
            FlailRig rig = RIGS.get(ownerId);
            if (rig == null) {
                continue;
            }
            ServerPlayer player = server.getPlayerList().getPlayer(ownerId);
            if (player == null || !player.isAlive() || player.isRemoved()
                    || player.hasDisconnected()) {
                clearOwner(ownerId, player);
                if (player == null) {
                    ChordCompanionManager.broadcastDestroyed(server, ownerId,
                            rig.ownerEntityId);
                }
                continue;
            }
            if (!(player.level() instanceof ServerLevel level)) {
                clearOwner(ownerId, player);
                continue;
            }
            ItemStack mainHand = player.getMainHandItem();
            boolean holdingFlail = mainHand.getItem() instanceof ChordFlailItem;
            if (!holdingFlail || mainHand != rig.heldStack) {
                clearOwner(ownerId, player);
                continue;
            }
            if (exceedsTeleportDistance(player.position(), rig.headPos)) {
                clearOwner(ownerId, player);
                continue;
            }
            long age = serverTick - rig.launchTick;
            if (shouldForceEnd(age)) {
                clearOwner(ownerId, player);
                continue;
            }
            Vec3 hand = computeHandAnchor(player);
            double maxLength = Math.max(4.0D, ChordConfig.starChainFlailMaxRopeLength());
            double gravity = Math.max(0.0D, ChordConfig.starChainFlailGravity());
            RopeStep step = stepRope(rig.headPos, rig.velocity, hand, gravity, maxLength);
            step = resolveWorldCollision(level, rig.headPos, step, hand, maxLength);
            rig.prevPos = rig.headPos;
            rig.headPos = step.position;
            rig.velocity = step.velocity;
            rig.handAnchor = hand;
            rig.ageTicks = age;
            if (shouldTautPulse(rig.taut, step.taut, rig.lastTautPulseTick, serverTick,
                    ChordConfig.starChainFlailTautCooldownTicks())) {
                rig.lastTautPulseTick = serverTick;
                rig.tautPulseFlag = true;
                sendTautWave(level, hand, rig.headPos, step.distance);
                playSound(level, hand, SoundEvents.AMETHYST_BLOCK_CHIME, 0.55F, 1.25F);
            } else {
                rig.tautPulseFlag = false;
            }
            rig.taut = step.taut;
            if (shouldPulse(age)) {
                performPulse(player, rig, level);
            }
        }
    }

    // ------------------------------------------------------------------
    // Activation / recall / clearing
    // ------------------------------------------------------------------

    public static boolean toggle(@Nullable ServerPlayer player, @Nullable ItemStack stack) {
        if (player == null || stack == null || !player.isAlive()
                || !(player.level() instanceof ServerLevel)) {
            return false;
        }
        if (player.getMainHandItem() != stack
                || !(stack.getItem() instanceof ChordFlailItem)) {
            return false;
        }
        FlailRig existing = RIGS.get(player.getUUID());
        if (existing != null && existing.heldStack == stack && !exceedsTeleportDistance(player.position(), existing.headPos)) {
            recall(player, existing);
            return true;
        }
        return launch(player, stack);
    }

    private static boolean launch(ServerPlayer player, ItemStack stack) {
        Vec3 hand = computeHandAnchor(player);
        Vec3 look = player.getLookAngle();
        if (look.lengthSqr() < 1.0E-4D) {
            look = new Vec3(0.0D, 0.0D, 1.0D);
        }
        look = look.normalize();
        FlailRig rig = new FlailRig(player.getId(), stack);
        rig.handAnchor = hand;
        Vec3 spawnTarget = hand.add(look.scale(1.25D)).add(0.0D, 0.15D, 0.0D);
        if (player.level() instanceof ServerLevel level) {
            BlockHitResult hit = level.clip(new ClipContext(
                    hand, spawnTarget, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, null));
            if (hit.getType() == HitResult.Type.BLOCK) {
                spawnTarget = hit.getLocation().add(Vec3.atLowerCornerOf(hit.getDirection().getNormal()).scale(HEAD_RADIUS + 0.04D));
            }
        }
        rig.headPos = spawnTarget;
        rig.prevPos = rig.headPos;
        rig.velocity = look.scale(0.75D).add(0.0D, 0.12D, 0.0D);
        rig.launchTick = serverTick;
        rig.lastPulseTick = serverTick;
        rig.lastTautPulseTick = -1L;
        rig.state = 1;
        RIGS.put(player.getUUID(), rig);
        ChordCompanionManager.sendOwnerSnapshot(player, serverTick, true);
        return true;
    }

    private static void recall(ServerPlayer player, FlailRig rig) {
        if (!(player.level() instanceof ServerLevel level)) {
            clearOwner(player.getUUID(), player);
            return;
        }
        Vec3 start = rig.headPos;
        Vec3 hand = computeHandAnchor(player);
        Set<Integer> seen = new HashSet<>();
        List<LivingEntity> sweep = ChordPipelineEngine.findTargetsAlongSegmentForPlayer(
                player, level, start, hand,
                Math.max(0.5D, ChordConfig.starChainFlailSweepRadius()));
        List<LivingEntity> deduped = new ArrayList<>();
        for (LivingEntity target : sweep) {
            if (target != null && target.isAlive()
                    && dedupeRecallTarget(seen, target.getId())) {
                deduped.add(target);
            }
        }
        float baseDamage = ChordPipelineEngine.resolveBaseDamage(player);
        float sweepDamage = baseDamage
                * (float) ChordConfig.starChainFlailDamageMultiplier();
        for (LivingEntity target : deduped) {
            ChordPipelineEngine.dealEffectDamage(player, target, sweepDamage, false);
        }
        LivingEntity primary = deduped.isEmpty() ? null : deduped.get(0);
        if (primary != null) {
            routeWeaponEquivalent(player, start, primary, baseDamage, true);
        }
        sendFx(level, S2CChordFxPacket.FX_FLAIL_RECALL_SWEEP, start, hand,
                ChordRelicType.YOYO_GLOVE.secondaryColor(), 1.0F, 6,
                (int) (serverTick & 0x7FFFFFFFL));
        playSound(level, start, SoundEvents.PLAYER_ATTACK_SWEEP, 0.7F, 1.2F);
        clearOwner(player.getUUID(), player);
    }

    private static void performPulse(ServerPlayer player, FlailRig rig, ServerLevel level) {
        double radius = Math.max(0.5D, ChordConfig.starChainFlailSweepRadius());
        Vec3 center = rig.headPos;
        AABB box = new AABB(center.x - radius, center.y - radius, center.z - radius,
                center.x + radius, center.y + radius, center.z + radius);
        LivingEntity primary = null;
        double best = Double.MAX_VALUE;
        for (LivingEntity candidate : level.getEntitiesOfClass(LivingEntity.class, box,
                e -> ChordPipelineEngine.isValidTargetForPlayer(player, e))) {
            double distance = candidate.getBoundingBox().getCenter().distanceToSqr(center);
            if (distance <= radius * radius && distance < best) {
                best = distance;
                primary = candidate;
            }
        }
        rig.lastPulseTick = serverTick;
        if (primary == null) {
            return;
        }
        rig.targetId = primary.getId();
        float baseDamage = ChordPipelineEngine.resolveBaseDamage(player);
        routeWeaponEquivalent(player, center, primary, baseDamage, false);
    }

    private static void routeWeaponEquivalent(ServerPlayer player, Vec3 emitterPos,
                                              LivingEntity target, float baseDamage,
                                              boolean recallSweep) {
        if (player == null || target == null || emitterPos == null) {
            return;
        }
        List<ChordRelicType> chain = ChordCuriosHelper.getOrderedChordChain(player);
        ChordRelicType first = ChordPipelineEngine.effectiveFirstRelic(chain,
                ChordConfig::isRelicEnabled);
        if (first == ChordRelicType.PRISM_RIBBON) {
            // Proxy mode: the flail only submits a request / mark to the single ribbon.
            ChordCompanionManager.requestRibbonStrike(player, emitterPos, target, serverTick);
            return;
        }
        ChordPipelineEngine.triggerFromEmitter(player, emitterPos, target, baseDamage);
    }

    public static void clearOwner(@Nullable UUID ownerId, @Nullable ServerPlayer player) {
        if (ownerId == null) {
            return;
        }
        FlailRig removed = RIGS.remove(ownerId);
        if (removed == null) {
            return;
        }
        if (player != null) {
            if (player.getServer() != null && !ChordCompanionManager.hasRig(ownerId)) {
                ChordCompanionManager.broadcastDestroyed(player.getServer(), ownerId, player.getId());
            } else {
                ChordCompanionManager.sendOwnerSnapshot(player, serverTick, true);
            }
        }
    }

    private static void clearAll() {
        RIGS.clear();
    }

    public static synchronized void clearRuntimeState() {
        clearAll();
        serverTick = 0L;
    }

    // ------------------------------------------------------------------
    // Snapshot / query helpers
    // ------------------------------------------------------------------

    public static boolean isActive(@Nullable UUID ownerId) {
        return ownerId != null && RIGS.containsKey(ownerId);
    }

    public static int activeCountForTest() {
        return RIGS.size();
    }

    @Nullable
    public static FlailRigState inspectForTest(@Nullable UUID ownerId) {
        FlailRig rig = ownerId == null ? null : RIGS.get(ownerId);
        if (rig == null) {
            return null;
        }
        return new FlailRigState(rig.headPos, rig.velocity, rig.handAnchor,
                rig.launchTick, rig.ageTicks, rig.taut, rig.tautPulseFlag, rig.targetId);
    }

    public static final class FlailRigState {
        public final Vec3 headPos;
        public final Vec3 velocity;
        public final Vec3 handAnchor;
        public final long launchTick;
        public final long ageTicks;
        public final boolean taut;
        public final boolean tautPulse;
        public final int targetId;

        FlailRigState(Vec3 headPos, Vec3 velocity, Vec3 handAnchor, long launchTick,
                      long ageTicks, boolean taut, boolean tautPulse, int targetId) {
            this.headPos = headPos;
            this.velocity = velocity;
            this.handAnchor = handAnchor;
            this.launchTick = launchTick;
            this.ageTicks = ageTicks;
            this.taut = taut;
            this.tautPulse = tautPulse;
            this.targetId = targetId;
        }
    }

    public static S2CChordCompanionSnapshotPacket.FlailState snapshotFor(
            @Nullable ServerPlayer owner, long now) {
        if (owner == null) {
            return S2CChordCompanionSnapshotPacket.FlailState.empty();
        }
        FlailRig rig = RIGS.get(owner.getUUID());
        if (rig == null) {
            return S2CChordCompanionSnapshotPacket.FlailState.empty();
        }
        double length = ropeLength(rig.headPos, rig.handAnchor);
        return new S2CChordCompanionSnapshotPacket.FlailState(true,
                (float) rig.headPos.x, (float) rig.headPos.y, (float) rig.headPos.z,
                (float) rig.velocity.x, (float) rig.velocity.y, (float) rig.velocity.z,
                (byte) rig.state, (float) length, rig.tautPulseFlag,
                (int) Math.max(0L, now - rig.launchTick), rig.targetId);
    }

    private static RopeStep resolveWorldCollision(ServerLevel level, Vec3 prevPos,
                                                  RopeStep step, Vec3 hand, double maxLength) {
        Vec3 pos = prevPos;
        Vec3 vel = step.velocity;
        Vec3 delta = step.position.subtract(prevPos);

        // Continuous raycast guard against tunneling through thin walls or floors at high speed.
        if (delta.lengthSqr() > 1.0E-6D) {
            BlockHitResult clip = level.clip(new ClipContext(
                    prevPos, step.position, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, null));
            if (clip.getType() == HitResult.Type.BLOCK) {
                Vec3 normal = Vec3.atLowerCornerOf(clip.getDirection().getNormal());
                Vec3 safeHit = clip.getLocation().add(normal.scale(HEAD_RADIUS + 0.02D));
                delta = safeHit.subtract(prevPos);
                double into = vel.dot(normal);
                if (into < 0.0D) {
                    vel = vel.subtract(normal.scale(into * 1.22D));
                }
            }
        }

        // Axis-separated AABB resolution so the flail head rests cleanly on ground and slides along walls.
        boolean grounded = false;
        Vec3 tryY = new Vec3(pos.x, pos.y + delta.y, pos.z);
        if (isBoxFree(level, tryY, HEAD_RADIUS)) {
            pos = tryY;
        } else {
            if (delta.y < 0.0D) {
                grounded = true;
                double floorY = findFreeVertical(level, pos.x, pos.y, tryY.y, pos.z, HEAD_RADIUS);
                pos = new Vec3(pos.x, floorY, pos.z);
                vel = new Vec3(vel.x * 0.84D, vel.y < -0.18D ? -vel.y * 0.22D : 0.0D, vel.z * 0.84D);
            } else {
                vel = new Vec3(vel.x, vel.y > 0.0D ? -vel.y * 0.2D : 0.0D, vel.z);
            }
        }

        Vec3 tryX = new Vec3(pos.x + delta.x, pos.y, pos.z);
        if (isBoxFree(level, tryX, HEAD_RADIUS)) {
            pos = tryX;
        } else {
            // Allow gentle 1-block step-up when being dragged across terrain.
            Vec3 stepUpX = new Vec3(pos.x + delta.x, pos.y + 0.65D, pos.z);
            if (grounded && isBoxFree(level, stepUpX, HEAD_RADIUS)
                    && stepUpX.distanceToSqr(hand) <= maxLength * maxLength) {
                pos = stepUpX;
            } else {
                vel = new Vec3(-vel.x * 0.25D, vel.y, vel.z);
            }
        }

        Vec3 tryZ = new Vec3(pos.x, pos.y, pos.z + delta.z);
        if (isBoxFree(level, tryZ, HEAD_RADIUS)) {
            pos = tryZ;
        } else {
            Vec3 stepUpZ = new Vec3(pos.x, pos.y + 0.65D, pos.z + delta.z);
            if (grounded && isBoxFree(level, stepUpZ, HEAD_RADIUS)
                    && stepUpZ.distanceToSqr(hand) <= maxLength * maxLength) {
                pos = stepUpZ;
            } else {
                vel = new Vec3(vel.x, vel.y, -vel.z * 0.25D);
            }
        }

        // If the head somehow started embedded inside a block, lift it upward to safety.
        if (!isBoxFree(level, pos, HEAD_RADIUS)) {
            for (int i = 1; i <= 6; i++) {
                Vec3 lifted = pos.add(0.0D, i * 0.25D, 0.0D);
                if (isBoxFree(level, lifted, HEAD_RADIUS)) {
                    pos = lifted;
                    vel = new Vec3(vel.x * 0.7D, Math.max(0.0D, vel.y), vel.z * 0.7D);
                    break;
                }
            }
        }

        // Re-enforce unilateral rope length after block resolution without pushing into blocks.
        Vec3 fromHand = pos.subtract(hand);
        double dist = fromHand.length();
        boolean clamped = step.clamped;
        boolean taut = step.taut;
        double clipped = step.radialClipped;
        if (dist > maxLength) {
            Vec3 dir = fromHand.scale(1.0D / dist);
            Vec3 pulled = hand.add(dir.scale(maxLength));
            if (isBoxFree(level, pulled, HEAD_RADIUS)) {
                pos = pulled;
                dist = maxLength;
            } else {
                // Pull slightly upward to glide over edges while being dragged.
                Vec3 pulledUp = pulled.add(0.0D, 0.6D, 0.0D);
                if (isBoxFree(level, pulledUp, HEAD_RADIUS)) {
                    pos = pulledUp;
                    dist = pos.distanceTo(hand);
                }
            }
            double outward = vel.dot(dir);
            if (outward > 0.0D) {
                vel = vel.subtract(dir.scale(outward));
                clipped = Math.max(clipped, outward);
            }
            clamped = true;
            taut = true;
        } else {
            taut = dist >= maxLength - TAUT_EPSILON;
        }
        return new RopeStep(pos, vel, dist, taut, clamped, clipped);
    }

    private static boolean isBoxFree(ServerLevel level, Vec3 center, double radius) {
        AABB box = new AABB(
                center.x - radius, center.y - radius, center.z - radius,
                center.x + radius, center.y + radius, center.z + radius);
        return level.noCollision(box);
    }

    private static double findFreeVertical(ServerLevel level, double x, double safeY,
                                           double blockedY, double z, double radius) {
        double lo = blockedY;
        double hi = safeY;
        for (int i = 0; i < 6; i++) {
            double mid = (lo + hi) * 0.5D;
            if (isBoxFree(level, new Vec3(x, mid, z), radius)) {
                hi = mid;
            } else {
                lo = mid;
            }
        }
        return hi;
    }

    private static Vec3 computeHandAnchor(ServerPlayer player) {
        Vec3 look = player.getLookAngle();
        Vec3 right = new Vec3(-look.z, 0.0D, look.x);
        if (right.lengthSqr() < 1.0E-4D) {
            right = new Vec3(1.0D, 0.0D, 0.0D);
        }
        return player.getEyePosition()
                .add(right.normalize().scale(0.32D))
                .add(look.scale(0.45D))
                .add(0.0D, -0.22D, 0.0D);
    }

    private static void sendTautWave(ServerLevel level, Vec3 hand, Vec3 head, double length) {
        sendFx(level, S2CChordFxPacket.FX_FLAIL_TAUT_WAVE, hand, head,
                ChordRelicType.YOYO_GLOVE.primaryColor(), 1.0F, 8,
                (int) Math.min(Integer.MAX_VALUE, Math.round(length * 16.0D)));
    }

    private static void sendFx(ServerLevel level, byte fxType, Vec3 from, Vec3 to,
                               int primaryColor, float scale, int durationTicks, int seed) {
        if (level == null || from == null || to == null) {
            return;
        }
        S2CChordFxPacket packet = new S2CChordFxPacket(fxType,
                from.x, from.y, from.z, to.x, to.y, to.z,
                primaryColor, ChordRelicType.PRISM_RIBBON.secondaryColor(),
                (byte) ChordRelicType.YOYO_GLOVE.domain().ordinal(), (byte) -1,
                scale, durationTicks, seed);
        ChordNetwork.sendFxNearby(level, from, packet);
    }

    private static void playSound(ServerLevel level, Vec3 pos,
                                  net.minecraft.sounds.SoundEvent sound,
                                  float volume, float pitch) {
        if (level == null || pos == null || sound == null) {
            return;
        }
        level.playSound(null, pos.x, pos.y, pos.z, sound, SoundSource.PLAYERS, volume, pitch);
    }

    private static final class FlailRig {
        final int ownerEntityId;
        final ItemStack heldStack;
        Vec3 headPos = Vec3.ZERO;
        Vec3 prevPos = Vec3.ZERO;
        Vec3 velocity = Vec3.ZERO;
        Vec3 handAnchor = Vec3.ZERO;
        long launchTick;
        long ageTicks;
        long lastPulseTick = -1L;
        long lastTautPulseTick = -1L;
        boolean taut = false;
        boolean tautPulseFlag = false;
        int state = 0;
        int targetId = -1;

        FlailRig(int ownerEntityId, ItemStack heldStack) {
            this.ownerEntityId = ownerEntityId;
            this.heldStack = heldStack;
        }
    }
}

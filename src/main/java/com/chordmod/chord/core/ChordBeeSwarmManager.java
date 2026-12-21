package com.chordmod.chord.core;

import com.chordmod.chord.config.ChordConfig;
import com.chordmod.chord.network.ChordNetwork;
import com.chordmod.chord.network.S2CChordBeeSwarmPacket;
import com.chordmod.chord.network.S2CChordFxPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * v0.7.0 lightweight bee swarm manager for Nectar Sting (酿针) and Fury Hive (怒巢).
 *
 * <p>Bees are pure logical tracking units; no real {@code Bee} entity is ever spawned.
 * Splitting into angry red-eyed bees is strictly limited to a normal ({@code angry == false})
 * bee dying from an <b>effective hostile sting</b> while its owner wears Fury Hive. Timeout,
 * clear, unequip, logout and server-stop removals never split, angry bees never split again,
 * and the per-owner hard cap (default 18) is always respected.</p>
 */
public final class ChordBeeSwarmManager {
    public enum RemovalReason {
        EFFECTIVE_STING,
        TIMEOUT,
        CLEANUP,
        UNEQUIP,
        OWNER_OFFLINE,
        SERVER_STOP
    }

    private static final int SNAPSHOT_INTERVAL_TICKS = 2;
    private static final double BEE_BASE_SPEED = 0.55D;
    private static final double BEE_ORBIT_SPEED = 0.38D;
    private static final double BEE_SEARCH_RADIUS = 16.0D;
    private static final double BEE_SNAPSHOT_RADIUS = 64.0D;

    private static final Map<Integer, BeeUnit> BEES = new LinkedHashMap<>();
    private static final Map<UUID, Long> HIVE_SPAWN_TIMERS = new HashMap<>();
    private static final Set<UUID> LAST_SENT_NON_EMPTY = new HashSet<>();
    private static long serverTick = 0L;
    private static int nextBeeId = 1;

    private ChordBeeSwarmManager() {
    }

    // ------------------------------------------------------------------
    // Pure safety helpers (unit-testable)
    // ------------------------------------------------------------------

    public static boolean shouldPassiveHiveSpawn(@Nullable List<ChordRelicType> chain) {
        return chain != null && !chain.isEmpty()
                && chain.get(0) == ChordRelicType.FURY_HIVE
                && ChordConfig.isRelicEnabled(ChordRelicType.FURY_HIVE);
    }

    /**
     * Resolves the strictly unidirectional downstream chain for angry bees spawned by Fury Hive.
     * Never jumps backward to an earlier Fury Hive slot in the player's full equipment chain.
     */
    public static List<ChordRelicType> resolveSplitDownstream(
            @Nullable List<ChordRelicType> parentDownstream) {
        if (parentDownstream == null || parentDownstream.isEmpty()) {
            return List.of();
        }
        int relHive = firstIndexOf(parentDownstream, ChordRelicType.FURY_HIVE);
        if (relHive >= 0) {
            return relHive + 1 < parentDownstream.size()
                    ? List.copyOf(parentDownstream.subList(relHive + 1, parentDownstream.size()))
                    : List.of();
        }
        return List.copyOf(parentDownstream);
    }

    private static int firstIndexOf(@Nullable List<ChordRelicType> chain, ChordRelicType relic) {
        if (chain == null || relic == null) {
            return -1;
        }
        for (int i = 0; i < chain.size(); i++) {
            if (chain.get(i) == relic) {
                return i;
            }
        }
        return -1;
    }

    public static boolean shouldSplitOnRemoval(RemovalReason reason, boolean angry,
                                               boolean ownerHasFuryHive) {
        return reason == RemovalReason.EFFECTIVE_STING && !angry && ownerHasFuryHive;
    }

    public static int computeSplitCount(boolean angry, RemovalReason reason,
                                        boolean ownerHasFuryHive, int currentBees, int maxBees,
                                        int requestedSplit) {
        if (!shouldSplitOnRemoval(reason, angry, ownerHasFuryHive)) {
            return 0;
        }
        int room = Math.max(0, maxBees - Math.max(0, currentBees));
        return Math.min(Math.max(0, requestedSplit), room);
    }

    public static int computeSplitCount(boolean angry, RemovalReason reason,
                                        boolean ownerHasFuryHive, int currentBees, int maxBees) {
        return computeSplitCount(angry, reason, ownerHasFuryHive, currentBees, maxBees, 2);
    }

    public static int clampSpawnCount(int requested, int currentBees, int maxBees) {
        int room = Math.max(0, maxBees - Math.max(0, currentBees));
        return Math.min(Math.max(0, requested), room);
    }

    // ------------------------------------------------------------------
    // Lifecycle events
    // ------------------------------------------------------------------

    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        BEES.clear();
        HIVE_SPAWN_TIMERS.clear();
        LAST_SENT_NON_EMPTY.clear();
        serverTick = 0L;
        nextBeeId = 1;
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        clearAll(RemovalReason.SERVER_STOP);
    }

    @SubscribeEvent
    public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer) {
            clearOwner(event.getEntity().getUUID(), RemovalReason.OWNER_OFFLINE);
        }
    }

    @SubscribeEvent
    public static void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer) {
            clearOwner(event.getEntity().getUUID(), RemovalReason.CLEANUP);
        }
    }

    @SubscribeEvent
    public static void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer) {
            clearOwner(event.getEntity().getUUID(), RemovalReason.CLEANUP);
        }
    }

    @SubscribeEvent
    public static void onLivingDeath(LivingDeathEvent event) {
        if (event != null && event.getEntity() instanceof ServerPlayer player) {
            clearOwner(player.getUUID(), RemovalReason.CLEANUP);
        }
    }

    // ------------------------------------------------------------------
    // Server tick: movement, stinging, hive spawning, snapshot sync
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
        List<ServerPlayer> players = server.getPlayerList().getPlayers();
        Map<UUID, List<ChordRelicType>> chains = new HashMap<>();
        for (ServerPlayer player : players) {
            if (player != null) {
                chains.put(player.getUUID(), ChordCuriosHelper.getOrderedChordChain(player));
            }
        }

        tickPassiveHiveSpawn(players, chains);
        tickBees(server, chains);
        if (serverTick % SNAPSHOT_INTERVAL_TICKS == 0L) {
            sendSnapshots(server, players);
        }
    }

    private static void tickPassiveHiveSpawn(List<ServerPlayer> players,
                                             Map<UUID, List<ChordRelicType>> chains) {
        for (ServerPlayer player : players) {
            if (player == null || !player.isAlive() || player.isSpectator()) {
                continue;
            }
            List<ChordRelicType> chain = chains.getOrDefault(player.getUUID(), List.of());
            // Only slot 0 (primary position) enables passive yellow-bee replenishment;
            // trailing Fury Hive slots disable auto-spawn and keep only the hive retaliation split.
            if (!shouldPassiveHiveSpawn(chain)) {
                HIVE_SPAWN_TIMERS.remove(player.getUUID());
                continue;
            }
            int interval = Math.max(10, ChordConfig.furyHiveSpawnIntervalTicks());
            Long timer = HIVE_SPAWN_TIMERS.get(player.getUUID());
            if (timer == null) {
                HIVE_SPAWN_TIMERS.put(player.getUUID(), serverTick + interval);
                continue;
            }
            if (serverTick < timer) {
                continue;
            }
            HIVE_SPAWN_TIMERS.put(player.getUUID(), serverTick + interval);
            int max = Math.min(18, Math.max(1, ChordConfig.beeSwarmMaxPerPlayer()));
            if (countBees(player.getUUID()) >= max) {
                continue;
            }
            float baseDamage = ChordPipelineEngine.resolveBaseDamage(player);
            ChordChainTicket ticket = ChordChainDispatcher.issueRootFromSlot(player, chain, 0,
                    Math.max(4, ChordConfig.beeSwarmChainBudget()
                            * (1 + ChordConfig.furyHiveSplitCount())), 1.0F,
                    (float) ChordConfig.nectarStingChainMultiplier(), baseDamage,
                    1.0F, 1.0F, ChordRelicType.FURY_HIVE.primaryColor(),
                    ChordRelicType.FURY_HIVE.domain().ordinal(), true, true, false);
            Vec3 pos = player.position().add(
                    (player.getRandom().nextDouble() - 0.5D) * 1.6D,
                    1.1D + player.getRandom().nextDouble() * 0.7D,
                    (player.getRandom().nextDouble() - 0.5D) * 1.6D);
            spawnBee(player, pos, false, ticket, ChordRelicType.FURY_HIVE);
        }
    }

    private static void tickBees(MinecraftServer server, Map<UUID, List<ChordRelicType>> chains) {
        if (BEES.isEmpty()) {
            return;
        }
        List<BeeUnit> snapshot = new ArrayList<>(BEES.values());
        for (BeeUnit bee : snapshot) {
            if (bee == null || !BEES.containsKey(bee.id)) {
                continue;
            }
            ServerPlayer owner = server.getPlayerList().getPlayer(bee.ownerId);
            if (owner == null) {
                removeBee(bee, RemovalReason.OWNER_OFFLINE, null, null, bee.pos);
                continue;
            }
            if (!owner.isAlive() || owner.isSpectator()) {
                removeBee(bee, RemovalReason.CLEANUP, owner, null, bee.pos);
                continue;
            }
            if (!(owner.level() instanceof ServerLevel level)) {
                removeBee(bee, RemovalReason.CLEANUP, owner, null, bee.pos);
                continue;
            }
            if (!level.dimension().equals(bee.dimension)) {
                removeBee(bee, RemovalReason.CLEANUP, owner, level, bee.pos);
                continue;
            }
            List<ChordRelicType> chain = chains.getOrDefault(owner.getUUID(), List.of());
            if (!ChordChainDispatcher.validateSource(bee.ticket, chain, ChordConfig::isRelicEnabled)) {
                removeBee(bee, RemovalReason.UNEQUIP, owner, level, bee.pos);
                continue;
            }
            if (--bee.lifeTicks <= 0) {
                removeBee(bee, RemovalReason.TIMEOUT, owner, level, bee.pos);
                continue;
            }
            LivingEntity target = ChordPipelineEngine.findNearestHostileTarget(
                    owner, bee.pos, BEE_SEARCH_RADIUS);
            if (target != null && target.isAlive()) {
                Vec3 targetCenter = target.getBoundingBox().getCenter();
                Vec3 delta = targetCenter.subtract(bee.pos);
                double distance = delta.length();
                double stingRadius = Math.max(0.3D, ChordConfig.beeSwarmStingRadius());
                if (distance <= stingRadius) {
                    performSting(bee, owner, level, target, targetCenter);
                    continue;
                }
                double speed = BEE_BASE_SPEED * (bee.angry
                        ? Math.max(1.0D, ChordConfig.furyHiveAngrySpeedMultiplier()) : 1.0D);
                Vec3 dir = distance > 1.0E-4D ? delta.scale(1.0D / distance)
                        : new Vec3(0.0D, -1.0D, 0.0D);
                bee.vel = dir.scale(speed);
                bee.pos = bee.pos.add(bee.vel);
                updateOrientation(bee, dir);
                if (bee.pos.distanceToSqr(owner.position()) > 48.0D * 48.0D) {
                    removeBee(bee, RemovalReason.CLEANUP, owner, level, bee.pos);
                }
            } else {
                tickOrbit(bee, owner);
            }
        }
    }

    private static void tickOrbit(BeeUnit bee, ServerPlayer owner) {
        double orbitRadius = Math.max(0.5D, ChordConfig.beeSwarmOrbitRadius());
        double angle = serverTick * 0.12D + bee.id * 1.7D;
        Vec3 desired = owner.position().add(
                Math.cos(angle) * orbitRadius,
                1.3D + Math.sin(angle * 2.0D) * 0.35D + bee.orbitHeight,
                Math.sin(angle) * orbitRadius);
        Vec3 delta = desired.subtract(bee.pos);
        double distance = delta.length();
        if (distance > 1.0E-4D) {
            Vec3 dir = delta.scale(1.0D / distance);
            double step = Math.min(BEE_ORBIT_SPEED, distance);
            Vec3 move = dir.scale(step);
            bee.vel = move;
            bee.pos = bee.pos.add(move);
            updateOrientation(bee, dir);
        } else {
            bee.vel = Vec3.ZERO;
        }
    }

    private static void updateOrientation(BeeUnit bee, Vec3 dir) {
        if (dir == null || dir.lengthSqr() < 1.0E-6D) {
            return;
        }
        Vec3 normalized = dir.normalize();
        bee.yaw = (float) (Math.toDegrees(Math.atan2(normalized.z, normalized.x)) - 90.0D);
        bee.pitch = (float) (-Math.toDegrees(Math.asin(
                Math.max(-1.0D, Math.min(1.0D, normalized.y)))));
    }

    private static void performSting(BeeUnit bee, ServerPlayer owner, ServerLevel level,
                                     LivingEntity target, Vec3 targetCenter) {
        if (!ChordChainDispatcher.live(bee.ticket, owner) || owner.level() != level
                || target.level() != level) {
            removeBee(bee, RemovalReason.CLEANUP, owner, level, bee.pos);
            return;
        }
        float damage = bee.ticket.baseDamage() * (float) ChordConfig.nectarStingBeeDamageMultiplier()
                * bee.ticket.scale() * (bee.angry
                ? (float) ChordConfig.furyHiveAngryDamageMultiplier() : 1.0F);
        boolean dealt = ChordPipelineEngine.dealEffectDamage(owner, target, damage, true);
        if (!dealt) {
            removeBee(bee, RemovalReason.CLEANUP, owner, level, bee.pos);
            return;
        }
        int poisonTicks = Math.max(0, ChordConfig.nectarStingPoisonTicks());
        if (target.isAlive() && poisonTicks > 0) {
            target.addEffect(new MobEffectInstance(MobEffects.POISON, poisonTicks, 0), owner);
        }
        int seed = ((bee.angry ? 1 : 0) << 16) | (level.random.nextInt() & 0xFFFF);
        ChordRelicType source = bee.angry ? ChordRelicType.FURY_HIVE : ChordRelicType.NECTAR_STING;
        S2CChordFxPacket packet = new S2CChordFxPacket(
                S2CChordFxPacket.FX_BEE_SWARM_STING,
                bee.pos.x, bee.pos.y, bee.pos.z,
                targetCenter.x, targetCenter.y, targetCenter.z,
                source.primaryColor(), source.secondaryColor(),
                (byte) source.domain().ordinal(), (byte) -1,
                bee.ticket.scale(), 10, seed);
        ChordNetwork.sendFxNearby(level, bee.pos, packet);
        playSound(level, targetCenter, SoundEvents.BEE_STING, 0.55F, bee.angry ? 0.8F : 1.2F);

        ChordChainDispatcher.advance(bee.ticket, owner,
                target.isAlive() ? target : null, targetCenter,
                Math.max(2, ChordConfig.beeSwarmChainBudget()), bee.ticket.baseDamage());
        Vec3 deathPos = bee.pos;
        removeBee(bee, RemovalReason.EFFECTIVE_STING, owner, level, deathPos);
    }

    private static void removeBee(BeeUnit bee, RemovalReason reason,
                                  @Nullable ServerPlayer owner, @Nullable ServerLevel level,
                                  Vec3 deathPos) {
        if (bee == null) {
            return;
        }
        BeeUnit removed = BEES.remove(bee.id);
        if (removed == null || removed != bee) {
            return;
        }
        List<ChordRelicType> chain = owner != null
                ? ChordCuriosHelper.getOrderedChordChain(owner) : List.of();
        boolean ownerHasFuryHive = owner != null && owner.isAlive()
                && chain.contains(ChordRelicType.FURY_HIVE)
                && ChordConfig.isRelicEnabled(ChordRelicType.FURY_HIVE);
        int max = Math.min(18, Math.max(1, ChordConfig.beeSwarmMaxPerPlayer()));
        int current = countBees(bee.ownerId);
        int requestedSplit = Math.max(1, ChordConfig.furyHiveSplitCount());
        int split = computeSplitCount(bee.angry, reason, ownerHasFuryHive, current, max, requestedSplit);
        if (split <= 0 || level == null || owner == null) {
            return;
        }
        // Angry reinforcement bees burst straight out from the owner's hive on their back/chest.
        Vec3 ownerBurstPos = owner.position().add(0.0D, owner.getBbHeight() * 0.62D, 0.0D);
        Vec3 toThreat = deathPos != null ? deathPos.subtract(ownerBurstPos) : Vec3.ZERO;
        Vec3 flatForward = new Vec3(toThreat.x, 0.0D, toThreat.z);
        if (flatForward.lengthSqr() < 1.0E-4D) {
            Vec3 look = owner.getLookAngle();
            flatForward = new Vec3(look.x, 0.0D, look.z);
        }
        flatForward = flatForward.lengthSqr() > 1.0E-4D ? flatForward.normalize() : new Vec3(0.0D, 0.0D, 1.0D);
        Vec3 sideAxis = new Vec3(-flatForward.z, 0.0D, flatForward.x);
        if (owner.level() != level || !ChordChainDispatcher.live(bee.ticket, owner)) return;
        ChordChainTicket angryTicket = bee.ticket.advancePast(ChordRelicType.FURY_HIVE,
                bee.ticket.maxBranchBudget(), bee.ticket.scale(), bee.ticket.procMult(),
                false, false, false);
        if (angryTicket.nextIndex() == bee.ticket.nextIndex()
                && bee.sourceRelic != ChordRelicType.FURY_HIVE) return;
        if (!ChordChainDispatcher.validateSource(angryTicket, chain, ChordConfig::isRelicEnabled)) return;

        S2CChordFxPacket packet = new S2CChordFxPacket(
                S2CChordFxPacket.FX_FURY_HIVE_BURST,
                ownerBurstPos.x, ownerBurstPos.y, ownerBurstPos.z,
                ownerBurstPos.x, ownerBurstPos.y, ownerBurstPos.z,
                ChordRelicType.FURY_HIVE.primaryColor(),
                ChordRelicType.FURY_HIVE.secondaryColor(),
                (byte) ChordRelicType.FURY_HIVE.domain().ordinal(), (byte) -1,
                bee.ticket != null ? bee.ticket.scale() : 1.0F, 12, level.random.nextInt());
        ChordNetwork.sendFxNearby(level, ownerBurstPos, packet);
        playSound(level, ownerBurstPos, SoundEvents.BEE_LOOP_AGGRESSIVE, 0.55F, 1.4F);
        for (int i = 0; i < split && i < 4; i++) {
            double sideSign = (i % 2 == 0) ? 1.0D : -1.0D;
            double spread = 0.58D + (i / 2) * 0.28D;
            Vec3 spawnPos = ownerBurstPos
                    .add(sideAxis.scale(sideSign * spread))
                    .add(flatForward.scale(0.32D))
                    .add(0.0D, 0.12D + level.random.nextDouble() * 0.25D, 0.0D);
            BeeUnit angryBee = spawnBee(owner, spawnPos, true, angryTicket,
                    ChordRelicType.FURY_HIVE);
            if (angryBee != null) {
                Vec3 launchDir = toThreat.lengthSqr() > 1.0E-4D ? toThreat : flatForward;
                updateOrientation(angryBee, launchDir);
            }
        }
    }

    private static void sendSnapshots(MinecraftServer server, List<ServerPlayer> players) {
        for (ServerPlayer viewer : players) {
            if (viewer == null) {
                continue;
            }
            List<S2CChordBeeSwarmPacket.BeeSnapshot> snapshots = new ArrayList<>();
            Vec3 viewerPos = viewer.position();
            for (BeeUnit bee : BEES.values()) {
                if (bee == null) {
                    continue;
                }
                if (bee.dimension != null && !viewer.level().dimension().equals(bee.dimension)) {
                    continue;
                }
                if (bee.pos.distanceToSqr(viewerPos) > BEE_SNAPSHOT_RADIUS * BEE_SNAPSHOT_RADIUS) {
                    continue;
                }
                snapshots.add(new S2CChordBeeSwarmPacket.BeeSnapshot(
                        bee.id, (float) bee.pos.x, (float) bee.pos.y, (float) bee.pos.z,
                        bee.yaw, bee.pitch, bee.angry));
                if (snapshots.size() >= S2CChordBeeSwarmPacket.MAX_BEES) {
                    break;
                }
            }
            if (!snapshots.isEmpty()) {
                ChordNetwork.sendToPlayer(viewer, new S2CChordBeeSwarmPacket(snapshots));
                LAST_SENT_NON_EMPTY.add(viewer.getUUID());
            } else if (LAST_SENT_NON_EMPTY.remove(viewer.getUUID())) {
                ChordNetwork.sendToPlayer(viewer, S2CChordBeeSwarmPacket.empty());
            }
        }
    }

    // ------------------------------------------------------------------
    // Spawning entry points used by the pipeline
    // ------------------------------------------------------------------

    public static void spawnNectarStingBees(ServerPlayer owner, @Nullable ChordChainTicket ticket) {
        if (!ChordChainDispatcher.live(ticket, owner)
                || ticket.chainSnapshot().get(ticket.sourceIndex()) != ChordRelicType.NECTAR_STING
                || !(owner.level() instanceof ServerLevel)) {
            return;
        }
        int requested = Math.max(1, ChordConfig.nectarStingBeeCount());
        int max = Math.min(18, Math.max(1, ChordConfig.beeSwarmMaxPerPlayer()));
        int toSpawn = clampSpawnCount(requested, countBees(owner.getUUID()), max);
        for (int i = 0; i < toSpawn; i++) {
            double angle = (i * 2.0D * Math.PI / Math.max(1, toSpawn)) + owner.getRandom().nextDouble();
            Vec3 pos = owner.position().add(Math.cos(angle) * 1.25D,
                    1.25D + owner.getRandom().nextDouble() * 0.5D,
                    Math.sin(angle) * 1.25D);
            spawnBee(owner, pos, false, ticket, ChordRelicType.NECTAR_STING);
        }
        if (toSpawn > 0 && owner.level() instanceof ServerLevel level) {
            playSound(level, owner.position().add(0.0D, 1.2D, 0.0D),
                    SoundEvents.BEE_LOOP, 0.38F, 1.35F);
        }
    }

    @Nullable
    private static BeeUnit spawnBee(ServerPlayer owner, Vec3 pos, boolean angry,
                                    @Nullable ChordChainTicket ticket,
                                    ChordRelicType sourceRelic) {
        if (owner == null || ticket == null || !(owner.level() instanceof ServerLevel level)) {
            return null;
        }
        int max = Math.min(18, Math.max(1, ChordConfig.beeSwarmMaxPerPlayer()));
        if (countBees(owner.getUUID()) >= max) {
            return null;
        }
        int life = Math.max(20, ChordConfig.nectarStingLifespanTicks());
        BeeUnit unit = new BeeUnit(nextBeeId++, owner.getUUID(), pos, angry, life,
                ticket, sourceRelic, level.dimension(),
                0.25D + level.random.nextDouble() * 0.5D);
        BEES.put(unit.id, unit);
        return unit;
    }

    public static int countBees(UUID ownerId) {
        if (ownerId == null) {
            return 0;
        }
        int count = 0;
        for (BeeUnit bee : BEES.values()) {
            if (bee != null && ownerId.equals(bee.ownerId)) {
                count++;
            }
        }
        return count;
    }

    public static int activeBeeCount() {
        return BEES.size();
    }

    public static void clearOwner(UUID ownerId, RemovalReason reason) {
        if (ownerId == null) {
            return;
        }
        List<BeeUnit> snapshot = new ArrayList<>(BEES.values());
        for (BeeUnit bee : snapshot) {
            if (bee != null && ownerId.equals(bee.ownerId)) {
                // Clearing is never an effective sting death, so this cannot split.
                BEES.remove(bee.id);
            }
        }
        HIVE_SPAWN_TIMERS.remove(ownerId);
    }

    private static void clearAll(RemovalReason reason) {
        BEES.clear();
        HIVE_SPAWN_TIMERS.clear();
        LAST_SENT_NON_EMPTY.clear();
    }

    private static void playSound(ServerLevel level, Vec3 pos, net.minecraft.sounds.SoundEvent sound,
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
    // Lightweight bee unit
    // ------------------------------------------------------------------

    private static final class BeeUnit {
        final int id;
        final UUID ownerId;
        Vec3 pos;
        Vec3 vel = Vec3.ZERO;
        float yaw;
        float pitch;
        final boolean angry;
        int lifeTicks;
        @Nullable
        final ChordChainTicket ticket;
        final ChordRelicType sourceRelic;
        final ResourceKey<Level> dimension;
        final double orbitHeight;

        BeeUnit(int id, UUID ownerId, Vec3 pos, boolean angry, int lifeTicks,
                @Nullable ChordChainTicket ticket, ChordRelicType sourceRelic,
                ResourceKey<Level> dimension, double orbitHeight) {
            this.id = id;
            this.ownerId = ownerId;
            this.pos = pos;
            this.angry = angry;
            this.lifeTicks = lifeTicks;
            this.ticket = ticket;
            this.sourceRelic = sourceRelic;
            this.dimension = dimension;
            this.orbitHeight = orbitHeight;
        }
    }
}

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
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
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
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * v0.7.0 dual-ecosystem manager for Spore Lantern (孢灯) and Abyssal Tendril (渊腕).
 * Both use lightweight logical nodes only (no real entities) and clean up on unequip,
 * logout, dimension change, death, distance leash and server stop.
 */
public final class ChordEcosystemManager {
    private static final int SPORE_IDLE_FX_INTERVAL_TICKS = 10;
    private static final int TENDRIL_IDLE_FX_INTERVAL_TICKS = 10;

    private static final Map<UUID, List<SporeNode>> SPORES = new HashMap<>();
    private static final Map<UUID, List<TendrilNode>> TENDRILS = new HashMap<>();
    private static long serverTick = 0L;
    private static int nextNodeId = 1;

    private ChordEcosystemManager() {
    }

    // ------------------------------------------------------------------
    // Lifecycle events
    // ------------------------------------------------------------------

    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        clearAll();
        serverTick = 0L;
        nextNodeId = 1;
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        clearAll();
    }

    @SubscribeEvent
    public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer) {
            clearOwner(event.getEntity().getUUID());
        }
    }

    @SubscribeEvent
    public static void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer) {
            clearOwner(event.getEntity().getUUID());
        }
    }

    @SubscribeEvent
    public static void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer) {
            clearOwner(event.getEntity().getUUID());
        }
    }

    @SubscribeEvent
    public static void onLivingDeath(LivingDeathEvent event) {
        if (event != null && event.getEntity() instanceof ServerPlayer player) {
            clearOwner(player.getUUID());
        }
    }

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
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (player == null) {
                continue;
            }
            if (!player.isAlive() || player.isSpectator()) {
                clearOwner(player.getUUID());
                continue;
            }
            List<ChordRelicType> chain = ChordCuriosHelper.getOrderedChordChain(player);
            boolean hasSpore = ChordConfig.isRelicEnabled(ChordRelicType.SPORE_LANTERN)
                    && chain.contains(ChordRelicType.SPORE_LANTERN);
            boolean hasTendril = ChordConfig.isRelicEnabled(ChordRelicType.ABYSSAL_TENDRIL)
                    && chain.contains(ChordRelicType.ABYSSAL_TENDRIL);
            tickSpores(player, hasSpore, chain);
            tickTendrils(player, hasTendril);
        }
    }

    // ------------------------------------------------------------------
    // Spore Lantern
    // ------------------------------------------------------------------

    /**
     * Resolves downstream chain for a passively generated spore (anchored at the earliest
     * SPORE_LANTERN slot in the player's chain).
     */
    public static List<ChordRelicType> resolvePassiveSporeDownstream(
            @Nullable List<ChordRelicType> chain) {
        if (chain == null || chain.isEmpty()) {
            return List.of();
        }
        int firstIndex = firstIndexOf(chain, ChordRelicType.SPORE_LANTERN);
        if (firstIndex < 0 || firstIndex + 1 >= chain.size()) {
            return List.of();
        }
        return List.copyOf(chain.subList(firstIndex + 1, chain.size()));
    }

    /**
     * Resolves the strictly unidirectional downstream chain when a spore detonates:
     * passively grown spores use the current chain after the earliest SPORE_LANTERN;
     * spores actively planted by a downstream SPORE_LANTERN slot only fire slots after that slot.
     */
    public static List<ChordRelicType> resolveSporeDetonationDownstream(
            boolean passiveOrigin, @Nullable List<ChordRelicType> storedDownstream,
            @Nullable List<ChordRelicType> currentChain) {
        if (passiveOrigin) {
            return resolvePassiveSporeDownstream(currentChain);
        }
        return storedDownstream == null || storedDownstream.isEmpty()
                ? List.of() : List.copyOf(storedDownstream);
    }

    private static void tickSpores(ServerPlayer player, boolean hasRelic,
                                   List<ChordRelicType> chain) {
        UUID ownerId = player.getUUID();
        List<SporeNode> list = SPORES.get(ownerId);
        if (!hasRelic) {
            if (list != null && !list.isEmpty()) {
                SPORES.remove(ownerId);
            }
            return;
        }
        if (list == null) {
            list = new ArrayList<>();
            SPORES.put(ownerId, list);
        }
        if (!(player.level() instanceof ServerLevel level)) {
            SPORES.remove(ownerId);
            return;
        }
        double leashSq = 16.0D * 16.0D;
        Iterator<SporeNode> iterator = list.iterator();
        while (iterator.hasNext()) {
            SporeNode node = iterator.next();
            if (node == null || !level.dimension().equals(node.dimension)
                    || !ChordChainDispatcher.validateSource(node.ticket, chain, ChordConfig::isRelicEnabled)
                    || node.pos.distanceToSqr(player.position()) > leashSq) {
                iterator.remove();
            }
        }

        int maxSpores = Math.max(1, ChordConfig.sporeLanternMaxSpores());
        int spawnInterval = Math.max(5, ChordConfig.sporeLanternSpawnIntervalTicks());
        if (serverTick % spawnInterval == 0L && list.size() < maxSpores) {
            Vec3 pos = pickSporeSpawnPos(level, player);
            int sporeIndex = firstIndexOf(chain, ChordRelicType.SPORE_LANTERN);
            ChordChainTicket ticket = sporeIndex >= 0
                    ? ChordChainDispatcher.issueRootFromSlot(player, chain, sporeIndex,
                    Math.max(4, ChordConfig.sporeLanternChainBudget() * 3),
                    (float) ChordConfig.sporeLanternChainScale(), 1.0F,
                    ChordPipelineEngine.resolveBaseDamage(player), 1.0F, 1.0F,
                    ChordRelicType.SPORE_LANTERN.primaryColor(),
                    ChordRelicType.SPORE_LANTERN.domain().ordinal(),
                    true, true, false)
                    : null;
            SporeNode node = new SporeNode(nextNodeId++, player.getUUID(), pos,
                    level.dimension(), 0.8F + level.random.nextFloat() * 0.3F,
                    serverTick + 1L, true, ticket);
            list.add(node);
            sendSporeIdleFx(level, node);
        }

        for (SporeNode node : list) {
            if (serverTick >= node.nextIdleFxTick) {
                node.nextIdleFxTick = serverTick + SPORE_IDLE_FX_INTERVAL_TICKS;
                sendSporeIdleFx(level, node);
            }
        }

        if (serverTick % 4L == 0L && !list.isEmpty()) {
            double scanRadius = Math.max(1.0D, ChordConfig.sporeLanternScanRadius());
            List<SporeNode> poppedNodes = null;
            List<LivingEntity> poppedTargets = null;
            Iterator<SporeNode> scanIterator = list.iterator();
            while (scanIterator.hasNext()) {
                SporeNode node = scanIterator.next();
                LivingEntity target = ChordPipelineEngine.findNearestHostileTarget(
                        player, node.pos, scanRadius);
                if (target == null) {
                    continue;
                }
                scanIterator.remove();
                if (poppedNodes == null) {
                    poppedNodes = new ArrayList<>();
                    poppedTargets = new ArrayList<>();
                }
                poppedNodes.add(node);
                poppedTargets.add(target);
            }
            if (poppedNodes != null) {
                for (int i = 0; i < poppedNodes.size(); i++) {
                    popSporePassive(player, level, poppedNodes.get(i), poppedTargets.get(i), chain);
                }
            }
        }
    }

    private static Vec3 pickSporeSpawnPos(ServerLevel level, ServerPlayer player) {
        for (int attempt = 0; attempt < 10; attempt++) {
            double angle = level.random.nextDouble() * Math.PI * 2.0D;
            double radius = 3.0D + level.random.nextDouble() * 4.0D;
            double y = player.getY() + 0.8D + level.random.nextDouble() * 1.7D;
            Vec3 candidate = new Vec3(player.getX() + Math.cos(angle) * radius, y,
                    player.getZ() + Math.sin(angle) * radius);
            if (level.getBlockState(BlockPos.containing(candidate)).isAir()) {
                return candidate;
            }
        }
        double angle = level.random.nextDouble() * Math.PI * 2.0D;
        return new Vec3(player.getX() + Math.cos(angle) * 4.0D,
                player.getY() + 1.2D, player.getZ() + Math.sin(angle) * 4.0D);
    }

    private static void sendSporeIdleFx(ServerLevel level, SporeNode node) {
        S2CChordFxPacket packet = new S2CChordFxPacket(
                S2CChordFxPacket.FX_SPORE_LANTERN_IDLE,
                node.pos.x, node.pos.y, node.pos.z,
                node.pos.x, node.pos.y, node.pos.z,
                ChordRelicType.SPORE_LANTERN.primaryColor(),
                ChordRelicType.SPORE_LANTERN.secondaryColor(),
                (byte) ChordRelicType.SPORE_LANTERN.domain().ordinal(), (byte) -1,
                node.scale, 36, node.id);
        ChordNetwork.sendFxNearby(level, node.pos, packet);
    }

    private static void popSporePassive(ServerPlayer owner, ServerLevel level,
                                         SporeNode node, LivingEntity target,
                                         List<ChordRelicType> currentChain) {
        if (target.level() != level || owner.level() != level
                || !ChordChainDispatcher.live(node.ticket, owner)) return;
        Vec3 explosionCenter = target.getBoundingBox().getCenter();
        sendSporePopFx(level, node, explosionCenter, node.scale);
        float baseDamage = ChordPipelineEngine.resolveBaseDamage(owner);
        applySporeBurstDamage(owner, level, explosionCenter, node.scale, 1.0F, baseDamage);
        ChordChainTicket ticket = node.ticket;
        ChordChainDispatcher.advance(ticket, owner,
                target.isAlive() ? target : null, explosionCenter,
                Math.max(0, ChordConfig.sporeLanternChainBudget()), baseDamage);
    }

    private static void sendSporePopFx(ServerLevel level, SporeNode node,
                                       Vec3 explosionCenter, float effScale) {
        S2CChordFxPacket packet = new S2CChordFxPacket(
                S2CChordFxPacket.FX_SPORE_LANTERN_POP,
                node.pos.x, node.pos.y, node.pos.z,
                explosionCenter.x, explosionCenter.y, explosionCenter.z,
                ChordRelicType.SPORE_LANTERN.primaryColor(),
                ChordRelicType.SPORE_LANTERN.secondaryColor(),
                (byte) ChordRelicType.SPORE_LANTERN.domain().ordinal(), (byte) -1,
                effScale, 16, node.id);
        ChordNetwork.sendFxNearby(level, node.pos, packet);
    }

    private static void applySporeBurstDamage(ServerPlayer owner, ServerLevel level, Vec3 center,
                                              float effScale, float dmgMult, float baseDamage) {
        double radius = Math.max(1.0D, ChordConfig.sporeLanternBurstRadius());
        float rawDamage = baseDamage * (float) ChordConfig.sporeLanternDamageMultiplier()
                * effScale * dmgMult;
        int poisonTicks = Math.max(0, ChordConfig.sporeLanternPoisonTicks());
        for (LivingEntity victim : ChordPipelineEngine.findDomainTargets(owner, center, radius, 0)) {
            if (victim == null || !victim.isAlive()) {
                continue;
            }
            ChordPipelineEngine.dealEffectDamage(owner, victim, rawDamage, true);
            if (victim.isAlive() && poisonTicks > 0) {
                victim.addEffect(new MobEffectInstance(MobEffects.POISON, poisonTicks, 0), owner);
            }
        }
        playSound(level, center, SoundEvents.AMETHYST_CLUSTER_BREAK, 0.55F, 1.35F);
    }

    /**
     * Called when the chain reaches SPORE_LANTERN: never truncates the original chain.
     * Below cap spawns one new spore near the target; at cap pops the nearest existing spore.
     */
    public static void onSporeLanternTrigger(ServerPlayer owner, @Nullable LivingEntity target,
                                             Vec3 anchor, float effScale, float dmgMult,
                                             float baseDamage,
                                             @Nullable ChordChainTicket ticket) {
        if (owner == null || !(owner.level() instanceof ServerLevel level)) {
            return;
        }
        if (!ChordChainDispatcher.live(ticket, owner)
                || ticket.chainSnapshot().get(ticket.sourceIndex()) != ChordRelicType.SPORE_LANTERN
                || (target != null && target.level() != level)) return;
        List<SporeNode> list = SPORES.computeIfAbsent(owner.getUUID(), key -> new ArrayList<>());
        List<ChordRelicType> chain = ChordCuriosHelper.getOrderedChordChain(owner);
        list.removeIf(node -> !ChordChainDispatcher.matchesOwner(node.ticket, owner)
                || !ChordChainDispatcher.validateSource(node.ticket, chain, ChordConfig::isRelicEnabled));
        int maxSpores = Math.max(1, ChordConfig.sporeLanternMaxSpores());
        Vec3 targetCenter = target != null ? target.getBoundingBox().getCenter() : anchor;
        if (list.size() < maxSpores) {
            Vec3 spawnPos = pickSporeNearTarget(level, targetCenter);
            SporeNode node = new SporeNode(nextNodeId++, owner.getUUID(), spawnPos,
                    level.dimension(), 0.85F + level.random.nextFloat() * 0.25F,
                    serverTick + 1L, false, ticket);
            list.add(node);
            sendSporeIdleFx(level, node);
            return;
        }
        SporeNode nearest = null;
        double nearestDistance = Double.MAX_VALUE;
        for (SporeNode candidate : list) {
            double distance = candidate.pos.distanceToSqr(targetCenter);
            if (distance < nearestDistance) {
                nearestDistance = distance;
                nearest = candidate;
            }
        }
        if (nearest == null) {
            return;
        }
        list.remove(nearest);
        sendSporePopFx(level, nearest, targetCenter,
                Math.max(0.5F, effScale));
        applySporeBurstDamage(owner, level, targetCenter, Math.max(0.5F, effScale), dmgMult, baseDamage);
    }

    private static Vec3 pickSporeNearTarget(ServerLevel level, Vec3 targetCenter) {
        for (int attempt = 0; attempt < 8; attempt++) {
            double angle = level.random.nextDouble() * Math.PI * 2.0D;
            double radius = 1.2D + level.random.nextDouble() * 1.3D;
            Vec3 candidate = new Vec3(targetCenter.x + Math.cos(angle) * radius,
                    targetCenter.y + 0.4D + level.random.nextDouble() * 1.1D,
                    targetCenter.z + Math.sin(angle) * radius);
            if (level.getBlockState(BlockPos.containing(candidate)).isAir()) {
                return candidate;
            }
        }
        return targetCenter.add(0.0D, 1.2D, 0.0D);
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

    // ------------------------------------------------------------------
    // Abyssal Tendril
    // ------------------------------------------------------------------

    private static void tickTendrils(ServerPlayer player, boolean hasRelic) {
        UUID ownerId = player.getUUID();
        List<TendrilNode> list = TENDRILS.get(ownerId);
        if (!hasRelic) {
            if (list != null && !list.isEmpty()) {
                TENDRILS.remove(ownerId);
            }
            return;
        }
        if (list == null) {
            list = new ArrayList<>();
            TENDRILS.put(ownerId, list);
        }
        if (!(player.level() instanceof ServerLevel level)) {
            TENDRILS.remove(ownerId);
            return;
        }
        double leash = Math.max(6.0D, ChordConfig.abyssalTendrilLeashRadius());
        double leashSq = leash * leash;
        Iterator<TendrilNode> iterator = list.iterator();
        while (iterator.hasNext()) {
            TendrilNode node = iterator.next();
            if (node == null || !level.dimension().equals(node.dimension)
                    || node.root.distanceToSqr(player.position()) > leashSq) {
                iterator.remove();
            }
        }

        int maxTendrils = Math.max(1, ChordConfig.abyssalTendrilMaxTendrils());
        int spawnInterval = Math.max(10, ChordConfig.abyssalTendrilSpawnIntervalTicks());
        if (serverTick % spawnInterval == 0L && list.size() < maxTendrils) {
            Vec3 root = findGroundAnchor(level, player.position(), 3.5D, 9.0D);
            TendrilNode node = createTendrilNode(player, level, root);
            list.add(node);
            sendTendrilIdleFx(level, node);
        }

        for (TendrilNode node : list) {
            if (serverTick >= node.nextIdleFxTick) {
                node.nextIdleFxTick = serverTick + TENDRIL_IDLE_FX_INTERVAL_TICKS;
                if (node.dir.lengthSqr() < 1.0E-4D) {
                    node.dir = new Vec3(1.0D, 0.0D, 0.0D);
                }
                sendTendrilIdleFx(level, node);
            }
        }
    }

    private static TendrilNode createTendrilNode(ServerPlayer owner, ServerLevel level, Vec3 root) {
        Vec3 toOwner = owner.position().subtract(root);
        Vec3 dir = new Vec3(toOwner.x, 0.0D, toOwner.z);
        if (dir.lengthSqr() < 1.0E-4D) {
            dir = new Vec3(1.0D, 0.0D, 0.0D);
        } else {
            dir = dir.normalize();
        }
        return new TendrilNode(nextNodeId++, owner.getUUID(), root, dir,
                level.dimension(), 0L, serverTick + 1L);
    }

    private static void sendTendrilIdleFx(ServerLevel level, TendrilNode node) {
        Vec3 facing = node.root.add(node.dir.scale(1.0D));
        S2CChordFxPacket packet = new S2CChordFxPacket(
                S2CChordFxPacket.FX_ABYSSAL_TENDRIL_IDLE,
                node.root.x, node.root.y, node.root.z,
                facing.x, facing.y, facing.z,
                ChordRelicType.ABYSSAL_TENDRIL.primaryColor(),
                ChordRelicType.ABYSSAL_TENDRIL.secondaryColor(),
                (byte) ChordRelicType.ABYSSAL_TENDRIL.domain().ordinal(), (byte) -1,
                1.0F, 34, node.id);
        ChordNetwork.sendFxNearby(level, node.root, packet);
    }

    private static Vec3 findGroundAnchor(ServerLevel level, Vec3 center, double minRadius, double maxRadius) {
        int baseY = (int) Math.floor(center.y);
        for (int attempt = 0; attempt < 14; attempt++) {
            double angle = level.random.nextDouble() * Math.PI * 2.0D;
            double radius = minRadius + level.random.nextDouble() * Math.max(0.1D, maxRadius - minRadius);
            double x = center.x + Math.cos(angle) * radius;
            double z = center.z + Math.sin(angle) * radius;
            int blockX = (int) Math.floor(x);
            int blockZ = (int) Math.floor(z);
            for (int y = baseY + 3; y >= baseY - 6; y--) {
                BlockPos pos = new BlockPos(blockX, y, blockZ);
                BlockState state = level.getBlockState(pos);
                if (!state.isFaceSturdy(level, pos, Direction.UP)) {
                    continue;
                }
                BlockPos above = pos.above();
                if (level.getBlockState(above).isAir() && level.getBlockState(above.above()).isAir()) {
                    return new Vec3(blockX + 0.5D, y + 1.0D, blockZ + 0.5D);
                }
            }
        }
        return center;
    }

    /**
     * Selects all ready tendrils within range of the target (or spawns one near the target when
     * none are ready), starts their slam cooldown, broadcasts SLAM FX and returns immutable slam
     * descriptors for the pipeline to continue the chain.
     */
    public static List<TendrilSlam> prepareTendrilSlam(ServerPlayer owner, LivingEntity target,
                                                       float effScale) {
        if (owner == null || target == null || !target.isAlive()
                || !(owner.level() instanceof ServerLevel level)) {
            return List.of();
        }
        List<TendrilNode> list = TENDRILS.computeIfAbsent(owner.getUUID(), key -> new ArrayList<>());
        int maxTendrils = Math.max(1, ChordConfig.abyssalTendrilMaxTendrils());
        // Keep the list bounded and only same-dimension entries participate.
        list.removeIf(node -> node == null || !level.dimension().equals(node.dimension));
        while (list.size() > maxTendrils) {
            evictFarthestTendril(owner, list);
        }

        Vec3 targetCenter = target.getBoundingBox().getCenter();
        double searchRadius = Math.max(2.0D, ChordConfig.abyssalTendrilSearchRadius());
        double searchSq = searchRadius * searchRadius;
        List<TendrilNode> participants = new ArrayList<>();
        for (TendrilNode node : list) {
            if (serverTick >= node.nextSlamTick
                    && node.root.distanceToSqr(targetCenter) <= searchSq) {
                participants.add(node);
            }
        }
        if (participants.isEmpty()) {
            Vec3 root = findGroundAnchor(level, target.position(), 2.5D, 4.0D);
            TendrilNode fresh = createTendrilNode(owner, level, root);
            while (list.size() >= maxTendrils && !list.isEmpty()) {
                evictFarthestTendril(owner, list);
            }
            list.add(fresh);
            participants.add(fresh);
        }
        participants.sort(Comparator.comparingDouble(node -> node.root.distanceToSqr(targetCenter)));
        if (participants.size() > maxTendrils) {
            participants = new ArrayList<>(participants.subList(0, maxTendrils));
        }

        int cooldown = Math.max(1, ChordConfig.abyssalTendrilSlamCooldownTicks());
        double length = Math.max(2.0D, ChordConfig.abyssalTendrilSlamLength());
        List<TendrilSlam> slams = new ArrayList<>(participants.size());
        for (TendrilNode node : participants) {
            Vec3 horizontal = new Vec3(targetCenter.x - node.root.x, 0.0D, targetCenter.z - node.root.z);
            if (horizontal.lengthSqr() < 1.0E-4D) {
                horizontal = node.dir;
            }
            if (horizontal.lengthSqr() < 1.0E-4D) {
                horizontal = new Vec3(1.0D, 0.0D, 0.0D);
            } else {
                horizontal = horizontal.normalize();
            }
            node.dir = horizontal;
            node.nextSlamTick = serverTick + cooldown;
            Vec3 endpoint = node.root.add(horizontal.scale(length));
            S2CChordFxPacket packet = new S2CChordFxPacket(
                    S2CChordFxPacket.FX_ABYSSAL_TENDRIL_SLAM,
                    node.root.x, node.root.y, node.root.z,
                    endpoint.x, endpoint.y, endpoint.z,
                    ChordRelicType.ABYSSAL_TENDRIL.primaryColor(),
                    ChordRelicType.ABYSSAL_TENDRIL.secondaryColor(),
                    (byte) ChordRelicType.ABYSSAL_TENDRIL.domain().ordinal(), (byte) -1,
                    effScale, 16, node.id);
            ChordNetwork.sendFxNearby(level, node.root, packet);
            slams.add(new TendrilSlam(node.id, node.root, horizontal, endpoint));
        }
        return slams;
    }

    private static void evictFarthestTendril(ServerPlayer owner, List<TendrilNode> list) {
        TendrilNode farthest = null;
        double farthestDistance = -1.0D;
        for (TendrilNode node : list) {
            double distance = node.root.distanceToSqr(owner.position());
            if (distance > farthestDistance) {
                farthestDistance = distance;
                farthest = node;
            }
        }
        if (farthest != null) {
            list.remove(farthest);
        }
    }

    public static void applyTendrilSlamDamage(ServerPlayer owner, LivingEntity target,
                                              TendrilSlam slam, float effScale, float dmgMult,
                                              float baseDamage) {
        if (owner == null || slam == null || target == null
                || !(owner.level() instanceof ServerLevel level)) {
            return;
        }
        double radius = Math.max(0.2D, ChordConfig.abyssalTendrilSlamWidth() * 0.5D);
        float damage = baseDamage * (float) ChordConfig.abyssalTendrilSlamDamageMultiplier()
                * effScale * dmgMult;
        for (LivingEntity victim : ChordPipelineEngine.findTargetsAlongSegmentForPlayer(
                owner, level, slam.root, slam.endpoint, radius)) {
            if (victim == null || !victim.isAlive()) {
                continue;
            }
            ChordPipelineEngine.dealEffectDamage(owner, victim, damage, true);
        }
        playSound(level, slam.endpoint, SoundEvents.AMETHYST_BLOCK_HIT, 0.55F, 1.25F);
        playSound(level, slam.root, SoundEvents.PLAYER_ATTACK_SWEEP, 0.55F, 0.9F);
    }

    // ------------------------------------------------------------------
    // Cleanup helpers
    // ------------------------------------------------------------------

    public static void clearOwner(UUID ownerId) {
        if (ownerId == null) {
            return;
        }
        SPORES.remove(ownerId);
        TENDRILS.remove(ownerId);
    }

    private static void clearAll() {
        SPORES.clear();
        TENDRILS.clear();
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
    // Lightweight node data
    // ------------------------------------------------------------------

    private static final class SporeNode {
        final int id;
        final UUID ownerId;
        final Vec3 pos;
        final ResourceKey<Level> dimension;
        final float scale;
        long nextIdleFxTick;
        final boolean passiveOrigin;
        @Nullable
        final ChordChainTicket ticket;

        SporeNode(int id, UUID ownerId, Vec3 pos, ResourceKey<Level> dimension,
                  float scale, long nextIdleFxTick, boolean passiveOrigin,
                  @Nullable ChordChainTicket ticket) {
            this.id = id;
            this.ownerId = ownerId;
            this.pos = pos;
            this.dimension = dimension;
            this.scale = scale;
            this.nextIdleFxTick = nextIdleFxTick;
            this.passiveOrigin = passiveOrigin;
            this.ticket = ticket;
        }
    }

    private static final class TendrilNode {
        final int id;
        final UUID ownerId;
        final Vec3 root;
        Vec3 dir;
        final ResourceKey<Level> dimension;
        long nextSlamTick;
        long nextIdleFxTick;

        TendrilNode(int id, UUID ownerId, Vec3 root, Vec3 dir, ResourceKey<Level> dimension,
                    long nextSlamTick, long nextIdleFxTick) {
            this.id = id;
            this.ownerId = ownerId;
            this.root = root;
            this.dir = dir;
            this.dimension = dimension;
            this.nextSlamTick = nextSlamTick;
            this.nextIdleFxTick = nextIdleFxTick;
        }
    }

    public static final class TendrilSlam {
        public final int tendrilId;
        public final Vec3 root;
        public final Vec3 dir;
        public final Vec3 endpoint;

        public TendrilSlam(int tendrilId, Vec3 root, Vec3 dir, Vec3 endpoint) {
            this.tendrilId = tendrilId;
            this.root = root;
            this.dir = dir;
            this.endpoint = endpoint;
        }
    }
}

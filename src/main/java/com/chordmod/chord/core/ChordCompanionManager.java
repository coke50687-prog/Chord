package com.chordmod.chord.core;

import com.chordmod.chord.config.ChordConfig;
import com.chordmod.chord.network.ChordNetwork;
import com.chordmod.chord.network.S2CChordCompanionSnapshotPacket;
import com.chordmod.chord.network.S2CChordFxPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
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
 * v0.10.0 server-authoritative companion manager for:
 * <ul>
 *   <li>Yoyo Glove (2 blind-box yoyos + 2 counterweights, per-yoyo/per-target 8t contact CD);</li>
 *   <li>Lunar Chakram (6 secondary cap, 100t idle decay, 24t forced recall, sheath chime);</li>
 *   <li>Prism Ribbon (persistent first-slot ribbon, latest-only 120t mark, back-slot raid).</li>
 * </ul>
 *
 * <p>All damage is routed through {@link ChordPipelineEngine#dealEffectDamage} (protected from
 * active attack / charge recursion). Pure timing and routing helpers are static so headless
 * JUnit tests can verify every contract without bootstrapping Minecraft.</p>
 */
public final class ChordCompanionManager {
    public static final int MAX_YOYOS = 2;
    public static final int MAX_COUNTERWEIGHTS = 2;
    public static final int YOYO_CONTACT_COOLDOWN_TICKS = 8;
    public static final int YOYO_CHAIN_MICRO_COOLDOWN_TICKS = 12;
    public static final int MAX_CHAKRAM_SECONDARY = 6;
    public static final int CHAKRAM_IDLE_DECAY_TICKS = 100;
    public static final int CHAKRAM_FORCE_RECALL_TICKS = 24;
    public static final double CHAKRAM_SHEATH_DISTANCE = 2.0D;
    public static final int RIBBON_MARK_DURATION_TICKS = 120;
    public static final float RIBBON_MARK_DAMAGE_BONUS = 0.20F;
    public static final int RIBBON_MAX_PENDING_REQUESTS = 1;
    public static final int SNAPSHOT_BROADCAST_INTERVAL_TICKS = 2;
    private static final int RIBBON_PASS_RECOVERY_TICKS = 13;

    private static final int[] RIBBON_HUES = {
            0xFF8EF0, 0x7DF9FF, 0xFFE066, 0x5CE1FF, 0xA8FF8C, 0xFF9F5A
    };

    public enum YoyoStyle {
        TERRA_EMERALD,
        HELLFIRE,
        FROST_CRYSTAL,
        CRIMSON_PULSE,
        BREAKER_PRISM;

        public static YoyoStyle byOrdinal(int ordinal) {
            YoyoStyle[] values = values();
            return ordinal >= 0 && ordinal < values.length ? values[ordinal] : TERRA_EMERALD;
        }
    }

    private static final Map<UUID, YoyoRig> YOYO_RIGS = new HashMap<>();
    private static final Map<UUID, ChakramRig> CHAKRAM_RIGS = new HashMap<>();
    private static final Map<UUID, RibbonRig> RIBBON_RIGS = new HashMap<>();
    private static final Map<UUID, RibbonMark> RIBBON_MARKS = new HashMap<>();
    private static final Set<UUID> LAST_SENT_NON_EMPTY = new HashSet<>();
    private static long serverTick = 0L;
    private static int nextUnitId = 1;

    private ChordCompanionManager() {
    }

    // ------------------------------------------------------------------
    // Pure contract helpers (unit-testable)
    // ------------------------------------------------------------------

    public static List<YoyoStyle> rollYoyoStyles(@Nullable RandomSource random) {
        RandomSource rng = random == null ? RandomSource.create() : random;
        YoyoStyle[] values = YoyoStyle.values();
        YoyoStyle first = values[rng.nextInt(values.length)];
        YoyoStyle second = rollDistinctSecond(first, rng);
        return List.of(first, second);
    }

    /** Second yoyo blind-box style is guaranteed to differ from the first. */
    public static YoyoStyle rollDistinctSecond(@Nullable YoyoStyle first,
                                               @Nullable RandomSource random) {
        RandomSource rng = random == null ? RandomSource.create() : random;
        YoyoStyle[] values = YoyoStyle.values();
        if (first == null) {
            return values[rng.nextInt(values.length)];
        }
        int pick = rng.nextInt(values.length - 1);
        int index = pick >= first.ordinal() ? pick + 1 : pick;
        return values[Math.min(values.length - 1, Math.max(0, index))];
    }

    public static int clampYoyoCount(int requested) {
        return Math.max(0, Math.min(MAX_YOYOS, requested));
    }

    public static int clampCounterweightCount(int requested) {
        return Math.max(0, Math.min(MAX_COUNTERWEIGHTS, requested));
    }

    public static boolean isYoyoContactReady(long lastHitTick, long now) {
        return lastHitTick < 0L
                || now - lastHitTick >= Math.max(1, ChordConfig.yoyoContactCooldownTicks());
    }

    public static float applyCrimsonHealCap(float healedInWindow, float requested) {
        float room = Math.max(0.0F, (float) ChordConfig.yoyoCrimsonHealCap() - healedInWindow);
        return Math.max(0.0F, Math.min(requested, room));
    }

    public static int clampSecondaryChakrams(int requested) {
        return Math.max(0, Math.min(MAX_CHAKRAM_SECONDARY, requested));
    }

    public static int addIdleLayers(int currentLayers, int granted) {
        return clampSecondaryChakrams(currentLayers + Math.max(0, granted));
    }

    public static boolean shouldStartChakramDecay(int idleLayers, long lastRenewTick, long now) {
        return idleLayers > 0 && now - lastRenewTick >= CHAKRAM_IDLE_DECAY_TICKS;
    }

    public static boolean shouldForceRecallChakram(long launchTick, long now) {
        return now - launchTick >= CHAKRAM_FORCE_RECALL_TICKS;
    }

    public static boolean shouldForceRecallByAge(int ageTicks) {
        return ageTicks >= CHAKRAM_FORCE_RECALL_TICKS;
    }

    /** Closer targets produce a faster round trip; clamp to 4..24 ticks. */
    public static int chakramRoundTripTicks(double distance) {
        double speed = Math.max(0.2D, ChordConfig.lunarChakramOutboundSpeed());
        int outbound = Math.max(2, (int) Math.ceil(Math.max(0.0D, distance) / speed));
        return Math.max(4, Math.min(CHAKRAM_FORCE_RECALL_TICKS, outbound * 2));
    }

    public static boolean isWithinSheathRange(double distanceToHand) {
        return distanceToHand >= 0.0D
                && distanceToHand <= ChordConfig.lunarChakramSheathDistance();
    }

    public static boolean acceptReturnEvent(int stateVersion, int eventVersion) {
        return stateVersion > 0 && stateVersion == eventVersion;
    }

    /** Returns true exactly once per target id in a volley ledger. */
    public static boolean markVolleyTarget(Set<Integer> settledTargets, int targetId) {
        return settledTargets != null && settledTargets.add(targetId);
    }

    public static float mergeSecondaryVolleyDamage(float current, float extra) {
        return current + Math.max(0.0F, extra);
    }

    public static boolean isRibbonMarkActive(long expireTick, long now) {
        return expireTick > now;
    }

    public static int ribbonMarkDurationTicks() {
        return Math.max(10, ChordConfig.prismRibbonMarkDurationTicks());
    }

    public static float ribbonDamageAgainstMark(float baseDamage, boolean targetIsMarked) {
        if (baseDamage <= 0.0F) {
            return 0.0F;
        }
        return targetIsMarked
                ? baseDamage * (1.0F
                + (float) ChordConfig.prismRibbonMarkDamageBonus())
                : baseDamage;
    }

    /** At most one pending flail-requested ribbon strike is retained; later requests merge. */
    public static int mergePendingRibbonRequests(int pending, boolean incoming) {
        if (!incoming) {
            return Math.max(0, Math.min(RIBBON_MAX_PENDING_REQUESTS, pending));
        }
        return Math.min(RIBBON_MAX_PENDING_REQUESTS, Math.max(0, pending) + 1);
    }

    public static int ribbonGlideTicks() {
        return Math.max(6, Math.min(9, ChordConfig.prismRibbonGlideTicks()));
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
    public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event != null && event.getEntity() instanceof ServerPlayer player) {
            clearOwner(player.getUUID(), player);
            ChordFlailManager.clearOwner(player.getUUID(), player);
        }
    }

    @SubscribeEvent
    public static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event != null && event.getEntity() instanceof ServerPlayer player) {
            syncVisibleTo(player);
        }
    }

    @SubscribeEvent
    public static void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event != null && event.getEntity() instanceof ServerPlayer player) {
            clearOwner(player.getUUID(), player);
            ChordFlailManager.clearOwner(player.getUUID(), player);
            syncVisibleTo(player);
        }
    }

    @SubscribeEvent
    public static void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event != null && event.getEntity() instanceof ServerPlayer player) {
            clearOwner(player.getUUID(), player);
            ChordFlailManager.clearOwner(player.getUUID(), player);
        }
    }

    @SubscribeEvent
    public static void onLivingDeath(LivingDeathEvent event) {
        if (event != null && event.getEntity() instanceof ServerPlayer player) {
            clearOwner(player.getUUID(), player);
            ChordFlailManager.clearOwner(player.getUUID(), player);
        }
    }

    // ------------------------------------------------------------------
    // Server tick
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
        Set<UUID> seen = new HashSet<>();
        for (ServerPlayer player : players) {
            if (player == null || !player.isAlive() || player.hasDisconnected()) {
                continue;
            }
            seen.add(player.getUUID());
            try {
                List<ChordRelicType> chain = ChordCuriosHelper.getOrderedChordChain(player);
                tickYoyos(player, chain);
                tickChakrams(player, chain);
                tickRibbons(player, chain);
                expireMark(player.getUUID());
                maybeBroadcast(player);
            } catch (Throwable t) {
                // Never let one broken companion tick stall the whole server.
            }
        }
        // Clear owners who are no longer online/alive (covers silent disconnects).
        RIBBON_MARKS.keySet().retainAll(seen);
        LAST_SENT_NON_EMPTY.retainAll(seen);
        Iterator<Map.Entry<UUID, YoyoRig>> yoyos = YOYO_RIGS.entrySet().iterator();
        while (yoyos.hasNext()) {
            Map.Entry<UUID, YoyoRig> entry = yoyos.next();
            if (!seen.contains(entry.getKey())) {
                broadcastDestroyed(server, entry.getKey(), entry.getValue().ownerEntityId);
                yoyos.remove();
            }
        }
        Iterator<Map.Entry<UUID, ChakramRig>> chakrams = CHAKRAM_RIGS.entrySet().iterator();
        while (chakrams.hasNext()) {
            Map.Entry<UUID, ChakramRig> entry = chakrams.next();
            if (!seen.contains(entry.getKey())) {
                broadcastDestroyed(server, entry.getKey(), entry.getValue().ownerEntityId);
                chakrams.remove();
            }
        }
        Iterator<Map.Entry<UUID, RibbonRig>> ribbons = RIBBON_RIGS.entrySet().iterator();
        while (ribbons.hasNext()) {
            Map.Entry<UUID, RibbonRig> entry = ribbons.next();
            if (!seen.contains(entry.getKey())) {
                broadcastDestroyed(server, entry.getKey(), entry.getValue().ownerEntityId);
                ribbons.remove();
            }
        }
    }

    // ------------------------------------------------------------------
    // Public pipeline / flail entry points
    // ------------------------------------------------------------------

    public static void onProxyOwnerAttack(ServerPlayer owner, LivingEntity target, long now) {
        applyRibbonMark(owner, target, now);
    }

    public static void bindYoyo(@Nullable ServerPlayer owner, @Nullable ChordChainTicket ticket,
                                long now) {
        bindYoyo(owner, ticket, null, null, now);
    }

    public static void bindYoyo(@Nullable ServerPlayer owner, @Nullable ChordChainTicket ticket,
                                @Nullable LivingEntity target, @Nullable Vec3 fallbackAnchor,
                                long now) {
        if (owner == null || !(owner.level() instanceof ServerLevel level)) {
            return;
        }
        YoyoRig rig = YOYO_RIGS.computeIfAbsent(owner.getUUID(),
                id -> new YoyoRig(owner.getId()));
        if (ticket != null) {
            rig.ticket = ticket;
        }
        Vec3 hand = ownerHand(owner);
        Vec3 targetPos = target != null && target.isAlive()
                ? target.getBoundingBox().getCenter()
                : (fallbackAnchor != null && fallbackAnchor.distanceToSqr(hand) > 2.25D
                    ? fallbackAnchor
                    : hand.add(owner.getLookAngle().normalize().scale(6.0D)));
        int targetId = target != null && target.isAlive() ? target.getId() : -1;
        int maxYoyos = clampYoyoCount(ChordConfig.yoyoGloveMaxYoyos());
        int durationTicks = 90;

        if (rig.yoyos.size() < maxYoyos) {
            YoyoStyle style;
            if (rig.yoyos.isEmpty()) {
                style = rollYoyoStyles(level.random).get(0);
            } else {
                style = rollDistinctSecond(rig.yoyos.get(0).style, level.random);
            }
            float phase = (float) (rig.yoyos.size() * Math.PI);
            YoyoUnit unit = new YoyoUnit(nextUnitId++, style, hand, phase, serverTick,
                    targetId, targetPos, durationTicks);
            rig.yoyos.add(unit);
        } else if (!rig.yoyos.isEmpty()) {
            // Already at cap (2): retarget and renew the oldest yoyo onto the newly attacked target.
            YoyoUnit oldest = rig.yoyos.get(0);
            for (YoyoUnit u : rig.yoyos) {
                if (u.ageTicks > oldest.ageTicks) {
                    oldest = u;
                }
            }
            oldest.targetId = targetId;
            oldest.anchorPos = targetPos;
            oldest.ageTicks = Math.min(oldest.ageTicks, 6);
            oldest.maxTicks = durationTicks;
        }

        // Counterweights only orbit the player, scaling with active yoyos (1 per yoyo, capped at 2).
        int desiredWeights = Math.min(clampCounterweightCount(ChordConfig.yoyoGloveMaxCounterweights()),
                rig.yoyos.size());
        while (rig.weights.size() < desiredWeights) {
            int idx = rig.weights.size();
            rig.weights.add(new CounterweightUnit(nextUnitId++, idx,
                    (float) (idx * Math.PI + Math.PI * 0.5D), ownerChest(owner)));
        }
        while (rig.weights.size() > desiredWeights) {
            rig.weights.remove(rig.weights.size() - 1);
        }
        sendOwnerSnapshot(owner, serverTick, true);
    }

    public static void launchChakram(@Nullable ServerPlayer owner, @Nullable ChordChainTicket ticket,
                                     @Nullable LivingEntity target, @Nullable Vec3 origin,
                                     float baseDamage, long now) {
        if (owner == null || !(owner.level() instanceof ServerLevel level)) {
            return;
        }
        ChakramRig rig = CHAKRAM_RIGS.computeIfAbsent(owner.getUUID(),
                id -> new ChakramRig(owner.getId()));
        rig.idleLayers = addIdleLayers(rig.idleLayers, 1);
        rig.lastRenewTick = now;
        if (rig.mainInFlight) {
            // Main wheel must return before the next launch unlocks.
            sendOwnerSnapshot(owner, now, true);
            return;
        }
        rig.ticket = ticket;
        rig.blades.clear(); // no secondary from an older volley may join this one
        rig.instanceVersion++;
        int version = rig.instanceVersion;
        Vec3 start = origin != null ? origin : owner.getEyePosition();
        Vec3 focus = target != null && target.isAlive()
                ? target.getBoundingBox().getCenter()
                : start.add(owner.getLookAngle().scale(ChordConfig.lunarChakramRange()));
        double distance = start.distanceTo(focus);
        int flight = chakramRoundTripTicks(distance);
        float mainDamage = Math.max(0.0F, baseDamage)
                * (float) ChordConfig.lunarChakramDamageMultiplier();
        ChakramBlade main = new ChakramBlade(nextUnitId++, version, true, start, focus,
                target != null ? target.getId() : -1, now, flight, mainDamage);
        rig.blades.add(main);
        rig.mainBladeId = main.id;
        rig.mainInFlight = true;
        rig.mainChainSent = false;
        rig.volleySettled.clear();
        rig.volleyDamage.clear();
        rig.sheathChimeArmed = true;
        int secondaries = clampSecondaryChakrams(rig.idleLayers);
        float secondaryDamage = Math.max(0.0F, baseDamage)
                * (float) ChordConfig.lunarChakramSecondaryMultiplier();
        for (int i = 0; i < secondaries; i++) {
            double angle = (Math.PI * 2.0D * i) / Math.max(1, secondaries);
            Vec3 slotPos = chakramOrbitSlotPos(owner, rig.idlePhase, i);
            Vec3 offset = new Vec3(Math.cos(angle) * 0.55D, Math.sin(angle) * 0.35D,
                    Math.sin(angle) * 0.55D);
            int staggerDelay = (i + 1) * 2;
            rig.blades.add(new ChakramBlade(nextUnitId++, version, false, slotPos,
                    focus.add(offset), -1, now, flight, secondaryDamage, i, staggerDelay));
        }
        sendOwnerSnapshot(owner, now, true);
    }

    public static void prepareFirstRibbon(@Nullable ServerPlayer owner,
                                          @Nullable ChordChainTicket ticket,
                                          @Nullable Vec3 headPos, long now) {
        if (owner == null) {
            return;
        }
        RibbonRig rig = RIBBON_RIGS.computeIfAbsent(owner.getUUID(),
                id -> new RibbonRig(owner.getId()));
        if (ticket != null) {
            rig.ticket = ticket;
        }
        if (!rig.active) {
            rig.active = true;
            rig.headPos = headPos != null ? headPos : owner.getEyePosition();
            rig.prevPos = rig.headPos;
            rig.velocity = Vec3.ZERO;
            rig.phase = (byte) 1;
        }
    }

    public static void requestRibbonStrike(@Nullable ServerPlayer owner, @Nullable Vec3 origin,
                                           @Nullable LivingEntity target, long now) {
        if (owner == null || !(owner.level() instanceof ServerLevel)) {
            return;
        }
        List<ChordRelicType> chain = ChordCuriosHelper.getOrderedChordChain(owner);
        ChordRelicType first = ChordPipelineEngine.effectiveFirstRelic(chain,
                ChordConfig::isRelicEnabled);
        if (first != ChordRelicType.PRISM_RIBBON) {
            return;
        }
        if (target != null && target.isAlive()) {
            applyRibbonMark(owner, target, now);
        }
        RibbonRig rig = RIBBON_RIGS.computeIfAbsent(owner.getUUID(),
                id -> new RibbonRig(owner.getId()));
        rig.pendingOrigin = origin != null ? origin : rig.headPos;
        rig.pendingTargetId = target != null ? target.getId() : -1;
        rig.pendingRequests = mergePendingRibbonRequests(rig.pendingRequests, true);
    }

    public static void performRibbonRaidFx(@Nullable ServerPlayer owner, @Nullable Vec3 start,
                                           @Nullable Vec3 pierceEnd, long now,
                                           int hueSeed) {
        if (owner == null || !(owner.level() instanceof ServerLevel level)
                || start == null || pierceEnd == null) {
            return;
        }
        int duration = ribbonGlideTicks();
        Vec3 forward = pierceEnd.subtract(start);
        Vec3 glideDir = forward.lengthSqr() > 1.0E-6D
                ? forward.normalize()
                : new Vec3(0.0D, 0.38D, 1.0D).normalize();
        Vec3 glide = pierceEnd.add(glideDir.scale(2.4D));
        sendFx(level, S2CChordFxPacket.FX_RIBBON_FADE_IN, start, pierceEnd,
                ChordRelicType.PRISM_RIBBON.primaryColor(), 0.9F, 3, hueSeed);
        sendFx(level, S2CChordFxPacket.FX_RIBBON_PIERCE, start, pierceEnd,
                ChordRelicType.PRISM_RIBBON.primaryColor(), 1.0F, 4, hueSeed);
        sendFx(level, S2CChordFxPacket.FX_RIBBON_GLIDE_FADE, pierceEnd, glide,
                ChordRelicType.PRISM_RIBBON.secondaryColor(), 1.0F, duration, hueSeed);
    }

    public static float ribbonNodeDamage(@Nullable ServerPlayer owner, float baseDamage,
                                         @Nullable LivingEntity target, long now) {
        float raw = Math.max(0.0F, baseDamage)
                * (float) ChordConfig.prismRibbonDamageMultiplier();
        if (owner == null || target == null) {
            return raw;
        }
        RibbonMark mark = RIBBON_MARKS.get(owner.getUUID());
        boolean marked = mark != null && mark.targetId == target.getId()
                && isRibbonMarkActive(mark.expireTick, now);
        return ribbonDamageAgainstMark(raw, marked);
    }

    public static void performRibbonMark(@Nullable ServerPlayer owner,
                                         @Nullable LivingEntity target, long now) {
        applyRibbonMark(owner, target, now);
    }

    // ------------------------------------------------------------------
    // Yoyo runtime
    // ------------------------------------------------------------------

    private static void tickYoyos(ServerPlayer player, List<ChordRelicType> chain) {
        UUID ownerId = player.getUUID();
        boolean equipped = chain.contains(ChordRelicType.YOYO_GLOVE)
                && ChordConfig.isRelicEnabled(ChordRelicType.YOYO_GLOVE);
        if (!equipped) {
            YOYO_RIGS.remove(ownerId);
            return;
        }
        YoyoRig rig = YOYO_RIGS.get(ownerId);
        if (rig == null || rig.yoyos.isEmpty()) {
            YOYO_RIGS.remove(ownerId);
            return;
        }
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        Vec3 hand = ownerHand(player);
        Vec3 playerCenter = player.position().add(0.0D, Math.max(0.9D, player.getBbHeight() * 0.55D), 0.0D);
        float baseDamage = ChordPipelineEngine.resolveBaseDamage(player);

        Iterator<YoyoUnit> it = rig.yoyos.iterator();
        while (it.hasNext()) {
            YoyoUnit unit = it.next();
            unit.ageTicks++;
            if (unit.ageTicks >= unit.maxTicks) {
                it.remove();
                continue;
            }
            // Keep tracking locked target, or retarget nearby enemy if the original died.
            LivingEntity locked = unit.targetId >= 0 ? findLivingById(level, unit.targetId) : null;
            if (locked == null || !ChordPipelineEngine.isValidTargetForPlayer(player, locked)
                    || locked.distanceToSqr(player) > 18.0D * 18.0D) {
                LivingEntity next = ChordPipelineEngine.findNearestHostileTarget(player, unit.anchorPos, 8.0D);
                if (next != null && next.distanceToSqr(player) <= 16.0D * 16.0D) {
                    locked = next;
                    unit.targetId = next.getId();
                } else {
                    unit.targetId = -1;
                }
            }
            if (locked != null) {
                unit.anchorPos = locked.getBoundingBox().getCenter();
            }

            // Clamp anchor to max tether distance (14 blocks) from player hand.
            Vec3 fromHand = unit.anchorPos.subtract(hand);
            if (fromHand.lengthSqr() > 14.0D * 14.0D) {
                unit.anchorPos = hand.add(fromHand.normalize().scale(14.0D));
            }

            int retractStart = unit.maxTicks - 10;
            Vec3 desiredPos;
            if (unit.ageTicks >= retractStart) {
                // Smoothly retract back to player's hand.
                double rt = (unit.ageTicks - retractStart) / 10.0D;
                desiredPos = unit.pos.lerp(hand, Math.min(1.0D, 0.25D + rt * 0.55D));
            } else {
                // Spin tightly around the attacked target / drop point.
                double angle = serverTick * 0.34D + unit.phase;
                double tightR = 0.52D;
                double bobY = Math.sin(serverTick * 0.22D + unit.phase) * 0.22D;
                Vec3 spinSpot = unit.anchorPos.add(Math.cos(angle) * tightR, bobY, Math.sin(angle) * tightR);
                double approachRate = unit.ageTicks <= 6 ? 0.45D : 0.35D;
                desiredPos = unit.pos.lerp(spinSpot, approachRate);
            }
            unit.pos = desiredPos;
            unit.yaw = (float) ((serverTick * 28.0D + unit.id * 41.0D) % 360.0D);

            // Only judge contact while deployed on target (not while retracting).
            if (unit.ageTicks < retractStart) {
                List<LivingEntity> targets = targetsNear(player, unit.pos, 1.35D);
                for (LivingEntity target : targets) {
                    long key = (((long) unit.id) << 32) | (target.getId() & 0xFFFFFFFFL);
                    Long last = rig.contactCooldown.get(key);
                    if (last != null && !isYoyoContactReady(last, serverTick)) {
                        continue;
                    }
                    rig.contactCooldown.put(key, serverTick);
                    applyYoyoContact(player, rig, unit, target, baseDamage, level);
                }
            }
        }

        if (rig.yoyos.isEmpty()) {
            rig.weights.clear();
            YOYO_RIGS.remove(ownerId);
            return;
        }

        // Counterweights orbit ONLY around the player while yoyos are out.
        int desiredWeights = Math.min(clampCounterweightCount(ChordConfig.yoyoGloveMaxCounterweights()),
                rig.yoyos.size());
        while (rig.weights.size() > desiredWeights) {
            rig.weights.remove(rig.weights.size() - 1);
        }
        double weightRadius = Math.max(1.4D, ChordConfig.yoyoOrbitRadius() * 0.95D);
        for (int i = 0; i < rig.weights.size(); i++) {
            CounterweightUnit weight = rig.weights.get(i);
            double angle = serverTick * 0.16D + weight.phase;
            weight.pos = playerCenter.add(Math.cos(angle) * weightRadius,
                    Math.cos(serverTick * 0.09D + i) * 0.32D,
                    Math.sin(angle) * weightRadius);
            // Lightweight defensive knock/damage from counterweights (never opens a chain).
            List<LivingEntity> nearWeight = targetsNear(player, weight.pos, 1.1D);
            for (LivingEntity target : nearWeight) {
                long key = (((long) weight.id) << 32) | (target.getId() & 0xFFFFFFFFL);
                Long last = rig.contactCooldown.get(key);
                if (last != null && serverTick - last < 12L) {
                    continue;
                }
                rig.contactCooldown.put(key, serverTick);
                ChordPipelineEngine.dealEffectDamage(player, target,
                        baseDamage * (float) ChordConfig.yoyoDamageMultiplier() * 0.6F, false);
            }
        }

        // Clean stale contact cooldown entries so long sessions never grow unbounded.
        if (serverTick % 200L == 0L) {
            rig.contactCooldown.entrySet().removeIf(e -> serverTick - e.getValue() > 200L);
        }
    }

    private static void applyYoyoContact(ServerPlayer player, YoyoRig rig, YoyoUnit unit,
                                         LivingEntity target, float baseDamage,
                                         ServerLevel level) {
        float damage = baseDamage * (float) ChordConfig.yoyoDamageMultiplier();
        ChordPipelineEngine.dealEffectDamage(player, target, damage, false);
        Vec3 contact = unit.pos;
        Vec3 targetCenter = target.getBoundingBox().getCenter();
        switch (unit.style) {
            case TERRA_EMERALD -> {
                int hits = rig.emeraldHits.merge(unit.id, 1, Integer::sum);
                if (hits >= Math.max(1, ChordConfig.yoyoEmeraldHitInterval())) {
                    rig.emeraldHits.put(unit.id, 0);
                    // Derived emerald orb: never opens a chain root.
                    ChordPipelineEngine.dealEffectDamage(player, target, damage * 0.5F, false);
                }
            }
            case HELLFIRE -> target.setSecondsOnFire(
                    Math.max(1, ChordConfig.yoyoHellfireIgniteTicks() / 20));
            case FROST_CRYSTAL -> {
                MobEffectInstance slow = new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN,
                        Math.max(1, ChordConfig.yoyoFrostSlowTicks()), 1, false, true, true);
                target.addEffect(slow);
            }
            case CRIMSON_PULSE -> {
                long window = Math.max(1, ChordConfig.yoyoCrimsonHealWindowTicks());
                if (serverTick - rig.crimsonWindowStart >= window) {
                    rig.crimsonWindowStart = serverTick;
                    rig.crimsonHealed = 0.0F;
                }
                float allowed = applyCrimsonHealCap(rig.crimsonHealed, 0.5F);
                if (allowed > 0.0F) {
                    rig.crimsonHealed += allowed;
                    player.heal(allowed);
                }
            }
            case BREAKER_PRISM -> ChordSunderManager.applyYoyoVulnerability(target,
                    (float) ChordConfig.yoyoBreakerVulnerabilityBonus(),
                    ChordConfig.yoyoBreakerVulnerabilityTicks(), serverTick);
            default -> {
            }
        }
        int seed = (unit.style.ordinal() << 24) | (unit.id & 0xFFFFFF);
        sendFx(level, S2CChordFxPacket.FX_YOYO_ELEMENT_BURST, contact, targetCenter,
                ChordRelicType.YOYO_GLOVE.primaryColor(), 0.9F, 10, seed);
        // Only the two real yoyo balls may relay the chain, with shared micro cooldown.
        if (rig.ticket != null
                && (rig.lastChainRelayTick < 0L
                || serverTick - rig.lastChainRelayTick >= YOYO_CHAIN_MICRO_COOLDOWN_TICKS)) {
            int slice = Math.max(1, Math.min(ChordConfig.branchBudget(),
                    Math.min(ChordConfig.procMaxSecondaryBranches() + 1,
                            rig.ticket.rootBudget().remainingBranches())));
            boolean relayed = ChordChainDispatcher.advance(rig.ticket, player, target,
                    targetCenter, slice, baseDamage);
            if (relayed) {
                rig.lastChainRelayTick = serverTick;
            }
        }
    }

    // ------------------------------------------------------------------
    // Lunar Chakram runtime
    // ------------------------------------------------------------------

    private static void tickChakrams(ServerPlayer player, List<ChordRelicType> chain) {
        UUID ownerId = player.getUUID();
        boolean equipped = chain.contains(ChordRelicType.LUNAR_CHAKRAM)
                && ChordConfig.isRelicEnabled(ChordRelicType.LUNAR_CHAKRAM);
        if (!equipped) {
            CHAKRAM_RIGS.remove(ownerId);
            return;
        }
        ChakramRig rig = CHAKRAM_RIGS.computeIfAbsent(ownerId, id -> new ChakramRig(player.getId()));
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        rig.idlePhase += 0.12F;
        if (rig.idleLayers > 0 && shouldStartChakramDecay(rig.idleLayers, rig.lastRenewTick,
                serverTick) && serverTick % 8L == 0L) {
            rig.idleLayers = Math.max(0, rig.idleLayers - 1);
        }
        Vec3 hand = ownerHand(player);
        int forceClearUpToVersion = -1;
        Iterator<ChakramBlade> iterator = rig.blades.iterator();
        while (iterator.hasNext()) {
            ChakramBlade blade = iterator.next();
            blade.prevPos = blade.pos;
            if (!blade.main && blade.delayTicks > 0) {
                blade.delayTicks--;
                // Stay smoothly on its orbit slot until its staggered turn to launch.
                Vec3 slotPos = chakramOrbitSlotPos(player, rig.idlePhase, blade.slotIndex);
                blade.pos = slotPos;
                blade.origin = slotPos;
                blade.velocity = Vec3.ZERO;
                continue;
            }
            blade.ageTicks++;
            boolean forceRecall = blade.main && shouldForceRecallByAge(blade.ageTicks);
            if (forceRecall) {
                blade.returning = true;
                completeMainReturn(player, rig, blade, level, hand);
                forceClearUpToVersion = Math.max(forceClearUpToVersion,
                        blade.instanceVersion);
                iterator.remove();
                continue;
            }
            if (!blade.main && blade.ageTicks >= 40) {
                iterator.remove();
                continue;
            }
            if (!blade.returning) {
                Vec3 delta = blade.targetPos.subtract(blade.pos);
                double dist = delta.length();
                double step = Math.max(0.25D, ChordConfig.lunarChakramOutboundSpeed());
                if (dist <= step || blade.ageTicks * step >= blade.origin.distanceTo(blade.targetPos)) {
                    blade.returning = true;
                    blade.pos = blade.targetPos;
                } else {
                    blade.pos = blade.pos.add(delta.scale(step / dist));
                }
                blade.velocity = blade.pos.subtract(blade.prevPos);
                applyChakramOutboundHits(player, rig, blade, level);
            } else {
                Vec3 returnAnchor = blade.main
                        ? hand
                        : chakramOrbitSlotPos(player, rig.idlePhase, blade.slotIndex);
                Vec3 delta = returnAnchor.subtract(blade.pos);
                double dist = delta.length();
                double step = Math.max(0.35D, ChordConfig.lunarChakramOutboundSpeed() * 1.35D);
                if (dist <= step || (blade.main && isWithinSheathRange(dist))) {
                    if (blade.main) {
                        completeMainReturn(player, rig, blade, level, hand);
                    }
                    iterator.remove();
                } else {
                    blade.pos = blade.pos.add(delta.scale(step / dist));
                }
                blade.velocity = blade.pos.subtract(blade.prevPos);
            }
        }
        if (forceClearUpToVersion >= 0) {
            final int clearUpTo = forceClearUpToVersion;
            rig.blades.removeIf(b -> b.instanceVersion <= clearUpTo);
            rig.volleySettleAt = serverTick;
        }
        flushVolleyDamage(player, rig);
        // Main wheel timeout safety cleanup (also guards against stalled movement).
        if (rig.mainInFlight) {
            ChakramBlade main = findMainBlade(rig);
            if (main == null || shouldForceRecallChakram(main.launchTick, serverTick)) {
                rig.blades.removeIf(b -> b.main || b.instanceVersion == rig.instanceVersion);
                rig.mainInFlight = false;
                rig.sheathChimeArmed = false;
                sendOwnerSnapshot(player, serverTick, true);
            }
        }
    }

    private static Vec3 chakramOrbitSlotPos(ServerPlayer player, float idlePhase, int slotIndex) {
        double angle = idlePhase * 0.24D + slotIndex * 0.53D;
        return player.position().add(
                1.12D * Math.cos(angle),
                1.24D + 0.37D * Math.sin(slotIndex * 0.57D) + 0.065D * Math.sin(idlePhase + slotIndex),
                1.12D * Math.sin(angle));
    }

    @Nullable
    private static ChakramBlade findMainBlade(ChakramRig rig) {
        for (ChakramBlade blade : rig.blades) {
            if (blade.main) {
                return blade;
            }
        }
        return null;
    }

    private static void completeMainReturn(ServerPlayer player, ChakramRig rig,
                                           ChakramBlade blade, ServerLevel level, Vec3 hand) {
        if (!acceptReturnEvent(rig.instanceVersion, blade.instanceVersion)) return;
        rig.mainInFlight = false;
        if (rig.sheathChimeArmed) {
            rig.sheathChimeArmed = false;
            sendFx(level, S2CChordFxPacket.FX_CHAKRAM_SHEATH_CHIME, blade.pos, hand,
                    ChordRelicType.LUNAR_CHAKRAM.primaryColor(), 1.0F, 8, blade.instanceVersion);
            playSound(level, hand, SoundEvents.AMETHYST_BLOCK_CHIME, 0.48F, 1.72F);
        }
    }

    private static void applyChakramOutboundHits(ServerPlayer player, ChakramRig rig,
                                                  ChakramBlade blade, ServerLevel level) {
        List<LivingEntity> hits = targetsNear(player, blade.pos, 1.5D);
        for (LivingEntity target : hits) {
            int targetId = target.getId();
            if (blade.main) {
                if (rig.mainChainSent || blade.hitTargets.contains(targetId)) {
                    continue;
                }
                blade.hitTargets.add(targetId);
                rig.mainChainSent = true;
                ChordPipelineEngine.dealEffectDamage(player, target, blade.damage, false);
                if (rig.ticket != null) {
                    int slice = Math.max(1, Math.min(ChordConfig.branchBudget(),
                            Math.min(ChordConfig.procMaxSecondaryBranches() + 1,
                                    rig.ticket.rootBudget().remainingBranches())));
                    ChordChainDispatcher.advance(rig.ticket, player, target,
                            target.getBoundingBox().getCenter(), slice,
                            ChordPipelineEngine.resolveBaseDamage(player));
                }
            } else {
                if (blade.hitTargets.contains(targetId)) {
                    continue;
                }
                blade.hitTargets.add(targetId);
                if (markVolleyTarget(rig.volleySettled, targetId)) {
                    float merged = mergeSecondaryVolleyDamage(
                            rig.volleyDamage.getOrDefault(targetId, 0.0F), blade.damage);
                    rig.volleyDamage.put(targetId, merged);
                    rig.volleyTargets.put(targetId, target);
                    rig.volleySettleAt = serverTick + 1;
                } else {
                    float merged = mergeSecondaryVolleyDamage(
                            rig.volleyDamage.getOrDefault(targetId, 0.0F), blade.damage);
                    rig.volleyDamage.put(targetId, merged);
                }
            }
        }
    }

    private static void flushVolleyDamage(ServerPlayer player, ChakramRig rig) {
        if (rig.volleyDamage.isEmpty() || rig.mainInFlight && serverTick < rig.volleySettleAt) {
            return;
        }
        // Wait until every secondary blade of this volley has passed its outbound phase
        // so overlapping secondary hits on the same target settle as one merged hit.
        for (ChakramBlade blade : rig.blades) {
            if (!blade.main && !blade.returning) {
                return;
            }
        }
        for (Map.Entry<Integer, Float> entry : rig.volleyDamage.entrySet()) {
            LivingEntity target = rig.volleyTargets.get(entry.getKey());
            if (target != null && target.level() == player.level()
                    && ChordPipelineEngine.isValidTargetForPlayer(player, target)) {
                ChordPipelineEngine.dealEffectDamage(player, target, entry.getValue(), false);
            }
        }
        rig.volleyDamage.clear();
        rig.volleyTargets.clear();
        rig.volleySettled.clear();
    }

    // ------------------------------------------------------------------
    // Prism Ribbon runtime
    // ------------------------------------------------------------------

    public static void applyRibbonMark(@Nullable ServerPlayer owner,
                                       @Nullable LivingEntity target, long now) {
        if (owner == null || target == null || !target.isAlive()
                || target instanceof Player || owner == target
                || !(owner.level() instanceof ServerLevel level)) {
            return;
        }
        if (target.level() != level || !ChordPipelineEngine.isValidTargetForPlayer(owner, target)) return;
        int hue = RIBBON_HUES[level.random.nextInt(RIBBON_HUES.length)];
        int duration = Math.max(10, ChordConfig.prismRibbonMarkDurationTicks());
        RibbonMark mark = new RibbonMark(target.getId(), target, hue, now + duration);
        RIBBON_MARKS.put(owner.getUUID(), mark);
        Vec3 center = target.getBoundingBox().getCenter();
        int seed = ((hue & 0xFFFFFF) << 8) | (target.getId() & 0xFF);
        sendFx(level, S2CChordFxPacket.FX_PRISM_RIBBON_MARK, center, center,
                ChordRelicType.PRISM_RIBBON.primaryColor(), 1.0F, duration, seed);
        RibbonRig rig = RIBBON_RIGS.computeIfAbsent(owner.getUUID(),
                id -> new RibbonRig(owner.getId()));
        rig.lastMarkHue = hue;
        rig.phase = 1;
        sendOwnerSnapshot(owner, serverTick, true);
    }

    @Nullable
    public static LivingEntity getMarkedTargetForTest(@Nullable UUID ownerId) {
        RibbonMark mark = ownerId == null ? null : RIBBON_MARKS.get(ownerId);
        return mark == null ? null : mark.target;
    }

    public static int ribbonMarkHue(@Nullable UUID ownerId) {
        RibbonMark mark = ownerId == null ? null : RIBBON_MARKS.get(ownerId);
        return mark == null ? -1 : mark.hue;
    }

    public static long ribbonMarkExpireTick(@Nullable UUID ownerId) {
        RibbonMark mark = ownerId == null ? null : RIBBON_MARKS.get(ownerId);
        return mark == null ? 0L : mark.expireTick;
    }

    private static void expireMark(UUID ownerId) {
        RibbonMark mark = RIBBON_MARKS.get(ownerId);
        if (mark == null) {
            return;
        }
        if (!isRibbonMarkActive(mark.expireTick, serverTick)
                || mark.target == null || !mark.target.isAlive()
                || mark.target.isRemoved()) {
            RIBBON_MARKS.remove(ownerId);
        }
    }

    private static void tickRibbons(ServerPlayer player, List<ChordRelicType> chain) {
        UUID ownerId = player.getUUID();
        ChordRelicType first = ChordPipelineEngine.effectiveFirstRelic(chain,
                ChordConfig::isRelicEnabled);
        boolean firstSlotRibbon = first == ChordRelicType.PRISM_RIBBON;
        if (!firstSlotRibbon) {
            RIBBON_RIGS.remove(ownerId);
            RIBBON_MARKS.remove(ownerId);
            return;
        }
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        RibbonRig rig = RIBBON_RIGS.computeIfAbsent(ownerId, id -> new RibbonRig(player.getId()));
        if (!rig.active) {
            rig.active = true;
            rig.headPos = player.position().add(0.0D, 3.8D, 0.0D).add(player.getLookAngle().scale(2.2D));
            rig.prevPos = rig.headPos;
            rig.velocity = new Vec3(0.32D, 0.06D, 0.18D);
            rig.phase = 1;
            rig.recoveryTicks = 0;
        }
        rig.prevPos = rig.headPos;
        rig.phaseTicks++;
        if (rig.recoveryTicks > 0) {
            rig.recoveryTicks--;
        }

        boolean cooldownReady = rig.lastPierceTick < 0L
                || serverTick - rig.lastPierceTick
                >= Math.max(2, ChordConfig.prismRibbonPierceCooldownTicks());
        Vec3 origin = rig.pendingRequests > 0 && rig.pendingOrigin != null
                ? rig.pendingOrigin : rig.headPos;
        LivingEntity target = null;
        if (rig.pendingRequests > 0 && rig.pendingTargetId >= 0) {
            target = findLivingById(level, rig.pendingTargetId);
        }
        if (target != null && !ChordPipelineEngine.isValidTargetForPlayer(player, target)) target = null;
        if (target == null) {
            target = preferredRibbonTarget(player, rig, origin);
        }
        if (target != null) {
            LivingEntity marked = getMarkedTarget(ownerId, level);
            if (marked != null && marked.isAlive() && marked.distanceToSqr(player) <= 256.0D) {
                target = marked;
            }
        }

        // Smooth sky-soaring, playful player-coiling, sprint-gliding, crouch-nuzzling & real ramming dive AI.
        Vec3 desiredPos;
        double cruiseSpeed;
        double steerRate;
        boolean diving = target != null && rig.recoveryTicks <= 0;
        if (diving) {
            rig.hadCombat = true;
            // Aim slightly through the target center so the ribbon rams cleanly through its hitbox.
            Vec3 targetCenter = target.getBoundingBox().getCenter();
            Vec3 approach = targetCenter.subtract(rig.headPos);
            double dist = approach.length();
            desiredPos = dist > 1.0E-4D
                    ? targetCenter.add(approach.scale(1.6D / dist))
                    : targetCenter;
            cruiseSpeed = 0.82D;
            steerRate = 0.30D;
        } else {
            if (rig.hadCombat && target == null && rig.recoveryTicks <= 0) {
                // Combat just ended: swoop down to coil around the owner playfully.
                rig.hadCombat = false;
                rig.coiling = true;
                rig.moodTicks = 0;
            }
            if (target == null) {
                rig.moodTicks++;
                int phaseLimit = rig.coiling ? 75 : 100;
                if (rig.moodTicks >= phaseLimit) {
                    rig.coiling = !rig.coiling;
                    rig.moodTicks = 0;
                }
            }
            if (rig.recoveryTicks > 0) {
                // Smooth high-speed exit: preserve the ramming velocity, ease upward and
                // blend into the sky goal without snapping direction or braking abruptly.
                double liftProgress = 1.0D - Math.min(1.0D,
                        rig.recoveryTicks / (double) RIBBON_PASS_RECOVERY_TICKS);
                Vec3 forward = rig.velocity.lengthSqr() > 1.0E-4D
                        ? rig.velocity.normalize()
                        : new Vec3(0.0D, 0.0D, 1.0D);
                Vec3 glideGoal = rig.headPos.add(forward.scale(4.0D))
                        .add(0.0D, 0.25D + 1.25D * liftProgress, 0.0D);
                Vec3 skyGoal = computeRibbonSkyGoal(player, rig);
                desiredPos = glideGoal.lerp(skyGoal, 0.15D + 0.35D * liftProgress);
                cruiseSpeed = 0.82D - 0.26D * liftProgress;
                steerRate = 0.10D + 0.06D * liftProgress;
            } else {
                desiredPos = computeRibbonSkyGoal(player, rig);
                boolean closeInteract = player.isCrouching() || rig.coiling;
                cruiseSpeed = closeInteract ? 0.34D : 0.44D;
                steerRate = closeInteract ? 0.16D : 0.12D;
            }
        }
        Vec3 toGoal = desiredPos.subtract(rig.headPos);
        double distToGoal = toGoal.length();
        if (distToGoal > 22.0D) {
            // Soft leash if player teleported or flew very far.
            rig.headPos = player.position().add(0.0D, 4.2D, 0.0D);
            rig.velocity = new Vec3(0.35D, 0.08D, 0.2D);
            rig.history.clear();
        } else {
            Vec3 desiredVel = distToGoal > 1.0E-4D
                    ? toGoal.scale(cruiseSpeed / distToGoal)
                    : rig.velocity;
            Vec3 nextVel = rig.velocity.lerp(desiredVel, steerRate);
            double speed = nextVel.length();
            if (speed < 0.24D) {
                nextVel = speed > 1.0E-4D ? nextVel.scale(0.24D / speed) : new Vec3(0.32D, 0.05D, 0.15D);
            } else if (speed > cruiseSpeed * 1.18D) {
                nextVel = nextVel.scale((cruiseSpeed * 1.18D) / speed);
            }
            rig.velocity = nextVel;
            rig.headPos = rig.headPos.add(rig.velocity);
        }
        rig.history.add(new Vec3(rig.headPos.x, rig.headPos.y, rig.headPos.z));
        while (rig.history.size() > S2CChordCompanionSnapshotPacket.MAX_RIBBON_SAMPLES) {
            rig.history.remove(0);
        }

        // True body-ramming collision check: damage only triggers when prevPos -> headPos
        // actually collides with or passes through the target's expanded hitbox.
        if (cooldownReady && target != null && rig.recoveryTicks <= 0
                && ChordPipelineEngine.isValidTargetForPlayer(player, target)) {
            AABB hitBox = target.getBoundingBox().inflate(0.55D);
            boolean rammed = hitBox.contains(rig.headPos)
                    || hitBox.contains(rig.prevPos)
                    || hitBox.clip(rig.prevPos, rig.headPos).isPresent();
            if (rammed) {
                performPersistentPierce(player, rig, level, rig.prevPos, rig.headPos, target);
                rig.pendingRequests = 0;
                rig.pendingOrigin = null;
                rig.pendingTargetId = -1;
                // Blast straight through the other side of the mob at speed, then let the
                // recovery steering lift it smoothly instead of snapping direction or braking.
                Vec3 passDir = rig.velocity.lengthSqr() > 1.0E-4D
                        ? rig.velocity.normalize()
                        : target.getBoundingBox().getCenter().subtract(rig.prevPos).normalize();
                if (passDir.lengthSqr() < 1.0E-4D) {
                    passDir = new Vec3(0.0D, 0.0D, 1.0D);
                }
                double exitSpeed = Math.max(0.82D, Math.min(1.05D, rig.velocity.length()));
                rig.velocity = passDir.normalize().scale(exitSpeed);
                rig.recoveryTicks = RIBBON_PASS_RECOVERY_TICKS;
                rig.phase = 2;
            }
        }
    }

    @Nullable
    private static LivingEntity getMarkedTarget(UUID ownerId, ServerLevel level) {
        RibbonMark mark = RIBBON_MARKS.get(ownerId);
        if (mark == null || !isRibbonMarkActive(mark.expireTick, serverTick)) {
            return null;
        }
        if (mark.target != null && mark.target.isAlive() && !mark.target.isRemoved()
                && mark.target.level() == level) {
            return mark.target;
        }
        return null;
    }

    @Nullable
    private static LivingEntity findLivingById(ServerLevel level, int entityId) {
        var entity = level.getEntity(entityId);
        return entity instanceof LivingEntity living && living.isAlive() ? living : null;
    }

    @Nullable
    private static LivingEntity preferredRibbonTarget(ServerPlayer player, RibbonRig rig,
                                                       Vec3 origin) {
        double range = Math.max(2.0D, ChordConfig.prismRibbonRange());
        LivingEntity marked = getMarkedTarget(player.getUUID(),
                (ServerLevel) player.level());
        if (marked != null && marked.isAlive()
                && marked.distanceToSqr(player) <= range * range) {
            return marked;
        }
        return ChordPipelineEngine.findNearestHostileTarget(player, origin, range);
    }

    private static Vec3 computeRibbonSkyGoal(ServerPlayer player, RibbonRig rig) {
        double yawOffset = (rig.ownerEntityId * 0.73D) % (Math.PI * 2.0D);
        // 1) Crouch nuzzle easter egg: immediately swoop down and coil gently around the owner.
        if (player.isCrouching()) {
            double a = rig.phaseTicks * 0.17D + yawOffset;
            double r = 1.15D + Math.sin(a * 0.6D) * 0.18D;
            double y = 0.75D + (Math.sin(a * 0.55D) * 0.5D + 0.5D) * 1.15D;
            return player.position().add(Math.cos(a) * r, y, Math.sin(a) * r);
        }
        // 2) Running / sprinting wave-glide escort along the player's travel direction.
        Vec3 move = player.getDeltaMovement();
        double horizSq = move.x * move.x + move.z * move.z;
        if (horizSq > 0.14D * 0.14D && !rig.coiling) {
            Vec3 fwd = new Vec3(move.x, 0.0D, move.z).normalize();
            Vec3 right = new Vec3(-fwd.z, 0.0D, fwd.x);
            double w = rig.phaseTicks * 0.14D + yawOffset;
            double lateral = Math.sin(w) * 2.2D;
            double forward = 1.6D + Math.cos(w * 0.7D) * 1.4D;
            double height = 2.0D + Math.sin(w * 1.35D) * 0.85D;
            return player.position()
                    .add(fwd.scale(forward))
                    .add(right.scale(lateral))
                    .add(0.0D, height, 0.0D);
        }
        // 3) Playful close spiral-coil around owner (waist -> shoulder -> crown).
        if (rig.coiling) {
            double a = rig.phaseTicks * 0.15D + yawOffset;
            double progress = Math.min(1.0D, rig.moodTicks / 75.0D);
            double r = 1.35D + Math.sin(progress * Math.PI) * 0.35D;
            double y = 0.75D + Math.sin(progress * Math.PI) * 1.55D + Math.sin(a * 1.2D) * 0.25D;
            return player.position().add(Math.cos(a) * r, y, Math.sin(a) * r);
        }
        // 4) Free high-sky soaring figure-eight / Lissajous loops.
        double t = rig.phaseTicks * 0.068D;
        double rx = 4.6D + Math.sin(t * 0.61D + yawOffset) * 2.4D;
        double rz = 4.6D + Math.cos(t * 0.47D + yawOffset) * 2.4D;
        double skyY = 4.3D + Math.sin(t * 0.93D + 0.8D) * 1.9D + Math.cos(t * 0.37D) * 0.7D;
        double ox = Math.cos(t * 0.85D + yawOffset) * rx + Math.sin(t * 1.41D) * 1.4D;
        double oz = Math.sin(t * 0.67D + yawOffset) * rz + Math.cos(t * 1.19D) * 1.4D;
        return player.position().add(ox, skyY, oz);
    }

    private static void performPersistentPierce(ServerPlayer player, RibbonRig rig,
                                                ServerLevel level, Vec3 start, Vec3 impactPos,
                                                LivingEntity primary) {
        Vec3 end = impactPos != null ? impactPos : primary.getBoundingBox().getCenter();
        double radius = 0.85D;
        List<LivingEntity> victims = ChordPipelineEngine.findTargetsAlongSegmentForPlayer(
                player, level, start, end, radius);
        if (victims.isEmpty()) {
            victims = List.of(primary);
        }
        LivingEntity marked = getMarkedTarget(player.getUUID(), level);
        int markTargetId = marked != null ? marked.getId() : -1;
        float raw = ChordPipelineEngine.resolveBaseDamage(player)
                * (float) ChordConfig.prismRibbonDamageMultiplier();
        List<ChordRelicType> chain = ChordCuriosHelper.getOrderedChordChain(player);
        float cooldown = 1.0F;
        int budget = Math.max(1, ChordConfig.branchBudget());
        ChordChainTicket rootTicket = ChordChainDispatcher.issueRootFromSlot(player, chain,
                chain.indexOf(ChordRelicType.PRISM_RIBBON),
                budget, 1.0F, cooldown, ChordPipelineEngine.resolveBaseDamage(player),
                1.0F, 1.0F, ChordRelicType.PRISM_RIBBON.primaryColor(),
                ChordRelicType.PRISM_RIBBON.domain().ordinal(), true, true, false,
                ChainAnchor.emitterPath(end, primary.getId()));
        for (LivingEntity victim : victims) {
            float damage = ribbonDamageAgainstMark(raw, victim.getId() == markTargetId);
            ChordPipelineEngine.dealEffectDamage(player, victim, damage, false);
        }
        if (rootTicket != null) {
            int slice = Math.max(1, Math.min(ChordConfig.procMaxSecondaryBranches() + 1,
                    rootTicket.rootBudget().remainingBranches()));
            ChordChainDispatcher.advance(rootTicket, player, primary, end,
                    slice, ChordPipelineEngine.resolveBaseDamage(player));
        }
        // Physical ramming hit: do NOT spawn a separate magic beam projectile from the head.
        level.playSound(null, end.x, end.y, end.z,
                SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.PLAYERS, 0.5F, 1.35F);
        rig.lastPierceTick = serverTick;
        rig.phase = 2;
    }

    // ------------------------------------------------------------------
    // Snapshot broadcast / cleanup
    // ------------------------------------------------------------------

    static boolean hasRig(UUID id) {
        return YOYO_RIGS.containsKey(id) || CHAKRAM_RIGS.containsKey(id) || RIBBON_RIGS.containsKey(id);
    }

    private static void maybeBroadcast(ServerPlayer player) {
        UUID ownerId = player.getUUID();
        boolean active = YOYO_RIGS.containsKey(ownerId) || CHAKRAM_RIGS.containsKey(ownerId)
                || RIBBON_RIGS.containsKey(ownerId)
                || ChordFlailManager.isActive(ownerId);
        if (!active) {
            if (LAST_SENT_NON_EMPTY.contains(ownerId)) {
                sendOwnerSnapshot(player, serverTick, true);
            }
            return;
        }
        if (serverTick % SNAPSHOT_BROADCAST_INTERVAL_TICKS == 0L) {
            sendOwnerSnapshot(player, serverTick, true);
        }
    }

    public static S2CChordCompanionSnapshotPacket buildSnapshot(ServerPlayer owner, long now) {
        UUID ownerId = owner.getUUID();
        int stateVersion = (int) Math.min(Integer.MAX_VALUE, Math.max(1L, now & 0x7FFFFFFFL));
        List<S2CChordCompanionSnapshotPacket.YoyoSnapshot> yoyos = new ArrayList<>();
        List<S2CChordCompanionSnapshotPacket.CounterweightSnapshot> weights = new ArrayList<>();
        YoyoRig yoyoRig = YOYO_RIGS.get(ownerId);
        if (yoyoRig != null) {
            for (YoyoUnit unit : yoyoRig.yoyos) {
                yoyos.add(new S2CChordCompanionSnapshotPacket.YoyoSnapshot(unit.id,
                        unit.style.ordinal(), (float) unit.pos.x, (float) unit.pos.y,
                        (float) unit.pos.z, unit.yaw, (int) Math.max(0, now - unit.spawnTick)));
            }
            for (CounterweightUnit weight : yoyoRig.weights) {
                weights.add(new S2CChordCompanionSnapshotPacket.CounterweightSnapshot(
                        weight.id, weight.slotIndex, weight.phase,
                        (float) weight.pos.x, (float) weight.pos.y, (float) weight.pos.z));
            }
        }
        ChakramRig chakramRig = CHAKRAM_RIGS.get(ownerId);
        S2CChordCompanionSnapshotPacket.ChakramState chakram;
        if (chakramRig != null) {
            List<S2CChordCompanionSnapshotPacket.ChakramBladeSnapshot> blades = new ArrayList<>();
            for (ChakramBlade blade : chakramRig.blades) {
                blades.add(new S2CChordCompanionSnapshotPacket.ChakramBladeSnapshot(
                        blade.id, blade.instanceVersion,
                        (float) blade.pos.x, (float) blade.pos.y, (float) blade.pos.z,
                        (float) blade.velocity.x, (float) blade.velocity.y,
                        (float) blade.velocity.z, (byte) (blade.ageTicks & 0x7F),
                        blade.returning, blade.ageTicks, blade.targetId));
            }
            int decayRemaining = chakramRig.idleLayers <= 0 ? 0
                    : (int) Math.max(0L,
                    CHAKRAM_IDLE_DECAY_TICKS - (now - chakramRig.lastRenewTick));
            chakram = new S2CChordCompanionSnapshotPacket.ChakramState(
                    chakramRig.idleLayers, chakramRig.idlePhase, decayRemaining, blades);
        } else {
            chakram = S2CChordCompanionSnapshotPacket.ChakramState.empty();
        }
        S2CChordCompanionSnapshotPacket.FlailState flail =
                ChordFlailManager.snapshotFor(owner, now);
        RibbonRig ribbonRig = RIBBON_RIGS.get(ownerId);
        RibbonMark mark = RIBBON_MARKS.get(ownerId);
        boolean markActive = mark != null && isRibbonMarkActive(mark.expireTick, now);
        S2CChordCompanionSnapshotPacket.RibbonState ribbon;
        if (ribbonRig != null || markActive) {
            List<S2CChordCompanionSnapshotPacket.RibbonSample> samples = new ArrayList<>();
            if (ribbonRig != null) {
                int baseAge = ribbonRig.phaseTicks;
                for (int i = 0; i < ribbonRig.history.size(); i++) {
                    Vec3 p = ribbonRig.history.get(i);
                    samples.add(new S2CChordCompanionSnapshotPacket.RibbonSample(
                            (float) p.x, (float) p.y, (float) p.z,
                            Math.max(0, baseAge - (ribbonRig.history.size() - 1 - i))));
                }
            }
            ribbon = new S2CChordCompanionSnapshotPacket.RibbonState(
                    ribbonRig != null && ribbonRig.active,
                    ribbonRig == null ? 0.0F : (float) ribbonRig.headPos.x,
                    ribbonRig == null ? 0.0F : (float) ribbonRig.headPos.y,
                    ribbonRig == null ? 0.0F : (float) ribbonRig.headPos.z,
                    ribbonRig == null ? 0.0F : (float) ribbonRig.velocity.x,
                    ribbonRig == null ? 0.0F : (float) ribbonRig.velocity.y,
                    ribbonRig == null ? 0.0F : (float) ribbonRig.velocity.z,
                    ribbonRig == null ? (byte) 0 : ribbonRig.phase,
                    samples, markActive, markActive ? mark.targetId : -1,
                    markActive ? mark.hue : 0,
                    markActive ? (int) Math.min(Integer.MAX_VALUE, mark.expireTick) : 0);
        } else {
            ribbon = S2CChordCompanionSnapshotPacket.RibbonState.empty();
        }
        return new S2CChordCompanionSnapshotPacket(ownerId, owner.getId(), now, stateVersion,
                yoyos, weights, chakram, flail, ribbon);
    }

    public static void sendOwnerSnapshot(ServerPlayer owner, long now, boolean broadcast) {
        if (owner == null || !(owner.level() instanceof ServerLevel level)) {
            return;
        }
        S2CChordCompanionSnapshotPacket packet = buildSnapshot(owner, now);
        if (packet.isEmpty()) {
            if (LAST_SENT_NON_EMPTY.remove(owner.getUUID())) {
                ChordNetwork.sendCompanionSnapshotNearby(level, owner.position(), packet);
            }
            return;
        }
        LAST_SENT_NON_EMPTY.add(owner.getUUID());
        if (broadcast) {
            ChordNetwork.sendCompanionSnapshotNearby(level, owner.position(), packet);
        }
    }

    private static void sendDestroyedNearby(ServerPlayer owner, ResourceKey<Level> dimension) {
        if (owner == null || !(owner.level() instanceof ServerLevel level)) {
            return;
        }
        S2CChordCompanionSnapshotPacket empty = S2CChordCompanionSnapshotPacket.destroyed(
                owner.getUUID(), owner.getId(), serverTick,
                (int) Math.min(Integer.MAX_VALUE, Math.max(1L, serverTick & 0x7FFFFFFFL)));
        ChordNetwork.sendCompanionSnapshotNearby(level, owner.position(), empty);
        LAST_SENT_NON_EMPTY.remove(owner.getUUID());
    }

    /** Global cleanup path for silent disconnects, where no owner entity is left to locate. */
    public static void broadcastDestroyed(@Nullable MinecraftServer server,
                                         @Nullable UUID ownerId, int ownerEntityId) {
        if (server == null || ownerId == null) {
            return;
        }
        S2CChordCompanionSnapshotPacket empty = S2CChordCompanionSnapshotPacket.destroyed(
                ownerId, ownerEntityId, serverTick,
                (int) Math.min(Integer.MAX_VALUE, Math.max(1L, serverTick & 0x7FFFFFFFL)));
        for (ServerPlayer viewer : server.getPlayerList().getPlayers()) {
            if (viewer != null) {
                ChordNetwork.sendToPlayer(viewer, empty);
            }
        }
    }

    @SubscribeEvent
    public static void startTracking(PlayerEvent.StartTracking event) {
        if (event.getEntity() instanceof ServerPlayer viewer
                && event.getTarget() instanceof ServerPlayer owner && owner.level() == viewer.level()) {
            ChordNetwork.sendToPlayer(viewer, buildSnapshot(owner, serverTick));
        }
    }

    private static void syncVisibleTo(ServerPlayer viewer) {
        if (viewer == null || !(viewer.level() instanceof ServerLevel level)) {
            return;
        }
        for (ServerPlayer other : level.players()) {
            if (other == null || other == viewer || !other.isAlive()) {
                continue;
            }
            UUID id = other.getUUID();
            if (!YOYO_RIGS.containsKey(id) && !CHAKRAM_RIGS.containsKey(id)
                    && !RIBBON_RIGS.containsKey(id) && !ChordFlailManager.isActive(id)) {
                continue;
            }
            if (other.distanceToSqr(viewer) > 64.0D * 64.0D) {
                continue;
            }
            ChordNetwork.sendToPlayer(viewer, buildSnapshot(other, serverTick));
        }
    }

    private static void clearOwner(UUID ownerId, @Nullable ServerPlayer player) {
        boolean hadAny = YOYO_RIGS.remove(ownerId) != null
                | CHAKRAM_RIGS.remove(ownerId) != null
                | RIBBON_RIGS.remove(ownerId) != null;
        RIBBON_MARKS.remove(ownerId);
        if (hadAny && player != null) {
            if (player.getServer() != null) {
                broadcastDestroyed(player.getServer(), ownerId, player.getId());
            } else {
                sendDestroyedNearby(player, player.level().dimension());
            }
        }
        LAST_SENT_NON_EMPTY.remove(ownerId);
    }

    private static void clearAll() {
        YOYO_RIGS.clear();
        CHAKRAM_RIGS.clear();
        RIBBON_RIGS.clear();
        RIBBON_MARKS.clear();
        LAST_SENT_NON_EMPTY.clear();
        nextUnitId = 1;
    }

    public static synchronized void clearRuntimeState() {
        clearAll();
        serverTick = 0L;
    }

    // ------------------------------------------------------------------
    // Entity helpers
    // ------------------------------------------------------------------

    private static List<LivingEntity> targetsNear(ServerPlayer player, Vec3 center, double radius) {
        if (!(player.level() instanceof ServerLevel level) || center == null) {
            return List.of();
        }
        double r = Math.max(0.2D, radius);
        AABB box = new AABB(center.x - r, center.y - r, center.z - r,
                center.x + r, center.y + r, center.z + r);
        List<LivingEntity> result = new ArrayList<>();
        for (LivingEntity entity : level.getEntitiesOfClass(LivingEntity.class, box,
                e -> ChordPipelineEngine.isValidTargetForPlayer(player, e))) {
            if (entity.getBoundingBox().getCenter().distanceToSqr(center) <= r * r
                    || entity.position().distanceToSqr(center) <= r * r) {
                result.add(entity);
            }
        }
        return result;
    }

    private static Vec3 ownerHand(ServerPlayer player) {
        Vec3 look = player.getLookAngle();
        Vec3 right = new Vec3(-look.z, 0.0D, look.x);
        if (right.lengthSqr() < 1.0E-4D) {
            right = new Vec3(1.0D, 0.0D, 0.0D);
        }
        return player.getEyePosition().add(right.normalize().scale(0.35D))
                .add(look.scale(0.45D)).add(0.0D, -0.25D, 0.0D);
    }

    private static Vec3 ownerChest(ServerPlayer player) {
        return player.position().add(0.0D, player.getBbHeight() * 0.65D, 0.0D);
    }

    private static void sendFx(ServerLevel level, byte fxType, Vec3 from, Vec3 to,
                               int primaryColor, float scale, int durationTicks, int seed) {
        if (level == null || from == null || to == null) {
            return;
        }
        S2CChordFxPacket packet = new S2CChordFxPacket(fxType,
                from.x, from.y, from.z, to.x, to.y, to.z,
                primaryColor, ChordRelicType.PRISM_RIBBON.secondaryColor(),
                (byte) ChordRelicType.PRISM_RIBBON.domain().ordinal(), (byte) -1,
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

    // ------------------------------------------------------------------
    // Runtime state holders
    // ------------------------------------------------------------------

    private static final class YoyoRig {
        final int ownerEntityId;
        final List<YoyoUnit> yoyos = new ArrayList<>();
        final List<CounterweightUnit> weights = new ArrayList<>();
        final Map<Long, Long> contactCooldown = new HashMap<>();
        final Map<Integer, Integer> emeraldHits = new HashMap<>();
        @Nullable ChordChainTicket ticket;
        long lastChainRelayTick = -1L;
        long crimsonWindowStart = -1000L;
        float crimsonHealed = 0.0F;

        YoyoRig(int ownerEntityId) {
            this.ownerEntityId = ownerEntityId;
        }
    }

    private static final class YoyoUnit {
        final int id;
        final YoyoStyle style;
        final float phase;
        final long spawnTick;
        int ageTicks;
        int maxTicks;
        int targetId;
        Vec3 anchorPos;
        Vec3 pos = Vec3.ZERO;
        float yaw;

        YoyoUnit(int id, YoyoStyle style, Vec3 pos, float phase, long spawnTick,
                 int targetId, Vec3 anchorPos, int maxTicks) {
            this.id = id;
            this.style = style;
            this.pos = pos == null ? Vec3.ZERO : pos;
            this.phase = phase;
            this.spawnTick = spawnTick;
            this.targetId = targetId;
            this.anchorPos = anchorPos == null ? this.pos : anchorPos;
            this.maxTicks = Math.max(20, maxTicks);
        }
    }

    private static final class CounterweightUnit {
        final int id;
        final int slotIndex;
        final float phase;
        Vec3 pos = Vec3.ZERO;

        CounterweightUnit(int id, int slotIndex, float phase, Vec3 pos) {
            this.id = id;
            this.slotIndex = slotIndex;
            this.phase = phase;
            this.pos = pos == null ? Vec3.ZERO : pos;
        }
    }

    private static final class ChakramRig {
        final int ownerEntityId;
        final List<ChakramBlade> blades = new ArrayList<>();
        final Set<Integer> volleySettled = new HashSet<>();
        final Map<Integer, Float> volleyDamage = new HashMap<>();
        final Map<Integer, LivingEntity> volleyTargets = new HashMap<>();
        int idleLayers = 0;
        float idlePhase = 0.0F;
        long lastRenewTick = 0L;
        int instanceVersion = 0;
        int mainBladeId = -1;
        boolean mainInFlight = false;
        boolean mainChainSent = false;
        boolean sheathChimeArmed = false;
        long volleySettleAt = 0L;
        @Nullable ChordChainTicket ticket;

        ChakramRig(int ownerEntityId) {
            this.ownerEntityId = ownerEntityId;
        }
    }

    private static final class ChakramBlade {
        final int id;
        final int instanceVersion;
        final boolean main;
        final int slotIndex;
        Vec3 origin;
        Vec3 targetPos;
        final int targetId;
        final long launchTick;
        final int flightTicks;
        final float damage;
        final Set<Integer> hitTargets = new HashSet<>();
        Vec3 pos;
        Vec3 prevPos;
        Vec3 velocity = Vec3.ZERO;
        int delayTicks = 0;
        int ageTicks = 0;
        boolean returning = false;

        ChakramBlade(int id, int instanceVersion, boolean main, Vec3 origin, Vec3 targetPos,
                     int targetId, long launchTick, int flightTicks, float damage) {
            this(id, instanceVersion, main, origin, targetPos, targetId, launchTick, flightTicks, damage, 0, 0);
        }

        ChakramBlade(int id, int instanceVersion, boolean main, Vec3 origin, Vec3 targetPos,
                     int targetId, long launchTick, int flightTicks, float damage,
                     int slotIndex, int delayTicks) {
            this.id = id;
            this.instanceVersion = instanceVersion;
            this.main = main;
            this.slotIndex = slotIndex;
            this.origin = origin;
            this.targetPos = targetPos;
            this.targetId = targetId;
            this.launchTick = launchTick;
            this.flightTicks = Math.max(4, flightTicks);
            this.damage = damage;
            this.delayTicks = Math.max(0, delayTicks);
            this.pos = origin;
            this.prevPos = origin;
        }
    }

    private static final class RibbonRig {
        final int ownerEntityId;
        boolean active = false;
        Vec3 headPos = Vec3.ZERO;
        Vec3 prevPos = Vec3.ZERO;
        Vec3 velocity = Vec3.ZERO;
        byte phase = 0;
        int phaseTicks = 0;
        int recoveryTicks = 0;
        int moodTicks = 0;
        boolean coiling = false;
        boolean hadCombat = false;
        final List<Vec3> history = new ArrayList<>();
        long lastPierceTick = -1L;
        int lastMarkHue = -1;
        int pendingRequests = 0;
        @Nullable Vec3 pendingOrigin;
        int pendingTargetId = -1;
        @Nullable ChordChainTicket ticket;

        RibbonRig(int ownerEntityId) {
            this.ownerEntityId = ownerEntityId;
        }
    }

    private static final class RibbonMark {
        final int targetId;
        @Nullable final LivingEntity target;
        final int hue;
        final long expireTick;

        RibbonMark(int targetId, @Nullable LivingEntity target, int hue, long expireTick) {
            this.targetId = targetId;
            this.target = target;
            this.hue = hue;
            this.expireTick = expireTick;
        }
    }
}

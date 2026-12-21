package com.chordmod.chord.core;

import com.chordmod.chord.config.ChordConfig;
import com.chordmod.chord.network.ChordNetwork;
import com.chordmod.chord.network.S2CChordFxPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Server-side manager for Hollow Spindle's single weaving core per player.
 *
 * <p>Rules locked by the v0.6.0 design review:</p>
 * <ul>
 *   <li>At most one weaving core per player at a time; initial 1 layer; max 8 layers.</li>
 *   <li>Direct active player hit adds +2 layers; derived chain hits add at most +1 layer
 *       every 6 ticks; one {@code rootAttackId} may contribute at most 3 layers in total.</li>
 *   <li>Domain auto slashes never feed the spindle.</li>
 *   <li>Full stacks and the 3.0s countdown share {@link #fireSpindleOnce(ServerPlayer, SpindleState)},
 *       protected by an atomic one-shot {@link SpindleState#fired} flag so it can never double-fire.</li>
 * </ul>
 */
public final class ChordSpindleManager {
    private static final Map<UUID, SpindleState> SPINDLES = new HashMap<>();

    private ChordSpindleManager() {
    }

    public static final class SpindleState {
        public long startTick;
        public long expireTick;
        public int layers = 1;
        public long lastDerivedChargeTick;
        public final Map<Long, Integer> rootAttackContrib = new HashMap<>();
        public final AtomicBoolean fired = new AtomicBoolean(false);

        /** Ticket anchored at the spindle's own chain slot. */
        public final ChordChainTicket ticket;

        SpindleState(ChordChainTicket ticket) {
            this.ticket = ticket;
        }
        public int inheritedColor = -1;
        public int inheritedDomainOrdinal = -1;
        public float scale = 1.0F;
        public float procMult = 1.0F;
        public float bonusDamageMultiplier = 1.0F;
        public float bladeDamageMultiplier = 1.0F;
        public float baseDamage = 6.0F;
        public ResourceKey<Level> dimension;
        public long ownerRootAttackId;

        /** Compatibility view of the immutable remaining downstream suffix. */
        public List<ChordRelicType> downstreamChain() {
            return ticket == null ? List.of() : ticket.remainingChain();
        }
    }

    /**
     * Pure layer gain calculation, exposed for lightweight unit tests.
     *
     * @return the actual number of layers that may be added (never negative).
     */
    public static int computeLayerGain(int currentLayers, int requestedGain,
                                       int rootContributed, int maxGainPerRootAttack, int maxStacks) {
        int stackRoom = Math.max(0, maxStacks - currentLayers);
        int rootRoom = Math.max(0, maxGainPerRootAttack - rootContributed);
        int requested = Math.max(0, requestedGain);
        return Math.min(requested, Math.min(stackRoom, rootRoom));
    }

    public static boolean isDerivedGainReady(long currentTick, long lastDerivedGainTick, int intervalTicks) {
        return currentTick - lastDerivedGainTick >= Math.max(1, intervalTicks);
    }

    public static boolean tryMarkFired(AtomicBoolean fired) {
        return fired.compareAndSet(false, true);
    }

    public static boolean isChargeSourceAllowed(@Nullable ChordPipelineEngine.TriggerSource source,
                                                boolean forbidSpindleCharge) {
        if (forbidSpindleCharge || source == null) {
            return false;
        }
        return source == ChordPipelineEngine.TriggerSource.ACTIVE_HIT
                || source == ChordPipelineEngine.TriggerSource.AIR_SWING
                || source == ChordPipelineEngine.TriggerSource.METRONOME;
    }

    /** Only direct active hits and air-swing first real hits may ever grant Overdrive charge. */
    public static boolean allowsOverdriveCharge(@Nullable ChordPipelineEngine.TriggerSource source,
                                                boolean forbidOverdriveCharge) {
        if (forbidOverdriveCharge || source == null) {
            return false;
        }
        return source == ChordPipelineEngine.TriggerSource.ACTIVE_HIT
                || source == ChordPipelineEngine.TriggerSource.AIR_SWING;
    }

    static SpindleState selectCore(SpindleState existing, ChordChainTicket ticket) {
        return existing != null && !existing.fired.get() ? existing : new SpindleState(ticket);
    }

    public static SpindleState ensureCore(ServerPlayer player, @Nullable ChordChainTicket ticket,
                                          long tick) {
        if (!ChordChainDispatcher.live(ticket, player)
                || ticket.chainSnapshot().get(ticket.sourceIndex()) != ChordRelicType.HOLLOW_SPINDLE) {
            return null;
        }
        UUID id = player.getUUID();
        SpindleState existing = SPINDLES.get(id);
        if (existing != null) validateCore(player, existing);
        SpindleState state = selectCore(existing, ticket);
        if (state == existing) return state;
        state.startTick = tick;
        state.expireTick = tick + Math.max(1, ChordConfig.spindleDurationTicks());
        state.layers = 1;
        state.lastDerivedChargeTick = tick - Math.max(1, ChordConfig.spindleDerivedGainIntervalTicks());
        state.inheritedColor = ticket.inheritedColor() >= 0
                ? ticket.inheritedColor() : ChordRelicType.HOLLOW_SPINDLE.primaryColor();
        state.inheritedDomainOrdinal = ticket.inheritedDomainOrdinal() >= 0
                ? ticket.inheritedDomainOrdinal()
                : ChordRelicType.HOLLOW_SPINDLE.domain().ordinal();
        state.scale = ticket.scale();
        state.procMult = ticket.procMult();
        state.bonusDamageMultiplier = ticket.bonusDamageMultiplier();
        state.bladeDamageMultiplier = ticket.bladeDamageMultiplier();
        state.baseDamage = ticket.baseDamage();
        state.dimension = ticket.dimension() != null
                ? ticket.dimension() : player.level().dimension();
        state.ownerRootAttackId = ticket.rootChainId();
        SPINDLES.put(id, state);
        broadcastOrb(player, state, tick);
        playLayeredSound(player, state, tick);
        return state;
    }

    static boolean validateCore(ServerPlayer player, SpindleState state) {
        if (ChordChainDispatcher.live(state.ticket, player)) return true;
        state.fired.set(true);
        SPINDLES.remove(player.getUUID(), state);
        return false;
    }

    public static void onDirectActiveHit(ServerPlayer player, long rootAttackId, long tick) {
        if (player == null) {
            return;
        }
        SpindleState state = SPINDLES.get(player.getUUID());
        if (state == null || state.fired.get() || !validateCore(player, state)) {
            return;
        }
        if (tick >= state.expireTick) {
            fireSpindleOnce(player, state);
            return;
        }
        addCharge(player, state, rootAttackId, Math.max(0, ChordConfig.spindleActiveHitGain()), tick);
    }

    public static void onDerivedHit(ServerPlayer player, long rootAttackId,
                                    @Nullable ChordPipelineEngine.TriggerSource source, boolean forbidSpindleCharge,
                                    long tick) {
        if (player == null || !isChargeSourceAllowed(source, forbidSpindleCharge)) {
            return;
        }
        SpindleState state = SPINDLES.get(player.getUUID());
        if (state == null || state.fired.get() || !validateCore(player, state)) {
            return;
        }
        if (tick >= state.expireTick) {
            fireSpindleOnce(player, state);
            return;
        }
        int interval = Math.max(1, ChordConfig.spindleDerivedGainIntervalTicks());
        if (!isDerivedGainReady(tick, state.lastDerivedChargeTick, interval)) {
            return;
        }
        int gained = addCharge(player, state, rootAttackId, 1, tick);
        if (gained > 0) {
            state.lastDerivedChargeTick = tick;
        }
    }

    private static int addCharge(ServerPlayer player, SpindleState state, long rootAttackId,
                                 int requestedGain, long tick) {
        if (state == null || state.fired.get() || requestedGain <= 0) {
            return 0;
        }
        int maxStacks = Math.max(1, ChordConfig.spindleMaxStacks());
        int maxPerRoot = Math.max(0, ChordConfig.spindleMaxGainPerRootAttack());
        int contributed = state.rootAttackContrib.getOrDefault(rootAttackId, 0);
        int gained = computeLayerGain(state.layers, requestedGain, contributed, maxPerRoot, maxStacks);
        if (gained <= 0) {
            return 0;
        }
        state.layers += gained;
        state.rootAttackContrib.put(rootAttackId, contributed + gained);
        state.ownerRootAttackId = rootAttackId;
        broadcastOrb(player, state, tick);
        playLayeredSound(player, state, tick);
        if (state.layers >= maxStacks) {
            fireSpindleOnce(player, state);
        }
        return gained;
    }

    /**
     * Shared one-shot release path for both full stacks and countdown expiry.
     */
    public static boolean fireSpindleOnce(ServerPlayer player, SpindleState state) {
        if (state == null || player == null || !validateCore(player, state)
                || !tryMarkFired(state.fired)) {
            return false;
        }
        SPINDLES.remove(player.getUUID(), state);
        ChordPipelineEngine.executeSpindleFire(player, state);
        return true;
    }

    public static void onServerTick(@Nullable MinecraftServer server, long tick) {
        if (SPINDLES.isEmpty()) {
            return;
        }
        if (server == null) {
            clearAll();
            return;
        }
        List<Map.Entry<UUID, SpindleState>> snapshot = new ArrayList<>(SPINDLES.entrySet());
        for (Map.Entry<UUID, SpindleState> entry : snapshot) {
            SpindleState state = entry.getValue();
            if (state == null || state.fired.get()) {
                SPINDLES.remove(entry.getKey(), state);
                continue;
            }
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            if (player == null || !player.isAlive() || player.isSpectator()) {
                SPINDLES.remove(entry.getKey(), state);
                state.fired.set(true);
                continue;
            }
            if (!validateCore(player, state)) continue;
            if (tick >= state.expireTick) {
                fireSpindleOnce(player, state);
            }
        }
    }

    public static void clearPlayer(@Nullable UUID playerId) {
        if (playerId == null) {
            return;
        }
        SpindleState removed = SPINDLES.remove(playerId);
        if (removed != null) {
            removed.fired.set(true);
        }
    }

    public static void clearAll() {
        for (SpindleState state : SPINDLES.values()) {
            state.fired.set(true);
        }
        SPINDLES.clear();
    }

    private static void broadcastOrb(ServerPlayer player, SpindleState state, long tick) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        Vec3 anchor = player.position().add(0.0D, 1.0D, 0.0D);
        int maxStacks = Math.max(1, ChordConfig.spindleMaxStacks());
        float layerRatio = Math.max(0.0F, Math.min(1.0F, state.layers / (float) maxStacks));
        int remainingTicks = Math.max(1, (int) (state.expireTick - tick));
        int seed = (state.layers << 24) | (player.getId() & 0xFFFFFF);
        S2CChordFxPacket packet = new S2CChordFxPacket(
                S2CChordFxPacket.FX_HOLLOW_SPINDLE_ORB,
                anchor.x, anchor.y, anchor.z,
                anchor.x, anchor.y, anchor.z,
                ChordRelicType.HOLLOW_SPINDLE.primaryColor(),
                ChordRelicType.HOLLOW_SPINDLE.secondaryColor(),
                (byte) ChordRelicType.HOLLOW_SPINDLE.domain().ordinal(),
                (byte) state.inheritedDomainOrdinal,
                layerRatio, remainingTicks, seed);
        ChordNetwork.sendFxNearby(level, anchor, packet);
    }

    private static void playLayeredSound(ServerPlayer player, SpindleState state, long tick) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        float volume = (float) ChordConfig.soundVolumeMultiplier();
        if (volume <= 0.0F) {
            return;
        }
        Vec3 pos = player.position().add(0.0D, 1.0D, 0.0D);
        float pitch = 1.0F + Math.min(1.0F, state.layers * 0.09F);
        level.playSound(null, pos.x, pos.y, pos.z, SoundEvents.AMETHYST_BLOCK_CHIME,
                SoundSource.PLAYERS, volume * 0.55F, pitch);
        level.playSound(null, pos.x, pos.y, pos.z, SoundEvents.NOTE_BLOCK_CHIME.value(),
                SoundSource.PLAYERS, volume * 0.45F, pitch + 0.15F);
    }
}

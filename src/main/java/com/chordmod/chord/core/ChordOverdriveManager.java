package com.chordmod.chord.core;

import com.chordmod.chord.config.ChordConfig;
import com.chordmod.chord.network.ChordNetwork;
import com.chordmod.chord.network.S2CChordFxPacket;
import com.chordmod.chord.network.S2CChordHudStatePacket;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Global Overdrive ("满弦") unlock + charge + active timer state manager.
 *
 * <p>Only direct player attacks and the first real hit of an air-swing starter
 * call {@link #onActiveAttackTrigger(ServerPlayer)}. Derived Chord damage, domain
 * auto slashes and metronome auto-triggers never grant Overdrive charge.</p>
 *
 * <p>v0.6.0 domain takeover: when reaching max charge, the earliest
 * {@link ChordRelicType#isDomainKeystone()} relic in the ordered Curios chain takes
 * over the Full-Chord window. {@link ChordRelicType#SEVERED_COURT} activates its
 * fixed-radius court around the caster's feet, performs periodic guaranteed slash
 * damage and a controlled round-robin blade resonance every two slash rounds.</p>
 */
public final class ChordOverdriveManager {
    private static final String UNLOCKED_TAG = "chord_overdrive_unlocked";
    private static final int HUD_SYNC_INTERVAL_TICKS = 4;

    private static final Map<UUID, PlayerState> STATES = new HashMap<>();
    private static long serverTick = 0L;

    private ChordOverdriveManager() {
    }

    private static final class PlayerState {
        boolean unlocked;
        int charge;
        int activeTicks;
        int activeDurationTicks;
        @Nullable
        ChordRelicType activeDomain;
        @Nullable
        Vec3 domainCenter;
        @Nullable
        ResourceKey<Level> domainDimension;
        int domainTickCounter;
        int domainRoundCounter;
        int domainSlashStyleCounter;
        int domainRoundRobinIndex;
    }

    public static boolean isUnlocked(ServerPlayer player) {
        if (player == null) {
            return false;
        }
        return getState(player).unlocked;
    }

    public static boolean isOverdriveActive(ServerPlayer player) {
        if (player == null) {
            return false;
        }
        return getState(player).activeTicks > 0;
    }

    public static boolean isDomainActive(@Nullable ServerPlayer player, @Nullable ChordRelicType domain) {
        if (player == null || domain == null) {
            return false;
        }
        PlayerState state = STATES.get(player.getUUID());
        return state != null && state.activeTicks > 0 && state.activeDomain == domain
                && state.domainCenter != null;
    }

    /**
     * Unlocks Overdrive for the player. Returns true only when this call performed
     * the first-time unlock (the key item consumes itself in that case).
     */
    public static boolean unlock(ServerPlayer player) {
        return unlock(player, true);
    }

    /**
     * Overload used by the key item, which plays its own volume-scaled feedback sound.
     */
    public static boolean unlock(ServerPlayer player, boolean playSoundFeedback) {
        if (player == null) {
            return false;
        }
        PlayerState state = getState(player);
        if (state.unlocked) {
            player.displayClientMessage(Component.literal("[Chord] 已解锁「满弦」系统，无需重复消耗满弦音钥。"), false);
            syncHud(player);
            return false;
        }

        writeUnlocked(player, true);
        state.unlocked = true;
        state.charge = 0;
        state.activeTicks = 0;
        state.activeDurationTicks = 0;
        clearDomainState(state);

        if (playSoundFeedback && player.level() instanceof ServerLevel level) {
            playConfiguredSound(level, player, SoundEvents.AMETHYST_BLOCK_CHIME, 1.0F, 1.5F);
            playConfiguredSound(level, player, SoundEvents.BEACON_ACTIVATE, 1.0F, 1.35F);
        }
        sendOverdriveBurst(player, false);
        player.displayClientMessage(Component.literal(
                "[Chord] 已解锁「满弦」系统！主动命中或空挥剑气首次命中将累计充能，充满后进入 "
                        + formatDurationSeconds(ChordConfig.durationTicks()) + " 秒满弦窗口（领域核心会接管该窗口）。"), false);
        syncHud(player);
        return true;
    }

    /**
     * Called only for direct active attacks from a player and the first real hit of an
     * air-swing starter. Derived Chord damage, domain auto slashes and metronome
     * automatic chain triggers must never call this method.
     */
    public static void onActiveAttackTrigger(ServerPlayer player) {
        if (player == null) {
            return;
        }
        PlayerState state = getState(player);
        if (!state.unlocked || state.activeTicks > 0) {
            return;
        }
        int maxCharge = Math.max(1, ChordConfig.maxCharge());
        int chargePerHit = Math.max(1, ChordConfig.chargePerActiveHit());
        state.charge = Math.min(maxCharge, state.charge + chargePerHit);
        if (state.charge >= maxCharge) {
            state.charge = 0;
            startOverdriveWindow(player, state);
        }
        syncHud(player);
    }

    private static void startOverdriveWindow(ServerPlayer player, PlayerState state) {
        ServerLevel level = player.level() instanceof ServerLevel serverLevel ? serverLevel : null;
        int normalDuration = Math.max(1, ChordConfig.durationTicks());
        ChordRelicType keystone = findLeadingDomainKeystone(player);
        if (keystone == ChordRelicType.SEVERED_COURT && ChordConfig.isRelicEnabled(ChordRelicType.SEVERED_COURT)) {
            int domainDuration = Math.max(1, ChordConfig.severedCourtDurationTicks());
            state.activeTicks = domainDuration;
            state.activeDurationTicks = domainDuration;
            state.activeDomain = ChordRelicType.SEVERED_COURT;
            state.domainCenter = player.position();
            state.domainDimension = player.level().dimension();
            state.domainTickCounter = 0;
            state.domainRoundCounter = 0;
            state.domainSlashStyleCounter = 0;
            state.domainRoundRobinIndex = 0;
            if (level != null) {
                sendSeveredCourtDomainFx(player, state, level, domainDuration);
                // Deep metal-string snap: low bell + anvil + dark resonating amethyst.
                playConfiguredSound(level, player, SoundEvents.BELL_BLOCK, 1.0F, 0.55F);
                playConfiguredSound(level, player, SoundEvents.ANVIL_LAND, 0.75F, 0.65F);
                playConfiguredSound(level, player, SoundEvents.AMETHYST_BLOCK_RESONATE, 0.85F, 0.6F);
            }
            sendOverdriveBurst(player, true);
            player.displayClientMessage(Component.literal(
                    "[Chord] 断律庭领域展开！半径 " + String.format(Locale.ROOT, "%.1f",
                            ChordConfig.severedCourtRadius())
                            + " 格，持续 " + formatDurationSeconds(domainDuration)
                            + " 秒，领域内刃类饰品获得强化并周期性触发受控共鸣。"), false);
            return;
        }

        state.activeTicks = normalDuration;
        state.activeDurationTicks = normalDuration;
        clearDomainState(state);
        if (level != null) {
            playConfiguredSound(level, player, SoundEvents.AMETHYST_BLOCK_CHIME, 1.0F, 1.6F);
            playConfiguredSound(level, player, SoundEvents.BEACON_ACTIVATE, 0.9F, 1.45F);
        }
        sendOverdriveBurst(player, true);
        player.displayClientMessage(Component.literal(
                "[Chord] 满弦启动！接下来 " + formatDurationSeconds(normalDuration)
                        + " 秒主冷却大幅缩短、分叉预算翻倍，音效整体升调。"), false);
    }

    @Nullable
    private static ChordRelicType findLeadingDomainKeystone(ServerPlayer player) {
        List<ChordRelicType> chain = ChordCuriosHelper.getOrderedChordChain(player);
        for (ChordRelicType relic : chain) {
            if (relic != null && relic.isDomainKeystone() && ChordConfig.isRelicEnabled(relic)) {
                return relic;
            }
        }
        return null;
    }

    public static void syncHud(ServerPlayer player) {
        if (player == null) {
            return;
        }
        PlayerState state = getState(player);
        boolean active = state.activeTicks > 0;
        int maxCharge = Math.max(1, ChordConfig.maxCharge());
        int normalDuration = Math.max(1, ChordConfig.durationTicks());
        int activeDuration = active && state.activeDurationTicks > 0
                ? state.activeDurationTicks : normalDuration;
        float ratio;
        if (active) {
            ratio = Math.min(1.0F, Math.max(0.0F, state.activeTicks / (float) activeDuration));
        } else {
            ratio = Math.min(1.0F, Math.max(0.0F, state.charge / (float) maxCharge));
        }
        byte domainOrdinal = active && state.activeDomain != null
                ? (byte) state.activeDomain.ordinal()
                : S2CChordHudStatePacket.NO_ACTIVE_DOMAIN;
        ChordNetwork.sendToPlayer(player, new S2CChordHudStatePacket(
                state.unlocked, ratio, active, state.activeTicks, activeDuration,
                maxCharge, domainOrdinal));
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        serverTick++;
        if (STATES.isEmpty()) {
            return;
        }
        MinecraftServer server = event.getServer();
        if (server == null) {
            return;
        }
        Iterator<Map.Entry<UUID, PlayerState>> iterator = STATES.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<UUID, PlayerState> entry = iterator.next();
            PlayerState state = entry.getValue();
            if (state.activeTicks <= 0) {
                if (state.activeDomain != null) {
                    clearDomainState(state);
                }
                continue;
            }
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            if (player == null) {
                continue;
            }
            if (!player.isAlive() || player.isSpectator()) {
                state.activeTicks = 0;
                state.activeDurationTicks = 0;
                clearDomainState(state);
                syncHud(player);
                continue;
            }
            state.activeTicks--;
            if (state.activeDomain != null) {
                boolean domainValid = player.level() instanceof ServerLevel level
                        && (state.domainDimension == null
                        || level.dimension().equals(state.domainDimension))
                        && state.domainCenter != null;
                if (!domainValid) {
                    state.activeTicks = 0;
                    state.activeDurationTicks = 0;
                    clearDomainState(state);
                    syncHud(player);
                    continue;
                }
                tickSeveredCourtDomain(player, state, (ServerLevel) player.level());
            }
            if (state.activeTicks <= 0) {
                state.activeTicks = 0;
                if (state.activeDomain != null) {
                    clearDomainState(state);
                }
                if (player.level() instanceof ServerLevel level) {
                    playConfiguredSound(level, player, SoundEvents.AMETHYST_BLOCK_RESONATE, 0.8F, 0.75F);
                }
                syncHud(player);
            } else if (serverTick % HUD_SYNC_INTERVAL_TICKS == 0) {
                syncHud(player);
            }
        }
    }

    private static void tickSeveredCourtDomain(ServerPlayer player, PlayerState state, ServerLevel level) {
        if (state.activeDomain != ChordRelicType.SEVERED_COURT || state.domainCenter == null) {
            return;
        }
        int period = Math.max(1, ChordConfig.severedCourtPeriodTicks());
        state.domainTickCounter++;
        if (state.domainTickCounter < period) {
            return;
        }
        state.domainTickCounter = 0;
        Vec3 center = state.domainCenter;
        double radius = Math.max(1.0D, ChordConfig.severedCourtRadius());
        int maxTargets = Math.max(1, ChordConfig.severedCourtMaxTargets());
        List<LivingEntity> targets = ChordPipelineEngine.findDomainTargets(player, center, radius, maxTargets);
        if (targets.isEmpty()) {
            state.domainRoundCounter++;
            return;
        }
        float baseDamage = ChordPipelineEngine.resolveBaseDamage(player);
        float slashDamage = baseDamage * (float) ChordConfig.severedCourtDamageMultiplier();
        for (LivingEntity target : targets) {
            if (target == null || !target.isAlive()) {
                continue;
            }
            int style = (state.domainSlashStyleCounter++ & 1);
            Vec3 targetCenter = target.getBoundingBox().getCenter();
            sendSeveredCourtSlashFx(level, targetCenter, style);
            ChordPipelineEngine.applyDomainSlashDamage(player, target, slashDamage);
        }
        playConfiguredSoundAt(level, center, SoundEvents.AMETHYST_BLOCK_CHIME, 0.35F, 0.85F);

        state.domainRoundCounter++;
        int roundEvery = Math.max(1, ChordConfig.severedCourtRoundRobinEveryRounds());
        if (state.domainRoundCounter % roundEvery == 0) {
            List<ChordRelicType> chain = ChordCuriosHelper.getOrderedChordChain(player);
            ChordRelicType blade = pickRoundRobinBlade(chain, state.domainRoundRobinIndex);
            if (blade != null) {
                state.domainRoundRobinIndex++;
                LivingEntity primary = targets.get(0);
                if (primary != null && primary.isAlive()) {
                    ChordPipelineEngine.triggerDomainBladeResonance(player, blade, chain,
                            primary, center, baseDamage);
                }
            }
        }
    }

    /**
     * Deterministic round-robin selection used by Severed Court's controlled resonance.
     * Only one blade relic is selected per resonance round.
     */
    @Nullable
    public static ChordRelicType pickRoundRobinBlade(@Nullable List<ChordRelicType> orderedChain,
                                                     int roundRobinIndex) {
        if (orderedChain == null || orderedChain.isEmpty()) {
            return null;
        }
        List<ChordRelicType> blades = new ArrayList<>();
        for (ChordRelicType relic : orderedChain) {
            if (relic != null && relic.isBlade() && ChordConfig.isRelicEnabled(relic)) {
                blades.add(relic);
            }
        }
        if (blades.isEmpty()) {
            return null;
        }
        int safeIndex = Math.floorMod(roundRobinIndex, blades.size());
        return blades.get(safeIndex);
    }

    private static void sendSeveredCourtDomainFx(ServerPlayer player, PlayerState state,
                                                 ServerLevel level, int durationTicks) {
        Vec3 center = state.domainCenter != null ? state.domainCenter : player.position();
        S2CChordFxPacket packet = new S2CChordFxPacket(
                S2CChordFxPacket.FX_SEVERED_COURT_DOMAIN,
                center.x, center.y, center.z,
                center.x, center.y, center.z,
                ChordRelicType.SEVERED_COURT.primaryColor(),
                ChordRelicType.SEVERED_COURT.secondaryColor(),
                (byte) ChordRelicType.SEVERED_COURT.domain().ordinal(), (byte) -1,
                (float) ChordConfig.severedCourtRadius(), Math.max(1, durationTicks), player.getId());
        ChordNetwork.sendFxNearby(level, center, packet);
    }

    private static void sendSeveredCourtSlashFx(ServerLevel level, Vec3 center, int styleBit) {
        int primary = (styleBit & 1) == 0 ? 0xBFE8FF : 0x8E1C2A;
        int secondary = (styleBit & 1) == 0 ? 0x6FD4FF : 0x3A0A12;
        S2CChordFxPacket packet = new S2CChordFxPacket(
                S2CChordFxPacket.FX_SEVERED_COURT_SLASH,
                center.x, center.y, center.z,
                center.x, center.y, center.z,
                primary, secondary,
                (byte) ChordRelicType.SEVERED_COURT.domain().ordinal(), (byte) -1,
                1.0F, 12, styleBit & 1);
        ChordNetwork.sendFxNearby(level, center, packet);
    }

    private static void clearDomainState(PlayerState state) {
        state.activeDomain = null;
        state.domainCenter = null;
        state.domainDimension = null;
        state.domainTickCounter = 0;
        state.domainRoundCounter = 0;
        state.domainSlashStyleCounter = 0;
        state.domainRoundRobinIndex = 0;
    }

    @SubscribeEvent
    public static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            getState(player);
            syncHud(player);
        }
    }

    @SubscribeEvent
    public static void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            PlayerState state = STATES.get(player.getUUID());
            if (state != null && state.activeDomain != null) {
                state.activeTicks = 0;
                state.activeDurationTicks = 0;
                clearDomainState(state);
            }
            ChordSpindleManager.clearPlayer(player.getUUID());
            syncHud(player);
        }
    }

    @SubscribeEvent
    public static void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            PlayerState state = getState(player);
            state.activeTicks = 0;
            state.activeDurationTicks = 0;
            clearDomainState(state);
            ChordSpindleManager.clearPlayer(player.getUUID());
            syncHud(player);
        }
    }

    @SubscribeEvent
    public static void onPlayerClone(PlayerEvent.Clone event) {
        if (event.getOriginal() instanceof ServerPlayer && event.getEntity() instanceof ServerPlayer) {
            if (readUnlocked(event.getOriginal())) {
                writeUnlocked(event.getEntity(), true);
            }
            STATES.remove(event.getEntity().getUUID());
            ChordSpindleManager.clearPlayer(event.getEntity().getUUID());
        }
    }

    @SubscribeEvent
    public static void onLivingDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            PlayerState state = STATES.get(player.getUUID());
            if (state != null) {
                state.activeTicks = 0;
                state.activeDurationTicks = 0;
                clearDomainState(state);
            }
            ChordSpindleManager.clearPlayer(player.getUUID());
            syncHud(player);
        }
    }

    @SubscribeEvent
    public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer) {
            STATES.remove(event.getEntity().getUUID());
            ChordSpindleManager.clearPlayer(event.getEntity().getUUID());
        }
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        STATES.clear();
        serverTick = 0L;
        ChordSpindleManager.clearAll();
    }

    private static PlayerState getState(ServerPlayer player) {
        UUID id = player.getUUID();
        PlayerState state = STATES.get(id);
        if (state == null) {
            state = new PlayerState();
            state.unlocked = readUnlocked(player);
            state.charge = 0;
            state.activeTicks = 0;
            state.activeDurationTicks = 0;
            STATES.put(id, state);
        } else if (!state.unlocked && readUnlocked(player)) {
            state.unlocked = true;
        }
        return state;
    }

    private static boolean readUnlocked(@Nullable Player player) {
        if (player == null) {
            return false;
        }
        CompoundTag persistent = player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        return persistent.getBoolean(UNLOCKED_TAG);
    }

    private static void writeUnlocked(Player player, boolean unlocked) {
        if (player == null) {
            return;
        }
        CompoundTag root = player.getPersistentData();
        CompoundTag persistent = root.getCompound(Player.PERSISTED_NBT_TAG);
        if (unlocked) {
            persistent.putBoolean(UNLOCKED_TAG, true);
        } else {
            persistent.remove(UNLOCKED_TAG);
        }
        root.put(Player.PERSISTED_NBT_TAG, persistent);
    }

    private static void sendOverdriveBurst(ServerPlayer player, boolean broadcast) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        Vec3 pos = player.position().add(0.0D, 1.0D, 0.0D);
        S2CChordFxPacket packet = new S2CChordFxPacket(
                S2CChordFxPacket.FX_OVERDRIVE_BURST,
                pos.x, pos.y, pos.z,
                pos.x, pos.y, pos.z,
                0xF5D76E, 0xA882FF,
                (byte) ChordDomain.CELESTIAL.ordinal(), (byte) -1,
                1.0F, 40, level.random.nextInt());
        if (broadcast) {
            ChordNetwork.sendFxNearby(level, pos, packet);
        } else {
            ChordNetwork.sendToPlayer(player, packet);
        }
    }

    private static void playConfiguredSound(ServerLevel level, Player player, SoundEvent sound,
                                            float volume, float pitch) {
        if (level == null || player == null) {
            return;
        }
        float adjustedVolume = volume * (float) ChordConfig.soundVolumeMultiplier();
        if (adjustedVolume <= 0.0F) {
            return;
        }
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                sound, SoundSource.PLAYERS, adjustedVolume, pitch);
    }

    private static void playConfiguredSoundAt(ServerLevel level, Vec3 pos, SoundEvent sound,
                                              float volume, float pitch) {
        if (level == null || pos == null || sound == null) {
            return;
        }
        float adjustedVolume = volume * (float) ChordConfig.soundVolumeMultiplier();
        if (adjustedVolume <= 0.0F) {
            return;
        }
        level.playSound(null, pos.x, pos.y, pos.z, sound, SoundSource.PLAYERS, adjustedVolume, pitch);
    }

    private static String formatDurationSeconds(int ticks) {
        double seconds = Math.max(0.05D, ticks / 20.0D);
        if (Math.abs(seconds - Math.rint(seconds)) < 1.0E-6D) {
            return Long.toString(Math.round(seconds));
        }
        return String.format(Locale.ROOT, "%.1f", seconds);
    }
}

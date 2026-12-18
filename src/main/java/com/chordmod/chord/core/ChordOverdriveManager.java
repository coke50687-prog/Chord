package com.chordmod.chord.core;

import com.chordmod.chord.config.ChordConfig;
import com.chordmod.chord.network.ChordNetwork;
import com.chordmod.chord.network.S2CChordFxPacket;
import com.chordmod.chord.network.S2CChordHudStatePacket;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Global Overdrive ("满弦") unlock + charge + active timer state manager.
 * Only direct player attacks grant charge; derived Chord damage and metronome
 * auto-triggers never call {@link #onActiveAttackTrigger(ServerPlayer)}.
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

        if (playSoundFeedback && player.level() instanceof ServerLevel level) {
            playConfiguredSound(level, player, SoundEvents.AMETHYST_BLOCK_CHIME, 1.0F, 1.5F);
            playConfiguredSound(level, player, SoundEvents.BEACON_ACTIVATE, 1.0F, 1.35F);
        }
        sendOverdriveBurst(player, false);
        player.displayClientMessage(Component.literal(
                "[Chord] 已解锁「满弦」系统！主动命中将累计充能，充满后进入 "
                        + formatDurationSeconds(ChordConfig.durationTicks()) + " 秒满弦无限火力。"), false);
        syncHud(player);
        return true;
    }

    /**
     * Called only for direct active attacks from a player. Derived Chord damage and
     * metronome automatic chain triggers must never call this method.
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
        int durationTicks = Math.max(1, ChordConfig.durationTicks());
        state.charge = Math.min(maxCharge, state.charge + chargePerHit);
        if (state.charge >= maxCharge) {
            state.charge = 0;
            state.activeTicks = durationTicks;
            if (player.level() instanceof ServerLevel level) {
                playConfiguredSound(level, player, SoundEvents.AMETHYST_BLOCK_CHIME, 1.0F, 1.6F);
                playConfiguredSound(level, player, SoundEvents.BEACON_ACTIVATE, 0.9F, 1.45F);
            }
            sendOverdriveBurst(player, true);
            player.displayClientMessage(Component.literal(
                    "[Chord] 满弦启动！接下来 " + formatDurationSeconds(durationTicks)
                            + " 秒主冷却大幅缩短、分叉预算翻倍，音效整体升调。"), false);
        }
        syncHud(player);
    }

    public static void syncHud(ServerPlayer player) {
        if (player == null) {
            return;
        }
        PlayerState state = getState(player);
        boolean active = state.activeTicks > 0;
        int maxCharge = Math.max(1, ChordConfig.maxCharge());
        int durationTicks = Math.max(1, ChordConfig.durationTicks());
        float ratio;
        if (active) {
            ratio = Math.min(1.0F, Math.max(0.0F, state.activeTicks / (float) durationTicks));
        } else {
            ratio = Math.min(1.0F, Math.max(0.0F, state.charge / (float) maxCharge));
        }
        ChordNetwork.sendToPlayer(player, new S2CChordHudStatePacket(
                state.unlocked, ratio, active, state.activeTicks, durationTicks));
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
                continue;
            }
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            if (player == null) {
                continue;
            }
            state.activeTicks--;
            if (state.activeTicks <= 0) {
                state.activeTicks = 0;
                if (player.level() instanceof ServerLevel level) {
                    playConfiguredSound(level, player, SoundEvents.AMETHYST_BLOCK_RESONATE, 0.8F, 0.75F);
                }
                syncHud(player);
            } else if (serverTick % HUD_SYNC_INTERVAL_TICKS == 0) {
                syncHud(player);
            }
        }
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
            syncHud(player);
        }
    }

    @SubscribeEvent
    public static void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            getState(player);
            syncHud(player);
        }
    }

    @SubscribeEvent
    public static void onPlayerClone(PlayerEvent.Clone event) {
        if (event.getOriginal() != null && event.getEntity() != null) {
            if (readUnlocked(event.getOriginal())) {
                writeUnlocked(event.getEntity(), true);
            }
            STATES.remove(event.getEntity().getUUID());
        }
    }

    @SubscribeEvent
    public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() != null) {
            STATES.remove(event.getEntity().getUUID());
        }
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        STATES.clear();
        serverTick = 0L;
    }

    private static PlayerState getState(ServerPlayer player) {
        UUID id = player.getUUID();
        PlayerState state = STATES.get(id);
        if (state == null) {
            state = new PlayerState();
            state.unlocked = readUnlocked(player);
            state.charge = 0;
            state.activeTicks = 0;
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

    private static String formatDurationSeconds(int ticks) {
        double seconds = Math.max(0.05D, ticks / 20.0D);
        if (Math.abs(seconds - Math.rint(seconds)) < 1.0E-6D) {
            return Long.toString(Math.round(seconds));
        }
        return String.format(Locale.ROOT, "%.1f", seconds);
    }
}

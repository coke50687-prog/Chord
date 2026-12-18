package com.chordmod.chord.core;

import com.chordmod.chord.config.ChordConfig;
import com.chordmod.chord.network.ChordNetwork;
import com.chordmod.chord.network.S2CChordFxPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.living.LivingKnockBackEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/**
 * Server-side Golden Bell guard manager.
 *
 * <p>Each player owns an independent activation window and cooldown window. A bell can
 * never be re-triggered while active or before its independent cooldown has elapsed, so
 * chaining relics cannot refresh or stack the guard. While active, incoming non-bypass
 * damage is reduced with a hard 0.25x floor, knockback is heavily capped, and a short
 * ripple cooldown prevents visual/sound spam.</p>
 */
public final class ChordBellManager {
    private static final int RIPPLE_VISUAL_INTERVAL_TICKS = 4;
    private static final float MIN_DAMAGE_MULTIPLIER = 0.25F;

    private static final Map<UUID, BellState> STATES = new HashMap<>();
    private static long serverTick = 0L;

    private ChordBellManager() {
    }

    private static final class BellState {
        long expireTick;
        long cooldownUntilTick;
        long lastRippleTick = -1000L;
        float scale = 1.0F;
        int primaryColor;
        int inheritedColor;
        byte domainOrdinal;
        byte inheritedDomainOrdinal;
    }

    public static boolean tryActivate(ServerPlayer player, float scale, int primaryColor, int inheritedColor,
                                      byte domainOrdinal, byte inheritedDomainOrdinal) {
        if (player == null || !player.isAlive()) {
            return false;
        }
        if (!(player.level() instanceof ServerLevel level)) {
            return false;
        }
        UUID playerId = player.getUUID();
        BellState state = STATES.get(playerId);
        if (state == null) {
            state = new BellState();
            STATES.put(playerId, state);
        }
        if (serverTick < state.cooldownUntilTick || serverTick < state.expireTick) {
            return false;
        }

        int duration = Math.max(1, ChordConfig.goldenBellDurationTicks());
        int cooldown = Math.max(0, ChordConfig.goldenBellCooldownTicks());
        state.expireTick = serverTick + duration;
        state.cooldownUntilTick = serverTick + cooldown;
        state.scale = Math.max(0.05F, scale);
        state.primaryColor = primaryColor;
        state.inheritedColor = inheritedColor;
        state.domainOrdinal = domainOrdinal;
        state.inheritedDomainOrdinal = inheritedDomainOrdinal;

        Vec3 feet = player.position();
        S2CChordFxPacket packet = new S2CChordFxPacket(
                S2CChordFxPacket.FX_GOLDEN_BELL_AURA,
                feet.x, feet.y, feet.z,
                feet.x, feet.y, feet.z,
                primaryColor, inheritedColor,
                domainOrdinal, inheritedDomainOrdinal,
                state.scale, duration, player.getId());
        ChordNetwork.sendFxNearby(level, feet, packet);
        playSound(level, feet, SoundEvents.BELL_BLOCK, 0.70F, 0.72F);
        return true;
    }

    public static boolean isActive(@Nullable ServerPlayer player) {
        if (player == null) {
            return false;
        }
        BellState state = STATES.get(player.getUUID());
        return state != null && serverTick < state.expireTick;
    }

    @SubscribeEvent
    public static void onLivingHurt(LivingHurtEvent event) {
        if (event.isCanceled()) {
            return;
        }
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        BellState state = STATES.get(player.getUUID());
        if (state == null || serverTick >= state.expireTick) {
            return;
        }
        float amount = event.getAmount();
        if (amount <= 0.0F) {
            return;
        }
        DamageSource source = event.getSource();
        if (source != null && (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)
                || source.is(DamageTypes.FELL_OUT_OF_WORLD)
                || source.is(DamageTypes.GENERIC_KILL))) {
            return;
        }

        double reduction = Math.max(0.0D, Math.min(0.75D, ChordConfig.goldenBellDamageReduction()));
        float multiplier = Math.max(MIN_DAMAGE_MULTIPLIER, 1.0F - (float) reduction);
        event.setAmount(amount * multiplier);

        if (serverTick - state.lastRippleTick >= RIPPLE_VISUAL_INTERVAL_TICKS) {
            state.lastRippleTick = serverTick;
            if (player.level() instanceof ServerLevel level) {
                Vec3 feet = player.position();
                S2CChordFxPacket ripple = new S2CChordFxPacket(
                        S2CChordFxPacket.FX_GOLDEN_BELL_RIPPLE,
                        feet.x, feet.y, feet.z,
                        feet.x, feet.y, feet.z,
                        state.primaryColor, state.inheritedColor,
                        state.domainOrdinal, state.inheritedDomainOrdinal,
                        1.0F, 12, player.getId());
                ChordNetwork.sendFxNearby(level, feet, ripple);
                playSound(level, feet, SoundEvents.BELL_BLOCK, 0.55F, 1.35F);
            }
        }
    }

    @SubscribeEvent
    public static void onLivingKnockBack(LivingKnockBackEvent event) {
        if (event.isCanceled()) {
            return;
        }
        LivingEntity entity = event.getEntity();
        if (!(entity instanceof ServerPlayer player)) {
            return;
        }
        if (!isActive(player)) {
            return;
        }
        event.setStrength(Math.min(0.15F, event.getStrength() * 0.25F));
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
        Iterator<Map.Entry<UUID, BellState>> iterator = STATES.entrySet().iterator();
        while (iterator.hasNext()) {
            BellState state = iterator.next().getValue();
            if (serverTick >= state.expireTick && serverTick >= state.cooldownUntilTick) {
                iterator.remove();
            }
        }
    }

    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        resetState();
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        resetState();
    }

    @SubscribeEvent
    public static void onLivingDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            STATES.remove(player.getUUID());
        }
    }

    @SubscribeEvent
    public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() != null) {
            STATES.remove(event.getEntity().getUUID());
        }
    }

    private static void resetState() {
        STATES.clear();
        serverTick = 0L;
    }

    private static void playSound(ServerLevel level, Vec3 pos, SoundEvent sound, float volume, float pitch) {
        if (level == null || pos == null || sound == null) {
            return;
        }
        float adjustedVolume = volume * (float) ChordConfig.soundVolumeMultiplier();
        if (adjustedVolume <= 0.0F) {
            return;
        }
        level.playSound(null, pos.x, pos.y, pos.z, sound, SoundSource.PLAYERS, adjustedVolume, pitch);
    }
}

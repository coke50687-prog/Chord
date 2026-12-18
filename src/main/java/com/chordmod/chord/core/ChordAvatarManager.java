package com.chordmod.chord.core;

import com.chordmod.chord.ChordMod;
import com.chordmod.chord.config.ChordConfig;
import com.chordmod.chord.network.ChordNetwork;
import com.chordmod.chord.network.S2CChordFxPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Server-side manager for the Divine Avatar ("请神法相") state.
 * The active state is tick-expiring, refreshes short light buffs on activation,
 * and performs the avatar's own cooldown-gated cleave whenever the player lands
 * an active melee hit, even while the main Chord chain is on cooldown.
 */
public final class ChordAvatarManager {
    private static final int MAX_BUFF_DURATION_TICKS = 120;
    private static final int CLEAVE_FX_DURATION_TICKS = 14;

    private static final Map<UUID, AvatarState> STATES = new HashMap<>();
    private static long serverTick = 0L;

    private ChordAvatarManager() {
    }

    private static final class AvatarState {
        long expireTick;
        float powerMult;
        float scale;
        int primaryColor;
        int inheritedColor;
        byte domainOrdinal;
        byte inheritedDomainOrdinal;
        long lastCleaveTick;
        int cleaveCounter;
    }

    public static void activate(ServerPlayer player, int durationTicks, float powerMult, float scale,
                                int primaryColor, int inheritedColor,
                                byte domainOrdinal, byte inheritedDomainOrdinal) {
        if (player == null) {
            return;
        }
        int duration = Math.max(1, durationTicks);
        UUID playerId = player.getUUID();
        AvatarState state = STATES.get(playerId);
        if (state == null) {
            state = new AvatarState();
            state.lastCleaveTick = serverTick - Math.max(0, ChordConfig.divineAvatarCleaveCooldownTicks());
            state.cleaveCounter = 0;
            STATES.put(playerId, state);
        }
        state.expireTick = serverTick + duration;
        state.powerMult = Math.max(0.0F, powerMult);
        state.scale = Math.max(0.05F, scale);
        state.primaryColor = primaryColor;
        state.inheritedColor = inheritedColor;
        state.domainOrdinal = domainOrdinal;
        state.inheritedDomainOrdinal = inheritedDomainOrdinal;

        int buffDuration = Math.max(1, Math.min(duration, MAX_BUFF_DURATION_TICKS));
        applyLightBuff(player, MobEffects.MOVEMENT_SPEED, buffDuration);
        applyLightBuff(player, MobEffects.DIG_SPEED, buffDuration);
    }

    private static void applyLightBuff(ServerPlayer player, net.minecraft.world.effect.MobEffect effect,
                                       int durationTicks) {
        MobEffectInstance current = player.getEffect(effect);
        if (current != null && (current.getAmplifier() > 0 || current.getDuration() > durationTicks)) {
            return;
        }
        player.addEffect(new MobEffectInstance(effect, durationTicks, 0));
    }

    public static boolean isActive(@Nullable ServerPlayer player) {
        if (player == null) {
            return false;
        }
        AvatarState state = STATES.get(player.getUUID());
        return state != null && serverTick < state.expireTick;
    }

    public static void onPlayerActiveAttack(@Nullable ServerPlayer player, @Nullable LivingEntity target,
                                            float baseDamage) {
        if (player == null || target == null || !player.isAlive() || !target.isAlive()) {
            return;
        }
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        AvatarState state = STATES.get(player.getUUID());
        if (state == null || serverTick >= state.expireTick) {
            return;
        }
        int cooldownTicks = Math.max(0, ChordConfig.divineAvatarCleaveCooldownTicks());
        if (serverTick - state.lastCleaveTick < cooldownTicks) {
            return;
        }
        state.lastCleaveTick = serverTick;
        float damage = Math.max(0.0F, baseDamage)
                * (float) ChordConfig.divineAvatarCleaveDamageMultiplier()
                * state.powerMult
                * (float) ChordConfig.globalDamageMultiplier();
        if (damage <= 0.0F) {
            return;
        }

        Vec3 from = player.position().add(0.0D, player.getBbHeight() * 0.65D, 0.0D);
        Vec3 impact = target.getBoundingBox().getCenter();
        int seed = (state.cleaveCounter++ & 1) == 0 ? 0 : 32768;
        S2CChordFxPacket packet = new S2CChordFxPacket(
                S2CChordFxPacket.FX_DIVINE_AVATAR_CLEAVE,
                from.x, from.y, from.z,
                impact.x, impact.y, impact.z,
                state.primaryColor, state.inheritedColor,
                state.domainOrdinal, state.inheritedDomainOrdinal,
                state.scale, CLEAVE_FX_DURATION_TICKS, seed);
        ChordNetwork.sendFxNearby(level, from, packet);
        playSound(level, impact, SoundEvents.PLAYER_ATTACK_SWEEP, 0.75F, 1.1F);
        playSound(level, impact, SoundEvents.AMETHYST_BLOCK_CHIME, 0.65F, 1.35F);
        playSound(level, impact, SoundEvents.ANVIL_LAND, 0.25F, 1.55F);

        double radius = Math.max(0.5D, ChordConfig.divineAvatarCleaveRadius());
        AABB box = new AABB(
                impact.x - radius, impact.y - radius, impact.z - radius,
                impact.x + radius, impact.y + radius, impact.z + radius);
        List<LivingEntity> victims = new ArrayList<>();
        for (LivingEntity candidate : level.getEntitiesOfClass(LivingEntity.class, box,
                entity -> isValidCleaveTarget(player, target, entity))) {
            if (candidate.position().distanceToSqr(impact) <= radius * radius
                    || candidate.getBoundingBox().getCenter().distanceToSqr(impact) <= radius * radius) {
                victims.add(candidate);
            }
        }
        if (target.isAlive() && !victims.contains(target)) {
            victims.add(target);
        }

        boolean previous = ChordPipelineEngine.IN_CHORD_DAMAGE.get();
        ChordPipelineEngine.IN_CHORD_DAMAGE.set(Boolean.TRUE);
        try {
            for (LivingEntity victim : victims) {
                if (victim == null || !victim.isAlive()) {
                    continue;
                }
                victim.invulnerableTime = 0;
                victim.hurt(level.damageSources().indirectMagic(player, player), damage);
            }
        } catch (Throwable t) {
            ChordMod.LOGGER.warn("[Chord] Divine Avatar cleave failed: {}", t.toString());
        } finally {
            ChordPipelineEngine.IN_CHORD_DAMAGE.set(previous);
        }
    }

    private static boolean isValidCleaveTarget(ServerPlayer player, LivingEntity primaryTarget,
                                               LivingEntity entity) {
        if (entity == null || !entity.isAlive() || entity.isSpectator()
                || entity == player || entity instanceof Player) {
            return false;
        }
        if (entity instanceof TamableAnimal tamable
                && tamable.isTame()
                && player.getUUID().equals(tamable.getOwnerUUID())) {
            return false;
        }
        if (entity == primaryTarget) {
            return true;
        }
        return entity instanceof Enemy
                || (ChordConfig.allowTargetDummies() && isTargetDummy(entity));
    }

    private static boolean isTargetDummy(LivingEntity entity) {
        ResourceLocation id = ForgeRegistries.ENTITY_TYPES.getKey(entity.getType());
        if (id != null) {
            String key = id.toString().toLowerCase(Locale.ROOT);
            if (key.contains("dummy") || key.contains("scarecrow") || key.contains("mannequin")) {
                return true;
            }
        }
        String className = entity.getClass().getName().toLowerCase(Locale.ROOT);
        return className.contains("dummy");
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
        Iterator<Map.Entry<UUID, AvatarState>> iterator = STATES.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<UUID, AvatarState> entry = iterator.next();
            if (serverTick >= entry.getValue().expireTick) {
                iterator.remove();
            }
        }
    }

    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        STATES.clear();
        serverTick = 0L;
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        STATES.clear();
        serverTick = 0L;
    }

    @SubscribeEvent
    public static void onLivingDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            STATES.remove(player.getUUID());
        }
    }

    @SubscribeEvent
    public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        Player player = event.getEntity();
        if (player == null) {
            return;
        }
        AvatarState removed = STATES.remove(player.getUUID());
        if (removed != null) {
            clearLightBuff(player, MobEffects.MOVEMENT_SPEED);
            clearLightBuff(player, MobEffects.DIG_SPEED);
        }
    }

    private static void clearLightBuff(Player player, net.minecraft.world.effect.MobEffect effect) {
        MobEffectInstance current = player.getEffect(effect);
        if (current != null && current.getAmplifier() == 0 && current.getDuration() <= MAX_BUFF_DURATION_TICKS) {
            player.removeEffect(effect);
        }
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

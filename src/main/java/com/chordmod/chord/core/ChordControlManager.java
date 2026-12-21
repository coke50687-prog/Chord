package com.chordmod.chord.core;

import com.chordmod.chord.config.ChordConfig;
import com.chordmod.chord.network.ChordNetwork;
import com.chordmod.chord.network.S2CChordFxPacket;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.FlyingMob;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.monster.AbstractSkeleton;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Pillager;
import net.minecraft.world.entity.monster.SpellcasterIllager;
import net.minecraft.world.entity.monster.Witch;
import net.minecraft.world.entity.monster.piglin.Piglin;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingChangeTargetEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * v0.8.0 server-side unified control manager: Fear, Silence interrupts and stun/suppression
 * resilience immunity windows.
 *
 * <p>All entries reject client-side events and only mutate server-side LivingEntity state.
 * Bosses and {@code #chord:seal_immune} targets are never force-displaced or chased away:
 * Fear degrades into short Weakness I + Slowness II + a boss-ring FX mark.</p>
 */
public final class ChordControlManager {
    /**
     * Lazily initialized tag key so pure control helpers stay usable in lightweight unit tests
     * without bootstrapping Minecraft registries.
     */
    private static final class Tags {
        static final TagKey<EntityType<?>> SEAL_IMMUNE =
                TagKey.create(Registries.ENTITY_TYPE,
                        new ResourceLocation("chord", "seal_immune"));
    }
    private static final int FETCH_INTERVAL_TICKS = 20;

    public enum SilenceTargetKind {
        NONE,
        CREEPER,
        RANGED_ITEM_USER,
        SPELLCASTER,
        GENERIC_HOSTILE
    }

    public enum FearMode {
        IMMUNE,
        BOSS_DEBUFF_MARK,
        FEAR_CHASE
    }

    private static final Map<Integer, FearEntry> FEARED = new LinkedHashMap<>();
    private static final Map<Integer, SilenceEntry> SILENCED = new LinkedHashMap<>();
    private static final Map<Integer, Long> FEAR_IMMUNE_UNTIL = new HashMap<>();
    private static final Map<Integer, Long> SILENCE_IMMUNE_UNTIL = new HashMap<>();
    private static final Map<Integer, Long> STUN_IMMUNE_UNTIL = new HashMap<>();
    private static final Map<Integer, Long> SUPPRESS_IMMUNE_UNTIL = new HashMap<>();
    private static final Map<Integer, Long> STUN_EXPIRE = new HashMap<>();
    private static final Map<Integer, Long> SUPPRESS_EXPIRE = new HashMap<>();
    private static long serverTick = 0L;

    private ChordControlManager() {
    }

    // ------------------------------------------------------------------
    // Pure logic helpers (unit-testable, no Minecraft server bootstrap)
    // ------------------------------------------------------------------

    /**
     * A normal target may receive a hard control effect only when it is not a Boss /
     * seal-immune entity and its per-target immunity window has elapsed.
     */
    public static boolean canApplyControl(long now, long immuneUntil, boolean bossOrSealImmune) {
        return !bossOrSealImmune && now >= immuneUntil;
    }

    /**
     * Resolves how Fear should behave for one target: Boss / seal-immune targets always
     * degrade to a short debuff + boss-ring mark (never chase/displace), ordinary targets
     * either enter the flee state or are rejected by their immunity window.
     */
    public static FearMode resolveFearMode(long now, long immuneUntil,
                                           boolean bossOrSealImmune) {
        if (bossOrSealImmune) {
            return FearMode.BOSS_DEBUFF_MARK;
        }
        return now >= immuneUntil ? FearMode.FEAR_CHASE : FearMode.IMMUNE;
    }

    /**
     * Computes a safe flee point roughly {@code distance} blocks horizontally away from
     * {@code origin} on the target's current Y level.
     */
    public static Vec3 computeFleePoint(Vec3 entityPos, Vec3 origin, double distance) {
        double safeDistance = Math.max(0.1D, distance);
        if (entityPos == null || origin == null) {
            return entityPos == null ? Vec3.ZERO : entityPos;
        }
        Vec3 delta = entityPos.subtract(origin);
        Vec3 horizontal = new Vec3(delta.x, 0.0D, delta.z);
        if (horizontal.lengthSqr() < 1.0E-6D) {
            horizontal = new Vec3(0.0D, 0.0D, 1.0D);
        } else {
            horizontal = horizontal.normalize();
        }
        return new Vec3(entityPos.x + horizontal.x * safeDistance,
                entityPos.y, entityPos.z + horizontal.z * safeDistance);
    }

    public static SilenceTargetKind classifySilenceTarget(boolean creeper,
                                                          boolean whitelistedRangedUser,
                                                          boolean spellcaster,
                                                          boolean validLivingHostile) {
        if (!validLivingHostile) {
            return SilenceTargetKind.NONE;
        }
        if (creeper) {
            return SilenceTargetKind.CREEPER;
        }
        if (spellcaster) {
            return SilenceTargetKind.SPELLCASTER;
        }
        if (whitelistedRangedUser) {
            return SilenceTargetKind.RANGED_ITEM_USER;
        }
        return SilenceTargetKind.GENERIC_HOSTILE;
    }

    public static SilenceTargetKind classifySilenceTarget(boolean creeper,
                                                          boolean whitelistedRangedUser,
                                                          boolean spellcaster) {
        return classifySilenceTarget(creeper, whitelistedRangedUser, spellcaster, true);
    }

    public static SilenceTargetKind classifySilenceTarget(@Nullable LivingEntity target) {
        if (target == null || !target.isAlive() || target.isSpectator()
                || target instanceof Player) {
            return SilenceTargetKind.NONE;
        }
        return classifySilenceTarget(
                target instanceof Creeper,
                target instanceof AbstractSkeleton || target instanceof Pillager
                        || target instanceof Piglin || target instanceof Witch,
                target instanceof SpellcasterIllager,
                true);
    }

    /** True when a silenced Creeper still needs its fuse/swelling state suppressed. */
    public static boolean shouldDefuseCreeper(boolean silenced, boolean ignited, int swellDir) {
        return silenced && (ignited || swellDir > 0);
    }

    /** A silenced Creeper's swell direction must always be forced backwards (-1). */
    public static int resolveCreeperSwellDir(boolean silenced, int currentSwellDir) {
        return silenced ? -1 : currentSwellDir;
    }

    public static boolean isBossOrSealImmune(@Nullable LivingEntity entity) {
        if (entity == null) {
            return true;
        }
        if (entity.getType().is(Tags.SEAL_IMMUNE)) {
            return true;
        }
        return isBossLike(entity);
    }

    public static boolean isControlImmune(@Nullable LivingEntity entity) {
        return isBossOrSealImmune(entity);
    }

    private static boolean isBossLike(LivingEntity entity) {
        if (entity == null) {
            return true;
        }
        if (isTargetDummy(entity)) {
            return false;
        }
        if (entity.getMaxHealth() >= 100.0F) {
            return true;
        }
        ResourceLocation id = ForgeRegistries.ENTITY_TYPES.getKey(entity.getType());
        if (id != null) {
            String key = id.toString().toLowerCase(Locale.ROOT);
            return key.contains("dragon") || key.contains("wither") || key.contains("warden")
                    || key.contains("boss") || key.contains("elder_guardian");
        }
        return false;
    }

    private static boolean isTargetDummy(LivingEntity entity) {
        ResourceLocation id = ForgeRegistries.ENTITY_TYPES.getKey(entity.getType());
        if (id != null) {
            String key = id.toString().toLowerCase(Locale.ROOT);
            if (key.contains("dummy") || key.contains("scarecrow") || key.contains("mannequin")) {
                return true;
            }
        }
        return entity.getClass().getName().toLowerCase(Locale.ROOT).contains("dummy");
    }

    private static boolean isGroundNavigableMob(Mob mob) {
        return mob instanceof PathfinderMob && !(mob instanceof FlyingMob)
                && !mob.isNoGravity();
    }

    // ------------------------------------------------------------------
    // Lifecycle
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
    public static void onLivingDeath(LivingDeathEvent event) {
        if (event != null && event.getEntity() != null
                && !event.getEntity().level().isClientSide) {
            LivingEntity entity = event.getEntity();
            if (entity instanceof ServerPlayer player) {
                clearOwner(player.getUUID());
            }
            cleanupTarget(entity.getId());
        }
    }

    private static void clearAll() {
        FEARED.clear();
        SILENCED.clear();
        FEAR_IMMUNE_UNTIL.clear();
        SILENCE_IMMUNE_UNTIL.clear();
        STUN_IMMUNE_UNTIL.clear();
        SUPPRESS_IMMUNE_UNTIL.clear();
        STUN_EXPIRE.clear();
        SUPPRESS_EXPIRE.clear();
    }

    private static void clearOwner(UUID ownerId) {
        if (ownerId == null) {
            return;
        }
        FEARED.entrySet().removeIf(entry -> ownerId.equals(entry.getValue().ownerId));
        SILENCED.entrySet().removeIf(entry -> ownerId.equals(entry.getValue().ownerId));
    }

    private static void cleanupTarget(int entityId) {
        FEARED.remove(entityId);
        SILENCED.remove(entityId);
        FEAR_IMMUNE_UNTIL.remove(entityId);
        SILENCE_IMMUNE_UNTIL.remove(entityId);
        STUN_IMMUNE_UNTIL.remove(entityId);
        SUPPRESS_IMMUNE_UNTIL.remove(entityId);
        STUN_EXPIRE.remove(entityId);
        SUPPRESS_EXPIRE.remove(entityId);
    }

    // ------------------------------------------------------------------
    // Fear
    // ------------------------------------------------------------------

    public static boolean applyFear(ServerPlayer owner, LivingEntity target, Vec3 fearOrigin,
                                    int durationTicks, int immunityTicks) {
        if (owner == null || target == null || fearOrigin == null
                || !(owner.level() instanceof ServerLevel level)
                || target.level().isClientSide || !target.isAlive()
                || target instanceof Player || target == owner) {
            return false;
        }
        int duration = Math.max(10, durationTicks);
        int immunity = Math.max(0, immunityTicks);
        Vec3 center = target.getBoundingBox().getCenter();
        boolean bossOrSealImmune = isBossOrSealImmune(target);
        Long immuneUntil = FEAR_IMMUNE_UNTIL.get(target.getId());
        long immuneValue = immuneUntil == null ? Long.MIN_VALUE : immuneUntil;
        FearMode mode = resolveFearMode(serverTick, immuneValue, bossOrSealImmune);
        if (mode == FearMode.BOSS_DEBUFF_MARK) {
            // Boss / seal-immune targets are never chased away: short debuff + boss-ring mark only.
            target.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, duration, 0), owner);
            target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN,
                    Math.min(duration, 60), 1), owner);
            int bossSeed = (1 << 24) | (target.getId() & 0xFFFFFF);
            sendFearMark(level, center, bossSeed, duration);
            return true;
        }
        if (mode == FearMode.IMMUNE) {
            return false;
        }
        if (target instanceof Mob mob) {
            mob.setTarget(null);
            mob.getNavigation().stop();
        }
        FEARED.put(target.getId(), new FearEntry(target, owner.getUUID(),
                owner.level().dimension(), serverTick + duration, fearOrigin,
                serverTick + Math.max(1, ChordConfig.fearRepathIntervalTicks())));
        FEAR_IMMUNE_UNTIL.put(target.getId(), serverTick + immunity);
        int seed = target.getId() & 0xFFFFFF;
        sendFearMark(level, center, seed, duration);
        return true;
    }

    private static void sendFearMark(ServerLevel level, Vec3 center, int seed, int duration) {
        S2CChordFxPacket packet = new S2CChordFxPacket(
                S2CChordFxPacket.FX_FEAR_MARK,
                center.x, center.y, center.z,
                center.x, center.y, center.z,
                ChordRelicType.DREAD_VISAGE.primaryColor(),
                ChordRelicType.DREAD_VISAGE.secondaryColor(),
                (byte) ChordRelicType.DREAD_VISAGE.domain().ordinal(),
                (byte) -1, 1.0F, Math.max(12, duration), seed);
        ChordNetwork.sendFxNearby(level, center, packet);
    }

    // ------------------------------------------------------------------
    // Silence / interrupt
    // ------------------------------------------------------------------

    public static boolean applySilence(ServerPlayer owner, LivingEntity target,
                                       int durationTicks, int immunityTicks) {
        if (owner == null || target == null
                || !(owner.level() instanceof ServerLevel)
                || target.level().isClientSide || !target.isAlive()
                || target instanceof Player || target == owner) {
            return false;
        }
        SilenceTargetKind kind = classifySilenceTarget(target);
        if (kind == SilenceTargetKind.NONE) {
            return false;
        }
        int duration = Math.max(10, durationTicks);
        int immunity = Math.max(0, immunityTicks);
        Long immuneUntil = SILENCE_IMMUNE_UNTIL.get(target.getId());
        if (!canApplyControl(serverTick, immuneUntil == null ? Long.MIN_VALUE : immuneUntil,
                isBossOrSealImmune(target))) {
            return false;
        }
        SILENCED.put(target.getId(), new SilenceEntry(target, owner.getUUID(),
                owner.level().dimension(), serverTick + duration, kind));
        SILENCE_IMMUNE_UNTIL.put(target.getId(), serverTick + immunity);
        if (target instanceof Mob mob) {
            mob.setTarget(null);
            mob.getNavigation().stop();
        }
        interruptSilenceTarget(target, kind);
        return true;
    }

    private static void interruptSilenceTarget(LivingEntity target, SilenceTargetKind kind) {
        switch (kind) {
            case CREEPER -> {
                if (target instanceof Creeper creeper) {
                    defuseCreeper(creeper);
                }
            }
            case RANGED_ITEM_USER -> {
                if (target.isUsingItem()) {
                    target.stopUsingItem();
                }
            }
            case SPELLCASTER -> interruptSpellcaster(target);
            case GENERIC_HOSTILE -> {
                // Target reacquisition is blocked by LivingChangeTargetEvent; no whitelist skill to interrupt.
            }
            default -> {
            }
        }
    }

    private static void interruptSpellcaster(LivingEntity target) {
        if (target instanceof SpellcasterIllager spellcaster) {
            if (spellcaster.isCastingSpell()) {
                cancelSpellcasting(spellcaster);
            }
            spellcaster.setTarget(null);
            spellcaster.setLastHurtByMob(null);
            spellcaster.setLastHurtMob(null);
            spellcaster.setAggressive(false);
            spellcaster.getNavigation().stop();
        }
    }

    private static void cancelSpellcasting(SpellcasterIllager spellcaster) {
        if (spellcaster == null) {
            return;
        }
        try {
            for (Method method : SpellcasterIllager.class.getMethods()) {
                if (!"setIsCastingSpell".equals(method.getName())
                        || method.getParameterCount() != 1) {
                    continue;
                }
                Class<?> parameter = method.getParameterTypes()[0];
                if (!parameter.isEnum()) {
                    continue;
                }
                for (Object constant : parameter.getEnumConstants()) {
                    if ("NONE".equals(String.valueOf(constant))) {
                        method.invoke(spellcaster, constant);
                        return;
                    }
                }
            }
        } catch (Throwable ignored) {
            // Target clearing + navigation stop still interrupt the cast even if reflection fails.
        }
    }

    private static void defuseCreeper(Creeper creeper) {
        if (creeper == null || creeper.level().isClientSide) {
            return;
        }
        creeper.setSwellDir(-1);
        if (creeper.isIgnited()) {
            clearCreeperIgnited(creeper);
        }
    }

    private static volatile EntityDataAccessor<Boolean> cachedCreeperIgnitedAccessor;

    /**
     * Clears the private ignited sync flag using a verified cached accessor so powered
     * state is never perturbed repeatedly; ExplosionEvent.Start stays as the hard safety net.
     */
    @SuppressWarnings("unchecked")
    private static void clearCreeperIgnited(Creeper creeper) {
        EntityDataAccessor<Boolean> cached = cachedCreeperIgnitedAccessor;
        if (cached != null) {
            creeper.getEntityData().set(cached, Boolean.FALSE);
            return;
        }
        boolean wasPowered = creeper.isPowered();
        // Prefer named/deobfuscated match first (DATA_IS_IGNITED / f_32275_) before verified probe.
        java.util.List<Field> candidates = new java.util.ArrayList<>();
        for (Field field : Creeper.class.getDeclaredFields()) {
            if (!Modifier.isStatic(field.getModifiers())
                    || !EntityDataAccessor.class.isAssignableFrom(field.getType())) {
                continue;
            }
            String name = field.getName();
            if ("DATA_IS_IGNITED".equals(name) || "f_32275_".equals(name)) {
                candidates.add(0, field);
            } else {
                candidates.add(field);
            }
        }
        for (Field field : candidates) {
            try {
                field.setAccessible(true);
                Object raw = field.get(null);
                if (!(raw instanceof EntityDataAccessor<?> accessor)) {
                    continue;
                }
                Object value = creeper.getEntityData().get(accessor);
                if (!(value instanceof Boolean) || !Boolean.TRUE.equals(value)) {
                    continue;
                }
                EntityDataAccessor<Boolean> booleanAccessor = (EntityDataAccessor<Boolean>) accessor;
                creeper.getEntityData().set(booleanAccessor, Boolean.FALSE);
                if (!creeper.isIgnited() && creeper.isPowered() == wasPowered) {
                    cachedCreeperIgnitedAccessor = booleanAccessor;
                    return;
                }
                creeper.getEntityData().set(booleanAccessor, Boolean.TRUE);
            } catch (Throwable ignored) {
                // Best-effort reflection; ExplosionEvent.Start cancellation is the fallback guard.
            }
        }
    }

    /**
     * Hard safety net: a silenced Creeper must never detonate even if its ignited sync flag
     * could not be cleared on a particular runtime.
     */
    @SubscribeEvent
    public static void onExplosionStart(ExplosionEvent.Start event) {
        if (event == null || event.getLevel() == null || event.getLevel().isClientSide()) {
            return;
        }
        if (event.getExplosion() == null) {
            return;
        }
        if (event.getExplosion().getDirectSourceEntity() instanceof Creeper creeper
                && SILENCED.containsKey(creeper.getId())) {
            creeper.setSwellDir(-1);
            event.setCanceled(true);
        }
    }

    // ------------------------------------------------------------------
    // Stun / suppression (shared resilience immunity)
    // ------------------------------------------------------------------

    public static boolean applyStun(ServerPlayer owner, LivingEntity target,
                                    int durationTicks, int immunityTicks) {
        if (owner == null || target == null || target.level().isClientSide
                || !target.isAlive() || target instanceof Player
                || !(owner.level() instanceof ServerLevel)) {
            return false;
        }
        if (isBossOrSealImmune(target)) {
            return false;
        }
        Long immuneUntil = STUN_IMMUNE_UNTIL.get(target.getId());
        if (!canApplyControl(serverTick, immuneUntil == null ? Long.MIN_VALUE : immuneUntil, false)) {
            return false;
        }
        int duration = Math.max(5, durationTicks);
        int immunity = Math.max(0, immunityTicks);
        STUN_IMMUNE_UNTIL.put(target.getId(), serverTick + immunity);
        STUN_EXPIRE.put(target.getId(), serverTick + duration);
        target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, duration, 4),
                owner);
        target.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, duration, 1), owner);
        if (target instanceof Mob mob) {
            mob.getNavigation().stop();
            mob.setTarget(null);
            mob.setAggressive(false);
        }
        return true;
    }

    public static boolean applySuppression(ServerPlayer owner, LivingEntity target,
                                           int durationTicks, int immunityTicks) {
        if (owner == null || target == null || target.level().isClientSide
                || !target.isAlive() || target instanceof Player
                || !(owner.level() instanceof ServerLevel)) {
            return false;
        }
        if (isBossOrSealImmune(target)) {
            return false;
        }
        Long immuneUntil = SUPPRESS_IMMUNE_UNTIL.get(target.getId());
        if (!canApplyControl(serverTick, immuneUntil == null ? Long.MIN_VALUE : immuneUntil, false)) {
            return false;
        }
        int duration = Math.max(5, durationTicks);
        int immunity = Math.max(0, immunityTicks);
        SUPPRESS_IMMUNE_UNTIL.put(target.getId(), serverTick + immunity);
        SUPPRESS_EXPIRE.put(target.getId(), serverTick + duration);
        target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, duration, 1),
                owner);
        target.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, duration, 0), owner);
        return true;
    }

    // ------------------------------------------------------------------
    // Events: target lock + server tick
    // ------------------------------------------------------------------

    @SubscribeEvent
    public static void onLivingChangeTarget(LivingChangeTargetEvent event) {
        if (event == null || event.getEntity() == null
                || event.getEntity().level().isClientSide) {
            return;
        }
        LivingEntity entity = event.getEntity();
        if (event.getNewTarget() == null || !entity.isAlive()) {
            return;
        }
        if (FEARED.containsKey(entity.getId()) || SILENCED.containsKey(entity.getId())) {
            event.setNewTarget(null);
            event.setCanceled(true);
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
        if (serverTick % FETCH_INTERVAL_TICKS == 0L) {
            long now = serverTick;
            FEAR_IMMUNE_UNTIL.entrySet().removeIf(entry -> entry.getValue() <= now);
            SILENCE_IMMUNE_UNTIL.entrySet().removeIf(entry -> entry.getValue() <= now);
            STUN_IMMUNE_UNTIL.entrySet().removeIf(entry -> entry.getValue() <= now);
            SUPPRESS_IMMUNE_UNTIL.entrySet().removeIf(entry -> entry.getValue() <= now);
            STUN_EXPIRE.entrySet().removeIf(entry -> entry.getValue() <= now);
            SUPPRESS_EXPIRE.entrySet().removeIf(entry -> entry.getValue() <= now);
        }
        tickFeared(server);
        tickSilenced();
    }

    private static void tickFeared(MinecraftServer server) {
        if (FEARED.isEmpty()) {
            return;
        }
        Iterator<Map.Entry<Integer, FearEntry>> iterator = FEARED.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<Integer, FearEntry> mapEntry = iterator.next();
            FearEntry entry = mapEntry.getValue();
            if (entry == null || entry.target == null || !entry.target.isAlive()
                    || entry.target.isRemoved() || serverTick >= entry.expireTick
                    || entry.target.level().isClientSide) {
                iterator.remove();
                continue;
            }
            ServerPlayer owner = server.getPlayerList().getPlayer(entry.ownerId);
            if (owner == null || !owner.isAlive()
                    || !owner.level().dimension().equals(entry.dimension)
                    || entry.target.level() != owner.level()) {
                iterator.remove();
                continue;
            }
            if (serverTick < entry.nextRepathTick) {
                continue;
            }
            int interval = Math.max(1, ChordConfig.fearRepathIntervalTicks());
            entry.nextRepathTick = serverTick + interval;
            if (!(entry.target instanceof Mob mob)) {
                continue;
            }
            // Cap total flee distance relative to fear origin (5..8 blocks) instead of pushing further every repath.
            double maxFleeRadius = Math.max(4.0D, Math.min(7.0D, ChordConfig.fearFleeDistance()));
            Vec3 mobPos = mob.position();
            double dx = mobPos.x - entry.origin.x;
            double dz = mobPos.z - entry.origin.z;
            double currentRadius = Math.sqrt(dx * dx + dz * dz);
            if (currentRadius >= maxFleeRadius - 0.35D) {
                PathNavigation navigation = mob.getNavigation();
                if (navigation != null) {
                    navigation.stop();
                }
                continue;
            }
            double remainingDistance = Math.max(0.5D, maxFleeRadius - currentRadius);
            Vec3 fleePoint = computeFleePoint(mobPos, entry.origin, remainingDistance);
            boolean navigated = false;
            if (isGroundNavigableMob(mob)) {
                PathNavigation navigation = mob.getNavigation();
                navigated = navigation != null
                        && navigation.moveTo(fleePoint.x, fleePoint.y, fleePoint.z, 1.15D);
            }
            if (!navigated) {
                applyFearFallback(mob, entry.origin);
            }
        }
    }

    private static void applyFearFallback(Mob mob, Vec3 origin) {
        mob.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN,
                Math.max(10, Math.max(1, ChordConfig.fearRepathIntervalTicks()) * 2), 3,
                false, false));
        Vec3 pos = mob.position();
        Vec3 flee = computeFleePoint(pos, origin, 1.0D);
        Vec3 away = new Vec3(flee.x - pos.x, 0.0D, flee.z - pos.z);
        if (away.lengthSqr() < 1.0E-6D) {
            return;
        }
        away = away.normalize().scale(0.06D);
        Vec3 current = mob.getDeltaMovement();
        double nextX = current.x + away.x;
        double nextZ = current.z + away.z;
        double horizontal = Math.sqrt(nextX * nextX + nextZ * nextZ);
        double maxSpeed = 0.18D;
        if (horizontal > maxSpeed) {
            double scale = maxSpeed / horizontal;
            nextX *= scale;
            nextZ *= scale;
        }
        // Never push through walls and never clear fallDistance.
        if (!mob.level().noCollision(mob, mob.getBoundingBox().move(nextX, 0.0D, nextZ))) {
            nextX = 0.0D;
            nextZ = 0.0D;
        }
        mob.setDeltaMovement(nextX, current.y, nextZ);
        mob.hurtMarked = true;
        mob.hasImpulse = true;
    }

    private static void tickSilenced() {
        if (SILENCED.isEmpty()) {
            return;
        }
        Iterator<Map.Entry<Integer, SilenceEntry>> iterator = SILENCED.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<Integer, SilenceEntry> mapEntry = iterator.next();
            SilenceEntry entry = mapEntry.getValue();
            if (entry == null || entry.target == null || !entry.target.isAlive()
                    || entry.target.isRemoved() || serverTick >= entry.expireTick
                    || entry.target.level().isClientSide) {
                iterator.remove();
                continue;
            }
            LivingEntity target = entry.target;
            if (target instanceof Creeper creeper) {
                defuseCreeper(creeper);
                continue;
            }
            switch (entry.kind) {
                case RANGED_ITEM_USER -> {
                    if (target.isUsingItem()) {
                        target.stopUsingItem();
                    }
                }
                case SPELLCASTER -> {
                    if (target instanceof SpellcasterIllager spellcaster
                            && spellcaster.isCastingSpell()) {
                        interruptSpellcaster(spellcaster);
                    }
                }
                default -> {
                }
            }
        }
    }

    private static final class FearEntry {
        final LivingEntity target;
        final UUID ownerId;
        final Object dimension;
        final long expireTick;
        final Vec3 origin;
        long nextRepathTick;

        FearEntry(LivingEntity target, UUID ownerId, Object dimension, long expireTick,
                  Vec3 origin, long nextRepathTick) {
            this.target = target;
            this.ownerId = ownerId;
            this.dimension = dimension;
            this.expireTick = expireTick;
            this.origin = origin;
            this.nextRepathTick = nextRepathTick;
        }
    }

    private static final class SilenceEntry {
        final LivingEntity target;
        final UUID ownerId;
        final Object dimension;
        final long expireTick;
        final SilenceTargetKind kind;

        SilenceEntry(LivingEntity target, UUID ownerId, Object dimension, long expireTick,
                     SilenceTargetKind kind) {
            this.target = target;
            this.ownerId = ownerId;
            this.dimension = dimension;
            this.expireTick = expireTick;
            this.kind = kind;
        }
    }
}

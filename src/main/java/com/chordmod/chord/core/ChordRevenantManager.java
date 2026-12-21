package com.chordmod.chord.core;

import com.chordmod.chord.ChordMod;
import com.chordmod.chord.config.ChordConfig;
import com.chordmod.chord.network.ChordNetwork;
import com.chordmod.chord.network.S2CChordFxPacket;
import com.chordmod.chord.registry.ChordEntities;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingChangeTargetEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import javax.annotation.Nullable;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * v0.7.0 Grave Pact infection / execution state machine and revenant servant guard.
 *
 * <p>Release-safety rules enforced here:</p>
 * <ul>
 *   <li>Same-type revival uses the default strategy A whitelist ({@code #chord:revenant_whitelist});
 *       unknown mod mobs are rejected unless {@link ChordConfig#gravePactAllowModMobs()} is true.</li>
 *   <li>Every servant carries persistent NBT {@code chord_revenant}, {@code chord_session_id},
 *       {@code chord_owner} and {@code chord_tier}; stale session entities are discarded on join.</li>
 *   <li>No {@code setPersistenceRequired()} call is ever made. Servants are discarded on logout,
 *       dimension change, death, lifetime expiry, chunk/level leave and owner cap overflow.</li>
 *   <li>Servants never target players, owner pets or other friendly servants, and friendly-fire
 *       is blocked in both target-change and attack events.</li>
 * </ul>
 */
public final class ChordRevenantManager {
    public static final String TAG_REVENANT = "chord_revenant";
    public static final String TAG_SESSION = "chord_session_id";
    public static final String TAG_OWNER = "chord_owner";
    public static final String TAG_TIER = "chord_tier";

    /**
     * Lazily initialized tag keys so pure safety helpers stay usable in lightweight unit tests
     * without bootstrapping Minecraft registries.
     */
    private static final class Tags {
        static final TagKey<EntityType<?>> WHITELIST =
                TagKey.create(Registries.ENTITY_TYPE, new ResourceLocation("chord", "revenant_whitelist"));
        static final TagKey<EntityType<?>> BLACKLIST =
                TagKey.create(Registries.ENTITY_TYPE, new ResourceLocation("chord", "revenant_blacklist"));
        static final TagKey<EntityType<?>> SEAL_IMMUNE =
                TagKey.create(Registries.ENTITY_TYPE, new ResourceLocation("chord", "seal_immune"));
    }

    record InfectionKey(int targetEntityId, UUID ownerId, int sourceIndex) {}
    private static final Map<InfectionKey, InfectionEntry> INFECTIONS = new LinkedHashMap<>();
    private static final Map<Integer, ServantEntry> SERVANTS = new LinkedHashMap<>();
    private static UUID SERVER_SESSION_ID = UUID.randomUUID();
    private static long serverTick = 0L;
    private static long nextServantOrder = 0L;

    private ChordRevenantManager() {
    }

    // ------------------------------------------------------------------
    // Pure safety helpers (unit-testable without Minecraft bootstrap)
    // ------------------------------------------------------------------

    public static UUID getServerSessionId() {
        return SERVER_SESSION_ID;
    }

    public static boolean isSessionValid(@Nullable String storedSession, @Nullable UUID currentSession) {
        return storedSession != null && !storedSession.isEmpty()
                && currentSession != null && currentSession.toString().equals(storedSession);
    }

    public static boolean isSessionValid(@Nullable String storedSession) {
        return isSessionValid(storedSession, SERVER_SESSION_ID);
    }

    public static boolean shouldDiscardStaleRevenant(boolean revenantTagged,
                                                     @Nullable String storedSession,
                                                     @Nullable UUID currentSession) {
        return revenantTagged && !isSessionValid(storedSession, currentSession);
    }

    /**
     * Strategy A same-type revival gate. Blacklists/Boss/seal-immune/multipart/passenger/non-Mob
     * are always rejected. Whitelisted mobs pass; everything else only passes when
     * {@code allowModMobs} is explicitly enabled.
     */
    public static boolean canSameTypeRevive(boolean whitelisted, boolean blacklisted, boolean boss,
                                            boolean sealImmune, boolean multipart, boolean passenger,
                                            boolean standardMob, boolean allowModMobs) {
        if (blacklisted || boss || sealImmune || multipart || passenger || !standardMob) {
            return false;
        }
        if (whitelisted) {
            return true;
        }
        return allowModMobs;
    }

    public static int tierForHealth(float maxHealth) {
        if (maxHealth < 30.0F) {
            return 0;
        }
        if (maxHealth <= 100.0F) {
            return 1;
        }
        return 2;
    }

    public static float scaleForTier(int tier) {
        return switch (tier) {
            case 0 -> 0.85F;
            case 1 -> 1.25F;
            default -> 1.65F;
        };
    }

    public static float riseScaleForTier(int tier) {
        return switch (tier) {
            case 0 -> 1.0F;
            case 1 -> 1.3F;
            default -> 1.6F;
        };
    }

    public static boolean isRevenantTagged(@Nullable Entity entity) {
        return entity != null && entity.getPersistentData().getBoolean(TAG_REVENANT);
    }

    public static boolean isFriendlyServant(@Nullable Entity entity) {
        if (entity == null) {
            return false;
        }
        if (entity.level().isClientSide()) return entity instanceof ChordRevenantEntity;
        return entity instanceof ChordRevenantEntity
                || isRevenantTagged(entity)
                || SERVANTS.containsKey(entity.getId());
    }

    // ------------------------------------------------------------------
    // Events: session lifecycle / stale cleanup / servant guard
    // ------------------------------------------------------------------

    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        SERVER_SESSION_ID = UUID.randomUUID();
        INFECTIONS.clear();
        SERVANTS.clear();
        serverTick = 0L;
        nextServantOrder = 0L;
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        discardAllServants();
        INFECTIONS.clear();
        SERVANTS.clear();
    }

    private static final ThreadLocal<Boolean> SPAWNING_SERVANT = ThreadLocal.withInitial(() -> Boolean.FALSE);

    @SubscribeEvent
    public static void onEntityJoinLevel(EntityJoinLevelEvent event) {
        Entity entity = event.getEntity();
        if (entity == null || event.getLevel().isClientSide()) {
            return;
        }
        if (isRevenantTagged(entity)) {
            boolean stale = shouldDiscardStaleRevenant(true,
                    entity.getPersistentData().getString(TAG_SESSION), SERVER_SESSION_ID);
            boolean unregisteredReload = !Boolean.TRUE.equals(SPAWNING_SERVANT.get())
                    && !SERVANTS.containsKey(entity.getId());
            if (stale || unregisteredReload) {
                event.setCanceled(true);
                entity.discard();
            }
        }
    }

    @SubscribeEvent
    public static void onEntityLeaveLevel(EntityLeaveLevelEvent event) {
        if (event.getLevel().isClientSide()) {
            return;
        }
        Entity entity = event.getEntity();
        if (entity == null) {
            return;
        }
        ServantEntry existing = SERVANTS.get(entity.getId());
        if (existing != null && existing.entity == entity) {
            SERVANTS.remove(entity.getId());
            existing.active = false;
            entity.discard();
        }
        INFECTIONS.values().removeIf(entry -> entry.target == entity);
    }

    @SubscribeEvent
    public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            clearOwnerServants(player.getUUID());
        }
    }

    @SubscribeEvent
    public static void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            clearOwnerServants(player.getUUID());
        }
    }

    @SubscribeEvent
    public static void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            clearOwnerServants(player.getUUID());
        }
    }

    @SubscribeEvent
    public static void onLivingDeath(LivingDeathEvent event) {
        LivingEntity entity = event.getEntity();
        if (entity == null || entity.level().isClientSide) {
            return;
        }
        if (entity instanceof ServerPlayer player) {
            clearOwnerServants(player.getUUID());
        }
        INFECTIONS.values().removeIf(entry -> entry.target == entity);
        ServantEntry existing = SERVANTS.get(entity.getId());
        if (existing != null && existing.entity == entity) {
            SERVANTS.remove(entity.getId());
            existing.active = false;
        }
    }

    @SubscribeEvent
    public static void onLivingChangeTarget(LivingChangeTargetEvent event) {
        LivingEntity servant = event.getEntity();
        if (servant.level().isClientSide() || !isFriendlyServant(servant)) {
            return;
        }
        LivingEntity newTarget = event.getNewTarget();
        if (newTarget != null && isProtectedFromServant(servant, newTarget)) {
            event.setNewTarget(null);
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onLivingAttack(LivingAttackEvent event) {
        Entity sourceEntity = event.getSource().getEntity();
        Entity directEntity = event.getSource().getDirectEntity();
        LivingEntity target = event.getEntity();
        if (target == null || target.level().isClientSide()) {
            return;
        }
        boolean servantAttacker = isFriendlyServant(sourceEntity) || isFriendlyServant(directEntity);
        if (servantAttacker) {
            Entity attacker = isFriendlyServant(sourceEntity) ? sourceEntity : directEntity;
            if (!validAttacker(attacker, target) || target instanceof Player || isFriendlyServant(target)
                    || (target instanceof TamableAnimal tamable && tamable.isTame())) {
                event.setCanceled(true);
                return;
            }
        }
        if (isFriendlyServant(target)) {
            if (sourceEntity instanceof Player || directEntity instanceof Player
                    || isFriendlyServant(sourceEntity) || isFriendlyServant(directEntity)
                    || (sourceEntity instanceof TamableAnimal tamable && tamable.isTame())
                    || (directEntity instanceof TamableAnimal tamable && tamable.isTame())) {
                event.setCanceled(true);
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onLivingHurt(LivingHurtEvent event) {
        if (event.getEntity().level().isClientSide() || event.isCanceled()) {
            return;
        }
        Entity sourceEntity = event.getSource().getEntity();
        if (!(sourceEntity instanceof LivingEntity attacker) || !isFriendlyServant(attacker)) {
            return;
        }
        LivingEntity target = event.getEntity();
        if (target == null || target == attacker || target instanceof Player
                || isFriendlyServant(target)
                || (target instanceof TamableAnimal tamable && tamable.isTame())) {
            return;
        }
        ServantEntry entry = SERVANTS.get(attacker.getId());
        if (!validAttacker(attacker, target)) {
            event.setCanceled(true);
            return;
        }
        int cooldown = Math.max(16, ChordConfig.gravePactServantAttackCooldownTicks());
        if (serverTick - entry.lastChainTick < cooldown) {
            return;
        }
        ServerPlayer owner = resolveOwner(attacker, entry.ownerId);
        if (owner == null || !owner.isAlive() || owner.level() != attacker.level()) {
            return;
        }
        if (!ChordPipelineEngine.isValidTargetForPlayer(owner, target)) {
            return;
        }
        long eventKey = servantAttackEventKey(attacker, target, serverTick);
        if (!ChordChainDispatcher.markEventOnce(eventKey)) {
            return;
        }
        entry.lastChainTick = serverTick;
        Vec3 hitPos = target.getBoundingBox().getCenter();
        int budget = Math.max(0, ChordConfig.gravePactServantChainBudget());
        ChordChainDispatcher.advanceWithFreshRoot(entry.ticket, owner, target, hitPos,
                budget, ChordPipelineEngine.resolveBaseDamage(owner));
    }

    private static long servantAttackEventKey(LivingEntity attacker, LivingEntity target,
                                              long tick) {
        long key = ((long) attacker.getId() << 32) ^ (target.getId() & 0xFFFFFFFFL);
        key ^= tick * 0x9E3779B97F4A7C15L;
        return key;
    }

    private static boolean isProtectedFromServant(LivingEntity servant, LivingEntity target) {
        if (target instanceof Player) {
            return true;
        }
        if (isFriendlyServant(target)) {
            return true;
        }
        if (target instanceof TamableAnimal tamable && tamable.isTame()) {
            return true;
        }
        return false;
    }

    private static boolean validAttacker(Entity attacker, LivingEntity target) {
        ServantEntry entry = SERVANTS.get(attacker.getId());
        if (entry == null || !entry.active || entry.entity != attacker
                || target.level() != attacker.level()) return false;
        ServerPlayer owner = resolveOwner(entry.entity, entry.ownerId);
        if (owner != null && owner.level() == attacker.level()
                && ChordChainDispatcher.live(entry.ticket, owner)) return true;
        removeServant(entry, true);
        return false;
    }

    // ------------------------------------------------------------------
    // Server tick: infections + servant lifetime/aura/leash
    // ------------------------------------------------------------------

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        serverTick++;
        tickInfections();
        tickServants(event.getServer());
    }

    private static void tickInfections() {
        if (INFECTIONS.isEmpty()) {
            return;
        }
        Iterator<InfectionEntry> iterator = INFECTIONS.values().iterator();
        while (iterator.hasNext()) {
            InfectionEntry entry = iterator.next();
            if (entry == null || entry.target == null || !entry.target.isAlive()
                    || entry.target.isRemoved() || serverTick >= entry.expireTick
                    || !ChordChainDispatcher.live(entry.ticket, resolveOwner(entry.target, entry.ownerId))) {
                iterator.remove();
            }
        }
    }

    private static void tickServants(@Nullable MinecraftServer server) {
        if (SERVANTS.isEmpty()) {
            return;
        }
        List<ServantEntry> snapshot = List.copyOf(SERVANTS.values());
        int auraInterval = Math.max(2, ChordConfig.gravePactAuraIntervalTicks());
        for (ServantEntry entry : snapshot) {
            if (!entry.active) {
                SERVANTS.remove(entry.entityId);
                continue;
            }
            Mob mob = entry.entity;
            if (mob == null || mob.isRemoved() || !mob.isAlive()) {
                SERVANTS.remove(entry.entityId);
                entry.active = false;
                continue;
            }
            if (serverTick >= entry.expireTick) {
                removeServant(entry, true);
                continue;
            }
            ServerPlayer owner = server != null ? server.getPlayerList().getPlayer(entry.ownerId) : null;
            if (owner == null || !owner.isAlive() || owner.isSpectator()
                    || owner.level() != mob.level() || !ChordChainDispatcher.live(entry.ticket, owner)) {
                removeServant(entry, true);
                continue;
            }
            if (serverTick >= entry.nextAiRefreshTick) {
                entry.nextAiRefreshTick = serverTick + 10L;
                LivingEntity current = mob.getTarget();
                if (current == null || !current.isAlive() || isProtectedFromServant(mob, current)
                        || current.distanceToSqr(owner) > 16.0D * 16.0D) {
                    LivingEntity next = ChordPipelineEngine.findNearestHostileTarget(
                            owner, owner.position(), 16.0D);
                    mob.setTarget(next != null && !isProtectedFromServant(mob, next) ? next : null);
                }
            }
            if (serverTick >= entry.nextAuraTick && mob.level() instanceof ServerLevel level) {
                entry.nextAuraTick = serverTick + auraInterval;
                int tier = entry.tier;
                if (mob instanceof ChordRevenantEntity revenant) {
                    tier = revenant.getRevenantTier();
                }
                sendServantAura(level, mob, tier, entry.ownerId);
            }
        }
    }

    private static void sendServantAura(ServerLevel level, Mob mob, int tier, UUID ownerId) {
        Vec3 feet = mob.position();
        int primary = tier >= 2 ? 0xF5D76E : (tier == 1 ? 0x9B5CFF : 0x52E58E);
        int secondary = tier >= 2 ? 0x1A1324 : (tier == 1 ? 0x22122E : 0x1A1324);
        float tierScale = scaleForTier(tier);
        int seed = ((tier & 0xFF) << 24) | (mob.getId() & 0xFFFFFF);
        S2CChordFxPacket packet = new S2CChordFxPacket(
                S2CChordFxPacket.FX_GRAVE_PACT_AURA,
                feet.x, feet.y, feet.z,
                feet.x, feet.y, feet.z,
                primary, secondary,
                (byte) ChordDomain.ABYSSAL.ordinal(), (byte) -1,
                tierScale, 30, seed);
        ChordNetwork.sendFxNearby(level, feet, packet);
    }

    // ------------------------------------------------------------------
    // Grave Pact infection / execution
    // ------------------------------------------------------------------

    /**
     * Records absolute-health infection after the claw hit and resolves execution / overflow.
     */
    public static void onGravePactHit(ServerPlayer owner, LivingEntity target,
                                      float effScale, float dmgMult, float baseDamage,
                                      @Nullable ChordChainTicket ticket) {
        applyInfection(owner, target, effScale, dmgMult, baseDamage, ticket);
    }

    public static void applyInfection(ServerPlayer owner, LivingEntity target,
                                      float effScale, float dmgMult, float baseDamage,
                                      @Nullable ChordChainTicket ticket) {
        if (owner == null || target == null || !target.isAlive()
                || !(target.level() instanceof ServerLevel level) || owner.level() != level
                || !ChordChainDispatcher.live(ticket, owner)
                || ticket.chainSnapshot().get(ticket.sourceIndex()) != ChordRelicType.GRAVE_PACT) {
            return;
        }
        float add = (float) ChordConfig.gravePactInfectPerHit() * effScale * dmgMult;
        if (add <= 0.0F) {
            return;
        }
        InfectionKey key = new InfectionKey(target.getId(), owner.getUUID(), ticket.sourceIndex());
        InfectionEntry entry = INFECTIONS.get(key);
        int timeout = Math.max(20, ChordConfig.gravePactInfectionTimeoutTicks());
        if (entry == null || entry.target != target || serverTick >= entry.expireTick) {
            entry = new InfectionEntry(target, owner.getUUID(), serverTick + timeout, ticket);
            INFECTIONS.put(key, entry);
        } else {
            entry.ticket = ticket;
        }
        entry.infectedHp += add;
        entry.expireTick = serverTick + timeout;

        boolean protectedTarget = isProtectedTarget(target);
        if (protectedTarget) {
            double threshold = Math.max(1.0D, ChordConfig.gravePactOverflowThreshold());
            int progress = clampPercent((int) Math.round(entry.infectedHp / threshold * 100.0D));
            broadcastClaw(level, target, effScale, progress);
            if (entry.infectedHp >= threshold) {
                INFECTIONS.remove(key);
                float overflowDamage = baseDamage * (float) ChordConfig.gravePactOverflowDamageMultiplier();
                ChordPipelineEngine.dealEffectDamage(owner, target, overflowDamage, true);
                Vec3 spawnPos = offsetNear(target.position(), 1.2D);
                sendRise(level, target.position(), 1);
                spawnRevenant(level, spawnPos, target.getYRot(), 1, owner, 1.0F,
                        entry.ticket);
            }
            return;
        }

        float denominator = Math.max(1.0F, target.getHealth());
        int progress = clampPercent((int) Math.round(entry.infectedHp / denominator * 100.0D));
        broadcastClaw(level, target, effScale, progress);
        if (entry.infectedHp >= target.getHealth()) {
            INFECTIONS.remove(key);
            executeAndReanimate(owner, target, level, entry.ticket);
        }
    }

    private static boolean isProtectedTarget(LivingEntity target) {
        if (target.getType().is(Tags.SEAL_IMMUNE)) {
            return true;
        }
        if (target.getMaxHealth() > ChordConfig.gravePactBossHealthThreshold()) {
            return true;
        }
        ResourceLocation id = net.minecraftforge.registries.ForgeRegistries.ENTITY_TYPES.getKey(target.getType());
        if (id != null) {
            String key = id.toString().toLowerCase(Locale.ROOT);
            boolean isWitherBoss = key.equals("minecraft:wither") || key.endsWith(":wither")
                    || key.contains("wither_boss");
            if (key.contains("dragon") || isWitherBoss || key.contains("warden")
                    || key.contains("boss") || key.contains("elder_guardian")) {
                return true;
            }
        }
        String className = target.getClass().getName().toLowerCase(Locale.ROOT);
        boolean isWitherBossClass = className.contains("witherboss")
                || (className.contains("wither") && !className.contains("skeleton"));
        return className.contains("boss") || className.contains("dragon") || isWitherBossClass;
    }

    private static void broadcastClaw(ServerLevel level, LivingEntity target, float effScale, int progress) {
        Vec3 center = target.getBoundingBox().getCenter();
        S2CChordFxPacket packet = new S2CChordFxPacket(
                S2CChordFxPacket.FX_GRAVE_PACT_CLAW,
                center.x, center.y, center.z,
                center.x, center.y, center.z,
                ChordRelicType.GRAVE_PACT.primaryColor(),
                ChordRelicType.GRAVE_PACT.secondaryColor(),
                (byte) ChordDomain.ABYSSAL.ordinal(), (byte) -1,
                effScale, 14, clampPercent(progress));
        ChordNetwork.sendFxNearby(level, center, packet);
    }

    private static void sendRise(ServerLevel level, Vec3 groundCenter, int tier) {
        int safeTier = Math.max(0, Math.min(2, tier));
        S2CChordFxPacket packet = new S2CChordFxPacket(
                S2CChordFxPacket.FX_GRAVE_PACT_RISE,
                groundCenter.x, groundCenter.y, groundCenter.z,
                groundCenter.x, groundCenter.y, groundCenter.z,
                ChordRelicType.GRAVE_PACT.primaryColor(),
                ChordRelicType.GRAVE_PACT.secondaryColor(),
                (byte) ChordDomain.ABYSSAL.ordinal(), (byte) -1,
                riseScaleForTier(safeTier), 24, safeTier);
        ChordNetwork.sendFxNearby(level, groundCenter, packet);
    }

    private static void executeAndReanimate(ServerPlayer owner, LivingEntity target,
                                            ServerLevel level,
                                            @Nullable ChordChainTicket ticket) {
        int tier = tierForHealth(target.getMaxHealth());
        Vec3 pos = target.position();
        float yaw = target.getYRot();
        float pitch = target.getXRot();
        EntityType<?> entityType = target.getType();
        sendRise(level, pos, tier);

        boolean whitelisted = entityType.is(Tags.WHITELIST);
        boolean blacklisted = entityType.is(Tags.BLACKLIST);
        boolean sealImmune = entityType.is(Tags.SEAL_IMMUNE);
        boolean boss = isProtectedTarget(target);
        boolean multipart = target.isMultipartEntity();
        boolean passenger = target.isPassenger();
        boolean standardMob = target instanceof Mob;
        boolean sameType = canSameTypeRevive(whitelisted, blacklisted, boss, sealImmune,
                multipart, passenger, standardMob, ChordConfig.gravePactAllowModMobs());
        target.discard();

        if (sameType) {
            Entity created = entityType.create(level);
            if (created instanceof Mob mob) {
                mob.setPos(pos.x, pos.y, pos.z);
                mob.setYRot(yaw);
                mob.setXRot(pitch);
                mob.setHealth(mob.getMaxHealth());
                prepareServant(mob, owner, tier);
                boolean added;
                SPAWNING_SERVANT.set(Boolean.TRUE);
                try {
                    added = level.addFreshEntity(mob);
                } finally {
                    SPAWNING_SERVANT.set(Boolean.FALSE);
                }
                if (added) {
                    trackServant(mob, owner, tier, ticket);
                } else {
                    mob.discard();
                    spawnRevenant(level, pos, yaw, tier, owner, 1.0F, ticket);
                }
                return;
            }
            if (created != null) {
                created.discard();
            }
        }
        spawnRevenant(level, pos, yaw, tier, owner, 1.0F, ticket);
    }

    private static void spawnRevenant(ServerLevel level, Vec3 pos, float yaw, int tier,
                                      ServerPlayer owner, float healthFactor,
                                      @Nullable ChordChainTicket ticket) {
        EntityType<ChordRevenantEntity> type = ChordEntities.REVENANT.get();
        ChordRevenantEntity revenant = type.create(level);
        if (revenant == null) {
            return;
        }
        revenant.setPos(pos.x, pos.y, pos.z);
        revenant.setYRot(yaw);
        revenant.setXRot(0.0F);
        revenant.setRevenantTier(tier);
        revenant.setRevenantScale(scaleForTier(tier));
        if (healthFactor > 0.0F) {
            revenant.setHealth(revenant.getMaxHealth() * healthFactor);
        }
        prepareServant(revenant, owner, tier);
        boolean added;
        SPAWNING_SERVANT.set(Boolean.TRUE);
        try {
            added = level.addFreshEntity(revenant);
        } finally {
            SPAWNING_SERVANT.set(Boolean.FALSE);
        }
        if (added) {
            trackServant(revenant, owner, tier, ticket);
        } else {
            revenant.discard();
        }
    }

    private static void prepareServant(Mob mob, ServerPlayer owner, int tier) {
        int safeTier = Math.max(0, Math.min(2, tier));
        var data = mob.getPersistentData();
        data.putBoolean(TAG_REVENANT, true);
        data.putString(TAG_SESSION, SERVER_SESSION_ID.toString());
        data.putString(TAG_OWNER, owner.getStringUUID());
        data.putInt(TAG_TIER, safeTier);
        // Deliberately never call mob.setPersistenceRequired().
        mob.setCanPickUpLoot(false);
        mob.targetSelector.removeAllGoals(goal -> true);
        mob.setTarget(null);
        mob.targetSelector.addGoal(0, new ServantTargetGoal(mob, owner.getUUID()));
        if (mob instanceof ChordRevenantEntity revenant) {
            revenant.setRevenantTier(safeTier);
            revenant.setRevenantScale(scaleForTier(safeTier));
        }
    }

    private static void trackServant(Mob mob, ServerPlayer owner, int tier,
                                     @Nullable ChordChainTicket ticket) {
        int safeTier = Math.max(0, Math.min(2, tier));
        enforceOwnerCap(owner.getUUID());

        int lifetime = Math.max(40, ChordConfig.gravePactRevenantLifetimeTicks());
        ServantEntry entry = new ServantEntry(mob, owner.getUUID(), safeTier,
                serverTick, serverTick + lifetime, nextServantOrder++, ticket);
        SERVANTS.put(mob.getId(), entry);
    }

    private static void enforceOwnerCap(UUID ownerId) {
        int max = Math.max(1, ChordConfig.gravePactMaxServantsPerPlayer());
        while (true) {
            ServantEntry oldest = null;
            int count = 0;
            for (ServantEntry candidate : SERVANTS.values()) {
                if (candidate == null || !candidate.active || !ownerId.equals(candidate.ownerId)) {
                    continue;
                }
                count++;
                if (oldest == null || candidate.order < oldest.order) {
                    oldest = candidate;
                }
            }
            if (count < max || oldest == null) {
                return;
            }
            removeServant(oldest, true);
        }
    }

    private static void removeServant(ServantEntry entry, boolean discard) {
        if (entry == null) {
            return;
        }
        entry.active = false;
        SERVANTS.remove(entry.entityId, entry);
        if (discard && entry.entity != null) {
            entry.entity.discard();
        }
    }

    public static void clearOwnerServants(UUID ownerId) {
        if (ownerId == null) {
            return;
        }
        INFECTIONS.keySet().removeIf(key -> ownerId.equals(key.ownerId()));
        List<ServantEntry> snapshot = List.copyOf(SERVANTS.values());
        for (ServantEntry entry : snapshot) {
            if (entry != null && ownerId.equals(entry.ownerId)) {
                removeServant(entry, true);
            }
        }
    }

    private static void discardAllServants() {
        List<ServantEntry> snapshot = List.copyOf(SERVANTS.values());
        for (ServantEntry entry : snapshot) {
            removeServant(entry, true);
        }
        SERVANTS.clear();
    }

    @Nullable
    private static ServerPlayer resolveOwner(LivingEntity servant, UUID ownerId) {
        if (servant == null || ownerId == null || !(servant.level() instanceof ServerLevel level)) {
            return null;
        }
        MinecraftServer server = level.getServer();
        return server != null ? server.getPlayerList().getPlayer(ownerId) : null;
    }

    private static Vec3 offsetNear(Vec3 base, double radius) {
        double angle = (base.x * 0.37D + base.z * 0.21D) * Math.PI * 2.0D;
        return base.add(Math.cos(angle) * radius, 0.0D, Math.sin(angle) * radius);
    }

    private static int clampPercent(int value) {
        return Math.max(0, Math.min(100, value));
    }

    // ------------------------------------------------------------------
    // Lightweight servant targeting goal
    // ------------------------------------------------------------------

    private static final class ServantTargetGoal extends Goal {
        private final Mob mob;
        private final UUID ownerId;
        private int refreshCooldown = 0;

        ServantTargetGoal(Mob mob, UUID ownerId) {
            this.mob = mob;
            this.ownerId = ownerId;
            this.setFlags(EnumSet.of(Goal.Flag.TARGET));
        }

        @Nullable
        private LivingEntity findTarget() {
            if (!(mob.level() instanceof ServerLevel level)) {
                return null;
            }
            MinecraftServer server = level.getServer();
            if (server == null) {
                return null;
            }
            ServerPlayer owner = server.getPlayerList().getPlayer(ownerId);
            if (owner == null || !owner.isAlive() || owner.isSpectator()
                    || owner.level() != mob.level()) {
                return null;
            }
            LivingEntity current = mob.getTarget();
            if (current != null && current.isAlive()
                    && !isProtectedFromServant(mob, current)
                    && current.distanceToSqr(owner) <= 16.0D * 16.0D) {
                return current;
            }
            LivingEntity next = ChordPipelineEngine.findNearestHostileTarget(owner, owner.position(), 16.0D);
            if (next != null && !isProtectedFromServant(mob, next)) {
                return next;
            }
            return null;
        }

        @Override
        public boolean canUse() {
            return findTarget() != null;
        }

        @Override
        public boolean canContinueToUse() {
            LivingEntity target = mob.getTarget();
            return target != null && target.isAlive() && !isProtectedFromServant(mob, target);
        }

        @Override
        public void start() {
            LivingEntity target = findTarget();
            if (target != null) {
                mob.setTarget(target);
            }
        }

        @Override
        public void stop() {
            mob.setTarget(null);
        }

        @Override
        public void tick() {
            if (--refreshCooldown > 0) {
                return;
            }
            refreshCooldown = 10;
            LivingEntity target = findTarget();
            mob.setTarget(target);
        }
    }

    static final class InfectionEntry {
        final LivingEntity target;
        final UUID ownerId;
        float infectedHp;
        long expireTick;
        @Nullable
        ChordChainTicket ticket;

        InfectionEntry(LivingEntity target, UUID ownerId, long expireTick,
                       @Nullable ChordChainTicket ticket) {
            this.target = target;
            this.ownerId = ownerId;
            this.expireTick = expireTick;
            this.ticket = ticket;
        }
    }

    private static final class ServantEntry {
        final Mob entity;
        final int entityId;
        final UUID ownerId;
        final int tier;
        final long spawnTick;
        final long expireTick;
        final long order;
        long nextAuraTick;
        long nextAiRefreshTick;
        long lastChainTick = Long.MIN_VALUE / 2L;
        @Nullable
        ChordChainTicket ticket;
        boolean active = true;

        ServantEntry(Mob entity, UUID ownerId, int tier, long spawnTick, long expireTick,
                     long order, @Nullable ChordChainTicket ticket) {
            this.entity = entity;
            this.entityId = entity.getId();
            this.ownerId = ownerId;
            this.tier = tier;
            this.spawnTick = spawnTick;
            this.expireTick = expireTick;
            this.order = order;
            this.ticket = ticket;
            this.nextAuraTick = spawnTick + 2L;
            this.nextAiRefreshTick = spawnTick;
        }
    }
}

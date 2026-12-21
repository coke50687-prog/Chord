package com.chordmod.chord.core;

import com.chordmod.chord.ChordMod;
import com.chordmod.chord.config.ChordConfig;
import com.chordmod.chord.network.ChordNetwork;
import com.chordmod.chord.network.S2CChordFxPacket;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.Comparator;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Server-side one-way sequential relay pipeline for Chord relics.
 * Each relic node executes its own one-sentence intuition and forwards a new context
 * to depth + 1; no pair-specific hardcoding is used, and all resonance emerges from
 * domain inheritance plus the shared execution budget.
 */
public final class ChordPipelineEngine {
    public static final ThreadLocal<Boolean> IN_CHORD_DAMAGE = ThreadLocal.withInitial(() -> Boolean.FALSE);

    /** Origin of a chain root; domain auto slashes never call active-charge paths. */
    public enum TriggerSource {
        ACTIVE_HIT,
        AIR_SWING,
        METRONOME,
        DOMAIN_RESONANCE,
        COMPANION
    }

    /** Root routing classification for Proxy Summon (Prism Ribbon first slot). */
    public enum ProxyRoute {
        NONE,
        ROOT_CHAIN,
        RIBBON_MARK_ONLY
    }

    private static final Map<UUID, Deque<PendingTask>> PENDING_TASKS = new HashMap<>();
    private static final List<SingularityField> SINGULARITIES = new ArrayList<>();
    private static final List<VortexField> VORTEX_FIELDS = new ArrayList<>();
    private static final Map<UUID, Long> COOLDOWNS = new HashMap<>();
    private static final Map<UUID, Long> LAST_AIR_SWING_TICKS = new HashMap<>();
    private static final Map<Integer, CrimsonBrandState> CRIMSON_BRANDS = new HashMap<>();
    private static final Map<UUID, Integer> CHROMA_COUNTERS = new HashMap<>();
    private static final Map<Integer, Long> SEAL_IMMUNE_UNTIL = new HashMap<>();
    private static final double VORTEX_MAX_PULL_ACCEL = 0.11D;
    private static final int ASTRAL_RING_HIT_COOLDOWN_TICKS = 10;
    private static final int ETHEREAL_BLADE_SHARED_COOLDOWN_TICKS = 6;
    private static final AtomicLong NEXT_ROOT_ATTACK_ID = new AtomicLong(0L);
    private static long serverTick = 0L;

    private ChordPipelineEngine() {
    }

    private static TagKey<EntityType<?>> sealImmuneTag() {
        return SealImmuneTagHolder.TAG;
    }

    private static final class SealImmuneTagHolder {
        static final TagKey<EntityType<?>> TAG =
                TagKey.create(Registries.ENTITY_TYPE, new ResourceLocation("chord", "seal_immune"));
    }

    @SubscribeEvent
    public static void onLivingHurt(LivingHurtEvent event) {
        if (event.isCanceled()) {
            return;
        }
        if (Boolean.TRUE.equals(IN_CHORD_DAMAGE.get())) {
            return;
        }
        Entity directEntity = event.getSource().getDirectEntity();
        Entity causingEntity = event.getSource().getEntity();
        if (!(directEntity instanceof ServerPlayer player) || causingEntity != player) {
            // Only direct player melee/weapon attacks qualify; ordinary projectiles and
            // ribbon effect damage never reach the mark/root routing below.
            return;
        }
        LivingEntity target = event.getEntity();
        if (target == null || target == player || target instanceof Player) {
            return;
        }
        if (target instanceof TamableAnimal tamable
                && tamable.isTame()
                && player.getUUID().equals(tamable.getOwnerUUID())) {
            return;
        }
        if (!target.isAlive()) {
            return;
        }
        float minBaseDamage = (float) ChordConfig.minBaseDamage();
        float maxBaseDamage = (float) ChordConfig.maxBaseDamage();
        float baseDamage = Math.max(minBaseDamage, Math.min(event.getAmount(), maxBaseDamage));
        long rootAttackId = nextRootAttackId();
        // Direct active attack: only this path and air-swing first real hit may grant Overdrive charge.
        ChordOverdriveManager.onActiveAttackTrigger(player);
        List<ChordRelicType> chainPreview = ChordCuriosHelper.getOrderedChordChain(player);
        ChordSpindleManager.onDirectActiveHit(player, rootAttackId, serverTick);
        ChordAvatarManager.onPlayerActiveAttack(player, target, baseDamage);
        if (classifyProxyRoute(chainPreview, ChordConfig::isRelicEnabled)
                == ProxyRoute.RIBBON_MARK_ONLY) {
            // First slot is Prism Ribbon: keep original damage + active charge, cut root chain,
            // and only update the latest marked target for the persistent ribbon.
            ChordCompanionManager.onProxyOwnerAttack(player, target, serverTick);
            return;
        }
        TriggerOptions options = new TriggerOptions();
        options.source = TriggerSource.ACTIVE_HIT;
        options.rootAttackId = rootAttackId;
        options.chainOverride = chainPreview;
        triggerWithOptions(player, target.position(), target, baseDamage, options);
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        serverTick++;
        if (!SEAL_IMMUNE_UNTIL.isEmpty() && serverTick % 20L == 0L) {
            SEAL_IMMUNE_UNTIL.entrySet().removeIf(entry -> entry.getValue() <= serverTick);
        }
        tickPullFields();
        tickCrimsonBrands();
        processPendingTasks();
        ChordSpindleManager.onServerTick(event.getServer(), serverTick);
        int metronomeInterval = Math.max(1, ChordConfig.metronomeIntervalTicks());
        if (ChordConfig.isRelicEnabled(ChordRelicType.METRONOME)
                && serverTick % metronomeInterval == 0) {
            scanMetronomePlayers(event.getServer());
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

    private static void resetState() {
        PENDING_TASKS.clear();
        SINGULARITIES.clear();
        VORTEX_FIELDS.clear();
        COOLDOWNS.clear();
        LAST_AIR_SWING_TICKS.clear();
        CRIMSON_BRANDS.clear();
        CHROMA_COUNTERS.clear();
        SEAL_IMMUNE_UNTIL.clear();
        NEXT_ROOT_ATTACK_ID.set(0L);
        ChordSpindleManager.clearAll();
        ChordChainDispatcher.resetRuntimeState();
        ChordV090BladeManager.clearRuntimeState();
        ChordCompanionManager.clearRuntimeState();
        ChordFlailManager.clearRuntimeState();
        serverTick = 0L;
    }

    private static void processPendingTasks() {
        if (PENDING_TASKS.isEmpty()) {
            return;
        }
        List<UUID> playerIds = new ArrayList<>(PENDING_TASKS.keySet());
        for (UUID playerId : playerIds) {
            Deque<PendingTask> bucket = PENDING_TASKS.get(playerId);
            if (bucket == null || bucket.isEmpty()) {
                continue;
            }
            List<PendingTask> due = new ArrayList<>();
            Iterator<PendingTask> iterator = bucket.iterator();
            int maxTasksPerTick = Math.max(1, ChordConfig.maxTasksPerPlayerPerTick());
            while (iterator.hasNext() && due.size() < maxTasksPerTick) {
                PendingTask task = iterator.next();
                if (task.executeAt <= serverTick) {
                    iterator.remove();
                    due.add(task);
                }
            }
            for (PendingTask task : due) {
                try {
                    task.action.run();
                } catch (Throwable t) {
                    ChordMod.LOGGER.warn("[Chord] Delayed pipeline task failed: {}", t.toString());
                }
            }
            Deque<PendingTask> currentBucket = PENDING_TASKS.get(playerId);
            if (currentBucket != null && currentBucket.isEmpty()) {
                PENDING_TASKS.remove(playerId);
            }
        }
    }

    private static void schedule(ChainContext ctx, int delayTicks, Runnable action) {
        UUID playerId = ctx.player.getUUID();
        Runnable guarded = () -> {
            if (ctx.player == null || ctx.player.isRemoved() || !ctx.player.isAlive()
                    || ctx.player.hasDisconnected() || ctx.player.serverLevel() != ctx.level) {
                return;
            }
            action.run();
        };
        PENDING_TASKS.computeIfAbsent(playerId, key -> new ArrayDeque<>())
                .addLast(new PendingTask(serverTick + Math.max(0, delayTicks), guarded));
    }

    private static void scanMetronomePlayers(@Nullable MinecraftServer server) {
        if (server == null) {
            return;
        }
        if (!ChordConfig.isRelicEnabled(ChordRelicType.METRONOME)) {
            return;
        }
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (player == null || !player.isAlive()) {
                continue;
            }
            if (ChordOverdriveManager.isOverdriveActive(player)) {
                continue;
            }
            List<ChordRelicType> chain = ChordCuriosHelper.getOrderedChordChain(player);
            if (!chain.contains(ChordRelicType.METRONOME)) {
                continue;
            }
            Long last = COOLDOWNS.get(player.getUUID());
            if (last != null && serverTick - last < ChordConfig.cooldownTicks()) {
                continue;
            }
            LivingEntity target = findNearestMetronomeTarget(player, ChordConfig.metronomeScanRadius());
            if (target == null) {
                continue;
            }
            float attackDamage = (float) player.getAttributeValue(Attributes.ATTACK_DAMAGE);
            float baseDamage = Math.max(6.0F, attackDamage * 0.85F);
            TriggerOptions options = new TriggerOptions();
            options.source = TriggerSource.METRONOME;
            triggerWithOptions(player, target.position(), target, baseDamage, options);
        }
    }

    @Nullable
    private static LivingEntity findNearestMetronomeTarget(ServerPlayer player, double radius) {
        if (!(player.level() instanceof ServerLevel level)) {
            return null;
        }
        AABB box = player.getBoundingBox().inflate(radius, radius, radius);
        List<LivingEntity> candidates = level.getEntitiesOfClass(LivingEntity.class, box,
                entity -> isMetronomeTarget(player, entity));
        LivingEntity best = null;
        double bestDistance = Double.MAX_VALUE;
        for (LivingEntity candidate : candidates) {
            double distance = candidate.distanceToSqr(player);
            if (distance <= radius * radius && distance < bestDistance) {
                best = candidate;
                bestDistance = distance;
            }
        }
        return best;
    }

    private static boolean isMetronomeTarget(ServerPlayer player, LivingEntity entity) {
        if (entity == null || !entity.isAlive() || entity.isSpectator()
                || entity == player || entity instanceof Player) {
            return false;
        }
        if (entity instanceof TamableAnimal tamable
                && tamable.isTame()
                && player.getUUID().equals(tamable.getOwnerUUID())) {
            return false;
        }
        return entity instanceof Enemy
                || (ChordConfig.allowTargetDummies() && isTargetDummy(entity));
    }

    /**
     * Triggers the whole sequential chain from a single hit point. Also used by /chord test.
     */
    public static boolean triggerAt(ServerPlayer player, Vec3 hitPos, @Nullable LivingEntity initialTarget, float baseDamage) {
        TriggerOptions options = new TriggerOptions();
        options.source = TriggerSource.METRONOME;
        return triggerWithOptions(player, hitPos, initialTarget, baseDamage, options);
    }

    /**
     * First enabled relic in strict Curios slot order; disabled entries are skipped before
     * deciding the effective first slot for Proxy Summon routing.
     */
    @Nullable
    public static ChordRelicType effectiveFirstRelic(@Nullable List<ChordRelicType> chain,
                                                      @Nullable java.util.function.Predicate<ChordRelicType> enabledCheck) {
        if (chain == null || chain.isEmpty()) {
            return null;
        }
        for (ChordRelicType relic : chain) {
            if (relic == null) {
                continue;
            }
            if (enabledCheck == null || enabledCheck.test(relic)) {
                return relic;
            }
        }
        return null;
    }

    /** Pure Proxy Summon routing decision used by direct attacks and flail requests. */
    public static ProxyRoute classifyProxyRoute(@Nullable List<ChordRelicType> chain,
                                                @Nullable java.util.function.Predicate<ChordRelicType> enabledCheck) {
        ChordRelicType first = effectiveFirstRelic(chain, enabledCheck);
        if (first == null) {
            return ProxyRoute.NONE;
        }
        return first == ChordRelicType.PRISM_RIBBON
                ? ProxyRoute.RIBBON_MARK_ONLY : ProxyRoute.ROOT_CHAIN;
    }

    /**
     * Independent weapon-equivalent root entry (used by Star Chain Flail pulses/recall).
     * Starts the full chain from slot 0 anchored at the emitter without relaxing
     * {@link ChordChainDispatcher#validateSource}. When the effective first slot is Prism
     * Ribbon it only marks/submits a ribbon strike request and never starts a second engine.
     */
    public static boolean triggerFromEmitter(@Nullable ServerPlayer player,
                                             @Nullable Vec3 emitterPos,
                                             @Nullable LivingEntity target,
                                             float baseDamage) {
        if (player == null || emitterPos == null || !player.isAlive()
                || player.isSpectator() || !(player.level() instanceof ServerLevel level)) {
            return false;
        }
        List<ChordRelicType> chain = ChordCuriosHelper.getOrderedChordChain(player);
        ProxyRoute route = classifyProxyRoute(chain, ChordConfig::isRelicEnabled);
        if (route == ProxyRoute.NONE) {
            return false;
        }
        Vec3 origin = finiteVec(emitterPos);
        if (route == ProxyRoute.RIBBON_MARK_ONLY) {
            ChordCompanionManager.requestRibbonStrike(player, origin, target, serverTick);
            return true;
        }
        TriggerOptions options = new TriggerOptions();
        options.source = TriggerSource.COMPANION;
        options.rootAttackId = nextRootAttackId();
        options.chainOverride = chain;
        options.anchor = ChainAnchor.emitterPath(origin,
                target != null ? target.getId() : -1);
        options.bypassCooldown = true;
        options.resetCooldown = false;
        options.forbidOverdriveCharge = true;
        options.forbidSpindleCharge = true;
        options.forbidRevenantInfect = true;
        return triggerWithOptions(player, origin, target, baseDamage, options);
    }

    private static Vec3 finiteVec(Vec3 value) {
        if (value == null || !Double.isFinite(value.x) || !Double.isFinite(value.y)
                || !Double.isFinite(value.z)) {
            return Vec3.ZERO;
        }
        return value;
    }

    public static long nextRootAttackId() {
        return NEXT_ROOT_ATTACK_ID.incrementAndGet();
    }

    public static long nextRootChainId() {
        return nextRootAttackId();
    }

    public static long currentTick() {
        return serverTick;
    }

    public static float resolveBaseDamage(ServerPlayer player) {
        float attackDamage = player != null ? (float) player.getAttributeValue(Attributes.ATTACK_DAMAGE) : 4.0F;
        float minBaseDamage = (float) ChordConfig.minBaseDamage();
        float maxBaseDamage = (float) ChordConfig.maxBaseDamage();
        return Math.max(minBaseDamage, Math.min(attackDamage, maxBaseDamage));
    }

    /** Only direct active hits and air-swing first real hits may ever grant Overdrive charge. */
    public static boolean allowsOverdriveCharge(@Nullable TriggerSource source, boolean forbidOverdriveCharge) {
        return ChordSpindleManager.allowsOverdriveCharge(source, forbidOverdriveCharge);
    }

    public static boolean allowsSpindleCharge(@Nullable TriggerSource source, boolean forbidSpindleCharge) {
        return ChordSpindleManager.isChargeSourceAllowed(source, forbidSpindleCharge);
    }

    /**
     * Issues a ticket anchored at the chain slot currently executing in {@code ctx}.
     * Root chains use {@code ctx.depth} directly; async segments add their snapshot offset
     * so nested async tickets keep the same absolute slot coordinates as the live chain.
     */
    private static ChordChainTicket issueTicketForCurrentSlot(ChainContext ctx,
                                                              float scale, float procMult,
                                                              int color, int domainOrd,
                                                              boolean addForbidOverdrive,
                                                              boolean addForbidSpindle,
                                                              boolean addForbidRevenant) {
        int sourceIndex = ctx.chainOffset + ctx.depth;
        List<ChordRelicType> snapshot = ctx.ticketSnapshot != null
                ? ctx.ticketSnapshot : ctx.chain;
        return ChordChainTicket.atSlot(ctx.player.getUUID(), ctx.level.dimension(), ctx.rootBudget,
                snapshot, sourceIndex, ctx.asyncGeneration + 1, ctx.endExclusive,
                scale, procMult, ctx.baseDamage,
                ctx.nextBonusDamageMultiplier, ctx.bladeDamageMultiplier, color, domainOrd,
                ctx.forbidOverdriveCharge || addForbidOverdrive,
                ctx.forbidSpindleCharge || addForbidSpindle,
                ctx.forbidRevenantInfect || addForbidRevenant, ctx.anchor);
    }

    /**
     * Unified async ticket dispatch: re-enters the sequential pipeline with every ticket field
     * forwarded into the new chain context.
     */
    static boolean dispatchFromTicket(ServerPlayer owner,
                                             List<ChordRelicType> validSuffix,
                                             @Nullable LivingEntity target,
                                             Vec3 hitPos,
                                             ChordChainTicket ticket,
                                             int grantedBudget,
                                             float overrideBaseDamage) {
        if (owner == null || validSuffix == null || validSuffix.isEmpty()
                || hitPos == null || ticket == null) {
            return false;
        }
        TriggerOptions options = new TriggerOptions();
        options.source = TriggerSource.DOMAIN_RESONANCE;
        options.existingRootChainId = ticket.rootChainId();
        options.chainOverride = List.copyOf(validSuffix);
        options.startDepth = 0;
        options.inheritedColor = ticket.inheritedColor();
        options.inheritedDomainOrdinal = ticket.inheritedDomainOrdinal();
        options.scale = ticket.scale();
        options.procMult = ticket.procMult();
        options.bonusDamageMultiplier = ticket.bonusDamageMultiplier();
        options.bladeDamageMultiplier = ticket.bladeDamageMultiplier();
        options.branchBudget = Math.max(0, grantedBudget);
        options.isSpine = true;
        options.forbidOverdriveCharge = ticket.forbidOverdriveCharge();
        options.forbidSpindleCharge = ticket.forbidSpindleCharge();
        options.forbidRevenantInfect = ticket.forbidRevenantInfect();
        options.anchor = ticket.anchor();
        options.asyncGeneration = ticket.generation();
        options.chainOffset = ticket.nextIndex();
        options.originalChainSnapshot = ticket.chainSnapshot();
        options.rootBudget = ticket.rootBudget();
        options.endExclusive = ticket.validEnd(validSuffix.size());
        options.bypassCooldown = true;
        options.resetCooldown = false;
        options.remainingDepth = -1;
        float baseDamage = overrideBaseDamage > 0.0F
                ? overrideBaseDamage : ticket.baseDamage();
        return triggerWithOptions(owner, hitPos, target, baseDamage, options);
    }

    private static int initialBudget(List<ChordRelicType> chain, int start) {
        for (int i = start; i < chain.size(); i++) {
            switch (chain.get(i)) {
                case NECTAR_STING:
                    return Math.max(4, ChordConfig.beeSwarmChainBudget()
                            * (ChordConfig.nectarStingBeeCount() + ChordConfig.furyHiveSplitCount()));
                case SPORE_LANTERN:
                    return Math.max(4, ChordConfig.sporeLanternChainBudget() * 3);
                case HOLLOW_SPINDLE:
                    return Math.max(4, ChordConfig.branchBudget());
                case TRUE_UMBRAL_DISC:
                    return Math.max(4, ChordConfig.trueUmbralDiscChainBudget());
                case TRUE_EXCALIBUR_ARC:
                    return Math.max(4, 12);
                case TERRA_BLADE:
                    return Math.max(4, ChordConfig.terraBladeChainBudget());
                case HORSEMAN_BLADE:
                    return Math.max(4, ChordConfig.horsemanChainBudget());
                case FESTIVE_BLADE:
                    return Math.max(4, ChordConfig.festiveChainBudget());
                case STAR_WRATH:
                    return Math.max(4, ChordConfig.starWrathChainBudget());
                case MEOW_PRISM:
                    return Math.max(4, ChordConfig.meowChainBudget());
                case ZENITH_CHORUS:
                    return Math.max(4, ChordConfig.zenithChorusChainBudget());
                default:
                    break;
            }
        }
        return Math.max(4, ChordConfig.gravePactServantChainBudget());
    }

    private static final class TriggerOptions {
        ChordChainTicket.RootBudget rootBudget;
        int endExclusive = Integer.MAX_VALUE;
        TriggerSource source = TriggerSource.METRONOME;
        long rootAttackId = 0L;
        int startDepth = 0;
        int inheritedColor = -1;
        int inheritedDomainOrdinal = -1;
        int overrideInheritedColor = -1;
        float scale = 1.0F;
        float procMult = 1.0F;
        float bonusDamageMultiplier = 1.0F;
        float bladeDamageMultiplier = 1.0F;
        int branchBudget = -1;
        int asyncGeneration = 0;
        long existingRootChainId = 0L;
        int chainOffset = 0;
        @Nullable
        List<ChordRelicType> originalChainSnapshot;
        boolean isSpine = true;
        boolean forbidOverdriveCharge = false;
        boolean forbidSpindleCharge = false;
        boolean forbidRevenantInfect = false;
        int remainingDepth = -1;
        boolean bypassCooldown = false;
        boolean resetCooldown = true;
        @Nullable
        ChainAnchor anchor;
        @Nullable
        RunState sharedRun;
        @Nullable
        List<ChordRelicType> chainOverride;
    }

    private static boolean triggerWithOptions(ServerPlayer player, Vec3 hitPos, @Nullable LivingEntity initialTarget,
                                              float baseDamage, TriggerOptions options) {
        if (player == null || hitPos == null || !(player.level() instanceof ServerLevel level)) {
            return false;
        }
        boolean overdrive = ChordOverdriveManager.isOverdriveActive(player);
        int cooldownTicks = overdrive
                ? ChordConfig.overdriveCooldownTicks()
                : ChordConfig.cooldownTicks();
        UUID playerId = player.getUUID();
        Long last = COOLDOWNS.get(playerId);
        if (!options.bypassCooldown && last != null && serverTick - last < cooldownTicks) {
            return false;
        }
        List<ChordRelicType> chain = options.chainOverride != null
                ? options.chainOverride : ChordCuriosHelper.getOrderedChordChain(player);
        if (chain == null || chain.isEmpty()) {
            return false;
        }
        if (options.startDepth < 0 || options.startDepth >= chain.size()) {
            return false;
        }
        List<ChordRelicType> frozenChain = List.copyOf(chain);
        if (options.resetCooldown) {
            COOLDOWNS.put(playerId, serverTick);
        }
        int budget = options.branchBudget >= 0
                ? options.branchBudget
                : (overdrive ? ChordConfig.overdriveBranchBudget() : ChordConfig.branchBudget());
        RunState run = options.sharedRun != null
                ? options.sharedRun : new RunState(budget, initialTarget, false);
        if (options.sharedRun == null) {
            run.airSwingGateBlocked = options.source == TriggerSource.AIR_SWING;
        }
        long rootAttackId = options.rootAttackId > 0L
                ? options.rootAttackId
                : (options.existingRootChainId > 0L
                ? options.existingRootChainId : nextRootAttackId());
        List<ChordRelicType> ticketSnapshot = options.originalChainSnapshot != null
                ? options.originalChainSnapshot : frozenChain;
        ChordChainTicket.RootBudget rootBudget = options.rootBudget != null ? options.rootBudget
                : new ChordChainTicket.RootBudget(rootAttackId, initialBudget(frozenChain, options.startDepth));
        ChainContext root = new ChainContext(run, frozenChain, player, level, hitPos, null, options.scale,
                options.inheritedColor, options.inheritedDomainOrdinal, baseDamage, initialTarget,
                options.startDepth, options.isSpine, options.procMult, false,
                 rootAttackId, options.source, options.bonusDamageMultiplier, options.overrideInheritedColor,
                 options.bladeDamageMultiplier, options.forbidOverdriveCharge,
                 options.forbidSpindleCharge, options.forbidRevenantInfect, options.remainingDepth,
                 options.asyncGeneration, options.chainOffset, ticketSnapshot, rootBudget,
                 options.endExclusive, options.anchor);
        executeStep(root);
        return true;
    }

    private static void executeStep(ChainContext ctx) {
        if (ctx.remainingDepth == 0 || ctx.depth < 0 || ctx.depth >= ctx.chain.size()) {
            return;
        }
        ChordRelicType relic = ctx.chain.get(ctx.depth);
        if (!ChordConfig.isRelicEnabled(relic)) {
            ChainContext next = buildChild(ctx, ctx.pos, ctx.prevPos, ctx.scale,
                    ctx.inheritedColor, ctx.inheritedDomainOrdinal, ctx.preferredTarget,
                    ctx.depth + 1, ctx.isSpine, ctx.procMult, false);
            executeStep(next);
            return;
        }
        if (!ctx.isSpine && !ctx.alreadyBudgeted && !ctx.run.tryConsumeBranchBudget()) {
            return;
        }

        boolean resonant = ctx.inheritedDomainOrdinal == relic.domain().ordinal();
        float incomingPower = ctx.nextPowerMult;
        float incomingScale = ctx.nextScaleMult;
        ctx.nextPowerMult = 1.0F;
        ctx.nextScaleMult = 1.0F;
        float chainBonus = Math.max(1.0F, ctx.nextBonusDamageMultiplier);
        float effScale = (resonant ? ctx.scale * (float) ChordConfig.sameDomainScaleBonus() : ctx.scale)
                * incomingScale;
        float dmgMult = (resonant ? (float) ChordConfig.sameDomainDamageBonus() : 1.0F)
                * incomingPower * chainBonus;
        if (relic.isBlade()) {
            dmgMult *= Math.max(1.0F, ctx.bladeDamageMultiplier);
            // Severed Court buffs all player-swung blade relics while the domain is active.
            if (!ctx.forbidOverdriveCharge
                    && (ctx.source == TriggerSource.ACTIVE_HIT || ctx.source == TriggerSource.AIR_SWING)
                    && ChordOverdriveManager.isDomainActive(ctx.player, ChordRelicType.SEVERED_COURT)) {
                effScale *= (float) ChordConfig.severedCourtBladeScaleMultiplier();
                dmgMult *= (float) ChordConfig.severedCourtBladeDamageMultiplier();
            }
        }

        Vec3 anchor = resolveAnchor(ctx, relic);
        if (ctx.depth > 0 && ctx.prevPos != null && ctx.prevPos.distanceToSqr(anchor) > 0.25D) {
            sendNodeFx(ctx, S2CChordFxPacket.FX_CHAIN_RELAY, ctx.prevPos, anchor, relic,
                    ctx.scale, 8, ctx.level.random.nextInt());
        }

        switch (relic) {
            case STARFALL_PENDANT -> executeStarfall(ctx, relic, anchor, effScale, dmgMult);
            case SPIRIT_SEED -> executeSpiritSeed(ctx, relic, anchor, effScale);
            case REFRACTING_PRISM -> executePrism(ctx, relic, anchor, effScale, dmgMult);
            case BIT_FUNNEL -> executeBitFunnel(ctx, relic, anchor, effScale, dmgMult);
            case METRONOME -> executeMetronome(ctx, relic, anchor, effScale);
            case HOURGLASS -> executeHourglass(ctx, relic, anchor, effScale);
            case SINGULARITY -> executeSingularity(ctx, relic, anchor, effScale, dmgMult);
            case DANDELION_SPORE -> executeDandelionSpore(ctx, relic, anchor, effScale, dmgMult);
            case FROST_CLUSTER -> executeFrostCluster(ctx, relic, anchor, effScale, dmgMult);
            case TESLA_COIL -> executeTeslaCoil(ctx, relic, anchor, effScale, dmgMult);
            case INK_SLASH -> executeInkSlash(ctx, relic, anchor, effScale, dmgMult);
            case MYRIAD_SWORDS -> executeMyriadSwords(ctx, relic, anchor, effScale, dmgMult);
            case TAIJI_ARRAY -> executeTaijiArray(ctx, relic, anchor, effScale, dmgMult);
            case DIVINE_AVATAR -> executeDivineAvatar(ctx, relic, anchor, effScale, dmgMult);
            case DIMENSION_CUT -> executeDimensionCut(ctx, relic, anchor, effScale, dmgMult);
            case EXPANDING_RING -> executeExpandingRing(ctx, relic, anchor, effScale, dmgMult);
            case BURST_ORB -> executeBurstOrb(ctx, relic, anchor, effScale, dmgMult);
            case SEAL_TALISMAN -> executeSealTalisman(ctx, relic, anchor, effScale, dmgMult);
            case HEAVENLY_TRIBULATION -> executeHeavenlyTribulation(ctx, relic, anchor, effScale, dmgMult);
            case SUPERNOVA -> executeSupernova(ctx, relic, anchor, effScale, dmgMult);
            case CRESCENT_BLADE -> executeCrescentBlade(ctx, relic, anchor, effScale, dmgMult);
            case CYCLONE_DISC -> executeCycloneDisc(ctx, relic, anchor, effScale, dmgMult);
            case CRIMSON_BLOSSOM -> executeCrimsonBlossom(ctx, relic, anchor, effScale, dmgMult);
            case JUDGMENT_SWORD -> executeJudgmentSword(ctx, relic, anchor, effScale, dmgMult);
            case AURORA_VORTEX -> executeAuroraVortex(ctx, relic, anchor, effScale, dmgMult);
            case ASTRAL_ORBIT -> executeAstralOrbit(ctx, relic, anchor, effScale, dmgMult);
            case CROSS_BEAM -> executeCrossBeam(ctx, relic, anchor, effScale, dmgMult);
            case HOLY_PILLAR -> executeHolyPillar(ctx, relic, anchor, effScale, dmgMult);
            case ETHEREAL_BLADES -> executeEtherealBlades(ctx, relic, anchor, effScale, dmgMult);
            case SEVERED_COURT -> executeSeveredCourt(ctx, relic, anchor, effScale, dmgMult);
            case HOLLOW_SPINDLE -> executeHollowSpindle(ctx, relic, anchor, effScale, dmgMult);
            case RIME_CLEAVE -> executeRimeCleave(ctx, relic, anchor, effScale, dmgMult);
            case CRIMSON_BRAND -> executeCrimsonBrand(ctx, relic, anchor, effScale, dmgMult);
            case VERDANT_GALE -> executeVerdantGale(ctx, relic, anchor, effScale, dmgMult);
            case STARLIGHT_FLURRY -> executeStarlightFlurry(ctx, relic, anchor, effScale, dmgMult);
            case CHROMA_SABER -> executeChromaSaber(ctx, relic, anchor, effScale, dmgMult);
            case UMBRAL_QUARTET -> executeUmbralQuartet(ctx, relic, anchor, effScale, dmgMult);
            case SPORE_LANTERN -> executeSporeLantern(ctx, relic, anchor, effScale, dmgMult);
            case GRAVE_PACT -> executeGravePact(ctx, relic, anchor, effScale, dmgMult);
            case ABYSSAL_TENDRIL -> executeAbyssalTendril(ctx, relic, anchor, effScale, dmgMult);
            case CRIMSON_RETURN -> executeCrimsonReturn(ctx, relic, anchor, effScale, dmgMult);
            case NECTAR_STING -> executeNectarSting(ctx, relic, anchor, effScale, dmgMult);
            case FURY_HIVE -> executeFuryHive(ctx, relic, anchor, effScale, dmgMult);
            case SUNDER_PLUME -> executeSunderPlume(ctx, relic, anchor, effScale, dmgMult);
            case SANDMAW_JAWS -> executeSandmawJaws(ctx, relic, anchor, effScale, dmgMult);
            case QUICKSAND_VORTEX -> executeQuicksandVortex(ctx, relic, anchor, effScale, dmgMult);
            case DREAD_VISAGE -> executeDreadVisage(ctx, relic, anchor, effScale, dmgMult);
            case CRIMSON_TETHER -> executeCrimsonTether(ctx, relic, anchor, effScale, dmgMult);
            case THUNDERCLAP_PALM -> executeThunderclapPalm(ctx, relic, anchor, effScale, dmgMult);
            case GLACIER_SURGE -> executeGlacierSurge(ctx, relic, anchor, effScale, dmgMult);
            case MAGMA_CRATER -> executeMagmaCrater(ctx, relic, anchor, effScale, dmgMult);
            case BREAKER_CLEAVE -> executeBreakerCleave(ctx, relic, anchor, effScale, dmgMult);
            case EXCALIBUR_ARC -> executeExcaliburArc(ctx, relic, anchor, effScale, dmgMult);
            case TRUE_UMBRAL_DISC -> executeTrueUmbralDisc(ctx, relic, anchor, effScale, dmgMult);
            case TRUE_EXCALIBUR_ARC -> executeTrueExcaliburArc(ctx, relic, anchor, effScale, dmgMult);
            case TERRA_BLADE -> executeTerraBlade(ctx, relic, anchor, effScale, dmgMult);
            case HORSEMAN_BLADE -> executeHorsemanBlade(ctx, relic, anchor, effScale, dmgMult);
            case FESTIVE_BLADE -> executeFestiveBlade(ctx, relic, anchor, effScale, dmgMult);
            case STAR_WRATH -> executeStarWrath(ctx, relic, anchor, effScale, dmgMult);
            case MEOW_PRISM -> executeMeowPrism(ctx, relic, anchor, effScale, dmgMult);
            case ZENITH_CHORUS -> executeZenithChorus(ctx, relic, anchor, effScale, dmgMult);
            case YOYO_GLOVE -> executeYoyoGlove(ctx, relic, anchor, effScale, dmgMult);
            case LUNAR_CHAKRAM -> executeLunarChakram(ctx, relic, anchor, effScale, dmgMult);
            case PRISM_RIBBON -> executePrismRibbon(ctx, relic, anchor, effScale, dmgMult);
        }
    }

    /**
     * Resolves each relic's own physical spawn anchor from the incoming handoff target/position,
     * decoupling "where the previous effect ended" from "where this relic naturally manifests".
     */
    private static Vec3 resolveAnchor(ChainContext ctx, ChordRelicType relic) {
        LivingEntity ref = resolveAnchorEntity(ctx);
        Vec3 base = switch (relic) {
            case SPIRIT_SEED, FROST_CLUSTER, STARFALL_PENDANT, MYRIAD_SWORDS, TAIJI_ARRAY,
                 HEAVENLY_TRIBULATION, JUDGMENT_SWORD, HOLY_PILLAR ->
                    resolveGroundAnchor(ctx.level, ctx.pos, ref);
            case REFRACTING_PRISM, SINGULARITY, DANDELION_SPORE, TESLA_COIL, DIMENSION_CUT,
                 SEAL_TALISMAN, SUPERNOVA, CYCLONE_DISC, AURORA_VORTEX, ASTRAL_ORBIT,
                 HOLLOW_SPINDLE, STARLIGHT_FLURRY ->
                    resolveBodyCenterAnchor(ctx.level, ctx.pos, ref);
            case METRONOME, HOURGLASS -> resolveOverheadAnchor(ctx.level, ctx.pos, ref);
            case BIT_FUNNEL -> resolveGroundAnchor(ctx.level, ctx.pos, ref);
            case INK_SLASH, EXPANDING_RING, BURST_ORB, CRESCENT_BLADE, CRIMSON_BLOSSOM,
                 CROSS_BEAM, SEVERED_COURT, RIME_CLEAVE, CRIMSON_BRAND,
                 VERDANT_GALE, CHROMA_SABER ->
                    resolveCasterChestAnchor(ctx.player);
            case ETHEREAL_BLADES -> resolveCasterBackAnchor(ctx.player);
            case DIVINE_AVATAR -> ctx.player.position();
            case UMBRAL_QUARTET -> resolveWaistAnchor(ctx, ref);
            case SPORE_LANTERN, GRAVE_PACT, SUNDER_PLUME -> resolveBodyCenterAnchor(ctx.level, ctx.pos, ref);
            case ABYSSAL_TENDRIL -> resolveGroundAnchor(ctx.level, ctx.pos, ref);
            case CRIMSON_RETURN, NECTAR_STING, FURY_HIVE -> resolveCasterChestAnchor(ctx.player);
            case SANDMAW_JAWS, DREAD_VISAGE, CRIMSON_TETHER, THUNDERCLAP_PALM ->
                    resolveBodyCenterAnchor(ctx.level, ctx.pos, ref);
            case QUICKSAND_VORTEX, GLACIER_SURGE, MAGMA_CRATER ->
                    resolveGroundAnchor(ctx.level, ctx.pos, ref);
            case BREAKER_CLEAVE -> resolveGroundAnchor(ctx.level, ctx.pos, ref);
            case EXCALIBUR_ARC -> resolveCasterChestAnchor(ctx.player);
            case TRUE_UMBRAL_DISC -> resolveWaistAnchor(ctx, ref);
            case TRUE_EXCALIBUR_ARC, TERRA_BLADE, HORSEMAN_BLADE, FESTIVE_BLADE,
                 MEOW_PRISM, ZENITH_CHORUS -> resolveCasterChestAnchor(ctx.player);
            case STAR_WRATH -> resolveGroundAnchor(ctx.level, ctx.pos, ref);
            case YOYO_GLOVE, LUNAR_CHAKRAM -> resolveCasterChestAnchor(ctx.player);
            case PRISM_RIBBON -> resolveBodyCenterAnchor(ctx.level, ctx.pos, ref);
        };
        return applyChainAnchor(ctx, base);
    }

    private static Vec3 applyChainAnchor(ChainContext ctx, Vec3 fallback) {
        if (ctx.anchor == null) {
            return fallback;
        }
        if (ctx.anchor.kind == ChainAnchor.AnchorKind.IMPACT_POINT) {
            Vec3 impact = ctx.anchor.impact();
            if (impact.lengthSqr() > 1.0E-8D) {
                return impact;
            }
        }
        Vec3 origin = ctx.anchor.origin();
        if (origin.lengthSqr() > 1.0E-8D || ctx.anchor.kind == ChainAnchor.AnchorKind.EMITTER_PATH) {
            return origin;
        }
        return fallback;
    }

    private static Vec3 resolveWaistAnchor(ChainContext ctx, @Nullable LivingEntity ref) {
        if (ctx.depth == 0 || ref == null) {
            if (ctx.depth > 0 && ctx.preferredTarget != null && ctx.preferredTarget.isAlive()) {
                return ctx.preferredTarget.position().add(0.0D, 0.9D, 0.0D);
            }
            return ctx.player.position().add(0.0D, 0.9D, 0.0D);
        }
        return ref.position().add(0.0D, 0.9D, 0.0D);
    }

    private static Vec3 resolveCasterChestAnchor(ServerPlayer player) {
        return player.position().add(0.0D, player.getBbHeight() * 0.65D, 0.0D);
    }

    private static Vec3 resolveCasterBackAnchor(ServerPlayer player) {
        Vec3 chest = resolveCasterChestAnchor(player);
        Vec3 look = player.getLookAngle();
        Vec3 horizontal = new Vec3(look.x, 0.0D, look.z);
        if (horizontal.lengthSqr() < 1.0E-4D) {
            horizontal = new Vec3(0.0D, 0.0D, 1.0D);
        }
        return chest.subtract(horizontal.normalize().scale(0.85D));
    }

    @Nullable
    private static LivingEntity resolveAnchorEntity(ChainContext ctx) {
        if (ctx.preferredTarget != null
                && ctx.preferredTarget.isAlive()
                && !(ctx.preferredTarget instanceof Player)
                && ctx.preferredTarget.position().distanceToSqr(ctx.pos) <= 16.0D) {
            return ctx.preferredTarget;
        }
        if (ctx.anchor != null && ctx.anchor.targetEntityId() >= 0
                && ctx.level != null) {
            Entity anchored = ctx.level.getEntity(ctx.anchor.targetEntityId());
            if (anchored instanceof LivingEntity living && living.isAlive()
                    && !(living instanceof Player)) {
                return living;
            }
        }
        List<LivingEntity> veryNear = findTargets(ctx, ctx.pos, 1.8D);
        return veryNear.isEmpty() ? null : veryNear.get(0);
    }

    private static Vec3 resolveGroundAnchor(ServerLevel level, Vec3 fallbackPos, @Nullable LivingEntity ref) {
        if (ref != null) {
            Vec3 feet = ref.position();
            return findGroundBelow(level, feet.add(0.0D, 0.3D, 0.0D), 3);
        }
        return findGroundBelow(level, fallbackPos.add(0.0D, 0.3D, 0.0D), 6);
    }

    private static Vec3 resolveBodyCenterAnchor(ServerLevel level, Vec3 fallbackPos, @Nullable LivingEntity ref) {
        if (ref != null) {
            return ref.getBoundingBox().getCenter();
        }
        return findGroundBelow(level, fallbackPos.add(0.0D, 0.3D, 0.0D), 6).add(0.0D, 0.9D, 0.0D);
    }

    private static Vec3 resolveOverheadAnchor(ServerLevel level, Vec3 fallbackPos, @Nullable LivingEntity ref) {
        if (ref != null) {
            return ref.position().add(0.0D, ref.getBbHeight() + 0.35D, 0.0D);
        }
        return findGroundBelow(level, fallbackPos.add(0.0D, 0.3D, 0.0D), 6).add(0.0D, 1.35D, 0.0D);
    }

    // 1) STARFALL_PENDANT
    private static void executeStarfall(ChainContext ctx, ChordRelicType relic, Vec3 anchor, float effScale, float dmgMult) {
        LivingEntity fallTarget = null;
        if (ctx.preferredTarget != null
                && ctx.preferredTarget.isAlive()
                && !(ctx.preferredTarget instanceof Player)
                && ctx.preferredTarget.position().distanceToSqr(anchor) <= 36.0D) {
            fallTarget = ctx.preferredTarget;
        }
        if (fallTarget == null) {
            List<LivingEntity> near = findTargets(ctx, anchor, 6.0D);
            if (!near.isEmpty()) {
                fallTarget = near.get(0);
            }
        }
        Vec3 dropPos = fallTarget != null
                ? findGroundBelow(ctx.level, fallTarget.position().add(0.0D, 0.3D, 0.0D), 3)
                : anchor;
        Vec3 from = dropPos.add(
                (ctx.level.random.nextDouble() * 2.0D - 1.0D) * 3.2D,
                12.0D,
                (ctx.level.random.nextDouble() * 2.0D - 1.0D) * 3.2D);

        sendNodeFx(ctx, S2CChordFxPacket.FX_STARFALL_METEOR, from, dropPos, relic,
                effScale, 10, ctx.level.random.nextInt());

        LivingEntity nextTarget = fallTarget;
        schedule(ctx, 10, () -> {
            if (!ctx.player.isAlive()) {
                return;
            }
            double radius = ChordConfig.starfallRadius() * effScale;
            for (LivingEntity target : findTargets(ctx, dropPos, radius)) {
                dealChordDamage(ctx, target,
                        ctx.baseDamage * (float) ChordConfig.starfallDamageMultiplier() * effScale * dmgMult);
            }
            playSound(ctx, dropPos, SoundEvents.AMETHYST_BLOCK_CHIME, 0.9F, 1.2F);
            playSound(ctx, dropPos, SoundEvents.FIREWORK_ROCKET_BLAST, 0.35F, 1.45F);
            continuePrimary(ctx, relic, dropPos, dropPos, ctx.scale * 0.85F, nextTarget);
        });
    }

    // 2) SPIRIT_SEED
    private static void executeSpiritSeed(ChainContext ctx, ChordRelicType relic, Vec3 anchor, float effScale) {
        Vec3 groundPos = anchor;
        Vec3 crownPos = groundPos.add(0.0D, ChordConfig.spiritSeedCrownHeight() * effScale, 0.0D);

        sendNodeFx(ctx, S2CChordFxPacket.FX_SPIRIT_TREE, groundPos, groundPos, relic,
                effScale, 80, ctx.level.random.nextInt());
        playSound(ctx, groundPos, SoundEvents.AZALEA_LEAVES_PLACE, 0.8F, 1.1F);
        playSound(ctx, groundPos, SoundEvents.AMETHYST_CLUSTER_PLACE, 0.6F, 1.35F);

        int[] pulseDelays = ctx.depth == 0 ? new int[]{15, 42, 68} : new int[]{18, 52};
        for (int i = 0; i < pulseDelays.length; i++) {
            final int pulseIndex = i;
            schedule(ctx, pulseDelays[i], () -> {
                if (!ctx.player.isAlive()) {
                    return;
                }
                sendNodeFx(ctx, S2CChordFxPacket.FX_SPIRIT_PULSE, crownPos, crownPos, relic,
                        effScale, 14, ctx.level.random.nextInt());
                double healRadius = ChordConfig.spiritSeedHealRadius() * effScale;
                float healAmount = Math.max(1.0F, ctx.player.getMaxHealth()
                        * (float) ChordConfig.spiritSeedHealRatio() * effScale);
                healPlayersInRadius(ctx, crownPos, healRadius, healAmount);
                if (pulseIndex == 0) {
                    continuePrimary(ctx, relic, crownPos, crownPos, ctx.scale * 0.78F, ctx.preferredTarget);
                } else {
                    continueSecondary(ctx, relic, crownPos, crownPos, ctx.scale * 0.78F,
                            ctx.preferredTarget, pulseIndex);
                }
            });
        }
    }

    // 3) REFRACTING_PRISM
    private static void executePrism(ChainContext ctx, ChordRelicType relic, Vec3 anchor, float effScale, float dmgMult) {
        List<LivingEntity> candidates = findTargets(ctx, anchor, ChordConfig.prismRange());
        List<LivingEntity> beamTargets = new ArrayList<>();
        for (LivingEntity target : candidates) {
            if (beamTargets.size() >= 3) {
                break;
            }
            beamTargets.add(target);
        }

        List<Vec3> impactPoints = new ArrayList<>();
        List<LivingEntity> impactEntities = new ArrayList<>();
        for (LivingEntity target : beamTargets) {
            impactEntities.add(target);
            impactPoints.add(target.getBoundingBox().getCenter());
        }

        double startAngle = ctx.level.random.nextDouble() * Math.PI * 2.0D;
        for (int i = beamTargets.size(); i < 3; i++) {
            double angle = startAngle + i * (Math.PI * 2.0D / 3.0D);
            impactPoints.add(anchor.add(Math.cos(angle) * 5.5D, 0.0D, Math.sin(angle) * 5.5D));
            impactEntities.add(null);
        }

        Vec3 prismCenter = anchor;
        schedule(ctx, 4, () -> {
            if (!ctx.player.isAlive()) {
                return;
            }
            for (int i = 0; i < impactPoints.size(); i++) {
                Vec3 impact = impactPoints.get(i);
                LivingEntity hitEntity = impactEntities.get(i);
                Vec3 beamEnd = impact;
                if (hitEntity != null && hitEntity.isAlive()) {
                    beamEnd = hitEntity.getBoundingBox().getCenter();
                    dealChordDamage(ctx, hitEntity,
                            ctx.baseDamage * (float) ChordConfig.prismDamageMultiplier() * effScale * dmgMult);
                }
                sendNodeFx(ctx, S2CChordFxPacket.FX_PRISM_BEAM, prismCenter, beamEnd, relic,
                        effScale, 12, ctx.level.random.nextInt());
                playSound(ctx, prismCenter, SoundEvents.AMETHYST_BLOCK_RESONATE,
                        0.7F, 1.15F + i * 0.08F);
                if (i == 0) {
                    continuePrimary(ctx, relic, beamEnd, beamEnd, ctx.scale * 0.76F, hitEntity);
                } else {
                    continueSecondary(ctx, relic, beamEnd, beamEnd, ctx.scale * 0.76F, hitEntity, i);
                }
            }
        });
    }

    // 4) BIT_FUNNEL
    private static void executeBitFunnel(ChainContext ctx, ChordRelicType relic, Vec3 anchor, float effScale, float dmgMult) {
        double angle = ctx.level.random.nextDouble() * Math.PI * 2.0D;
        Vec3 funnelPos = anchor.add(Math.cos(angle) * 1.8D, 2.3D, Math.sin(angle) * 1.8D);

        Vec3 aimPos = anchor.add(0.0D, 0.8D, 0.0D);
        double funnelRange = ChordConfig.bitFunnelRange();
        List<LivingEntity> initialAim = findTargets(ctx, funnelPos, funnelRange);
        if (!initialAim.isEmpty()) {
            aimPos = initialAim.get(0).getBoundingBox().getCenter();
        }
        sendNodeFx(ctx, S2CChordFxPacket.FX_BIT_FUNNEL_SPAWN, funnelPos, aimPos, relic,
                effScale, 66, ctx.level.random.nextInt());
        playSound(ctx, funnelPos, SoundEvents.BEACON_ACTIVATE, 0.45F, 0.65F);

        int[] shotDelays = ctx.depth == 0 ? new int[]{14, 34, 54} : new int[]{16, 42};
        for (int i = 0; i < shotDelays.length; i++) {
            final int shotIndex = i;
            schedule(ctx, shotDelays[i], () -> {
                if (!ctx.player.isAlive()) {
                    return;
                }
                List<LivingEntity> candidates = findTargets(ctx, funnelPos, funnelRange);
                LivingEntity hitEntity = null;
                Vec3 targetPos;
                if (!candidates.isEmpty()) {
                    hitEntity = candidates.get(0);
                    targetPos = hitEntity.getBoundingBox().getCenter();
                } else {
                    double shotAngle = ctx.level.random.nextDouble() * Math.PI * 2.0D;
                    double shotRadius = 2.0D + ctx.level.random.nextDouble() * 3.0D;
                    Vec3 guess = anchor.add(Math.cos(shotAngle) * shotRadius, 0.5D, Math.sin(shotAngle) * shotRadius);
                    targetPos = findGroundBelow(ctx.level, guess, 5);
                }
                sendNodeFx(ctx, S2CChordFxPacket.FX_BIT_FUNNEL_LASER, funnelPos, targetPos, relic,
                        effScale, 10, ctx.level.random.nextInt());
                playSound(ctx, funnelPos, SoundEvents.GUARDIAN_ATTACK, 0.55F, 1.7F);
                if (hitEntity != null && hitEntity.isAlive()) {
                    dealChordDamage(ctx, hitEntity,
                            ctx.baseDamage * (float) ChordConfig.bitFunnelDamageMultiplier() * effScale * dmgMult);
                }
                if (shotIndex == 0) {
                    continuePrimary(ctx, relic, targetPos, targetPos, ctx.scale * 0.78F, hitEntity);
                } else {
                    continueSecondary(ctx, relic, targetPos, targetPos, ctx.scale * 0.78F, hitEntity, shotIndex);
                }
            });
        }
    }

    // 5) METRONOME
    private static void executeMetronome(ChainContext ctx, ChordRelicType relic, Vec3 anchor, float effScale) {
        sendNodeFx(ctx, S2CChordFxPacket.FX_METRONOME_PULSE, anchor, anchor, relic,
                effScale, 18, ctx.level.random.nextInt());
        playSound(ctx, anchor, SoundEvents.NOTE_BLOCK_CHIME.value(), 0.85F, 1.25F);
        ctx.nextPowerMult = (float) ChordConfig.metronomeNextPowerMult();
        ctx.nextScaleMult = (float) ChordConfig.metronomeNextScaleMult();
        continuePrimary(ctx, relic, anchor, anchor, ctx.scale, ctx.preferredTarget);
    }

    // 6) HOURGLASS
    private static void executeHourglass(ChainContext ctx, ChordRelicType relic, Vec3 anchor, float effScale) {
        sendNodeFx(ctx, S2CChordFxPacket.FX_HOURGLASS_ECHO, anchor, anchor, relic,
                effScale, 34, ctx.level.random.nextInt());
        playSound(ctx, anchor, SoundEvents.AMETHYST_BLOCK_CHIME, 0.85F, 1.6F);

        if (ctx.depth + 1 < ctx.chain.size()) {
            continuePrimary(ctx, relic, anchor, anchor, ctx.scale, ctx.preferredTarget);
        }

        if (!ctx.run.isEcho) {
            schedule(ctx, ChordConfig.hourglassEchoDelayTicks(), () -> {
                if (!ctx.player.isAlive()) {
                    return;
                }
                boolean hasNext = ctx.depth + 1 < ctx.chain.size();
                if (!hasNext && ctx.depth <= 0) {
                    return;
                }
                List<ChordRelicType> echoChain;
                int startDepth;
                if (hasNext) {
                    echoChain = ctx.chain;
                    startDepth = ctx.depth + 1;
                } else {
                    echoChain = List.copyOf(ctx.chain.subList(0, ctx.depth));
                    startDepth = ctx.depth - 1;
                }
                RunState echoRun = new RunState(ChordConfig.echoBudget(), ctx.run.primaryTarget, true);
                int echoInheritedColor = ctx.overrideInheritedColor >= 0
                        ? ctx.overrideInheritedColor : relic.primaryColor();
                ChainContext echoCtx = new ChainContext(echoRun, echoChain, ctx.player, ctx.level,
                        anchor, anchor, ctx.scale, echoInheritedColor, relic.domain().ordinal(),
                        ctx.baseDamage, ctx.preferredTarget, startDepth, true, 1.0F, false,
                        ctx.rootAttackId, ctx.source, ctx.nextBonusDamageMultiplier,
                        ctx.overrideInheritedColor, ctx.bladeDamageMultiplier,
                        ctx.forbidOverdriveCharge, ctx.forbidSpindleCharge,
                        ctx.forbidRevenantInfect, -1, ctx.asyncGeneration,
                        ctx.chainOffset, ctx.ticketSnapshot, ctx.rootBudget, ctx.endExclusive,
                        ctx.anchor);
                executeStep(echoCtx);
            });
        }
    }

    // 7) SINGULARITY
    private static void executeSingularity(ChainContext ctx, ChordRelicType relic, Vec3 anchor, float effScale, float dmgMult) {
        Vec3 wellPos = anchor;
        sendNodeFx(ctx, S2CChordFxPacket.FX_SINGULARITY_WELL, wellPos, wellPos, relic,
                effScale, 30, ctx.level.random.nextInt());
        playSound(ctx, wellPos, SoundEvents.RESPAWN_ANCHOR_CHARGE, 0.45F, 1.4F);
        registerSingularity(ctx.level, wellPos, ChordConfig.singularityPullRadius() * effScale, 26);

        schedule(ctx, 26, () -> {
            if (!ctx.player.isAlive()) {
                return;
            }
            sendNodeFx(ctx, S2CChordFxPacket.FX_SINGULARITY_COLLAPSE, wellPos, wellPos, relic,
                    effScale, 14, ctx.level.random.nextInt());
            playSound(ctx, wellPos, SoundEvents.AMETHYST_CLUSTER_BREAK, 0.85F, 0.9F);
            playSound(ctx, wellPos, SoundEvents.AMETHYST_BLOCK_RESONATE, 0.6F, 0.75F);
            double radius = 3.6D * effScale;
            List<LivingEntity> victims = findTargets(ctx, wellPos, radius);
            LivingEntity nextTarget = ctx.preferredTarget;
            for (LivingEntity victim : victims) {
                dealChordDamage(ctx, victim,
                        ctx.baseDamage * (float) ChordConfig.singularityDamageMultiplier() * effScale * dmgMult);
                if (nextTarget == null) {
                    nextTarget = victim;
                }
            }
            continuePrimary(ctx, relic, wellPos, wellPos, ctx.scale, nextTarget);
        });
    }

    // 8) DANDELION_SPORE
    private static void executeDandelionSpore(ChainContext ctx, ChordRelicType relic, Vec3 anchor, float effScale, float dmgMult) {
        int count = ctx.depth == 0 ? 3 : 2;
        Vec3 origin = anchor;
        List<LivingEntity> candidates = findTargets(ctx, anchor, 10.0D);
        List<LivingEntity> chosenTargets = new ArrayList<>();
        List<Vec3> destinations = new ArrayList<>();
        double startAngle = ctx.level.random.nextDouble() * Math.PI * 2.0D;
        for (int i = 0; i < count; i++) {
            LivingEntity target = i < candidates.size() ? candidates.get(i) : null;
            if (target != null) {
                chosenTargets.add(target);
                destinations.add(target.getBoundingBox().getCenter());
            } else {
                chosenTargets.add(null);
                double angle = startAngle + i * (Math.PI * 2.0D / count);
                double radius = 4.5D;
                double floatY = 0.2D + 0.25D * Math.sin(angle * 2.0D);
                destinations.add(anchor.add(Math.cos(angle) * radius, floatY, Math.sin(angle) * radius));
            }
        }

        for (int i = 0; i < count; i++) {
            final int sporeIndex = i;
            final Vec3 destPos = destinations.get(i);
            final LivingEntity chosenTarget = chosenTargets.get(i);
            int flightTicks = 14 + i * 4;
            sendNodeFx(ctx, S2CChordFxPacket.FX_DANDELION_SPORE, origin, destPos, relic,
                    effScale, flightTicks, ctx.level.random.nextInt());
            playSound(ctx, origin, SoundEvents.NOTE_BLOCK_CHIME.value(), 0.45F, 1.55F + i * 0.08F);

            schedule(ctx, flightTicks, () -> {
                if (!ctx.player.isAlive()) {
                    return;
                }
                double burstRadius = 2.2D * effScale;
                List<LivingEntity> victims = findTargets(ctx, destPos, burstRadius);
                LivingEntity nextTarget = chosenTarget;
                for (LivingEntity victim : victims) {
                    dealChordDamage(ctx, victim,
                            ctx.baseDamage * (float) ChordConfig.dandelionDamageMultiplier() * effScale * dmgMult);
                    if (nextTarget == null) {
                        nextTarget = victim;
                    }
                }
                double healRadius = 3.0D;
                healPlayersInRadius(ctx, destPos, healRadius, (float) ChordConfig.dandelionHealAmount());
                if (sporeIndex == 0) {
                    continuePrimary(ctx, relic, destPos, destPos, ctx.scale, nextTarget);
                } else {
                    continueSecondary(ctx, relic, destPos, destPos, ctx.scale, nextTarget, sporeIndex);
                }
            });
        }
    }

    // 9) FROST_CLUSTER
    private static void executeFrostCluster(ChainContext ctx, ChordRelicType relic, Vec3 anchor, float effScale, float dmgMult) {
        Vec3 groundPos = anchor;
        sendNodeFx(ctx, S2CChordFxPacket.FX_FROST_CLUSTER, groundPos, groundPos, relic,
                effScale, 22, ctx.level.random.nextInt());
        playSound(ctx, groundPos, SoundEvents.GLASS_BREAK, 0.35F, 1.55F);
        playSound(ctx, groundPos, SoundEvents.AMETHYST_CLUSTER_BREAK, 0.7F, 1.35F);

        double burstRadius = ChordConfig.frostRadius() * effScale;
        int slowTicks = ChordConfig.frostSlowTicks();
        float frostDamageMultiplier = (float) ChordConfig.frostDamageMultiplier();
        for (LivingEntity target : findTargets(ctx, groundPos, burstRadius)) {
            dealChordDamage(ctx, target, ctx.baseDamage * frostDamageMultiplier * effScale * dmgMult);
            if (target.isAlive() && slowTicks > 0) {
                applyControlWithCap(ctx, target, MobEffects.MOVEMENT_SLOWDOWN, slowTicks, 1);
            }
        }

        schedule(ctx, 8, () -> {
            if (!ctx.player.isAlive()) {
                return;
            }
            playSound(ctx, groundPos, SoundEvents.AMETHYST_CLUSTER_BREAK, 0.45F, 1.6F);
            List<LivingEntity> candidates = findTargets(ctx, groundPos, 5.5D);
            List<LivingEntity> chosen = new ArrayList<>();
            List<Vec3> points = new ArrayList<>();
            for (LivingEntity candidate : candidates) {
                if (chosen.size() >= 2) {
                    break;
                }
                chosen.add(candidate);
                points.add(candidate.position());
            }
            double startAngle = ctx.level.random.nextDouble() * Math.PI * 2.0D;
            for (int i = points.size(); i < 2; i++) {
                double angle = startAngle + i * Math.PI;
                points.add(groundPos.add(Math.cos(angle) * 2.5D, 0.0D, Math.sin(angle) * 2.5D));
                chosen.add(null);
            }
            for (int i = 0; i < points.size(); i++) {
                Vec3 point = points.get(i);
                LivingEntity nextTarget = chosen.get(i);
                if (nextTarget == null) {
                    nextTarget = ctx.preferredTarget;
                }
                if (i == 0) {
                    continuePrimary(ctx, relic, point, groundPos, ctx.scale, nextTarget);
                } else {
                    continueSecondary(ctx, relic, point, groundPos, ctx.scale, nextTarget, i);
                }
            }
        });
    }

    // 10) TESLA_COIL
    private static void executeTeslaCoil(ChainContext ctx, ChordRelicType relic, Vec3 anchor, float effScale, float dmgMult) {
        List<Vec3> points = new ArrayList<>();
        List<LivingEntity> targets = new ArrayList<>();
        Set<Integer> visitedEntityIds = new HashSet<>();
        performTeslaSegment(ctx, relic, effScale, dmgMult, anchor, 0,
                visitedEntityIds, points, targets);
    }

    private static void performTeslaSegment(ChainContext ctx, ChordRelicType relic, float effScale, float dmgMult,
                                            Vec3 fromPos, int segmentIndex, Set<Integer> visitedEntityIds,
                                            List<Vec3> points, List<LivingEntity> targets) {
        if (!ctx.player.isAlive()) {
            return;
        }
        LivingEntity nextTarget = null;
        double jumpRange = ChordConfig.teslaJumpRange();
        for (LivingEntity candidate : findTargets(ctx, fromPos, jumpRange)) {
            if (!visitedEntityIds.contains(candidate.getId())) {
                nextTarget = candidate;
                break;
            }
        }

        Vec3 nextPos;
        if (nextTarget != null) {
            nextPos = nextTarget.getBoundingBox().getCenter();
            visitedEntityIds.add(nextTarget.getId());
        } else if (segmentIndex == 0) {
            double angle = ctx.level.random.nextDouble() * Math.PI * 2.0D;
            nextPos = ctx.pos.add(Math.cos(angle) * 5.0D, 0.0D, Math.sin(angle) * 5.0D);
        } else {
            finishTeslaCoil(ctx, relic, points, targets);
            return;
        }

        sendNodeFx(ctx, S2CChordFxPacket.FX_TESLA_ARC, fromPos, nextPos, relic,
                effScale, 10, ctx.level.random.nextInt());
        playSound(ctx, nextPos, SoundEvents.AMETHYST_BLOCK_RESONATE, 0.6F, 1.85F);
        playSound(ctx, nextPos, SoundEvents.EXPERIENCE_ORB_PICKUP, 0.4F, 1.6F);
        if (nextTarget != null && nextTarget.isAlive()) {
            dealChordDamage(ctx, nextTarget,
                    ctx.baseDamage * (float) ChordConfig.teslaDamageMultiplier() * effScale * dmgMult);
        }
        points.add(nextPos);
        targets.add(nextTarget);

        int nextSegment = segmentIndex + 1;
        if (nextSegment >= Math.max(1, ChordConfig.teslaMaxSegments())) {
            finishTeslaCoil(ctx, relic, points, targets);
            return;
        }
        boolean hasNextTarget = false;
        for (LivingEntity candidate : findTargets(ctx, nextPos, jumpRange)) {
            if (!visitedEntityIds.contains(candidate.getId())) {
                hasNextTarget = true;
                break;
            }
        }
        if (!hasNextTarget) {
            finishTeslaCoil(ctx, relic, points, targets);
            return;
        }
        final Vec3 currentPos = nextPos;
        final int currentSegment = nextSegment;
        schedule(ctx, 3, () -> performTeslaSegment(ctx, relic, effScale, dmgMult, currentPos, currentSegment,
                visitedEntityIds, points, targets));
    }

    private static void finishTeslaCoil(ChainContext ctx, ChordRelicType relic, List<Vec3> points,
                                        List<LivingEntity> targets) {
        if (points.isEmpty()) {
            return;
        }
        int primaryIndex = -1;
        for (int i = 0; i < targets.size(); i++) {
            LivingEntity target = targets.get(i);
            if (target != null && (target == ctx.preferredTarget || target == ctx.run.primaryTarget)) {
                primaryIndex = i;
                break;
            }
        }
        if (primaryIndex < 0) {
            for (int i = 0; i < targets.size(); i++) {
                if (targets.get(i) != null) {
                    primaryIndex = i;
                    break;
                }
            }
        }
        if (primaryIndex < 0) {
            primaryIndex = 0;
        }
        Vec3 primaryPos = points.get(primaryIndex);
        LivingEntity primaryTarget = targets.get(primaryIndex);
        if (primaryTarget == null) {
            primaryTarget = ctx.preferredTarget;
        }
        continuePrimary(ctx, relic, primaryPos, primaryPos, ctx.scale, primaryTarget);

        int secondaryIndex = 0;
        int maxSecondary = Math.max(0, ChordConfig.procMaxSecondaryBranches());
        for (int i = 0; i < points.size(); i++) {
            if (i == primaryIndex) {
                continue;
            }
            LivingEntity target = targets.get(i);
            if (target == null) {
                continue;
            }
            if (secondaryIndex >= maxSecondary) {
                break;
            }
            secondaryIndex++;
            Vec3 pos = points.get(i);
            continueSecondary(ctx, relic, pos, pos, ctx.scale, target, secondaryIndex);
        }
    }

    private static void continuePrimary(ChainContext ctx, ChordRelicType relic, Vec3 nextPos, Vec3 nextPrev,
                                        float nextScale, @Nullable LivingEntity nextTarget) {
        if (ctx.run.airSwingGateBlocked && ctx.depth == 0) {
            return;
        }
        int nextInheritedColor = ctx.overrideInheritedColor >= 0
                ? ctx.overrideInheritedColor : relic.primaryColor();
        ChainContext next = buildChild(ctx, nextPos, nextPrev, nextScale,
                nextInheritedColor, relic.domain().ordinal(), nextTarget,
                ctx.depth + 1, ctx.isSpine, ctx.procMult, false);
        executeStep(next);
    }

    private static void continueSecondary(ChainContext ctx, ChordRelicType relic, Vec3 nextPos, Vec3 nextPrev,
                                          float nextScale, @Nullable LivingEntity nextTarget, int branchIndex1Based) {
        continueSecondary(ctx, relic, nextPos, nextPrev, nextScale, nextTarget, branchIndex1Based, false);
    }

    private static void continueSecondary(ChainContext ctx, ChordRelicType relic, Vec3 nextPos, Vec3 nextPrev,
                                          float nextScale, @Nullable LivingEntity nextTarget,
                                          int branchIndex1Based, boolean forceForbidCharges) {
        if (ctx.run.airSwingGateBlocked && ctx.depth == 0) {
            return;
        }
        if (branchIndex1Based <= 0) {
            return;
        }
        int maxSecondary = Math.max(0, ChordConfig.procMaxSecondaryBranches());
        if (branchIndex1Based > maxSecondary) {
            return;
        }
        float nextProcMult = (float) (ctx.procMult * ChordConfig.procSecondaryFactor()
                / Math.sqrt(branchIndex1Based));
        if (nextProcMult < ChordConfig.procMinThreshold()) {
            return;
        }
        int nextDepth = ctx.depth + 1;
        if (nextTarget != null) {
            long key = (((long) nextDepth) << 32) | (nextTarget.getId() & 0xFFFFFFFFL);
            Long last = ctx.run.targetNodeCooldown.get(key);
            int cooldownTicks = Math.max(0, ChordConfig.procTargetCooldownTicks());
            if (last != null && serverTick - last < cooldownTicks) {
                return;
            }
            ctx.run.targetNodeCooldown.put(key, serverTick);
        }
        if (!ctx.run.tryConsumeBranchBudget()) {
            return;
        }
        int nextInheritedColor = ctx.overrideInheritedColor >= 0
                ? ctx.overrideInheritedColor : relic.primaryColor();
        ChainContext next = buildChild(ctx, nextPos, nextPrev, nextScale,
                nextInheritedColor, relic.domain().ordinal(), nextTarget,
                nextDepth, false, nextProcMult, true,
                forceForbidCharges || ctx.forbidOverdriveCharge,
                forceForbidCharges || ctx.forbidSpindleCharge,
                ctx.forbidRevenantInfect);
        executeStep(next);
    }

    private static ChainContext buildChild(ChainContext ctx, Vec3 pos, @Nullable Vec3 prevPos, float scale,
                                           int inheritedColor, int inheritedDomainOrdinal,
                                           @Nullable LivingEntity preferredTarget, int depth,
                                           boolean isSpine, float procMult, boolean alreadyBudgeted) {
        return buildChild(ctx, pos, prevPos, scale, inheritedColor, inheritedDomainOrdinal,
                preferredTarget, depth, isSpine, procMult, alreadyBudgeted,
                ctx.forbidOverdriveCharge, ctx.forbidSpindleCharge, ctx.forbidRevenantInfect);
    }

    private static ChainContext buildChild(ChainContext ctx, Vec3 pos, @Nullable Vec3 prevPos, float scale,
                                           int inheritedColor, int inheritedDomainOrdinal,
                                           @Nullable LivingEntity preferredTarget, int depth,
                                           boolean isSpine, float procMult, boolean alreadyBudgeted,
                                           boolean forbidOverdriveCharge,
                                           boolean forbidSpindleCharge,
                                           boolean forbidRevenantInfect) {
        int nextRemainingDepth = ctx.remainingDepth < 0 ? -1 : ctx.remainingDepth - 1;
        ChainContext next = new ChainContext(
                ctx.run, ctx.chain, ctx.player, ctx.level,
                pos, prevPos, scale,
                inheritedColor, inheritedDomainOrdinal,
                ctx.baseDamage, preferredTarget, depth, isSpine,
                procMult, alreadyBudgeted,
                ctx.rootAttackId, ctx.source, ctx.nextBonusDamageMultiplier,
                ctx.overrideInheritedColor, ctx.bladeDamageMultiplier,
                forbidOverdriveCharge, forbidSpindleCharge,
                forbidRevenantInfect, nextRemainingDepth,
                ctx.asyncGeneration, ctx.chainOffset, ctx.ticketSnapshot, ctx.rootBudget,
                ctx.endExclusive, ctx.anchor);
        next.nextPowerMult = ctx.nextPowerMult;
        next.nextScaleMult = ctx.nextScaleMult;
        return next;
    }

    public static float fxScale(float baseScale, float procMult) {
        return Math.max(0.45F, Math.min(2.2F,
                baseScale * (float) Math.sqrt(Math.max(0.08F, procMult))));
    }

    private static float fxPacketScale(byte fxType, float baseScale, float procMult) {
        if (fxType == S2CChordFxPacket.FX_TERRA_SPIN) return baseScale;
        float scaled = baseScale * (float) Math.sqrt(Math.max(0.08F, procMult));
        if (fxType == S2CChordFxPacket.FX_TAIJI_ARRAY
                || fxType == S2CChordFxPacket.FX_EXPANDING_RING
                || fxType == S2CChordFxPacket.FX_SUPERNOVA
                || fxType == S2CChordFxPacket.FX_CRIMSON_BLOSSOM
                || fxType == S2CChordFxPacket.FX_AURORA_VORTEX
                || fxType == S2CChordFxPacket.FX_ASTRAL_ORBIT
                || fxType == S2CChordFxPacket.FX_HOLY_PILLAR) {
            return Math.max(0.8F, Math.min(7.5F, scaled));
        }
        return Math.max(0.45F, Math.min(2.2F, scaled));
    }

    private static void sendNodeFx(ChainContext ctx, byte fxType, Vec3 from, Vec3 to,
                                   ChordRelicType relic, float scale, int durationTicks, int seed) {
        S2CChordFxPacket packet = new S2CChordFxPacket(
                fxType,
                from.x, from.y, from.z,
                to.x, to.y, to.z,
                relic.primaryColor(), ctx.inheritedColor,
                (byte) relic.domain().ordinal(), (byte) ctx.inheritedDomainOrdinal,
                fxPacketScale(fxType, scale, ctx.procMult), durationTicks, seed);
        ChordNetwork.sendFxNearby(ctx.level, from, packet);
    }

    private static boolean dealChordDamage(ChainContext ctx, LivingEntity target, float amount) {
        if (target == null || amount <= 0.0F || !target.isAlive()) {
            return false;
        }
        int targetId = target.getId();
        int priorHits = ctx.run.hitCounts.getOrDefault(targetId, 0);
        // Mild within-chain falloff so multiple relay nodes hitting one target cannot instantly delete it.
        float repeatScale = Math.max(
                (float) ChordConfig.repeatHitFloor(),
                (float) Math.pow(ChordConfig.repeatHitDecay(), priorHits));
        ctx.run.hitCounts.put(targetId, priorHits + 1);
        float finalAmount = amount * ctx.procMult * repeatScale * (float) ChordConfig.globalDamageMultiplier();

        boolean previous = IN_CHORD_DAMAGE.get();
        boolean hit = false;
        IN_CHORD_DAMAGE.set(Boolean.TRUE);
        try {
            target.invulnerableTime = 0;
            hit = target.hurt(ctx.level.damageSources().indirectMagic(ctx.player, ctx.player), finalAmount);
        } catch (Throwable t) {
            ChordMod.LOGGER.warn("[Chord] Chord damage failed: {}", t.toString());
        } finally {
            IN_CHORD_DAMAGE.set(previous);
        }
        if (hit) {
            if (ctx.run.airSwingGateBlocked && ctx.source == TriggerSource.AIR_SWING && ctx.depth == 0) {
                releaseAirSwingFirstHit(ctx);
                // The first real air-swing hit is treated as the direct active hit for spindle feeding.
            } else {
                ChordSpindleManager.onDerivedHit(ctx.player, ctx.rootAttackId, ctx.source,
                        ctx.forbidSpindleCharge, serverTick);
            }
        }
        return hit;
    }

    private static void releaseAirSwingFirstHit(ChainContext ctx) {
        if (!ctx.run.airSwingGateBlocked) {
            return;
        }
        ctx.run.airSwingGateBlocked = false;
        if (allowsOverdriveCharge(ctx.source, ctx.forbidOverdriveCharge)) {
            ChordOverdriveManager.onActiveAttackTrigger(ctx.player);
        }
        if (!ctx.forbidSpindleCharge) {
            ChordSpindleManager.onDirectActiveHit(ctx.player, ctx.rootAttackId, serverTick);
        }
    }

    private static void playSound(ChainContext ctx, Vec3 pos, SoundEvent sound, float volume, float pitch) {
        float adjustedVolume = volume * (float) ChordConfig.soundVolumeMultiplier();
        if (adjustedVolume <= 0.0F) {
            return;
        }
        float adjustedPitch = pitch;
        if (ctx.player != null && ChordOverdriveManager.isOverdriveActive(ctx.player)) {
            adjustedPitch = Math.min(2.0F, pitch * 1.25F);
        }
        ctx.level.playSound(null, pos.x, pos.y, pos.z, sound, SoundSource.PLAYERS, adjustedVolume, adjustedPitch);
    }

    // ------------------------------------------------------------------
    // v0.3.0 relic implementations
    // ------------------------------------------------------------------

    // 11) INK_SLASH
    private static void executeInkSlash(ChainContext ctx, ChordRelicType relic, Vec3 anchor,
                                        float effScale, float dmgMult) {
        Vec3 start = anchor;
        // v0.9.0 whitelist migration: old aerial ink wave uses full 3D aim.
        Vec3 dir = resolveAirBladeBasis(ctx, start, ctx.preferredTarget,
                ChordAimPolicy.FULL_3D).forward;
        Vec3 end = start.add(dir.scale(ChordConfig.inkSlashRange()));
        sendNodeFx(ctx, S2CChordFxPacket.FX_INK_SLASH, start, end, relic,
                effScale, 16, ctx.level.random.nextInt());
        playSound(ctx, start, SoundEvents.PLAYER_ATTACK_SWEEP, 0.8F, 1.15F);
        playSound(ctx, start, SoundEvents.AMETHYST_BLOCK_CHIME, 0.6F, 1.45F);

        double radius = Math.max(0.25D, ChordConfig.inkSlashRadius() * effScale);
        List<LivingEntity> victims = findTargetsAlongSegment(ctx, start, end, radius);
        float damage = ctx.baseDamage * (float) ChordConfig.inkSlashDamageMultiplier() * effScale * dmgMult;
        for (LivingEntity victim : victims) {
            dealChordDamage(ctx, victim, damage);
        }
        if (victims.isEmpty()) {
            continuePrimary(ctx, relic, end, end, ctx.scale * 0.86F, ctx.preferredTarget);
            return;
        }
        LivingEntity primary = choosePrimaryTarget(ctx, victims);
        Vec3 primaryPos = primary != null ? primary.getBoundingBox().getCenter() : end;
        continuePrimary(ctx, relic, primaryPos, end, ctx.scale * 0.86F, primary);
        int secondaryIndex = 0;
        int maxSecondary = Math.min(3, Math.max(0, ChordConfig.procMaxSecondaryBranches()));
        for (LivingEntity victim : victims) {
            if (victim == primary) {
                continue;
            }
            if (secondaryIndex >= maxSecondary) {
                break;
            }
            secondaryIndex++;
            continueSecondary(ctx, relic, victim.getBoundingBox().getCenter(), end,
                    ctx.scale * 0.86F, victim, secondaryIndex);
        }
    }

    public static final int MYRIAD_SWORD_COUNT = 15;
    private static final int MYRIAD_FIELD_FLAG = 0x40000000;
    private static final int MYRIAD_SINGLE_SWORD_FLAG = 0x80000000;

    public record MyriadSwordDrop(int index, int delayTicks, Vec3 landing, Vec3 overhead,
                                  int seed) {
    }

    /**
     * Plans independent sword drops inside the Bagua disc: one unique staggered delay per
     * sword, independent random landing/overhead points and a 6..12 degree diagonal tilt.
     */
    public static List<MyriadSwordDrop> planMyriadSwordDrops(@Nullable Vec3 ground,
                                                             @Nullable Vec3 arrayPos,
                                                             double arrayRadius, int count,
                                                             @Nullable RandomSource random) {
        Vec3 base = ground == null ? Vec3.ZERO : ground;
        Vec3 overheadCenter = arrayPos == null ? base.add(0.0D, 5.5D, 0.0D) : arrayPos;
        int total = Math.max(1, count);
        RandomSource rng = random == null ? RandomSource.create() : random;
        double discRadius = Math.max(0.6D, arrayRadius);
        double baseHeight = Math.max(1.5D, overheadCenter.y - base.y);
        List<MyriadSwordDrop> drops = new ArrayList<>(total);
        for (int i = 0; i < total; i++) {
            Vec3 landing = base;
            Vec3 overhead = overheadCenter;
            boolean placed = false;
            for (int attempt = 0; attempt < 16; attempt++) {
                double landAngle = rng.nextDouble() * Math.PI * 2.0D;
                double landRadius = discRadius * 0.78D * Math.sqrt(rng.nextDouble());
                Vec3 candidateLanding = base.add(
                        Math.cos(landAngle) * landRadius, 0.04D,
                        Math.sin(landAngle) * landRadius);
                double tiltDegrees = 6.0D + rng.nextDouble() * (12.0D - 6.0D);
                double tiltAngle = rng.nextDouble() * Math.PI * 2.0D;
                double height = Math.max(1.2D,
                        baseHeight + (rng.nextDouble() - 0.5D) * 1.2D);
                double horizontal = Math.tan(Math.toRadians(tiltDegrees)) * height;
                Vec3 candidateOverhead = candidateLanding.add(
                        -Math.cos(tiltAngle) * horizontal, height,
                        -Math.sin(tiltAngle) * horizontal);
                double offsetX = candidateOverhead.x - base.x;
                double offsetZ = candidateOverhead.z - base.z;
                if (Math.hypot(offsetX, offsetZ) <= discRadius + 0.05D) {
                    landing = candidateLanding;
                    overhead = candidateOverhead;
                    placed = true;
                    break;
                }
            }
            if (!placed) {
                double tiltDegrees = 6.0D + rng.nextDouble() * (12.0D - 6.0D);
                double tiltAngle = rng.nextDouble() * Math.PI * 2.0D;
                double height = Math.max(1.2D, baseHeight);
                double horizontal = Math.tan(Math.toRadians(tiltDegrees)) * height;
                landing = base.add(0.0D, 0.04D, 0.0D);
                overhead = landing.add(Math.cos(tiltAngle) * horizontal, height,
                        Math.sin(tiltAngle) * horizontal);
            }
            int delay = i * 2 + rng.nextInt(2);
            int seed = MYRIAD_SINGLE_SWORD_FLAG | ((i & 0xFF) << 16)
                    | (rng.nextInt() & 0xFFFF);
            drops.add(new MyriadSwordDrop(i, delay, landing, overhead, seed));
        }
        return List.copyOf(drops);
    }

    // 12) MYRIAD_SWORDS
    private static void executeMyriadSwords(ChainContext ctx, ChordRelicType relic, Vec3 anchor,
                                            float effScale, float dmgMult) {
        Vec3 ground = anchor;
        Vec3 arrayPos = ground.add(0.0D, 5.5D * effScale, 0.0D);
        double radius = Math.max(0.8D, ChordConfig.myriadSwordsRadius() * effScale);
        double arrayRadius = Math.max(0.8D, Math.min(radius, 2.45D * effScale));
        int fieldSeed = MYRIAD_FIELD_FLAG | (ctx.level.random.nextInt() & 0x1FFFFFFF);
        sendNodeFx(ctx, S2CChordFxPacket.FX_MYRIAD_SWORDS, ground, arrayPos, relic,
                effScale, 30, fieldSeed);
        playSound(ctx, ground, SoundEvents.AMETHYST_BLOCK_RESONATE, 0.55F, 1.2F);

        List<MyriadSwordDrop> drops = planMyriadSwordDrops(ground, arrayPos, arrayRadius,
                MYRIAD_SWORD_COUNT, ctx.level.random);
        for (MyriadSwordDrop drop : drops) {
            schedule(ctx, drop.delayTicks(), () -> {
                if (!ctx.player.isAlive()) {
                    return;
                }
                sendNodeFx(ctx, S2CChordFxPacket.FX_MYRIAD_SWORDS, drop.landing(),
                        drop.overhead(), relic, effScale, 9, drop.seed());
            });
        }

        List<LivingEntity> recorded = new ArrayList<>();
        Set<Integer> recordedIds = new HashSet<>();
        int[] waveDelays = {4, 9, 14};
        for (int i = 0; i < waveDelays.length; i++) {
            final int waveIndex = i;
            schedule(ctx, waveDelays[i], () -> {
                if (!ctx.player.isAlive()) {
                    return;
                }
                List<LivingEntity> victims = findTargets(ctx, ground, radius);
                float damage = ctx.baseDamage * (float) ChordConfig.myriadSwordsDamageMultiplier()
                        * effScale * dmgMult;
                for (LivingEntity victim : victims) {
                    dealChordDamage(ctx, victim, damage);
                    if (recordedIds.add(victim.getId())) {
                        recorded.add(victim);
                    }
                }
                SoundEvent waveSound = waveIndex % 2 == 0
                        ? SoundEvents.TRIDENT_THROW
                        : SoundEvents.EXPERIENCE_ORB_PICKUP;
                playSound(ctx, ground, waveSound, 0.55F, 1.45F);
                playSound(ctx, ground, SoundEvents.AMETHYST_CLUSTER_HIT, 0.55F, 1.3F + waveIndex * 0.08F);
                if (waveIndex == 1) {
                    continueMyriadSwords(ctx, relic, ground, recorded);
                }
            });
        }
    }

    private static void continueMyriadSwords(ChainContext ctx, ChordRelicType relic, Vec3 ground,
                                             List<LivingEntity> recorded) {
        LivingEntity primary = choosePrimaryTarget(ctx, recorded);
        Vec3 primaryPos = primary != null ? primary.getBoundingBox().getCenter() : ground;
        continuePrimary(ctx, relic, primaryPos, ground, ctx.scale * 0.82F, primary);
        int secondaryIndex = 0;
        int maxSecondary = Math.min(3, Math.max(0, ChordConfig.procMaxSecondaryBranches()));
        for (LivingEntity victim : recorded) {
            if (victim == primary) {
                continue;
            }
            if (secondaryIndex >= maxSecondary) {
                break;
            }
            secondaryIndex++;
            continueSecondary(ctx, relic, victim.getBoundingBox().getCenter(), ground,
                    ctx.scale * 0.82F, victim, secondaryIndex);
        }
    }

    // 13) TAIJI_ARRAY
    private static void executeTaijiArray(ChainContext ctx, ChordRelicType relic, Vec3 anchor,
                                          float effScale, float dmgMult) {
        Vec3 ground = anchor;
        int durationTicks = Math.max(1, ChordConfig.taijiDurationTicks());
        double radius = Math.max(0.8D, ChordConfig.taijiRadius() * effScale);
        sendNodeFx(ctx, S2CChordFxPacket.FX_TAIJI_ARRAY, ground, ground, relic,
                (float) radius, durationTicks, ctx.level.random.nextInt());
        playSound(ctx, ground, SoundEvents.BELL_BLOCK, 0.45F, 0.85F);
        playSound(ctx, ground, SoundEvents.AMETHYST_BLOCK_RESONATE, 0.6F, 1.1F);

        List<LivingEntity> recorded = new ArrayList<>();
        Set<Integer> recordedIds = new HashSet<>();
        int[] pulseDelays = {10, 25, 40, 55};
        for (int i = 0; i < pulseDelays.length; i++) {
            final int pulseIndex = i;
            schedule(ctx, pulseDelays[i], () -> {
                if (!ctx.player.isAlive()) {
                    return;
                }
                List<LivingEntity> victims = findTargets(ctx, ground, radius);
                float damage = ctx.baseDamage * (float) ChordConfig.taijiDamageMultiplier()
                        * effScale * dmgMult;
                int slowTicks = ChordConfig.taijiSlowTicks();
                for (LivingEntity victim : victims) {
                    dealChordDamage(ctx, victim, damage);
                    if (victim.isAlive() && slowTicks > 0) {
                        applyControlWithCap(ctx, victim, MobEffects.MOVEMENT_SLOWDOWN, slowTicks, 0);
                    }
                    if (recordedIds.add(victim.getId())) {
                        recorded.add(victim);
                    }
                }
                healPlayersInRadius(ctx, ground, radius, (float) ChordConfig.taijiHealAmount());
                playSound(ctx, ground, SoundEvents.AMETHYST_BLOCK_RESONATE,
                        0.32F, 1.25F + pulseIndex * 0.05F);
                if (pulseIndex == pulseDelays.length - 1) {
                    continueTaijiArray(ctx, relic, ground, recorded);
                }
            });
        }
    }

    private static void continueTaijiArray(ChainContext ctx, ChordRelicType relic, Vec3 ground,
                                           List<LivingEntity> recorded) {
        LivingEntity primary = choosePrimaryTarget(ctx, recorded);
        Vec3 primaryPos = primary != null ? primary.getBoundingBox().getCenter() : ground;
        continuePrimary(ctx, relic, primaryPos, ground, ctx.scale * 0.85F, primary);
        int secondaryIndex = 0;
        int maxSecondary = Math.min(2, Math.max(0, ChordConfig.procMaxSecondaryBranches()));
        for (LivingEntity victim : recorded) {
            if (victim == primary) {
                continue;
            }
            if (secondaryIndex >= maxSecondary) {
                break;
            }
            secondaryIndex++;
            continueSecondary(ctx, relic, victim.getBoundingBox().getCenter(), ground,
                    ctx.scale * 0.85F, victim, secondaryIndex);
        }
    }

    // 14) DIVINE_AVATAR
    private static void executeDivineAvatar(ChainContext ctx, ChordRelicType relic, Vec3 anchor,
                                            float effScale, float dmgMult) {
        int durationTicks = Math.max(1, ChordConfig.divineAvatarDurationTicks());
        Vec3 feet = ctx.player.position();
        Vec3 look = ctx.player.getLookAngle();
        ChordAvatarManager.activate(ctx.player, durationTicks, dmgMult, effScale,
                relic.primaryColor(), ctx.inheritedColor,
                (byte) relic.domain().ordinal(), (byte) ctx.inheritedDomainOrdinal);
        sendNodeFx(ctx, S2CChordFxPacket.FX_DIVINE_AVATAR_AURA, feet, look, relic,
                effScale, durationTicks, ctx.player.getId());
        playSound(ctx, feet, SoundEvents.BEACON_ACTIVATE, 0.45F, 0.7F);
        playSound(ctx, feet, SoundEvents.AMETHYST_BLOCK_CHIME, 0.65F, 1.25F);

        double shockRadius = Math.max(0.5D, ChordConfig.divineAvatarShockwaveRadius() * effScale);
        Vec3 center = feet.add(0.0D, 1.0D, 0.0D);
        List<LivingEntity> victims = findTargets(ctx, center, shockRadius);
        float shockDamage = ctx.baseDamage * (float) ChordConfig.divineAvatarShockwaveDamageMultiplier()
                * effScale * dmgMult;
        for (LivingEntity victim : victims) {
            dealChordDamage(ctx, victim, shockDamage);
        }
        LivingEntity primary = choosePrimaryTarget(ctx, victims);
        Vec3 primaryPos;
        if (primary != null) {
            primaryPos = primary.getBoundingBox().getCenter();
        } else {
            Vec3 horizontalLook = new Vec3(look.x, 0.0D, look.z);
            if (horizontalLook.lengthSqr() < 1.0E-4D) {
                horizontalLook = new Vec3(0.0D, 0.0D, 1.0D);
            }
            Vec3 guess = feet.add(horizontalLook.normalize().scale(3.0D));
            primaryPos = findGroundBelow(ctx.level, guess, 4);
        }
        continuePrimary(ctx, relic, primaryPos, feet, ctx.scale * 0.92F, primary);
    }

    // 15) DIMENSION_CUT
    private static void executeDimensionCut(ChainContext ctx, ChordRelicType relic, Vec3 anchor,
                                            float effScale, float dmgMult) {
        Vec3 center = anchor;
        double radius = Math.max(0.8D, ChordConfig.dimensionCutRadius() * effScale);
        sendNodeFx(ctx, S2CChordFxPacket.FX_DIMENSION_CUT, center, center, relic,
                effScale, 26, ctx.level.random.nextInt());
        playSound(ctx, center, SoundEvents.AMETHYST_BLOCK_CHIME, 0.8F, 1.9F);

        int delayTicks = Math.max(0, ChordConfig.dimensionCutDelayTicks());
        schedule(ctx, delayTicks, () -> {
            if (!ctx.player.isAlive()) {
                return;
            }
            playSound(ctx, center, SoundEvents.GLASS_BREAK, 0.8F, 1.35F);
            playSound(ctx, center, SoundEvents.PLAYER_ATTACK_CRIT, 0.75F, 1.25F);
            List<LivingEntity> victims = findTargets(ctx, center, radius);
            float damage = ctx.baseDamage * (float) ChordConfig.dimensionCutDamageMultiplier()
                    * effScale * dmgMult;
            for (LivingEntity victim : victims) {
                dealChordDamage(ctx, victim, damage);
            }
            LivingEntity primary = choosePrimaryTarget(ctx, victims);
            Vec3 primaryPos = primary != null ? primary.getBoundingBox().getCenter() : center;
            continuePrimary(ctx, relic, primaryPos, center, ctx.scale * 0.84F, primary);
            int secondaryIndex = 0;
            int maxSecondary = Math.min(3, Math.max(0, ChordConfig.procMaxSecondaryBranches()));
            for (LivingEntity victim : victims) {
                if (victim == primary) {
                    continue;
                }
                if (secondaryIndex >= maxSecondary) {
                    break;
                }
                secondaryIndex++;
                continueSecondary(ctx, relic, victim.getBoundingBox().getCenter(), center,
                        ctx.scale * 0.84F, victim, secondaryIndex);
            }
        });
    }

    // 16) EXPANDING_RING
    private static void executeExpandingRing(ChainContext ctx, ChordRelicType relic, Vec3 anchor,
                                             float effScale, float dmgMult) {
        Vec3 origin = anchor;
        Vec3 dir = resolveHorizontalDirection(ctx, origin, ctx.preferredTarget);
        Vec3 end = origin.add(dir.scale(ChordConfig.expandingRingRange()));
        int durationTicks = Math.max(1, ChordConfig.expandingRingDurationTicks());
        double startRadius = 1.1D * effScale;
        double maxRadius = Math.max(startRadius, ChordConfig.expandingRingMaxRadius() * effScale);
        sendNodeFx(ctx, S2CChordFxPacket.FX_EXPANDING_RING, origin, end, relic,
                (float) maxRadius, durationTicks, ctx.level.random.nextInt());
        playSound(ctx, origin, SoundEvents.BEACON_AMBIENT, 0.4F, 1.35F);
        playSound(ctx, origin, SoundEvents.AMETHYST_BLOCK_RESONATE, 0.5F, 1.55F);

        int[] stageDelays = {4, 11, 18, 25};
        boolean[] primarySent = {false};
        LivingEntity[] primaryRef = {null};
        int[] secondaryCounter = {0};
        int maxSecondary = Math.min(3, Math.max(0, ChordConfig.procMaxSecondaryBranches()));
        for (int i = 0; i < stageDelays.length; i++) {
            final int stageIndex = i;
            final int delay = stageDelays[i];
            schedule(ctx, delay, () -> {
                if (!ctx.player.isAlive()) {
                    return;
                }
                double progress = Math.max(0.0D, Math.min(1.0D, delay / (double) durationTicks));
                Vec3 center = origin.add(end.subtract(origin).scale(progress));
                double radius = startRadius + (maxRadius - startRadius) * progress;
                playSound(ctx, center, SoundEvents.AMETHYST_BLOCK_RESONATE,
                        0.28F, 1.2F + stageIndex * 0.06F);
                List<LivingEntity> victims = findTargets(ctx, center, radius);
                float damage = ctx.baseDamage * (float) ChordConfig.expandingRingDamageMultiplier()
                        * effScale * dmgMult;
                for (LivingEntity victim : victims) {
                    dealChordDamage(ctx, victim, damage);
                }
                LivingEntity stagePrimary = null;
                if (!primarySent[0]) {
                    stagePrimary = choosePrimaryTarget(ctx, victims);
                    if (stagePrimary != null && containsRef(victims, stagePrimary)) {
                        primarySent[0] = true;
                        primaryRef[0] = stagePrimary;
                        continuePrimary(ctx, relic, stagePrimary.getBoundingBox().getCenter(), center,
                                ctx.scale * 0.85F, stagePrimary);
                    } else {
                        stagePrimary = null;
                    }
                }
                for (LivingEntity victim : victims) {
                    if (victim == stagePrimary || victim == primaryRef[0]) {
                        continue;
                    }
                    if (secondaryCounter[0] >= maxSecondary) {
                        break;
                    }
                    secondaryCounter[0]++;
                    continueSecondary(ctx, relic, victim.getBoundingBox().getCenter(), center,
                            ctx.scale * 0.85F, victim, secondaryCounter[0]);
                }
                if (stageIndex == stageDelays.length - 1 && !primarySent[0]) {
                    primarySent[0] = true;
                    continuePrimary(ctx, relic, end, end, ctx.scale * 0.85F, ctx.preferredTarget);
                }
            });
        }
    }

    // 17) BURST_ORB
    private static void executeBurstOrb(ChainContext ctx, ChordRelicType relic, Vec3 anchor,
                                        float effScale, float dmgMult) {
        Vec3 origin = anchor;
        LivingEntity aimTarget = ctx.preferredTarget;
        if (aimTarget != null && (!aimTarget.isAlive() || aimTarget instanceof Player)) {
            aimTarget = null;
        }
        if (aimTarget == null) {
            List<LivingEntity> nearby = findTargets(ctx, origin, 12.0D);
            if (!nearby.isEmpty()) {
                aimTarget = nearby.get(0);
            }
        }
        Vec3 landing;
        if (aimTarget != null) {
            landing = findGroundBelow(ctx.level, aimTarget.position().add(0.0D, 0.3D, 0.0D), 4);
        } else {
            Vec3 look = ctx.player.getLookAngle();
            Vec3 horizontal = new Vec3(look.x, 0.0D, look.z);
            if (horizontal.lengthSqr() < 1.0E-4D) {
                horizontal = new Vec3(0.0D, 0.0D, 1.0D);
            }
            Vec3 guess = origin.add(horizontal.normalize().scale(6.0D));
            landing = findGroundBelow(ctx.level, guess, 6);
        }
        sendNodeFx(ctx, S2CChordFxPacket.FX_BURST_ORB, origin, landing, relic,
                effScale, 12, ctx.level.random.nextInt());

        final LivingEntity mainTarget = aimTarget;
        schedule(ctx, 12, () -> {
            if (!ctx.player.isAlive()) {
                return;
            }
            playSound(ctx, landing, SoundEvents.FIREWORK_ROCKET_BLAST, 0.35F, 1.45F);
            playSound(ctx, landing, SoundEvents.AMETHYST_CLUSTER_BREAK, 0.8F, 1.2F);
            double radius = Math.max(0.5D, ChordConfig.burstOrbRadius() * effScale);
            List<LivingEntity> victims = findTargets(ctx, landing, radius);
            float damage = ctx.baseDamage * (float) ChordConfig.burstOrbDamageMultiplier()
                    * effScale * dmgMult;
            for (LivingEntity victim : victims) {
                dealChordDamage(ctx, victim, damage);
            }
            LivingEntity primary = choosePrimaryTarget(ctx, victims);
            if (primary == null) {
                primary = mainTarget;
            }
            continuePrimary(ctx, relic, landing, landing, ctx.scale * 0.86F, primary);

            int dropletCount = Math.max(0, ChordConfig.burstOrbDropletCount());
            double minDist = Math.max(0.5D, ChordConfig.burstOrbDropletMinDistance());
            double maxDist = Math.max(minDist, ChordConfig.burstOrbDropletMaxDistance());
            for (int i = 0; i < dropletCount; i++) {
                final int dropletIndex = i;
                double angle = ctx.level.random.nextDouble() * Math.PI * 2.0D;
                double distance = minDist + ctx.level.random.nextDouble() * (maxDist - minDist);
                Vec3 guess = new Vec3(landing.x + Math.cos(angle) * distance,
                        landing.y + 2.0D,
                        landing.z + Math.sin(angle) * distance);
                Vec3 dropletLanding = findGroundBelow(ctx.level, guess, 10);
                sendNodeFx(ctx, S2CChordFxPacket.FX_BURST_DROPLET, landing, dropletLanding, relic,
                        effScale * 0.82F, 10, ctx.level.random.nextInt());
                schedule(ctx, 10, () -> {
                    if (!ctx.player.isAlive()) {
                        return;
                    }
                    double dropletRadius = Math.max(0.4D, ChordConfig.burstOrbDropletRadius() * effScale);
                    List<LivingEntity> dropletVictims = findTargets(ctx, dropletLanding, dropletRadius);
                    float dropletDamage = ctx.baseDamage
                            * (float) ChordConfig.burstOrbDropletDamageMultiplier()
                            * effScale * dmgMult;
                    for (LivingEntity victim : dropletVictims) {
                        dealChordDamage(ctx, victim, dropletDamage);
                    }
                    if (dropletIndex < 3) {
                        LivingEntity dropletTarget = choosePrimaryTarget(ctx, dropletVictims);
                        if (dropletTarget == null) {
                            dropletTarget = mainTarget;
                        }
                        continueSecondary(ctx, relic, dropletLanding, landing, ctx.scale * 0.8F,
                                dropletTarget, dropletIndex + 1);
                    }
                });
            }
        });
    }

    // ------------------------------------------------------------------
    // v0.4.0 relic implementations
    // ------------------------------------------------------------------

    // 18) SEAL_TALISMAN
    private static void executeSealTalisman(ChainContext ctx, ChordRelicType relic, Vec3 anchor,
                                            float effScale, float dmgMult) {
        Vec3 center = anchor;
        sendNodeFx(ctx, S2CChordFxPacket.FX_SEAL_TALISMAN, center, center, relic,
                effScale, 26, ctx.level.random.nextInt());
        playSound(ctx, center, SoundEvents.ENCHANTMENT_TABLE_USE, 0.55F, 1.35F);

        schedule(ctx, 14, () -> {
            if (!ctx.player.isAlive()) {
                return;
            }
            double radius = Math.max(0.5D, ChordConfig.sealTalismanRadius() * effScale);
            List<LivingEntity> victims = findTargets(ctx, center, radius);
            float damage = ctx.baseDamage * (float) ChordConfig.sealTalismanDamageMultiplier()
                    * effScale * dmgMult;
            for (LivingEntity victim : victims) {
                dealChordDamage(ctx, victim, damage);
            }
            playSound(ctx, center, SoundEvents.BLAZE_SHOOT, 0.45F, 1.15F);
            playSound(ctx, center, SoundEvents.AMETHYST_CLUSTER_BREAK, 0.65F, 1.3F);
            applySealTalismanControl(ctx, victims);

            LivingEntity primary = choosePrimaryTarget(ctx, victims);
            Vec3 primaryPos = primary != null ? primary.getBoundingBox().getCenter() : center;
            continuePrimary(ctx, relic, primaryPos, center, ctx.scale * 0.85F, primary);
            int secondaryIndex = 0;
            int maxSecondary = Math.min(3, Math.max(0, ChordConfig.procMaxSecondaryBranches()));
            for (LivingEntity victim : victims) {
                if (victim == primary) {
                    continue;
                }
                if (secondaryIndex >= maxSecondary) {
                    break;
                }
                secondaryIndex++;
                continueSecondary(ctx, relic, victim.getBoundingBox().getCenter(), center,
                        ctx.scale * 0.85F, victim, secondaryIndex);
            }
        });
    }

    private static void applySealTalismanControl(ChainContext ctx, List<LivingEntity> victims) {
        int bindTicks = Math.max(0, ChordConfig.sealTalismanBindTicks());
        int immunityTicks = Math.max(0, ChordConfig.sealTalismanImmunityTicks());
        for (LivingEntity victim : victims) {
            if (victim == null || !victim.isAlive()) {
                continue;
            }
            if (isBossLike(victim) || hasSealImmuneTag(victim)) {
                applyControlWithCap(ctx, victim, MobEffects.WEAKNESS, 40, 0);
                continue;
            }
            Long immuneUntil = SEAL_IMMUNE_UNTIL.get(victim.getId());
            if (immuneUntil != null && serverTick < immuneUntil) {
                continue;
            }
            boolean bound = bindTicks > 0
                    && applyControlWithCap(ctx, victim, MobEffects.MOVEMENT_SLOWDOWN, bindTicks, 4);
            applyControlWithCap(ctx, victim, MobEffects.WEAKNESS, 30, 0);
            if (bound || bindTicks <= 0) {
                SEAL_IMMUNE_UNTIL.put(victim.getId(), serverTick + immunityTicks);
            }
        }
    }

    private static boolean hasSealImmuneTag(LivingEntity entity) {
        return entity != null && entity.getType().is(sealImmuneTag());
    }

    // 19) HEAVENLY_TRIBULATION
    private static void executeHeavenlyTribulation(ChainContext ctx, ChordRelicType relic, Vec3 anchor,
                                                   float effScale, float dmgMult) {
        Vec3 ground = anchor;
        Vec3 cloud = ground.add(0.0D, 9.0D, 0.0D);
        sendNodeFx(ctx, S2CChordFxPacket.FX_HEAVENLY_LIGHTNING, ground, cloud, relic,
                effScale, 24, ctx.level.random.nextInt());
        playSound(ctx, cloud, SoundEvents.LIGHTNING_BOLT_THUNDER, 0.35F, 1.4F);
        ChordBellManager.tryActivate(ctx.player, effScale, relic.primaryColor(), ctx.inheritedColor,
                (byte) relic.domain().ordinal(), (byte) ctx.inheritedDomainOrdinal);

        schedule(ctx, 8, () -> {
            if (!ctx.player.isAlive()) {
                return;
            }
            playSound(ctx, ground, SoundEvents.LIGHTNING_BOLT_IMPACT, 0.55F, 1.2F);
            playSound(ctx, ground, SoundEvents.AMETHYST_BLOCK_CHIME, 0.6F, 1.35F);
            double radius = Math.max(0.8D, ChordConfig.heavenlyTribulationRadius() * effScale);
            List<LivingEntity> victims = findTargets(ctx, ground, radius);
            float damage = ctx.baseDamage
                    * (float) ChordConfig.heavenlyTribulationDamageMultiplier() * effScale * dmgMult;
            for (LivingEntity victim : victims) {
                dealChordDamage(ctx, victim, damage);
            }
            LivingEntity primary = choosePrimaryTarget(ctx, victims);
            Vec3 primaryPos = primary != null ? primary.getBoundingBox().getCenter() : ground;
            continuePrimary(ctx, relic, primaryPos, ground, ctx.scale * 0.84F, primary);
            int secondaryIndex = 0;
            int maxSecondary = Math.min(3, Math.max(0, ChordConfig.procMaxSecondaryBranches()));
            for (LivingEntity victim : victims) {
                if (victim == primary) {
                    continue;
                }
                if (secondaryIndex >= maxSecondary) {
                    break;
                }
                secondaryIndex++;
                continueSecondary(ctx, relic, victim.getBoundingBox().getCenter(), ground,
                        ctx.scale * 0.84F, victim, secondaryIndex);
            }
        });
    }

    // 20) SUPERNOVA
    private static void executeSupernova(ChainContext ctx, ChordRelicType relic, Vec3 anchor,
                                         float effScale, float dmgMult) {
        Vec3 center = anchor;
        double radius = Math.max(1.2D, ChordConfig.supernovaRadius() * effScale);
        sendNodeFx(ctx, S2CChordFxPacket.FX_SUPERNOVA, center, center, relic,
                (float) radius, 32, ctx.level.random.nextInt());
        playSound(ctx, center, SoundEvents.BEACON_POWER_SELECT, 0.6F, 1.2F);
        playSound(ctx, center, SoundEvents.AMETHYST_BLOCK_RESONATE, 0.65F, 1.35F);

        schedule(ctx, 12, () -> {
            if (!ctx.player.isAlive()) {
                return;
            }
            playSound(ctx, center, SoundEvents.GENERIC_EXPLODE, 0.45F, 1.45F);
            playSound(ctx, center, SoundEvents.AMETHYST_CLUSTER_BREAK, 0.75F, 1.25F);
            List<LivingEntity> victims = findTargets(ctx, center, radius);
            float damage = ctx.baseDamage * (float) ChordConfig.supernovaDamageMultiplier()
                    * effScale * dmgMult;
            for (LivingEntity victim : victims) {
                dealChordDamage(ctx, victim, damage);
            }
            LivingEntity primary = choosePrimaryTarget(ctx, victims);
            Vec3 primaryPos = primary != null ? primary.getBoundingBox().getCenter() : center;
            continuePrimary(ctx, relic, primaryPos, center, ctx.scale * 0.84F, primary);
            int secondaryIndex = 0;
            int maxSecondary = Math.min(3, Math.max(0, ChordConfig.procMaxSecondaryBranches()));
            for (LivingEntity victim : victims) {
                if (victim == primary) {
                    continue;
                }
                if (secondaryIndex >= maxSecondary) {
                    break;
                }
                secondaryIndex++;
                continueSecondary(ctx, relic, victim.getBoundingBox().getCenter(), center,
                        ctx.scale * 0.84F, victim, secondaryIndex);
            }
        });
    }

    // 21) CRESCENT_BLADE
    private static void executeCrescentBlade(ChainContext ctx, ChordRelicType relic, Vec3 anchor,
                                             float effScale, float dmgMult) {
        Vec3 start = anchor;
        // v0.9.0 whitelist migration: crescent blade uses full 3D aim.
        Vec3 dir = resolveAirBladeBasis(ctx, start, ctx.preferredTarget,
                ChordAimPolicy.FULL_3D).forward;
        Vec3 end = start.add(dir.scale(ChordConfig.crescentBladeRange()));
        sendNodeFx(ctx, S2CChordFxPacket.FX_CRESCENT_BLADE, start, end, relic,
                effScale, 15, ctx.level.random.nextInt());
        playSound(ctx, start, SoundEvents.PLAYER_ATTACK_SWEEP, 0.75F, 1.45F);
        playSound(ctx, start, SoundEvents.EXPERIENCE_ORB_PICKUP, 0.55F, 1.65F);

        double corridorRadius = Math.max(0.25D,
                ChordConfig.crescentBladeWidth() * 0.5D * effScale);
        List<LivingEntity> victims = findTargetsAlongSegment(ctx, start, end, corridorRadius);
        float damage = ctx.baseDamage * (float) ChordConfig.crescentBladeDamageMultiplier()
                * effScale * dmgMult;
        for (LivingEntity victim : victims) {
            dealChordDamage(ctx, victim, damage);
        }
        if (victims.isEmpty()) {
            continuePrimary(ctx, relic, end, end, ctx.scale * 0.86F, ctx.preferredTarget);
            return;
        }
        LivingEntity primary = choosePrimaryTarget(ctx, victims);
        Vec3 primaryPos = primary != null ? primary.getBoundingBox().getCenter() : end;
        continuePrimary(ctx, relic, primaryPos, end, ctx.scale * 0.86F, primary);
        int secondaryIndex = 0;
        int maxSecondary = Math.min(3, Math.max(0, ChordConfig.procMaxSecondaryBranches()));
        for (LivingEntity victim : victims) {
            if (victim == primary) {
                continue;
            }
            if (secondaryIndex >= maxSecondary) {
                break;
            }
            secondaryIndex++;
            continueSecondary(ctx, relic, victim.getBoundingBox().getCenter(), end,
                    ctx.scale * 0.86F, victim, secondaryIndex);
        }
    }

    // 22) CYCLONE_DISC
    private static void executeCycloneDisc(ChainContext ctx, ChordRelicType relic, Vec3 anchor,
                                           float effScale, float dmgMult) {
        Vec3 start = anchor;
        int maxHops = Math.max(1, ChordConfig.cycloneDiscMaxHops());
        double targetRange = Math.max(1.0D, ChordConfig.cycloneDiscTargetRange());
        LivingEntity firstTarget = chooseFirstCycloneTarget(ctx, start, targetRange);
        Vec3 dest;
        if (firstTarget != null) {
            dest = firstTarget.getBoundingBox().getCenter();
        } else {
            Vec3 look = ctx.player.getLookAngle();
            Vec3 horizontal = new Vec3(look.x, 0.0D, look.z);
            if (horizontal.lengthSqr() < 1.0E-4D) {
                horizontal = new Vec3(0.0D, 0.0D, 1.0D);
            }
            dest = start.add(horizontal.normalize().scale(6.0D));
        }
        CycloneDiscState state = new CycloneDiscState();
        sendNodeFx(ctx, S2CChordFxPacket.FX_CYCLONE_DISC, start, dest, relic,
                effScale, 8, ctx.level.random.nextInt());
        final Vec3 hopStart = start;
        final Vec3 hopEnd = dest;
        schedule(ctx, 8, () -> performCycloneHop(ctx, relic, effScale, dmgMult,
                hopStart, hopEnd, 0, maxHops, targetRange, state));
    }

    @Nullable
    private static LivingEntity chooseFirstCycloneTarget(ChainContext ctx, Vec3 start, double range) {
        List<LivingEntity> candidates = findTargets(ctx, start, range);
        if (candidates.isEmpty()) {
            return null;
        }
        LivingEntity preferred = ctx.preferredTarget != null ? ctx.preferredTarget : ctx.run.primaryTarget;
        if (preferred != null && containsRef(candidates, preferred)
                && preferred.getBoundingBox().getCenter().distanceToSqr(start) > 0.25D) {
            return preferred;
        }
        for (LivingEntity candidate : candidates) {
            if (candidate.getBoundingBox().getCenter().distanceToSqr(start) > 0.25D) {
                return candidate;
            }
        }
        return candidates.get(0);
    }

    @Nullable
    private static LivingEntity chooseNextCycloneTarget(ChainContext ctx, Vec3 from, double range,
                                                        CycloneDiscState state) {
        List<LivingEntity> candidates = findTargets(ctx, from, range);
        LivingEntity best = null;
        int bestHits = Integer.MAX_VALUE;
        double bestDistanceSq = Double.MAX_VALUE;
        for (LivingEntity candidate : candidates) {
            int hits = state.hitCounts.getOrDefault(candidate.getId(), 0);
            if (hits >= 2) {
                continue;
            }
            double distanceSq = candidate.getBoundingBox().getCenter().distanceToSqr(from);
            if (distanceSq < 0.25D) {
                continue;
            }
            if (hits < bestHits || (hits == bestHits && distanceSq < bestDistanceSq)) {
                best = candidate;
                bestHits = hits;
                bestDistanceSq = distanceSq;
            }
        }
        return best;
    }

    private static void performCycloneHop(ChainContext ctx, ChordRelicType relic, float effScale, float dmgMult,
                                          Vec3 hopStart, Vec3 hopEnd, int hopIndex, int maxHops,
                                          double targetRange, CycloneDiscState state) {
        if (!ctx.player.isAlive()) {
            return;
        }
        double cutRadius = Math.max(0.4D, ChordConfig.cycloneDiscRadius() * effScale);
        List<LivingEntity> victims = findTargets(ctx, hopEnd, cutRadius);
        List<LivingEntity> hitNow = new ArrayList<>();
        float damage = ctx.baseDamage * (float) ChordConfig.cycloneDiscDamageMultiplier()
                * effScale * dmgMult;
        for (LivingEntity victim : victims) {
            int id = victim.getId();
            int hits = state.hitCounts.getOrDefault(id, 0);
            if (hits >= 2) {
                continue;
            }
            state.hitCounts.put(id, hits + 1);
            dealChordDamage(ctx, victim, damage);
            hitNow.add(victim);
        }
        playSound(ctx, hopEnd, SoundEvents.TRIDENT_RIPTIDE_1, 0.35F, 1.35F);
        playSound(ctx, hopEnd, SoundEvents.AMETHYST_BLOCK_CHIME, 0.55F, 1.5F);

        if (hopIndex == 0) {
            LivingEntity primary = hitNow.isEmpty() ? null : choosePrimaryTarget(ctx, hitNow);
            if (primary != null) {
                state.primaryTarget = primary;
            }
            Vec3 primaryPos = primary != null ? primary.getBoundingBox().getCenter() : hopEnd;
            continuePrimary(ctx, relic, primaryPos, hopEnd, ctx.scale * 0.84F,
                    primary != null ? primary : ctx.preferredTarget);
        } else {
            int maxSecondary = Math.min(3, Math.max(0, ChordConfig.procMaxSecondaryBranches()));
            for (LivingEntity victim : hitNow) {
                if (victim == state.primaryTarget) {
                    continue;
                }
                if (!state.secondarySent.add(victim.getId())) {
                    continue;
                }
                if (state.secondaryCount >= maxSecondary) {
                    break;
                }
                state.secondaryCount++;
                continueSecondary(ctx, relic, victim.getBoundingBox().getCenter(), hopEnd,
                        ctx.scale * 0.84F, victim, state.secondaryCount);
            }
        }

        if (hopIndex + 1 >= maxHops) {
            return;
        }
        LivingEntity nextTarget = chooseNextCycloneTarget(ctx, hopEnd, targetRange, state);
        if (nextTarget == null) {
            return;
        }
        Vec3 nextEnd = nextTarget.getBoundingBox().getCenter();
        sendNodeFx(ctx, S2CChordFxPacket.FX_CYCLONE_DISC, hopEnd, nextEnd, relic,
                effScale, 8, ctx.level.random.nextInt());
        final Vec3 fromPos = hopEnd;
        final Vec3 toPos = nextEnd;
        int nextHopIndex = hopIndex + 1;
        schedule(ctx, 8, () -> performCycloneHop(ctx, relic, effScale, dmgMult,
                fromPos, toPos, nextHopIndex, maxHops, targetRange, state));
    }

    // 23) CRIMSON_BLOSSOM
    private static void executeCrimsonBlossom(ChainContext ctx, ChordRelicType relic, Vec3 anchor,
                                              float effScale, float dmgMult) {
        Vec3 start = anchor;
        LivingEntity mainTarget = ctx.preferredTarget;
        if (mainTarget != null && (!mainTarget.isAlive() || mainTarget instanceof Player)) {
            mainTarget = null;
        }
        if (mainTarget == null) {
            List<LivingEntity> nearby = findTargets(ctx, start, 12.0D);
            if (!nearby.isEmpty()) {
                mainTarget = nearby.get(0);
            }
        }
        Vec3 impact;
        if (mainTarget != null) {
            impact = mainTarget.getBoundingBox().getCenter();
        } else {
            Vec3 look = ctx.player.getLookAngle();
            Vec3 horizontal = new Vec3(look.x, 0.0D, look.z);
            if (horizontal.lengthSqr() < 1.0E-4D) {
                horizontal = new Vec3(0.0D, 0.0D, 1.0D);
            }
            impact = start.add(horizontal.normalize().scale(7.0D));
        }
        sendNodeFx(ctx, S2CChordFxPacket.FX_CRIMSON_LANCE, start, impact, relic,
                effScale, 8, ctx.level.random.nextInt());
        playSound(ctx, start, SoundEvents.TRIDENT_THROW, 0.75F, 1.55F);

        final LivingEntity primaryTarget = mainTarget;
        final double maxRadius = Math.max(1.0D, ChordConfig.crimsonBlossomRadius() * effScale);
        schedule(ctx, 8, () -> {
            if (!ctx.player.isAlive()) {
                return;
            }
            playSound(ctx, impact, SoundEvents.AMETHYST_BLOCK_CHIME, 0.65F, 1.4F);
            playSound(ctx, impact, SoundEvents.FIREWORK_ROCKET_TWINKLE, 0.4F, 1.35F);
            sendNodeFx(ctx, S2CChordFxPacket.FX_CRIMSON_BLOSSOM, impact, impact, relic,
                    (float) maxRadius, 26, ctx.level.random.nextInt());
            if (primaryTarget != null && primaryTarget.isAlive()) {
                dealChordDamage(ctx, primaryTarget, ctx.baseDamage
                        * (float) ChordConfig.crimsonBlossomLanceDamageMultiplier() * effScale * dmgMult);
            }
            LivingEntity primary = primaryTarget != null && primaryTarget.isAlive() ? primaryTarget : null;
            if (primary == null) {
                List<LivingEntity> bloomVictims = findTargets(ctx, impact, maxRadius);
                primary = choosePrimaryTarget(ctx, bloomVictims);
            }
            Vec3 primaryPos = primary != null ? primary.getBoundingBox().getCenter() : impact;
            continuePrimary(ctx, relic, primaryPos, impact, ctx.scale * 0.85F,
                    primary != null ? primary : ctx.preferredTarget);

            Set<Integer> hitIds = new HashSet<>();
            int[] secondaryCounter = {0};
            int maxSecondary = Math.min(3, Math.max(0, ChordConfig.procMaxSecondaryBranches()));
            int[] beatDelays = {5, 11, 17};
            double[] beatRatios = {0.40D, 0.72D, 1.0D};
            final LivingEntity primaryRef = primary;
            for (int i = 0; i < beatDelays.length; i++) {
                final int delay = beatDelays[i];
                final double ratio = beatRatios[i];
                schedule(ctx, delay, () -> {
                    if (!ctx.player.isAlive()) {
                        return;
                    }
                    double radius = maxRadius * ratio;
                    List<LivingEntity> victims = findTargets(ctx, impact, radius);
                    float petalDamage = ctx.baseDamage
                            * (float) ChordConfig.crimsonBlossomPetalDamageMultiplier()
                            * effScale * dmgMult;
                    for (LivingEntity victim : victims) {
                        if (!hitIds.add(victim.getId())) {
                            continue;
                        }
                        dealChordDamage(ctx, victim, petalDamage);
                        if (victim == primaryRef) {
                            continue;
                        }
                        if (secondaryCounter[0] >= maxSecondary) {
                            continue;
                        }
                        secondaryCounter[0]++;
                        continueSecondary(ctx, relic, victim.getBoundingBox().getCenter(), impact,
                                ctx.scale * 0.82F, victim, secondaryCounter[0]);
                    }
                });
            }
        });
    }

    // 24) JUDGMENT_SWORD
    private static void executeJudgmentSword(ChainContext ctx, ChordRelicType relic, Vec3 anchor,
                                             float effScale, float dmgMult) {
        Vec3 ground = anchor;
        Vec3 apex = ground.add(0.0D, 6.0D * effScale, 0.0D);
        sendNodeFx(ctx, S2CChordFxPacket.FX_JUDGMENT_SWORD, ground, apex, relic,
                effScale, 32, ctx.level.random.nextInt());
        playSound(ctx, apex, SoundEvents.BEACON_ACTIVATE, 0.35F, 1.4F);

        schedule(ctx, 18, () -> {
            if (!ctx.player.isAlive()) {
                return;
            }
            playSound(ctx, ground, SoundEvents.ANVIL_LAND, 0.4F, 0.9F);
            playSound(ctx, ground, SoundEvents.BELL_BLOCK, 0.7F, 0.95F);
            playSound(ctx, ground, SoundEvents.AMETHYST_CLUSTER_BREAK, 0.7F, 1.25F);
            double radius = Math.max(1.0D, ChordConfig.judgmentSwordRadius() * effScale);
            double crossLength = Math.max(radius,
                    ChordConfig.judgmentSwordCrossLength() * effScale);
            double crossRadius = Math.max(0.25D,
                    ChordConfig.judgmentSwordCrossWidth() * 0.5D * effScale);
            Map<Integer, LivingEntity> collected = new LinkedHashMap<>();
            for (LivingEntity victim : findTargets(ctx, ground, radius)) {
                collected.putIfAbsent(victim.getId(), victim);
            }
            Vec3[] crossEnds = {
                    ground.add(crossLength, 0.0D, 0.0D),
                    ground.add(-crossLength, 0.0D, 0.0D),
                    ground.add(0.0D, 0.0D, crossLength),
                    ground.add(0.0D, 0.0D, -crossLength)
            };
            for (Vec3 crossEnd : crossEnds) {
                for (LivingEntity victim : findTargetsAlongSegment(ctx, ground, crossEnd, crossRadius)) {
                    collected.putIfAbsent(victim.getId(), victim);
                }
            }
            List<LivingEntity> victims = new ArrayList<>(collected.values());
            float damage = ctx.baseDamage * (float) ChordConfig.judgmentSwordDamageMultiplier()
                    * effScale * dmgMult;
            for (LivingEntity victim : victims) {
                dealChordDamage(ctx, victim, damage);
            }
            LivingEntity primary = choosePrimaryTarget(ctx, victims);
            Vec3 primaryPos = primary != null ? primary.getBoundingBox().getCenter() : ground;
            continuePrimary(ctx, relic, primaryPos, ground, ctx.scale * 0.84F, primary);
            int secondaryIndex = 0;
            int maxSecondary = Math.min(3, Math.max(0, ChordConfig.procMaxSecondaryBranches()));
            for (LivingEntity victim : victims) {
                if (victim == primary) {
                    continue;
                }
                if (secondaryIndex >= maxSecondary) {
                    break;
                }
                secondaryIndex++;
                continueSecondary(ctx, relic, victim.getBoundingBox().getCenter(), ground,
                        ctx.scale * 0.84F, victim, secondaryIndex);
            }
        });
    }

    // ------------------------------------------------------------------
    // v0.5.0 relic implementations (30 / 30)
    // ------------------------------------------------------------------

    // 25) AURORA_VORTEX
    private static void executeAuroraVortex(ChainContext ctx, ChordRelicType relic, Vec3 anchor,
                                            float effScale, float dmgMult) {
        Vec3 center = anchor;
        int durationTicks = Math.max(1, ChordConfig.auroraVortexDurationTicks());
        double radius = Math.max(0.8D, ChordConfig.auroraVortexRadius() * effScale);
        sendNodeFx(ctx, S2CChordFxPacket.FX_AURORA_VORTEX, center, center, relic,
                (float) radius, durationTicks, ctx.level.random.nextInt());
        playSound(ctx, center, SoundEvents.AMETHYST_BLOCK_CHIME, 0.55F, 1.35F);
        playSound(ctx, center, SoundEvents.BEACON_AMBIENT, 0.25F, 1.1F);
        registerVortexField(ctx.level, center, radius, durationTicks);

        List<LivingEntity> recorded = new ArrayList<>();
        Set<Integer> recordedIds = new HashSet<>();
        int[] beatDelays = {8, 18, 28, 38};
        for (int i = 0; i < beatDelays.length; i++) {
            final int beatIndex = i;
            schedule(ctx, beatDelays[i], () -> {
                if (!ctx.player.isAlive()) {
                    return;
                }
                List<LivingEntity> victims = findTargets(ctx, center, radius);
                float damage = ctx.baseDamage * (float) ChordConfig.auroraVortexDamageMultiplier()
                        * effScale * dmgMult;
                for (LivingEntity victim : victims) {
                    dealChordDamage(ctx, victim, damage);
                    if (recordedIds.add(victim.getId())) {
                        recorded.add(victim);
                    }
                }
                playSound(ctx, center, SoundEvents.AMETHYST_BLOCK_CHIME,
                        0.30F, 1.25F + beatIndex * 0.08F);
                if (beatIndex == beatDelays.length - 1) {
                    continueAuroraVortex(ctx, relic, center, recorded);
                }
            });
        }
    }

    private static void continueAuroraVortex(ChainContext ctx, ChordRelicType relic, Vec3 center,
                                             List<LivingEntity> recorded) {
        LivingEntity primary = choosePrimaryTarget(ctx, recorded);
        Vec3 primaryPos = primary != null ? primary.getBoundingBox().getCenter() : center;
        continuePrimary(ctx, relic, primaryPos, center, ctx.scale * 0.85F, primary);
        int secondaryIndex = 0;
        int maxSecondary = Math.min(3, Math.max(0, ChordConfig.procMaxSecondaryBranches()));
        for (LivingEntity victim : recorded) {
            if (victim == primary) {
                continue;
            }
            if (secondaryIndex >= maxSecondary) {
                break;
            }
            secondaryIndex++;
            continueSecondary(ctx, relic, victim.getBoundingBox().getCenter(), center,
                    ctx.scale * 0.85F, victim, secondaryIndex);
        }
    }

    // 26) ASTRAL_ORBIT
    private static void executeAstralOrbit(ChainContext ctx, ChordRelicType relic, Vec3 anchor,
                                           float effScale, float dmgMult) {
        Vec3 center = anchor;
        int durationTicks = Math.max(1, ChordConfig.astralOrbitDurationTicks());
        double radius = Math.max(0.8D, ChordConfig.astralOrbitRadius() * effScale);
        sendNodeFx(ctx, S2CChordFxPacket.FX_ASTRAL_ORBIT, center, center, relic,
                (float) radius, durationTicks, ctx.level.random.nextInt());
        playSound(ctx, center, SoundEvents.AMETHYST_BLOCK_RESONATE, 0.6F, 1.25F);

        double candidateRadius = radius + 1.0D;
        double innerBand = radius * 0.45D;
        double outerBand = radius * 1.25D;
        Map<Integer, Long> lastHit = new HashMap<>();
        boolean[] primarySent = {false};
        Set<Integer> secondarySent = new HashSet<>();
        int[] secondaryCounter = {0};
        int maxSecondary = Math.min(3, Math.max(0, ChordConfig.procMaxSecondaryBranches()));
        int[] beatDelays = {6, 14, 22, 30, 38, 46};
        for (int i = 0; i < beatDelays.length; i++) {
            final int beatIndex = i;
            schedule(ctx, beatDelays[i], () -> {
                if (!ctx.player.isAlive()) {
                    return;
                }
                List<LivingEntity> candidates = findTargets(ctx, center, candidateRadius);
                List<LivingEntity> hitThisBeat = new ArrayList<>();
                float damage = ctx.baseDamage * (float) ChordConfig.astralOrbitDamageMultiplier()
                        * effScale * dmgMult;
                for (LivingEntity victim : candidates) {
                    Vec3 victimCenter = victim.getBoundingBox().getCenter();
                    double distance = victimCenter.distanceTo(center);
                    if (distance < innerBand || distance > outerBand) {
                        continue;
                    }
                    Long last = lastHit.get(victim.getId());
                    if (last != null && serverTick - last < ASTRAL_RING_HIT_COOLDOWN_TICKS) {
                        continue;
                    }
                    lastHit.put(victim.getId(), serverTick);
                    dealChordDamage(ctx, victim, damage);
                    hitThisBeat.add(victim);
                    playSound(ctx, victimCenter, SoundEvents.EXPERIENCE_ORB_PICKUP, 0.35F, 1.65F);
                }
                LivingEntity primaryThisBeat = null;
                if (!primarySent[0] && !hitThisBeat.isEmpty()) {
                    primaryThisBeat = choosePrimaryTarget(ctx, hitThisBeat);
                    if (primaryThisBeat != null) {
                        primarySent[0] = true;
                        continuePrimary(ctx, relic, primaryThisBeat.getBoundingBox().getCenter(), center,
                                ctx.scale * 0.85F, primaryThisBeat);
                    }
                }
                for (LivingEntity victim : hitThisBeat) {
                    if (victim == primaryThisBeat) {
                        continue;
                    }
                    if (!secondarySent.add(victim.getId())) {
                        continue;
                    }
                    if (secondaryCounter[0] >= maxSecondary) {
                        continue;
                    }
                    secondaryCounter[0]++;
                    continueSecondary(ctx, relic, victim.getBoundingBox().getCenter(), center,
                            ctx.scale * 0.85F, victim, secondaryCounter[0]);
                }
                if (beatIndex == beatDelays.length - 1 && !primarySent[0]) {
                    primarySent[0] = true;
                    continuePrimary(ctx, relic, center, center, ctx.scale * 0.85F, ctx.preferredTarget);
                }
            });
        }
    }

    // 27) CROSS_BEAM
    private static void executeCrossBeam(ChainContext ctx, ChordRelicType relic, Vec3 anchor,
                                         float effScale, float dmgMult) {
        Vec3 start = anchor;
        Vec3 dir = resolveHorizontalDirection(ctx, start, ctx.preferredTarget);
        Vec3 end = start.add(dir.scale(ChordConfig.crossBeamRange()));
        sendNodeFx(ctx, S2CChordFxPacket.FX_CROSS_BEAM, start, end, relic,
                effScale, 16, ctx.level.random.nextInt());
        playSound(ctx, start, SoundEvents.BEACON_POWER_SELECT, 0.55F, 1.35F);
        playSound(ctx, start, SoundEvents.FIREWORK_ROCKET_LAUNCH, 0.35F, 1.45F);
        playSound(ctx, start, SoundEvents.AMETHYST_BLOCK_CHIME, 0.55F, 1.4F);

        double corridorRadius = Math.max(0.25D, ChordConfig.crossBeamWidth() * 0.5D * effScale);
        List<LivingEntity> victims = findTargetsAlongSegment(ctx, start, end, corridorRadius);
        float damage = ctx.baseDamage * (float) ChordConfig.crossBeamDamageMultiplier()
                * effScale * dmgMult;
        for (LivingEntity victim : victims) {
            dealChordDamage(ctx, victim, damage);
        }
        if (victims.isEmpty()) {
            continuePrimary(ctx, relic, end, end, ctx.scale * 0.86F, ctx.preferredTarget);
            return;
        }
        LivingEntity primary = choosePrimaryTarget(ctx, victims);
        Vec3 primaryPos = primary != null ? primary.getBoundingBox().getCenter() : end;
        continuePrimary(ctx, relic, primaryPos, end, ctx.scale * 0.86F, primary);
        int secondaryIndex = 0;
        int maxSecondary = Math.min(3, Math.max(0, ChordConfig.procMaxSecondaryBranches()));
        for (LivingEntity victim : victims) {
            if (victim == primary) {
                continue;
            }
            if (secondaryIndex >= maxSecondary) {
                break;
            }
            secondaryIndex++;
            continueSecondary(ctx, relic, victim.getBoundingBox().getCenter(), end,
                    ctx.scale * 0.86F, victim, secondaryIndex);
        }
    }

    // 28) HOLY_PILLAR
    private static void executeHolyPillar(ChainContext ctx, ChordRelicType relic, Vec3 anchor,
                                          float effScale, float dmgMult) {
        Vec3 ground = findGroundBelow(ctx.level, anchor.add(0.0D, 0.3D, 0.0D), 6);
        Vec3 sky = ground.add(0.0D, 12.0D, 0.0D);
        double radius = Math.max(0.8D, ChordConfig.holyPillarRadius() * effScale);
        sendNodeFx(ctx, S2CChordFxPacket.FX_HOLY_PILLAR, ground, sky, relic,
                (float) radius, 26, ctx.level.random.nextInt());
        playSound(ctx, ground, SoundEvents.BEACON_ACTIVATE, 0.55F, 1.5F);
        playSound(ctx, ground, SoundEvents.BELL_BLOCK, 0.35F, 1.05F);
        playSound(ctx, ground, SoundEvents.AMETHYST_BLOCK_CHIME, 0.6F, 1.3F);

        List<LivingEntity> victims = findTargets(ctx, ground, radius);
        float damage = ctx.baseDamage * (float) ChordConfig.holyPillarDamageMultiplier()
                * effScale * dmgMult;
        for (LivingEntity victim : victims) {
            dealChordDamage(ctx, victim, damage);
        }
        LivingEntity primary = choosePrimaryTarget(ctx, victims);
        Vec3 primaryPos = primary != null ? primary.getBoundingBox().getCenter() : ground;
        continuePrimary(ctx, relic, primaryPos, ground, ctx.scale * 0.84F, primary);
        int secondaryIndex = 0;
        int maxSecondary = Math.min(3, Math.max(0, ChordConfig.procMaxSecondaryBranches()));
        for (LivingEntity victim : victims) {
            if (victim == primary) {
                continue;
            }
            if (secondaryIndex >= maxSecondary) {
                break;
            }
            secondaryIndex++;
            continueSecondary(ctx, relic, victim.getBoundingBox().getCenter(), ground,
                    ctx.scale * 0.84F, victim, secondaryIndex);
        }
    }

    // 30) ETHEREAL_BLADES
    private static void executeEtherealBlades(ChainContext ctx, ChordRelicType relic, Vec3 anchor,
                                              float effScale, float dmgMult) {
        double searchRange = Math.max(2.0D, ChordConfig.etherealBladesRange());
        Map<Integer, Integer> targetAssignments = new HashMap<>();
        Map<Integer, Long> lastHit = new HashMap<>();
        int[] secondaryCounter = {0};
        int maxSecondary = Math.min(3, Math.max(0, ChordConfig.procMaxSecondaryBranches()));
        int castBaseAngle = ctx.level.random.nextInt(65536);
        int[] bladeDelays = {0, 6, 12};
        for (int i = 0; i < bladeDelays.length; i++) {
            final int bladeIndex = i;
            schedule(ctx, bladeDelays[i], () -> {
                if (!ctx.player.isAlive()) {
                    return;
                }
                Vec3 backBase = resolveCasterBackAnchor(ctx.player);
                Vec3 look = ctx.player.getLookAngle();
                Vec3 horiz = new Vec3(look.x, 0.0D, look.z);
                if (horiz.lengthSqr() < 1.0E-4D) {
                    horiz = new Vec3(0.0D, 0.0D, 1.0D);
                } else {
                    horiz = horiz.normalize();
                }
                Vec3 sideVec = new Vec3(-horiz.z, 0.0D, horiz.x);
                double perchAngle = ((castBaseAngle + bladeIndex * 21845) & 0xFFFF) * (Math.PI * 2.0D / 65536.0D);
                double sideJitter = Math.cos(perchAngle) * (0.55D + ctx.level.random.nextDouble() * 0.75D);
                double upJitter = 0.25D + Math.sin(perchAngle) * 0.55D
                        + (ctx.level.random.nextDouble() - 0.5D) * 0.45D;
                double backJitter = ctx.level.random.nextDouble() * 0.55D;
                Vec3 bladeOrigin = backBase
                        .add(sideVec.scale(sideJitter))
                        .add(0.0D, upJitter, 0.0D)
                        .subtract(horiz.scale(backJitter));
                List<LivingEntity> candidates = findTargets(ctx, ctx.player.position(), searchRange);
                LivingEntity target = null;
                int bestCount = Integer.MAX_VALUE;
                for (LivingEntity candidate : candidates) {
                    int count = targetAssignments.getOrDefault(candidate.getId(), 0);
                    if (count < bestCount) {
                        bestCount = count;
                        target = candidate;
                    }
                }
                if (target != null) {
                    targetAssignments.merge(target.getId(), 1, Integer::sum);
                }
                Vec3 fallbackPos = ctx.player.getEyePosition()
                        .add(ctx.player.getLookAngle().scale(8.0D));
                Vec3 targetPos = target != null ? target.getBoundingBox().getCenter() : fallbackPos;
                int angleSlot = (castBaseAngle + bladeIndex * 21845 + ctx.level.random.nextInt(14000) - 7000) & 0xFFFF;
                int variantBits = ctx.level.random.nextInt(0x7FFF);
                int seed = (variantBits << 16) | angleSlot;
                sendNodeFx(ctx, S2CChordFxPacket.FX_ETHEREAL_BLADES, bladeOrigin, targetPos, relic,
                        effScale, 16, seed);
                playSound(ctx, bladeOrigin, SoundEvents.PLAYER_ATTACK_SWEEP,
                        0.65F, 1.55F + bladeIndex * 0.07F);
                playSound(ctx, targetPos, SoundEvents.AMETHYST_CLUSTER_HIT,
                        0.5F, 1.35F + bladeIndex * 0.08F);

                final LivingEntity bladeTarget = target;
                final Vec3 fallbackTargetPos = fallbackPos;
                schedule(ctx, Math.max(0, ChordConfig.etherealBladesHitDelayTicks()), () -> {
                    if (!ctx.player.isAlive()) {
                        return;
                    }
                    boolean hasTarget = bladeTarget != null && bladeTarget.isAlive();
                    Vec3 hitPos = hasTarget
                            ? bladeTarget.getBoundingBox().getCenter()
                            : fallbackTargetPos;
                    boolean hit = false;
                    if (hasTarget) {
                        Long last = lastHit.get(bladeTarget.getId());
                        if (last == null || serverTick - last >= ETHEREAL_BLADE_SHARED_COOLDOWN_TICKS) {
                            lastHit.put(bladeTarget.getId(), serverTick);
                            dealChordDamage(ctx, bladeTarget,
                                    ctx.baseDamage
                                            * (float) ChordConfig.etherealBladesDamageMultiplier()
                                            * effScale * dmgMult);
                            hit = true;
                        }
                    }
                    if (bladeIndex == 0) {
                        continuePrimary(ctx, relic, hitPos, bladeOrigin,
                                ctx.scale * 0.85F, bladeTarget);
                    } else if (hit && bladeTarget != null) {
                        if (secondaryCounter[0] < maxSecondary) {
                            secondaryCounter[0]++;
                            continueSecondary(ctx, relic, hitPos, bladeOrigin,
                                    ctx.scale * 0.85F, bladeTarget, secondaryCounter[0]);
                        }
                    }
                });
            });
        }
    }

    // ------------------------------------------------------------------
    // v0.6.0 "Blades & Domains" relic implementations + support systems
    // ------------------------------------------------------------------

    // 31) SEVERED_COURT
    private static void executeSeveredCourt(ChainContext ctx, ChordRelicType relic, Vec3 anchor,
                                            float effScale, float dmgMult) {
        // Passive while passed in a normal chain: later blade relics get a mild 1.10x boost.
        float passive = (float) ChordConfig.severedCourtPassiveBladeMultiplier();
        ctx.bladeDamageMultiplier = Math.max(ctx.bladeDamageMultiplier, passive);

        // Cast a crisp pure-white severed-string slash along the player's look direction.
        Vec3 start = resolveCasterChestAnchor(ctx.player);
        Vec3 dir = resolveLookDirection(ctx.player);
        double range = 11.0D;
        Vec3 end = start.add(dir.scale(range));
        int whiteSlashSeed = ctx.level.random.nextInt() & ~1;
        S2CChordFxPacket fx = new S2CChordFxPacket(
                S2CChordFxPacket.FX_SEVERED_COURT_SLASH,
                start.x, start.y, start.z,
                end.x, end.y, end.z,
                0xFFFFFF, 0xDCEEFF,
                (byte) relic.domain().ordinal(), (byte) ctx.inheritedDomainOrdinal,
                effScale, 12, whiteSlashSeed);
        ChordNetwork.sendFxNearby(ctx.level, start, fx);
        playSound(ctx, start, SoundEvents.PLAYER_ATTACK_SWEEP, 0.85F, 1.55F);
        playSound(ctx, start, SoundEvents.AMETHYST_BLOCK_CHIME, 0.55F, 1.85F);

        double corridorRadius = Math.max(0.45D, 0.85D * effScale);
        List<LivingEntity> victims = findTargetsAlongSegment(ctx, start, end, corridorRadius);
        float slashDamage = ctx.baseDamage * 0.65F * effScale * dmgMult;
        for (LivingEntity victim : victims) {
            dealChordDamage(ctx, victim, slashDamage);
        }

        LivingEntity primary = choosePrimaryTarget(ctx, victims);
        Vec3 primaryPos = primary != null ? primary.getBoundingBox().getCenter()
                : (ctx.depth == 0 ? end : anchor);
        continuePrimary(ctx, relic, primaryPos, start, ctx.scale * 0.90F, primary);
        int secondaryIndex = 0;
        int maxSecondary = Math.min(3, Math.max(0, ChordConfig.procMaxSecondaryBranches()));
        for (LivingEntity victim : victims) {
            if (victim == primary) {
                continue;
            }
            if (secondaryIndex >= maxSecondary) {
                break;
            }
            secondaryIndex++;
            continueSecondary(ctx, relic, victim.getBoundingBox().getCenter(), start,
                    ctx.scale * 0.90F, victim, secondaryIndex);
        }
    }

    // 32) HOLLOW_SPINDLE
    private static void executeHollowSpindle(ChainContext ctx, ChordRelicType relic, Vec3 anchor,
                                             float effScale, float dmgMult) {
        if (ctx.forbidSpindleCharge) {
            continuePrimary(ctx, relic, anchor, anchor, ctx.scale, ctx.preferredTarget);
            return;
        }
        int inheritedColor = ctx.overrideInheritedColor >= 0
                ? ctx.overrideInheritedColor : relic.primaryColor();
        ChordChainTicket ticket = issueTicketForCurrentSlot(ctx,
                ctx.scale, ctx.procMult,
                inheritedColor, relic.domain().ordinal(), true, true,
                ctx.forbidRevenantInfect);
        ChordSpindleManager.ensureCore(ctx.player, ticket, serverTick);
        continuePrimary(ctx, relic, anchor, anchor, ctx.scale, ctx.preferredTarget);
    }

    // 33) RIME_CLEAVE
    private static void executeRimeCleave(ChainContext ctx, ChordRelicType relic, Vec3 anchor,
                                          float effScale, float dmgMult) {
        Vec3 start = resolveCasterChestAnchor(ctx.player);
        // v0.9.0 whitelist migration: rime cleave uses full 3D aim.
        Vec3 dir = resolveAimBasis(ctx, ChordAimPolicy.FULL_3D).forward;
        Vec3 end = start.add(dir.scale(ChordConfig.rimeCleaveRange()));
        sendNodeFx(ctx, S2CChordFxPacket.FX_RIME_CLEAVE, start, end, relic,
                effScale, 18, ctx.level.random.nextInt());
        playSound(ctx, start, SoundEvents.PLAYER_ATTACK_SWEEP, 0.85F, 1.25F);
        playSound(ctx, start, SoundEvents.AMETHYST_BLOCK_CHIME, 0.65F, 1.55F);
        playSound(ctx, start, SoundEvents.GLASS_BREAK, 0.35F, 1.7F);

        double corridorRadius = Math.max(0.3D, ChordConfig.rimeCleaveRadius() * effScale);
        List<LivingEntity> firstVictims = findTargetsAlongSegment(ctx, start, end, corridorRadius);
        float firstDamage = ctx.baseDamage * (float) ChordConfig.rimeCleaveDamageMultiplier()
                * effScale * dmgMult;
        int slowTicks = Math.max(0, ChordConfig.rimeCleaveSlowTicks());
        for (LivingEntity victim : firstVictims) {
            dealChordDamage(ctx, victim, firstDamage);
            if (victim.isAlive() && slowTicks > 0) {
                applyControlWithCap(ctx, victim, MobEffects.MOVEMENT_SLOWDOWN, slowTicks, 1);
            }
        }
        final List<LivingEntity> recordedFirst = new ArrayList<>(firstVictims);
        schedule(ctx, Math.max(1, ChordConfig.rimeCleaveDelayTicks()), () -> {
            if (!ctx.player.isAlive()) {
                return;
            }
            playSound(ctx, end, SoundEvents.GLASS_BREAK, 0.75F, 1.35F);
            playSound(ctx, end, SoundEvents.AMETHYST_CLUSTER_BREAK, 0.7F, 1.45F);
            List<LivingEntity> burstVictims = findTargetsAlongSegment(ctx, start, end, corridorRadius);
            float secondDamage = ctx.baseDamage * (float) ChordConfig.rimeCleaveSecondDamageMultiplier()
                    * effScale * dmgMult;
            for (LivingEntity victim : burstVictims) {
                dealChordDamage(ctx, victim, secondDamage);
            }
            Map<Integer, LivingEntity> pooled = new LinkedHashMap<>();
            for (LivingEntity victim : recordedFirst) {
                if (victim != null && victim.isAlive()) {
                    pooled.putIfAbsent(victim.getId(), victim);
                }
            }
            for (LivingEntity victim : burstVictims) {
                if (victim != null && victim.isAlive()) {
                    pooled.putIfAbsent(victim.getId(), victim);
                }
            }
            List<LivingEntity> allVictims = new ArrayList<>(pooled.values());
            LivingEntity primary = choosePrimaryTarget(ctx, allVictims);
            Vec3 primaryPos = primary != null ? primary.getBoundingBox().getCenter() : end;
            continuePrimary(ctx, relic, primaryPos, end, ctx.scale * 0.86F, primary);
            int secondaryIndex = 0;
            int maxSecondary = Math.min(3, Math.max(0, ChordConfig.procMaxSecondaryBranches()));
            for (LivingEntity victim : allVictims) {
                if (victim == primary) {
                    continue;
                }
                if (secondaryIndex >= maxSecondary) {
                    break;
                }
                secondaryIndex++;
                continueSecondary(ctx, relic, victim.getBoundingBox().getCenter(), end,
                        ctx.scale * 0.86F, victim, secondaryIndex);
            }
        });
    }

    // 34) CRIMSON_BRAND
    /**
     * Crimson Brand FX seed convention: high 8 bits = stack count (1..max), low 24 bits =
     * victim entity id so the client can keep each mark attached to its target.
     */
    public static int crimsonBrandFxSeed(int targetId, int stacks) {
        return ((Math.max(0, stacks) & 0xFF) << 24) | (targetId & 0xFFFFFF);
    }

    private static void executeCrimsonBrand(ChainContext ctx, ChordRelicType relic, Vec3 anchor,
                                            float effScale, float dmgMult) {
        Vec3 start = resolveCasterChestAnchor(ctx.player);
        Vec3 dir = resolveLookDirection(ctx.player);
        Vec3 end = start.add(dir.scale(ChordConfig.crimsonBrandRange()));
        double corridorRadius = Math.max(0.3D, ChordConfig.crimsonBrandRadius() * effScale);
        List<LivingEntity> victims = findTargetsAlongSegment(ctx, start, end, corridorRadius);
        float slashDamage = ctx.baseDamage * (float) ChordConfig.crimsonBrandDamageMultiplier()
                * effScale * dmgMult;
        int maxStacks = Math.max(1, ChordConfig.crimsonBrandMaxStacks());
        boolean burstTriggered = false;
        for (LivingEntity victim : victims) {
            dealChordDamage(ctx, victim, slashDamage);
            if (!victim.isAlive()) {
                CRIMSON_BRANDS.remove(victim.getId());
                continue;
            }
            int stacks = addCrimsonBrandStack(ctx.player, victim, ctx.baseDamage);
            Vec3 markCenter = victim.getBoundingBox().getCenter();
            int stackFxSeed = crimsonBrandFxSeed(victim.getId(), stacks);
            sendNodeFx(ctx, S2CChordFxPacket.FX_CRIMSON_BRAND_SLASH, markCenter,
                    markCenter, relic, effScale, 14, stackFxSeed);
            if (stacks >= maxStacks) {
                burstTriggered = true;
                performCrimsonBrandBurst(ctx, relic, victim, effScale, dmgMult);
            }
        }
        sendNodeFx(ctx, S2CChordFxPacket.FX_CRIMSON_BRAND_SLASH, start, end, relic,
                effScale, 14, 0);
        playSound(ctx, start, SoundEvents.PLAYER_ATTACK_CRIT, 0.8F, 0.95F);
        playSound(ctx, start, SoundEvents.TRIDENT_THROW, 0.55F, 0.85F);
        if (burstTriggered) {
            ctx.nextBonusDamageMultiplier = Math.max(ctx.nextBonusDamageMultiplier,
                    (float) ChordConfig.crimsonBrandBonusMultiplier());
        }
        LivingEntity primary = choosePrimaryTarget(ctx, victims);
        Vec3 primaryPos = primary != null ? primary.getBoundingBox().getCenter() : end;
        continuePrimary(ctx, relic, primaryPos, end, ctx.scale * 0.86F, primary);
        int secondaryIndex = 0;
        int maxSecondary = Math.min(3, Math.max(0, ChordConfig.procMaxSecondaryBranches()));
        for (LivingEntity victim : victims) {
            if (victim == primary) {
                continue;
            }
            if (secondaryIndex >= maxSecondary) {
                break;
            }
            secondaryIndex++;
            continueSecondary(ctx, relic, victim.getBoundingBox().getCenter(), end,
                    ctx.scale * 0.86F, victim, secondaryIndex);
        }
    }

    private static int addCrimsonBrandStack(ServerPlayer owner, LivingEntity target, float baseDamage) {
        long duration = Math.max(20, ChordConfig.crimsonBrandDurationTicks());
        long expireTick = serverTick + duration;
        int bleedInterval = Math.max(5, ChordConfig.crimsonBrandBleedIntervalTicks());
        CrimsonBrandState state = CRIMSON_BRANDS.get(target.getId());
        if (state == null || state.target != target || serverTick >= state.expireTick) {
            state = new CrimsonBrandState(target, owner, 0, expireTick, serverTick + bleedInterval, baseDamage);
            CRIMSON_BRANDS.put(target.getId(), state);
        } else {
            state.owner = owner;
            state.expireTick = expireTick;
            state.baseDamage = baseDamage;
        }
        state.stacks++;
        return state.stacks;
    }

    private static void performCrimsonBrandBurst(ChainContext ctx, ChordRelicType relic, LivingEntity target,
                                                 float effScale, float dmgMult) {
        CRIMSON_BRANDS.remove(target.getId());
        Vec3 center = target.getBoundingBox().getCenter();
        int burstStacks = Math.max(1, ChordConfig.crimsonBrandMaxStacks());
        int burstSeed = crimsonBrandFxSeed(target.getId(), burstStacks);
        sendNodeFx(ctx, S2CChordFxPacket.FX_CRIMSON_BRAND_BURST, center, center, relic,
                effScale, 18, burstSeed);
        playSound(ctx, center, SoundEvents.GENERIC_EXPLODE, 0.55F, 1.25F);
        playSound(ctx, center, SoundEvents.AMETHYST_CLUSTER_BREAK, 0.75F, 0.9F);
        float burstDamage = ctx.baseDamage * (float) ChordConfig.crimsonBrandBurstDamageMultiplier()
                * effScale * dmgMult;
        float missingHealth = Math.max(0.0F, target.getMaxHealth() - target.getHealth());
        double lostHealthBonus = Math.min(ChordConfig.crimsonBrandBurstLostHealthCap(),
                missingHealth * ChordConfig.crimsonBrandBurstLostHealthRatio());
        burstDamage += (float) Math.max(0.0D, lostHealthBonus);
        dealChordDamage(ctx, target, burstDamage);
    }

    private static void tickCrimsonBrands() {
        if (CRIMSON_BRANDS.isEmpty()) {
            return;
        }
        Iterator<Map.Entry<Integer, CrimsonBrandState>> iterator = CRIMSON_BRANDS.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<Integer, CrimsonBrandState> entry = iterator.next();
            CrimsonBrandState state = entry.getValue();
            if (state == null || state.target == null || !state.target.isAlive()
                    || serverTick >= state.expireTick) {
                iterator.remove();
                continue;
            }
            if (serverTick >= state.nextBleedTick) {
                state.nextBleedTick = serverTick + Math.max(5, ChordConfig.crimsonBrandBleedIntervalTicks());
                float bleedDamage = state.baseDamage
                        * (float) ChordConfig.crimsonBrandBleedDamageMultiplier();
                applyBleedDamage(state.owner, state.target, bleedDamage);
            }
        }
    }

    private static void applyBleedDamage(@Nullable ServerPlayer owner, LivingEntity target, float amount) {
        if (target == null || !target.isAlive() || amount <= 0.0F) {
            return;
        }
        boolean previous = IN_CHORD_DAMAGE.get();
        IN_CHORD_DAMAGE.set(Boolean.TRUE);
        try {
            target.invulnerableTime = 0;
            float finalAmount = amount * (float) ChordConfig.globalDamageMultiplier();
            if (owner != null && owner.level() instanceof ServerLevel level) {
                target.hurt(level.damageSources().indirectMagic(owner, owner), finalAmount);
            } else {
                target.hurt(target.level().damageSources().magic(), finalAmount);
            }
        } catch (Throwable t) {
            ChordMod.LOGGER.warn("[Chord] Crimson Brand bleed failed: {}", t.toString());
        } finally {
            IN_CHORD_DAMAGE.set(previous);
        }
    }

    // 35) VERDANT_GALE
    private static void executeVerdantGale(ChainContext ctx, ChordRelicType relic, Vec3 anchor,
                                           float effScale, float dmgMult) {
        Vec3 start = resolveCasterChestAnchor(ctx.player);
        // v0.9.0 whitelist migration: verdant gale uses full 3D aim.
        Vec3 dir = resolveAimBasis(ctx, ChordAimPolicy.FULL_3D).forward;
        Vec3 end = start.add(dir.scale(ChordConfig.verdantGaleRange()));
        sendNodeFx(ctx, S2CChordFxPacket.FX_VERDANT_GALE, start, end, relic,
                effScale, 22, ctx.level.random.nextInt());
        playSound(ctx, start, SoundEvents.PLAYER_ATTACK_SWEEP, 0.75F, 1.35F);
        playSound(ctx, start, SoundEvents.AMETHYST_BLOCK_CHIME, 0.55F, 1.45F);

        double corridorRadius = Math.max(0.3D, ChordConfig.verdantGaleRadius() * effScale);
        List<LivingEntity> pierced = findTargetsAlongSegment(ctx, start, end, corridorRadius);
        float flyDamage = ctx.baseDamage * (float) ChordConfig.verdantGaleDamageMultiplier()
                * effScale * dmgMult;
        int poisonTicks = Math.max(0, ChordConfig.verdantGalePoisonTicks());
        Map<Integer, LivingEntity> recorded = new LinkedHashMap<>();
        for (LivingEntity victim : pierced) {
            dealChordDamage(ctx, victim, flyDamage);
            if (victim.isAlive() && poisonTicks > 0) {
                victim.addEffect(new MobEffectInstance(MobEffects.POISON, poisonTicks, 0),
                        ctx.player);
            }
            if (victim.isAlive()) {
                recorded.putIfAbsent(victim.getId(), victim);
            }
        }
        // Pierce stage relays once; the end-point double spin also relays once below.
        List<LivingEntity> piercedList = new ArrayList<>(recorded.values());
        LivingEntity piercedPrimary = choosePrimaryTarget(ctx, piercedList);
        Vec3 piercedPos = piercedPrimary != null ? piercedPrimary.getBoundingBox().getCenter() : end;
        continuePrimary(ctx, relic, piercedPos, end, ctx.scale * 0.85F, piercedPrimary);
        int piercedSecondaryIndex = 0;
        int piercedMaxSecondary = Math.min(3, Math.max(0, ChordConfig.procMaxSecondaryBranches()));
        for (LivingEntity victim : piercedList) {
            if (victim == piercedPrimary) {
                continue;
            }
            if (piercedSecondaryIndex >= piercedMaxSecondary) {
                break;
            }
            piercedSecondaryIndex++;
            continueSecondary(ctx, relic, victim.getBoundingBox().getCenter(), end,
                    ctx.scale * 0.85F, victim, piercedSecondaryIndex);
        }
        int firstDelay = Math.max(1, ChordConfig.verdantGaleFirstSpinDelayTicks());
        int secondDelay = Math.max(firstDelay, ChordConfig.verdantGaleSecondSpinDelayTicks());
        double spinRadius = Math.max(0.5D, ChordConfig.verdantGaleSpinRadius() * effScale);
        float spinDamage = ctx.baseDamage * (float) ChordConfig.verdantGaleSpinDamageMultiplier()
                * effScale * dmgMult;
        schedule(ctx, firstDelay, () -> {
            if (!ctx.player.isAlive()) {
                return;
            }
            playSound(ctx, end, SoundEvents.TRIDENT_RIPTIDE_1, 0.5F, 1.45F);
            for (LivingEntity victim : findTargets(ctx, end, spinRadius)) {
                dealChordDamage(ctx, victim, spinDamage);
                if (victim.isAlive()) {
                    recorded.putIfAbsent(victim.getId(), victim);
                }
            }
        });
        schedule(ctx, secondDelay, () -> {
            if (!ctx.player.isAlive()) {
                return;
            }
            playSound(ctx, end, SoundEvents.TRIDENT_RIPTIDE_2, 0.55F, 1.6F);
            for (LivingEntity victim : findTargets(ctx, end, spinRadius)) {
                dealChordDamage(ctx, victim, spinDamage);
                if (victim.isAlive()) {
                    recorded.putIfAbsent(victim.getId(), victim);
                }
            }
            List<LivingEntity> recordedList = new ArrayList<>(recorded.values());
            LivingEntity primary = choosePrimaryTarget(ctx, recordedList);
            Vec3 primaryPos = primary != null ? primary.getBoundingBox().getCenter() : end;
            continuePrimary(ctx, relic, primaryPos, end, ctx.scale * 0.85F, primary);
            int secondaryIndex = 0;
            int maxSecondary = Math.min(3, Math.max(0, ChordConfig.procMaxSecondaryBranches()));
            for (LivingEntity victim : recordedList) {
                if (victim == primary) {
                    continue;
                }
                if (secondaryIndex >= maxSecondary) {
                    break;
                }
                secondaryIndex++;
                continueSecondary(ctx, relic, victim.getBoundingBox().getCenter(), end,
                        ctx.scale * 0.85F, victim, secondaryIndex);
            }
        });
    }

    // 36) STARLIGHT_FLURRY
    private static void executeStarlightFlurry(ChainContext ctx, ChordRelicType relic, Vec3 anchor,
                                               float effScale, float dmgMult) {
        boolean leader = ctx.depth == 0;
        Vec3 leaderEye = ctx.player.getEyePosition();
        Vec3 leaderLook = resolveLookDirection(ctx.player);
        double leaderRange = Math.max(1.0D, ChordConfig.starlightFlurryLeaderRange());
        double coneDegrees = Math.max(10.0D, ChordConfig.starlightFlurryLeaderConeDegrees());
        LivingEntity relayTarget = !leader && ctx.preferredTarget != null && ctx.preferredTarget.isAlive()
                ? ctx.preferredTarget : resolveAnchorEntity(ctx);
        Vec3 center;
        if (leader) {
            center = leaderEye.add(leaderLook.scale(leaderRange * 0.5D));
        } else if (relayTarget != null) {
            center = relayTarget.getBoundingBox().getCenter();
        } else {
            center = ctx.pos;
        }
        double relayRadius = Math.max(0.8D, ChordConfig.starlightFlurryRelayRadius() * effScale);
        Vec3 fxFrom = leader ? resolveCasterChestAnchor(ctx.player) : center;
        Vec3 fxTo = leader ? leaderEye.add(leaderLook.scale(leaderRange)) : center;
        int seed = ((leader ? 0 : 1) << 16) | (ctx.level.random.nextInt() & 0xFFFF);
        sendNodeFx(ctx, S2CChordFxPacket.FX_STARLIGHT_FLURRY, fxFrom, fxTo, relic,
                effScale, 18, seed);
        playSound(ctx, fxFrom, SoundEvents.AMETHYST_BLOCK_CHIME, 0.65F, 1.75F);
        playSound(ctx, fxFrom, SoundEvents.EXPERIENCE_ORB_PICKUP, 0.4F, 1.85F);

        int interval = Math.max(1, ChordConfig.starlightFlurryClusterIntervalTicks());
        int[] clusterDelays = {0, interval, interval * 2};
        for (int i = 0; i < clusterDelays.length; i++) {
            final int clusterIndex = i;
            final int delay = clusterDelays[i];
            schedule(ctx, delay, () -> {
                if (!ctx.player.isAlive()) {
                    return;
                }
                List<LivingEntity> victims = leader
                        ? findLeaderConeTargets(ctx, leaderEye, leaderLook, leaderRange, coneDegrees)
                        : findTargets(ctx, center, relayRadius);
                float harmonic = 1.0F / (float) Math.sqrt(clusterIndex + 1.0D);
                float clusterDamage = ctx.baseDamage
                        * (float) ChordConfig.starlightFlurryDamageMultiplier()
                        * effScale * dmgMult * harmonic;
                for (LivingEntity victim : victims) {
                    dealStarlightFlurryDamage(ctx, victim, clusterDamage);
                }
                LivingEntity primary = choosePrimaryTarget(ctx, victims);
                Vec3 nextPos = primary != null ? primary.getBoundingBox().getCenter() : center;
                if (clusterIndex == 0) {
                    continuePrimary(ctx, relic, nextPos, center, ctx.scale * 0.82F, primary);
                } else {
                    continueSecondary(ctx, relic, nextPos, center, ctx.scale * 0.82F, primary, clusterIndex);
                }
            });
        }
    }

    private static List<LivingEntity> findLeaderConeTargets(ChainContext ctx, Vec3 eye, Vec3 look,
                                                             double range, double coneDegrees) {
        double r = Math.max(0.5D, range);
        AABB box = new AABB(eye.x - r, eye.y - r, eye.z - r, eye.x + r, eye.y + r, eye.z + r);
        double cosHalf = Math.cos(Math.toRadians(Math.max(5.0D, coneDegrees) * 0.5D));
        List<LivingEntity> result = new ArrayList<>();
        for (LivingEntity entity : ctx.level.getEntitiesOfClass(LivingEntity.class, box,
                e -> isValidTarget(ctx, e))) {
            Vec3 delta = entity.getBoundingBox().getCenter().subtract(eye);
            double distance = delta.length();
            if (distance <= 0.05D || distance > r) {
                continue;
            }
            if (look.dot(delta.scale(1.0D / distance)) >= cosHalf) {
                result.add(entity);
            }
        }
        result.sort(Comparator.comparingDouble(e -> e.position().distanceToSqr(ctx.player.position())));
        return result;
    }

    /**
     * Starlight Flurry damage: uses {@code damageSources().magic()} at 0 / 6 / 12 tick clusters
     * and never crudely clears the target's global {@code invulnerableTime} to zero.
     */
    private static boolean dealStarlightFlurryDamage(ChainContext ctx, LivingEntity target, float amount) {
        if (target == null || amount <= 0.0F || !target.isAlive()) {
            return false;
        }
        int targetId = target.getId();
        int priorHits = ctx.run.hitCounts.getOrDefault(targetId, 0);
        float repeatScale = Math.max(
                (float) ChordConfig.repeatHitFloor(),
                (float) Math.pow(ChordConfig.repeatHitDecay(), priorHits));
        ctx.run.hitCounts.put(targetId, priorHits + 1);
        float finalAmount = amount * ctx.procMult * repeatScale
                * (float) ChordConfig.globalDamageMultiplier();
        boolean previous = IN_CHORD_DAMAGE.get();
        boolean hit = false;
        IN_CHORD_DAMAGE.set(Boolean.TRUE);
        try {
            // Safe low-interval settlement: avoid zeroing the full invulnerability window.
            if (target.invulnerableTime > 10) {
                target.invulnerableTime = 10;
            }
            hit = target.hurt(ctx.level.damageSources().magic(), finalAmount);
        } catch (Throwable t) {
            ChordMod.LOGGER.warn("[Chord] Starlight Flurry damage failed: {}", t.toString());
        } finally {
            IN_CHORD_DAMAGE.set(previous);
        }
        if (hit) {
            if (ctx.run.airSwingGateBlocked && ctx.source == TriggerSource.AIR_SWING && ctx.depth == 0) {
                releaseAirSwingFirstHit(ctx);
            } else {
                ChordSpindleManager.onDerivedHit(ctx.player, ctx.rootAttackId, ctx.source,
                        ctx.forbidSpindleCharge, serverTick);
            }
        }
        return hit;
    }

    // 37) CHROMA_SABER
    private static final int[][] CHROMA_PALETTE = {
            {0x00F0FF, 0x7CFFF2}, // 电光青
            {0xFF3BD4, 0xFFB3F0}, // 霓虹粉
            {0x9D4DFF, 0xE1B3FF}, // 赛博紫
            {0xFFE45C, 0xFFF9C2}, // 镭射金
            {0x3CFF8A, 0xB8FFD4}, // 激光翠
            {0xFF3B3B, 0xFFB36B}  // 炽热红
    };

    private static void executeChromaSaber(ChainContext ctx, ChordRelicType relic, Vec3 anchor,
                                           float effScale, float dmgMult) {
        UUID playerId = ctx.player.getUUID();
        int paletteIndex = Math.floorMod(CHROMA_COUNTERS.getOrDefault(playerId, 0), CHROMA_PALETTE.length);
        CHROMA_COUNTERS.put(playerId, paletteIndex + 1);
        int neonPrimary = CHROMA_PALETTE[paletteIndex][0];
        int neonSecondary = CHROMA_PALETTE[paletteIndex][1];

        Vec3 from = resolveCasterChestAnchor(ctx.player);
        Vec3 look = resolveLookDirection(ctx.player);
        Vec3 to = from.add(look.scale(3.5D * Math.max(0.5F, effScale)));
        int tiltSeed = ctx.level.random.nextInt();
        S2CChordFxPacket packet = new S2CChordFxPacket(
                S2CChordFxPacket.FX_CHROMA_SABER,
                from.x, from.y, from.z,
                to.x, to.y, to.z,
                neonPrimary, neonSecondary,
                (byte) relic.domain().ordinal(), (byte) ctx.inheritedDomainOrdinal,
                effScale, 10, tiltSeed);
        ChordNetwork.sendFxNearby(ctx.level, from, packet);
        playSound(ctx, from, SoundEvents.PLAYER_ATTACK_SWEEP, 0.85F, 1.75F);
        playSound(ctx, from, SoundEvents.AMETHYST_BLOCK_CHIME, 0.55F, 1.95F);
        playSound(ctx, from, SoundEvents.EXPERIENCE_ORB_PICKUP, 0.35F, 1.85F);

        double range = Math.max(1.0D, ChordConfig.chromaSaberRange() * effScale);
        double arcDegrees = Math.max(10.0D, ChordConfig.chromaSaberArcDegrees());
        double cosHalf = Math.cos(Math.toRadians(arcDegrees * 0.5D));
        Vec3 horizontalLook = new Vec3(look.x, 0.0D, look.z);
        if (horizontalLook.lengthSqr() < 1.0E-4D) {
            horizontalLook = new Vec3(0.0D, 0.0D, 1.0D);
        } else {
            horizontalLook = horizontalLook.normalize();
        }
        AABB box = ctx.player.getBoundingBox().inflate(range, 1.5D, range);
        List<LivingEntity> victims = new ArrayList<>();
        for (LivingEntity candidate : ctx.level.getEntitiesOfClass(LivingEntity.class, box,
                e -> isValidTarget(ctx, e))) {
            Vec3 center = candidate.getBoundingBox().getCenter();
            Vec3 delta = center.subtract(from);
            Vec3 horizontal = new Vec3(delta.x, 0.0D, delta.z);
            double distance = horizontal.length();
            if (distance > range || Math.abs(center.y - from.y) > 2.2D) {
                continue;
            }
            if (distance > 0.1D && horizontalLook.dot(horizontal.scale(1.0D / distance)) < cosHalf) {
                continue;
            }
            victims.add(candidate);
        }
        victims.sort(Comparator.comparingDouble(e -> e.position().distanceToSqr(from)));
        float damage = ctx.baseDamage * (float) ChordConfig.chromaSaberDamageMultiplier()
                * effScale * dmgMult;
        for (LivingEntity victim : victims) {
            dealChordDamage(ctx, victim, damage);
        }
        // Force this swing's chosen neon main color onto the entire downstream chain.
        ctx.overrideInheritedColor = neonPrimary;
        LivingEntity primary = choosePrimaryTarget(ctx, victims);
        Vec3 primaryPos = primary != null ? primary.getBoundingBox().getCenter() : to;
        continuePrimary(ctx, relic, primaryPos, to, ctx.scale * 0.86F, primary);
        int secondaryIndex = 0;
        int maxSecondary = Math.min(3, Math.max(0, ChordConfig.procMaxSecondaryBranches()));
        for (LivingEntity victim : victims) {
            if (victim == primary) {
                continue;
            }
            if (secondaryIndex >= maxSecondary) {
                break;
            }
            secondaryIndex++;
            continueSecondary(ctx, relic, victim.getBoundingBox().getCenter(), to,
                    ctx.scale * 0.86F, victim, secondaryIndex);
        }
    }

    // 38) UMBRAL_QUARTET
    private static void executeUmbralQuartet(ChainContext ctx, ChordRelicType relic, Vec3 anchor,
                                             float effScale, float dmgMult) {
        Vec3 center;
        if (ctx.depth == 0) {
            center = ctx.player.position().add(0.0D, 0.9D, 0.0D);
        } else {
            LivingEntity ref = ctx.preferredTarget != null && ctx.preferredTarget.isAlive()
                    && !(ctx.preferredTarget instanceof Player)
                    ? ctx.preferredTarget : resolveAnchorEntity(ctx);
            center = ref != null ? ref.position().add(0.0D, 0.9D, 0.0D) : anchor;
        }
        double radius = Math.max(1.0D, ChordConfig.umbralQuartetRadius() * effScale);
        int seed = ctx.level.random.nextInt();
        S2CChordFxPacket packet = new S2CChordFxPacket(
                S2CChordFxPacket.FX_UMBRAL_QUARTET,
                center.x, center.y, center.z,
                center.x, center.y, center.z,
                relic.primaryColor(), relic.secondaryColor(),
                (byte) relic.domain().ordinal(), (byte) ctx.inheritedDomainOrdinal,
                (float) radius, 16, seed);
        ChordNetwork.sendFxNearby(ctx.level, center, packet);
        playSound(ctx, center, SoundEvents.ANVIL_LAND, 0.35F, 0.7F);
        playSound(ctx, center, SoundEvents.AMETHYST_BLOCK_RESONATE, 0.7F, 0.85F);
        playSound(ctx, center, SoundEvents.PLAYER_ATTACK_SWEEP, 0.7F, 1.15F);

        List<LivingEntity> victims = findTargets(ctx, center, radius);
        float combinedDamage = ctx.baseDamage * (float) ChordConfig.umbralQuartetDamageMultiplier()
                * effScale * dmgMult;
        // One combined hurt() per target: never four separate hurts (avoids boss reflect stacking).
        for (LivingEntity victim : victims) {
            dealChordDamage(ctx, victim, combinedDamage);
        }
        LivingEntity primary = choosePrimaryTarget(ctx, victims);
        Vec3 primaryPos = primary != null ? primary.getBoundingBox().getCenter() : center;
        continuePrimary(ctx, relic, primaryPos, center, ctx.scale * 0.85F, primary);
        int secondaryIndex = 0;
        int maxSecondary = Math.min(3, Math.max(0, ChordConfig.procMaxSecondaryBranches()));
        for (LivingEntity victim : victims) {
            if (victim == primary) {
                continue;
            }
            if (secondaryIndex >= maxSecondary) {
                break;
            }
            secondaryIndex++;
            continueSecondary(ctx, relic, victim.getBoundingBox().getCenter(), center,
                    ctx.scale * 0.85F, victim, secondaryIndex);
        }
    }

    // ------------------------------------------------------------------
    // v0.6.0 air swing, domain helpers, spindle release
    // ------------------------------------------------------------------

    // ------------------------------------------------------------------
    // v0.7.0 "万灵与兽潮" relic implementations (39..45)
    // ------------------------------------------------------------------

    @Nullable
    private static LivingEntity findPreferredOrNearest(ChainContext ctx, Vec3 center, double radius) {
        if (ctx.preferredTarget != null && ctx.preferredTarget.isAlive()
                && !(ctx.preferredTarget instanceof Player)) {
            return ctx.preferredTarget;
        }
        List<LivingEntity> targets = findTargets(ctx, center, radius);
        return targets.isEmpty() ? null : targets.get(0);
    }

    // 39) SPORE_LANTERN
    private static void executeSporeLantern(ChainContext ctx, ChordRelicType relic, Vec3 anchor,
                                            float effScale, float dmgMult) {
        LivingEntity target = findPreferredOrNearest(ctx, anchor, 12.0D);
        Vec3 targetPos = target != null ? target.getBoundingBox().getCenter() : anchor;
        int inheritedColor = ctx.overrideInheritedColor >= 0
                ? ctx.overrideInheritedColor : relic.primaryColor();
        ChordChainTicket ticket = issueTicketForCurrentSlot(ctx,
                ctx.scale * (float) ChordConfig.sporeLanternChainScale(),
                ctx.procMult, inheritedColor, relic.domain().ordinal(),
                true, true, ctx.forbidRevenantInfect);
        ChordEcosystemManager.onSporeLanternTrigger(ctx.player, target, targetPos,
                effScale, dmgMult, ctx.baseDamage, ticket);
        continuePrimary(ctx, relic, targetPos, anchor, ctx.scale * 0.90F, target);
    }

    // 40) GRAVE_PACT
    private static void executeGravePact(ChainContext ctx, ChordRelicType relic, Vec3 anchor,
                                         float effScale, float dmgMult) {
        LivingEntity target = findPreferredOrNearest(ctx, anchor, 12.0D);
        if (target == null) {
            continuePrimary(ctx, relic, anchor, anchor, ctx.scale * 0.88F, null);
            return;
        }
        Vec3 targetPos = target.getBoundingBox().getCenter();
        float clawDamage = ctx.baseDamage * (float) ChordConfig.gravePactClawDamageMultiplier()
                * effScale * dmgMult;
        dealChordDamage(ctx, target, clawDamage);
        if (target.isAlive() && !ctx.forbidRevenantInfect) {
            ChordChainTicket ticket = issueTicketForCurrentSlot(ctx,
                    (float) ChordConfig.gravePactServantChainScale(), 1.0F,
                    ChordRelicType.GRAVE_PACT.primaryColor(),
                    ChordRelicType.GRAVE_PACT.domain().ordinal(),
                    true, true, true);
            ChordRevenantManager.onGravePactHit(ctx.player, target, effScale, dmgMult,
                    ctx.baseDamage, ticket);
        }
        Vec3 nextPos = target.isAlive() ? target.getBoundingBox().getCenter() : targetPos;
        LivingEntity nextTarget = target.isAlive() ? target : null;
        continuePrimary(ctx, relic, nextPos, targetPos, ctx.scale * 0.88F, nextTarget);
    }

    // 41) ABYSSAL_TENDRIL
    private static void executeAbyssalTendril(ChainContext ctx, ChordRelicType relic, Vec3 anchor,
                                              float effScale, float dmgMult) {
        LivingEntity target = findPreferredOrNearest(ctx, anchor, 12.0D);
        if (target == null) {
            continuePrimary(ctx, relic, anchor, anchor, ctx.scale * 0.86F, null);
            return;
        }
        Vec3 targetCenter = target.getBoundingBox().getCenter();
        List<ChordEcosystemManager.TendrilSlam> slams =
                ChordEcosystemManager.prepareTendrilSlam(ctx.player, target, effScale);
        if (slams.isEmpty()) {
            continuePrimary(ctx, relic, targetCenter, anchor, ctx.scale * 0.86F, target);
            return;
        }
        for (ChordEcosystemManager.TendrilSlam slam : slams) {
            ChordEcosystemManager.applyTendrilSlamDamage(ctx.player, target, slam,
                    effScale, dmgMult, ctx.baseDamage);
        }
        for (int i = 0; i < slams.size(); i++) {
            Vec3 nextPos = target.isAlive() ? target.getBoundingBox().getCenter() : targetCenter;
            LivingEntity nextTarget = target.isAlive() ? target : null;
            if (i == 0) {
                continuePrimary(ctx, relic, nextPos, slams.get(i).endpoint,
                        ctx.scale * 0.86F, nextTarget);
            } else {
                continueSecondary(ctx, relic, nextPos, slams.get(i).endpoint,
                        ctx.scale * 0.86F, nextTarget, i, true);
            }
        }
    }

    // 42) CRIMSON_RETURN
    private static void executeCrimsonReturn(ChainContext ctx, ChordRelicType relic, Vec3 anchor,
                                             float effScale, float dmgMult) {
        Vec3 chest = resolveCasterChestAnchor(ctx.player);
        Vec3 look = resolveLookDirection(ctx.player);
        Vec3 horizontal = new Vec3(look.x, 0.0D, look.z);
        if (horizontal.lengthSqr() < 1.0E-4D) {
            horizontal = new Vec3(0.0D, 0.0D, 1.0D);
        } else {
            horizontal = horizontal.normalize();
        }
        Vec3 side = new Vec3(-horizontal.z, 0.0D, horizontal.x);
        int batCount = Math.max(1, ChordConfig.crimsonReturnBatCount());
        List<LivingEntity> candidates = findTargets(ctx, anchor, 14.0D);
        LivingEntity mainTarget = findPreferredOrNearest(ctx, anchor, 14.0D);
        Vec3 fallbackPoint = ctx.player.getEyePosition().add(ctx.player.getLookAngle().scale(8.0D));
        for (int i = 0; i < batCount; i++) {
            final int batIndex = i;
            double sideOffset = (i - (batCount - 1) * 0.5D) * 0.45D;
            Vec3 start = chest.add(side.scale(sideOffset))
                    .add(0.0D, 0.35D + (i % 2) * 0.25D, 0.0D)
                    .subtract(horizontal.scale(0.35D));
            LivingEntity targetForBat = !candidates.isEmpty()
                    ? candidates.get(Math.min(i, candidates.size() - 1)) : mainTarget;
            if (targetForBat != null && !targetForBat.isAlive()) {
                targetForBat = null;
            }
            Vec3 targetPoint = targetForBat != null
                    ? targetForBat.getBoundingBox().getCenter() : fallbackPoint;
            int seed = ((batIndex & 0xFF) << 24) | (ctx.player.getId() & 0xFFFFFF);
            S2CChordFxPacket packet = new S2CChordFxPacket(
                    S2CChordFxPacket.FX_CRIMSON_RETURN_BAT,
                    start.x, start.y, start.z,
                    targetPoint.x, targetPoint.y, targetPoint.z,
                    relic.primaryColor(), ctx.inheritedColor,
                    (byte) relic.domain().ordinal(), (byte) ctx.inheritedDomainOrdinal,
                    effScale, 24, seed);
            ChordNetwork.sendFxNearby(ctx.level, start, packet);
            playSound(ctx, start, SoundEvents.BAT_TAKEOFF, 0.45F, 1.3F + i * 0.08F);

            final LivingEntity assignedTarget = targetForBat;
            final Vec3 assignedPoint = targetPoint;
            int arriveDelay = 10 + (batIndex % 3);
            schedule(ctx, arriveDelay, () -> {
                Vec3 bitePos = assignedTarget != null && assignedTarget.isAlive()
                        ? assignedTarget.getBoundingBox().getCenter() : assignedPoint;
                if (assignedTarget != null && assignedTarget.isAlive()) {
                    dealChordDamage(ctx, assignedTarget,
                            ctx.baseDamage * (float) ChordConfig.crimsonReturnBatDamageMultiplier()
                                    * effScale * dmgMult);
                }
                playSound(ctx, bitePos, SoundEvents.BAT_HURT, 0.45F, 1.2F);
                LivingEntity nextTarget = assignedTarget != null && assignedTarget.isAlive()
                        ? assignedTarget : null;
                if (batIndex == 0) {
                    continuePrimary(ctx, relic, bitePos, start, ctx.scale * 0.86F, nextTarget);
                } else {
                    continueSecondary(ctx, relic, bitePos, start, ctx.scale * 0.86F,
                            nextTarget, batIndex);
                }
                int returnDelay = 10 + ((batIndex + 1) % 3);
                schedule(ctx, returnDelay, () -> {
                    float heal = (float) ChordConfig.crimsonReturnBatHeal();
                    healPlayerWithCap(ctx, ctx.player, heal);
                    playSound(ctx, ctx.player.position().add(0.0D, 1.0D, 0.0D),
                            SoundEvents.BAT_LOOP, 0.3F, 1.4F);
                });
            });
        }
    }

    // 43) NECTAR_STING
    private static void executeNectarSting(ChainContext ctx, ChordRelicType relic, Vec3 anchor,
                                           float effScale, float dmgMult) {
        int inheritedColor = ctx.overrideInheritedColor >= 0
                ? ctx.overrideInheritedColor : relic.primaryColor();
        ChordChainTicket ticket = issueTicketForCurrentSlot(ctx, effScale,
                (float) ChordConfig.nectarStingChainMultiplier(), inheritedColor,
                relic.domain().ordinal(), true, true, ctx.forbidRevenantInfect);
        ChordBeeSwarmManager.spawnNectarStingBees(ctx.player, ticket);
        continuePrimary(ctx, relic, anchor, anchor, ctx.scale * 0.90F, ctx.preferredTarget);
    }

    // 44) FURY_HIVE
    private static void executeFuryHive(ChainContext ctx, ChordRelicType relic, Vec3 anchor,
                                        float effScale, float dmgMult) {
        playSound(ctx, anchor, SoundEvents.BEE_LOOP, 0.45F, 1.1F);
        continuePrimary(ctx, relic, anchor, anchor, ctx.scale * 0.92F, ctx.preferredTarget);
    }

    // 45) SUNDER_PLUME
    private static void executeSunderPlume(ChainContext ctx, ChordRelicType relic, Vec3 anchor,
                                           float effScale, float dmgMult) {
        LivingEntity target = findPreferredOrNearest(ctx, anchor,
                Math.max(2.0D, ChordConfig.sunderPlumeSearchRange()));
        if (target == null) {
            Vec3 center = anchor;
            double angle = ctx.level.random.nextDouble() * Math.PI * 2.0D;
            Vec3 takeoff = center.add(Math.cos(angle) * 4.0D, 6.9D, Math.sin(angle) * 4.0D);
            int tiltSeed = ctx.level.random.nextInt();
            sendNodeFx(ctx, S2CChordFxPacket.FX_SUNDER_PLUME_DIVE, takeoff, center,
                    relic, effScale, 16, tiltSeed);
            playSound(ctx, takeoff, SoundEvents.TRIDENT_RIPTIDE_1, 0.65F, 1.65F);
            continuePrimary(ctx, relic, center, center, ctx.scale * 0.85F, null);
            return;
        }
        Vec3 center = target.getBoundingBox().getCenter();
        double angle = ctx.level.random.nextDouble() * Math.PI * 2.0D;
        Vec3 takeoff = center.add(Math.cos(angle) * 4.0D, 6.9D, Math.sin(angle) * 4.0D);
        int tiltSeed = ctx.level.random.nextInt();
        sendNodeFx(ctx, S2CChordFxPacket.FX_SUNDER_PLUME_DIVE, takeoff, center,
                relic, effScale, 16, tiltSeed);
        playSound(ctx, takeoff, SoundEvents.TRIDENT_RIPTIDE_1, 0.65F, 1.65F);
        playSound(ctx, takeoff, SoundEvents.GLASS_BREAK, 0.3F, 1.8F);
        playSound(ctx, center, SoundEvents.AMETHYST_BLOCK_CHIME, 0.55F, 1.75F);

        float diveDamage = ctx.baseDamage * (float) ChordConfig.sunderPlumeDiveDamageMultiplier()
                * effScale * dmgMult;
        dealChordDamage(ctx, target, diveDamage);
        double corridorRadius = Math.max(0.35D, 1.1D * effScale);
        for (LivingEntity victim : findTargetsAlongSegment(ctx, takeoff, center, corridorRadius)) {
            if (victim == target || !victim.isAlive()) {
                continue;
            }
            dealChordDamage(ctx, victim, diveDamage * 0.70F);
        }
        if (target.isAlive()) {
            ChordSunderManager.applyMark(ctx.player, target, effScale);
        }
        Vec3 nextPos = target.isAlive() ? target.getBoundingBox().getCenter() : center;
        continuePrimary(ctx, relic, nextPos, center, ctx.scale * 0.85F,
                target.isAlive() ? target : null);
    }

    // ------------------------------------------------------------------
    // v0.8.0 "沙暴与恐慑" relic implementations (46..52)
    // ------------------------------------------------------------------

    // 46) SANDMAW_JAWS
    private static void executeSandmawJaws(ChainContext ctx, ChordRelicType relic, Vec3 anchor,
                                           float effScale, float dmgMult) {
        LivingEntity primary = findPreferredOrNearest(ctx, anchor, 12.0D);
        Vec3 center = primary != null ? primary.getBoundingBox().getCenter() : anchor;
        boolean leader = ctx.chainOffset + ctx.depth == 0;
        double radius = Math.max(1.0D, (leader
                ? ChordConfig.sandmawJawsClampRadius()
                : ChordConfig.sandmawJawsEruptRadius()) * effScale);
        List<LivingEntity> victims = findTargets(ctx, center, radius);
        if (primary != null && primary.isAlive() && !containsRef(victims, primary)
                && primary.getBoundingBox().getCenter().distanceToSqr(center) <= radius * radius) {
            victims.add(0, primary);
        }
        float damage = ctx.baseDamage * (float) ChordConfig.sandmawJawsDamageMultiplier()
                * effScale * dmgMult;
        int slowTicks = Math.max(0, ChordConfig.sandmawJawsSlowTicks());
        int immunityTicks = Math.max(0, ChordConfig.sandmawJawsSuppressImmunityTicks());
        if (leader) {
            Vec3 dir = resolveHorizontalDirection(ctx, center, primary);
            Vec3 side = new Vec3(-dir.z, 0.0D, dir.x);
            Vec3 jawFrom = center.add(side.scale(radius));
            Vec3 jawTo = center.subtract(side.scale(radius));
            sendNodeFx(ctx, S2CChordFxPacket.FX_SANDMAW_CLAMP, jawFrom, jawTo, relic,
                    effScale, 14, ctx.level.random.nextInt());
            playSound(ctx, center, SoundEvents.ANVIL_LAND, 0.45F, 1.35F);
            playSound(ctx, center, SoundEvents.PLAYER_ATTACK_CRIT, 0.55F, 1.1F);
            double maxFold = 0.55D;
            for (LivingEntity victim : victims) {
                if (victim == null || !victim.isAlive()) {
                    continue;
                }
                dealChordDamage(ctx, victim, damage);
                if (!victim.isAlive()) {
                    continue;
                }
                if (!ChordControlManager.isBossOrSealImmune(victim)) {
                    Vec3 delta = center.subtract(victim.getBoundingBox().getCenter());
                    Vec3 horizontal = new Vec3(delta.x, 0.0D, delta.z);
                    if (horizontal.lengthSqr() > 1.0E-6D) {
                        double distance = horizontal.length();
                        Vec3 pull = horizontal.normalize().scale(Math.min(maxFold, distance));
                        if (ctx.level.noCollision(victim,
                                victim.getBoundingBox().move(pull.x, 0.0D, pull.z))) {
                            double nextY = Math.min(victim.getDeltaMovement().y, 0.0D);
                            victim.setDeltaMovement(pull.x, nextY, pull.z);
                            victim.hurtMarked = true;
                            victim.hasImpulse = true;
                        }
                    }
                    if (slowTicks > 0) {
                        ChordControlManager.applySuppression(ctx.player, victim, slowTicks,
                                immunityTicks);
                    }
                }
            }
            continuePrimary(ctx, relic, center, center, ctx.scale * 0.88F,
                    primary != null && primary.isAlive() ? primary : null);
        } else {
            Vec3 eruptFrom = center.add(0.0D, -1.2D, 0.0D);
            Vec3 eruptTo = center.add(0.0D, 2.4D * Math.max(0.75F, effScale), 0.0D);
            sendNodeFx(ctx, S2CChordFxPacket.FX_SANDMAW_ERUPT, eruptFrom, eruptTo, relic,
                    effScale, 16, ctx.level.random.nextInt());
            playSound(ctx, center, SoundEvents.GLASS_BREAK, 0.4F, 1.35F);
            playSound(ctx, center, SoundEvents.PLAYER_ATTACK_CRIT, 0.5F, 0.95F);
            for (LivingEntity victim : victims) {
                if (victim == null || !victim.isAlive()) {
                    continue;
                }
                dealChordDamage(ctx, victim, damage);
                if (victim.isAlive() && slowTicks > 0) {
                    ChordControlManager.applySuppression(ctx.player, victim, slowTicks,
                            immunityTicks);
                }
            }
            continuePrimary(ctx, relic, center, center, ctx.scale * 0.88F,
                    primary != null && primary.isAlive() ? primary : null);
        }
    }

    // 47) QUICKSAND_VORTEX
    private static void executeQuicksandVortex(ChainContext ctx, ChordRelicType relic, Vec3 anchor,
                                               float effScale, float dmgMult) {
        // v0.9.0 ground terrain skill: explicitly uses GROUND_HORIZONTAL policy.
        resolveAirBladeBasis(ctx, anchor, ctx.preferredTarget,
                ChordAimPolicy.GROUND_HORIZONTAL);
        Vec3 ground = findGroundBelow(ctx.level, anchor.add(0.0D, 0.3D, 0.0D), 6);
        int inheritedColor = ctx.overrideInheritedColor >= 0
                ? ctx.overrideInheritedColor : relic.primaryColor();
        ChordChainTicket ticket = issueTicketForCurrentSlot(ctx, ctx.scale * 0.90F,
                ctx.procMult, inheritedColor, relic.domain().ordinal(),
                true, true, ctx.forbidRevenantInfect);
        ChordSandstormManager.deployVortex(ctx.player, ground, effScale, ctx.baseDamage, ticket);
        playSound(ctx, ground, SoundEvents.SAND_BREAK, 0.65F, 1.1F);
        playSound(ctx, ground, SoundEvents.BEACON_AMBIENT, 0.28F, 1.25F);
        continuePrimary(ctx, relic, ground, ground, ctx.scale * 0.90F, ctx.preferredTarget);
    }

    // 48) DREAD_VISAGE
    private static void executeDreadVisage(ChainContext ctx, ChordRelicType relic, Vec3 anchor,
                                           float effScale, float dmgMult) {
        LivingEntity primary = findPreferredOrNearest(ctx, anchor, 12.0D);
        Vec3 center = primary != null ? primary.getBoundingBox().getCenter() : anchor;
        double radius = Math.max(1.0D, ChordConfig.dreadVisageRadius() * effScale);
        Vec3 overhead = center.add(0.0D, 4.0D * Math.max(0.75F, effScale), 0.0D);
        sendNodeFx(ctx, S2CChordFxPacket.FX_DREAD_VISAGE, overhead, center, relic,
                effScale, 20, ctx.level.random.nextInt());
        playSound(ctx, overhead, SoundEvents.EVOKER_CAST_SPELL, 0.75F, 0.72F);
        playSound(ctx, center, SoundEvents.ELDER_GUARDIAN_CURSE, 0.45F, 1.15F);
        List<LivingEntity> victims = findTargets(ctx, center, radius);
        float damage = ctx.baseDamage * (float) ChordConfig.dreadVisageDamageMultiplier()
                * effScale * dmgMult;
        int fearDuration = Math.max(10, ChordConfig.dreadVisageFearDurationTicks());
        int fearImmunity = Math.max(0, ChordConfig.dreadVisageFearImmunityTicks());
        for (LivingEntity victim : victims) {
            if (victim == null || !victim.isAlive()) {
                continue;
            }
            dealChordDamage(ctx, victim, damage);
            if (victim.isAlive()) {
                ChordControlManager.applyFear(ctx.player, victim, center,
                        fearDuration, fearImmunity);
            }
        }
        LivingEntity nextTarget = choosePrimaryTarget(ctx, victims);
        Vec3 nextPos = nextTarget != null ? nextTarget.getBoundingBox().getCenter() : center;
        continuePrimary(ctx, relic, nextPos, center, ctx.scale * 0.86F, nextTarget);
    }

    // 49) CRIMSON_TETHER
    private static void executeCrimsonTether(ChainContext ctx, ChordRelicType relic, Vec3 anchor,
                                             float effScale, float dmgMult) {
        LivingEntity primary = findPreferredOrNearest(ctx, anchor, 12.0D);
        if (primary == null || !primary.isAlive()) {
            continuePrimary(ctx, relic, anchor, anchor, ctx.scale * 0.88F, null);
            return;
        }
        Vec3 targetCenter = primary.getBoundingBox().getCenter();
        Vec3 groundAnchor = findGroundBelow(ctx.level,
                primary.position().add(0.0D, 0.3D, 0.0D), 6);
        int inheritedColor = ctx.overrideInheritedColor >= 0
                ? ctx.overrideInheritedColor : relic.primaryColor();
        ChordChainTicket ticket = issueTicketForCurrentSlot(ctx, ctx.scale * 0.88F,
                ctx.procMult, inheritedColor, relic.domain().ordinal(),
                true, true, ctx.forbidRevenantInfect);
        boolean started = ChordSandstormManager.startTether(ctx.player, primary, groundAnchor,
                effScale, ctx.baseDamage, ticket);
        if (!started) {
            continuePrimary(ctx, relic, targetCenter, targetCenter, ctx.scale * 0.88F, primary);
            return;
        }
        // The 0.7s delayed collapse owns the single downstream advance at the collision center.
    }

    // 50) THUNDERCLAP_PALM
    private static void executeThunderclapPalm(ChainContext ctx, ChordRelicType relic, Vec3 anchor,
                                               float effScale, float dmgMult) {
        LivingEntity primary = findPreferredOrNearest(ctx, anchor, 12.0D);
        Vec3 targetCenter = primary != null ? primary.getBoundingBox().getCenter() : anchor;
        Vec3 chest = resolveCasterChestAnchor(ctx.player);
        boolean leader = ctx.chainOffset + ctx.depth == 0;
        boolean silenced = false;
        playSound(ctx, chest, SoundEvents.PLAYER_ATTACK_CRIT, 0.85F, 1.55F);
        playSound(ctx, targetCenter, SoundEvents.NOTE_BLOCK_CHIME.value(), 0.65F, 1.9F);
        if (primary != null && primary.isAlive()) {
            silenced = ChordControlManager.applySilence(ctx.player, primary,
                    ChordConfig.thunderclapPalmSilenceDurationTicks(),
                    ChordConfig.thunderclapPalmSilenceImmunityTicks());
        }
        int palmSeed = 0x50414C00 | (leader ? 1 : 0) | (silenced ? 2 : 0);
        sendNodeFx(ctx, S2CChordFxPacket.FX_THUNDERCLAP_PALM, chest, targetCenter, relic,
                effScale, 14, palmSeed);
        float directDamage = ctx.baseDamage
                * (float) ChordConfig.thunderclapPalmDamageMultiplier()
                * effScale * dmgMult;
        if (leader) {
            if (primary != null && primary.isAlive()
                    && !ChordControlManager.isControlImmune(primary)) {
                Vec3 look = ctx.player.getLookAngle();
                Vec3 horizontal = new Vec3(look.x, 0.0D, look.z);
                if (horizontal.lengthSqr() < 1.0E-4D) {
                    Vec3 delta = targetCenter.subtract(ctx.player.position());
                    horizontal = new Vec3(delta.x, 0.0D, delta.z);
                }
                int inheritedColor = ctx.overrideInheritedColor >= 0
                        ? ctx.overrideInheritedColor : relic.primaryColor();
                ChordChainTicket ticket = issueTicketForCurrentSlot(ctx, ctx.scale * 0.88F,
                        ctx.procMult, inheritedColor, relic.domain().ordinal(),
                        true, true, ctx.forbidRevenantInfect);
                if (ChordSandstormManager.startSlapFlight(ctx.player, primary, horizontal,
                        effScale, ctx.baseDamage, ticket)) {
                    // Wall dunk / bowling / timeout landing will advance through the dispatcher.
                    return;
                }
            }
            // Boss / seal-immune / no target: never launch, settle in place and continue directly.
            if (primary != null && primary.isAlive()) {
                dealChordDamage(ctx, primary, directDamage);
            }
            continuePrimary(ctx, relic, targetCenter, targetCenter, ctx.scale * 0.88F,
                    primary != null && primary.isAlive() ? primary : null);
            return;
        }
        // Trailing slot: never launch; in-place palm damage + silence interrupt + direct relay.
        if (primary != null && primary.isAlive()) {
            dealChordDamage(ctx, primary, directDamage);
        }
        continuePrimary(ctx, relic, targetCenter, targetCenter, ctx.scale * 0.88F,
                primary != null && primary.isAlive() ? primary : null);
    }

    // 51) GLACIER_SURGE
    private static void executeGlacierSurge(ChainContext ctx, ChordRelicType relic, Vec3 anchor,
                                            float effScale, float dmgMult) {
        Vec3 start = findGroundBelow(ctx.level,
                ctx.player.position().add(0.0D, 0.3D, 0.0D), 5);
        // v0.9.0 ground terrain skill: explicitly uses GROUND_HORIZONTAL policy.
        Vec3 dir = resolveAirBladeBasis(ctx, start, ctx.preferredTarget,
                ChordAimPolicy.GROUND_HORIZONTAL).forward;
        double range = Math.max(3.0D, ChordConfig.glacierSurgeRange() * effScale);
        Vec3 end = start.add(dir.scale(range));
        int segments = Math.max(2, ChordConfig.glacierSurgeSegments());
        // Pack segment count in low byte so client expands in 2*segments ticks, lingers, then fades smoothly.
        int surgeSeed = (ctx.level.random.nextInt() & ~0xFF) | (segments & 0xFF);
        sendNodeFx(ctx, S2CChordFxPacket.FX_GLACIER_SURGE, start, end, relic,
                effScale, Math.max(2, segments * 2) + 18, surgeSeed);
        playSound(ctx, start, SoundEvents.PLAYER_ATTACK_SWEEP, 0.75F, 1.3F);
        playSound(ctx, start, SoundEvents.GLASS_BREAK, 0.35F, 1.65F);
        double radius = Math.max(0.6D, ChordConfig.glacierSurgeRadius() * effScale);
        float startMult = (float) ChordConfig.glacierSurgeStartDamageMultiplier();
        float endMult = (float) ChordConfig.glacierSurgeEndDamageMultiplier();
        int slowTicks = Math.max(0, ChordConfig.glacierSurgeSlowTicks());
        double lift = Math.max(0.0D, ChordConfig.glacierSurgeLift());
        Set<Integer> hitIds = new HashSet<>();
        List<LivingEntity> recorded = new ArrayList<>();
        ChordChainTicket surgeTicket = issueTicketForCurrentSlot(ctx,
                ctx.scale * 0.85F, ctx.procMult,
                ctx.overrideInheritedColor >= 0 ? ctx.overrideInheritedColor : relic.primaryColor(),
                relic.domain().ordinal(), ctx.forbidOverdriveCharge, ctx.forbidSpindleCharge,
                ctx.forbidRevenantInfect);
        for (int i = 0; i < segments; i++) {
            final int segmentIndex = i;
            final boolean finalSegment = i == segments - 1;
            final double progress = (i + 1) / (double) segments;
            final Vec3 segmentPos = start.add(dir.scale(range * progress));
            final float damageMultiplier = startMult + (endMult - startMult) * (float) progress;
            schedule(ctx, i * 2, () -> {
                if (!ctx.player.isAlive()) {
                    return;
                }
                if (!ChordChainDispatcher.validateSource(surgeTicket,
                        ChordCuriosHelper.getOrderedChordChain(ctx.player),
                        ChordConfig::isRelicEnabled)) {
                    return;
                }
                List<LivingEntity> victims = findTargets(ctx, segmentPos, radius);
                float damage = ctx.baseDamage * damageMultiplier * effScale * dmgMult;
                for (LivingEntity victim : victims) {
                    if (victim == null || !victim.isAlive()) {
                        continue;
                    }
                    if (!hitIds.add(victim.getId())) {
                        continue;
                    }
                    dealChordDamage(ctx, victim, damage);
                    recorded.add(victim);
                    if (!victim.isAlive()) {
                        continue;
                    }
                    if (slowTicks > 0) {
                        applyControlWithCap(ctx, victim, MobEffects.MOVEMENT_SLOWDOWN,
                                slowTicks, 1);
                    }
                    if (finalSegment && !ChordControlManager.isBossOrSealImmune(victim)) {
                        Vec3 current = victim.getDeltaMovement();
                        victim.setDeltaMovement(current.x, Math.max(current.y, lift),
                                current.z);
                        victim.hurtMarked = true;
                        victim.hasImpulse = true;
                    }
                }
                playSound(ctx, segmentPos, SoundEvents.TRIDENT_RIPTIDE_1, 0.32F,
                        1.22F + segmentIndex * 0.08F);
                if (!finalSegment) {
                    return;
                }
                List<LivingEntity> aliveRecorded = new ArrayList<>();
                for (LivingEntity victim : recorded) {
                    if (victim != null && victim.isAlive()) {
                        aliveRecorded.add(victim);
                    }
                }
                LivingEntity primary = choosePrimaryTarget(ctx, aliveRecorded);
                Vec3 primaryPos = primary != null
                        ? primary.getBoundingBox().getCenter() : end;
                int primaryBudget = Math.max(1, ChordConfig.procMaxSecondaryBranches() + 1);
                ChordChainDispatcher.advance(surgeTicket, ctx.player, primary, primaryPos,
                        primaryBudget, ctx.baseDamage);
                int secondaryIndex = 0;
                int maxSecondary = Math.min(3,
                        Math.max(0, ChordConfig.procMaxSecondaryBranches()));
                for (LivingEntity victim : aliveRecorded) {
                    if (victim == primary) {
                        continue;
                    }
                    if (secondaryIndex >= maxSecondary) {
                        break;
                    }
                    secondaryIndex++;
                    ChordChainDispatcher.advance(surgeTicket, ctx.player, victim,
                            victim.getBoundingBox().getCenter(), 1, ctx.baseDamage);
                }
            });
        }
    }

    // 52) MAGMA_CRATER
    private static void executeMagmaCrater(ChainContext ctx, ChordRelicType relic, Vec3 anchor,
                                           float effScale, float dmgMult) {
        // v0.9.0 ground terrain skill: explicitly uses GROUND_HORIZONTAL policy.
        resolveAirBladeBasis(ctx, anchor, ctx.preferredTarget,
                ChordAimPolicy.GROUND_HORIZONTAL);
        Vec3 center = findGroundBelow(ctx.level, anchor.add(0.0D, 0.3D, 0.0D), 6);
        double radius = Math.max(0.8D, ChordConfig.magmaCraterRadius() * effScale);
        double height = Math.max(1.0D, ChordConfig.magmaCraterHeight() * effScale);
        double explosionRadius = Math.max(radius, height * 0.5D + 0.8D);
        S2CChordFxPacket packet = new S2CChordFxPacket(
                S2CChordFxPacket.FX_MAGMA_CRATER,
                center.x, center.y, center.z,
                center.x, center.y, center.z,
                relic.primaryColor(), relic.secondaryColor(),
                (byte) relic.domain().ordinal(), (byte) ctx.inheritedDomainOrdinal,
                (float) radius, 4 + 20, ctx.level.random.nextInt());
        ChordNetwork.sendFxNearby(ctx.level, center, packet);
        playSound(ctx, center, SoundEvents.BLAZE_SHOOT, 0.45F, 0.85F);
        playSound(ctx, center, SoundEvents.LAVA_POP, 0.5F, 1.15F);
        int burnTicks = Math.max(0, ChordConfig.magmaCraterBurnTicks());
        ChordChainTicket craterTicket = issueTicketForCurrentSlot(ctx,
                ctx.scale * 0.86F, ctx.procMult,
                ctx.overrideInheritedColor >= 0 ? ctx.overrideInheritedColor : relic.primaryColor(),
                relic.domain().ordinal(), ctx.forbidOverdriveCharge, ctx.forbidSpindleCharge,
                ctx.forbidRevenantInfect);
        schedule(ctx, Math.max(1, ChordConfig.magmaCraterChargeDelayTicks()), () -> {
            if (!ctx.player.isAlive()) {
                return;
            }
            if (!ChordChainDispatcher.validateSource(craterTicket,
                    ChordCuriosHelper.getOrderedChordChain(ctx.player),
                    ChordConfig::isRelicEnabled)) {
                return;
            }
            playSound(ctx, center, SoundEvents.BLAZE_SHOOT, 0.75F, 0.75F);
            playSound(ctx, center, SoundEvents.LAVA_POP, 0.75F, 0.8F);
            playSound(ctx, center, SoundEvents.GENERIC_EXPLODE, 0.35F, 1.15F);
            Vec3 columnCenter = center.add(0.0D, height * 0.5D, 0.0D);
            List<LivingEntity> victims = new ArrayList<>();
            for (LivingEntity victim : findTargets(ctx, columnCenter, explosionRadius)) {
                if (victim == null || !victim.isAlive()) {
                    continue;
                }
                Vec3 vc = victim.getBoundingBox().getCenter();
                double dx = vc.x - center.x;
                double dz = vc.z - center.z;
                if (dx * dx + dz * dz > radius * radius) {
                    continue;
                }
                if (victim.getBoundingBox().maxY < center.y
                        || victim.getBoundingBox().minY > center.y + height + 0.5D) {
                    continue;
                }
                victims.add(victim);
            }
            float damage = ctx.baseDamage
                    * (float) ChordConfig.magmaCraterDamageMultiplier()
                    * effScale * dmgMult;
            for (LivingEntity victim : victims) {
                dealChordDamage(ctx, victim, damage);
                if (victim.isAlive() && burnTicks > 0) {
                    victim.setRemainingFireTicks(Math.max(victim.getRemainingFireTicks(),
                            burnTicks));
                }
            }
            LivingEntity primary = choosePrimaryTarget(ctx, victims);
            ChordChainDispatcher.advance(craterTicket, ctx.player, primary, center,
                    Math.max(1, ChordConfig.procMaxSecondaryBranches() + 1), ctx.baseDamage);
        });
    }

    // ------------------------------------------------------------------
    // v0.8.1 "阶梯刃" relic implementations (53..55)
    // ------------------------------------------------------------------

    @Nullable
    private static Runnable airSwingReleaseCallback(ChainContext ctx) {
        if (ctx.run.airSwingGateBlocked && ctx.source == TriggerSource.AIR_SWING
                && ctx.depth == 0) {
            return () -> releaseAirSwingFirstHit(ctx);
        }
        return null;
    }

    // 53) BREAKER_CLEAVE
    private static void executeBreakerCleave(ChainContext ctx, ChordRelicType relic, Vec3 anchor,
                                             float effScale, float dmgMult) {
        boolean leader = ctx.chainOffset + ctx.depth == 0;
        Vec3 groundBase;
        Vec3 direction;
        if (leader) {
            groundBase = findGroundBelow(ctx.level,
                    ctx.player.position().add(0.0D, 0.3D, 0.0D), 5);
            direction = resolveLookDirection(ctx.player);
        } else {
            LivingEntity targetRef = ctx.preferredTarget != null && ctx.preferredTarget.isAlive()
                    ? ctx.preferredTarget : resolveAnchorEntity(ctx);
            if (targetRef != null && targetRef.isAlive()) {
                groundBase = findGroundBelow(ctx.level,
                        targetRef.position().add(0.0D, 0.3D, 0.0D), 6);
                direction = targetRef.getBoundingBox().getCenter()
                        .subtract(ctx.player.position());
            } else {
                groundBase = findGroundBelow(ctx.level, anchor.add(0.0D, 0.3D, 0.0D), 6);
                direction = Vec3.ZERO;
            }
        }
        // v0.9.0 ground fissure skill: explicitly projects through GROUND_HORIZONTAL.
        direction = ChordAimPolicy.resolve(ChordAimPolicy.GROUND_HORIZONTAL,
                direction, ctx.player.getYRot()).forward;
        double originOffset = leader ? 1.25D : 0.0D;
        Vec3 origin = groundBase.add(direction.scale(originOffset));
        double range = Math.max(1.0D, ChordConfig.breakerCleaveRange());
        Vec3 end = origin.add(direction.scale(range));
        if (!ChordTieredBladeManager.canStartBreakerCleave(ctx.player.getUUID(), currentTick())) {
            continuePrimary(ctx, relic, anchor, anchor, ctx.scale * 0.90F, ctx.preferredTarget);
            return;
        }
        int inheritedColor = ctx.overrideInheritedColor >= 0
                ? ctx.overrideInheritedColor : relic.primaryColor();
        ChordChainTicket ticket = issueTicketForCurrentSlot(ctx, ctx.scale * 0.90F,
                ctx.procMult, inheritedColor, relic.domain().ordinal(),
                ctx.forbidOverdriveCharge, ctx.forbidSpindleCharge,
                ctx.forbidRevenantInfect);
        boolean started = ChordTieredBladeManager.startBreakerCleave(ctx.level, ctx.player,
                ticket, origin, end, effScale, dmgMult, ctx.baseDamage,
                ctx.inheritedColor, ctx.inheritedDomainOrdinal,
                airSwingReleaseCallback(ctx));
        if (!started) {
            continuePrimary(ctx, relic, anchor, anchor, ctx.scale * 0.90F, ctx.preferredTarget);
        }
    }

    // 54) EXCALIBUR_ARC
    private static void executeExcaliburArc(ChainContext ctx, ChordRelicType relic, Vec3 anchor,
                                            float effScale, float dmgMult) {
        boolean leader = ctx.chainOffset + ctx.depth == 0;
        Vec3 center;
        Vec3 direction;
        if (leader) {
            center = resolveCasterChestAnchor(ctx.player);
            direction = resolveLookDirection(ctx.player);
        } else {
            LivingEntity ref = ctx.preferredTarget != null && ctx.preferredTarget.isAlive()
                    ? ctx.preferredTarget : resolveAnchorEntity(ctx);
            if (ref != null && ref.isAlive()) {
                center = ref.getBoundingBox().getCenter();
                direction = center.subtract(ctx.player.position());
            } else {
                center = anchor;
                direction = resolveLookDirection(ctx.player);
            }
        }
        // Excalibur Arc follows player look pitch within clamped melee arc limits.
        direction = ChordAimPolicy.resolve(ChordAimPolicy.PITCH_CLAMPED,
                direction, ctx.player.getYRot()).forward;
        double radius = Math.max(1.0D, ChordConfig.excaliburArcRadius() * effScale);
        Vec3 aimPoint = center.add(direction.scale(radius));
        S2CChordFxPacket packet = new S2CChordFxPacket(
                S2CChordFxPacket.FX_EXCALIBUR_ARC,
                center.x, center.y, center.z,
                aimPoint.x, aimPoint.y, aimPoint.z,
                ChordRelicType.EXCALIBUR_ARC.primaryColor(),
                ChordRelicType.EXCALIBUR_ARC.secondaryColor(),
                (byte) relic.domain().ordinal(), (byte) ctx.inheritedDomainOrdinal,
                (float) radius, 12, ctx.level.random.nextInt());
        ChordNetwork.sendFxNearby(ctx.level, center, packet);
        playSound(ctx, center, SoundEvents.PLAYER_ATTACK_SWEEP, 0.85F, 1.35F);
        playSound(ctx, center, SoundEvents.AMETHYST_BLOCK_CHIME, 0.65F, 1.65F);

        List<LivingEntity> victims = ChordTieredBladeManager.findExcaliburArcTargets(
                ctx.player, ctx.level, center, direction, radius,
                ChordConfig.excaliburArcArcDegrees());
        float damage = ctx.baseDamage * (float) ChordConfig.excaliburArcDamageMultiplier()
                * effScale * dmgMult;
        boolean hitAny = false;
        for (LivingEntity victim : victims) {
            if (victim == null || !victim.isAlive()) {
                continue;
            }
            float finalDamage = damage * ChordTieredBladeManager.excaliburUndeadMultiplier(
                    ChordTieredBladeManager.isUndead(victim));
            if (dealChordDamage(ctx, victim, finalDamage)) {
                hitAny = true;
            }
        }
        if (hitAny) {
            float aegisScale = (float) (ChordConfig.excaliburArcAegisRadius()
                    * Math.max(0.5F, effScale));
            ChordTieredBladeManager.refreshExcaliburShield(ctx.player, aegisScale,
                    (byte) ctx.inheritedDomainOrdinal);
        }
        LivingEntity primary = choosePrimaryTarget(ctx, victims);
        Vec3 primaryPos = primary != null ? primary.getBoundingBox().getCenter()
                : (leader ? aimPoint : center);
        continuePrimary(ctx, relic, primaryPos, center, ctx.scale * 0.88F, primary);
        int secondaryIndex = 0;
        int maxSecondary = Math.min(3, Math.max(0, ChordConfig.procMaxSecondaryBranches()));
        for (LivingEntity victim : victims) {
            if (victim == primary) {
                continue;
            }
            if (secondaryIndex >= maxSecondary) {
                break;
            }
            secondaryIndex++;
            continueSecondary(ctx, relic, victim.getBoundingBox().getCenter(), center,
                    ctx.scale * 0.88F, victim, secondaryIndex);
        }
    }

    // 55) TRUE_UMBRAL_DISC
    private static void executeTrueUmbralDisc(ChainContext ctx, ChordRelicType relic,
                                              Vec3 anchor, float effScale, float dmgMult) {
        boolean leader = ctx.chainOffset + ctx.depth == 0;
        Vec3 center;
        Vec3 direction;
        if (leader) {
            center = ctx.player.position().add(0.0D, 0.9D, 0.0D);
            direction = resolveLookDirection(ctx.player);
        } else {
            LivingEntity ref = ctx.preferredTarget != null && ctx.preferredTarget.isAlive()
                    ? ctx.preferredTarget : resolveAnchorEntity(ctx);
            if (ref != null && ref.isAlive()) {
                center = ref.position().add(0.0D, 0.9D, 0.0D);
                direction = ref.getBoundingBox().getCenter().subtract(ctx.player.position());
            } else {
                center = anchor;
                direction = resolveLookDirection(ctx.player);
            }
        }
        // v0.9.0: True Umbral Disc follows the unified FULL_3D aim policy.
        direction = ChordAimPolicy.resolve(ChordAimPolicy.FULL_3D,
                direction, ctx.player.getYRot()).forward;
        int inheritedColor = ctx.overrideInheritedColor >= 0
                ? ctx.overrideInheritedColor : relic.primaryColor();
        ChordChainTicket ticket = issueTicketForCurrentSlot(ctx, ctx.scale * 0.90F,
                ctx.procMult, inheritedColor, relic.domain().ordinal(),
                ctx.forbidOverdriveCharge, ctx.forbidSpindleCharge,
                ctx.forbidRevenantInfect);
        ChordTieredBladeManager.UmbralCastContext cast = ChordTieredBladeManager.startUmbralCast(
                ctx.level, ctx.player, ticket, center, direction, effScale, dmgMult,
                ctx.baseDamage, ctx.inheritedDomainOrdinal, airSwingReleaseCallback(ctx));
        if (cast == null) {
            continuePrimary(ctx, relic, anchor, anchor, ctx.scale * 0.90F, ctx.preferredTarget);
            return;
        }
        double ringRadius = Math.max(0.5D, ChordConfig.trueUmbralRingRadius() * effScale);
        List<LivingEntity> ringVictims = findTargets(ctx, center, ringRadius);
        float ringDamage = ctx.baseDamage
                * (float) ChordConfig.trueUmbralRingDamageMultiplier()
                * effScale * dmgMult;
        for (LivingEntity victim : ringVictims) {
            if (victim == null || !victim.isAlive()) {
                continue;
            }
            if (!ChordTieredBladeManager.umbralVisible(ctx.level, ctx.player, center, center, victim)
                    || !cast.markHit(victim.getUUID())) continue;
            dealChordDamage(ctx, victim, ringDamage);
        }
    }

    // ------------------------------------------------------------------
    // v0.9.0 "万剑终章" relic implementations (56..62)
    // ------------------------------------------------------------------

    // 56) TRUE_EXCALIBUR_ARC
    private static void executeTrueExcaliburArc(ChainContext ctx, ChordRelicType relic,
                                                 Vec3 anchor, float effScale, float dmgMult) {
        boolean leader = ctx.chainOffset + ctx.depth == 0;
        Vec3 center;
        AimBasis basis;
        if (leader) {
            center = resolveCasterChestAnchor(ctx.player);
            basis = resolveAimBasis(ctx, ChordAimPolicy.FULL_3D);
        } else {
            LivingEntity ref = ctx.preferredTarget != null && ctx.preferredTarget.isAlive()
                    ? ctx.preferredTarget : resolveAnchorEntity(ctx);
            if (ref != null && ref.isAlive()) {
                center = ref.getBoundingBox().getCenter();
                basis = ChordAimPolicy.resolve(ChordAimPolicy.FULL_3D,
                        center.subtract(ctx.player.position()), ctx.player.getYRot());
            } else {
                center = anchor;
                basis = resolveAimBasis(ctx, ChordAimPolicy.FULL_3D);
            }
        }
        double radius = Math.max(1.0D, ChordConfig.trueExcaliburArcRadius() * effScale);
        double arcDegrees = ChordConfig.trueExcaliburArcArcDegrees();
        double thickness = Math.max(0.2D, ChordConfig.trueExcaliburArcThickness());
        Vec3 aimPoint = center.add(basis.forward.scale(radius));
        int yawCode = Math.floorMod(Math.round(basis.yawDeg), 360) & 0xFFFF;
        int pitchCode = (Math.round(basis.pitchDeg) + 90) & 0xFFFF;
        int seed = ((pitchCode & 0xFFFF) << 16) | (yawCode & 0xFFFF);
        S2CChordFxPacket packet = new S2CChordFxPacket(
                S2CChordFxPacket.FX_TRUE_EXCALIBUR_ARC,
                center.x, center.y, center.z,
                aimPoint.x, aimPoint.y, aimPoint.z,
                ChordRelicType.TRUE_EXCALIBUR_ARC.primaryColor(),
                ChordRelicType.TRUE_EXCALIBUR_ARC.secondaryColor(),
                (byte) relic.domain().ordinal(), (byte) ctx.inheritedDomainOrdinal,
                (float) radius, 16, seed);
        ChordNetwork.sendFxNearby(ctx.level, center, packet);
        playSound(ctx, center, SoundEvents.PLAYER_ATTACK_SWEEP, 0.95F, 1.25F);
        playSound(ctx, center, SoundEvents.AMETHYST_BLOCK_CHIME, 0.75F, 1.65F);

        Set<UUID> swingDedup = new HashSet<>();
        List<LivingEntity> victims = ChordTieredBladeManager.findTrueExcaliburArcTargets(
                ctx.player, ctx.level, center, basis, radius, thickness, arcDegrees,
                swingDedup);
        float damage = ctx.baseDamage
                * (float) ChordConfig.trueExcaliburArcDamageMultiplier()
                * effScale * dmgMult;
        boolean hitAny = false;
        for (LivingEntity victim : victims) {
            if (victim == null || !victim.isAlive()) {
                continue;
            }
            float finalDamage = damage * ChordTieredBladeManager.trueExcaliburUndeadMultiplier(
                    ChordTieredBladeManager.isUndead(victim));
            if (dealChordDamage(ctx, victim, finalDamage)) {
                hitAny = true;
            }
        }
        if (hitAny) {
            float aegisScale = (float) (ChordConfig.trueExcaliburArcAegisRadius()
                    * Math.max(0.5F, effScale));
            ChordTieredBladeManager.refreshTrueExcaliburShield(ctx.player, aegisScale,
                    (byte) ctx.inheritedDomainOrdinal);
        }
        LivingEntity primary = choosePrimaryTarget(ctx, victims);
        Vec3 primaryPos = primary != null ? primary.getBoundingBox().getCenter()
                : (leader ? aimPoint : center);
        continuePrimary(ctx, relic, primaryPos, center, ctx.scale * 0.90F, primary);
        int secondaryIndex = 0;
        int maxSecondary = Math.min(3, Math.max(0, ChordConfig.procMaxSecondaryBranches()));
        for (LivingEntity victim : victims) {
            if (victim == primary) {
                continue;
            }
            if (secondaryIndex >= maxSecondary) {
                break;
            }
            secondaryIndex++;
            continueSecondary(ctx, relic, victim.getBoundingBox().getCenter(), center,
                    ctx.scale * 0.90F, victim, secondaryIndex);
        }
    }

    // 57) TERRA_BLADE
    private static void executeTerraBlade(ChainContext ctx, ChordRelicType relic,
                                          Vec3 anchor, float effScale, float dmgMult) {
        boolean leader = ctx.chainOffset + ctx.depth == 0;
        int beat;
        if (leader) {
            beat = ChordV090BladeManager.tryCommitTerraBeat(ctx.player.getUUID(), currentTick());
            if (beat < 0) {
                return;
            }
        } else {
            beat = ChordV090BladeManager.terraBeat(ctx.player.getUUID(), currentTick());
        }
        ChordV090BladeManager.TerraBeatPlan plan = ChordV090BladeManager.planTerraBeat(beat);
        Vec3 center;
        AimBasis basis;
        if (leader) {
            center = resolveCasterChestAnchor(ctx.player);
            basis = resolveAimBasis(ctx, ChordAimPolicy.FULL_3D);
        } else {
            LivingEntity ref = ctx.preferredTarget != null && ctx.preferredTarget.isAlive()
                    ? ctx.preferredTarget : resolveAnchorEntity(ctx);
            if (ref != null && ref.isAlive()) {
                center = ref.getBoundingBox().getCenter();
                basis = ChordAimPolicy.resolve(ChordAimPolicy.FULL_3D,
                        center.subtract(ctx.player.position()), ctx.player.getYRot());
            } else {
                center = anchor;
                basis = resolveAimBasis(ctx, ChordAimPolicy.FULL_3D);
            }
        }
        int inheritedColor = ctx.overrideInheritedColor >= 0
                ? ctx.overrideInheritedColor : relic.primaryColor();
        ChordChainTicket ticket = issueTicketForCurrentSlot(ctx, ctx.scale * plan.damageScale,
                ctx.procMult, inheritedColor, relic.domain().ordinal(),
                ctx.forbidOverdriveCharge, ctx.forbidSpindleCharge,
                ctx.forbidRevenantInfect).withAnchor(ChainAnchor.emitterPath(center));
        List<LivingEntity> victims = new ArrayList<>();
        Set<UUID> hitDedup = new HashSet<>();
        Vec3 relayPos = center;
        float base = ctx.baseDamage * effScale * dmgMult * plan.damageScale;

        if (beat == 0 || beat == 1) {
            double radius = Math.max(1.0D, ChordConfig.terraBladeSlashRadius() * effScale);
            double thickness = Math.max(1.2D, 2.2D * Math.max(0.75F, effScale));
            Vec3 aimPoint = center.add(basis.forward.scale(radius));
            sendNodeFx(ctx, S2CChordFxPacket.FX_TERRA_SLASH, center, aimPoint, relic,
                    effScale, 10, plan.slashSeed);
            playSound(ctx, center, SoundEvents.PLAYER_ATTACK_SWEEP, 0.85F, 1.35F);
            playSound(ctx, center, SoundEvents.AMETHYST_BLOCK_CHIME, 0.55F, 1.55F);
            List<LivingEntity> slashVictims =
                    ChordTieredBladeManager.findTrueExcaliburArcTargets(ctx.player, ctx.level,
                            center, basis, radius, thickness, 160.0D, hitDedup);
            float damage = base * (float) ChordConfig.terraBladeSlashDamageMultiplier();
            for (LivingEntity victim : slashVictims) {
                if (victim == null || !victim.isAlive()) {
                    continue;
                }
                if (dealChordDamage(ctx, victim, damage)) {
                    victims.add(victim);
                }
            }
            relayPos = aimPoint;
        } else if (beat == 2) {
            double spinRadius = Math.max(0.8D,
                    ChordConfig.terraBladeSpinRadius() * effScale);
            sendNodeFx(ctx, S2CChordFxPacket.FX_TERRA_SPIN, center, center, relic,
                    (float) spinRadius, 12, ctx.level.random.nextInt());
            playSound(ctx, center, SoundEvents.TRIDENT_RIPTIDE_1, 0.55F, 1.45F);
            float spinDamage = base * (float) ChordConfig.terraBladeSpinDamageMultiplier();
            for (LivingEntity victim : findTargets(ctx, center, spinRadius)) {
                if (victim == null || !victim.isAlive()) {
                    continue;
                }
                if (!hitDedup.add(victim.getUUID())) {
                    continue;
                }
                if (dealChordDamage(ctx, victim, spinDamage)) {
                    victims.add(victim);
                }
            }
            int beamCount = Math.max(1, plan.beamCount);
            List<Vec3> directions = ChordV090BladeManager.fanBeamDirections(basis,
                    beamCount, 46.0D);
            double beamRange = Math.max(2.0D, ChordConfig.terraBladeBeamRange());
            double beamRadius = Math.max(0.35D, 0.75D * effScale);
            float beamDamage = base * (float) ChordConfig.terraBladeBeamDamageMultiplier();
            for (int i = 0; i < directions.size(); i++) {
                Vec3 dir = directions.get(i);
                Vec3 desiredEnd = center.add(dir.scale(beamRange));
                BlockHitResult wall = ctx.level.clip(new ClipContext(center, desiredEnd,
                        ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, ctx.player));
                Vec3 end = wall != null && wall.getType() == HitResult.Type.BLOCK
                        ? wall.getLocation() : desiredEnd;
                if (end.distanceToSqr(center) < 1.0E-4D) {
                    continue;
                }
                sendNodeFx(ctx, S2CChordFxPacket.FX_TERRA_BEAM_SWORD, center, end, relic,
                        effScale, 10, i);
                playSound(ctx, center, SoundEvents.TRIDENT_THROW, 0.45F,
                        1.35F + i * 0.08F);
                List<LivingEntity> beamVictims =
                        findTargetsAlongSegmentForPlayer(ctx.player, ctx.level, center, end,
                                beamRadius);
                for (LivingEntity victim : beamVictims) {
                    if (victim == null || !victim.isAlive()
                            || !hitDedup.add(victim.getUUID())) {
                        continue;
                    }
                    if (dealChordDamage(ctx, victim, beamDamage)) {
                        victims.add(victim);
                    }
                }
                relayPos = end;
            }
        } else {
            double range = Math.max(2.0D, ChordConfig.terraBladeCrescentRange());
            Vec3 desiredEnd = center.add(basis.forward.scale(range));
            BlockHitResult wall = ctx.level.clip(new ClipContext(center, desiredEnd,
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, ctx.player));
            Vec3 end = wall != null && wall.getType() == HitResult.Type.BLOCK
                    ? wall.getLocation() : desiredEnd;
            sendNodeFx(ctx, S2CChordFxPacket.FX_TERRA_CRESCENT, center, end, relic,
                    effScale, 18, ctx.level.random.nextInt());
            playSound(ctx, center, SoundEvents.PLAYER_ATTACK_SWEEP, 0.95F, 1.15F);
            playSound(ctx, center, SoundEvents.AMETHYST_BLOCK_RESONATE, 0.7F, 1.45F);
            double radius = Math.max(0.6D,
                    ChordConfig.terraBladeCrescentRadius() * effScale);
            float crescentDamage = base
                    * (float) ChordConfig.terraBladeCrescentDamageMultiplier();
            for (LivingEntity victim : findTargetsAlongSegmentForPlayer(ctx.player,
                    ctx.level, center, end, radius)) {
                if (victim == null || !victim.isAlive()
                        || !hitDedup.add(victim.getUUID())) {
                    continue;
                }
                if (dealChordDamage(ctx, victim, crescentDamage)) {
                    victims.add(victim);
                }
            }
            relayPos = end;
        }

        LivingEntity primary = choosePrimaryTarget(ctx, victims);
        Vec3 primaryPos = primary != null ? primary.getBoundingBox().getCenter() : relayPos;
        boolean hitAny = !victims.isEmpty();
        if (hitAny || ctx.source != TriggerSource.AIR_SWING) {
            int maxSecondary = Math.min(3, Math.max(0, ChordConfig.procMaxSecondaryBranches()));
            ChordChainDispatcher.advance(ticket, ctx.player, primary, primaryPos,
                    Math.max(1, maxSecondary + 1), ctx.baseDamage);
            int secondaryIndex = 0;
            for (LivingEntity victim : victims) {
                if (victim == primary) {
                    continue;
                }
                if (secondaryIndex >= maxSecondary) {
                    break;
                }
                secondaryIndex++;
                ChordChainDispatcher.advance(ticket, ctx.player, victim,
                        victim.getBoundingBox().getCenter(), 1, ctx.baseDamage);
            }
        }
    }

    // 58) HORSEMAN_BLADE
    private static void executeHorsemanBlade(ChainContext ctx, ChordRelicType relic,
                                             Vec3 anchor, float effScale, float dmgMult) {
        boolean leader = ctx.chainOffset + ctx.depth == 0;
        if (!leader) {
            LivingEntity ref = ctx.preferredTarget != null && ctx.preferredTarget.isAlive()
                    ? ctx.preferredTarget : resolveAnchorEntity(ctx);
            if (ref != null && ref.isAlive()) {
                Vec3 targetCenter = ref.getBoundingBox().getCenter();
                int inheritedColor = ctx.overrideInheritedColor >= 0
                        ? ctx.overrideInheritedColor : relic.primaryColor();
                ChordChainTicket ticket = issueTicketForCurrentSlot(ctx, ctx.scale * 0.90F,
                        ctx.procMult, inheritedColor, relic.domain().ordinal(),
                        ctx.forbidOverdriveCharge, ctx.forbidSpindleCharge,
                        ctx.forbidRevenantInfect).withAnchor(ChainAnchor.targetSelf(targetCenter));
                if (ChordV090BladeManager.spawnHorsemanPumpkin(ctx.level, ctx.player, ticket,
                        ref, targetCenter, effScale, dmgMult, ctx.baseDamage)) {
                    return;
                }
                continuePrimary(ctx, relic, targetCenter, anchor, ctx.scale * 0.90F, ref);
                return;
            }
            continuePrimary(ctx, relic, anchor, anchor, ctx.scale * 0.90F, ctx.preferredTarget);
            return;
        }
        Vec3 center = resolveCasterChestAnchor(ctx.player);
        AimBasis basis = resolveAimBasis(ctx, ChordAimPolicy.FULL_3D);
        double range = Math.max(2.0D, ChordConfig.horsemanSlashRange());
        Vec3 desiredEnd = center.add(basis.forward.scale(range));
        BlockHitResult wall = ctx.level.clip(new ClipContext(center, desiredEnd,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, ctx.player));
        Vec3 end = wall != null && wall.getType() == HitResult.Type.BLOCK
                ? wall.getLocation() : desiredEnd;
        sendNodeFx(ctx, S2CChordFxPacket.FX_HORSEMAN_SLASH, center, end, relic,
                effScale, 12, ctx.level.random.nextInt());
        playSound(ctx, center, SoundEvents.PLAYER_ATTACK_SWEEP, 0.85F, 0.85F);
        playSound(ctx, center, SoundEvents.BLAZE_SHOOT, 0.45F, 0.75F);
        double radius = Math.max(0.4D, ChordConfig.horsemanSlashRadius() * effScale);
        List<LivingEntity> victims = findTargetsAlongSegmentForPlayer(ctx.player,
                ctx.level, center, end, radius);
        float damage = ctx.baseDamage
                * (float) ChordConfig.horsemanSlashDamageMultiplier()
                * effScale * dmgMult;
        List<LivingEntity> hitVictims = new ArrayList<>();
        for (LivingEntity victim : victims) {
            if (victim == null || !victim.isAlive()) {
                continue;
            }
            if (dealChordDamage(ctx, victim, damage) && victim.isAlive()) {
                hitVictims.add(victim);
            }
        }
        LivingEntity primary = choosePrimaryTarget(ctx, hitVictims);
        boolean spawned = false;
        if (primary != null && primary.isAlive()) {
            int inheritedColor = ctx.overrideInheritedColor >= 0
                    ? ctx.overrideInheritedColor : relic.primaryColor();
            ChordChainTicket ticket = issueTicketForCurrentSlot(ctx, ctx.scale * 0.90F,
                    ctx.procMult, inheritedColor, relic.domain().ordinal(),
                    ctx.forbidOverdriveCharge, ctx.forbidSpindleCharge,
                    ctx.forbidRevenantInfect).withAnchor(ChainAnchor.impactPoint(center, end));
            spawned = ChordV090BladeManager.spawnHorsemanPumpkin(ctx.level, ctx.player, ticket,
                    primary, primary.getBoundingBox().getCenter(), effScale, dmgMult,
                    ctx.baseDamage);
        }
        if (!spawned) {
            Vec3 nextPos = primary != null ? primary.getBoundingBox().getCenter() : end;
            continuePrimary(ctx, relic, nextPos, center, ctx.scale * 0.90F, primary);
        }
    }

    // 59) FESTIVE_BLADE
    private static void executeFestiveBlade(ChainContext ctx, ChordRelicType relic,
                                            Vec3 anchor, float effScale, float dmgMult) {
        boolean leader = ctx.chainOffset + ctx.depth == 0;
        int inheritedColor = ctx.overrideInheritedColor >= 0
                ? ctx.overrideInheritedColor : relic.primaryColor();
        if (leader) {
            Vec3 origin = resolveCasterChestAnchor(ctx.player);
            AimBasis basis = resolveAimBasis(ctx, ChordAimPolicy.FULL_3D);
            ChordChainTicket ticket = issueTicketForCurrentSlot(ctx, ctx.scale * 0.92F,
                    ctx.procMult, inheritedColor, relic.domain().ordinal(),
                    ctx.forbidOverdriveCharge, ctx.forbidSpindleCharge,
                    ctx.forbidRevenantInfect).withAnchor(ChainAnchor.emitterPath(origin));
            int dropped = ChordV090BladeManager.spawnFestiveFromStar(ctx.level, ctx.player,
                    ticket, origin, basis, effScale, dmgMult, ctx.baseDamage);
            if (dropped <= 0) {
                continuePrimary(ctx, relic, origin.add(basis.forward.scale(
                        ChordConfig.festiveStarRange())), origin, ctx.scale * 0.92F,
                        ctx.preferredTarget);
            }
            return;
        }
        LivingEntity ref = ctx.preferredTarget != null && ctx.preferredTarget.isAlive()
                ? ctx.preferredTarget : resolveAnchorEntity(ctx);
        Vec3 targetCenter = ref != null && ref.isAlive()
                ? ref.getBoundingBox().getCenter() : anchor;
        ChordChainTicket ticket = issueTicketForCurrentSlot(ctx, ctx.scale * 0.92F,
                ctx.procMult, inheritedColor, relic.domain().ordinal(),
                ctx.forbidOverdriveCharge, ctx.forbidSpindleCharge,
                ctx.forbidRevenantInfect).withAnchor(ChainAnchor.targetSelf(targetCenter));
        int dropped = ChordV090BladeManager.spawnFestiveTrailing(ctx.level, ctx.player, ticket,
                targetCenter, effScale, dmgMult, ctx.baseDamage);
        if (dropped <= 0) {
            continuePrimary(ctx, relic, targetCenter, anchor, ctx.scale * 0.92F, ref);
        }
    }

    // 60) STAR_WRATH
    private static void executeStarWrath(ChainContext ctx, ChordRelicType relic,
                                         Vec3 anchor, float effScale, float dmgMult) {
        boolean leader = ctx.chainOffset + ctx.depth == 0;
        LivingEntity target = ctx.preferredTarget != null && ctx.preferredTarget.isAlive()
                ? ctx.preferredTarget : findNearestHostileTarget(ctx.player, anchor, 12.0D);
        Vec3 baseCenter;
        if (target != null && target.isAlive()) {
            baseCenter = target.getBoundingBox().getCenter();
        } else if (leader) {
            Vec3 forward = resolveAimBasis(ctx, ChordAimPolicy.FULL_3D).forward;
            baseCenter = ctx.player.getEyePosition().add(forward.scale(8.0D));
        } else {
            baseCenter = anchor;
        }
        Vec3 groundCenter = findGroundBelow(ctx.level, baseCenter.add(0.0D, 0.3D, 0.0D), 6);
        int count = Math.max(1, ChordConfig.starWrathMeteorCount());
        int interval = Math.max(1, ChordConfig.starWrathMeteorIntervalTicks());
        Vec3 playerPos = ctx.player.position();
        int inheritedColor = ctx.overrideInheritedColor >= 0
                ? ctx.overrideInheritedColor : relic.primaryColor();
        ChordChainTicket ticket = issueTicketForCurrentSlot(ctx, ctx.scale * 0.95F,
                ctx.procMult, inheritedColor, relic.domain().ordinal(),
                ctx.forbidOverdriveCharge, ctx.forbidSpindleCharge,
                ctx.forbidRevenantInfect).withAnchor(ChainAnchor.impactPoint(playerPos,
                groundCenter));
        Vec3 aimHorizontal = resolveAimBasis(ctx, ChordAimPolicy.GROUND_HORIZONTAL).forward;
        // Server-random scatter: three impacts within 1.6..2.4 blocks of the target,
        // pairwise at least 1.2 blocks apart so no two meteors stack on one point.
        List<Vec3> impacts = ChordV090BladeManager.planStarWrathImpacts(groundCenter, count,
                ctx.level.random);
        for (int i = 0; i < count; i++) {
            Vec3 impact = impacts.get(i);
            Vec3 horizontal = new Vec3(impact.x - playerPos.x, 0.0D,
                    impact.z - playerPos.z);
            if (horizontal.lengthSqr() < 1.0E-4D) {
                horizontal = new Vec3(aimHorizontal.x, 0.0D, aimHorizontal.z);
            }
            if (horizontal.lengthSqr() < 1.0E-4D) {
                horizontal = new Vec3(0.0D, 0.0D, 1.0D);
            }
            horizontal = horizontal.normalize();
            Vec3 fallDirection = new Vec3(horizontal.x * 0.42D, -1.0D,
                    horizontal.z * 0.42D).normalize();
            int colourStage = i % 3;
            ChordV090BladeManager.StarWrathMeteorPlan plan =
                    ChordV090BladeManager.planStarWrathMeteor(ctx.level, impact,
                            fallDirection, ChordConfig.starWrathDesiredHeight(),
                            ChordConfig.starWrathMinClearance(), colourStage);
            final Vec3 impactPos = impact;
            final ChordV090BladeManager.StarWrathMeteorPlan meteorPlan = plan;
            final int stage = colourStage;
            schedule(ctx, i * interval, () -> {
                if (!ChordChainDispatcher.live(ticket, ctx.player)) {
                    return;
                }
                int fallTicks = meteorPlan.directBurst ? 2
                        : Math.max(1, ChordConfig.starWrathMeteorFallTicks());
                S2CChordFxPacket meteorPacket = new S2CChordFxPacket(
                        S2CChordFxPacket.FX_STAR_WRATH_METEOR,
                        meteorPlan.start.x, meteorPlan.start.y, meteorPlan.start.z,
                        impactPos.x, impactPos.y, impactPos.z,
                        ChordRelicType.STAR_WRATH.primaryColor(),
                        ChordRelicType.STAR_WRATH.secondaryColor(),
                        (byte) relic.domain().ordinal(),
                        (byte) ctx.inheritedDomainOrdinal,
                        Math.max(0.5F, effScale), fallTicks, stage);
                ChordNetwork.sendFxNearby(ctx.level, meteorPlan.start, meteorPacket);
                schedule(ctx, fallTicks, () -> {
                    if (!ChordChainDispatcher.live(ticket, ctx.player)) {
                        return;
                    }
                    double burstRadius = Math.max(0.8D,
                            ChordConfig.starWrathBurstRadius() * effScale);
                    S2CChordFxPacket burstPacket = new S2CChordFxPacket(
                            S2CChordFxPacket.FX_STAR_WRATH_BURST,
                            impactPos.x, impactPos.y, impactPos.z,
                            impactPos.x, impactPos.y, impactPos.z,
                            ChordRelicType.STAR_WRATH.primaryColor(),
                            ChordRelicType.STAR_WRATH.secondaryColor(),
                            (byte) relic.domain().ordinal(),
                            (byte) ctx.inheritedDomainOrdinal,
                            (float) burstRadius, 16, stage);
                    ChordNetwork.sendFxNearby(ctx.level, impactPos, burstPacket);
                    playSound(ctx, impactPos, SoundEvents.FIREWORK_ROCKET_BLAST, 0.75F,
                            1.25F + stage * 0.08F);
                    playSound(ctx, impactPos, SoundEvents.AMETHYST_BLOCK_CHIME, 0.55F, 1.55F);
                    float damage = ctx.baseDamage
                            * (float) ChordConfig.starWrathBurstDamageMultiplier()
                            * (float) ChordConfig.starWrathMeteorDamageMultiplier()
                            * effScale * dmgMult;
                    List<LivingEntity> victims = findTargets(ctx, impactPos, burstRadius);
                    for (LivingEntity victim : victims) {
                        if (victim == null || !victim.isAlive()) {
                            continue;
                        }
                        dealChordDamage(ctx, victim, damage);
                    }
                    LivingEntity primary = choosePrimaryTarget(ctx, victims);
                    ChordChainDispatcher.advance(ticket, ctx.player, primary, impactPos,
                            1, ctx.baseDamage);
                });
            });
        }
    }

    // 61) MEOW_PRISM
    private static void executeMeowPrism(ChainContext ctx, ChordRelicType relic,
                                         Vec3 anchor, float effScale, float dmgMult) {
        boolean leader = ctx.chainOffset + ctx.depth == 0;
        Vec3 origin;
        Vec3 direction;
        ChainAnchor chainAnchor;
        if (leader) {
            origin = resolveCasterChestAnchor(ctx.player);
            direction = resolveAimBasis(ctx, ChordAimPolicy.FULL_3D).forward;
            chainAnchor = ChainAnchor.emitterPath(origin);
        } else {
            LivingEntity ref = ctx.preferredTarget != null && ctx.preferredTarget.isAlive()
                    ? ctx.preferredTarget : resolveAnchorEntity(ctx);
            Vec3 targetCenter = ref != null && ref.isAlive()
                    ? ref.getBoundingBox().getCenter() : anchor;
            chainAnchor = ChainAnchor.targetSelf(targetCenter);
            ChainAnchor.BallisticLaunch launch = ChainAnchor.resolveBallisticLaunch(
                    chainAnchor, targetCenter, ctx.level, ctx.level.random);
            origin = launch.origin;
            direction = launch.direction;
        }
        int inheritedColor = ctx.overrideInheritedColor >= 0
                ? ctx.overrideInheritedColor : relic.primaryColor();
        ChordChainTicket ticket = issueTicketForCurrentSlot(ctx, ctx.scale * 0.92F,
                ctx.procMult, inheritedColor, relic.domain().ordinal(),
                ctx.forbidOverdriveCharge, ctx.forbidSpindleCharge,
                ctx.forbidRevenantInfect).withAnchor(chainAnchor);
        if (!ChordV090BladeManager.launchMeowPrism(ctx.level, ctx.player, ticket, origin,
                direction, effScale, dmgMult, ctx.baseDamage)) {
            continuePrimary(ctx, relic, anchor, anchor, ctx.scale * 0.92F, ctx.preferredTarget);
        }
    }

    // 62) ZENITH_CHORUS
    private static void executeZenithChorus(ChainContext ctx, ChordRelicType relic,
                                            Vec3 anchor, float effScale, float dmgMult) {
        boolean leader = ctx.chainOffset + ctx.depth == 0;
        Vec3 origin = resolveCasterChestAnchor(ctx.player);
        AimBasis basis = resolveAimBasis(ctx, ChordAimPolicy.FULL_3D);
        double range = Math.max(4.0D, ChordConfig.zenithChorusRange());
        Vec3 focus;
        if (leader) {
            focus = origin.add(basis.forward.scale(range));
        } else {
            LivingEntity ref = ctx.preferredTarget != null && ctx.preferredTarget.isAlive()
                    ? ctx.preferredTarget : resolveAnchorEntity(ctx);
            focus = ref != null && ref.isAlive()
                    ? ref.getBoundingBox().getCenter()
                    : anchor.add(basis.forward.scale(range));
        }
        int inheritedColor = ctx.overrideInheritedColor >= 0
                ? ctx.overrideInheritedColor : relic.primaryColor();
        ChordChainTicket ticket = issueTicketForCurrentSlot(ctx, ctx.scale * 0.95F,
                ctx.procMult, inheritedColor, relic.domain().ordinal(),
                ctx.forbidOverdriveCharge, ctx.forbidSpindleCharge,
                ctx.forbidRevenantInfect).withAnchor(ChainAnchor.impactPoint(origin, focus));
        int swordCount = Math.max(1, ChordConfig.zenithChorusSwordCount());
        int interval = Math.max(1, ChordConfig.zenithChorusLaunchIntervalTicks());
        int colourIndex = ChordV090BladeManager.bladeColorIndex(ctx.chain, relic);
        final Vec3 launchOrigin = origin;
        final Vec3 farFocus = focus;
        final AimBasis aimBasis = focus.distanceToSqr(origin) < 1.0E-4D ? basis
                : ChordAimPolicy.resolve(ChordAimPolicy.FULL_3D, focus.subtract(origin), basis.yawDeg);
        for (int i = 0; i < swordCount; i++) {
            final int swordIndex = i;
            schedule(ctx, i * interval, () -> {
                if (!ChordChainDispatcher.live(ticket, ctx.player)) {
                    return;
                }
                ChordV090BladeManager.launchZenithSword(ctx.level, ctx.player, ticket,
                        launchOrigin, farFocus, aimBasis, swordIndex, colourIndex,
                        effScale, dmgMult, ctx.baseDamage);
            });
        }
    }

    // ------------------------------------------------------------------
    // v0.10.0 companion relics
    // ------------------------------------------------------------------

    private static ChainAnchor anchorForNode(ChainContext ctx, Vec3 anchor,
                                            @Nullable LivingEntity target) {
        if (ctx.anchor != null) {
            return ctx.anchor;
        }
        return ChainAnchor.emitterPath(anchor,
                target != null ? target.getId() : -1);
    }

    private static void executeYoyoGlove(ChainContext ctx, ChordRelicType relic, Vec3 anchor,
                                         float effScale, float dmgMult) {
        ChordChainTicket ticket = issueTicketForCurrentSlot(ctx, effScale, ctx.procMult,
                relic.primaryColor(), relic.domain().ordinal(), true, true, false)
                .withAnchor(anchorForNode(ctx, anchor, ctx.preferredTarget));
        LivingEntity target = ctx.preferredTarget != null && ctx.preferredTarget.isAlive()
                ? ctx.preferredTarget : null;
        ChordCompanionManager.bindYoyo(ctx.player, ticket, target, anchor, serverTick);
    }

    private static void executeLunarChakram(ChainContext ctx, ChordRelicType relic, Vec3 anchor,
                                            float effScale, float dmgMult) {
        LivingEntity target = ctx.preferredTarget != null && ctx.preferredTarget.isAlive()
                ? ctx.preferredTarget : null;
        if (target == null) {
            List<LivingEntity> nearby = findTargets(ctx, anchor,
                    Math.max(2.0D, ChordConfig.lunarChakramRange()));
            if (!nearby.isEmpty()) {
                target = nearby.get(0);
            }
        }
        ChordChainTicket ticket = issueTicketForCurrentSlot(ctx, effScale, ctx.procMult,
                relic.primaryColor(), relic.domain().ordinal(), true, true, false)
                .withAnchor(anchorForNode(ctx, anchor, target));
        ChordCompanionManager.launchChakram(ctx.player, ticket, target, anchor,
                ctx.baseDamage, serverTick);
    }

    private static void executePrismRibbon(ChainContext ctx, ChordRelicType relic, Vec3 anchor,
                                           float effScale, float dmgMult) {
        if (ctx.chainOffset + ctx.depth == 0) {
            // First-slot Prism Ribbon is persistent: normal attacks are truncated to marking,
            // and the ribbon itself opens roots on its own micro cooldown.
            ChordChainTicket ticket = issueTicketForCurrentSlot(ctx, effScale, ctx.procMult,
                    relic.primaryColor(), relic.domain().ordinal(), true, true, false)
                    .withAnchor(anchorForNode(ctx, anchor, ctx.preferredTarget));
            ChordCompanionManager.prepareFirstRibbon(ctx.player, ticket, anchor, serverTick);
            return;
        }
        LivingEntity target = ctx.preferredTarget != null && ctx.preferredTarget.isAlive()
                ? ctx.preferredTarget : null;
        if (target == null) {
            List<LivingEntity> nearby = findTargets(ctx, anchor,
                    Math.max(2.0D, ChordConfig.prismRibbonRange()));
            if (!nearby.isEmpty()) {
                target = nearby.get(0);
            }
        }
        Vec3 hitPos = target != null ? target.getBoundingBox().getCenter() : anchor;
        Vec3 raidStart = resolveRibbonRaidStart(ctx.player, anchor, hitPos);
        float raidDamage = ctx.baseDamage * dmgMult;
        int seed = ctx.level.random.nextInt();
        ChordCompanionManager.performRibbonRaidFx(ctx.player, raidStart, hitPos, serverTick, seed);
        playSound(ctx, anchor, SoundEvents.PLAYER_ATTACK_SWEEP, 0.65F, 1.35F);
        List<LivingEntity> pierced = findTargetsAlongSegmentForPlayer(ctx.player, ctx.level,
                anchor, hitPos, 1.6D);
        if (pierced.isEmpty() && target != null) {
            pierced = List.of(target);
        }
        LivingEntity primary = target;
        if (primary == null && !pierced.isEmpty()) {
            primary = pierced.get(0);
        }
        java.util.Set<Integer> sweptIds = new HashSet<>();
        for (LivingEntity victim : pierced) {
            if (victim == null || !victim.isAlive() || !sweptIds.add(victim.getId())) {
                continue;
            }
            float finalDamage = ChordCompanionManager.ribbonNodeDamage(ctx.player,
                    raidDamage, victim, serverTick);
            // Protected proxy damage: explicitly never grants active attack / charge.
            dealEffectDamage(ctx.player, victim, finalDamage, false);
        }
        // Back-slot raid forwards through advance() at most once and never opens a new root.
        int remaining = ctx.rootBudget.remainingBranches();
        if (remaining > 0) {
            int slice = Math.max(1, Math.min(
                    ChordConfig.procMaxSecondaryBranches() + 1, remaining));
            int targetId = primary != null ? primary.getId() : -1;
            ChainAnchor raidAnchor = ChainAnchor.impactPoint(anchor, hitPos, targetId);
            ChordChainTicket raidTicket = issueTicketForCurrentSlot(ctx, effScale,
                    ctx.procMult, relic.primaryColor(), relic.domain().ordinal(),
                    true, true, false).withAnchor(raidAnchor);
            ChordChainDispatcher.advance(raidTicket, ctx.player, primary, hitPos, slice,
                    ctx.baseDamage);
        }
    }

    /**
     * Back-slot ribbon raids need at least 2.8 blocks of entry distance; when the incoming
     * anchor is too close to the target, start 3.5 blocks away from the target opposite the
     * player's view with a random diagonal rear-up offset instead of collapsing into a dot.
     */
    private static Vec3 resolveRibbonRaidStart(ServerPlayer player, @Nullable Vec3 anchor,
                                               @Nullable Vec3 hitPos) {
        if (anchor != null && hitPos != null && anchor.distanceTo(hitPos) >= 2.8D) {
            return anchor;
        }
        Vec3 center = hitPos != null ? hitPos : (anchor != null ? anchor : player.position());
        Vec3 look = player.getLookAngle();
        Vec3 horizontal = new Vec3(look.x, 0.0D, look.z);
        RandomSource random = player.level().random;
        Vec3 back;
        if (horizontal.lengthSqr() > 1.0E-4D) {
            back = horizontal.normalize().scale(-1.0D);
        } else {
            double angle = random.nextDouble() * Math.PI * 2.0D;
            back = new Vec3(Math.cos(angle), 0.0D, Math.sin(angle));
        }
        double jitter = (random.nextDouble() - 0.5D) * Math.toRadians(70.0D);
        double cos = Math.cos(jitter);
        double sin = Math.sin(jitter);
        Vec3 rotated = new Vec3(back.x * cos - back.z * sin, 0.0D,
                back.z * cos + back.x * sin);
        Vec3 dir = new Vec3(rotated.x, 0.38D, rotated.z);
        if (dir.lengthSqr() < 1.0E-4D) {
            dir = new Vec3(0.0D, 1.0D, 0.0D);
        }
        return center.add(dir.normalize().scale(3.5D));
    }

    /**
     * Server-authoritative handled for {@code C2SChordAirSwingPacket}.
     * All direction / weapon / cooldown values are re-read on the server.
     */
    public static void onAirSwingRequest(ServerPlayer player) {
        if (player == null || !player.isAlive() || player.isSpectator()) {
            return;
        }
        if (!ChordConfig.airSwingEnabled()) {
            return;
        }
        if (!(player.level() instanceof ServerLevel)) {
            return;
        }
        if (player.pick(player.getBlockReach(), 0.0F, false).getType() != HitResult.Type.MISS) {
            return;
        }
        UUID playerId = player.getUUID();
        List<ChordRelicType> chain = ChordCuriosHelper.getOrderedChordChain(player);
        if (chain.isEmpty()) {
            return;
        }
        ChordRelicType first = chain.get(0);
        if (first == null || !first.isAirSwingStarter() || !ChordConfig.isRelicEnabled(first)) {
            return;
        }
        boolean terraStarter = first == ChordRelicType.TERRA_BLADE;
        double attackSpeed = Math.max(0.1D, player.getAttributeValue(Attributes.ATTACK_SPEED));
        double weaponCooldown = 20.0D / attackSpeed;
        int minInterval = (int) Math.max(6.0D, Math.ceil(weaponCooldown * 0.80D));
        Long last = LAST_AIR_SWING_TICKS.get(playerId);
        if (terraStarter) {
            // v0.9.0 P0: Terra Blade bypasses the weapon/global charge gate (0.85/0.80)
            // and uses its own server-authoritative 8t combo dedup.
            if (!ChordV090BladeManager.canStartTerraCast(playerId, serverTick)) {
                return;
            }
        } else {
            if (last != null && serverTick - last < minInterval) {
                return;
            }
            if (player.getAttackStrengthScale(0.5F) < 0.80F) {
                return;
            }
        }
        ItemStack mainHand = player.getMainHandItem();
        boolean weaponValid = mainHand.getItem() instanceof SwordItem
                || mainHand.getItem() instanceof AxeItem
                || mainHand.getItem() instanceof TridentItem
                || hasPositiveAttackDamageModifier(mainHand);
        if (!weaponValid && !hasSeveredCourtEquipped(chain)) {
            return;
        }
        LAST_AIR_SWING_TICKS.put(playerId, serverTick);
        if (!terraStarter) {
            player.resetAttackStrengthTicker();
        }

        TriggerOptions options = new TriggerOptions();
        options.source = TriggerSource.AIR_SWING;
        options.rootAttackId = nextRootAttackId();
        options.chainOverride = chain;
        options.bypassCooldown = true;
        options.resetCooldown = false;
        triggerWithOptions(player, resolveCasterChestAnchor(player), null,
                resolveBaseDamage(player), options);
    }

    private static boolean hasPositiveAttackDamageModifier(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        try {
            var modifiers = stack.getAttributeModifiers(EquipmentSlot.MAINHAND);
            for (AttributeModifier modifier : modifiers.get(Attributes.ATTACK_DAMAGE)) {
                if (modifier.getAmount() > 0.0D) {
                    return true;
                }
            }
        } catch (Throwable ignored) {
            // Fall through to false: server treats the main hand as unarmed.
        }
        return false;
    }

    private static boolean hasSeveredCourtEquipped(List<ChordRelicType> chain) {
        if (chain == null) {
            return false;
        }
        for (ChordRelicType relic : chain) {
            if (relic == ChordRelicType.SEVERED_COURT && ChordConfig.isRelicEnabled(relic)) {
                return true;
            }
        }
        return false;
    }

    private static Vec3 resolveLookDirection(ServerPlayer player) {
        Vec3 look = player.getLookAngle();
        if (look.lengthSqr() < 1.0E-4D) {
            return new Vec3(0.0D, 0.0D, 1.0D);
        }
        return look.normalize();
    }

    private static Vec3 resolveRawDirection(ChainContext ctx, Vec3 origin,
                                            @Nullable LivingEntity preferred) {
        LivingEntity target = preferred;
        if (target == null) {
            target = ctx.run.primaryTarget;
        }
        if (target != null && target.isAlive() && !(target instanceof Player)) {
            Vec3 delta = target.getBoundingBox().getCenter().subtract(origin);
            if (delta.lengthSqr() > 1.0E-6D) {
                return delta;
            }
        }
        Vec3 look = ctx.player.getLookAngle();
        return look.lengthSqr() < 1.0E-6D ? new Vec3(0.0D, 0.0D, 1.0D) : look;
    }

    private static AimBasis resolveAimBasis(ChainContext ctx, ChordAimPolicy policy) {
        return ChordAimPolicy.resolve(policy, ctx.player.getLookAngle(), ctx.player.getYRot());
    }

    private static AimBasis resolveAirBladeBasis(ChainContext ctx, Vec3 origin,
                                                  @Nullable LivingEntity preferred,
                                                  ChordAimPolicy policy) {
        Vec3 raw = resolveRawDirection(ctx, origin, preferred);
        return ChordAimPolicy.resolve(policy, raw, ctx.player.getYRot());
    }

    public static boolean isValidTargetForPlayer(ServerPlayer player, LivingEntity entity) {
        if (entity == null || !entity.isAlive() || entity.isSpectator()
                || entity == player || entity instanceof Player) {
            return false;
        }
        if (ChordRevenantManager.isFriendlyServant(entity)) {
            return false;
        }
        if (entity instanceof TamableAnimal tamable
                && tamable.isTame()
                && player.getUUID().equals(tamable.getOwnerUUID())) {
            return false;
        }
        return entity instanceof Enemy
                || (ChordConfig.allowTargetDummies() && isTargetDummy(entity));
    }

    @Nullable
    public static LivingEntity findNearestHostileTarget(ServerPlayer player, Vec3 center, double radius) {
        if (player == null || center == null) {
            return null;
        }
        List<LivingEntity> targets = findDomainTargets(player, center, radius, 1);
        return targets.isEmpty() ? null : targets.get(0);
    }

    public static List<LivingEntity> findDomainTargets(ServerPlayer player, Vec3 center,
                                                       double radius, int limit) {
        if (player == null || center == null || !(player.level() instanceof ServerLevel level)) {
            return List.of();
        }
        double r = Math.max(0.1D, radius);
        AABB box = new AABB(center.x - r, center.y - r, center.z - r,
                center.x + r, center.y + r, center.z + r);
        List<LivingEntity> result = new ArrayList<>();
        for (LivingEntity entity : level.getEntitiesOfClass(LivingEntity.class, box,
                e -> isValidTargetForPlayer(player, e))) {
            if (entity.position().distanceToSqr(center) <= r * r
                    || entity.getBoundingBox().getCenter().distanceToSqr(center) <= r * r) {
                result.add(entity);
            }
        }
        result.sort(Comparator.comparingDouble(e -> e.position().distanceToSqr(center)));
        if (limit > 0 && result.size() > limit) {
            return new ArrayList<>(result.subList(0, limit));
        }
        return result;
    }

    public static boolean applyDomainSlashDamage(ServerPlayer player, LivingEntity target, float amount) {
        if (player == null || target == null || !target.isAlive() || amount <= 0.0F) {
            return false;
        }
        if (!(player.level() instanceof ServerLevel level)) {
            return false;
        }
        float finalAmount = amount * (float) ChordConfig.globalDamageMultiplier();
        boolean previous = IN_CHORD_DAMAGE.get();
        IN_CHORD_DAMAGE.set(Boolean.TRUE);
        try {
            target.invulnerableTime = 0;
            return target.hurt(level.damageSources().indirectMagic(player, player), finalAmount);
        } catch (Throwable t) {
            ChordMod.LOGGER.warn("[Chord] Severed Court slash failed: {}", t.toString());
            return false;
        } finally {
            IN_CHORD_DAMAGE.set(previous);
        }
    }

    public static void triggerDomainBladeResonance(ServerPlayer player, ChordRelicType blade,
                                                   List<ChordRelicType> orderedChain,
                                                   LivingEntity target, Vec3 center, float baseDamage) {
        if (player == null || blade == null || target == null || !target.isAlive()) {
            return;
        }
        List<ChordRelicType> chain = orderedChain != null && !orderedChain.isEmpty()
                ? List.copyOf(orderedChain) : List.of(blade);
        int startDepth = chain.indexOf(blade);
        if (startDepth < 0) {
            chain = List.of(blade);
            startDepth = 0;
        }
        TriggerOptions options = new TriggerOptions();
        options.source = TriggerSource.DOMAIN_RESONANCE;
        options.rootAttackId = nextRootAttackId();
        options.chainOverride = chain;
        options.startDepth = startDepth;
        options.inheritedColor = ChordRelicType.SEVERED_COURT.primaryColor();
        options.inheritedDomainOrdinal = ChordRelicType.SEVERED_COURT.domain().ordinal();
        options.scale = 1.0F;
        options.procMult = 1.0F;
        options.bonusDamageMultiplier = 1.0F;
        options.bladeDamageMultiplier = 1.0F;
        options.branchBudget = Math.max(0, ChordConfig.severedCourtResonanceBudget());
        options.isSpine = true;
        options.forbidOverdriveCharge = true;
        options.forbidSpindleCharge = true;
        options.remainingDepth = 1;
        options.bypassCooldown = true;
        options.resetCooldown = false;
        Vec3 hitPos = center != null ? center : target.getBoundingBox().getCenter();
        triggerWithOptions(player, hitPos, target, baseDamage, options);
    }

    /**
     * Shared autonomous-effect damage helper. Never feeds Overdrive or Spindle charge.
     */
    public static boolean dealEffectDamage(@Nullable ServerPlayer player, LivingEntity target,
                                           float rawAmount, boolean resetInvulnerability) {
        if (target == null || !target.isAlive() || rawAmount <= 0.0F) {
            return false;
        }
        float finalAmount = rawAmount * (float) ChordConfig.globalDamageMultiplier();
        boolean previous = IN_CHORD_DAMAGE.get();
        IN_CHORD_DAMAGE.set(Boolean.TRUE);
        try {
            if (resetInvulnerability) {
                target.invulnerableTime = 0;
            }
            if (player != null && player.level() instanceof ServerLevel level) {
                return target.hurt(level.damageSources().indirectMagic(player, player), finalAmount);
            }
            return target.hurt(target.level().damageSources().magic(), finalAmount);
        } catch (Throwable t) {
            ChordMod.LOGGER.warn("[Chord] Autonomous Chord damage failed: {}", t.toString());
            return false;
        } finally {
            IN_CHORD_DAMAGE.set(previous);
        }
    }

    public static void executeSpindleFire(ServerPlayer player, ChordSpindleManager.SpindleState state) {
        if (player == null || state == null || !ChordSpindleManager.validateCore(player, state)) {
            return;
        }
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        int maxStacks = Math.max(1, ChordConfig.spindleMaxStacks());
        float ratio = Math.max(0.0F, Math.min(1.0F, state.layers / (float) maxStacks));
        Vec3 origin = player.getEyePosition();
        Vec3 look = resolveLookDirection(player);
        Vec3 end = origin.add(look.scale(ChordConfig.spindleBeamRange()));
        float beamScale = Math.max(0.6F, Math.min(1.8F, 0.6F + 1.2F * ratio));
        S2CChordFxPacket packet = new S2CChordFxPacket(
                S2CChordFxPacket.FX_HOLLOW_SPINDLE_BEAM,
                origin.x, origin.y, origin.z,
                end.x, end.y, end.z,
                ChordRelicType.HOLLOW_SPINDLE.primaryColor(),
                ChordRelicType.HOLLOW_SPINDLE.secondaryColor(),
                (byte) ChordRelicType.HOLLOW_SPINDLE.domain().ordinal(),
                (byte) state.inheritedDomainOrdinal,
                beamScale, 28, state.layers);
        ChordNetwork.sendFxNearby(level, origin, packet);
        playLevelSound(level, origin, SoundEvents.BEACON_POWER_SELECT, 0.85F, 0.8F + ratio * 0.5F);
        playLevelSound(level, origin, SoundEvents.AMETHYST_BLOCK_RESONATE, 0.9F, 0.65F + ratio * 0.35F);

        double beamRadius = ChordConfig.spindleBeamBaseRadius()
                + ChordConfig.spindleBeamRadiusPerRatio() * ratio;
        List<LivingEntity> victims = findTargetsAlongSegmentForPlayer(player, level,
                origin, end, Math.max(0.3D, beamRadius));
        float beamDamage = state.baseDamage * (float) ChordConfig.spindleDamageMultiplier() * ratio;
        for (LivingEntity victim : victims) {
            if (victim == null || !victim.isAlive()) {
                continue;
            }
            applySpindleBeamDamage(player, level, victim, beamDamage);
            double distance = Math.sqrt(victim.position().distanceToSqr(origin));
            int delay = 2 + (int) Math.round(distance * 1.5D);
            Vec3 hitPos = victim.getBoundingBox().getCenter();
            scheduleForPlayer(player, delay, () -> {
                if (!player.isAlive() || state.ticket == null) {
                    return;
                }
                ChordChainDispatcher.advance(state.ticket, player,
                        victim != null && victim.isAlive() ? victim : null, hitPos,
                        Math.max(0, ChordConfig.branchBudget()), state.baseDamage);
            });
        }
    }

    private static void applySpindleBeamDamage(ServerPlayer player, ServerLevel level,
                                               LivingEntity target, float amount) {
        if (target == null || !target.isAlive() || amount <= 0.0F) {
            return;
        }
        float finalAmount = amount * (float) ChordConfig.globalDamageMultiplier();
        boolean previous = IN_CHORD_DAMAGE.get();
        IN_CHORD_DAMAGE.set(Boolean.TRUE);
        try {
            target.invulnerableTime = 0;
            target.hurt(level.damageSources().indirectMagic(player, player), finalAmount);
        } catch (Throwable t) {
            ChordMod.LOGGER.warn("[Chord] Hollow Spindle beam damage failed: {}", t.toString());
        } finally {
            IN_CHORD_DAMAGE.set(previous);
        }
    }

    public static List<LivingEntity> findTargetsAlongSegmentForPlayer(ServerPlayer player,
                                                                      ServerLevel level,
                                                                      Vec3 start, Vec3 end,
                                                                      double radius) {
        double r = Math.max(0.1D, radius);
        AABB box = new AABB(
                Math.min(start.x, end.x) - r, Math.min(start.y, end.y) - r, Math.min(start.z, end.z) - r,
                Math.max(start.x, end.x) + r, Math.max(start.y, end.y) + r, Math.max(start.z, end.z) + r);
        List<LivingEntity> result = new ArrayList<>();
        for (LivingEntity entity : level.getEntitiesOfClass(LivingEntity.class, box,
                e -> isValidTargetForPlayer(player, e))) {
            if (distanceToSegmentSq(entity.getBoundingBox().getCenter(), start, end) <= r * r
                    || distanceToSegmentSq(entity.position(), start, end) <= r * r) {
                result.add(entity);
            }
        }
        result.sort(Comparator.comparingDouble(e -> e.position().distanceToSqr(start)));
        return result;
    }

    private static void scheduleForPlayer(ServerPlayer player, int delayTicks, Runnable action) {
        if (player == null || action == null) {
            return;
        }
        PENDING_TASKS.computeIfAbsent(player.getUUID(), key -> new ArrayDeque<>())
                .addLast(new PendingTask(serverTick + Math.max(0, delayTicks), action));
    }

    private static void playLevelSound(ServerLevel level, Vec3 pos, SoundEvent sound,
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

    private static Vec3 resolveHorizontalDirection(ChainContext ctx, Vec3 origin,
                                                   @Nullable LivingEntity preferred) {
        LivingEntity target = preferred;
        if (target == null) {
            target = ctx.run.primaryTarget;
        }
        Vec3 dir = null;
        if (target != null && target.isAlive() && !(target instanceof Player)) {
            Vec3 delta = target.getBoundingBox().getCenter().subtract(origin);
            dir = new Vec3(delta.x, 0.0D, delta.z);
        }
        if (dir == null || dir.lengthSqr() < 1.0E-4D) {
            Vec3 look = ctx.player.getLookAngle();
            dir = new Vec3(look.x, 0.0D, look.z);
        }
        if (dir.lengthSqr() < 1.0E-4D) {
            dir = new Vec3(0.0D, 0.0D, 1.0D);
        }
        return dir.normalize();
    }

    private static List<LivingEntity> findTargetsAlongSegment(ChainContext ctx, Vec3 start, Vec3 end,
                                                              double radius) {
        double r = Math.max(0.1D, radius);
        AABB box = new AABB(
                Math.min(start.x, end.x) - r, Math.min(start.y, end.y) - r, Math.min(start.z, end.z) - r,
                Math.max(start.x, end.x) + r, Math.max(start.y, end.y) + r, Math.max(start.z, end.z) + r);
        List<LivingEntity> result = new ArrayList<>();
        for (LivingEntity entity : ctx.level.getEntitiesOfClass(LivingEntity.class, box,
                e -> isValidTarget(ctx, e))) {
            if (distanceToSegmentSq(entity.getBoundingBox().getCenter(), start, end) <= r * r
                    || distanceToSegmentSq(entity.position(), start, end) <= r * r) {
                result.add(entity);
            }
        }
        LivingEntity priority = ctx.preferredTarget != null ? ctx.preferredTarget : ctx.run.primaryTarget;
        result.sort((a, b) -> {
            if (priority != null) {
                boolean aPrio = a == priority;
                boolean bPrio = b == priority;
                if (aPrio != bPrio) {
                    return aPrio ? -1 : 1;
                }
            }
            return Double.compare(a.position().distanceToSqr(start), b.position().distanceToSqr(start));
        });
        return result;
    }

    private static double distanceToSegmentSq(Vec3 point, Vec3 start, Vec3 end) {
        Vec3 segment = end.subtract(start);
        double lengthSq = segment.lengthSqr();
        if (lengthSq < 1.0E-6D) {
            return point.distanceToSqr(start);
        }
        double t = point.subtract(start).dot(segment) / lengthSq;
        t = Math.max(0.0D, Math.min(1.0D, t));
        Vec3 closest = start.add(segment.scale(t));
        return point.distanceToSqr(closest);
    }

    @Nullable
    private static LivingEntity choosePrimaryTarget(ChainContext ctx, List<LivingEntity> candidates) {
        if (candidates != null && !candidates.isEmpty()) {
            if (ctx.preferredTarget != null && containsRef(candidates, ctx.preferredTarget)) {
                return ctx.preferredTarget;
            }
            if (ctx.run.primaryTarget != null && containsRef(candidates, ctx.run.primaryTarget)) {
                return ctx.run.primaryTarget;
            }
            return candidates.get(0);
        }
        if (ctx.preferredTarget != null && ctx.preferredTarget.isAlive()
                && !(ctx.preferredTarget instanceof Player)) {
            return ctx.preferredTarget;
        }
        if (ctx.run.primaryTarget != null && ctx.run.primaryTarget.isAlive()
                && !(ctx.run.primaryTarget instanceof Player)) {
            return ctx.run.primaryTarget;
        }
        return null;
    }

    private static boolean containsRef(List<LivingEntity> list, LivingEntity entity) {
        for (LivingEntity candidate : list) {
            if (candidate == entity) {
                return true;
            }
        }
        return false;
    }

    private static void healPlayersInRadius(ChainContext ctx, Vec3 center, double radius, float rawAmount) {
        if (ctx == null || center == null || radius <= 0.0D || rawAmount <= 0.0F) {
            return;
        }
        AABB box = new AABB(
                center.x - radius, center.y - radius, center.z - radius,
                center.x + radius, center.y + radius, center.z + radius);
        for (Player nearby : ctx.level.getEntitiesOfClass(Player.class, box, Player::isAlive)) {
            if (nearby.position().distanceToSqr(center) <= radius * radius
                    || nearby.getBoundingBox().getCenter().distanceToSqr(center) <= radius * radius) {
                healPlayerWithCap(ctx, nearby, rawAmount);
            }
        }
    }

    private static void healPlayerWithCap(ChainContext ctx, Player player, float rawAmount) {
        if (ctx == null || player == null || !player.isAlive() || rawAmount <= 0.0F) {
            return;
        }
        double cap = Math.max(0.0D, ChordConfig.maxHealPerRun());
        float remaining = (float) (cap - ctx.run.totalHealed);
        if (remaining <= 0.0F) {
            return;
        }
        float actual = Math.min(rawAmount, remaining);
        if (actual <= 0.0F) {
            return;
        }
        float before = player.getHealth();
        player.heal(actual);
        float healed = Math.max(0.0F, Math.min(actual, player.getHealth() - before));
        ctx.run.totalHealed += healed;
    }

    private static boolean applyControlWithCap(ChainContext ctx, LivingEntity target, MobEffect effect,
                                               int ticks, int amplifier) {
        if (ctx == null || target == null || effect == null || ticks <= 0 || !target.isAlive()) {
            return false;
        }
        int cap = Math.max(0, ChordConfig.maxControlAppsPerRun());
        if (ctx.run.totalControlApps >= cap) {
            return false;
        }
        if (target.addEffect(new MobEffectInstance(effect, ticks, amplifier), ctx.player)) {
            ctx.run.totalControlApps++;
            return true;
        }
        return false;
    }

    private static void registerSingularity(ServerLevel level, Vec3 center, double radius, int durationTicks) {
        if (level == null || center == null || radius <= 0.0D || durationTicks <= 0) {
            return;
        }
        SINGULARITIES.add(new SingularityField(level, center, radius, durationTicks));
    }

    private static void registerVortexField(ServerLevel level, Vec3 center, double radius, int durationTicks) {
        if (level == null || center == null || radius <= 0.0D || durationTicks <= 0) {
            return;
        }
        VORTEX_FIELDS.add(new VortexField(level, center, radius, durationTicks));
    }

    private static void tickPullFields() {
        if (SINGULARITIES.isEmpty() && VORTEX_FIELDS.isEmpty()) {
            return;
        }
        Map<Integer, PullAccumulator> pulls = new HashMap<>();
        if (!SINGULARITIES.isEmpty()) {
            Iterator<SingularityField> iterator = SINGULARITIES.iterator();
            while (iterator.hasNext()) {
                SingularityField field = iterator.next();
                if (field.remainingTicks <= 0) {
                    iterator.remove();
                    continue;
                }
                double radius = field.radius;
                Vec3 center = field.center;
                AABB box = new AABB(
                        center.x - radius, center.y - radius, center.z - radius,
                        center.x + radius, center.y + radius, center.z + radius);
                for (LivingEntity entity : field.level.getEntitiesOfClass(LivingEntity.class, box,
                        ChordPipelineEngine::canSingularityPull)) {
                    Vec3 entityCenter = entity.getBoundingBox().getCenter();
                    Vec3 delta = center.subtract(entityCenter);
                    double distanceSq = delta.lengthSqr();
                    if (distanceSq > radius * radius || distanceSq < 1.0E-6D) {
                        continue;
                    }
                    double distance = Math.sqrt(distanceSq);
                    double maxPullAccel = ChordConfig.singularityMaxPullAccel();
                    double strength = maxPullAccel * (1.0D - 0.45D * Math.min(1.0D, distance / radius));
                    strength = Math.min(maxPullAccel, Math.max(0.05D, strength));
                    Vec3 pull = delta.normalize().scale(strength);
                    PullAccumulator accumulator = pulls.get(entity.getId());
                    if (accumulator == null) {
                        pulls.put(entity.getId(), new PullAccumulator(entity, pull, true));
                    } else {
                        accumulator.considerSingularity(pull);
                    }
                }
                field.remainingTicks--;
                if (field.remainingTicks <= 0) {
                    iterator.remove();
                }
            }
        }
        if (!VORTEX_FIELDS.isEmpty()) {
            Iterator<VortexField> iterator = VORTEX_FIELDS.iterator();
            while (iterator.hasNext()) {
                VortexField field = iterator.next();
                if (field.remainingTicks <= 0) {
                    iterator.remove();
                    continue;
                }
                double radius = field.radius;
                Vec3 center = field.center;
                AABB box = new AABB(
                        center.x - radius, center.y - radius, center.z - radius,
                        center.x + radius, center.y + radius, center.z + radius);
                for (LivingEntity entity : field.level.getEntitiesOfClass(LivingEntity.class, box,
                        ChordPipelineEngine::canSingularityPull)) {
                    PullAccumulator existing = pulls.get(entity.getId());
                    if (existing != null && existing.isSingularity) {
                        continue;
                    }
                    Vec3 entityCenter = entity.getBoundingBox().getCenter();
                    double dx = center.x - entityCenter.x;
                    double dy = center.y - entityCenter.y;
                    double dz = center.z - entityCenter.z;
                    double distanceSq = dx * dx + dy * dy + dz * dz;
                    if (distanceSq > radius * radius) {
                        continue;
                    }
                    double distance = Math.sqrt(distanceSq);
                    double falloff = 1.0D - 0.35D * Math.min(1.0D, distance / radius);
                    double accel = VORTEX_MAX_PULL_ACCEL * Math.max(0.25D, falloff);
                    double horizontalSq = dx * dx + dz * dz;
                    double inwardX;
                    double inwardZ;
                    double tangentX;
                    double tangentZ;
                    if (horizontalSq > 1.0E-6D) {
                        double horizontal = Math.sqrt(horizontalSq);
                        inwardX = dx / horizontal;
                        inwardZ = dz / horizontal;
                        tangentX = -inwardZ;
                        tangentZ = inwardX;
                    } else {
                        double angle = (entity.getId() * 0.6180339887498949D) * Math.PI * 2.0D;
                        tangentX = Math.cos(angle);
                        tangentZ = Math.sin(angle);
                        inwardX = 0.0D;
                        inwardZ = 0.0D;
                    }
                    double tangential = accel * 0.78D;
                    double inward = accel * 0.22D;
                    Vec3 vortexPull = new Vec3(
                            tangentX * tangential + inwardX * inward,
                            0.0D,
                            tangentZ * tangential + inwardZ * inward);
                    if (existing == null) {
                        pulls.put(entity.getId(), new PullAccumulator(entity, vortexPull, false));
                    } else {
                        existing.considerVortex(vortexPull);
                    }
                }
                field.remainingTicks--;
                if (field.remainingTicks <= 0) {
                    iterator.remove();
                }
            }
        }
        for (PullAccumulator accumulator : pulls.values()) {
            double maxAccel = accumulator.isSingularity
                    ? ChordConfig.singularityMaxPullAccel()
                    : Math.min(VORTEX_MAX_PULL_ACCEL, ChordConfig.singularityMaxPullAccel());
            applyPull(accumulator.entity, accumulator.pull, maxAccel);
        }
    }

    private static boolean canSingularityPull(LivingEntity entity) {
        if (entity == null || !entity.isAlive() || entity.isSpectator() || entity instanceof Player) {
            return false;
        }
        if (entity instanceof TamableAnimal tamable && tamable.isTame()) {
            return false;
        }
        if (hasSealImmuneTag(entity)) {
            return false;
        }
        return !isBossLike(entity);
    }

    private static boolean isBossLike(LivingEntity entity) {
        if (entity == null) {
            return false;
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
            if (key.contains("dragon") || key.contains("wither") || key.contains("warden")
                    || key.contains("boss") || key.contains("elder_guardian")) {
                return true;
            }
        }
        return false;
    }

    private static void applyPull(LivingEntity entity, Vec3 pull, double maxPullAccel) {
        if (entity == null || !entity.isAlive()) {
            return;
        }
        double maxPullSpeed = ChordConfig.singularityMaxPullSpeed();
        Vec3 clampedPull = pull;
        double pullLengthSq = clampedPull.lengthSqr();
        if (pullLengthSq > maxPullAccel * maxPullAccel) {
            clampedPull = clampedPull.normalize().scale(maxPullAccel);
        }
        Vec3 updated = entity.getDeltaMovement().add(clampedPull);
        double horizontal = Math.sqrt(updated.x * updated.x + updated.z * updated.z);
        if (horizontal > maxPullSpeed) {
            double scale = maxPullSpeed / horizontal;
            updated = new Vec3(updated.x * scale, updated.y, updated.z * scale);
        }
        double y = Math.max(-maxPullSpeed, Math.min(maxPullSpeed, updated.y));
        updated = new Vec3(updated.x, y, updated.z);
        entity.setDeltaMovement(updated);
        entity.hurtMarked = true;
        entity.hasImpulse = true;
    }

    private static List<LivingEntity> findTargets(ChainContext ctx, Vec3 center, double radius) {
        double r = Math.max(0.1D, radius);
        AABB box = new AABB(center.x - r, center.y - r, center.z - r, center.x + r, center.y + r, center.z + r);
        List<LivingEntity> result = new ArrayList<>();
        for (LivingEntity entity : ctx.level.getEntitiesOfClass(LivingEntity.class, box, e -> isValidTarget(ctx, e))) {
            if (entity.position().distanceToSqr(center) <= r * r
                    || entity.getBoundingBox().getCenter().distanceToSqr(center) <= r * r) {
                result.add(entity);
            }
        }
        LivingEntity priority = ctx.preferredTarget != null ? ctx.preferredTarget : ctx.run.primaryTarget;
        result.sort((a, b) -> {
            if (priority != null) {
                boolean aPrio = a == priority;
                boolean bPrio = b == priority;
                if (aPrio != bPrio) {
                    return aPrio ? -1 : 1;
                }
            }
            return Double.compare(a.position().distanceToSqr(center), b.position().distanceToSqr(center));
        });
        return result;
    }

    private static boolean isValidTarget(ChainContext ctx, LivingEntity entity) {
        if (entity == null || !entity.isAlive() || entity.isSpectator() || entity == ctx.player || entity instanceof Player) {
            return false;
        }
        if (ChordRevenantManager.isFriendlyServant(entity)) {
            return false;
        }
        if (entity instanceof TamableAnimal tamable
                && tamable.isTame()
                && ctx.player.getUUID().equals(tamable.getOwnerUUID())) {
            return false;
        }
        if (entity == ctx.run.primaryTarget || entity == ctx.preferredTarget) {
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

    private static Vec3 findGroundBelow(ServerLevel level, Vec3 pos, int maxDown) {
        BlockPos base = BlockPos.containing(pos);
        for (int i = 0; i <= maxDown; i++) {
            BlockPos candidate = base.below(i);
            BlockState state = level.getBlockState(candidate);
            if (state.isFaceSturdy(level, candidate, Direction.UP)) {
                return new Vec3(candidate.getX() + 0.5D, candidate.getY() + 1.0D, candidate.getZ() + 0.5D);
            }
        }
        return pos;
    }

    private record PendingTask(long executeAt, Runnable action) {
    }

    private static final class SingularityField {
        final ServerLevel level;
        final Vec3 center;
        final double radius;
        int remainingTicks;

        SingularityField(ServerLevel level, Vec3 center, double radius, int durationTicks) {
            this.level = level;
            this.center = center;
            this.radius = radius;
            this.remainingTicks = durationTicks;
        }
    }

    private static final class VortexField {
        final ServerLevel level;
        final Vec3 center;
        final double radius;
        int remainingTicks;

        VortexField(ServerLevel level, Vec3 center, double radius, int durationTicks) {
            this.level = level;
            this.center = center;
            this.radius = radius;
            this.remainingTicks = durationTicks;
        }
    }

    private static final class PullAccumulator {
        final LivingEntity entity;
        Vec3 pull;
        boolean isSingularity;

        PullAccumulator(LivingEntity entity, Vec3 pull, boolean isSingularity) {
            this.entity = entity;
            this.pull = pull;
            this.isSingularity = isSingularity;
        }

        void considerSingularity(Vec3 candidate) {
            isSingularity = true;
            if (candidate.lengthSqr() > pull.lengthSqr()) {
                pull = candidate;
            }
        }

        void considerVortex(Vec3 candidate) {
            if (isSingularity) {
                return;
            }
            if (candidate.lengthSqr() > pull.lengthSqr()) {
                pull = candidate;
            }
        }
    }

    private static final class CycloneDiscState {
        final Map<Integer, Integer> hitCounts = new HashMap<>();
        final Set<Integer> secondarySent = new HashSet<>();
        int secondaryCount = 0;
        @Nullable
        LivingEntity primaryTarget;
    }

    private static final class CrimsonBrandState {
        final LivingEntity target;
        ServerPlayer owner;
        int stacks;
        long expireTick;
        long nextBleedTick;
        float baseDamage;

        CrimsonBrandState(LivingEntity target, ServerPlayer owner, int stacks,
                          long expireTick, long nextBleedTick, float baseDamage) {
            this.target = target;
            this.owner = owner;
            this.stacks = stacks;
            this.expireTick = expireTick;
            this.nextBleedTick = nextBleedTick;
            this.baseDamage = baseDamage;
        }
    }

    private static final class RunState {
        final AtomicInteger branchBudget;
        @Nullable
        final LivingEntity primaryTarget;
        final Map<Integer, Integer> hitCounts = new HashMap<>();
        final Map<Long, Long> targetNodeCooldown = new HashMap<>();
        final boolean isEcho;
        float totalHealed = 0.0F;
        int totalControlApps = 0;
        boolean airSwingGateBlocked = false;

        RunState(int branchBudget, @Nullable LivingEntity primaryTarget, boolean isEcho) {
            this.branchBudget = new AtomicInteger(branchBudget);
            this.primaryTarget = primaryTarget;
            this.isEcho = isEcho;
        }

        boolean tryConsumeBranchBudget() {
            while (true) {
                int current = branchBudget.get();
                if (current <= 0) {
                    return false;
                }
                if (branchBudget.compareAndSet(current, current - 1)) {
                    return true;
                }
            }
        }
    }

    private static final class ChainContext {
        final RunState run;
        final List<ChordRelicType> chain;
        final ServerPlayer player;
        final ServerLevel level;
        final Vec3 pos;
        @Nullable
        final Vec3 prevPos;
        final float scale;
        final int inheritedColor;
        final int inheritedDomainOrdinal;
        final float baseDamage;
        @Nullable
        final LivingEntity preferredTarget;
        final int depth;
        final boolean isSpine;
        final float procMult;
        final boolean alreadyBudgeted;
        final long rootAttackId;
        final TriggerSource source;
        int overrideInheritedColor;
        float bladeDamageMultiplier;
        final boolean forbidOverdriveCharge;
        final boolean forbidSpindleCharge;
        final boolean forbidRevenantInfect;
        final int remainingDepth;
        float nextPowerMult = 1.0F;
        float nextScaleMult = 1.0F;
        float nextBonusDamageMultiplier = 1.0F;
        final int asyncGeneration;
        final int chainOffset;
        final List<ChordRelicType> ticketSnapshot;
        final ChordChainTicket.RootBudget rootBudget;
        final int endExclusive;
        @Nullable
        final ChainAnchor anchor;

        ChainContext(RunState run, List<ChordRelicType> chain, ServerPlayer player, ServerLevel level,
                     Vec3 pos, @Nullable Vec3 prevPos, float scale,
                     int inheritedColor, int inheritedDomainOrdinal,
                     float baseDamage, @Nullable LivingEntity preferredTarget, int depth, boolean isSpine,
                     float procMult, boolean alreadyBudgeted,
                     long rootAttackId, TriggerSource source,
                     float nextBonusDamageMultiplier, int overrideInheritedColor,
                     float bladeDamageMultiplier, boolean forbidOverdriveCharge,
                     boolean forbidSpindleCharge, boolean forbidRevenantInfect,
                     int remainingDepth, int asyncGeneration, int chainOffset,
                     @Nullable List<ChordRelicType> ticketSnapshot,
                     ChordChainTicket.RootBudget rootBudget, int endExclusive,
                     @Nullable ChainAnchor anchor) {
            this.run = run;
            this.chain = chain;
            this.player = player;
            this.level = level;
            this.pos = pos;
            this.prevPos = prevPos;
            this.scale = scale;
            this.inheritedColor = inheritedColor;
            this.inheritedDomainOrdinal = inheritedDomainOrdinal;
            this.baseDamage = baseDamage;
            this.preferredTarget = preferredTarget;
            this.depth = depth;
            this.isSpine = isSpine;
            this.procMult = procMult;
            this.alreadyBudgeted = alreadyBudgeted;
            this.rootAttackId = rootAttackId;
            this.source = source;
            this.nextBonusDamageMultiplier = Math.max(1.0F, nextBonusDamageMultiplier);
            this.overrideInheritedColor = overrideInheritedColor;
            this.bladeDamageMultiplier = Math.max(1.0F, bladeDamageMultiplier);
            this.forbidOverdriveCharge = forbidOverdriveCharge;
            this.forbidSpindleCharge = forbidSpindleCharge;
            this.forbidRevenantInfect = forbidRevenantInfect;
            this.remainingDepth = remainingDepth;
            this.asyncGeneration = Math.max(0, asyncGeneration);
            this.chainOffset = Math.max(0, chainOffset);
            this.ticketSnapshot = ticketSnapshot == null ? chain : ticketSnapshot;
            this.rootBudget = rootBudget;
            this.endExclusive = Math.min(endExclusive, this.chainOffset + chain.size());
            this.anchor = anchor;
        }
    }
}

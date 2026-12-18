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
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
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
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Server-side one-way sequential relay pipeline for Chord relics.
 * Each relic node executes its own one-sentence intuition and forwards a new context
 * to depth + 1; no pair-specific hardcoding is used, and all resonance emerges from
 * domain inheritance plus the shared execution budget.
 */
public final class ChordPipelineEngine {
    public static final ThreadLocal<Boolean> IN_CHORD_DAMAGE = ThreadLocal.withInitial(() -> Boolean.FALSE);

    private static final Map<UUID, Deque<PendingTask>> PENDING_TASKS = new HashMap<>();
    private static final List<SingularityField> SINGULARITIES = new ArrayList<>();
    private static final List<VortexField> VORTEX_FIELDS = new ArrayList<>();
    private static final Map<UUID, Long> COOLDOWNS = new HashMap<>();
    private static final Map<Integer, Long> SEAL_IMMUNE_UNTIL = new HashMap<>();
    private static final TagKey<EntityType<?>> SEAL_IMMUNE_TAG =
            TagKey.create(Registries.ENTITY_TYPE, new ResourceLocation("chord", "seal_immune"));
    private static final double VORTEX_MAX_PULL_ACCEL = 0.11D;
    private static final int ASTRAL_RING_HIT_COOLDOWN_TICKS = 10;
    private static final int ETHEREAL_BLADE_SHARED_COOLDOWN_TICKS = 6;
    private static long serverTick = 0L;

    private ChordPipelineEngine() {
    }

    @SubscribeEvent
    public static void onLivingHurt(LivingHurtEvent event) {
        if (event.isCanceled()) {
            return;
        }
        if (Boolean.TRUE.equals(IN_CHORD_DAMAGE.get())) {
            return;
        }
        if (!(event.getSource().getEntity() instanceof ServerPlayer player)) {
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
        ChordAvatarManager.onPlayerActiveAttack(player, target, baseDamage);
        triggerInternal(player, target.position(), target, baseDamage, true);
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
        processPendingTasks();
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
        SEAL_IMMUNE_UNTIL.clear();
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
        PENDING_TASKS.computeIfAbsent(playerId, key -> new ArrayDeque<>())
                .addLast(new PendingTask(serverTick + Math.max(0, delayTicks), action));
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
            triggerInternal(player, target.position(), target, baseDamage, false);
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
        return triggerInternal(player, hitPos, initialTarget, baseDamage, false);
    }

    private static boolean triggerInternal(ServerPlayer player, Vec3 hitPos, @Nullable LivingEntity initialTarget,
                                           float baseDamage, boolean activeAttack) {
        if (player == null || hitPos == null || !(player.level() instanceof ServerLevel level)) {
            return false;
        }
        if (activeAttack) {
            ChordOverdriveManager.onActiveAttackTrigger(player);
        }
        boolean overdrive = ChordOverdriveManager.isOverdriveActive(player);
        int cooldownTicks = overdrive
                ? ChordConfig.overdriveCooldownTicks()
                : ChordConfig.cooldownTicks();
        UUID playerId = player.getUUID();
        Long last = COOLDOWNS.get(playerId);
        if (last != null && serverTick - last < cooldownTicks) {
            return false;
        }
        List<ChordRelicType> chain = ChordCuriosHelper.getOrderedChordChain(player);
        if (chain.isEmpty()) {
            return false;
        }
        List<ChordRelicType> frozenChain = List.copyOf(chain);
        COOLDOWNS.put(playerId, serverTick);
        int budget = overdrive
                ? ChordConfig.overdriveBranchBudget()
                : ChordConfig.branchBudget();
        RunState run = new RunState(budget, initialTarget, false);
        ChainContext root = new ChainContext(run, frozenChain, player, level, hitPos, null, 1.0F,
                -1, -1, baseDamage, initialTarget, 0, true, 1.0F, false);
        executeStep(root);
        return true;
    }

    private static void executeStep(ChainContext ctx) {
        if (ctx.depth < 0 || ctx.depth >= ctx.chain.size()) {
            return;
        }
        ChordRelicType relic = ctx.chain.get(ctx.depth);
        if (!ChordConfig.isRelicEnabled(relic)) {
            ChainContext next = new ChainContext(
                    ctx.run, ctx.chain, ctx.player, ctx.level,
                    ctx.pos, ctx.prevPos, ctx.scale,
                    ctx.inheritedColor, ctx.inheritedDomainOrdinal,
                    ctx.baseDamage, ctx.preferredTarget, ctx.depth + 1, ctx.isSpine,
                    ctx.procMult, false);
            next.nextPowerMult = ctx.nextPowerMult;
            next.nextScaleMult = ctx.nextScaleMult;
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
        float effScale = (resonant ? ctx.scale * (float) ChordConfig.sameDomainScaleBonus() : ctx.scale)
                * incomingScale;
        float dmgMult = (resonant ? (float) ChordConfig.sameDomainDamageBonus() : 1.0F) * incomingPower;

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
            case SKY_FRACTURE -> executeSkyFracture(ctx, relic, anchor, effScale, dmgMult);
            case ETHEREAL_BLADES -> executeEtherealBlades(ctx, relic, anchor, effScale, dmgMult);
        }
    }

    /**
     * Resolves each relic's own physical spawn anchor from the incoming handoff target/position,
     * decoupling "where the previous effect ended" from "where this relic naturally manifests".
     */
    private static Vec3 resolveAnchor(ChainContext ctx, ChordRelicType relic) {
        LivingEntity ref = resolveAnchorEntity(ctx);
        return switch (relic) {
            case SPIRIT_SEED, FROST_CLUSTER, STARFALL_PENDANT, MYRIAD_SWORDS, TAIJI_ARRAY,
                 HEAVENLY_TRIBULATION, JUDGMENT_SWORD, HOLY_PILLAR ->
                    resolveGroundAnchor(ctx.level, ctx.pos, ref);
            case REFRACTING_PRISM, SINGULARITY, DANDELION_SPORE, TESLA_COIL, DIMENSION_CUT,
                 SEAL_TALISMAN, SUPERNOVA, CYCLONE_DISC, AURORA_VORTEX, ASTRAL_ORBIT ->
                    resolveBodyCenterAnchor(ctx.level, ctx.pos, ref);
            case METRONOME, HOURGLASS -> resolveOverheadAnchor(ctx.level, ctx.pos, ref);
            case BIT_FUNNEL -> resolveGroundAnchor(ctx.level, ctx.pos, ref);
            case INK_SLASH, EXPANDING_RING, BURST_ORB, CRESCENT_BLADE, CRIMSON_BLOSSOM,
                 CROSS_BEAM, SKY_FRACTURE ->
                    resolveCasterChestAnchor(ctx.player);
            case ETHEREAL_BLADES -> resolveCasterBackAnchor(ctx.player);
            case DIVINE_AVATAR -> ctx.player.position();
        };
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
                ChainContext echoCtx = new ChainContext(echoRun, echoChain, ctx.player, ctx.level,
                        anchor, anchor, ctx.scale, relic.primaryColor(), relic.domain().ordinal(),
                        ctx.baseDamage, ctx.preferredTarget, startDepth, true, 1.0F, false);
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
        ChainContext next = new ChainContext(
                ctx.run, ctx.chain, ctx.player, ctx.level,
                nextPos, nextPrev, nextScale,
                relic.primaryColor(), relic.domain().ordinal(),
                ctx.baseDamage, nextTarget, ctx.depth + 1, ctx.isSpine,
                ctx.procMult, false);
        next.nextPowerMult = ctx.nextPowerMult;
        next.nextScaleMult = ctx.nextScaleMult;
        executeStep(next);
    }

    private static void continueSecondary(ChainContext ctx, ChordRelicType relic, Vec3 nextPos, Vec3 nextPrev,
                                          float nextScale, @Nullable LivingEntity nextTarget, int branchIndex1Based) {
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
        ChainContext next = new ChainContext(
                ctx.run, ctx.chain, ctx.player, ctx.level,
                nextPos, nextPrev, nextScale,
                relic.primaryColor(), relic.domain().ordinal(),
                ctx.baseDamage, nextTarget, nextDepth, false,
                nextProcMult, true);
        next.nextPowerMult = ctx.nextPowerMult;
        next.nextScaleMult = ctx.nextScaleMult;
        executeStep(next);
    }

    public static float fxScale(float baseScale, float procMult) {
        return Math.max(0.45F, Math.min(2.2F,
                baseScale * (float) Math.sqrt(Math.max(0.08F, procMult))));
    }

    private static float fxPacketScale(byte fxType, float baseScale, float procMult) {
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

    private static void dealChordDamage(ChainContext ctx, LivingEntity target, float amount) {
        if (target == null || amount <= 0.0F || !target.isAlive()) {
            return;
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
        IN_CHORD_DAMAGE.set(Boolean.TRUE);
        try {
            target.invulnerableTime = 0;
            target.hurt(ctx.level.damageSources().indirectMagic(ctx.player, ctx.player), finalAmount);
        } catch (Throwable t) {
            ChordMod.LOGGER.warn("[Chord] Chord damage failed: {}", t.toString());
        } finally {
            IN_CHORD_DAMAGE.set(previous);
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
        Vec3 dir = resolveHorizontalDirection(ctx, start, ctx.preferredTarget);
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

    // 12) MYRIAD_SWORDS
    private static void executeMyriadSwords(ChainContext ctx, ChordRelicType relic, Vec3 anchor,
                                            float effScale, float dmgMult) {
        Vec3 ground = anchor;
        Vec3 arrayPos = ground.add(0.0D, 5.5D * effScale, 0.0D);
        double radius = Math.max(0.8D, ChordConfig.myriadSwordsRadius() * effScale);
        sendNodeFx(ctx, S2CChordFxPacket.FX_MYRIAD_SWORDS, ground, arrayPos, relic,
                effScale, 30, ctx.level.random.nextInt());
        playSound(ctx, ground, SoundEvents.AMETHYST_BLOCK_RESONATE, 0.55F, 1.2F);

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
        return entity != null && entity.getType().is(SEAL_IMMUNE_TAG);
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
        Vec3 dir = resolveHorizontalDirection(ctx, start, ctx.preferredTarget);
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

    // 29) SKY_FRACTURE
    private static void executeSkyFracture(ChainContext ctx, ChordRelicType relic, Vec3 anchor,
                                           float effScale, float dmgMult) {
        Vec3 start = resolveCasterChestAnchor(ctx.player);
        LivingEntity aimTarget = ctx.preferredTarget;
        if (aimTarget != null && (!aimTarget.isAlive() || aimTarget instanceof Player)) {
            aimTarget = null;
        }
        if (aimTarget == null) {
            List<LivingEntity> nearby = findTargets(ctx, ctx.player.position(),
                    Math.max(2.0D, ChordConfig.skyFractureSearchRange()));
            if (!nearby.isEmpty()) {
                aimTarget = nearby.get(0);
            }
        }
        Vec3 aimCenter;
        if (aimTarget != null) {
            aimCenter = aimTarget.getBoundingBox().getCenter();
        } else {
            aimCenter = ctx.player.getEyePosition().add(ctx.player.getLookAngle().scale(10.0D));
        }
        sendNodeFx(ctx, S2CChordFxPacket.FX_SKY_FRACTURE, start, aimCenter, relic,
                effScale, 18, ctx.level.random.nextInt());
        playSound(ctx, start, SoundEvents.AMETHYST_BLOCK_CHIME, 0.65F, 1.7F);

        final LivingEntity lockedTarget = aimTarget;
        final Vec3 aim = aimCenter;
        schedule(ctx, Math.max(0, ChordConfig.skyFractureDelayTicks()), () -> {
            if (!ctx.player.isAlive()) {
                return;
            }
            playSound(ctx, aim, SoundEvents.TRIDENT_THROW, 0.7F, 1.45F);
            playSound(ctx, aim, SoundEvents.PLAYER_ATTACK_CRIT, 0.65F, 1.3F);
            double radius = Math.max(0.4D, ChordConfig.skyFractureRadius() * effScale);
            Map<Integer, LivingEntity> collected = new LinkedHashMap<>();
            for (LivingEntity victim : findTargetsAlongSegment(ctx, start, aim, radius)) {
                collected.putIfAbsent(victim.getId(), victim);
            }
            if (lockedTarget != null && lockedTarget.isAlive()
                    && !collected.containsKey(lockedTarget.getId())) {
                collected.put(lockedTarget.getId(), lockedTarget);
            }
            List<LivingEntity> victims = new ArrayList<>(collected.values());
            float damage = ctx.baseDamage * (float) ChordConfig.skyFractureDamageMultiplier()
                    * effScale * dmgMult;
            for (LivingEntity victim : victims) {
                dealChordDamage(ctx, victim, damage);
            }
            LivingEntity primary = choosePrimaryTarget(ctx, victims);
            if (primary == null && lockedTarget != null && lockedTarget.isAlive()) {
                primary = lockedTarget;
            }
            Vec3 primaryPos = primary != null ? primary.getBoundingBox().getCenter() : aim;
            continuePrimary(ctx, relic, primaryPos, aim, ctx.scale * 0.85F, primary);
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
                continueSecondary(ctx, relic, victim.getBoundingBox().getCenter(), aim,
                        ctx.scale * 0.85F, victim, secondaryIndex);
            }
        });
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

    private static final class RunState {
        final AtomicInteger branchBudget;
        @Nullable
        final LivingEntity primaryTarget;
        final Map<Integer, Integer> hitCounts = new HashMap<>();
        final Map<Long, Long> targetNodeCooldown = new HashMap<>();
        final boolean isEcho;
        float totalHealed = 0.0F;
        int totalControlApps = 0;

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
        float nextPowerMult = 1.0F;
        float nextScaleMult = 1.0F;

        ChainContext(RunState run, List<ChordRelicType> chain, ServerPlayer player, ServerLevel level,
                     Vec3 pos, @Nullable Vec3 prevPos, float scale,
                     int inheritedColor, int inheritedDomainOrdinal,
                     float baseDamage, @Nullable LivingEntity preferredTarget, int depth, boolean isSpine,
                     float procMult, boolean alreadyBudgeted) {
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
        }
    }
}

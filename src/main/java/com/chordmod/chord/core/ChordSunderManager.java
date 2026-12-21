package com.chordmod.chord.core;

import com.chordmod.chord.config.ChordConfig;
import com.chordmod.chord.network.ChordNetwork;
import com.chordmod.chord.network.S2CChordFxPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * v0.7.0 Sunder Plume (裂翎) armor shred + independent eagle-eye vulnerability manager.
 *
 * <p>The armor shred always uses the fixed {@link #ARMOR_SHRED_UUID} transient
 * {@link AttributeModifier.Operation#MULTIPLY_TOTAL} modifier so repeated triggers never stack
 * and expiry / death / server stop always cleans up the modifier.</p>
 *
 * <p>The +20% vulnerability settlement lives in {@link LivingHurtEvent} at HIGH priority and is
 * intentionally independent of {@code ChordPipelineEngine.IN_CHORD_DAMAGE}, so both ordinary
 * player attacks and downstream Chord chain damage receive the full 20% bonus. A thread-local
 * event identity guard ensures the same event instance is amplified only once.</p>
 */
public final class ChordSunderManager {
    public static final UUID ARMOR_SHRED_UUID =
            UUID.fromString("a7c6d0f2-3b4e-5a6f-8c9d-0e1f2a3b4c5d");
    public static final String ARMOR_SHRED_NAME = "chord_sunder_armor_shred";
    public static final int MARK_FX_DURATION_TICKS = 80;

    private static final Map<Integer, MarkEntry> MARKS = new LinkedHashMap<>();
    private static final Map<Integer, VulnerabilityEntry> YOYO_VULNERABILITIES =
            new LinkedHashMap<>();
    private static final ThreadLocal<LivingHurtEvent> LAST_AMPLIFIED_EVENT = new ThreadLocal<>();
    private static long serverTick = 0L;

    private ChordSunderManager() {
    }

    // ------------------------------------------------------------------
    // Pure helpers (unit-testable)
    // ------------------------------------------------------------------

    public static double armorShredAmount() {
        return -Math.abs(ChordConfig.sunderPlumeArmorShred());
    }

    public static AttributeModifier createArmorShredModifier() {
        return new AttributeModifier(ARMOR_SHRED_UUID, ARMOR_SHRED_NAME, armorShredAmount(),
                AttributeModifier.Operation.MULTIPLY_TOTAL);
    }

    public static float amplifyVulnerableDamage(float amount, boolean marked,
                                                boolean alreadyAmplifiedThisEvent) {
        if (amount <= 0.0F || !marked || alreadyAmplifiedThisEvent) {
            return amount;
        }
        return amount * (float) ChordConfig.sunderPlumeVulnerabilityMultiplier();
    }

    public static boolean isMarkActive(long expireTick, long currentTick) {
        return expireTick > currentTick;
    }

    /**
     * Pure same-category vulnerability merge: take the higher active bonus and refresh the
     * expiry to the later tick. Used by Breaker Prism yoyos alongside Sunder Plume marks.
     */
    public static VulnerabilityResolution resolveVulnerabilityBonus(
            float existingBonus, long existingExpireTick,
            float newBonus, long newExpireTick, long currentTick) {
        float safeExisting = existingExpireTick > currentTick
                ? Math.max(0.0F, existingBonus) : 0.0F;
        long safeExistingExpire = existingExpireTick > currentTick ? existingExpireTick : 0L;
        float safeNew = Math.max(0.0F, newBonus);
        long safeNewExpire = Math.max(currentTick, newExpireTick);
        return new VulnerabilityResolution(
                Math.max(safeExisting, safeNew),
                Math.max(safeExistingExpire, safeNewExpire));
    }

    public static final class VulnerabilityResolution {
        public final float bonus;
        public final long expireTick;

        public VulnerabilityResolution(float bonus, long expireTick) {
            this.bonus = bonus;
            this.expireTick = expireTick;
        }
    }

    public static void applyYoyoVulnerability(LivingEntity target, float bonus,
                                              int durationTicks, long currentTick) {
        if (target == null || !target.isAlive() || target instanceof Player
                || durationTicks <= 0 || bonus <= 0.0F) {
            return;
        }
        VulnerabilityEntry existing = YOYO_VULNERABILITIES.get(target.getId());
        VulnerabilityResolution merged = resolveVulnerabilityBonus(
                existing == null ? 0.0F : existing.bonus,
                existing == null ? 0L : existing.expireTick,
                bonus, currentTick + durationTicks, currentTick);
        YOYO_VULNERABILITIES.put(target.getId(),
                new VulnerabilityEntry(target, merged.bonus, merged.expireTick));
    }

    public static boolean isYoyoVulnerable(int targetId, long currentTick) {
        VulnerabilityEntry entry = YOYO_VULNERABILITIES.get(targetId);
        return entry != null && entry.target != null && entry.target.isAlive()
                && isMarkActive(entry.expireTick, currentTick);
    }

    public static boolean isMarked(int targetId) {
        MarkEntry entry = MARKS.get(targetId);
        return entry != null && entry.target != null && entry.target.isAlive()
                && isMarkActive(entry.expireTick, serverTick);
    }

    // ------------------------------------------------------------------
    // Apply mark / armor shred
    // ------------------------------------------------------------------

    public static void applyMark(ServerPlayer owner, LivingEntity target, float effScale) {
        if (owner == null || target == null || !target.isAlive() || target instanceof Player
                || !(target.level() instanceof ServerLevel level)) {
            return;
        }
        int duration = Math.max(10, ChordConfig.sunderPlumeMarkDurationTicks());
        MarkEntry existing = MARKS.get(target.getId());
        if (existing != null && existing.target != null && existing.target != target) {
            removeArmorModifier(existing.target);
        }
        removeArmorModifier(target);
        AttributeInstance armor = target.getAttribute(Attributes.ARMOR);
        if (armor != null) {
            armor.addTransientModifier(createArmorShredModifier());
        }
        MARKS.put(target.getId(), new MarkEntry(target, serverTick + duration, owner.getUUID()));

        Vec3 center = target.getBoundingBox().getCenter();
        S2CChordFxPacket packet = new S2CChordFxPacket(
                S2CChordFxPacket.FX_SUNDER_PLUME_MARK,
                center.x, center.y, center.z,
                center.x, center.y, center.z,
                ChordRelicType.SUNDER_PLUME.primaryColor(),
                ChordRelicType.SUNDER_PLUME.secondaryColor(),
                (byte) ChordDomain.RADIANT.ordinal(), (byte) -1,
                effScale, MARK_FX_DURATION_TICKS, target.getId());
        ChordNetwork.sendFxNearby(level, center, packet);
    }

    @Nullable
    public static LivingEntity getMarkedTarget(int targetId) {
        MarkEntry entry = MARKS.get(targetId);
        return entry != null ? entry.target : null;
    }

    // ------------------------------------------------------------------
    // Independent +20% vulnerability and cleanup events
    // ------------------------------------------------------------------

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onLivingHurt(LivingHurtEvent event) {
        if (event == null || event.isCanceled()) {
            return;
        }
        LivingEntity target = event.getEntity();
        if (target == null) {
            return;
        }
        boolean alreadyAmplified = LAST_AMPLIFIED_EVENT.get() == event;
        MarkEntry entry = MARKS.get(target.getId());
        boolean marked = entry != null && entry.target == target && entry.target.isAlive()
                && isMarkActive(entry.expireTick, serverTick);
        float before = event.getAmount();
        VulnerabilityEntry yoyoEntry = YOYO_VULNERABILITIES.get(target.getId());
        boolean yoyoMarked = yoyoEntry != null && yoyoEntry.target == target
                && yoyoEntry.target.isAlive()
                && isMarkActive(yoyoEntry.expireTick, serverTick);
        float bonus = 0.0F;
        if (marked) {
            bonus = Math.max(bonus, (float) ChordConfig.sunderPlumeVulnerabilityBonus());
        }
        if (yoyoMarked) {
            bonus = Math.max(bonus, yoyoEntry.bonus);
        }
        float after = before;
        if (before > 0.0F && !alreadyAmplified && bonus > 0.0F) {
            after = before * (1.0F + bonus);
        }
        if (after != before) {
            event.setAmount(after);
            LAST_AMPLIFIED_EVENT.set(event);
        }
    }

    @SubscribeEvent
    public static void onLivingDeath(LivingDeathEvent event) {
        if (event != null && event.getEntity() != null && !event.getEntity().level().isClientSide) {
            cleanupTarget(event.getEntity().getId(), event.getEntity());
        }
    }

    @SubscribeEvent
    public static void onEntityLeaveLevel(EntityLeaveLevelEvent event) {
        if (event == null || event.getLevel().isClientSide()) {
            return;
        }
        Entity entity = event.getEntity();
        if (entity != null) {
            cleanupTarget(entity.getId(), entity);
        }
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        serverTick++;
        if (MARKS.isEmpty()) {
            if (!YOYO_VULNERABILITIES.isEmpty()) {
                YOYO_VULNERABILITIES.entrySet().removeIf(mapEntry -> {
                    VulnerabilityEntry entry = mapEntry.getValue();
                    return entry == null || entry.target == null || !entry.target.isAlive()
                            || entry.target.isRemoved()
                            || !isMarkActive(entry.expireTick, serverTick);
                });
            }
            return;
        }
        Iterator<Map.Entry<Integer, MarkEntry>> iterator = MARKS.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<Integer, MarkEntry> mapEntry = iterator.next();
            MarkEntry entry = mapEntry.getValue();
            if (entry == null || entry.target == null || !entry.target.isAlive()
                    || entry.target.isRemoved() || !isMarkActive(entry.expireTick, serverTick)) {
                if (entry != null && entry.target != null) {
                    removeArmorModifier(entry.target);
                }
                iterator.remove();
            }
        }
        YOYO_VULNERABILITIES.entrySet().removeIf(mapEntry -> {
            VulnerabilityEntry entry = mapEntry.getValue();
            return entry == null || entry.target == null || !entry.target.isAlive()
                    || entry.target.isRemoved()
                    || !isMarkActive(entry.expireTick, serverTick);
        });
    }

    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        clearAllMarks();
        serverTick = 0L;
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        clearAllMarks();
        serverTick = 0L;
    }

    private static void cleanupTarget(int entityId, @Nullable Entity target) {
        MarkEntry existing = MARKS.get(entityId);
        if (existing != null && (target == null || existing.target == target)) {
            MARKS.remove(entityId);
            if (existing.target != null) {
                removeArmorModifier(existing.target);
            }
        } else if (existing == null && target instanceof LivingEntity living) {
            removeArmorModifier(living);
        }
        VulnerabilityEntry yoyoEntry = YOYO_VULNERABILITIES.get(entityId);
        if (yoyoEntry != null && (target == null || yoyoEntry.target == target)) {
            YOYO_VULNERABILITIES.remove(entityId);
        }
    }

    private static void clearAllMarks() {
        List<MarkEntry> snapshot = new ArrayList<>(MARKS.values());
        for (MarkEntry entry : snapshot) {
            if (entry != null && entry.target != null) {
                removeArmorModifier(entry.target);
            }
        }
        MARKS.clear();
        YOYO_VULNERABILITIES.clear();
        LAST_AMPLIFIED_EVENT.remove();
    }

    private static void removeArmorModifier(LivingEntity target) {
        if (target == null) {
            return;
        }
        try {
            AttributeInstance armor = target.getAttribute(Attributes.ARMOR);
            if (armor != null && armor.getModifier(ARMOR_SHRED_UUID) != null) {
                armor.removeModifier(ARMOR_SHRED_UUID);
            }
        } catch (Throwable ignored) {
            // Target may already be removed during chunk unload; nothing else to clean.
        }
    }

    private static final class MarkEntry {
        final LivingEntity target;
        final long expireTick;
        final UUID ownerId;

        MarkEntry(LivingEntity target, long expireTick, UUID ownerId) {
            this.target = target;
            this.expireTick = expireTick;
            this.ownerId = ownerId;
        }
    }

    private static final class VulnerabilityEntry {
        final LivingEntity target;
        final float bonus;
        final long expireTick;

        VulnerabilityEntry(LivingEntity target, float bonus, long expireTick) {
            this.target = target;
            this.bonus = bonus;
            this.expireTick = expireTick;
        }
    }
}

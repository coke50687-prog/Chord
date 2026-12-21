package com.chordmod.chord.core;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.util.RandomSource;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.Level;

/**
 * v0.7.0 fallback revenant servant entity ({@code chord:revenant}).
 *
 * <p>Zero-Mixin extension of vanilla {@link Zombie}: does not burn in sunlight, never drops
 * equipment or loot, grants no experience and is never persisted. Synched {@link #SCALE} and
 * {@link #TIER} allow the client renderer (registered later by the client owner) to scale the
 * body (0.85..1.65) and draw the three-tier soul ring.</p>
 */
public class ChordRevenantEntity extends Zombie {
    public static final EntityDataAccessor<Float> SCALE =
            SynchedEntityData.defineId(ChordRevenantEntity.class, EntityDataSerializers.FLOAT);
    public static final EntityDataAccessor<Integer> TIER =
            SynchedEntityData.defineId(ChordRevenantEntity.class, EntityDataSerializers.INT);

    public ChordRevenantEntity(EntityType<? extends Zombie> type, Level level) {
        super(type, level);
        this.setCanPickUpLoot(false);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        this.entityData.define(SCALE, 1.0F);
        this.entityData.define(TIER, 0);
    }

    public float getRevenantScale() {
        return this.entityData.get(SCALE);
    }

    public void setRevenantScale(float scale) {
        this.entityData.set(SCALE, Math.max(0.85F, Math.min(1.65F, scale)));
    }

    public int getRevenantTier() {
        return this.entityData.get(TIER);
    }

    public void setRevenantTier(int tier) {
        this.entityData.set(TIER, Math.max(0, Math.min(2, tier)));
    }

    @Override
    protected boolean isSunSensitive() {
        return false;
    }

    @Override
    public boolean removeWhenFarAway(double distanceToClosestPlayer) {
        return true;
    }

    @Override
    public int getExperienceReward() {
        return 0;
    }

    @Override
    protected boolean shouldDropLoot() {
        return false;
    }

    @Override
    protected void dropCustomDeathLoot(DamageSource source, int looting, boolean recentlyHit) {
        // Revenant servants never drop equipment or loot.
    }

    @Override
    protected void populateDefaultEquipmentSlots(RandomSource random, DifficultyInstance difficulty) {
        // Revenant servants never spawn with equipment.
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putFloat("chord_revenant_scale", getRevenantScale());
        tag.putInt("chord_revenant_tier", getRevenantTier());
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("chord_revenant_scale")) {
            setRevenantScale(tag.getFloat("chord_revenant_scale"));
        }
        if (tag.contains("chord_revenant_tier")) {
            setRevenantTier(tag.getInt("chord_revenant_tier"));
        }
    }
}

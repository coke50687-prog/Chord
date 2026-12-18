package com.chordmod.chord.config;

import com.chordmod.chord.core.ChordRelicType;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.config.ModConfig;

import javax.annotation.Nullable;
import java.util.EnumMap;
import java.util.Map;

/**
 * Forge config definitions and safe static accessors for Chord.
 *
 * <p>Two TOML files are registered: {@code config/chord-common.toml} (server-side
 * pipeline, overdrive and relic tuning) and {@code config/chord-client.toml}
 * (client-side visual/HUD options). Every getter falls back to the v0.2.0 default
 * when the spec has not been loaded yet, so callers never see an
 * {@link IllegalStateException}.</p>
 */
public final class ChordConfig {
    public static final ForgeConfigSpec COMMON_SPEC;
    public static final ForgeConfigSpec CLIENT_SPEC;

    private static final Common COMMON;
    private static final Client CLIENT;

    static {
        ForgeConfigSpec.Builder commonBuilder = new ForgeConfigSpec.Builder();
        COMMON = new Common(commonBuilder);
        COMMON_SPEC = commonBuilder.build();

        ForgeConfigSpec.Builder clientBuilder = new ForgeConfigSpec.Builder();
        CLIENT = new Client(clientBuilder);
        CLIENT_SPEC = clientBuilder.build();
    }

    private ChordConfig() {
    }

    /**
     * Registers both Forge config specs. Must be called during mod construction.
     */
    public static void register() {
        ModLoadingContext context = ModLoadingContext.get();
        context.registerConfig(ModConfig.Type.COMMON, COMMON_SPEC, "chord-common.toml");
        context.registerConfig(ModConfig.Type.CLIENT, CLIENT_SPEC, "chord-client.toml");
    }

    // ---------------------------------------------------------------------
    // [pipeline]
    // ---------------------------------------------------------------------

    public static int cooldownTicks() {
        return getInt(COMMON.cooldownTicks, 24);
    }

    public static int overdriveCooldownTicks() {
        return getInt(COMMON.overdriveCooldownTicks, 4);
    }

    public static int branchBudget() {
        return getInt(COMMON.branchBudget, 12);
    }

    public static int overdriveBranchBudget() {
        return getInt(COMMON.overdriveBranchBudget, 24);
    }

    public static int echoBudget() {
        return getInt(COMMON.echoBudget, 8);
    }

    public static int maxTasksPerPlayerPerTick() {
        return getInt(COMMON.maxTasksPerPlayerPerTick, 24);
    }

    public static double globalDamageMultiplier() {
        return getDouble(COMMON.globalDamageMultiplier, 1.0D);
    }

    public static double minBaseDamage() {
        return getDouble(COMMON.minBaseDamage, 4.0D);
    }

    public static double maxBaseDamage() {
        return getDouble(COMMON.maxBaseDamage, 60.0D);
    }

    public static double sameDomainScaleBonus() {
        return getDouble(COMMON.sameDomainScaleBonus, 1.15D);
    }

    public static double sameDomainDamageBonus() {
        return getDouble(COMMON.sameDomainDamageBonus, 1.20D);
    }

    public static double repeatHitDecay() {
        return getDouble(COMMON.repeatHitDecay, 0.85D);
    }

    public static double repeatHitFloor() {
        return getDouble(COMMON.repeatHitFloor, 0.50D);
    }

    public static double soundVolumeMultiplier() {
        return getDouble(COMMON.soundVolumeMultiplier, 1.0D);
    }

    public static boolean allowTargetDummies() {
        return getBoolean(COMMON.allowTargetDummies, true);
    }

    public static double maxHealPerRun() {
        return getDouble(COMMON.maxHealPerRun, 10.0D);
    }

    public static int maxControlAppsPerRun() {
        return getInt(COMMON.maxControlAppsPerRun, 8);
    }

    public static int procMaxSecondaryBranches() {
        return getInt(COMMON.procMaxSecondaryBranches, 3);
    }

    public static double procSecondaryFactor() {
        return getDouble(COMMON.procSecondaryFactor, 0.45D);
    }

    public static double procMinThreshold() {
        return getDouble(COMMON.procMinThreshold, 0.08D);
    }

    public static int procTargetCooldownTicks() {
        return getInt(COMMON.procTargetCooldownTicks, 4);
    }

    // ---------------------------------------------------------------------
    // [overdrive]
    // ---------------------------------------------------------------------

    public static int maxCharge() {
        return getInt(COMMON.maxCharge, 100);
    }

    public static int chargePerActiveHit() {
        return getInt(COMMON.chargePerActiveHit, 25);
    }

    public static int durationTicks() {
        return getInt(COMMON.durationTicks, 100);
    }

    // ---------------------------------------------------------------------
    // [loot]
    // ---------------------------------------------------------------------

    public static boolean enableChestLoot() {
        return getBoolean(COMMON.enableChestLoot, true);
    }

    public static double chestLootChance() {
        return getDouble(COMMON.chestLootChance, 0.18D);
    }

    // ---------------------------------------------------------------------
    // [relics.enabled]
    // ---------------------------------------------------------------------

    public static boolean isRelicEnabled(@Nullable ChordRelicType type) {
        if (type == null) {
            return false;
        }
        return getBoolean(COMMON.relicEnabled.get(type), true);
    }

    // ---------------------------------------------------------------------
    // [relics.tuning]
    // ---------------------------------------------------------------------

    public static double starfallDamageMultiplier() {
        return getDouble(COMMON.starfallDamageMultiplier, 0.72D);
    }

    public static double starfallRadius() {
        return getDouble(COMMON.starfallRadius, 2.6D);
    }

    public static double spiritSeedHealRatio() {
        return getDouble(COMMON.spiritSeedHealRatio, 0.05D);
    }

    public static double spiritSeedHealRadius() {
        return getDouble(COMMON.spiritSeedHealRadius, 4.8D);
    }

    public static double spiritSeedCrownHeight() {
        return getDouble(COMMON.spiritSeedCrownHeight, 2.25D);
    }

    public static double prismDamageMultiplier() {
        return getDouble(COMMON.prismDamageMultiplier, 0.42D);
    }

    public static double prismRange() {
        return getDouble(COMMON.prismRange, 10.0D);
    }

    public static double bitFunnelDamageMultiplier() {
        return getDouble(COMMON.bitFunnelDamageMultiplier, 0.45D);
    }

    public static double bitFunnelRange() {
        return getDouble(COMMON.bitFunnelRange, 12.0D);
    }

    public static int metronomeIntervalTicks() {
        return getInt(COMMON.metronomeIntervalTicks, 70);
    }

    public static double metronomeScanRadius() {
        return getDouble(COMMON.metronomeScanRadius, 14.0D);
    }

    public static double metronomeNextPowerMult() {
        return getDouble(COMMON.metronomeNextPowerMult, 1.35D);
    }

    public static double metronomeNextScaleMult() {
        return getDouble(COMMON.metronomeNextScaleMult, 1.15D);
    }

    public static int hourglassEchoDelayTicks() {
        return getInt(COMMON.hourglassEchoDelayTicks, 30);
    }

    public static double singularityPullRadius() {
        return getDouble(COMMON.singularityPullRadius, 6.5D);
    }

    public static double singularityMaxPullAccel() {
        return getDouble(COMMON.singularityMaxPullAccel, 0.24D);
    }

    public static double singularityMaxPullSpeed() {
        return getDouble(COMMON.singularityMaxPullSpeed, 0.45D);
    }

    public static double singularityDamageMultiplier() {
        return getDouble(COMMON.singularityDamageMultiplier, 0.65D);
    }

    public static double dandelionDamageMultiplier() {
        return getDouble(COMMON.dandelionDamageMultiplier, 0.42D);
    }

    public static double dandelionHealAmount() {
        return getDouble(COMMON.dandelionHealAmount, 1.0D);
    }

    public static double frostDamageMultiplier() {
        return getDouble(COMMON.frostDamageMultiplier, 0.58D);
    }

    public static int frostSlowTicks() {
        return getInt(COMMON.frostSlowTicks, 60);
    }

    public static double frostRadius() {
        return getDouble(COMMON.frostRadius, 3.8D);
    }

    public static double teslaDamageMultiplier() {
        return getDouble(COMMON.teslaDamageMultiplier, 0.44D);
    }

    public static int teslaMaxSegments() {
        return getInt(COMMON.teslaMaxSegments, 4);
    }

    public static double teslaJumpRange() {
        return getDouble(COMMON.teslaJumpRange, 9.0D);
    }

    public static double inkSlashDamageMultiplier() {
        return getDouble(COMMON.inkSlashDamageMultiplier, 0.85D);
    }

    public static double inkSlashRange() {
        return getDouble(COMMON.inkSlashRange, 13.0D);
    }

    public static double inkSlashRadius() {
        return getDouble(COMMON.inkSlashRadius, 1.6D);
    }

    public static double myriadSwordsDamageMultiplier() {
        return getDouble(COMMON.myriadSwordsDamageMultiplier, 0.38D);
    }

    public static double myriadSwordsRadius() {
        return getDouble(COMMON.myriadSwordsRadius, 4.0D);
    }

    public static int taijiDurationTicks() {
        return getInt(COMMON.taijiDurationTicks, 60);
    }

    public static double taijiRadius() {
        return getDouble(COMMON.taijiRadius, 4.2D);
    }

    public static double taijiDamageMultiplier() {
        return getDouble(COMMON.taijiDamageMultiplier, 0.42D);
    }

    public static double taijiHealAmount() {
        return getDouble(COMMON.taijiHealAmount, 2.0D);
    }

    public static int taijiSlowTicks() {
        return getInt(COMMON.taijiSlowTicks, 40);
    }

    public static int divineAvatarDurationTicks() {
        return getInt(COMMON.divineAvatarDurationTicks, 100);
    }

    public static double divineAvatarCleaveDamageMultiplier() {
        return getDouble(COMMON.divineAvatarCleaveDamageMultiplier, 0.80D);
    }

    public static double divineAvatarCleaveRadius() {
        return getDouble(COMMON.divineAvatarCleaveRadius, 3.2D);
    }

    public static int divineAvatarCleaveCooldownTicks() {
        return getInt(COMMON.divineAvatarCleaveCooldownTicks, 8);
    }

    public static double divineAvatarShockwaveDamageMultiplier() {
        return getDouble(COMMON.divineAvatarShockwaveDamageMultiplier, 0.50D);
    }

    public static double divineAvatarShockwaveRadius() {
        return getDouble(COMMON.divineAvatarShockwaveRadius, 3.5D);
    }

    public static double dimensionCutDamageMultiplier() {
        return getDouble(COMMON.dimensionCutDamageMultiplier, 1.15D);
    }

    public static double dimensionCutRadius() {
        return getDouble(COMMON.dimensionCutRadius, 3.6D);
    }

    public static int dimensionCutDelayTicks() {
        return getInt(COMMON.dimensionCutDelayTicks, 9);
    }

    public static double expandingRingDamageMultiplier() {
        return getDouble(COMMON.expandingRingDamageMultiplier, 0.42D);
    }

    public static double expandingRingRange() {
        return getDouble(COMMON.expandingRingRange, 8.5D);
    }

    public static double expandingRingMaxRadius() {
        return getDouble(COMMON.expandingRingMaxRadius, 3.4D);
    }

    public static int expandingRingDurationTicks() {
        return getInt(COMMON.expandingRingDurationTicks, 30);
    }

    public static double burstOrbDamageMultiplier() {
        return getDouble(COMMON.burstOrbDamageMultiplier, 0.75D);
    }

    public static double burstOrbRadius() {
        return getDouble(COMMON.burstOrbRadius, 3.0D);
    }

    public static double burstOrbDropletDamageMultiplier() {
        return getDouble(COMMON.burstOrbDropletDamageMultiplier, 0.35D);
    }

    public static double burstOrbDropletRadius() {
        return getDouble(COMMON.burstOrbDropletRadius, 1.8D);
    }

    public static int burstOrbDropletCount() {
        return getInt(COMMON.burstOrbDropletCount, 5);
    }

    public static double burstOrbDropletMinDistance() {
        return getDouble(COMMON.burstOrbDropletMinDistance, 2.5D);
    }

    public static double burstOrbDropletMaxDistance() {
        return getDouble(COMMON.burstOrbDropletMaxDistance, 4.5D);
    }

    public static int goldenBellDurationTicks() {
        return getInt(COMMON.goldenBellDurationTicks, 30);
    }

    public static int goldenBellCooldownTicks() {
        return getInt(COMMON.goldenBellCooldownTicks, 160);
    }

    public static double goldenBellDamageReduction() {
        return getDouble(COMMON.goldenBellDamageReduction, 0.35D);
    }

    public static double sealTalismanDamageMultiplier() {
        return getDouble(COMMON.sealTalismanDamageMultiplier, 0.85D);
    }

    public static double sealTalismanRadius() {
        return getDouble(COMMON.sealTalismanRadius, 3.2D);
    }

    public static int sealTalismanBindTicks() {
        return getInt(COMMON.sealTalismanBindTicks, 30);
    }

    public static int sealTalismanImmunityTicks() {
        return getInt(COMMON.sealTalismanImmunityTicks, 80);
    }

    public static double heavenlyTribulationDamageMultiplier() {
        return getDouble(COMMON.heavenlyTribulationDamageMultiplier, 1.20D);
    }

    public static double heavenlyTribulationRadius() {
        return getDouble(COMMON.heavenlyTribulationRadius, 3.8D);
    }

    public static double supernovaDamageMultiplier() {
        return getDouble(COMMON.supernovaDamageMultiplier, 1.10D);
    }

    public static double supernovaRadius() {
        return getDouble(COMMON.supernovaRadius, 5.2D);
    }

    public static double crescentBladeDamageMultiplier() {
        return getDouble(COMMON.crescentBladeDamageMultiplier, 0.85D);
    }

    public static double crescentBladeRange() {
        return getDouble(COMMON.crescentBladeRange, 13.0D);
    }

    public static double crescentBladeWidth() {
        return getDouble(COMMON.crescentBladeWidth, 2.0D);
    }

    public static double cycloneDiscDamageMultiplier() {
        return getDouble(COMMON.cycloneDiscDamageMultiplier, 0.55D);
    }

    public static double cycloneDiscRadius() {
        return getDouble(COMMON.cycloneDiscRadius, 1.8D);
    }

    public static int cycloneDiscMaxHops() {
        return getInt(COMMON.cycloneDiscMaxHops, 4);
    }

    public static double cycloneDiscTargetRange() {
        return getDouble(COMMON.cycloneDiscTargetRange, 8.0D);
    }

    public static double crimsonBlossomLanceDamageMultiplier() {
        return getDouble(COMMON.crimsonBlossomLanceDamageMultiplier, 0.90D);
    }

    public static double crimsonBlossomPetalDamageMultiplier() {
        return getDouble(COMMON.crimsonBlossomPetalDamageMultiplier, 0.30D);
    }

    public static double crimsonBlossomRadius() {
        return getDouble(COMMON.crimsonBlossomRadius, 5.0D);
    }

    public static double judgmentSwordDamageMultiplier() {
        return getDouble(COMMON.judgmentSwordDamageMultiplier, 1.30D);
    }

    public static double judgmentSwordRadius() {
        return getDouble(COMMON.judgmentSwordRadius, 4.4D);
    }

    public static double judgmentSwordCrossLength() {
        return getDouble(COMMON.judgmentSwordCrossLength, 10.0D);
    }

    public static double judgmentSwordCrossWidth() {
        return getDouble(COMMON.judgmentSwordCrossWidth, 1.8D);
    }

    // ---------------------------------------------------------------------
    // v0.5.0 relics tuning
    // ---------------------------------------------------------------------

    public static int auroraVortexDurationTicks() {
        return getInt(COMMON.auroraVortexDurationTicks, 44);
    }

    public static double auroraVortexRadius() {
        return getDouble(COMMON.auroraVortexRadius, 4.8D);
    }

    public static double auroraVortexDamageMultiplier() {
        return getDouble(COMMON.auroraVortexDamageMultiplier, 0.52D);
    }

    public static int astralOrbitDurationTicks() {
        return getInt(COMMON.astralOrbitDurationTicks, 52);
    }

    public static double astralOrbitRadius() {
        return getDouble(COMMON.astralOrbitRadius, 3.2D);
    }

    public static double astralOrbitDamageMultiplier() {
        return getDouble(COMMON.astralOrbitDamageMultiplier, 0.50D);
    }

    public static double crossBeamRange() {
        return getDouble(COMMON.crossBeamRange, 14.0D);
    }

    public static double crossBeamWidth() {
        return getDouble(COMMON.crossBeamWidth, 1.65D);
    }

    public static double crossBeamDamageMultiplier() {
        return getDouble(COMMON.crossBeamDamageMultiplier, 0.95D);
    }

    public static double holyPillarRadius() {
        return getDouble(COMMON.holyPillarRadius, 3.4D);
    }

    public static double holyPillarDamageMultiplier() {
        return getDouble(COMMON.holyPillarDamageMultiplier, 1.18D);
    }

    public static double skyFractureDamageMultiplier() {
        return getDouble(COMMON.skyFractureDamageMultiplier, 0.58D);
    }

    public static double skyFractureRadius() {
        return getDouble(COMMON.skyFractureRadius, 2.6D);
    }

    public static int skyFractureDelayTicks() {
        return getInt(COMMON.skyFractureDelayTicks, 6);
    }

    public static double skyFractureSearchRange() {
        return getDouble(COMMON.skyFractureSearchRange, 16.0D);
    }

    public static double etherealBladesDamageMultiplier() {
        return getDouble(COMMON.etherealBladesDamageMultiplier, 0.42D);
    }

    public static double etherealBladesRange() {
        return getDouble(COMMON.etherealBladesRange, 12.0D);
    }

    public static int etherealBladesHitDelayTicks() {
        return getInt(COMMON.etherealBladesHitDelayTicks, 7);
    }

    // ---------------------------------------------------------------------
    // [visuals] & [hud] (client)
    // ---------------------------------------------------------------------

    public static boolean clientEnableFx() {
        return getBoolean(CLIENT.enableFx, true);
    }

    public static int clientMaxActiveFx() {
        return getInt(CLIENT.maxActiveFx, 160);
    }

    public static boolean clientEnableFxCoalescing() {
        return getBoolean(CLIENT.enableFxCoalescing, true);
    }

    public static double clientFxOpacityMultiplier() {
        return getDouble(CLIENT.fxOpacityMultiplier, 1.0D);
    }

    public static boolean clientHudEnabled() {
        return getBoolean(CLIENT.hudEnabled, true);
    }

    public static int clientHudOffsetX() {
        return getInt(CLIENT.hudOffsetX, 0);
    }

    public static int clientHudOffsetY() {
        return getInt(CLIENT.hudOffsetY, 0);
    }

    // ---------------------------------------------------------------------
    // Safe value readers
    // ---------------------------------------------------------------------

    private static int getInt(ForgeConfigSpec.IntValue value, int fallback) {
        if (value == null) {
            return fallback;
        }
        try {
            Integer loaded = value.get();
            return loaded != null ? loaded : fallback;
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    private static double getDouble(ForgeConfigSpec.DoubleValue value, double fallback) {
        if (value == null) {
            return fallback;
        }
        try {
            Double loaded = value.get();
            return loaded != null && Double.isFinite(loaded) ? loaded : fallback;
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    private static boolean getBoolean(ForgeConfigSpec.BooleanValue value, boolean fallback) {
        if (value == null) {
            return fallback;
        }
        try {
            Boolean loaded = value.get();
            return loaded != null ? loaded : fallback;
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    private static final class Common {
        final ForgeConfigSpec.IntValue cooldownTicks;
        final ForgeConfigSpec.IntValue overdriveCooldownTicks;
        final ForgeConfigSpec.IntValue branchBudget;
        final ForgeConfigSpec.IntValue overdriveBranchBudget;
        final ForgeConfigSpec.IntValue echoBudget;
        final ForgeConfigSpec.IntValue maxTasksPerPlayerPerTick;
        final ForgeConfigSpec.DoubleValue globalDamageMultiplier;
        final ForgeConfigSpec.DoubleValue minBaseDamage;
        final ForgeConfigSpec.DoubleValue maxBaseDamage;
        final ForgeConfigSpec.DoubleValue sameDomainScaleBonus;
        final ForgeConfigSpec.DoubleValue sameDomainDamageBonus;
        final ForgeConfigSpec.DoubleValue repeatHitDecay;
        final ForgeConfigSpec.DoubleValue repeatHitFloor;
        final ForgeConfigSpec.DoubleValue soundVolumeMultiplier;
        final ForgeConfigSpec.BooleanValue allowTargetDummies;
        final ForgeConfigSpec.DoubleValue maxHealPerRun;
        final ForgeConfigSpec.IntValue maxControlAppsPerRun;
        final ForgeConfigSpec.IntValue procMaxSecondaryBranches;
        final ForgeConfigSpec.DoubleValue procSecondaryFactor;
        final ForgeConfigSpec.DoubleValue procMinThreshold;
        final ForgeConfigSpec.IntValue procTargetCooldownTicks;

        final ForgeConfigSpec.IntValue maxCharge;
        final ForgeConfigSpec.IntValue chargePerActiveHit;
        final ForgeConfigSpec.IntValue durationTicks;

        final ForgeConfigSpec.BooleanValue enableChestLoot;
        final ForgeConfigSpec.DoubleValue chestLootChance;

        final Map<ChordRelicType, ForgeConfigSpec.BooleanValue> relicEnabled =
                new EnumMap<>(ChordRelicType.class);

        final ForgeConfigSpec.DoubleValue starfallDamageMultiplier;
        final ForgeConfigSpec.DoubleValue starfallRadius;

        final ForgeConfigSpec.DoubleValue spiritSeedHealRatio;
        final ForgeConfigSpec.DoubleValue spiritSeedHealRadius;
        final ForgeConfigSpec.DoubleValue spiritSeedCrownHeight;

        final ForgeConfigSpec.DoubleValue prismDamageMultiplier;
        final ForgeConfigSpec.DoubleValue prismRange;

        final ForgeConfigSpec.DoubleValue bitFunnelDamageMultiplier;
        final ForgeConfigSpec.DoubleValue bitFunnelRange;

        final ForgeConfigSpec.IntValue metronomeIntervalTicks;
        final ForgeConfigSpec.DoubleValue metronomeScanRadius;
        final ForgeConfigSpec.DoubleValue metronomeNextPowerMult;
        final ForgeConfigSpec.DoubleValue metronomeNextScaleMult;

        final ForgeConfigSpec.IntValue hourglassEchoDelayTicks;

        final ForgeConfigSpec.DoubleValue singularityPullRadius;
        final ForgeConfigSpec.DoubleValue singularityMaxPullAccel;
        final ForgeConfigSpec.DoubleValue singularityMaxPullSpeed;
        final ForgeConfigSpec.DoubleValue singularityDamageMultiplier;

        final ForgeConfigSpec.DoubleValue dandelionDamageMultiplier;
        final ForgeConfigSpec.DoubleValue dandelionHealAmount;

        final ForgeConfigSpec.DoubleValue frostDamageMultiplier;
        final ForgeConfigSpec.IntValue frostSlowTicks;
        final ForgeConfigSpec.DoubleValue frostRadius;

        final ForgeConfigSpec.DoubleValue teslaDamageMultiplier;
        final ForgeConfigSpec.IntValue teslaMaxSegments;
        final ForgeConfigSpec.DoubleValue teslaJumpRange;

        final ForgeConfigSpec.DoubleValue inkSlashDamageMultiplier;
        final ForgeConfigSpec.DoubleValue inkSlashRange;
        final ForgeConfigSpec.DoubleValue inkSlashRadius;

        final ForgeConfigSpec.DoubleValue myriadSwordsDamageMultiplier;
        final ForgeConfigSpec.DoubleValue myriadSwordsRadius;

        final ForgeConfigSpec.IntValue taijiDurationTicks;
        final ForgeConfigSpec.DoubleValue taijiRadius;
        final ForgeConfigSpec.DoubleValue taijiDamageMultiplier;
        final ForgeConfigSpec.DoubleValue taijiHealAmount;
        final ForgeConfigSpec.IntValue taijiSlowTicks;

        final ForgeConfigSpec.IntValue divineAvatarDurationTicks;
        final ForgeConfigSpec.DoubleValue divineAvatarCleaveDamageMultiplier;
        final ForgeConfigSpec.DoubleValue divineAvatarCleaveRadius;
        final ForgeConfigSpec.IntValue divineAvatarCleaveCooldownTicks;
        final ForgeConfigSpec.DoubleValue divineAvatarShockwaveDamageMultiplier;
        final ForgeConfigSpec.DoubleValue divineAvatarShockwaveRadius;

        final ForgeConfigSpec.DoubleValue dimensionCutDamageMultiplier;
        final ForgeConfigSpec.DoubleValue dimensionCutRadius;
        final ForgeConfigSpec.IntValue dimensionCutDelayTicks;

        final ForgeConfigSpec.DoubleValue expandingRingDamageMultiplier;
        final ForgeConfigSpec.DoubleValue expandingRingRange;
        final ForgeConfigSpec.DoubleValue expandingRingMaxRadius;
        final ForgeConfigSpec.IntValue expandingRingDurationTicks;

        final ForgeConfigSpec.DoubleValue burstOrbDamageMultiplier;
        final ForgeConfigSpec.DoubleValue burstOrbRadius;
        final ForgeConfigSpec.DoubleValue burstOrbDropletDamageMultiplier;
        final ForgeConfigSpec.DoubleValue burstOrbDropletRadius;
        final ForgeConfigSpec.IntValue burstOrbDropletCount;
        final ForgeConfigSpec.DoubleValue burstOrbDropletMinDistance;
        final ForgeConfigSpec.DoubleValue burstOrbDropletMaxDistance;

        final ForgeConfigSpec.IntValue goldenBellDurationTicks;
        final ForgeConfigSpec.IntValue goldenBellCooldownTicks;
        final ForgeConfigSpec.DoubleValue goldenBellDamageReduction;

        final ForgeConfigSpec.DoubleValue sealTalismanDamageMultiplier;
        final ForgeConfigSpec.DoubleValue sealTalismanRadius;
        final ForgeConfigSpec.IntValue sealTalismanBindTicks;
        final ForgeConfigSpec.IntValue sealTalismanImmunityTicks;

        final ForgeConfigSpec.DoubleValue heavenlyTribulationDamageMultiplier;
        final ForgeConfigSpec.DoubleValue heavenlyTribulationRadius;

        final ForgeConfigSpec.DoubleValue supernovaDamageMultiplier;
        final ForgeConfigSpec.DoubleValue supernovaRadius;

        final ForgeConfigSpec.DoubleValue crescentBladeDamageMultiplier;
        final ForgeConfigSpec.DoubleValue crescentBladeRange;
        final ForgeConfigSpec.DoubleValue crescentBladeWidth;

        final ForgeConfigSpec.DoubleValue cycloneDiscDamageMultiplier;
        final ForgeConfigSpec.DoubleValue cycloneDiscRadius;
        final ForgeConfigSpec.IntValue cycloneDiscMaxHops;
        final ForgeConfigSpec.DoubleValue cycloneDiscTargetRange;

        final ForgeConfigSpec.DoubleValue crimsonBlossomLanceDamageMultiplier;
        final ForgeConfigSpec.DoubleValue crimsonBlossomPetalDamageMultiplier;
        final ForgeConfigSpec.DoubleValue crimsonBlossomRadius;

        final ForgeConfigSpec.DoubleValue judgmentSwordDamageMultiplier;
        final ForgeConfigSpec.DoubleValue judgmentSwordRadius;
        final ForgeConfigSpec.DoubleValue judgmentSwordCrossLength;
        final ForgeConfigSpec.DoubleValue judgmentSwordCrossWidth;

        final ForgeConfigSpec.IntValue auroraVortexDurationTicks;
        final ForgeConfigSpec.DoubleValue auroraVortexRadius;
        final ForgeConfigSpec.DoubleValue auroraVortexDamageMultiplier;

        final ForgeConfigSpec.IntValue astralOrbitDurationTicks;
        final ForgeConfigSpec.DoubleValue astralOrbitRadius;
        final ForgeConfigSpec.DoubleValue astralOrbitDamageMultiplier;

        final ForgeConfigSpec.DoubleValue crossBeamRange;
        final ForgeConfigSpec.DoubleValue crossBeamWidth;
        final ForgeConfigSpec.DoubleValue crossBeamDamageMultiplier;

        final ForgeConfigSpec.DoubleValue holyPillarRadius;
        final ForgeConfigSpec.DoubleValue holyPillarDamageMultiplier;

        final ForgeConfigSpec.DoubleValue skyFractureDamageMultiplier;
        final ForgeConfigSpec.DoubleValue skyFractureRadius;
        final ForgeConfigSpec.IntValue skyFractureDelayTicks;
        final ForgeConfigSpec.DoubleValue skyFractureSearchRange;

        final ForgeConfigSpec.DoubleValue etherealBladesDamageMultiplier;
        final ForgeConfigSpec.DoubleValue etherealBladesRange;
        final ForgeConfigSpec.IntValue etherealBladesHitDelayTicks;

        Common(ForgeConfigSpec.Builder builder) {
            builder.comment("Server-side pipeline and relic tuning for Chord.").push("pipeline");
            cooldownTicks = builder
                    .comment("Normal main trigger cooldown in ticks.")
                    .defineInRange("cooldownTicks", 24, 1, 200);
            overdriveCooldownTicks = builder
                    .comment("Main trigger cooldown during Full-Chord Overdrive in ticks.")
                    .defineInRange("overdriveCooldownTicks", 4, 1, 40);
            branchBudget = builder
                    .comment("Shared non-spine branch execution budget per trigger.")
                    .defineInRange("branchBudget", 12, 0, 128);
            overdriveBranchBudget = builder
                    .comment("Shared branch budget during Overdrive.")
                    .defineInRange("overdriveBranchBudget", 24, 0, 256);
            echoBudget = builder
                    .comment("Independent branch budget reserved for Hourglass echoes.")
                    .defineInRange("echoBudget", 8, 0, 64);
            maxTasksPerPlayerPerTick = builder
                    .comment("Fair scheduling cap per player per server tick.")
                    .defineInRange("maxTasksPerPlayerPerTick", 24, 4, 128);
            globalDamageMultiplier = builder
                    .comment("Master damage multiplier for all Chord effects.")
                    .defineInRange("globalDamageMultiplier", 1.0D, 0.05D, 10.0D);
            minBaseDamage = builder
                    .comment("Minimum adaptive base damage floor.")
                    .defineInRange("minBaseDamage", 4.0D, 1.0D, 100.0D);
            maxBaseDamage = builder
                    .comment("Maximum adaptive base damage cap.")
                    .defineInRange("maxBaseDamage", 60.0D, 4.0D, 1000.0D);
            sameDomainScaleBonus = builder
                    .comment("Scale multiplier for adjacent same-domain resonance.")
                    .defineInRange("sameDomainScaleBonus", 1.15D, 1.0D, 2.0D);
            sameDomainDamageBonus = builder
                    .comment("Damage multiplier for adjacent same-domain resonance.")
                    .defineInRange("sameDomainDamageBonus", 1.20D, 1.0D, 3.0D);
            repeatHitDecay = builder
                    .comment("Within-chain decay factor for repeated hits on the same target.")
                    .defineInRange("repeatHitDecay", 0.85D, 0.2D, 1.0D);
            repeatHitFloor = builder
                    .comment("Minimum damage multiplier floor for repeated hits.")
                    .defineInRange("repeatHitFloor", 0.50D, 0.1D, 1.0D);
            soundVolumeMultiplier = builder
                    .comment("Global volume multiplier for Chord sound effects (0 mutes).")
                    .defineInRange("soundVolumeMultiplier", 1.0D, 0.0D, 2.0D);
            allowTargetDummies = builder
                    .comment("Automatically treat mod target dummies as valid Chord targets.")
                    .define("allowTargetDummies", true);
            maxHealPerRun = builder
                    .comment("Maximum total healing a single Chord run may restore across all pulses.")
                    .defineInRange("maxHealPerRun", 10.0D, 0.0D, 100.0D);
            maxControlAppsPerRun = builder
                    .comment("Maximum total control effect applications a single Chord run may apply.")
                    .defineInRange("maxControlAppsPerRun", 8, 0, 64);
            procMaxSecondaryBranches = builder
                    .comment("Maximum number of secondary proc branches per node.")
                    .defineInRange("procMaxSecondaryBranches", 3, 0, 12);
            procSecondaryFactor = builder
                    .comment("Proc-scale multiplier applied to each secondary branch before branch-index decay.")
                    .defineInRange("procSecondaryFactor", 0.45D, 0.05D, 1.0D);
            procMinThreshold = builder
                    .comment("Secondary branches below this proc scale are discarded.")
                    .defineInRange("procMinThreshold", 0.08D, 0.0D, 1.0D);
            procTargetCooldownTicks = builder
                    .comment("Same-run, same-node, same-target secondary branch cooldown in ticks.")
                    .defineInRange("procTargetCooldownTicks", 4, 0, 40);
            builder.pop();

            builder.comment("Full-Chord Overdrive tuning.").push("overdrive");
            maxCharge = builder
                    .comment("Total charge required to trigger Full-Chord Overdrive.")
                    .defineInRange("maxCharge", 100, 20, 500);
            chargePerActiveHit = builder
                    .comment("Charge gained per active player attack trigger.")
                    .defineInRange("chargePerActiveHit", 25, 1, 100);
            durationTicks = builder
                    .comment("Duration of Full-Chord Overdrive in ticks (20 ticks = 1s).")
                    .defineInRange("durationTicks", 100, 20, 600);
            builder.pop();

            builder.comment("Chest loot injection settings for modpack authors.").push("loot");
            enableChestLoot = builder
                    .comment("Enable Chord relic injection into vanilla exploration chest loot tables.")
                    .define("enableChestLoot", true);
            chestLootChance = builder
                    .comment("Per-chest chance for the Chord relic loot pool to roll.")
                    .defineInRange("chestLootChance", 0.18D, 0.01D, 1.0D);
            builder.pop();

            builder.comment("Relic-related settings.").push("relics");
            builder.comment("Independent enable switches for all thirty Chord relics.").push("enabled");
            for (ChordRelicType relic : ChordRelicType.values()) {
                relicEnabled.put(relic, builder
                        .comment("Enable the " + relic.id()
                                + " relic. Disabled relics are skipped by the pipeline.")
                        .define(relic.id(), true));
            }
            builder.pop();

            builder.comment("Core tuning values for each Chord relic.").push("tuning");
            starfallDamageMultiplier = builder
                    .comment("Starfall Pendulum meteor damage multiplier.")
                    .defineInRange("starfallDamageMultiplier", 0.72D, 0.05D, 5.0D);
            starfallRadius = builder
                    .comment("Starfall Pendulum impact radius.")
                    .defineInRange("starfallRadius", 2.6D, 0.5D, 10.0D);

            spiritSeedHealRatio = builder
                    .comment("Spirit Seed heal ratio of the target player's max health.")
                    .defineInRange("spiritSeedHealRatio", 0.05D, 0.0D, 0.5D);
            spiritSeedHealRadius = builder
                    .comment("Spirit Seed heal pulse radius.")
                    .defineInRange("spiritSeedHealRadius", 4.8D, 1.0D, 16.0D);
            spiritSeedCrownHeight = builder
                    .comment("Spirit Seed tree crown height offset.")
                    .defineInRange("spiritSeedCrownHeight", 2.25D, 0.5D, 5.0D);

            prismDamageMultiplier = builder
                    .comment("Refracting Prism beam damage multiplier.")
                    .defineInRange("prismDamageMultiplier", 0.42D, 0.05D, 5.0D);
            prismRange = builder
                    .comment("Refracting Prism target search range.")
                    .defineInRange("prismRange", 10.0D, 2.0D, 24.0D);

            bitFunnelDamageMultiplier = builder
                    .comment("Bit Funnel laser damage multiplier.")
                    .defineInRange("bitFunnelDamageMultiplier", 0.45D, 0.05D, 5.0D);
            bitFunnelRange = builder
                    .comment("Bit Funnel target acquisition range.")
                    .defineInRange("bitFunnelRange", 12.0D, 2.0D, 28.0D);

            metronomeIntervalTicks = builder
                    .comment("Ticks between automatic Metronome scans.")
                    .defineInRange("metronomeIntervalTicks", 70, 20, 400);
            metronomeScanRadius = builder
                    .comment("Radius of automatic Metronome target scanning.")
                    .defineInRange("metronomeScanRadius", 14.0D, 4.0D, 32.0D);
            metronomeNextPowerMult = builder
                    .comment("Power multiplier passed to the next relic after Metronome.")
                    .defineInRange("metronomeNextPowerMult", 1.35D, 1.0D, 3.0D);
            metronomeNextScaleMult = builder
                    .comment("Scale multiplier passed to the next relic after Metronome.")
                    .defineInRange("metronomeNextScaleMult", 1.15D, 1.0D, 2.0D);

            hourglassEchoDelayTicks = builder
                    .comment("Delay in ticks before Hourglass replays an echo chain.")
                    .defineInRange("hourglassEchoDelayTicks", 30, 5, 200);

            singularityPullRadius = builder
                    .comment("Singularity pull field radius.")
                    .defineInRange("singularityPullRadius", 6.5D, 1.5D, 16.0D);
            singularityMaxPullAccel = builder
                    .comment("Maximum acceleration applied by Singularity per tick.")
                    .defineInRange("singularityMaxPullAccel", 0.24D, 0.02D, 0.8D);
            singularityMaxPullSpeed = builder
                    .comment("Maximum speed imparted by Singularity pull.")
                    .defineInRange("singularityMaxPullSpeed", 0.45D, 0.05D, 1.5D);
            singularityDamageMultiplier = builder
                    .comment("Singularity collapse damage multiplier.")
                    .defineInRange("singularityDamageMultiplier", 0.65D, 0.05D, 5.0D);

            dandelionDamageMultiplier = builder
                    .comment("Dandelion Spore burst damage multiplier.")
                    .defineInRange("dandelionDamageMultiplier", 0.42D, 0.05D, 5.0D);
            dandelionHealAmount = builder
                    .comment("Dandelion Spore heal amount per burst.")
                    .defineInRange("dandelionHealAmount", 1.0D, 0.0D, 10.0D);

            frostDamageMultiplier = builder
                    .comment("Frost Cluster burst damage multiplier.")
                    .defineInRange("frostDamageMultiplier", 0.58D, 0.05D, 5.0D);
            frostSlowTicks = builder
                    .comment("Frost Cluster slow effect duration in ticks.")
                    .defineInRange("frostSlowTicks", 60, 0, 400);
            frostRadius = builder
                    .comment("Frost Cluster burst radius.")
                    .defineInRange("frostRadius", 3.8D, 1.0D, 12.0D);

            teslaDamageMultiplier = builder
                    .comment("Tesla Coil arc damage multiplier.")
                    .defineInRange("teslaDamageMultiplier", 0.44D, 0.05D, 5.0D);
            teslaMaxSegments = builder
                    .comment("Maximum number of Tesla Coil arc segments.")
                    .defineInRange("teslaMaxSegments", 4, 1, 12);
            teslaJumpRange = builder
                    .comment("Tesla Coil target jump range.")
                    .defineInRange("teslaJumpRange", 9.0D, 2.0D, 24.0D);

            inkSlashDamageMultiplier = builder
                    .comment("Ink Slash corridor damage multiplier.")
                    .defineInRange("inkSlashDamageMultiplier", 0.85D, 0.05D, 5.0D);
            inkSlashRange = builder
                    .comment("Ink Slash forward reach in blocks.")
                    .defineInRange("inkSlashRange", 13.0D, 1.0D, 32.0D);
            inkSlashRadius = builder
                    .comment("Ink Slash corridor radius around the slash line.")
                    .defineInRange("inkSlashRadius", 1.6D, 0.3D, 6.0D);

            myriadSwordsDamageMultiplier = builder
                    .comment("Myriad Swords damage multiplier per sword wave.")
                    .defineInRange("myriadSwordsDamageMultiplier", 0.38D, 0.05D, 5.0D);
            myriadSwordsRadius = builder
                    .comment("Myriad Swords ground impact radius.")
                    .defineInRange("myriadSwordsRadius", 4.0D, 1.0D, 12.0D);

            taijiDurationTicks = builder
                    .comment("Taiji Array field duration in ticks.")
                    .defineInRange("taijiDurationTicks", 60, 10, 200);
            taijiRadius = builder
                    .comment("Taiji Array yin-yang field radius.")
                    .defineInRange("taijiRadius", 4.2D, 1.0D, 12.0D);
            taijiDamageMultiplier = builder
                    .comment("Taiji Array yin pulse damage multiplier.")
                    .defineInRange("taijiDamageMultiplier", 0.42D, 0.05D, 5.0D);
            taijiHealAmount = builder
                    .comment("Taiji Array yang pulse base heal per player.")
                    .defineInRange("taijiHealAmount", 2.0D, 0.0D, 20.0D);
            taijiSlowTicks = builder
                    .comment("Taiji Array yin pulse slow duration in ticks.")
                    .defineInRange("taijiSlowTicks", 40, 0, 200);

            divineAvatarDurationTicks = builder
                    .comment("Divine Avatar duration in ticks.")
                    .defineInRange("divineAvatarDurationTicks", 100, 20, 600);
            divineAvatarCleaveDamageMultiplier = builder
                    .comment("Divine Avatar active-hit cleave damage multiplier.")
                    .defineInRange("divineAvatarCleaveDamageMultiplier", 0.80D, 0.05D, 5.0D);
            divineAvatarCleaveRadius = builder
                    .comment("Divine Avatar cleave impact radius.")
                    .defineInRange("divineAvatarCleaveRadius", 3.2D, 0.5D, 10.0D);
            divineAvatarCleaveCooldownTicks = builder
                    .comment("Divine Avatar own cleave trigger cooldown in ticks.")
                    .defineInRange("divineAvatarCleaveCooldownTicks", 8, 0, 40);
            divineAvatarShockwaveDamageMultiplier = builder
                    .comment("Divine Avatar activation shockwave damage multiplier.")
                    .defineInRange("divineAvatarShockwaveDamageMultiplier", 0.50D, 0.05D, 5.0D);
            divineAvatarShockwaveRadius = builder
                    .comment("Divine Avatar activation shockwave radius.")
                    .defineInRange("divineAvatarShockwaveRadius", 3.5D, 1.0D, 12.0D);

            dimensionCutDamageMultiplier = builder
                    .comment("Dimension Cut delayed rupture damage multiplier.")
                    .defineInRange("dimensionCutDamageMultiplier", 1.15D, 0.05D, 5.0D);
            dimensionCutRadius = builder
                    .comment("Dimension Cut rupture radius.")
                    .defineInRange("dimensionCutRadius", 3.6D, 1.0D, 12.0D);
            dimensionCutDelayTicks = builder
                    .comment("Ticks between Dimension Cut charge and rupture.")
                    .defineInRange("dimensionCutDelayTicks", 9, 1, 40);

            expandingRingDamageMultiplier = builder
                    .comment("Expanding Ring stage damage multiplier.")
                    .defineInRange("expandingRingDamageMultiplier", 0.42D, 0.05D, 5.0D);
            expandingRingRange = builder
                    .comment("Expanding Ring forward travel distance.")
                    .defineInRange("expandingRingRange", 8.5D, 1.0D, 24.0D);
            expandingRingMaxRadius = builder
                    .comment("Expanding Ring maximum radius.")
                    .defineInRange("expandingRingMaxRadius", 3.4D, 0.5D, 10.0D);
            expandingRingDurationTicks = builder
                    .comment("Expanding Ring total travel duration in ticks.")
                    .defineInRange("expandingRingDurationTicks", 30, 10, 80);

            burstOrbDamageMultiplier = builder
                    .comment("Burst Orb main explosion damage multiplier.")
                    .defineInRange("burstOrbDamageMultiplier", 0.75D, 0.05D, 5.0D);
            burstOrbRadius = builder
                    .comment("Burst Orb main explosion radius.")
                    .defineInRange("burstOrbRadius", 3.0D, 1.0D, 10.0D);
            burstOrbDropletDamageMultiplier = builder
                    .comment("Burst Orb droplet explosion damage multiplier.")
                    .defineInRange("burstOrbDropletDamageMultiplier", 0.35D, 0.05D, 5.0D);
            burstOrbDropletRadius = builder
                    .comment("Burst Orb droplet explosion radius.")
                    .defineInRange("burstOrbDropletRadius", 1.8D, 0.5D, 8.0D);
            burstOrbDropletCount = builder
                    .comment("Number of secondary droplets scattered by Burst Orb.")
                    .defineInRange("burstOrbDropletCount", 5, 0, 12);
            burstOrbDropletMinDistance = builder
                    .comment("Minimum scatter distance for Burst Orb droplets.")
                    .defineInRange("burstOrbDropletMinDistance", 2.5D, 1.0D, 8.0D);
            burstOrbDropletMaxDistance = builder
                    .comment("Maximum scatter distance for Burst Orb droplets.")
                    .defineInRange("burstOrbDropletMaxDistance", 4.5D, 1.0D, 12.0D);

            goldenBellDurationTicks = builder
                    .comment("Golden Bell guard active duration in ticks.")
                    .defineInRange("goldenBellDurationTicks", 30, 5, 200);
            goldenBellCooldownTicks = builder
                    .comment("Golden Bell independent cooldown in ticks (activation cannot refresh an active bell).")
                    .defineInRange("goldenBellCooldownTicks", 160, 20, 1200);
            goldenBellDamageReduction = builder
                    .comment("Golden Bell damage reduction ratio (final damage multiplier is floored at 0.25).")
                    .defineInRange("goldenBellDamageReduction", 0.35D, 0.0D, 0.75D);

            sealTalismanDamageMultiplier = builder
                    .comment("Seal Talisman detonation damage multiplier.")
                    .defineInRange("sealTalismanDamageMultiplier", 0.85D, 0.05D, 5.0D);
            sealTalismanRadius = builder
                    .comment("Seal Talisman detonation radius.")
                    .defineInRange("sealTalismanRadius", 3.2D, 0.5D, 10.0D);
            sealTalismanBindTicks = builder
                    .comment("Seal Talisman bind slow duration in ticks.")
                    .defineInRange("sealTalismanBindTicks", 30, 0, 200);
            sealTalismanImmunityTicks = builder
                    .comment("Per-target shared crowd-control immunity after being bound by Seal Talisman.")
                    .defineInRange("sealTalismanImmunityTicks", 80, 0, 400);

            heavenlyTribulationDamageMultiplier = builder
                    .comment("Heavenly Tribulation lightning pillar damage multiplier.")
                    .defineInRange("heavenlyTribulationDamageMultiplier", 1.20D, 0.05D, 5.0D);
            heavenlyTribulationRadius = builder
                    .comment("Heavenly Tribulation lightning strike radius.")
                    .defineInRange("heavenlyTribulationRadius", 3.8D, 1.0D, 12.0D);

            supernovaDamageMultiplier = builder
                    .comment("Supernova blast damage multiplier.")
                    .defineInRange("supernovaDamageMultiplier", 1.10D, 0.05D, 5.0D);
            supernovaRadius = builder
                    .comment("Supernova base blast radius before scale.")
                    .defineInRange("supernovaRadius", 5.2D, 1.0D, 12.0D);

            crescentBladeDamageMultiplier = builder
                    .comment("Crescent Blade corridor damage multiplier.")
                    .defineInRange("crescentBladeDamageMultiplier", 0.85D, 0.05D, 5.0D);
            crescentBladeRange = builder
                    .comment("Crescent Blade forward flight range in blocks.")
                    .defineInRange("crescentBladeRange", 13.0D, 1.0D, 32.0D);
            crescentBladeWidth = builder
                    .comment("Crescent Blade corridor full width before scale.")
                    .defineInRange("crescentBladeWidth", 2.0D, 0.4D, 6.0D);

            cycloneDiscDamageMultiplier = builder
                    .comment("Cyclone Disc cutting damage multiplier per hit.")
                    .defineInRange("cycloneDiscDamageMultiplier", 0.55D, 0.05D, 5.0D);
            cycloneDiscRadius = builder
                    .comment("Cyclone Disc cutting radius at each bounce endpoint.")
                    .defineInRange("cycloneDiscRadius", 1.8D, 0.5D, 6.0D);
            cycloneDiscMaxHops = builder
                    .comment("Maximum number of Cyclone Disc bounce segments.")
                    .defineInRange("cycloneDiscMaxHops", 4, 1, 8);
            cycloneDiscTargetRange = builder
                    .comment("Cyclone Disc next-target search range at bounce endpoints.")
                    .defineInRange("cycloneDiscTargetRange", 8.0D, 2.0D, 24.0D);

            crimsonBlossomLanceDamageMultiplier = builder
                    .comment("Crimson Blossom lance piercing damage multiplier.")
                    .defineInRange("crimsonBlossomLanceDamageMultiplier", 0.90D, 0.05D, 5.0D);
            crimsonBlossomPetalDamageMultiplier = builder
                    .comment("Crimson Blossom petal ring damage multiplier per target.")
                    .defineInRange("crimsonBlossomPetalDamageMultiplier", 0.30D, 0.05D, 5.0D);
            crimsonBlossomRadius = builder
                    .comment("Crimson Blossom petal expansion base radius before scale.")
                    .defineInRange("crimsonBlossomRadius", 5.0D, 1.0D, 12.0D);

            judgmentSwordDamageMultiplier = builder
                    .comment("Judgment Sword holy verdict damage multiplier.")
                    .defineInRange("judgmentSwordDamageMultiplier", 1.30D, 0.05D, 5.0D);
            judgmentSwordRadius = builder
                    .comment("Judgment Sword ground impact radius.")
                    .defineInRange("judgmentSwordRadius", 4.4D, 1.0D, 12.0D);
            judgmentSwordCrossLength = builder
                    .comment("Judgment Sword cross corridor half-length from ground impact.")
                    .defineInRange("judgmentSwordCrossLength", 10.0D, 1.0D, 32.0D);
            judgmentSwordCrossWidth = builder
                    .comment("Judgment Sword cross corridor width before scale.")
                    .defineInRange("judgmentSwordCrossWidth", 1.8D, 0.3D, 6.0D);

            auroraVortexDurationTicks = builder
                    .comment("Aurora Vortex field duration in ticks.")
                    .defineInRange("auroraVortexDurationTicks", 44, 10, 200);
            auroraVortexRadius = builder
                    .comment("Aurora Vortex field base radius before scale.")
                    .defineInRange("auroraVortexRadius", 4.8D, 1.0D, 12.0D);
            auroraVortexDamageMultiplier = builder
                    .comment("Aurora Vortex ribbon lash damage multiplier per beat.")
                    .defineInRange("auroraVortexDamageMultiplier", 0.52D, 0.05D, 5.0D);

            astralOrbitDurationTicks = builder
                    .comment("Astral Orbit field duration in ticks.")
                    .defineInRange("astralOrbitDurationTicks", 52, 10, 200);
            astralOrbitRadius = builder
                    .comment("Astral Orbit ring base radius before scale.")
                    .defineInRange("astralOrbitRadius", 3.2D, 1.0D, 12.0D);
            astralOrbitDamageMultiplier = builder
                    .comment("Astral Orbit collision damage multiplier per hit.")
                    .defineInRange("astralOrbitDamageMultiplier", 0.50D, 0.05D, 5.0D);

            crossBeamRange = builder
                    .comment("Cross Beam forward reach in blocks.")
                    .defineInRange("crossBeamRange", 14.0D, 1.0D, 32.0D);
            crossBeamWidth = builder
                    .comment("Cross Beam corridor full width before scale.")
                    .defineInRange("crossBeamWidth", 1.65D, 0.4D, 6.0D);
            crossBeamDamageMultiplier = builder
                    .comment("Cross Beam piercing damage multiplier.")
                    .defineInRange("crossBeamDamageMultiplier", 0.95D, 0.05D, 5.0D);

            holyPillarRadius = builder
                    .comment("Holy Pillar ground impact radius before scale.")
                    .defineInRange("holyPillarRadius", 3.4D, 1.0D, 12.0D);
            holyPillarDamageMultiplier = builder
                    .comment("Holy Pillar holy light impact damage multiplier.")
                    .defineInRange("holyPillarDamageMultiplier", 1.18D, 0.05D, 5.0D);

            skyFractureDamageMultiplier = builder
                    .comment("Sky Fracture five-blade volley damage multiplier.")
                    .defineInRange("skyFractureDamageMultiplier", 0.58D, 0.05D, 5.0D);
            skyFractureRadius = builder
                    .comment("Sky Fracture corridor/landing radius before scale.")
                    .defineInRange("skyFractureRadius", 2.6D, 0.5D, 8.0D);
            skyFractureDelayTicks = builder
                    .comment("Ticks between Sky Fracture volley launch and impact.")
                    .defineInRange("skyFractureDelayTicks", 6, 1, 40);
            skyFractureSearchRange = builder
                    .comment("Sky Fracture nearest-enemy search range when no preferred target exists.")
                    .defineInRange("skyFractureSearchRange", 16.0D, 4.0D, 32.0D);

            etherealBladesDamageMultiplier = builder
                    .comment("Ethereal Blades arc slash damage multiplier per blade.")
                    .defineInRange("etherealBladesDamageMultiplier", 0.42D, 0.05D, 5.0D);
            etherealBladesRange = builder
                    .comment("Ethereal Blades per-blade candidate search range.")
                    .defineInRange("etherealBladesRange", 12.0D, 3.0D, 24.0D);
            etherealBladesHitDelayTicks = builder
                    .comment("Ticks between an Ethereal Blade launch and its arc slash impact.")
                    .defineInRange("etherealBladesHitDelayTicks", 7, 1, 40);
            builder.pop();
            builder.pop();
        }
    }

    private static final class Client {
        final ForgeConfigSpec.BooleanValue enableFx;
        final ForgeConfigSpec.IntValue maxActiveFx;
        final ForgeConfigSpec.BooleanValue enableFxCoalescing;
        final ForgeConfigSpec.DoubleValue fxOpacityMultiplier;
        final ForgeConfigSpec.BooleanValue hudEnabled;
        final ForgeConfigSpec.IntValue hudOffsetX;
        final ForgeConfigSpec.IntValue hudOffsetY;

        Client(ForgeConfigSpec.Builder builder) {
            builder.comment("Client-side 3D visual effect settings.").push("visuals");
            enableFx = builder
                    .comment("Toggle all 3D Chord visual effects.")
                    .define("enableFx", true);
            maxActiveFx = builder
                    .comment("Maximum concurrent 3D FX instances on the client.")
                    .defineInRange("maxActiveFx", 160, 16, 512);
            enableFxCoalescing = builder
                    .comment("Coalesce identical overlapping FX in the same spot to preserve FPS.")
                    .define("enableFxCoalescing", true);
            fxOpacityMultiplier = builder
                    .comment("Global opacity multiplier for 3D Chord effects.")
                    .defineInRange("fxOpacityMultiplier", 1.0D, 0.1D, 1.5D);
            builder.pop();

            builder.comment("Client-side 4-string Overdrive HUD settings.").push("hud");
            hudEnabled = builder
                    .comment("Toggle the 4-string Full-Chord Overdrive HUD "
                            + "(still auto-hides if locked or no relic equipped).")
                    .define("hudEnabled", true);
            hudOffsetX = builder
                    .comment("Horizontal pixel offset for the 4-string HUD.")
                    .defineInRange("hudOffsetX", 0, -800, 800);
            hudOffsetY = builder
                    .comment("Vertical pixel offset for the 4-string HUD.")
                    .defineInRange("hudOffsetY", 0, -500, 500);
            builder.pop();
        }
    }
}

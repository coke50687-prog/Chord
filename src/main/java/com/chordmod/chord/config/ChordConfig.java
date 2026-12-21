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
        return getInt(COMMON.maxCharge, 6);
    }

    /** Alias used by v0.6.0 docs/config descriptions for {@link #maxCharge()}. */
    public static int overdriveMaxCharge() {
        return maxCharge();
    }

    public static int chargePerActiveHit() {
        return getInt(COMMON.chargePerActiveHit, 1);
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

    public static boolean includeModdedChests() {
        return getBoolean(COMMON.includeModdedChests, true);
    }

    public static boolean enableMobDrops() {
        return getBoolean(COMMON.enableMobDrops, true);
    }

    public static double mobDropChance() {
        return getDouble(COMMON.mobDropChance, 0.008D);
    }

    public static double bossDropChance() {
        return getDouble(COMMON.bossDropChance, 0.75D);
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
    // v0.6.0 "Blades & Domains" tuning
    // ---------------------------------------------------------------------

    public static boolean airSwingEnabled() {
        return getBoolean(COMMON.airSwingEnabled, true);
    }

    public static double severedCourtRadius() {
        return getDouble(COMMON.severedCourtRadius, 11.0D);
    }

    public static int severedCourtPeriodTicks() {
        return getInt(COMMON.severedCourtPeriodTicks, 6);
    }

    public static int severedCourtRoundRobinEveryRounds() {
        return getInt(COMMON.severedCourtRoundRobinEveryRounds, 2);
    }

    public static int severedCourtDurationTicks() {
        return getInt(COMMON.severedCourtDurationTicks, 100);
    }

    public static double severedCourtDamageMultiplier() {
        return getDouble(COMMON.severedCourtDamageMultiplier, 0.28D);
    }

    public static int severedCourtMaxTargets() {
        return getInt(COMMON.severedCourtMaxTargets, 6);
    }

    public static double severedCourtBladeScaleMultiplier() {
        return getDouble(COMMON.severedCourtBladeScaleMultiplier, 1.30D);
    }

    public static double severedCourtBladeDamageMultiplier() {
        return getDouble(COMMON.severedCourtBladeDamageMultiplier, 1.45D);
    }

    public static double severedCourtPassiveBladeMultiplier() {
        return getDouble(COMMON.severedCourtPassiveBladeMultiplier, 1.10D);
    }

    public static int severedCourtResonanceBudget() {
        return getInt(COMMON.severedCourtResonanceBudget, 4);
    }

    public static int spindleMaxStacks() {
        return getInt(COMMON.spindleMaxStacks, 8);
    }

    public static int spindleDurationTicks() {
        return getInt(COMMON.spindleDurationTicks, 60);
    }

    public static int spindleActiveHitGain() {
        return getInt(COMMON.spindleActiveHitGain, 2);
    }

    public static int spindleDerivedGainIntervalTicks() {
        return getInt(COMMON.spindleDerivedGainIntervalTicks, 6);
    }

    public static int spindleMaxGainPerRootAttack() {
        return getInt(COMMON.spindleMaxGainPerRootAttack, 3);
    }

    public static double spindleBeamRange() {
        return getDouble(COMMON.spindleBeamRange, 16.0D);
    }

    public static double spindleDamageMultiplier() {
        return getDouble(COMMON.spindleDamageMultiplier, 0.85D);
    }

    public static double spindleBeamBaseRadius() {
        return getDouble(COMMON.spindleBeamBaseRadius, 1.2D);
    }

    public static double spindleBeamRadiusPerRatio() {
        return getDouble(COMMON.spindleBeamRadiusPerRatio, 2.4D);
    }

    public static double rimeCleaveRange() {
        return getDouble(COMMON.rimeCleaveRange, 11.0D);
    }

    public static double rimeCleaveDamageMultiplier() {
        return getDouble(COMMON.rimeCleaveDamageMultiplier, 0.65D);
    }

    public static double rimeCleaveSecondDamageMultiplier() {
        return getDouble(COMMON.rimeCleaveSecondDamageMultiplier, 0.55D);
    }

    public static int rimeCleaveDelayTicks() {
        return getInt(COMMON.rimeCleaveDelayTicks, 5);
    }

    public static int rimeCleaveSlowTicks() {
        return getInt(COMMON.rimeCleaveSlowTicks, 30);
    }

    public static double rimeCleaveRadius() {
        return getDouble(COMMON.rimeCleaveRadius, 1.5D);
    }

    public static double crimsonBrandRange() {
        return getDouble(COMMON.crimsonBrandRange, 8.0D);
    }

    public static double crimsonBrandDamageMultiplier() {
        return getDouble(COMMON.crimsonBrandDamageMultiplier, 0.95D);
    }

    public static int crimsonBrandMaxStacks() {
        return getInt(COMMON.crimsonBrandMaxStacks, 5);
    }

    public static int crimsonBrandDurationTicks() {
        return getInt(COMMON.crimsonBrandDurationTicks, 160);
    }

    public static int crimsonBrandBleedIntervalTicks() {
        return getInt(COMMON.crimsonBrandBleedIntervalTicks, 20);
    }

    public static double crimsonBrandBleedDamageMultiplier() {
        return getDouble(COMMON.crimsonBrandBleedDamageMultiplier, 0.06D);
    }

    public static double crimsonBrandBurstDamageMultiplier() {
        return getDouble(COMMON.crimsonBrandBurstDamageMultiplier, 1.60D);
    }

    public static double crimsonBrandBurstLostHealthRatio() {
        return getDouble(COMMON.crimsonBrandBurstLostHealthRatio, 0.12D);
    }

    public static double crimsonBrandBurstLostHealthCap() {
        return getDouble(COMMON.crimsonBrandBurstLostHealthCap, 12.0D);
    }

    public static double crimsonBrandBonusMultiplier() {
        return getDouble(COMMON.crimsonBrandBonusMultiplier, 1.65D);
    }

    public static double crimsonBrandRadius() {
        return getDouble(COMMON.crimsonBrandRadius, 1.5D);
    }

    public static double verdantGaleRange() {
        return getDouble(COMMON.verdantGaleRange, 10.0D);
    }

    public static double verdantGaleDamageMultiplier() {
        return getDouble(COMMON.verdantGaleDamageMultiplier, 0.80D);
    }

    public static double verdantGaleRadius() {
        return getDouble(COMMON.verdantGaleRadius, 1.5D);
    }

    public static int verdantGalePoisonTicks() {
        return getInt(COMMON.verdantGalePoisonTicks, 60);
    }

    public static double verdantGaleSpinRadius() {
        return getDouble(COMMON.verdantGaleSpinRadius, 2.6D);
    }

    public static double verdantGaleSpinDamageMultiplier() {
        return getDouble(COMMON.verdantGaleSpinDamageMultiplier, 0.55D);
    }

    public static int verdantGaleFirstSpinDelayTicks() {
        return getInt(COMMON.verdantGaleFirstSpinDelayTicks, 14);
    }

    public static int verdantGaleSecondSpinDelayTicks() {
        return getInt(COMMON.verdantGaleSecondSpinDelayTicks, 18);
    }

    public static double starlightFlurryLeaderRange() {
        return getDouble(COMMON.starlightFlurryLeaderRange, 5.5D);
    }

    public static double starlightFlurryLeaderConeDegrees() {
        return getDouble(COMMON.starlightFlurryLeaderConeDegrees, 60.0D);
    }

    public static double starlightFlurryRelayRadius() {
        return getDouble(COMMON.starlightFlurryRelayRadius, 3.2D);
    }

    public static double starlightFlurryDamageMultiplier() {
        return getDouble(COMMON.starlightFlurryDamageMultiplier, 0.75D);
    }

    public static int starlightFlurryClusterIntervalTicks() {
        return getInt(COMMON.starlightFlurryClusterIntervalTicks, 6);
    }

    public static double chromaSaberRange() {
        return getDouble(COMMON.chromaSaberRange, 3.8D);
    }

    public static double chromaSaberDamageMultiplier() {
        return getDouble(COMMON.chromaSaberDamageMultiplier, 1.0D);
    }

    public static double chromaSaberArcDegrees() {
        return getDouble(COMMON.chromaSaberArcDegrees, 120.0D);
    }

    public static double umbralQuartetRadius() {
        return getDouble(COMMON.umbralQuartetRadius, 4.5D);
    }

    public static double umbralQuartetDamageMultiplier() {
        return getDouble(COMMON.umbralQuartetDamageMultiplier, 1.35D);
    }

    // ---------------------------------------------------------------------
    // v0.7.0 "万灵与兽潮" tuning
    // ---------------------------------------------------------------------

    public static boolean gravePactAllowModMobs() {
        return getBoolean(COMMON.gravePactAllowModMobs, false);
    }

    public static double gravePactClawDamageMultiplier() {
        return getDouble(COMMON.gravePactClawDamageMultiplier, 0.55D);
    }

    public static double gravePactInfectPerHit() {
        return getDouble(COMMON.gravePactInfectPerHit, 4.0D);
    }

    public static int gravePactInfectionTimeoutTicks() {
        return getInt(COMMON.gravePactInfectionTimeoutTicks, 160);
    }

    public static double gravePactBossHealthThreshold() {
        return getDouble(COMMON.gravePactBossHealthThreshold, 180.0D);
    }

    public static double gravePactOverflowThreshold() {
        return getDouble(COMMON.gravePactOverflowThreshold, 24.0D);
    }

    public static double gravePactOverflowDamageMultiplier() {
        return getDouble(COMMON.gravePactOverflowDamageMultiplier, 1.4D);
    }

    public static int gravePactRevenantLifetimeTicks() {
        return getInt(COMMON.gravePactRevenantLifetimeTicks, 500);
    }

    public static int gravePactMaxServantsPerPlayer() {
        return getInt(COMMON.gravePactMaxServantsPerPlayer, 4);
    }

    public static double gravePactServantChainScale() {
        return getDouble(COMMON.gravePactServantChainScale, 0.5D);
    }

    public static int gravePactServantChainBudget() {
        return getInt(COMMON.gravePactServantChainBudget, 4);
    }

    public static int gravePactServantAttackCooldownTicks() {
        return getInt(COMMON.gravePactServantAttackCooldownTicks, 16);
    }

    public static int gravePactAuraIntervalTicks() {
        return getInt(COMMON.gravePactAuraIntervalTicks, 10);
    }

    public static int sporeLanternSpawnIntervalTicks() {
        return getInt(COMMON.sporeLanternSpawnIntervalTicks, 30);
    }

    public static int sporeLanternMaxSpores() {
        return getInt(COMMON.sporeLanternMaxSpores, 6);
    }

    public static double sporeLanternScanRadius() {
        return getDouble(COMMON.sporeLanternScanRadius, 4.2D);
    }

    public static double sporeLanternBurstRadius() {
        return getDouble(COMMON.sporeLanternBurstRadius, 3.0D);
    }

    public static double sporeLanternDamageMultiplier() {
        return getDouble(COMMON.sporeLanternDamageMultiplier, 0.55D);
    }

    public static int sporeLanternPoisonTicks() {
        return getInt(COMMON.sporeLanternPoisonTicks, 60);
    }

    public static int sporeLanternChainBudget() {
        return getInt(COMMON.sporeLanternChainBudget, 4);
    }

    public static double sporeLanternChainScale() {
        return getDouble(COMMON.sporeLanternChainScale, 0.85D);
    }

    public static int abyssalTendrilSpawnIntervalTicks() {
        return getInt(COMMON.abyssalTendrilSpawnIntervalTicks, 80);
    }

    public static int abyssalTendrilMaxTendrils() {
        return getInt(COMMON.abyssalTendrilMaxTendrils, 4);
    }

    public static double abyssalTendrilSlamDamageMultiplier() {
        return getDouble(COMMON.abyssalTendrilSlamDamageMultiplier, 0.70D);
    }

    public static double abyssalTendrilSlamLength() {
        return getDouble(COMMON.abyssalTendrilSlamLength, 6.5D);
    }

    public static double abyssalTendrilSlamWidth() {
        return getDouble(COMMON.abyssalTendrilSlamWidth, 1.6D);
    }

    public static int abyssalTendrilSlamCooldownTicks() {
        return getInt(COMMON.abyssalTendrilSlamCooldownTicks, 16);
    }

    public static int abyssalTendrilChainBudget() {
        return getInt(COMMON.abyssalTendrilChainBudget, 4);
    }

    public static double abyssalTendrilSearchRadius() {
        return getDouble(COMMON.abyssalTendrilSearchRadius, 8.5D);
    }

    public static double abyssalTendrilLeashRadius() {
        return getDouble(COMMON.abyssalTendrilLeashRadius, 18.0D);
    }

    public static int crimsonReturnBatCount() {
        return getInt(COMMON.crimsonReturnBatCount, 3);
    }

    public static double crimsonReturnBatDamageMultiplier() {
        return getDouble(COMMON.crimsonReturnBatDamageMultiplier, 0.45D);
    }

    public static double crimsonReturnBatHeal() {
        return getDouble(COMMON.crimsonReturnBatHeal, 0.8D);
    }

    public static int nectarStingBeeCount() {
        return getInt(COMMON.nectarStingBeeCount, 2);
    }

    public static double nectarStingBeeDamageMultiplier() {
        return getDouble(COMMON.nectarStingBeeDamageMultiplier, 0.45D);
    }

    public static int nectarStingPoisonTicks() {
        return getInt(COMMON.nectarStingPoisonTicks, 60);
    }

    public static double nectarStingChainMultiplier() {
        return getDouble(COMMON.nectarStingChainMultiplier, 0.35D);
    }

    public static int nectarStingLifespanTicks() {
        return getInt(COMMON.nectarStingLifespanTicks, 160);
    }

    public static int beeSwarmMaxPerPlayer() {
        return Math.min(18, Math.max(1, getInt(COMMON.beeSwarmMaxPerPlayer, 18)));
    }

    public static int beeSwarmChainBudget() {
        return getInt(COMMON.beeSwarmChainBudget, 4);
    }

    public static double beeSwarmOrbitRadius() {
        return getDouble(COMMON.beeSwarmOrbitRadius, 2.2D);
    }

    public static double beeSwarmStingRadius() {
        return getDouble(COMMON.beeSwarmStingRadius, 1.1D);
    }

    public static int furyHiveSpawnIntervalTicks() {
        return getInt(COMMON.furyHiveSpawnIntervalTicks, 50);
    }

    public static double furyHiveAngrySpeedMultiplier() {
        return getDouble(COMMON.furyHiveAngrySpeedMultiplier, 1.35D);
    }

    public static double furyHiveAngryDamageMultiplier() {
        return getDouble(COMMON.furyHiveAngryDamageMultiplier, 1.35D);
    }

    public static int furyHiveSplitCount() {
        return getInt(COMMON.furyHiveSplitCount, 2);
    }

    public static double sunderPlumeDiveDamageMultiplier() {
        return getDouble(COMMON.sunderPlumeDiveDamageMultiplier, 0.95D);
    }

    public static double sunderPlumeArmorShred() {
        return getDouble(COMMON.sunderPlumeArmorShred, 0.40D);
    }

    public static double sunderPlumeVulnerabilityMultiplier() {
        return 1.0D + sunderPlumeVulnerabilityBonus();
    }

    public static double sunderPlumeVulnerabilityBonus() {
        return getDouble(COMMON.sunderPlumeVulnerabilityBonus, 0.20D);
    }

    public static int sunderPlumeMarkDurationTicks() {
        return getInt(COMMON.sunderPlumeMarkDurationTicks, 80);
    }

    public static double sunderPlumeSearchRange() {
        return getDouble(COMMON.sunderPlumeSearchRange, 12.0D);
    }

    // ---------------------------------------------------------------------
    // v0.8.0 "沙暴与恐慑" tuning
    // ---------------------------------------------------------------------

    public static double fearFleeDistance() {
        return getDouble(COMMON.fearFleeDistance, 8.0D);
    }

    public static int fearRepathIntervalTicks() {
        return getInt(COMMON.fearRepathIntervalTicks, 6);
    }

    public static double sandmawJawsDamageMultiplier() {
        return getDouble(COMMON.sandmawJawsDamageMultiplier, 0.85D);
    }

    public static double sandmawJawsClampRadius() {
        return getDouble(COMMON.sandmawJawsClampRadius, 3.2D);
    }

    public static double sandmawJawsEruptRadius() {
        return getDouble(COMMON.sandmawJawsEruptRadius, 2.4D);
    }

    public static int sandmawJawsSlowTicks() {
        return getInt(COMMON.sandmawJawsSlowTicks, 30);
    }

    public static int sandmawJawsSuppressImmunityTicks() {
        return getInt(COMMON.sandmawJawsSuppressImmunityTicks, 80);
    }

    public static double quicksandVortexRadius() {
        return getDouble(COMMON.quicksandVortexRadius, 5.5D);
    }

    public static int quicksandVortexDurationTicks() {
        return getInt(COMMON.quicksandVortexDurationTicks, 100);
    }

    public static int quicksandVortexPulseIntervalTicks() {
        return getInt(COMMON.quicksandVortexPulseIntervalTicks, 12);
    }

    public static int quicksandVortexFxIntervalTicks() {
        return getInt(COMMON.quicksandVortexFxIntervalTicks, 24);
    }

    public static double quicksandVortexDamageMultiplier() {
        return getDouble(COMMON.quicksandVortexDamageMultiplier, 0.28D);
    }

    public static double quicksandVortexPullAccel() {
        return getDouble(COMMON.quicksandVortexPullAccel, 0.085D);
    }

    public static double quicksandVortexMaxPullSpeed() {
        return getDouble(COMMON.quicksandVortexMaxPullSpeed, 0.32D);
    }

    public static int quicksandVortexChainBudget() {
        return getInt(COMMON.quicksandVortexChainBudget, 12);
    }

    public static int quicksandVortexMaxDispatches() {
        return getInt(COMMON.quicksandVortexMaxDispatches, 10);
    }

    public static double dreadVisageRadius() {
        return getDouble(COMMON.dreadVisageRadius, 6.5D);
    }

    public static double dreadVisageDamageMultiplier() {
        return getDouble(COMMON.dreadVisageDamageMultiplier, 1.05D);
    }

    public static int dreadVisageFearDurationTicks() {
        return getInt(COMMON.dreadVisageFearDurationTicks, 80);
    }

    public static int dreadVisageFearImmunityTicks() {
        return getInt(COMMON.dreadVisageFearImmunityTicks, 160);
    }

    public static double crimsonTetherRadius() {
        return getDouble(COMMON.crimsonTetherRadius, 9.0D);
    }

    public static int crimsonTetherMaxTargets() {
        return getInt(COMMON.crimsonTetherMaxTargets, 4);
    }

    public static int crimsonTetherDelayTicks() {
        return getInt(COMMON.crimsonTetherDelayTicks, 14);
    }

    public static double crimsonTetherDamageMultiplier() {
        return getDouble(COMMON.crimsonTetherDamageMultiplier, 0.95D);
    }

    public static double crimsonTetherCollisionBonusPerExtra() {
        return getDouble(COMMON.crimsonTetherCollisionBonusPerExtra, 0.35D);
    }

    public static int crimsonTetherStunTicks() {
        return getInt(COMMON.crimsonTetherStunTicks, 40);
    }

    public static int crimsonTetherStunImmunityTicks() {
        return getInt(COMMON.crimsonTetherStunImmunityTicks, 100);
    }

    public static double crimsonTetherPullSpeed() {
        return getDouble(COMMON.crimsonTetherPullSpeed, 0.85D);
    }

    public static int crimsonTetherChainBudget() {
        return getInt(COMMON.crimsonTetherChainBudget, 12);
    }

    public static double thunderclapPalmDamageMultiplier() {
        return getDouble(COMMON.thunderclapPalmDamageMultiplier, 0.90D);
    }

    public static double thunderclapPalmSlapDamageMultiplier() {
        return getDouble(COMMON.thunderclapPalmSlapDamageMultiplier, 1.25D);
    }

    public static double thunderclapPalmCollateralMultiplier() {
        return getDouble(COMMON.thunderclapPalmCollateralMultiplier, 0.80D);
    }

    public static double thunderclapPalmLaunchSpeed() {
        return getDouble(COMMON.thunderclapPalmLaunchSpeed, 0.75D);
    }

    public static double thunderclapPalmLaunchVertical() {
        return getDouble(COMMON.thunderclapPalmLaunchVertical, 0.34D);
    }

    public static int thunderclapPalmFlightTicks() {
        return getInt(COMMON.thunderclapPalmFlightTicks, 14);
    }

    public static int thunderclapPalmImpactStunTicks() {
        return getInt(COMMON.thunderclapPalmImpactStunTicks, 30);
    }

    public static int thunderclapPalmStunImmunityTicks() {
        return getInt(COMMON.thunderclapPalmStunImmunityTicks, 90);
    }

    public static int thunderclapPalmSilenceDurationTicks() {
        return getInt(COMMON.thunderclapPalmSilenceDurationTicks, 50);
    }

    public static int thunderclapPalmSilenceImmunityTicks() {
        return getInt(COMMON.thunderclapPalmSilenceImmunityTicks, 140);
    }

    public static int thunderclapPalmChainBudget() {
        return getInt(COMMON.thunderclapPalmChainBudget, 10);
    }

    public static double glacierSurgeRange() {
        return getDouble(COMMON.glacierSurgeRange, 10.0D);
    }

    public static double glacierSurgeRadius() {
        return getDouble(COMMON.glacierSurgeRadius, 2.2D);
    }

    public static int glacierSurgeSegments() {
        return getInt(COMMON.glacierSurgeSegments, 5);
    }

    public static double glacierSurgeStartDamageMultiplier() {
        return getDouble(COMMON.glacierSurgeStartDamageMultiplier, 0.55D);
    }

    public static double glacierSurgeEndDamageMultiplier() {
        return getDouble(COMMON.glacierSurgeEndDamageMultiplier, 1.35D);
    }

    public static int glacierSurgeSlowTicks() {
        return getInt(COMMON.glacierSurgeSlowTicks, 60);
    }

    public static double glacierSurgeLift() {
        return getDouble(COMMON.glacierSurgeLift, 0.34D);
    }

    public static int glacierSurgeChainBudget() {
        return getInt(COMMON.glacierSurgeChainBudget, 10);
    }

    public static double magmaCraterRadius() {
        return getDouble(COMMON.magmaCraterRadius, 2.5D);
    }

    public static double magmaCraterHeight() {
        return getDouble(COMMON.magmaCraterHeight, 2.6D);
    }

    public static int magmaCraterChargeDelayTicks() {
        return getInt(COMMON.magmaCraterChargeDelayTicks, 4);
    }

    public static double magmaCraterDamageMultiplier() {
        return getDouble(COMMON.magmaCraterDamageMultiplier, 1.15D);
    }

    public static int magmaCraterBurnTicks() {
        return getInt(COMMON.magmaCraterBurnTicks, 60);
    }

    public static int magmaCraterChainBudget() {
        return getInt(COMMON.magmaCraterChainBudget, 10);
    }

    // ---------------------------------------------------------------------
    // v0.8.1 "阶梯刃" tuning
    // ---------------------------------------------------------------------

    public static int breakerCleaveCooldownTicks() {
        return getInt(COMMON.breakerCleaveCooldownTicks, 70);
    }

    public static int breakerCleaveMissCooldownTicks() {
        return getInt(COMMON.breakerCleaveMissCooldownTicks, 12);
    }

    public static double breakerCleaveHighHealthThreshold() {
        return getDouble(COMMON.breakerCleaveHighHealthThreshold, 0.80D);
    }

    public static double breakerCleaveHighHealthBonusMultiplier() {
        return getDouble(COMMON.breakerCleaveHighHealthBonusMultiplier, 1.55D);
    }

    public static double breakerCleaveDamageMultiplier() {
        return getDouble(COMMON.breakerCleaveDamageMultiplier, 1.35D);
    }

    public static double breakerCleaveRange() {
        return getDouble(COMMON.breakerCleaveRange, 6.5D);
    }

    public static double breakerCleaveWidth() {
        return getDouble(COMMON.breakerCleaveWidth, 1.8D);
    }

    public static int breakerCleaveDropDelayTicks() {
        return getInt(COMMON.breakerCleaveDropDelayTicks, 5);
    }

    public static int breakerCleaveStunTicks() {
        return getInt(COMMON.breakerCleaveStunTicks, 22);
    }

    public static int breakerCleaveStunImmunityTicks() {
        return getInt(COMMON.breakerCleaveStunImmunityTicks, 80);
    }

    public static double excaliburArcRadius() {
        return getDouble(COMMON.excaliburArcRadius, 5.0D);
    }

    public static double excaliburArcArcDegrees() {
        return getDouble(COMMON.excaliburArcArcDegrees, 180.0D);
    }

    public static double excaliburArcDamageMultiplier() {
        return getDouble(COMMON.excaliburArcDamageMultiplier, 1.15D);
    }

    public static double excaliburArcUndeadMultiplier() {
        return getDouble(COMMON.excaliburArcUndeadMultiplier, 1.45D);
    }

    public static double excaliburArcShieldAmount() {
        return getDouble(COMMON.excaliburArcShieldAmount, 4.0D);
    }

    public static int excaliburArcShieldDurationTicks() {
        return getInt(COMMON.excaliburArcShieldDurationTicks, 60);
    }

    public static double excaliburArcAegisRadius() {
        return getDouble(COMMON.excaliburArcAegisRadius, 1.25D);
    }

    public static double trueUmbralRingRadius() {
        return getDouble(COMMON.trueUmbralRingRadius, 4.8D);
    }

    public static double trueUmbralRingDamageMultiplier() {
        return getDouble(COMMON.trueUmbralRingDamageMultiplier, 0.85D);
    }

    public static double trueUmbralDiscRange() {
        return getDouble(COMMON.trueUmbralDiscRange, 14.0D);
    }

    public static double trueUmbralDiscStepSpeed() {
        return getDouble(COMMON.trueUmbralDiscStepSpeed, 0.95D);
    }

    public static double trueUmbralDiscRadius() {
        return getDouble(COMMON.trueUmbralDiscRadius, 1.65D);
    }

    public static double trueUmbralDiscDamageMultiplier() {
        return getDouble(COMMON.trueUmbralDiscDamageMultiplier, 1.15D);
    }

    public static int trueUmbralDiscChainBudget() {
        return getInt(COMMON.trueUmbralDiscChainBudget, 10);
    }

    // ---------------------------------------------------------------------
    // v0.9.0 "万剑终章" tuning
    // ---------------------------------------------------------------------

    public static double trueExcaliburArcRadius() {
        return getDouble(COMMON.trueExcaliburArcRadius, 7.5D);
    }

    public static double trueExcaliburArcArcDegrees() {
        return getDouble(COMMON.trueExcaliburArcArcDegrees, 270.0D);
    }

    public static double trueExcaliburArcDegrees() {
        return trueExcaliburArcArcDegrees();
    }

    public static double trueExcaliburArcThickness() {
        return getDouble(COMMON.trueExcaliburArcThickness, 2.2D);
    }

    public static double trueExcaliburArcDamageMultiplier() {
        return getDouble(COMMON.trueExcaliburArcDamageMultiplier, 1.55D);
    }

    public static double trueExcaliburArcUndeadMultiplier() {
        return getDouble(COMMON.trueExcaliburArcUndeadMultiplier, 1.50D);
    }

    public static double trueExcaliburArcShieldAmount() {
        return getDouble(COMMON.trueExcaliburArcShieldAmount, 6.0D);
    }

    public static int trueExcaliburArcShieldDurationTicks() {
        return getInt(COMMON.trueExcaliburArcShieldDurationTicks, 80);
    }

    public static double trueExcaliburShieldAmount() {
        return trueExcaliburArcShieldAmount();
    }

    public static int trueExcaliburShieldDurationTicks() {
        return trueExcaliburArcShieldDurationTicks();
    }

    public static double trueExcaliburArcAegisRadius() {
        return getDouble(COMMON.trueExcaliburArcAegisRadius, 1.6D);
    }

    public static int terraBladeComboCooldownTicks() {
        return getInt(COMMON.terraBladeComboCooldownTicks, 8);
    }

    public static int terraBladeCooldownTicks() {
        return terraBladeComboCooldownTicks();
    }

    public static int terraBladeComboRetentionTicks() {
        return getInt(COMMON.terraBladeComboRetentionTicks, 80);
    }

    public static int terraBladeComboWindowTicks() {
        return terraBladeComboRetentionTicks();
    }

    public static double terraBladeSlashRadius() {
        return getDouble(COMMON.terraBladeSlashRadius, 4.6D);
    }

    public static double terraBladeSlashDamageMultiplier() {
        return getDouble(COMMON.terraBladeSlashDamageMultiplier, 0.95D);
    }

    public static double terraBladeSpinRadius() {
        return getDouble(COMMON.terraBladeSpinRadius, 3.2D);
    }

    public static double terraBladeSpinDamageMultiplier() {
        return getDouble(COMMON.terraBladeSpinDamageMultiplier, 0.55D);
    }

    public static int terraBladeBeamCount() {
        return getInt(COMMON.terraBladeBeamCount, 3);
    }

    public static double terraBladeBeamRange() {
        return getDouble(COMMON.terraBladeBeamRange, 14.0D);
    }

    public static double terraBladeBeamDamageMultiplier() {
        return getDouble(COMMON.terraBladeBeamDamageMultiplier, 0.72D);
    }

    public static double terraBladeCrescentRange() {
        return getDouble(COMMON.terraBladeCrescentRange, 16.0D);
    }

    public static double terraBladeCrescentRadius() {
        return getDouble(COMMON.terraBladeCrescentRadius, 2.4D);
    }

    public static double terraBladeCrescentDamageMultiplier() {
        return getDouble(COMMON.terraBladeCrescentDamageMultiplier, 1.75D);
    }

    public static int terraBladeChainBudget() {
        return getInt(COMMON.terraBladeChainBudget, 10);
    }

    public static double horsemanSlashRange() {
        return getDouble(COMMON.horsemanSlashRange, 9.0D);
    }

    public static double horsemanSlashRadius() {
        return getDouble(COMMON.horsemanSlashRadius, 1.6D);
    }

    public static double horsemanSlashDamageMultiplier() {
        return getDouble(COMMON.horsemanSlashDamageMultiplier, 1.20D);
    }

    public static int horsemanPumpkinLifetimeTicks() {
        return getInt(COMMON.horsemanPumpkinLifetimeTicks, 60);
    }

    public static int horsemanPumpkinMaxRetargets() {
        return getInt(COMMON.horsemanPumpkinMaxRetargets, 2);
    }

    public static int horsemanPumpkinRetargetLimit() {
        return horsemanPumpkinMaxRetargets();
    }

    public static double horsemanPumpkinRetargetRadius() {
        return getDouble(COMMON.horsemanPumpkinRetargetRadius, 14.0D);
    }

    public static int horsemanPumpkinIgniteTicks() {
        return getInt(COMMON.horsemanPumpkinIgniteTicks, 15);
    }

    public static int horsemanPumpkinIgniteDurationTicks() {
        return horsemanPumpkinIgniteTicks();
    }

    public static double horsemanPumpkinSpawnHeightMin() {
        return getDouble(COMMON.horsemanPumpkinSpawnHeightMin, 10.0D);
    }

    public static double horsemanPumpkinSpawnHeightMax() {
        return getDouble(COMMON.horsemanPumpkinSpawnHeightMax, 12.0D);
    }

    public static double horsemanPumpkinDamageMultiplier() {
        return getDouble(COMMON.horsemanPumpkinDamageMultiplier, 1.60D);
    }

    public static double horsemanPumpkinRadius() {
        return getDouble(COMMON.horsemanPumpkinRadius, 2.2D);
    }

    public static double horsemanPumpkinSpeed() {
        return getDouble(COMMON.horsemanPumpkinSpeed, 0.85D);
    }

    public static int horsemanChainBudget() {
        return getInt(COMMON.horsemanChainBudget, 10);
    }

    public static double festiveStarRange() {
        return getDouble(COMMON.festiveStarRange, 11.0D);
    }

    public static double festiveBaubleInterval() {
        return getDouble(COMMON.festiveBaubleInterval, 2.6D);
    }

    public static double festiveBaubleDropInterval() {
        return festiveBaubleInterval();
    }

    public static int festiveBaubleTrailCount() {
        return getInt(COMMON.festiveBaubleTrailCount, 4);
    }

    public static int festiveTrailBaubleCount() {
        return festiveBaubleTrailCount();
    }

    public static int festiveTrailingBaubleCount() {
        return getInt(COMMON.festiveTrailingBaubleCount, 3);
    }

    public static double festiveStarDamageMultiplier() {
        return getDouble(COMMON.festiveStarDamageMultiplier, 0.95D);
    }

    public static double festiveBaubleGravity() {
        return getDouble(COMMON.festiveBaubleGravity, 0.045D);
    }

    public static double festiveBaubleRadius() {
        return getDouble(COMMON.festiveBaubleRadius, 2.2D);
    }

    public static double festiveBaubleDamageMultiplier() {
        return getDouble(COMMON.festiveBaubleDamageMultiplier, 1.15D);
    }

    public static double festiveTrailingHeightMax() {
        return getDouble(COMMON.festiveTrailingHeightMax, 2.6D);
    }

    public static int festiveChainBudget() {
        return getInt(COMMON.festiveChainBudget, 10);
    }

    public static int starWrathMeteorCount() {
        return getInt(COMMON.starWrathMeteorCount, 3);
    }

    public static int starWrathMeteorIntervalTicks() {
        return getInt(COMMON.starWrathMeteorIntervalTicks, 3);
    }

    public static double starWrathMeteorDamageMultiplier() {
        return getDouble(COMMON.starWrathMeteorDamageMultiplier, 1.35D);
    }

    public static double starWrathBurstRadius() {
        return getDouble(COMMON.starWrathBurstRadius, 3.2D);
    }

    public static double starWrathBurstDamageMultiplier() {
        return getDouble(COMMON.starWrathBurstDamageMultiplier, 1.0D);
    }

    public static double starWrathDesiredHeight() {
        return getDouble(COMMON.starWrathDesiredHeight, 13.0D);
    }

    public static double starWrathMinClearance() {
        return getDouble(COMMON.starWrathMinClearance, 2.0D);
    }

    public static double starWrathMinCeilingClearance() {
        return starWrathMinClearance();
    }

    public static int starWrathMeteorFallTicks() {
        return getInt(COMMON.starWrathMeteorFallTicks, 8);
    }

    public static int starWrathChainBudget() {
        return getInt(COMMON.starWrathChainBudget, 10);
    }

    public static int meowPrismMaxBounces() {
        return getInt(COMMON.meowPrismMaxBounces, 4);
    }

    public static int meowPrismBounceLimit() {
        return meowPrismMaxBounces();
    }

    public static int meowPrismMaxBouncesPerTick() {
        return getInt(COMMON.meowPrismMaxBouncesPerTick, 2);
    }

    public static double meowPrismSpeed() {
        return getDouble(COMMON.meowPrismSpeed, 0.85D);
    }

    public static double meowPrismGravity() {
        return getDouble(COMMON.meowPrismGravity, 0.035D);
    }

    public static double meowPrismRadius() {
        return getDouble(COMMON.meowPrismRadius, 1.3D);
    }

    public static int meowPrismMaxTicks() {
        return getInt(COMMON.meowPrismMaxTicks, 80);
    }

    public static double meowPrismDamageMultiplier() {
        return getDouble(COMMON.meowPrismDamageMultiplier, 0.85D);
    }

    public static double meowPrismBounceRadius() {
        return getDouble(COMMON.meowPrismBounceRadius, 2.2D);
    }

    public static double meowPrismBounceDamageMultiplier() {
        return getDouble(COMMON.meowPrismBounceDamageMultiplier, 0.55D);
    }

    public static int meowChainBudget() {
        return getInt(COMMON.meowChainBudget, 10);
    }

    public static int zenithChorusSwordCount() {
        return getInt(COMMON.zenithChorusSwordCount, 3);
    }

    public static int zenithSwordCount() {
        return zenithChorusSwordCount();
    }

    public static int zenithChorusLaunchIntervalTicks() {
        return getInt(COMMON.zenithChorusLaunchIntervalTicks, 3);
    }

    public static int zenithSwordLaunchIntervalTicks() {
        return zenithChorusLaunchIntervalTicks();
    }

    public static double zenithChorusRange() {
        return getDouble(COMMON.zenithChorusRange, 12.0D);
    }

    public static double zenithChorusOrbitRadius() {
        return getDouble(COMMON.zenithChorusOrbitRadius, 2.2D);
    }

    public static int zenithChorusOrbitTicks() {
        return getInt(COMMON.zenithChorusOrbitTicks, 24);
    }

    public static int zenithChorusSliceIntervalTicks() {
        return getInt(COMMON.zenithChorusSliceIntervalTicks, 3);
    }

    public static double zenithChorusSliceRadius() {
        return getDouble(COMMON.zenithChorusSliceRadius, 1.4D);
    }

    public static double zenithChorusDamageMultiplier() {
        return getDouble(COMMON.zenithChorusDamageMultiplier, 0.72D);
    }

    public static int zenithChorusChainBudget() {
        return getInt(COMMON.zenithChorusChainBudget, 12);
    }

    // ---------------------------------------------------------------------
    // v0.10.0 "共鸣伴生与弦音连枷" tuning
    // ---------------------------------------------------------------------

    public static int yoyoGloveMaxYoyos() {
        return getInt(COMMON.yoyoGloveMaxYoyos, 2);
    }

    public static int yoyoGloveMaxCounterweights() {
        return getInt(COMMON.yoyoGloveMaxCounterweights, 2);
    }

    public static int yoyoContactCooldownTicks() {
        return getInt(COMMON.yoyoContactCooldownTicks, 8);
    }

    public static int yoyoChainMicroCooldownTicks() {
        return getInt(COMMON.yoyoChainMicroCooldownTicks, 12);
    }

    public static double yoyoOrbitRadius() {
        return getDouble(COMMON.yoyoOrbitRadius, 1.8D);
    }

    public static double yoyoDamageMultiplier() {
        return getDouble(COMMON.yoyoDamageMultiplier, 0.55D);
    }

    public static int yoyoEmeraldHitInterval() {
        return getInt(COMMON.yoyoEmeraldHitInterval, 2);
    }

    public static int yoyoHellfireIgniteTicks() {
        return getInt(COMMON.yoyoHellfireIgniteTicks, 20);
    }

    public static int yoyoFrostSlowTicks() {
        return getInt(COMMON.yoyoFrostSlowTicks, 30);
    }

    public static double yoyoCrimsonHealCap() {
        return getDouble(COMMON.yoyoCrimsonHealCap, 2.0D);
    }

    public static int yoyoCrimsonHealWindowTicks() {
        return getInt(COMMON.yoyoCrimsonHealWindowTicks, 40);
    }

    public static double yoyoBreakerVulnerabilityBonus() {
        return getDouble(COMMON.yoyoBreakerVulnerabilityBonus, 0.15D);
    }

    public static int yoyoBreakerVulnerabilityTicks() {
        return getInt(COMMON.yoyoBreakerVulnerabilityTicks, 40);
    }

    public static int lunarChakramMaxSecondary() {
        return getInt(COMMON.lunarChakramMaxSecondary, 6);
    }

    public static int lunarChakramIdleDecayTicks() {
        return getInt(COMMON.lunarChakramIdleDecayTicks, 100);
    }

    public static int lunarChakramForceRecallTicks() {
        return getInt(COMMON.lunarChakramForceRecallTicks, 24);
    }

    public static double lunarChakramSheathDistance() {
        return getDouble(COMMON.lunarChakramSheathDistance, 2.0D);
    }

    public static double lunarChakramRange() {
        return getDouble(COMMON.lunarChakramRange, 10.0D);
    }

    public static double lunarChakramOutboundSpeed() {
        return getDouble(COMMON.lunarChakramOutboundSpeed, 0.9D);
    }

    public static double lunarChakramDamageMultiplier() {
        return getDouble(COMMON.lunarChakramDamageMultiplier, 0.85D);
    }

    public static double lunarChakramSecondaryMultiplier() {
        return getDouble(COMMON.lunarChakramSecondaryMultiplier, 0.45D);
    }

    public static int prismRibbonMarkDurationTicks() {
        return getInt(COMMON.prismRibbonMarkDurationTicks, 120);
    }

    public static double prismRibbonMarkDamageBonus() {
        return getDouble(COMMON.prismRibbonMarkDamageBonus, 0.20D);
    }

    public static int prismRibbonPierceCooldownTicks() {
        return getInt(COMMON.prismRibbonPierceCooldownTicks, 14);
    }

    public static double prismRibbonRange() {
        return getDouble(COMMON.prismRibbonRange, 10.0D);
    }

    public static int prismRibbonGlideTicks() {
        return getInt(COMMON.prismRibbonGlideTicks, 8);
    }

    public static double prismRibbonDamageMultiplier() {
        return getDouble(COMMON.prismRibbonDamageMultiplier, 0.75D);
    }

    public static double starChainFlailMaxRopeLength() {
        return getDouble(COMMON.starChainFlailMaxRopeLength, 12.0D);
    }

    public static int starChainFlailMaxLifetimeTicks() {
        return getInt(COMMON.starChainFlailMaxLifetimeTicks, 280);
    }

    public static int starChainFlailPulseIntervalTicks() {
        return getInt(COMMON.starChainFlailPulseIntervalTicks, 10);
    }

    public static int starChainFlailTautCooldownTicks() {
        return getInt(COMMON.starChainFlailTautCooldownTicks, 10);
    }

    public static double starChainFlailSweepRadius() {
        return getDouble(COMMON.starChainFlailSweepRadius, 2.2D);
    }

    public static double starChainFlailMaxTeleportDistance() {
        return getDouble(COMMON.starChainFlailMaxTeleportDistance, 32.0D);
    }

    public static double starChainFlailGravity() {
        return getDouble(COMMON.starChainFlailGravity, 0.045D);
    }

    public static double starChainFlailDamageMultiplier() {
        return getDouble(COMMON.starChainFlailDamageMultiplier, 0.90D);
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
        final ForgeConfigSpec.BooleanValue includeModdedChests;
        final ForgeConfigSpec.BooleanValue enableMobDrops;
        final ForgeConfigSpec.DoubleValue mobDropChance;
        final ForgeConfigSpec.DoubleValue bossDropChance;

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

        final ForgeConfigSpec.DoubleValue etherealBladesDamageMultiplier;
        final ForgeConfigSpec.DoubleValue etherealBladesRange;
        final ForgeConfigSpec.IntValue etherealBladesHitDelayTicks;

        final ForgeConfigSpec.BooleanValue airSwingEnabled;
        final ForgeConfigSpec.DoubleValue severedCourtRadius;
        final ForgeConfigSpec.IntValue severedCourtPeriodTicks;
        final ForgeConfigSpec.IntValue severedCourtRoundRobinEveryRounds;
        final ForgeConfigSpec.IntValue severedCourtDurationTicks;
        final ForgeConfigSpec.DoubleValue severedCourtDamageMultiplier;
        final ForgeConfigSpec.IntValue severedCourtMaxTargets;
        final ForgeConfigSpec.DoubleValue severedCourtBladeScaleMultiplier;
        final ForgeConfigSpec.DoubleValue severedCourtBladeDamageMultiplier;
        final ForgeConfigSpec.DoubleValue severedCourtPassiveBladeMultiplier;
        final ForgeConfigSpec.IntValue severedCourtResonanceBudget;

        final ForgeConfigSpec.IntValue spindleMaxStacks;
        final ForgeConfigSpec.IntValue spindleDurationTicks;
        final ForgeConfigSpec.IntValue spindleActiveHitGain;
        final ForgeConfigSpec.IntValue spindleDerivedGainIntervalTicks;
        final ForgeConfigSpec.IntValue spindleMaxGainPerRootAttack;
        final ForgeConfigSpec.DoubleValue spindleBeamRange;
        final ForgeConfigSpec.DoubleValue spindleDamageMultiplier;
        final ForgeConfigSpec.DoubleValue spindleBeamBaseRadius;
        final ForgeConfigSpec.DoubleValue spindleBeamRadiusPerRatio;

        final ForgeConfigSpec.DoubleValue rimeCleaveRange;
        final ForgeConfigSpec.DoubleValue rimeCleaveDamageMultiplier;
        final ForgeConfigSpec.DoubleValue rimeCleaveSecondDamageMultiplier;
        final ForgeConfigSpec.IntValue rimeCleaveDelayTicks;
        final ForgeConfigSpec.IntValue rimeCleaveSlowTicks;
        final ForgeConfigSpec.DoubleValue rimeCleaveRadius;

        final ForgeConfigSpec.DoubleValue crimsonBrandRange;
        final ForgeConfigSpec.DoubleValue crimsonBrandDamageMultiplier;
        final ForgeConfigSpec.IntValue crimsonBrandMaxStacks;
        final ForgeConfigSpec.IntValue crimsonBrandDurationTicks;
        final ForgeConfigSpec.IntValue crimsonBrandBleedIntervalTicks;
        final ForgeConfigSpec.DoubleValue crimsonBrandBleedDamageMultiplier;
        final ForgeConfigSpec.DoubleValue crimsonBrandBurstDamageMultiplier;
        final ForgeConfigSpec.DoubleValue crimsonBrandBurstLostHealthRatio;
        final ForgeConfigSpec.DoubleValue crimsonBrandBurstLostHealthCap;
        final ForgeConfigSpec.DoubleValue crimsonBrandBonusMultiplier;
        final ForgeConfigSpec.DoubleValue crimsonBrandRadius;

        final ForgeConfigSpec.DoubleValue verdantGaleRange;
        final ForgeConfigSpec.DoubleValue verdantGaleDamageMultiplier;
        final ForgeConfigSpec.DoubleValue verdantGaleRadius;
        final ForgeConfigSpec.IntValue verdantGalePoisonTicks;
        final ForgeConfigSpec.DoubleValue verdantGaleSpinRadius;
        final ForgeConfigSpec.DoubleValue verdantGaleSpinDamageMultiplier;
        final ForgeConfigSpec.IntValue verdantGaleFirstSpinDelayTicks;
        final ForgeConfigSpec.IntValue verdantGaleSecondSpinDelayTicks;

        final ForgeConfigSpec.DoubleValue starlightFlurryLeaderRange;
        final ForgeConfigSpec.DoubleValue starlightFlurryLeaderConeDegrees;
        final ForgeConfigSpec.DoubleValue starlightFlurryRelayRadius;
        final ForgeConfigSpec.DoubleValue starlightFlurryDamageMultiplier;
        final ForgeConfigSpec.IntValue starlightFlurryClusterIntervalTicks;

        final ForgeConfigSpec.DoubleValue chromaSaberRange;
        final ForgeConfigSpec.DoubleValue chromaSaberDamageMultiplier;
        final ForgeConfigSpec.DoubleValue chromaSaberArcDegrees;

        final ForgeConfigSpec.DoubleValue umbralQuartetRadius;
        final ForgeConfigSpec.DoubleValue umbralQuartetDamageMultiplier;

        final ForgeConfigSpec.BooleanValue gravePactAllowModMobs;
        final ForgeConfigSpec.DoubleValue gravePactClawDamageMultiplier;
        final ForgeConfigSpec.DoubleValue gravePactInfectPerHit;
        final ForgeConfigSpec.IntValue gravePactInfectionTimeoutTicks;
        final ForgeConfigSpec.DoubleValue gravePactBossHealthThreshold;
        final ForgeConfigSpec.DoubleValue gravePactOverflowThreshold;
        final ForgeConfigSpec.DoubleValue gravePactOverflowDamageMultiplier;
        final ForgeConfigSpec.IntValue gravePactRevenantLifetimeTicks;
        final ForgeConfigSpec.IntValue gravePactMaxServantsPerPlayer;
        final ForgeConfigSpec.DoubleValue gravePactServantChainScale;
        final ForgeConfigSpec.IntValue gravePactServantChainBudget;
        final ForgeConfigSpec.IntValue gravePactServantAttackCooldownTicks;
        final ForgeConfigSpec.IntValue gravePactAuraIntervalTicks;

        final ForgeConfigSpec.IntValue sporeLanternSpawnIntervalTicks;
        final ForgeConfigSpec.IntValue sporeLanternMaxSpores;
        final ForgeConfigSpec.DoubleValue sporeLanternScanRadius;
        final ForgeConfigSpec.DoubleValue sporeLanternBurstRadius;
        final ForgeConfigSpec.DoubleValue sporeLanternDamageMultiplier;
        final ForgeConfigSpec.IntValue sporeLanternPoisonTicks;
        final ForgeConfigSpec.IntValue sporeLanternChainBudget;
        final ForgeConfigSpec.DoubleValue sporeLanternChainScale;

        final ForgeConfigSpec.IntValue abyssalTendrilSpawnIntervalTicks;
        final ForgeConfigSpec.IntValue abyssalTendrilMaxTendrils;
        final ForgeConfigSpec.DoubleValue abyssalTendrilSlamDamageMultiplier;
        final ForgeConfigSpec.DoubleValue abyssalTendrilSlamLength;
        final ForgeConfigSpec.DoubleValue abyssalTendrilSlamWidth;
        final ForgeConfigSpec.IntValue abyssalTendrilSlamCooldownTicks;
        final ForgeConfigSpec.IntValue abyssalTendrilChainBudget;
        final ForgeConfigSpec.DoubleValue abyssalTendrilSearchRadius;
        final ForgeConfigSpec.DoubleValue abyssalTendrilLeashRadius;

        final ForgeConfigSpec.IntValue crimsonReturnBatCount;
        final ForgeConfigSpec.DoubleValue crimsonReturnBatDamageMultiplier;
        final ForgeConfigSpec.DoubleValue crimsonReturnBatHeal;

        final ForgeConfigSpec.IntValue nectarStingBeeCount;
        final ForgeConfigSpec.DoubleValue nectarStingBeeDamageMultiplier;
        final ForgeConfigSpec.IntValue nectarStingPoisonTicks;
        final ForgeConfigSpec.DoubleValue nectarStingChainMultiplier;
        final ForgeConfigSpec.IntValue nectarStingLifespanTicks;
        final ForgeConfigSpec.IntValue beeSwarmMaxPerPlayer;
        final ForgeConfigSpec.IntValue beeSwarmChainBudget;
        final ForgeConfigSpec.DoubleValue beeSwarmOrbitRadius;
        final ForgeConfigSpec.DoubleValue beeSwarmStingRadius;
        final ForgeConfigSpec.IntValue furyHiveSpawnIntervalTicks;
        final ForgeConfigSpec.DoubleValue furyHiveAngrySpeedMultiplier;
        final ForgeConfigSpec.DoubleValue furyHiveAngryDamageMultiplier;
        final ForgeConfigSpec.IntValue furyHiveSplitCount;

        final ForgeConfigSpec.DoubleValue sunderPlumeDiveDamageMultiplier;
        final ForgeConfigSpec.DoubleValue sunderPlumeArmorShred;
        final ForgeConfigSpec.DoubleValue sunderPlumeVulnerabilityBonus;
        final ForgeConfigSpec.IntValue sunderPlumeMarkDurationTicks;
        final ForgeConfigSpec.DoubleValue sunderPlumeSearchRange;

        final ForgeConfigSpec.DoubleValue fearFleeDistance;
        final ForgeConfigSpec.IntValue fearRepathIntervalTicks;
        final ForgeConfigSpec.DoubleValue sandmawJawsDamageMultiplier;
        final ForgeConfigSpec.DoubleValue sandmawJawsClampRadius;
        final ForgeConfigSpec.DoubleValue sandmawJawsEruptRadius;
        final ForgeConfigSpec.IntValue sandmawJawsSlowTicks;
        final ForgeConfigSpec.IntValue sandmawJawsSuppressImmunityTicks;
        final ForgeConfigSpec.DoubleValue quicksandVortexRadius;
        final ForgeConfigSpec.IntValue quicksandVortexDurationTicks;
        final ForgeConfigSpec.IntValue quicksandVortexPulseIntervalTicks;
        final ForgeConfigSpec.IntValue quicksandVortexFxIntervalTicks;
        final ForgeConfigSpec.DoubleValue quicksandVortexDamageMultiplier;
        final ForgeConfigSpec.DoubleValue quicksandVortexPullAccel;
        final ForgeConfigSpec.DoubleValue quicksandVortexMaxPullSpeed;
        final ForgeConfigSpec.IntValue quicksandVortexChainBudget;
        final ForgeConfigSpec.IntValue quicksandVortexMaxDispatches;
        final ForgeConfigSpec.DoubleValue dreadVisageRadius;
        final ForgeConfigSpec.DoubleValue dreadVisageDamageMultiplier;
        final ForgeConfigSpec.IntValue dreadVisageFearDurationTicks;
        final ForgeConfigSpec.IntValue dreadVisageFearImmunityTicks;
        final ForgeConfigSpec.DoubleValue crimsonTetherRadius;
        final ForgeConfigSpec.IntValue crimsonTetherMaxTargets;
        final ForgeConfigSpec.IntValue crimsonTetherDelayTicks;
        final ForgeConfigSpec.DoubleValue crimsonTetherDamageMultiplier;
        final ForgeConfigSpec.DoubleValue crimsonTetherCollisionBonusPerExtra;
        final ForgeConfigSpec.IntValue crimsonTetherStunTicks;
        final ForgeConfigSpec.IntValue crimsonTetherStunImmunityTicks;
        final ForgeConfigSpec.DoubleValue crimsonTetherPullSpeed;
        final ForgeConfigSpec.IntValue crimsonTetherChainBudget;
        final ForgeConfigSpec.DoubleValue thunderclapPalmDamageMultiplier;
        final ForgeConfigSpec.DoubleValue thunderclapPalmSlapDamageMultiplier;
        final ForgeConfigSpec.DoubleValue thunderclapPalmCollateralMultiplier;
        final ForgeConfigSpec.DoubleValue thunderclapPalmLaunchSpeed;
        final ForgeConfigSpec.DoubleValue thunderclapPalmLaunchVertical;
        final ForgeConfigSpec.IntValue thunderclapPalmFlightTicks;
        final ForgeConfigSpec.IntValue thunderclapPalmImpactStunTicks;
        final ForgeConfigSpec.IntValue thunderclapPalmStunImmunityTicks;
        final ForgeConfigSpec.IntValue thunderclapPalmSilenceDurationTicks;
        final ForgeConfigSpec.IntValue thunderclapPalmSilenceImmunityTicks;
        final ForgeConfigSpec.IntValue thunderclapPalmChainBudget;
        final ForgeConfigSpec.DoubleValue glacierSurgeRange;
        final ForgeConfigSpec.DoubleValue glacierSurgeRadius;
        final ForgeConfigSpec.IntValue glacierSurgeSegments;
        final ForgeConfigSpec.DoubleValue glacierSurgeStartDamageMultiplier;
        final ForgeConfigSpec.DoubleValue glacierSurgeEndDamageMultiplier;
        final ForgeConfigSpec.IntValue glacierSurgeSlowTicks;
        final ForgeConfigSpec.DoubleValue glacierSurgeLift;
        final ForgeConfigSpec.IntValue glacierSurgeChainBudget;
        final ForgeConfigSpec.DoubleValue magmaCraterRadius;
        final ForgeConfigSpec.DoubleValue magmaCraterHeight;
        final ForgeConfigSpec.IntValue magmaCraterChargeDelayTicks;
        final ForgeConfigSpec.DoubleValue magmaCraterDamageMultiplier;
        final ForgeConfigSpec.IntValue magmaCraterBurnTicks;
        final ForgeConfigSpec.IntValue magmaCraterChainBudget;
        final ForgeConfigSpec.IntValue breakerCleaveCooldownTicks;
        final ForgeConfigSpec.IntValue breakerCleaveMissCooldownTicks;
        final ForgeConfigSpec.DoubleValue breakerCleaveHighHealthThreshold;
        final ForgeConfigSpec.DoubleValue breakerCleaveHighHealthBonusMultiplier;
        final ForgeConfigSpec.DoubleValue breakerCleaveDamageMultiplier;
        final ForgeConfigSpec.DoubleValue breakerCleaveRange;
        final ForgeConfigSpec.DoubleValue breakerCleaveWidth;
        final ForgeConfigSpec.IntValue breakerCleaveDropDelayTicks;
        final ForgeConfigSpec.IntValue breakerCleaveStunTicks;
        final ForgeConfigSpec.IntValue breakerCleaveStunImmunityTicks;
        final ForgeConfigSpec.DoubleValue excaliburArcRadius;
        final ForgeConfigSpec.DoubleValue excaliburArcArcDegrees;
        final ForgeConfigSpec.DoubleValue excaliburArcDamageMultiplier;
        final ForgeConfigSpec.DoubleValue excaliburArcUndeadMultiplier;
        final ForgeConfigSpec.DoubleValue excaliburArcShieldAmount;
        final ForgeConfigSpec.IntValue excaliburArcShieldDurationTicks;
        final ForgeConfigSpec.DoubleValue excaliburArcAegisRadius;
        final ForgeConfigSpec.DoubleValue trueUmbralRingRadius;
        final ForgeConfigSpec.DoubleValue trueUmbralRingDamageMultiplier;
        final ForgeConfigSpec.DoubleValue trueUmbralDiscRange;
        final ForgeConfigSpec.DoubleValue trueUmbralDiscStepSpeed;
        final ForgeConfigSpec.DoubleValue trueUmbralDiscRadius;
        final ForgeConfigSpec.DoubleValue trueUmbralDiscDamageMultiplier;
        final ForgeConfigSpec.IntValue trueUmbralDiscChainBudget;
        final ForgeConfigSpec.DoubleValue trueExcaliburArcRadius;
        final ForgeConfigSpec.DoubleValue trueExcaliburArcArcDegrees;
        final ForgeConfigSpec.DoubleValue trueExcaliburArcThickness;
        final ForgeConfigSpec.DoubleValue trueExcaliburArcDamageMultiplier;
        final ForgeConfigSpec.DoubleValue trueExcaliburArcUndeadMultiplier;
        final ForgeConfigSpec.DoubleValue trueExcaliburArcShieldAmount;
        final ForgeConfigSpec.IntValue trueExcaliburArcShieldDurationTicks;
        final ForgeConfigSpec.DoubleValue trueExcaliburArcAegisRadius;
        final ForgeConfigSpec.IntValue terraBladeComboCooldownTicks;
        final ForgeConfigSpec.IntValue terraBladeComboRetentionTicks;
        final ForgeConfigSpec.DoubleValue terraBladeSlashRadius;
        final ForgeConfigSpec.DoubleValue terraBladeSlashDamageMultiplier;
        final ForgeConfigSpec.DoubleValue terraBladeSpinRadius;
        final ForgeConfigSpec.DoubleValue terraBladeSpinDamageMultiplier;
        final ForgeConfigSpec.IntValue terraBladeBeamCount;
        final ForgeConfigSpec.DoubleValue terraBladeBeamRange;
        final ForgeConfigSpec.DoubleValue terraBladeBeamDamageMultiplier;
        final ForgeConfigSpec.DoubleValue terraBladeCrescentRange;
        final ForgeConfigSpec.DoubleValue terraBladeCrescentRadius;
        final ForgeConfigSpec.DoubleValue terraBladeCrescentDamageMultiplier;
        final ForgeConfigSpec.IntValue terraBladeChainBudget;
        final ForgeConfigSpec.DoubleValue horsemanSlashRange;
        final ForgeConfigSpec.DoubleValue horsemanSlashRadius;
        final ForgeConfigSpec.DoubleValue horsemanSlashDamageMultiplier;
        final ForgeConfigSpec.IntValue horsemanPumpkinLifetimeTicks;
        final ForgeConfigSpec.IntValue horsemanPumpkinMaxRetargets;
        final ForgeConfigSpec.DoubleValue horsemanPumpkinRetargetRadius;
        final ForgeConfigSpec.IntValue horsemanPumpkinIgniteTicks;
        final ForgeConfigSpec.DoubleValue horsemanPumpkinSpawnHeightMin;
        final ForgeConfigSpec.DoubleValue horsemanPumpkinSpawnHeightMax;
        final ForgeConfigSpec.DoubleValue horsemanPumpkinDamageMultiplier;
        final ForgeConfigSpec.DoubleValue horsemanPumpkinRadius;
        final ForgeConfigSpec.DoubleValue horsemanPumpkinSpeed;
        final ForgeConfigSpec.IntValue horsemanChainBudget;
        final ForgeConfigSpec.DoubleValue festiveStarRange;
        final ForgeConfigSpec.DoubleValue festiveBaubleInterval;
        final ForgeConfigSpec.IntValue festiveBaubleTrailCount;
        final ForgeConfigSpec.IntValue festiveTrailingBaubleCount;
        final ForgeConfigSpec.DoubleValue festiveStarDamageMultiplier;
        final ForgeConfigSpec.DoubleValue festiveBaubleGravity;
        final ForgeConfigSpec.DoubleValue festiveBaubleRadius;
        final ForgeConfigSpec.DoubleValue festiveBaubleDamageMultiplier;
        final ForgeConfigSpec.DoubleValue festiveTrailingHeightMax;
        final ForgeConfigSpec.IntValue festiveChainBudget;
        final ForgeConfigSpec.IntValue starWrathMeteorCount;
        final ForgeConfigSpec.IntValue starWrathMeteorIntervalTicks;
        final ForgeConfigSpec.DoubleValue starWrathMeteorDamageMultiplier;
        final ForgeConfigSpec.DoubleValue starWrathBurstRadius;
        final ForgeConfigSpec.DoubleValue starWrathBurstDamageMultiplier;
        final ForgeConfigSpec.DoubleValue starWrathDesiredHeight;
        final ForgeConfigSpec.DoubleValue starWrathMinClearance;
        final ForgeConfigSpec.IntValue starWrathMeteorFallTicks;
        final ForgeConfigSpec.IntValue starWrathChainBudget;
        final ForgeConfigSpec.IntValue meowPrismMaxBounces;
        final ForgeConfigSpec.IntValue meowPrismMaxBouncesPerTick;
        final ForgeConfigSpec.DoubleValue meowPrismSpeed;
        final ForgeConfigSpec.DoubleValue meowPrismGravity;
        final ForgeConfigSpec.DoubleValue meowPrismRadius;
        final ForgeConfigSpec.IntValue meowPrismMaxTicks;
        final ForgeConfigSpec.DoubleValue meowPrismDamageMultiplier;
        final ForgeConfigSpec.DoubleValue meowPrismBounceRadius;
        final ForgeConfigSpec.DoubleValue meowPrismBounceDamageMultiplier;
        final ForgeConfigSpec.IntValue meowChainBudget;
        final ForgeConfigSpec.IntValue zenithChorusSwordCount;
        final ForgeConfigSpec.IntValue zenithChorusLaunchIntervalTicks;
        final ForgeConfigSpec.DoubleValue zenithChorusRange;
        final ForgeConfigSpec.DoubleValue zenithChorusOrbitRadius;
        final ForgeConfigSpec.IntValue zenithChorusOrbitTicks;
        final ForgeConfigSpec.IntValue zenithChorusSliceIntervalTicks;
        final ForgeConfigSpec.DoubleValue zenithChorusSliceRadius;
        final ForgeConfigSpec.DoubleValue zenithChorusDamageMultiplier;
        final ForgeConfigSpec.IntValue zenithChorusChainBudget;
        final ForgeConfigSpec.IntValue yoyoGloveMaxYoyos;
        final ForgeConfigSpec.IntValue yoyoGloveMaxCounterweights;
        final ForgeConfigSpec.IntValue yoyoContactCooldownTicks;
        final ForgeConfigSpec.IntValue yoyoChainMicroCooldownTicks;
        final ForgeConfigSpec.DoubleValue yoyoOrbitRadius;
        final ForgeConfigSpec.DoubleValue yoyoDamageMultiplier;
        final ForgeConfigSpec.IntValue yoyoEmeraldHitInterval;
        final ForgeConfigSpec.IntValue yoyoHellfireIgniteTicks;
        final ForgeConfigSpec.IntValue yoyoFrostSlowTicks;
        final ForgeConfigSpec.DoubleValue yoyoCrimsonHealCap;
        final ForgeConfigSpec.IntValue yoyoCrimsonHealWindowTicks;
        final ForgeConfigSpec.DoubleValue yoyoBreakerVulnerabilityBonus;
        final ForgeConfigSpec.IntValue yoyoBreakerVulnerabilityTicks;
        final ForgeConfigSpec.IntValue lunarChakramMaxSecondary;
        final ForgeConfigSpec.IntValue lunarChakramIdleDecayTicks;
        final ForgeConfigSpec.IntValue lunarChakramForceRecallTicks;
        final ForgeConfigSpec.DoubleValue lunarChakramSheathDistance;
        final ForgeConfigSpec.DoubleValue lunarChakramRange;
        final ForgeConfigSpec.DoubleValue lunarChakramOutboundSpeed;
        final ForgeConfigSpec.DoubleValue lunarChakramDamageMultiplier;
        final ForgeConfigSpec.DoubleValue lunarChakramSecondaryMultiplier;
        final ForgeConfigSpec.IntValue prismRibbonMarkDurationTicks;
        final ForgeConfigSpec.DoubleValue prismRibbonMarkDamageBonus;
        final ForgeConfigSpec.IntValue prismRibbonPierceCooldownTicks;
        final ForgeConfigSpec.DoubleValue prismRibbonRange;
        final ForgeConfigSpec.IntValue prismRibbonGlideTicks;
        final ForgeConfigSpec.DoubleValue prismRibbonDamageMultiplier;
        final ForgeConfigSpec.DoubleValue starChainFlailMaxRopeLength;
        final ForgeConfigSpec.IntValue starChainFlailMaxLifetimeTicks;
        final ForgeConfigSpec.IntValue starChainFlailPulseIntervalTicks;
        final ForgeConfigSpec.IntValue starChainFlailTautCooldownTicks;
        final ForgeConfigSpec.DoubleValue starChainFlailSweepRadius;
        final ForgeConfigSpec.DoubleValue starChainFlailMaxTeleportDistance;
        final ForgeConfigSpec.DoubleValue starChainFlailGravity;
        final ForgeConfigSpec.DoubleValue starChainFlailDamageMultiplier;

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
                    .comment("Total charge required to trigger Full-Chord Overdrive (v0.6.0 default 6).")
                    .defineInRange("maxCharge", 6, 2, 12);
            chargePerActiveHit = builder
                    .comment("Charge gained per active player attack trigger.")
                    .defineInRange("chargePerActiveHit", 1, 1, 6);
            durationTicks = builder
                    .comment("Duration of Full-Chord Overdrive in ticks (20 ticks = 1s).")
                    .defineInRange("durationTicks", 100, 20, 600);
            builder.pop();

            builder.comment("Chest & mob loot acquisition settings for modpack authors.").push("loot");
            enableChestLoot = builder
                    .comment("Enable Chord relic injection into exploration chest loot tables.")
                    .define("enableChestLoot", true);
            chestLootChance = builder
                    .comment("Per-chest chance for the Chord relic loot pool to roll.")
                    .defineInRange("chestLootChance", 0.18D, 0.01D, 1.0D);
            includeModdedChests = builder
                    .comment("When true, automatically injects into all vanilla and modded loot tables whose path contains 'chests/' (excluding village/starter/bonus chests). When false, restricts injection to the 10 core vanilla exploration chests.")
                    .define("includeModdedChests", true);
            enableMobDrops = builder
                    .comment("Allow hostile mobs and bosses slain directly by a player to drop a random Chord relic.")
                    .define("enableMobDrops", true);
            mobDropChance = builder
                    .comment("Base drop chance for hostile mobs slain by a player (0.008 = 0.8%, +0.3% per Looting level).")
                    .defineInRange("mobDropChance", 0.008D, 0.0D, 1.0D);
            bossDropChance = builder
                    .comment("Base drop chance for bosses (#forge:bosses, Ender Dragon, Wither, Warden, Elder Guardian) slain by a player (0.75 = 75%, +5% per Looting level).")
                    .defineInRange("bossDropChance", 0.75D, 0.0D, 1.0D);
            builder.pop();

            builder.comment("Relic-related settings.").push("relics");
            builder.comment("Independent enable switches for all sixty-two Chord relics.").push("enabled");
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

            etherealBladesDamageMultiplier = builder
                    .comment("Ethereal Blades arc slash damage multiplier per blade.")
                    .defineInRange("etherealBladesDamageMultiplier", 0.42D, 0.05D, 5.0D);
            etherealBladesRange = builder
                    .comment("Ethereal Blades per-blade candidate search range.")
                    .defineInRange("etherealBladesRange", 12.0D, 3.0D, 24.0D);
            etherealBladesHitDelayTicks = builder
                    .comment("Ticks between an Ethereal Blade launch and its arc slash impact.")
                    .defineInRange("etherealBladesHitDelayTicks", 7, 1, 40);

            airSwingEnabled = builder
                    .comment("Master switch for charged melee air-swing chain starters.")
                    .define("airSwingEnabled", true);
            severedCourtRadius = builder
                    .comment("Severed Court domain radius in blocks.")
                    .defineInRange("severedCourtRadius", 11.0D, 4.0D, 24.0D);
            severedCourtPeriodTicks = builder
                    .comment("Severed Court domain slash period in ticks.")
                    .defineInRange("severedCourtPeriodTicks", 6, 1, 40);
            severedCourtRoundRobinEveryRounds = builder
                    .comment("Trigger one controlled blade resonance every N domain slash rounds.")
                    .defineInRange("severedCourtRoundRobinEveryRounds", 2, 1, 8);
            severedCourtDurationTicks = builder
                    .comment("Severed Court domain duration in ticks when it takes over a Full-Chord window.")
                    .defineInRange("severedCourtDurationTicks", 100, 20, 600);
            severedCourtDamageMultiplier = builder
                    .comment("Severed Court periodic slash damage multiplier of base damage.")
                    .defineInRange("severedCourtDamageMultiplier", 0.28D, 0.02D, 2.0D);
            severedCourtMaxTargets = builder
                    .comment("Maximum targets hit per Severed Court slash round.")
                    .defineInRange("severedCourtMaxTargets", 6, 1, 16);
            severedCourtBladeScaleMultiplier = builder
                    .comment("Scale multiplier granted to player-swung blade relics during Severed Court.")
                    .defineInRange("severedCourtBladeScaleMultiplier", 1.30D, 1.0D, 2.0D);
            severedCourtBladeDamageMultiplier = builder
                    .comment("Damage multiplier granted to player-swung blade relics during Severed Court.")
                    .defineInRange("severedCourtBladeDamageMultiplier", 1.45D, 1.0D, 3.0D);
            severedCourtPassiveBladeMultiplier = builder
                    .comment("Passive boost applied to later blade relics when Severed Court is passed in a normal chain.")
                    .defineInRange("severedCourtPassiveBladeMultiplier", 1.10D, 1.0D, 1.5D);
            severedCourtResonanceBudget = builder
                    .comment("Shared branch budget for one controlled domain round-robin blade resonance.")
                    .defineInRange("severedCourtResonanceBudget", 4, 0, 16);

            spindleMaxStacks = builder
                    .comment("Maximum Hollow Spindle layers.")
                    .defineInRange("spindleMaxStacks", 8, 1, 16);
            spindleDurationTicks = builder
                    .comment("Hollow Spindle weave countdown duration in ticks (60 = 3.0s).")
                    .defineInRange("spindleDurationTicks", 60, 10, 200);
            spindleActiveHitGain = builder
                    .comment("Hollow Spindle layers gained from a direct active player hit.")
                    .defineInRange("spindleActiveHitGain", 2, 0, 8);
            spindleDerivedGainIntervalTicks = builder
                    .comment("Minimum ticks between derived-chain Hollow Spindle layer gains.")
                    .defineInRange("spindleDerivedGainIntervalTicks", 6, 1, 40);
            spindleMaxGainPerRootAttack = builder
                    .comment("Maximum Hollow Spindle layers one rootAttackId may contribute.")
                    .defineInRange("spindleMaxGainPerRootAttack", 3, 0, 16);
            spindleBeamRange = builder
                    .comment("Hollow Spindle release beam length in blocks.")
                    .defineInRange("spindleBeamRange", 16.0D, 4.0D, 32.0D);
            spindleDamageMultiplier = builder
                    .comment("Hollow Spindle release beam damage multiplier before charge ratio scaling.")
                    .defineInRange("spindleDamageMultiplier", 0.85D, 0.05D, 5.0D);
            spindleBeamBaseRadius = builder
                    .comment("Hollow Spindle beam radius at minimum charge.")
                    .defineInRange("spindleBeamBaseRadius", 1.2D, 0.3D, 6.0D);
            spindleBeamRadiusPerRatio = builder
                    .comment("Additional Hollow Spindle beam radius at full charge.")
                    .defineInRange("spindleBeamRadiusPerRatio", 2.4D, 0.0D, 8.0D);

            rimeCleaveRange = builder
                    .comment("Rime Cleave prismatic ice blade reach in blocks.")
                    .defineInRange("rimeCleaveRange", 11.0D, 2.0D, 24.0D);
            rimeCleaveDamageMultiplier = builder
                    .comment("Rime Cleave immediate cutting damage multiplier.")
                    .defineInRange("rimeCleaveDamageMultiplier", 0.65D, 0.05D, 5.0D);
            rimeCleaveSecondDamageMultiplier = builder
                    .comment("Rime Cleave delayed ice-shard burst damage multiplier.")
                    .defineInRange("rimeCleaveSecondDamageMultiplier", 0.55D, 0.05D, 5.0D);
            rimeCleaveDelayTicks = builder
                    .comment("Ticks between Rime Cleave slash and ice-shard burst (5 = 0.25s).")
                    .defineInRange("rimeCleaveDelayTicks", 5, 1, 20);
            rimeCleaveSlowTicks = builder
                    .comment("Rime Cleave brief slow duration in ticks.")
                    .defineInRange("rimeCleaveSlowTicks", 30, 0, 100);
            rimeCleaveRadius = builder
                    .comment("Rime Cleave corridor radius before scale.")
                    .defineInRange("rimeCleaveRadius", 1.5D, 0.3D, 6.0D);

            crimsonBrandRange = builder
                    .comment("Crimson Brand heavy slash reach in blocks.")
                    .defineInRange("crimsonBrandRange", 8.0D, 2.0D, 20.0D);
            crimsonBrandDamageMultiplier = builder
                    .comment("Crimson Brand slash damage multiplier.")
                    .defineInRange("crimsonBrandDamageMultiplier", 0.95D, 0.05D, 5.0D);
            crimsonBrandMaxStacks = builder
                    .comment("Crimson Brand stacks required for the blood burst.")
                    .defineInRange("crimsonBrandMaxStacks", 5, 1, 10);
            crimsonBrandDurationTicks = builder
                    .comment("Crimson Brand stack expiration in ticks (160 = 8s).")
                    .defineInRange("crimsonBrandDurationTicks", 160, 20, 600);
            crimsonBrandBleedIntervalTicks = builder
                    .comment("Ticks between light Crimson Brand bleed ticks.")
                    .defineInRange("crimsonBrandBleedIntervalTicks", 20, 5, 100);
            crimsonBrandBleedDamageMultiplier = builder
                    .comment("Light bleed damage multiplier per bleed tick.")
                    .defineInRange("crimsonBrandBleedDamageMultiplier", 0.06D, 0.01D, 1.0D);
            crimsonBrandBurstDamageMultiplier = builder
                    .comment("Crimson Brand full-stack burst damage multiplier.")
                    .defineInRange("crimsonBrandBurstDamageMultiplier", 1.60D, 0.1D, 8.0D);
            crimsonBrandBurstLostHealthRatio = builder
                    .comment("Burst bonus as a ratio of the target's missing health.")
                    .defineInRange("crimsonBrandBurstLostHealthRatio", 0.12D, 0.0D, 1.0D);
            crimsonBrandBurstLostHealthCap = builder
                    .comment("Absolute cap on the missing-health burst bonus to prevent boss one-shots.")
                    .defineInRange("crimsonBrandBurstLostHealthCap", 12.0D, 0.0D, 100.0D);
            crimsonBrandBonusMultiplier = builder
                    .comment("Chain damage bonus passed to downstream relics after a Crimson Brand burst.")
                    .defineInRange("crimsonBrandBonusMultiplier", 1.65D, 1.0D, 3.0D);
            crimsonBrandRadius = builder
                    .comment("Crimson Brand slash corridor radius before scale.")
                    .defineInRange("crimsonBrandRadius", 1.5D, 0.3D, 6.0D);

            verdantGaleRange = builder
                    .comment("Verdant Gale piercing leaf blade reach in blocks.")
                    .defineInRange("verdantGaleRange", 10.0D, 2.0D, 24.0D);
            verdantGaleDamageMultiplier = builder
                    .comment("Verdant Gale fly-through damage multiplier.")
                    .defineInRange("verdantGaleDamageMultiplier", 0.80D, 0.05D, 5.0D);
            verdantGaleRadius = builder
                    .comment("Verdant Gale fly-through corridor radius before scale.")
                    .defineInRange("verdantGaleRadius", 1.5D, 0.3D, 6.0D);
            verdantGalePoisonTicks = builder
                    .comment("Verdant Gale poison duration in ticks (60 = 3s).")
                    .defineInRange("verdantGalePoisonTicks", 60, 0, 200);
            verdantGaleSpinRadius = builder
                    .comment("Verdant Gale end-point spinning radius before scale.")
                    .defineInRange("verdantGaleSpinRadius", 2.6D, 0.5D, 8.0D);
            verdantGaleSpinDamageMultiplier = builder
                    .comment("Verdant Gale each end-spin cut damage multiplier.")
                    .defineInRange("verdantGaleSpinDamageMultiplier", 0.55D, 0.05D, 5.0D);
            verdantGaleFirstSpinDelayTicks = builder
                    .comment("Ticks from cast to the first Verdant Gale end spin.")
                    .defineInRange("verdantGaleFirstSpinDelayTicks", 14, 1, 60);
            verdantGaleSecondSpinDelayTicks = builder
                    .comment("Ticks from cast to the second Verdant Gale end spin.")
                    .defineInRange("verdantGaleSecondSpinDelayTicks", 18, 2, 80);

            starlightFlurryLeaderRange = builder
                    .comment("Starlight Flurry leader cone reach in blocks.")
                    .defineInRange("starlightFlurryLeaderRange", 5.5D, 1.0D, 16.0D);
            starlightFlurryLeaderConeDegrees = builder
                    .comment("Starlight Flurry leader cone full angle in degrees.")
                    .defineInRange("starlightFlurryLeaderConeDegrees", 60.0D, 10.0D, 180.0D);
            starlightFlurryRelayRadius = builder
                    .comment("Starlight Flurry relay needle-rain sphere radius in blocks.")
                    .defineInRange("starlightFlurryRelayRadius", 3.2D, 0.5D, 10.0D);
            starlightFlurryDamageMultiplier = builder
                    .comment("Starlight Flurry per-cluster damage multiplier before harmonic scaling.")
                    .defineInRange("starlightFlurryDamageMultiplier", 0.75D, 0.05D, 5.0D);
            starlightFlurryClusterIntervalTicks = builder
                    .comment("Ticks between Starlight Flurry damage clusters (0 / 6 / 12 by default).")
                    .defineInRange("starlightFlurryClusterIntervalTicks", 6, 2, 20);

            chromaSaberRange = builder
                    .comment("Chroma Saber melee arc reach in blocks.")
                    .defineInRange("chromaSaberRange", 3.8D, 1.0D, 8.0D);
            chromaSaberDamageMultiplier = builder
                    .comment("Chroma Saber arc slash damage multiplier.")
                    .defineInRange("chromaSaberDamageMultiplier", 1.0D, 0.05D, 5.0D);
            chromaSaberArcDegrees = builder
                    .comment("Chroma Saber forward arc full angle in degrees.")
                    .defineInRange("chromaSaberArcDegrees", 120.0D, 30.0D, 360.0D);

            umbralQuartetRadius = builder
                    .comment("Umbral Quartet 360-degree ring radius in blocks.")
                    .defineInRange("umbralQuartetRadius", 4.5D, 1.0D, 12.0D);
            umbralQuartetDamageMultiplier = builder
                    .comment("Umbral Quartet single combined damage multiplier.")
                    .defineInRange("umbralQuartetDamageMultiplier", 1.35D, 0.1D, 6.0D);

            // v0.7.0 "万灵与兽潮"
            gravePactAllowModMobs = builder
                    .comment("Safety gate (default false = strategy A): only #chord:revenant_whitelist mobs may same-type revive. "
                            + "Set true to allow any non-blacklisted standard Mob (never Boss, PartEntity or passengers).")
                    .define("gravePactAllowModMobs", false);
            gravePactClawDamageMultiplier = builder
                    .comment("Grave Pact claw damage multiplier.")
                    .defineInRange("gravePactClawDamageMultiplier", 0.55D, 0.05D, 5.0D);
            gravePactInfectPerHit = builder
                    .comment("Absolute health infection added per Grave Pact hit before scale/damage multipliers.")
                    .defineInRange("gravePactInfectPerHit", 4.0D, 0.5D, 100.0D);
            gravePactInfectionTimeoutTicks = builder
                    .comment("Grave Pact infection expiry in ticks (160 = 8s).")
                    .defineInRange("gravePactInfectionTimeoutTicks", 160, 20, 600);
            gravePactBossHealthThreshold = builder
                    .comment("Targets with max health above this value cannot be executed by Grave Pact.")
                    .defineInRange("gravePactBossHealthThreshold", 180.0D, 20.0D, 2000.0D);
            gravePactOverflowThreshold = builder
                    .comment("Single-target infection threshold for Boss/seal-immune/high-health overflow poison burst.")
                    .defineInRange("gravePactOverflowThreshold", 24.0D, 4.0D, 200.0D);
            gravePactOverflowDamageMultiplier = builder
                    .comment("Grave Pact overflow poison burst damage multiplier of base damage.")
                    .defineInRange("gravePactOverflowDamageMultiplier", 1.4D, 0.1D, 5.0D);
            gravePactRevenantLifetimeTicks = builder
                    .comment("Revenant servant lifetime in ticks (500 = 25s).")
                    .defineInRange("gravePactRevenantLifetimeTicks", 500, 40, 2400);
            gravePactMaxServantsPerPlayer = builder
                    .comment("Maximum simultaneous Grave Pact servants per owner.")
                    .defineInRange("gravePactMaxServantsPerPlayer", 4, 1, 16);
            gravePactServantChainScale = builder
                    .comment("Downstream chain scale multiplier triggered by a servant's successful hostile attack.")
                    .defineInRange("gravePactServantChainScale", 0.5D, 0.05D, 1.0D);
            gravePactServantChainBudget = builder
                    .comment("Shared small branch budget for a servant-triggered downstream chain.")
                    .defineInRange("gravePactServantChainBudget", 4, 0, 16);
            gravePactServantAttackCooldownTicks = builder
                    .comment("Per-servant minimum ticks between downstream chain procs (>= 16).")
                    .defineInRange("gravePactServantAttackCooldownTicks", 16, 16, 100);
            gravePactAuraIntervalTicks = builder
                    .comment("Ticks between Grave Pact aura FX renewals.")
                    .defineInRange("gravePactAuraIntervalTicks", 10, 2, 40);

            sporeLanternSpawnIntervalTicks = builder
                    .comment("Spore Lantern natural spore spawn interval in ticks.")
                    .defineInRange("sporeLanternSpawnIntervalTicks", 30, 5, 200);
            sporeLanternMaxSpores = builder
                    .comment("Maximum active Spore Lantern spores per player.")
                    .defineInRange("sporeLanternMaxSpores", 6, 1, 16);
            sporeLanternScanRadius = builder
                    .comment("Spore Lantern passive detection radius in blocks.")
                    .defineInRange("sporeLanternScanRadius", 4.2D, 1.0D, 12.0D);
            sporeLanternBurstRadius = builder
                    .comment("Spore Lantern burst damage radius in blocks.")
                    .defineInRange("sporeLanternBurstRadius", 3.0D, 1.0D, 10.0D);
            sporeLanternDamageMultiplier = builder
                    .comment("Spore Lantern burst damage multiplier.")
                    .defineInRange("sporeLanternDamageMultiplier", 0.55D, 0.05D, 5.0D);
            sporeLanternPoisonTicks = builder
                    .comment("Spore Lantern poison duration in ticks.")
                    .defineInRange("sporeLanternPoisonTicks", 60, 0, 200);
            sporeLanternChainBudget = builder
                    .comment("Shared small branch budget for a passive spore pop downstream chain.")
                    .defineInRange("sporeLanternChainBudget", 4, 0, 16);
            sporeLanternChainScale = builder
                    .comment("Scale multiplier for a passive spore pop downstream chain.")
                    .defineInRange("sporeLanternChainScale", 0.85D, 0.05D, 1.0D);

            abyssalTendrilSpawnIntervalTicks = builder
                    .comment("Abyssal Tendril natural rooting interval in ticks.")
                    .defineInRange("abyssalTendrilSpawnIntervalTicks", 80, 10, 400);
            abyssalTendrilMaxTendrils = builder
                    .comment("Maximum active Abyssal Tendrils per player.")
                    .defineInRange("abyssalTendrilMaxTendrils", 4, 1, 12);
            abyssalTendrilSlamDamageMultiplier = builder
                    .comment("Abyssal Tendril slam damage multiplier.")
                    .defineInRange("abyssalTendrilSlamDamageMultiplier", 0.70D, 0.05D, 5.0D);
            abyssalTendrilSlamLength = builder
                    .comment("Abyssal Tendril slam rectangular band length in blocks.")
                    .defineInRange("abyssalTendrilSlamLength", 6.5D, 2.0D, 12.0D);
            abyssalTendrilSlamWidth = builder
                    .comment("Abyssal Tendril slam rectangular band width in blocks.")
                    .defineInRange("abyssalTendrilSlamWidth", 1.6D, 0.4D, 6.0D);
            abyssalTendrilSlamCooldownTicks = builder
                    .comment("Per-tendril slam cooldown in ticks.")
                    .defineInRange("abyssalTendrilSlamCooldownTicks", 16, 1, 100);
            abyssalTendrilChainBudget = builder
                    .comment("Shared small branch budget for Abyssal Tendril secondary slams.")
                    .defineInRange("abyssalTendrilChainBudget", 4, 0, 16);
            abyssalTendrilSearchRadius = builder
                    .comment("Abyssal Tendril active slam participant search radius around the target.")
                    .defineInRange("abyssalTendrilSearchRadius", 8.5D, 2.0D, 20.0D);
            abyssalTendrilLeashRadius = builder
                    .comment("Abyssal Tendril auto-retract distance from its owner.")
                    .defineInRange("abyssalTendrilLeashRadius", 18.0D, 6.0D, 40.0D);

            crimsonReturnBatCount = builder
                    .comment("Number of blood bats released by Crimson Return.")
                    .defineInRange("crimsonReturnBatCount", 3, 1, 6);
            crimsonReturnBatDamageMultiplier = builder
                    .comment("Crimson Return bat bite damage multiplier.")
                    .defineInRange("crimsonReturnBatDamageMultiplier", 0.45D, 0.05D, 5.0D);
            crimsonReturnBatHeal = builder
                    .comment("Crimson Return heal per returning bat (still capped by maxHealPerRun).")
                    .defineInRange("crimsonReturnBatHeal", 0.8D, 0.0D, 5.0D);

            nectarStingBeeCount = builder
                    .comment("Normal bees spawned per Nectar Sting chain trigger.")
                    .defineInRange("nectarStingBeeCount", 2, 1, 6);
            nectarStingBeeDamageMultiplier = builder
                    .comment("Nectar Sting bee sting damage multiplier.")
                    .defineInRange("nectarStingBeeDamageMultiplier", 0.45D, 0.05D, 5.0D);
            nectarStingPoisonTicks = builder
                    .comment("Nectar Sting bee poison duration in ticks (60 = 3s).")
                    .defineInRange("nectarStingPoisonTicks", 60, 0, 200);
            nectarStingChainMultiplier = builder
                    .comment("Low safe multiplier for the downstream chain continued by a bee sting (0.35x).")
                    .defineInRange("nectarStingChainMultiplier", 0.35D, 0.05D, 1.0D);
            nectarStingLifespanTicks = builder
                    .comment("Bee swarm unit lifespan in ticks (160 = 8s).")
                    .defineInRange("nectarStingLifespanTicks", 160, 20, 600);
            beeSwarmMaxPerPlayer = builder
                    .comment("Hard cap of simultaneous bee swarm units per owner (strict max 18).")
                    .defineInRange("beeSwarmMaxPerPlayer", 18, 1, 18);
            beeSwarmChainBudget = builder
                    .comment("Shared small branch budget for a bee-sting downstream chain.")
                    .defineInRange("beeSwarmChainBudget", 4, 0, 16);
            beeSwarmOrbitRadius = builder
                    .comment("Bee orbit radius around the owner when no enemy is found.")
                    .defineInRange("beeSwarmOrbitRadius", 2.2D, 0.5D, 8.0D);
            beeSwarmStingRadius = builder
                    .comment("Bee sting hit distance threshold.")
                    .defineInRange("beeSwarmStingRadius", 1.1D, 0.3D, 4.0D);
            furyHiveSpawnIntervalTicks = builder
                    .comment("Fury Hive passive normal bee spawn interval in ticks.")
                    .defineInRange("furyHiveSpawnIntervalTicks", 50, 10, 400);
            furyHiveAngrySpeedMultiplier = builder
                    .comment("Fury Hive angry bee speed multiplier.")
                    .defineInRange("furyHiveAngrySpeedMultiplier", 1.35D, 1.0D, 3.0D);
            furyHiveAngryDamageMultiplier = builder
                    .comment("Fury Hive angry bee damage multiplier.")
                    .defineInRange("furyHiveAngryDamageMultiplier", 1.35D, 1.0D, 5.0D);
            furyHiveSplitCount = builder
                    .comment("Number of angry bees split from one effective normal bee sting death.")
                    .defineInRange("furyHiveSplitCount", 2, 1, 4);

            sunderPlumeDiveDamageMultiplier = builder
                    .comment("Sunder Plume dive pierce damage multiplier.")
                    .defineInRange("sunderPlumeDiveDamageMultiplier", 0.95D, 0.05D, 5.0D);
            sunderPlumeArmorShred = builder
                    .comment("Armor shred ratio applied by the fixed UUID transient modifier (0.40 = -40%).")
                    .defineInRange("sunderPlumeArmorShred", 0.40D, 0.0D, 0.90D);
            sunderPlumeVulnerabilityBonus = builder
                    .comment("Independent +damage bonus while the Sunder Plume mark is active (0.20 = +20%).")
                    .defineInRange("sunderPlumeVulnerabilityBonus", 0.20D, 0.0D, 2.0D);
            sunderPlumeMarkDurationTicks = builder
                    .comment("Sunder Plume mark duration in ticks (80 = 4s).")
                    .defineInRange("sunderPlumeMarkDurationTicks", 80, 10, 400);
            sunderPlumeSearchRange = builder
                    .comment("Sunder Plume target acquisition range in blocks.")
                    .defineInRange("sunderPlumeSearchRange", 12.0D, 2.0D, 32.0D);

            // v0.8.0 "沙暴与恐慑"
            fearFleeDistance = builder
                    .comment("Dread Visage feared mobs flee roughly this many blocks away from the fear origin.")
                    .defineInRange("fearFleeDistance", 8.0D, 2.0D, 24.0D);
            fearRepathIntervalTicks = builder
                    .comment("Low-frequency repath interval for feared mobs in ticks.")
                    .defineInRange("fearRepathIntervalTicks", 6, 1, 40);

            sandmawJawsDamageMultiplier = builder
                    .comment("Sandmaw Jaws clamp/eruption damage multiplier.")
                    .defineInRange("sandmawJawsDamageMultiplier", 0.85D, 0.05D, 5.0D);
            sandmawJawsClampRadius = builder
                    .comment("Sandmaw Jaws leader horizontal clamp radius in blocks.")
                    .defineInRange("sandmawJawsClampRadius", 3.2D, 1.0D, 8.0D);
            sandmawJawsEruptRadius = builder
                    .comment("Sandmaw Jaws trailing eruption radius in blocks.")
                    .defineInRange("sandmawJawsEruptRadius", 2.4D, 1.0D, 8.0D);
            sandmawJawsSlowTicks = builder
                    .comment("Sandmaw Jaws suppression slow duration in ticks.")
                    .defineInRange("sandmawJawsSlowTicks", 30, 0, 120);
            sandmawJawsSuppressImmunityTicks = builder
                    .comment("Per-target immunity window after Sandmaw Jaws suppression.")
                    .defineInRange("sandmawJawsSuppressImmunityTicks", 80, 0, 400);

            quicksandVortexRadius = builder
                    .comment("Quicksand Vortex pull field radius in blocks.")
                    .defineInRange("quicksandVortexRadius", 5.5D, 2.0D, 12.0D);
            quicksandVortexDurationTicks = builder
                    .comment("Quicksand Vortex field duration in ticks (100 = 5s).")
                    .defineInRange("quicksandVortexDurationTicks", 100, 20, 300);
            quicksandVortexPulseIntervalTicks = builder
                    .comment("Ticks between Quicksand Vortex erosion pulses.")
                    .defineInRange("quicksandVortexPulseIntervalTicks", 12, 4, 40);
            quicksandVortexFxIntervalTicks = builder
                    .comment("Ticks between Quicksand Vortex FX renewals.")
                    .defineInRange("quicksandVortexFxIntervalTicks", 24, 8, 80);
            quicksandVortexDamageMultiplier = builder
                    .comment("Low Quicksand Vortex pulse damage multiplier.")
                    .defineInRange("quicksandVortexDamageMultiplier", 0.28D, 0.05D, 2.0D);
            quicksandVortexPullAccel = builder
                    .comment("Per-tick inward pull acceleration of Quicksand Vortex.")
                    .defineInRange("quicksandVortexPullAccel", 0.085D, 0.01D, 0.5D);
            quicksandVortexMaxPullSpeed = builder
                    .comment("Maximum horizontal speed the Quicksand Vortex may impose on a victim.")
                    .defineInRange("quicksandVortexMaxPullSpeed", 0.32D, 0.05D, 1.0D);
            quicksandVortexChainBudget = builder
                    .comment("Shared root branch budget reserved for Quicksand Vortex pulse chain relays.")
                    .defineInRange("quicksandVortexChainBudget", 12, 0, 64);
            quicksandVortexMaxDispatches = builder
                    .comment("Maximum chain dispatch count one Quicksand Vortex field may ever trigger.")
                    .defineInRange("quicksandVortexMaxDispatches", 10, 0, 32);

            dreadVisageRadius = builder
                    .comment("Dread Visage fear pulse radius in blocks.")
                    .defineInRange("dreadVisageRadius", 6.5D, 1.0D, 16.0D);
            dreadVisageDamageMultiplier = builder
                    .comment("Dread Visage dark impact damage multiplier.")
                    .defineInRange("dreadVisageDamageMultiplier", 1.05D, 0.05D, 5.0D);
            dreadVisageFearDurationTicks = builder
                    .comment("Dread Visage normal mob fear duration in ticks.")
                    .defineInRange("dreadVisageFearDurationTicks", 80, 10, 400);
            dreadVisageFearImmunityTicks = builder
                    .comment("Per-target fear immunity window after Dread Visage in ticks.")
                    .defineInRange("dreadVisageFearImmunityTicks", 160, 0, 800);

            crimsonTetherRadius = builder
                    .comment("Crimson Tether target lock radius around the primary target in blocks.")
                    .defineInRange("crimsonTetherRadius", 9.0D, 2.0D, 20.0D);
            crimsonTetherMaxTargets = builder
                    .comment("Maximum targets chained by one Crimson Tether cast.")
                    .defineInRange("crimsonTetherMaxTargets", 4, 1, 8);
            crimsonTetherDelayTicks = builder
                    .comment("Ticks before Crimson Tether collapses (14 = 0.7s).")
                    .defineInRange("crimsonTetherDelayTicks", 14, 2, 60);
            crimsonTetherDamageMultiplier = builder
                    .comment("Crimson Tether collapse collision damage multiplier.")
                    .defineInRange("crimsonTetherDamageMultiplier", 0.95D, 0.05D, 5.0D);
            crimsonTetherCollisionBonusPerExtra = builder
                    .comment("Extra collision damage ratio per additional chained target.")
                    .defineInRange("crimsonTetherCollisionBonusPerExtra", 0.35D, 0.0D, 2.0D);
            crimsonTetherStunTicks = builder
                    .comment("Crimson Tether collapse stun duration in ticks.")
                    .defineInRange("crimsonTetherStunTicks", 40, 5, 160);
            crimsonTetherStunImmunityTicks = builder
                    .comment("Per-target stun immunity window after Crimson Tether in ticks.")
                    .defineInRange("crimsonTetherStunImmunityTicks", 100, 0, 400);
            crimsonTetherPullSpeed = builder
                    .comment("Maximum horizontal collapse pull speed for Crimson Tether.")
                    .defineInRange("crimsonTetherPullSpeed", 0.85D, 0.1D, 2.0D);
            crimsonTetherChainBudget = builder
                    .comment("Shared small branch budget forwarded at the Crimson Tether collapse point.")
                    .defineInRange("crimsonTetherChainBudget", 12, 0, 64);

            thunderclapPalmDamageMultiplier = builder
                    .comment("Thunderclap Palm direct/boss fallback damage multiplier.")
                    .defineInRange("thunderclapPalmDamageMultiplier", 0.90D, 0.05D, 5.0D);
            thunderclapPalmSlapDamageMultiplier = builder
                    .comment("Thunderclap Palm wall-dunk / bowling impact heavy damage multiplier.")
                    .defineInRange("thunderclapPalmSlapDamageMultiplier", 1.25D, 0.05D, 6.0D);
            thunderclapPalmCollateralMultiplier = builder
                    .comment("Thunderclap Palm bowling collateral damage multiplier for the struck mob.")
                    .defineInRange("thunderclapPalmCollateralMultiplier", 0.80D, 0.05D, 4.0D);
            thunderclapPalmLaunchSpeed = builder
                    .comment("Thunderclap Palm horizontal launch speed (5~6 blocks over the flight).")
                    .defineInRange("thunderclapPalmLaunchSpeed", 0.75D, 0.2D, 2.0D);
            thunderclapPalmLaunchVertical = builder
                    .comment("Thunderclap Palm launch vertical velocity.")
                    .defineInRange("thunderclapPalmLaunchVertical", 0.34D, 0.0D, 1.0D);
            thunderclapPalmFlightTicks = builder
                    .comment("Maximum Thunderclap Palm slap flight tracking ticks.")
                    .defineInRange("thunderclapPalmFlightTicks", 14, 4, 40);
            thunderclapPalmImpactStunTicks = builder
                    .comment("Thunderclap Palm wall-dunk stun duration in ticks (30 = 1.5s).")
                    .defineInRange("thunderclapPalmImpactStunTicks", 30, 5, 120);
            thunderclapPalmStunImmunityTicks = builder
                    .comment("Per-target stun immunity window after Thunderclap Palm impact in ticks.")
                    .defineInRange("thunderclapPalmStunImmunityTicks", 90, 0, 400);
            thunderclapPalmSilenceDurationTicks = builder
                    .comment("Thunderclap Palm silence duration in ticks (50 = 2.5s).")
                    .defineInRange("thunderclapPalmSilenceDurationTicks", 50, 10, 120);
            thunderclapPalmSilenceImmunityTicks = builder
                    .comment("Per-target silence immunity window after Thunderclap Palm in ticks.")
                    .defineInRange("thunderclapPalmSilenceImmunityTicks", 140, 0, 600);
            thunderclapPalmChainBudget = builder
                    .comment("Shared small branch budget forwarded at the Thunderclap Palm impact point.")
                    .defineInRange("thunderclapPalmChainBudget", 10, 0, 64);

            glacierSurgeRange = builder
                    .comment("Glacier Surge wave travel range in blocks.")
                    .defineInRange("glacierSurgeRange", 10.0D, 2.0D, 24.0D);
            glacierSurgeRadius = builder
                    .comment("Glacier Surge wave corridor hit radius before scale.")
                    .defineInRange("glacierSurgeRadius", 2.2D, 0.5D, 6.0D);
            glacierSurgeSegments = builder
                    .comment("Number of compact stepping wave segments (4~5 recommended).")
                    .defineInRange("glacierSurgeSegments", 5, 2, 8);
            glacierSurgeStartDamageMultiplier = builder
                    .comment("Glacier Surge damage multiplier at the wave start.")
                    .defineInRange("glacierSurgeStartDamageMultiplier", 0.55D, 0.05D, 4.0D);
            glacierSurgeEndDamageMultiplier = builder
                    .comment("Glacier Surge damage multiplier at the terminal crest.")
                    .defineInRange("glacierSurgeEndDamageMultiplier", 1.35D, 0.05D, 6.0D);
            glacierSurgeSlowTicks = builder
                    .comment("Glacier Surge slow duration in ticks.")
                    .defineInRange("glacierSurgeSlowTicks", 60, 0, 200);
            glacierSurgeLift = builder
                    .comment("Small upward lift applied by the terminal Glacier Surge crest to non-boss mobs.")
                    .defineInRange("glacierSurgeLift", 0.34D, 0.0D, 1.0D);
            glacierSurgeChainBudget = builder
                    .comment("Shared small branch budget for Glacier Surge onward relays.")
                    .defineInRange("glacierSurgeChainBudget", 10, 0, 64);

            magmaCraterRadius = builder
                    .comment("Magma Crater eruption horizontal radius in blocks.")
                    .defineInRange("magmaCraterRadius", 2.5D, 0.8D, 8.0D);
            magmaCraterHeight = builder
                    .comment("Magma Crater eruption column height in blocks.")
                    .defineInRange("magmaCraterHeight", 2.6D, 1.0D, 8.0D);
            magmaCraterChargeDelayTicks = builder
                    .comment("Ticks of pressure charge before Magma Crater erupts (4 ticks).")
                    .defineInRange("magmaCraterChargeDelayTicks", 4, 1, 20);
            magmaCraterDamageMultiplier = builder
                    .comment("Magma Crater fire eruption damage multiplier.")
                    .defineInRange("magmaCraterDamageMultiplier", 1.15D, 0.05D, 6.0D);
            magmaCraterBurnTicks = builder
                    .comment("Magma Crater ignite duration in ticks (60 = 3s).")
                    .defineInRange("magmaCraterBurnTicks", 60, 0, 200);
            magmaCraterChainBudget = builder
                    .comment("Shared small branch budget forwarded at the Magma Crater eruption point.")
                    .defineInRange("magmaCraterChainBudget", 10, 0, 64);

            // v0.8.1 "阶梯刃"
            breakerCleaveCooldownTicks = builder
                    .comment("Breaker Cleave long cooldown in ticks after a fissure hits at least one enemy (70 = 3.5s).")
                    .defineInRange("breakerCleaveCooldownTicks", 70, 1, 1200);
            breakerCleaveMissCooldownTicks = builder
                    .comment("Breaker Cleave short cooldown in ticks after an empty fissure (12 = 0.6s).")
                    .defineInRange("breakerCleaveMissCooldownTicks", 12, 1, 200);
            breakerCleaveHighHealthThreshold = builder
                    .comment("Pre-damage health ratio at or above which Breaker Cleave applies its high-health bonus.")
                    .defineInRange("breakerCleaveHighHealthThreshold", 0.80D, 0.1D, 1.0D);
            breakerCleaveHighHealthBonusMultiplier = builder
                    .comment("Breaker Cleave pre-damage high-health break bonus damage multiplier.")
                    .defineInRange("breakerCleaveHighHealthBonusMultiplier", 1.55D, 1.0D, 5.0D);
            breakerCleaveDamageMultiplier = builder
                    .comment("Breaker Cleave fissure base damage multiplier.")
                    .defineInRange("breakerCleaveDamageMultiplier", 1.35D, 0.05D, 5.0D);
            breakerCleaveRange = builder
                    .comment("Breaker Cleave ground fissure length in blocks.")
                    .defineInRange("breakerCleaveRange", 6.5D, 1.0D, 32.0D);
            breakerCleaveWidth = builder
                    .comment("Breaker Cleave ground fissure width in blocks.")
                    .defineInRange("breakerCleaveWidth", 1.8D, 0.2D, 8.0D);
            breakerCleaveDropDelayTicks = builder
                    .comment("Ticks between Breaker Cleave sword drop start and ground impact.")
                    .defineInRange("breakerCleaveDropDelayTicks", 5, 1, 20);
            breakerCleaveStunTicks = builder
                    .comment("Breaker Cleave stun duration on non-immune enemies in ticks (22 = 1.1s).")
                    .defineInRange("breakerCleaveStunTicks", 22, 0, 200);
            breakerCleaveStunImmunityTicks = builder
                    .comment("Per-target shared stun immunity window after Breaker Cleave in ticks.")
                    .defineInRange("breakerCleaveStunImmunityTicks", 80, 0, 400);

            excaliburArcRadius = builder
                    .comment("Excalibur Arc forward sweep radius in blocks.")
                    .defineInRange("excaliburArcRadius", 5.0D, 1.0D, 16.0D);
            excaliburArcArcDegrees = builder
                    .comment("Excalibur Arc forward sweep full angle in degrees (180 = half-circle).")
                    .defineInRange("excaliburArcArcDegrees", 180.0D, 30.0D, 360.0D);
            excaliburArcDamageMultiplier = builder
                    .comment("Excalibur Arc sweep base damage multiplier.")
                    .defineInRange("excaliburArcDamageMultiplier", 1.15D, 0.05D, 5.0D);
            excaliburArcUndeadMultiplier = builder
                    .comment("Excalibur Arc extra damage multiplier against MobType.UNDEAD targets.")
                    .defineInRange("excaliburArcUndeadMultiplier", 1.45D, 1.0D, 5.0D);
            excaliburArcShieldAmount = builder
                    .comment("Independent Excalibur Aegis shield amount refreshed on an enemy hit (4.0 = 2 hearts).")
                    .defineInRange("excaliburArcShieldAmount", 4.0D, 0.0D, 20.0D);
            excaliburArcShieldDurationTicks = builder
                    .comment("Excalibur Aegis independent shield duration in ticks (60 = 3.0s).")
                    .defineInRange("excaliburArcShieldDurationTicks", 60, 5, 400);
            excaliburArcAegisRadius = builder
                    .comment("Visual radius scale passed to the Excalibur Aegis shield-ring FX.")
                    .defineInRange("excaliburArcAegisRadius", 1.25D, 0.5D, 6.0D);

            trueUmbralRingRadius = builder
                    .comment("True Umbral Disc immediate close-guard ring radius in blocks.")
                    .defineInRange("trueUmbralRingRadius", 4.8D, 0.5D, 8.0D);
            trueUmbralRingDamageMultiplier = builder
                    .comment("True Umbral Disc immediate close-guard ring damage multiplier.")
                    .defineInRange("trueUmbralRingDamageMultiplier", 0.85D, 0.05D, 5.0D);
            trueUmbralDiscRange = builder
                    .comment("True Umbral Disc maximum forward travel range in blocks.")
                    .defineInRange("trueUmbralDiscRange", 14.0D, 2.0D, 32.0D);
            trueUmbralDiscStepSpeed = builder
                    .comment("True Umbral Disc forward travel speed in blocks per server tick.")
                    .defineInRange("trueUmbralDiscStepSpeed", 0.95D, 0.1D, 4.0D);
            trueUmbralDiscRadius = builder
                    .comment("True Umbral Disc sweeping wheel radius in blocks.")
                    .defineInRange("trueUmbralDiscRadius", 1.65D, 0.2D, 6.0D);
            trueUmbralDiscDamageMultiplier = builder
                    .comment("True Umbral Disc piercing wheel damage multiplier.")
                    .defineInRange("trueUmbralDiscDamageMultiplier", 1.15D, 0.05D, 5.0D);
            trueUmbralDiscChainBudget = builder
                    .comment("Shared root branch budget reserved for True Umbral Disc onward relays.")
                    .defineInRange("trueUmbralDiscChainBudget", 10, 0, 64);

            // v0.9.0 "万剑终章"
            trueExcaliburArcRadius = builder
                    .comment("True Excalibur Arc radius in blocks.")
                    .defineInRange("trueExcaliburArcRadius", 7.5D, 1.0D, 32.0D);
            trueExcaliburArcArcDegrees = builder
                    .comment("True Excalibur Arc local slash-plane projection angle in degrees.")
                    .defineInRange("trueExcaliburArcArcDegrees", 270.0D, 30.0D, 360.0D);
            trueExcaliburArcThickness = builder
                    .comment("True Excalibur Arc maximum local plane thickness in blocks.")
                    .defineInRange("trueExcaliburArcThickness", 2.2D, 0.2D, 8.0D);
            trueExcaliburArcDamageMultiplier = builder
                    .comment("True Excalibur Arc slash damage multiplier.")
                    .defineInRange("trueExcaliburArcDamageMultiplier", 1.55D, 0.05D, 8.0D);
            trueExcaliburArcUndeadMultiplier = builder
                    .comment("True Excalibur Arc extra damage multiplier against MobType.UNDEAD.")
                    .defineInRange("trueExcaliburArcUndeadMultiplier", 1.50D, 1.0D, 8.0D);
            trueExcaliburArcShieldAmount = builder
                    .comment("True Excalibur independent Aegis shield amount (6.0 = 3 hearts).")
                    .defineInRange("trueExcaliburArcShieldAmount", 6.0D, 0.0D, 30.0D);
            trueExcaliburArcShieldDurationTicks = builder
                    .comment("True Excalibur independent Aegis shield duration in ticks (80 = 4.0s).")
                    .defineInRange("trueExcaliburArcShieldDurationTicks", 80, 5, 600);
            trueExcaliburArcAegisRadius = builder
                    .comment("Visual radius scale for the True Excalibur Aegis shield ring.")
                    .defineInRange("trueExcaliburArcAegisRadius", 1.6D, 0.5D, 8.0D);

            terraBladeComboCooldownTicks = builder
                    .comment("Terra Blade independent combo cooldown in ticks (8 = 0.4s).")
                    .defineInRange("terraBladeComboCooldownTicks", 8, 1, 80);
            terraBladeComboRetentionTicks = builder
                    .comment("Terra Blade combo beat retention window in ticks (80 = 4.0s).")
                    .defineInRange("terraBladeComboRetentionTicks", 80, 10, 400);
            terraBladeSlashRadius = builder
                    .comment("Terra Blade beat 1/2 slash radius in blocks.")
                    .defineInRange("terraBladeSlashRadius", 4.6D, 1.0D, 16.0D);
            terraBladeSlashDamageMultiplier = builder
                    .comment("Terra Blade beat 1/2 slash damage multiplier.")
                    .defineInRange("terraBladeSlashDamageMultiplier", 0.95D, 0.05D, 5.0D);
            terraBladeSpinRadius = builder
                    .comment("Terra Blade beat 3 spin radius in blocks.")
                    .defineInRange("terraBladeSpinRadius", 3.2D, 0.5D, 12.0D);
            terraBladeSpinDamageMultiplier = builder
                    .comment("Terra Blade beat 3 spin damage multiplier.")
                    .defineInRange("terraBladeSpinDamageMultiplier", 0.55D, 0.05D, 5.0D);
            terraBladeBeamCount = builder
                    .comment("Terra Blade beat 3 fan beam count.")
                    .defineInRange("terraBladeBeamCount", 3, 1, 8);
            terraBladeBeamRange = builder
                    .comment("Terra Blade beat 3 emerald flying sword range in blocks.")
                    .defineInRange("terraBladeBeamRange", 14.0D, 2.0D, 32.0D);
            terraBladeBeamDamageMultiplier = builder
                    .comment("Terra Blade beat 3 per-beam damage multiplier.")
                    .defineInRange("terraBladeBeamDamageMultiplier", 0.72D, 0.05D, 5.0D);
            terraBladeCrescentRange = builder
                    .comment("Terra Blade beat 4 crescent wave range in blocks.")
                    .defineInRange("terraBladeCrescentRange", 16.0D, 2.0D, 40.0D);
            terraBladeCrescentRadius = builder
                    .comment("Terra Blade beat 4 crescent wave corridor radius in blocks.")
                    .defineInRange("terraBladeCrescentRadius", 2.4D, 0.3D, 8.0D);
            terraBladeCrescentDamageMultiplier = builder
                    .comment("Terra Blade beat 4 crescent wave damage multiplier.")
                    .defineInRange("terraBladeCrescentDamageMultiplier", 1.75D, 0.1D, 8.0D);
            terraBladeChainBudget = builder
                    .comment("Shared root branch budget reserved by one Terra Blade beat.")
                    .defineInRange("terraBladeChainBudget", 10, 0, 64);

            horsemanSlashRange = builder
                    .comment("Horseman Blade leading dark slash reach in blocks.")
                    .defineInRange("horsemanSlashRange", 9.0D, 2.0D, 24.0D);
            horsemanSlashRadius = builder
                    .comment("Horseman Blade leading slash corridor radius in blocks.")
                    .defineInRange("horsemanSlashRadius", 1.6D, 0.3D, 6.0D);
            horsemanSlashDamageMultiplier = builder
                    .comment("Horseman Blade leading slash damage multiplier.")
                    .defineInRange("horsemanSlashDamageMultiplier", 1.20D, 0.05D, 6.0D);
            horsemanPumpkinLifetimeTicks = builder
                    .comment("Horseman pumpkin tracking maximum lifetime in ticks (60 = 3.0s).")
                    .defineInRange("horsemanPumpkinLifetimeTicks", 60, 10, 200);
            horsemanPumpkinMaxRetargets = builder
                    .comment("Horseman pumpkin maximum retarget count before dissipating.")
                    .defineInRange("horsemanPumpkinMaxRetargets", 2, 0, 8);
            horsemanPumpkinRetargetRadius = builder
                    .comment("Horseman pumpkin retarget search radius in blocks.")
                    .defineInRange("horsemanPumpkinRetargetRadius", 14.0D, 2.0D, 32.0D);
            horsemanPumpkinIgniteTicks = builder
                    .comment("Horseman pumpkin short ghost-fire ignite duration in ticks (10..20).")
                    .defineInRange("horsemanPumpkinIgniteTicks", 15, 10, 20);
            horsemanPumpkinSpawnHeightMin = builder
                    .comment("Horseman pumpkin overhead spawn minimum height in blocks.")
                    .defineInRange("horsemanPumpkinSpawnHeightMin", 10.0D, 4.0D, 20.0D);
            horsemanPumpkinSpawnHeightMax = builder
                    .comment("Horseman pumpkin overhead spawn maximum height in blocks.")
                    .defineInRange("horsemanPumpkinSpawnHeightMax", 12.0D, 4.0D, 24.0D);
            horsemanPumpkinDamageMultiplier = builder
                    .comment("Horseman pumpkin impact burst damage multiplier.")
                    .defineInRange("horsemanPumpkinDamageMultiplier", 1.60D, 0.05D, 8.0D);
            horsemanPumpkinRadius = builder
                    .comment("Horseman pumpkin impact burst radius in blocks.")
                    .defineInRange("horsemanPumpkinRadius", 2.2D, 0.5D, 8.0D);
            horsemanPumpkinSpeed = builder
                    .comment("Horseman pumpkin tracking speed in blocks per tick.")
                    .defineInRange("horsemanPumpkinSpeed", 0.85D, 0.1D, 3.0D);
            horsemanChainBudget = builder
                    .comment("Shared root branch budget reserved by Horseman Blade onward relays.")
                    .defineInRange("horsemanChainBudget", 10, 0, 64);

            festiveStarRange = builder
                    .comment("Festive Blade leading golden star maximum flight range in blocks.")
                    .defineInRange("festiveStarRange", 11.0D, 2.0D, 28.0D);
            festiveBaubleInterval = builder
                    .comment("Distance in blocks between festive trailing bauble drops.")
                    .defineInRange("festiveBaubleInterval", 2.6D, 0.5D, 8.0D);
            festiveBaubleTrailCount = builder
                    .comment("Maximum number of baubles dropped along the leading star flight.")
                    .defineInRange("festiveBaubleTrailCount", 4, 3, 4);
            festiveTrailingBaubleCount = builder
                    .comment("Number of baubles dropped directly around a trailing target.")
                    .defineInRange("festiveTrailingBaubleCount", 3, 1, 8);
            festiveStarDamageMultiplier = builder
                    .comment("Festive Blade leading star damage multiplier.")
                    .defineInRange("festiveStarDamageMultiplier", 0.95D, 0.05D, 5.0D);
            festiveBaubleGravity = builder
                    .comment("Festive bauble downward acceleration in blocks per tick squared.")
                    .defineInRange("festiveBaubleGravity", 0.045D, 0.0D, 0.5D);
            festiveBaubleRadius = builder
                    .comment("Festive bauble shatter explosion radius in blocks.")
                    .defineInRange("festiveBaubleRadius", 2.2D, 0.5D, 8.0D);
            festiveBaubleDamageMultiplier = builder
                    .comment("Festive bauble shatter damage multiplier.")
                    .defineInRange("festiveBaubleDamageMultiplier", 1.15D, 0.05D, 6.0D);
            festiveTrailingHeightMax = builder
                    .comment("Maximum trailing festive bauble spawn height above target feet.")
                    .defineInRange("festiveTrailingHeightMax", 2.6D, 0.5D, 6.0D);
            festiveChainBudget = builder
                    .comment("Shared root branch budget reserved by Festive Blade onward relays.")
                    .defineInRange("festiveChainBudget", 10, 0, 64);

            starWrathMeteorCount = builder
                    .comment("Star Wrath staggered meteor count.")
                    .defineInRange("starWrathMeteorCount", 3, 1, 6);
            starWrathMeteorIntervalTicks = builder
                    .comment("Ticks between Star Wrath meteor launches (0/3/6 by default).")
                    .defineInRange("starWrathMeteorIntervalTicks", 3, 1, 10);
            starWrathMeteorDamageMultiplier = builder
                    .comment("Star Wrath direct meteor damage multiplier.")
                    .defineInRange("starWrathMeteorDamageMultiplier", 1.35D, 0.05D, 8.0D);
            starWrathBurstRadius = builder
                    .comment("Star Wrath landing burst radius in blocks.")
                    .defineInRange("starWrathBurstRadius", 3.2D, 0.5D, 10.0D);
            starWrathBurstDamageMultiplier = builder
                    .comment("Star Wrath landing burst damage multiplier.")
                    .defineInRange("starWrathBurstDamageMultiplier", 1.0D, 0.05D, 8.0D);
            starWrathDesiredHeight = builder
                    .comment("Star Wrath diagonal high-altitude start height in blocks.")
                    .defineInRange("starWrathDesiredHeight", 13.0D, 3.0D, 32.0D);
            starWrathMinClearance = builder
                    .comment("Minimum ceiling clearance in blocks before a meteor degrades to direct burst.")
                    .defineInRange("starWrathMinClearance", 2.0D, 0.5D, 8.0D);
            starWrathMeteorFallTicks = builder
                    .comment("Visual fall duration ticks for one Star Wrath meteor.")
                    .defineInRange("starWrathMeteorFallTicks", 8, 1, 40);
            starWrathChainBudget = builder
                    .comment("Shared root branch budget reserved by Star Wrath onward relays.")
                    .defineInRange("starWrathChainBudget", 10, 0, 64);

            meowPrismMaxBounces = builder
                    .comment("Meow Prism maximum bounce count before ending.")
                    .defineInRange("meowPrismMaxBounces", 4, 1, 8);
            meowPrismMaxBouncesPerTick = builder
                    .comment("Meow Prism maximum swept bounces allowed inside one tick.")
                    .defineInRange("meowPrismMaxBouncesPerTick", 2, 1, 4);
            meowPrismSpeed = builder
                    .comment("Meow Prism base flight speed in blocks per tick.")
                    .defineInRange("meowPrismSpeed", 0.85D, 0.1D, 3.0D);
            meowPrismGravity = builder
                    .comment("Meow Prism light gravity acceleration in blocks per tick squared.")
                    .defineInRange("meowPrismGravity", 0.035D, 0.0D, 0.5D);
            meowPrismRadius = builder
                    .comment("Meow Prism swept hit radius in blocks.")
                    .defineInRange("meowPrismRadius", 1.3D, 0.2D, 6.0D);
            meowPrismMaxTicks = builder
                    .comment("Meow Prism maximum flight lifetime in ticks.")
                    .defineInRange("meowPrismMaxTicks", 80, 10, 300);
            meowPrismDamageMultiplier = builder
                    .comment("Meow Prism flight segment damage multiplier.")
                    .defineInRange("meowPrismDamageMultiplier", 0.85D, 0.05D, 5.0D);
            meowPrismBounceRadius = builder
                    .comment("Meow Prism bounce rainbow burst radius in blocks.")
                    .defineInRange("meowPrismBounceRadius", 2.2D, 0.4D, 8.0D);
            meowPrismBounceDamageMultiplier = builder
                    .comment("Meow Prism bounce rainbow burst damage multiplier.")
                    .defineInRange("meowPrismBounceDamageMultiplier", 0.55D, 0.05D, 5.0D);
            meowChainBudget = builder
                    .comment("Shared root branch budget reserved by Meow Prism onward relays.")
                    .defineInRange("meowChainBudget", 10, 0, 64);

            zenithChorusSwordCount = builder
                    .comment("Zenith Chorus returning sword count.")
                    .defineInRange("zenithChorusSwordCount", 3, 1, 6);
            zenithChorusLaunchIntervalTicks = builder
                    .comment("Ticks between Zenith Chorus returning sword launches (2..3).")
                    .defineInRange("zenithChorusLaunchIntervalTicks", 3, 2, 3);
            zenithChorusRange = builder
                    .comment("Zenith Chorus far focus distance ahead of the caster in blocks.")
                    .defineInRange("zenithChorusRange", 12.0D, 4.0D, 32.0D);
            zenithChorusOrbitRadius = builder
                    .comment("Zenith Chorus eccentric ellipse minor radius in blocks.")
                    .defineInRange("zenithChorusOrbitRadius", 2.2D, 0.5D, 8.0D);
            zenithChorusOrbitTicks = builder
                    .comment("Zenith Chorus one-way outbound/return flight ticks.")
                    .defineInRange("zenithChorusOrbitTicks", 24, 6, 80);
            zenithChorusSliceIntervalTicks = builder
                    .comment("Ticks between Zenith Chorus ellipse cutting samples.")
                    .defineInRange("zenithChorusSliceIntervalTicks", 3, 1, 20);
            zenithChorusSliceRadius = builder
                    .comment("Zenith Chorus sword slice hit radius in blocks.")
                    .defineInRange("zenithChorusSliceRadius", 1.4D, 0.3D, 6.0D);
            zenithChorusDamageMultiplier = builder
                    .comment("Zenith Chorus per-slice damage multiplier.")
                    .defineInRange("zenithChorusDamageMultiplier", 0.72D, 0.05D, 5.0D);
            zenithChorusChainBudget = builder
                    .comment("Shared root branch budget reserved by Zenith Chorus onward relays.")
                    .defineInRange("zenithChorusChainBudget", 12, 0, 64);

            builder.comment("v0.10.0 companion tuning").push("v0100");
            yoyoGloveMaxYoyos = builder
                    .comment("Hard cap of active yoyo balls per Yoyo Glove owner.")
                    .defineInRange("yoyoGloveMaxYoyos", 2, 1, 2);
            yoyoGloveMaxCounterweights = builder
                    .comment("Hard cap of orbiting counterweights per Yoyo Glove owner.")
                    .defineInRange("yoyoGloveMaxCounterweights", 2, 1, 2);
            yoyoContactCooldownTicks = builder
                    .comment("Per-yoyo per-target contact cooldown in ticks.")
                    .defineInRange("yoyoContactCooldownTicks", 8, 1, 40);
            yoyoChainMicroCooldownTicks = builder
                    .comment("Per-owner micro cooldown between yoyo chain relays in ticks.")
                    .defineInRange("yoyoChainMicroCooldownTicks", 12, 1, 60);
            yoyoOrbitRadius = builder
                    .comment("Yoyo and counterweight orbit radius in blocks.")
                    .defineInRange("yoyoOrbitRadius", 1.8D, 0.8D, 4.0D);
            yoyoDamageMultiplier = builder
                    .comment("Yoyo contact damage multiplier of adaptive base damage.")
                    .defineInRange("yoyoDamageMultiplier", 0.55D, 0.05D, 3.0D);
            yoyoEmeraldHitInterval = builder
                    .comment("Every Nth Terra Emerald yoyo hit emits a homing emerald orb.")
                    .defineInRange("yoyoEmeraldHitInterval", 2, 1, 6);
            yoyoHellfireIgniteTicks = builder
                    .comment("Hellfire yoyo short ignite duration in ticks.")
                    .defineInRange("yoyoHellfireIgniteTicks", 20, 5, 100);
            yoyoFrostSlowTicks = builder
                    .comment("Frost Crystal yoyo freeze/slow duration in ticks.")
                    .defineInRange("yoyoFrostSlowTicks", 30, 5, 100);
            yoyoCrimsonHealCap = builder
                    .comment("Crimson Pulse yoyo maximum healing per 40-tick window.")
                    .defineInRange("yoyoCrimsonHealCap", 2.0D, 0.0D, 10.0D);
            yoyoCrimsonHealWindowTicks = builder
                    .comment("Crimson Pulse yoyo healing cap window in ticks.")
                    .defineInRange("yoyoCrimsonHealWindowTicks", 40, 5, 200);
            yoyoBreakerVulnerabilityBonus = builder
                    .comment("Breaker Prism yoyo vulnerability bonus (same category takes higher).")
                    .defineInRange("yoyoBreakerVulnerabilityBonus", 0.15D, 0.0D, 0.5D);
            yoyoBreakerVulnerabilityTicks = builder
                    .comment("Breaker Prism yoyo vulnerability refresh duration in ticks.")
                    .defineInRange("yoyoBreakerVulnerabilityTicks", 40, 5, 200);

            lunarChakramMaxSecondary = builder
                    .comment("Hard cap of secondary idle Lunar Chakram blades.")
                    .defineInRange("lunarChakramMaxSecondary", 6, 0, 6);
            lunarChakramIdleDecayTicks = builder
                    .comment("Ticks without layer renewal before idle chakrams dissipate.")
                    .defineInRange("lunarChakramIdleDecayTicks", 100, 10, 400);
            lunarChakramForceRecallTicks = builder
                    .comment("Hard forced-recall timeout for a Lunar Chakram main wheel in ticks.")
                    .defineInRange("lunarChakramForceRecallTicks", 24, 4, 100);
            lunarChakramSheathDistance = builder
                    .comment("Distance to hand that triggers the Lunar Chakram sheath chime.")
                    .defineInRange("lunarChakramSheathDistance", 2.0D, 0.5D, 5.0D);
            lunarChakramRange = builder
                    .comment("Lunar Chakram target search range in blocks.")
                    .defineInRange("lunarChakramRange", 10.0D, 2.0D, 24.0D);
            lunarChakramOutboundSpeed = builder
                    .comment("Lunar Chakram outbound flight speed in blocks per tick.")
                    .defineInRange("lunarChakramOutboundSpeed", 0.9D, 0.2D, 3.0D);
            lunarChakramDamageMultiplier = builder
                    .comment("Lunar Chakram main wheel damage multiplier.")
                    .defineInRange("lunarChakramDamageMultiplier", 0.85D, 0.05D, 3.0D);
            lunarChakramSecondaryMultiplier = builder
                    .comment("Lunar Chakram secondary volley damage multiplier.")
                    .defineInRange("lunarChakramSecondaryMultiplier", 0.45D, 0.05D, 3.0D);

            prismRibbonMarkDurationTicks = builder
                    .comment("Prism Ribbon proxy mark duration in ticks.")
                    .defineInRange("prismRibbonMarkDurationTicks", 120, 20, 400);
            prismRibbonMarkDamageBonus = builder
                    .comment("Prism Ribbon exclusive damage bonus against its marked target.")
                    .defineInRange("prismRibbonMarkDamageBonus", 0.20D, 0.0D, 1.0D);
            prismRibbonPierceCooldownTicks = builder
                    .comment("Micro cooldown between persistent ribbon piercing roots.")
                    .defineInRange("prismRibbonPierceCooldownTicks", 14, 2, 60);
            prismRibbonRange = builder
                    .comment("Persistent Prism Ribbon target search range in blocks.")
                    .defineInRange("prismRibbonRange", 10.0D, 2.0D, 24.0D);
            prismRibbonGlideTicks = builder
                    .comment("Back-slot Prism Ribbon damped glide fade duration in ticks.")
                    .defineInRange("prismRibbonGlideTicks", 8, 6, 9);
            prismRibbonDamageMultiplier = builder
                    .comment("Prism Ribbon pierce damage multiplier.")
                    .defineInRange("prismRibbonDamageMultiplier", 0.75D, 0.05D, 3.0D);

            starChainFlailMaxRopeLength = builder
                    .comment("Star Chain Flail maximum unilateral rope length in blocks.")
                    .defineInRange("starChainFlailMaxRopeLength", 12.0D, 4.0D, 24.0D);
            starChainFlailMaxLifetimeTicks = builder
                    .comment("Star Chain Flail maximum stay duration in ticks (14 seconds default).")
                    .defineInRange("starChainFlailMaxLifetimeTicks", 280, 20, 1200);
            starChainFlailPulseIntervalTicks = builder
                    .comment("Star Chain Flail area pulse interval in ticks.")
                    .defineInRange("starChainFlailPulseIntervalTicks", 10, 2, 40);
            starChainFlailTautCooldownTicks = builder
                    .comment("Cooldown between slack-to-taut 'string vibration' pulses in ticks.")
                    .defineInRange("starChainFlailTautCooldownTicks", 10, 2, 60);
            starChainFlailSweepRadius = builder
                    .comment("Star Chain Flail pulse/recall sweep radius in blocks.")
                    .defineInRange("starChainFlailSweepRadius", 2.2D, 0.5D, 6.0D);
            starChainFlailMaxTeleportDistance = builder
                    .comment("Owner-teleport distance that safely clears an active flail.")
                    .defineInRange("starChainFlailMaxTeleportDistance", 32.0D, 8.0D, 128.0D);
            starChainFlailGravity = builder
                    .comment("Star Chain Flail head gravity acceleration per tick squared.")
                    .defineInRange("starChainFlailGravity", 0.045D, 0.0D, 0.5D);
            starChainFlailDamageMultiplier = builder
                    .comment("Star Chain Flail pulse and recall sweep damage multiplier.")
                    .defineInRange("starChainFlailDamageMultiplier", 0.90D, 0.05D, 3.0D);
            builder.pop();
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

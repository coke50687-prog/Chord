package com.chordmod.chord.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Server-to-client visual effect packet for the Chord pipeline.
 */
public final class S2CChordFxPacket {
    public static final byte FX_STARFALL_METEOR = 0;
    public static final byte FX_SPIRIT_TREE = 1;
    public static final byte FX_SPIRIT_PULSE = 2;
    public static final byte FX_PRISM_BEAM = 3;
    public static final byte FX_BIT_FUNNEL_SPAWN = 4;
    public static final byte FX_BIT_FUNNEL_LASER = 5;
    public static final byte FX_CHAIN_RELAY = 6;
    public static final byte FX_METRONOME_PULSE = 7;
    public static final byte FX_HOURGLASS_ECHO = 8;
    public static final byte FX_SINGULARITY_WELL = 9;
    public static final byte FX_SINGULARITY_COLLAPSE = 10;
    public static final byte FX_DANDELION_SPORE = 11;
    public static final byte FX_FROST_CLUSTER = 12;
    public static final byte FX_TESLA_ARC = 13;
    public static final byte FX_OVERDRIVE_BURST = 14;
    /** v0.3.0 Ink Slash: from=slash origin, to=slash endpoint, seed=tilt seed. Dual pass (translucent ink + additive gold edge). */
    public static final byte FX_INK_SLASH = 15;
    /**
     * v0.3.0 / v1.0.0 Myriad Swords:
     * <ul>
     *   <li>Field packet ({@code seed & 0x40000000 != 0}): from=ground field center,
     *       to=overhead Bagua array center, durationTicks=field lifetime, seed=flag|layout bits.</li>
     *   <li>Single-sword packet ({@code seed & 0x80000000 != 0}): from=ground landing point,
     *       to=overhead spawn point, durationTicks=fall lifetime,
     *       seed=flag | (sword index &lt;&lt; 16) | random tilt/phase bits.</li>
     * </ul>
     */
    public static final byte FX_MYRIAD_SWORDS = 16;
    /** v0.3.0 Taiji Array: from=ground center, to=ground center, durationTicks=field duration. Dual pass rotating Yin-Yang disk. */
    public static final byte FX_TAIJI_ARRAY = 17;
    /** v0.3.0 Divine Avatar Aura: from=player feet fallback, to=initial look dir, seed=player.getId() for live client tracking. */
    public static final byte FX_DIVINE_AVATAR_AURA = 18;
    /** v0.3.0 Divine Avatar Cleave: from=player chest/origin, to=impact point, seed=swing direction seed. */
    public static final byte FX_DIVINE_AVATAR_CLEAVE = 19;
    /** v0.3.0 Dimension Cut: from=target center, to=target center, durationTicks=charge+shatter total. */
    public static final byte FX_DIMENSION_CUT = 20;
    /** v0.3.0 Expanding Ring: from=launch origin, to=end center, scale=max ring radius, durationTicks=travel ticks. */
    public static final byte FX_EXPANDING_RING = 21;
    /** v0.3.0 Burst Orb main projectile: from=launch origin, to=landing impact, durationTicks=arc flight ticks. */
    public static final byte FX_BURST_ORB = 22;
    /** v0.3.0 Burst Orb split droplet: from=impact origin, to=secondary bounce landing, durationTicks=hop flight ticks. */
    public static final byte FX_BURST_DROPLET = 23;
    /** v0.4.0 Seal Talisman: from=target center, to=target center, scale=effScale, durationTicks=orbit+burn total (dual pass). */
    public static final byte FX_SEAL_TALISMAN = 24;
    /** v0.4.0 Heavenly Lightning: from=ground strike, to=overhead dark cloud ring, scale=effScale, durationTicks=total (dual pass). */
    public static final byte FX_HEAVENLY_LIGHTNING = 25;
    /** v0.4.0 Golden Bell Aura: from=player feet fallback, to=feet, scale=effScale, durationTicks=bell duration, seed=player.getId(). */
    public static final byte FX_GOLDEN_BELL_AURA = 26;
    /** v0.4.0 Golden Bell Hit Ripple: from=player feet fallback, to=feet, scale=effScale, durationTicks=12, seed=player.getId(). */
    public static final byte FX_GOLDEN_BELL_RIPPLE = 27;
    /** v0.4.0 Supernova: from=star center, to=star center, scale=physical blast radius (blocks), durationTicks=32 (12 swell + 20 burst). */
    public static final byte FX_SUPERNOVA = 28;
    /** v0.4.0 Crescent Blade: from=launch origin, to=endpoint (~13 blocks), scale=effScale, durationTicks=15, seed=tilt seed. */
    public static final byte FX_CRESCENT_BLADE = 29;
    /** v0.4.0 Cyclone Disc hop: from=hop start, to=hop end, scale=effScale, durationTicks=hop ticks, seed=spin phase. */
    public static final byte FX_CYCLONE_DISC = 30;
    /** v0.4.0 Crimson Blossom piercing lance: from=launch origin, to=impact point, scale=effScale, durationTicks=8. */
    public static final byte FX_CRIMSON_LANCE = 31;
    /** v0.4.0 Crimson Blossom petal ring burst: from=impact center, to=impact center, scale=physical max radius (blocks), durationTicks=26. */
    public static final byte FX_CRIMSON_BLOSSOM = 32;
    /** v0.4.0 Judgment Sword: from=ground impact, to=hover apex above target, scale=effScale, durationTicks=32 (14 hover + 4 drop + 14 cross). */
    public static final byte FX_JUDGMENT_SWORD = 33;
    /** v0.5.0 Aurora Vortex: from=field center, to=field center, scale=physicalRadius (blocks), durationTicks=44. */
    public static final byte FX_AURORA_VORTEX = 34;
    /** v0.5.0 Astral Orbit: from=orbit center, to=orbit center, scale=physicalRadius (blocks), durationTicks=52. */
    public static final byte FX_ASTRAL_ORBIT = 35;
    /** v0.5.0 Cross Beam: from=caster chest, to=beam endpoint (~14 blocks), scale=effScale, durationTicks=16. */
    public static final byte FX_CROSS_BEAM = 36;
    /** v0.5.0 Holy Pillar: from=ground impact, to=sky apex (+12Y), scale=physicalRadius (blocks), durationTicks=26. */
    public static final byte FX_HOLY_PILLAR = 37;
    /** Reserved id 38 for removed v0.5.0 Sky Fracture; kept so later FX ids stay stable. */
    public static final byte FX_SKY_FRACTURE = 38;
    /** v0.5.0 Ethereal Blades: from=caster back origin, to=target center, scale=effScale, durationTicks=16, seed=arc angle seed. */
    public static final byte FX_ETHEREAL_BLADES = 39;
    /**
     * v0.6.0 Severed Court domain field: from=domain center at caster feet, to=domain center,
     * scale=physical radius in blocks (e.g. 11.0f), durationTicks=domain duration in ticks,
     * seed=caster player.getId() so the client can keep the boundary attached to the owner.
     */
    public static final byte FX_SEVERED_COURT_DOMAIN = 40;
    /**
     * v0.6.0 Severed Court periodic slash: from=target center, to=target center, scale=effScale,
     * durationTicks=12, seed=style bit in the lowest bit (0 = white-blue thin slash, 1 = dark-red deep cleave).
     */
    public static final byte FX_SEVERED_COURT_SLASH = 41;
    /**
     * v0.6.0 Hollow Spindle weaving orb: from=caster anchor fallback, to=anchor,
     * scale=current layer ratio (0.125f..1.0f for 1..8 layers), durationTicks=remaining ticks,
     * seed=(chargeLevel << 24) | (player.getId() & 0xFFFFFF). The client tracks the player entity by
     * the low 24 bits and inflates the orb as high-byte chargeLevel rises; refreshed on every layer gain.
     */
    public static final byte FX_HOLLOW_SPINDLE_ORB = 42;
    /**
     * v0.6.0 Hollow Spindle firing beam: from=launch origin (caster eye/chest), to=beam endpoint (~16 blocks),
     * scale=charge/full-charge ratio clamped to 0.6f..1.8f, durationTicks=28, seed=chargeLevel (1..8).
     */
    public static final byte FX_HOLLOW_SPINDLE_BEAM = 43;
    /**
     * v0.6.0 Rime Cleave: from=launch origin, to=endpoint (~11 blocks), scale=effScale,
     * durationTicks=18 (slash out + 5 tick dwell + ice shard burst), seed=tiltSeed.
     */
    public static final byte FX_RIME_CLEAVE = 44;
    /**
     * v0.6.0 Crimson Brand slash: from=launch origin, to=endpoint (~8 blocks), scale=effScale,
     * durationTicks=14, seed=0 for the pure slash pass. Each hit target also receives a
     * stack-mark packet from=to=target AABB center, durationTicks=14,
     * seed=(stack count &lt;&lt; 24) | (target entity id &amp; 0xFFFFFF).
     */
    public static final byte FX_CRIMSON_BRAND_SLASH = 45;
    /**
     * v0.6.0 Crimson Brand full-stack burst: from=target center, to=target center, scale=effScale,
     * durationTicks=18, seed=(burst stacks &lt;&lt; 24) | (target entity id &amp; 0xFFFFFF).
     */
    public static final byte FX_CRIMSON_BRAND_BURST = 46;
    /**
     * v0.6.0 Verdant Gale: from=launch origin, to=endpoint (~10 blocks), scale=effScale,
     * durationTicks=22 (14 ticks fly-through + 8 ticks high-speed end spin), seed=spinSeed.
     */
    public static final byte FX_VERDANT_GALE = 47;
    /**
     * v0.6.0 Starlight Flurry: from=caster forward anchor (leader) or target body anchor (relay),
     * to=aimed target point, scale=effScale, durationTicks=18 (about 0.8s, 12..16 needle storm),
     * seed=(isTargetCenteredFlag << 16) | random.
     */
    public static final byte FX_STARLIGHT_FLURRY = 48;
    /**
     * v0.6.0 Chroma Saber: from=caster chest, to=melee arc landing point (~3.5 blocks),
     * primaryColor=this swing's random neon main color, inheritedColor=this swing's random neon secondary color,
     * scale=effScale, durationTicks=10, seed=tiltSeed.
     */
    public static final byte FX_CHROMA_SABER = 49;
    /**
     * v0.6.0 Umbral Quartet: from=waist center (caster waist for leader / target waist for relay),
     * to=waist center, scale=physical radius in blocks (e.g. 4.5f), durationTicks=16, seed=random.
     */
    public static final byte FX_UMBRAL_QUARTET = 50;
    /**
     * v0.7.0 Spore Lantern idle spore renewal: from=spore position, to=spore position,
     * scale=0.8..1.1f, durationTicks=36, seed=sporeId. The client renews/deduplicates by seed.
     */
    public static final byte FX_SPORE_LANTERN_IDLE = 51;
    /**
     * v0.7.0 Spore Lantern pop: from=spore pounce start, to=burst target point,
     * scale=effScale, durationTicks=16, seed=sporeId. The client removes the pending idle spore
     * with the same sporeId and plays the pounce-burst effect.
     */
    public static final byte FX_SPORE_LANTERN_POP = 52;
    /**
     * v0.7.0 Grave Pact claw: from=target center, to=target center, scale=effScale,
     * durationTicks=14, seed=infection progress percentage (0..100).
     */
    public static final byte FX_GRAVE_PACT_CLAW = 53;
    /**
     * v0.7.0 Grave Pact rise: from=ground center, to=ground center,
     * scale=1.0/1.3/1.6f, durationTicks=24, seed=tier (0 normal / 1 elite / 2 overlord).
     */
    public static final byte FX_GRAVE_PACT_RISE = 54;
    /**
     * v0.7.0 Grave Pact aura: from=servant feet fallback, to=feet, scale=tierScale,
     * durationTicks=30, seed=(tier << 24) | (entityId & 0xFFFFFF). Periodically renewed for the
     * three-tier soul ring following the servant.
     */
    public static final byte FX_GRAVE_PACT_AURA = 55;
    /**
     * v0.7.0 Abyssal Tendril idle: from=tendril root point, to=facing point,
     * scale=1.0f, durationTicks=34, seed=tendrilId. The client renews/deduplicates by seed.
     */
    public static final byte FX_ABYSSAL_TENDRIL_IDLE = 56;
    /**
     * v0.7.0 Abyssal Tendril slam: from=tendril root, to=slam endpoint (6..7 blocks),
     * scale=effScale, durationTicks=16, seed=tendrilId. Rectangular impact band effect.
     */
    public static final byte FX_ABYSSAL_TENDRIL_SLAM = 57;
    /**
     * v0.7.0 Crimson Return bat: from=bats takeoff beside player, to=bite target point,
     * scale=effScale, durationTicks=24 (first 12 ticks dive to bite / last 12 ticks blood-thread
     * return to player), seed=(batIndex << 24) | (player.getId() & 0xFFFFFF).
     */
    public static final byte FX_CRIMSON_RETURN_BAT = 58;
    /**
     * v0.7.0 Bee swarm sting: from=bee sting point, to=target center, scale=effScale,
     * durationTicks=10, seed=(angryFlag << 16) | (random & 0xFFFF).
     */
    public static final byte FX_BEE_SWARM_STING = 59;
    /**
     * v0.7.0 Fury Hive burst: from=fallen bee point, to=split point, scale=effScale,
     * durationTicks=12, seed=random.
     */
    public static final byte FX_FURY_HIVE_BURST = 60;
    /**
     * v0.7.0 Sunder Plume dive: from=high diagonal takeoff point, to=target pierce point,
     * scale=effScale, durationTicks=16, seed=tiltSeed.
     */
    public static final byte FX_SUNDER_PLUME_DIVE = 61;
    /**
     * v0.7.0 Sunder Plume mark: from=target center fallback, to=target center,
     * scale=effScale, durationTicks=80, seed=target.getId(). Follows the target's
     * armor-shred / weakness mark.
     */
    public static final byte FX_SUNDER_PLUME_MARK = 62;
    /**
     * v0.8.0 Sandmaw Jaws leader clamp: from=left jaw point, to=right jaw point across the
     * clamp center, scale=effScale, durationTicks=14, seed=random.
     */
    public static final byte FX_SANDMAW_CLAMP = 63;
    /**
     * v0.8.0 Sandmaw Jaws trailing eruption: from=ground below target, to=vertical eruption
     * apex, scale=effScale, durationTicks=16, seed=random.
     */
    public static final byte FX_SANDMAW_ERUPT = 64;
    /**
     * v0.8.0 Quicksand Vortex field: from=center ground, to=center ground,
     * scale=physical radius (+ max vertical column in packet? see config), durationTicks=100,
     * seed=vortexId.
     */
    public static final byte FX_QUICKSAND_VORTEX = 65;
    /**
     * v0.8.0 Dread Visage: from=overhead visage anchor, to=target center,
     * scale=effScale, durationTicks=20, seed=random.
     */
    public static final byte FX_DREAD_VISAGE = 66;
    /**
     * v0.8.0 Fear mark: from=target center, to=target center, scale=effScale,
     * durationTicks=fear duration, seed=(bossFlag << 24) | (target.getId() & 0xFFFFFF).
     */
    public static final byte FX_FEAR_MARK = 67;
    /**
     * v0.8.0 Crimson Tether link: from=chained target center, to=central tether anchor,
     * scale=effScale, durationTicks=14, seed=link index.
     */
    public static final byte FX_CRIMSON_TETHER_LINK = 68;
    /**
     * v0.8.0 Crimson Tether slam: from=central collapse point, to=central collapse point,
     * scale=effScale, durationTicks=18, seed=random.
     */
    public static final byte FX_CRIMSON_TETHER_SLAM = 69;
    /**
     * v0.8.0 Thunderclap Palm cast: from=caster chest, to=target center,
     * scale=fxPacketScale, durationTicks=14, seed=0x50414C00 | bit0 leader | bit1 silence applied.
     */
    public static final byte FX_THUNDERCLAP_PALM = 70;
    /**
     * v0.8.0 Thunderclap Palm impact: from=launch start/last position, to=wall/bowling/landing
     * impact point, scale=effScale, durationTicks=20, seed=random.
     */
    public static final byte FX_PALM_IMPACT = 71;
    /**
     * v0.8.0 Glacier Surge wave: from=caster ground start, to=wave terminal point (~10 blocks),
     * scale=effScale, durationTicks=10 (0..8 tick wave schedule), seed=random.
     */
    public static final byte FX_GLACIER_SURGE = 72;
    /**
     * v0.8.0 Magma Crater: from=ground crater center, to=crater center, scale=physical radius,
     * durationTicks=24 (4 tick compress + eruption), seed=random.
     */
    public static final byte FX_MAGMA_CRATER = 73;
    /**
     * v0.8.1 Breaker Cleave vertical greatsword drop: from=ground impact origin,
     * to=fissure endpoint/direction, scale=size, durationTicks=18,
     * primaryColor=pure silver white, inheritedColor=dye/secondary color.
     */
    public static final byte FX_BREAKER_CLEAVE_DROP = 74;
    /**
     * v0.8.1 Breaker Cleave ground fissure: from=ground impact origin,
     * to=fissure endpoint, scale=width, durationTicks=16,
     * primaryColor=pure silver white, inheritedColor=dye/secondary color.
     */
    public static final byte FX_BREAKER_CLEAVE_FISSURE = 75;
    /**
     * v0.8.1 Excalibur Arc holy gold + milk-white 5-block wide arc sweep:
     * from=sweep center, to=facing point, scale=radius, durationTicks=12.
     */
    public static final byte FX_EXCALIBUR_ARC = 76;
    /**
     * v0.8.1 Excalibur Aegis holy shield ring refresh/block feedback:
     * from=player position, to=player position, scale=radius, durationTicks=12.
     */
    public static final byte FX_EXCALIBUR_AEGIS = 77;
    /**
     * v0.8.1 True Umbral close guard ring: from=cast center, to=facing point,
     * scale=radius, durationTicks=10.
     */
    public static final byte FX_TRUE_UMBRAL_RING = 78;
    /**
     * v0.8.1 True Umbral piercing spinning disc: from=launch origin, to=actual clipped end,
     * scale=disc radius, durationTicks=actual flight ticks.
     */
    public static final byte FX_TRUE_UMBRAL_DISC = 79;
    /**
     * v0.9.0 True Excalibur Arc: 180-degree double-layer pink-gold arc sliding right to left
     * across a 90-degree sweep (total 270-degree envelope).
     * from = slash center, to = center + aimForward * radius, scale = radius,
     * durationTicks = 16, seed = packed yaw/pitch OR flag (low 16 bits yaw, high 16 bits pitch).
     */
    public static final byte FX_TRUE_EXCALIBUR_ARC = 80;
    /**
     * v0.9.0 Terra Blade beats 1/2 crossing diagonal slash.
     * from = slash center, to = endpoint, scale = effScale, durationTicks = 10,
     * seed bit0 = direction (0 = right-to-left, 1 = left-to-right).
     */
    public static final byte FX_TERRA_SLASH = 81;
    /**
     * v0.9.0 Terra Blade beat 3 small body spin light.
     * from = spin center, to = center, scale = radius, durationTicks = 12, seed = random.
     */
    public static final byte FX_TERRA_SPIN = 82;
    /**
     * v0.9.0 Terra Blade beat 3 single one-pixel emerald flying sword.
     * from = launch origin, to = clipped endpoint, scale = effScale, durationTicks = 10,
     * seed = beam index (0..2).
     */
    public static final byte FX_TERRA_BEAM_SWORD = 83;
    /**
     * v0.9.0 Terra Blade beat 4 light-gathering sweep + giant blue-to-green glowing crescent.
     * from = launch origin, to = clipped endpoint (up to 16 blocks), scale = scale,
     * durationTicks = 18, seed = random.
     */
    public static final byte FX_TERRA_CRESCENT = 84;
    /**
     * v0.9.0 Horseman Blade leader dark-aura orange slash.
     * from = slash center, to = endpoint, scale = effScale, durationTicks = 12, seed = random.
     */
    public static final byte FX_HORSEMAN_SLASH = 85;
    /**
     * v0.9.0 Horseman Pumpkin tracking/retarget segment.
     * from = current segment start, to = current segment target, scale = effScale,
     * durationTicks = segment duration, seed = tracker id.
     */
    public static final byte FX_HORSEMAN_PUMPKIN = 86;
    /**
     * v0.9.0 Horseman Pumpkin impact burst / ghost fire ignition.
     * from = impact center, to = impact center, scale = effScale, durationTicks = 14,
     * seed = random.
     */
    public static final byte FX_HORSEMAN_IGNITE = 87;
    /**
     * v0.9.0 Festive Blade leader 3D glowing golden star straight flight.
     * from = launch origin, to = clipped endpoint (11 blocks), scale = effScale,
     * durationTicks = flight ticks, seed = random.
     */
    public static final byte FX_FESTIVE_STAR = 88;
    /**
     * v0.9.0 Festive bauble falling trajectory.
     * from = release point, to = landing point, scale = effScale, durationTicks = fall ticks,
     * seed = colour index 0..3.
     */
    public static final byte FX_FESTIVE_BAUBLE = 89;
    /**
     * v0.9.0 Festive bauble glass shatter burst.
     * from = burst center, to = burst center, scale = effScale, durationTicks = 12,
     * seed = colour index 0..3.
     */
    public static final byte FX_FESTIVE_SHATTER = 90;
    /**
     * v0.9.0 Star Wrath single diagonal meteor.
     * from = high-altitude start, to = impact point, scale = effScale, durationTicks = fall ticks,
     * seed = colour stage (0 yellow / 1 pink / 2 orange).
     */
    public static final byte FX_STAR_WRATH_METEOR = 91;
    /**
     * v0.9.0 Star Wrath landing burst.
     * from = impact center, to = impact center, scale = radius, durationTicks = 16,
     * seed = colour stage (0 yellow / 1 pink / 2 orange).
     */
    public static final byte FX_STAR_WRATH_BURST = 92;
    /**
     * v0.9.0 Meow Prism single flight / bounce arc segment.
     * from = segment start, to = segment end, scale = effScale, durationTicks = segment ticks,
     * seed = bounce segment index 0..4.
     */
    public static final byte FX_MEOW_TRAIL = 93;
    /**
     * v0.9.0 Meow Prism bounce / final rainbow mini-burst.
     * from = bounce point, to = bounce point, scale = effScale, durationTicks = 10,
     * seed = bounce index 0..4.
     */
    public static final byte FX_MEOW_BOUNCE = 94;
    /**
     * v0.9.0 Zenith Chorus single wall-piercing returning sword shadow.
     * from = launch focus (caster/chest), to = far target focus, scale = effScale,
     * durationTicks = orbit segment ticks,
     * seed = packed sword index / tilt index / chain #blade colour index:
     * bits 0..3 sword index (0..2), bits 4..7 tilt index, bits 8..15 blade colour index.
     */
    public static final byte FX_ZENITH_ORBIT = 95;
    /**
     * v0.10.0 Yoyo element-trait burst: from=contact point, to=target/AABB center,
     * scale=effScale, durationTicks=10, seed=packed style ordinal / hit count.
     */
    public static final byte FX_YOYO_ELEMENT_BURST = 96;
    /**
     * v0.10.0 Lunar Chakram "归鞘鸣" return-to-hand chime convergence:
     * from=main chakram position, to=owner hand, scale=effScale, durationTicks=8,
     * seed=instanceVersion.
     */
    public static final byte FX_CHAKRAM_SHEATH_CHIME = 97;
    /**
     * v0.10.0 Star Chain Flail "弦振" tautness crossing ripple:
     * from=owner hand, to=flail head, scale=effScale, durationTicks=8,
     * seed=(rope length * 16) as int.
     */
    public static final byte FX_FLAIL_TAUT_WAVE = 98;
    /**
     * v0.10.0 Back-slot Prism Ribbon fade-in: from=entry origin, to=first pierce point,
     * scale=effScale, durationTicks=3, seed=random.
     */
    public static final byte FX_RIBBON_FADE_IN = 99;
    /**
     * v0.10.0 Back-slot Prism Ribbon piercing sweep: from=pierce start, to=pierce end,
     * scale=effScale, durationTicks=4, seed=mark hue.
     */
    public static final byte FX_RIBBON_PIERCE = 100;
    /**
     * v0.10.0 Back-slot Prism Ribbon damped glide fade-out: from=pierce end to=glide end,
     * scale=effScale, durationTicks=6..9, seed=mark hue.
     */
    public static final byte FX_RIBBON_GLIDE_FADE = 101;
    /**
     * v0.10.0 Prism Ribbon mark crystal lock: from=target AABB center, to=target center,
     * scale=effScale, durationTicks=mark duration, seed=(markHue << 8) | targetId.
     */
    public static final byte FX_PRISM_RIBBON_MARK = 102;
    /**
     * v0.10.0 Star Chain Flail active recall sweep: from=recall start, to=hand anchor,
     * scale=effScale, durationTicks=6, seed=random.
     */
    public static final byte FX_FLAIL_RECALL_SWEEP = 103;

    public final byte fxType;
    public final double x;
    public final double y;
    public final double z;
    public final double toX;
    public final double toY;
    public final double toZ;
    public final int primaryColor;
    public final int inheritedColor;
    public final byte domainOrdinal;
    public final byte inheritedDomainOrdinal;
    public final float scale;
    public final int durationTicks;
    public final int seed;

    public S2CChordFxPacket(byte fxType, double x, double y, double z,
                            double toX, double toY, double toZ,
                            int primaryColor, int inheritedColor,
                            byte domainOrdinal, byte inheritedDomainOrdinal,
                            float scale, int durationTicks, int seed) {
        this.fxType = fxType;
        this.x = x;
        this.y = y;
        this.z = z;
        this.toX = toX;
        this.toY = toY;
        this.toZ = toZ;
        this.primaryColor = primaryColor;
        this.inheritedColor = inheritedColor;
        this.domainOrdinal = domainOrdinal;
        this.inheritedDomainOrdinal = inheritedDomainOrdinal;
        this.scale = scale;
        this.durationTicks = durationTicks;
        this.seed = seed;
    }

    public S2CChordFxPacket(FriendlyByteBuf buf) {
        this(
                buf.readByte(),
                buf.readDouble(), buf.readDouble(), buf.readDouble(),
                buf.readDouble(), buf.readDouble(), buf.readDouble(),
                buf.readInt(), buf.readInt(),
                buf.readByte(), buf.readByte(),
                buf.readFloat(), buf.readInt(), buf.readInt()
        );
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeByte(fxType);
        buf.writeDouble(x);
        buf.writeDouble(y);
        buf.writeDouble(z);
        buf.writeDouble(toX);
        buf.writeDouble(toY);
        buf.writeDouble(toZ);
        buf.writeInt(primaryColor);
        buf.writeInt(inheritedColor);
        buf.writeByte(domainOrdinal);
        buf.writeByte(inheritedDomainOrdinal);
        buf.writeFloat(scale);
        buf.writeInt(durationTicks);
        buf.writeInt(seed);
    }

    public static S2CChordFxPacket decode(FriendlyByteBuf buf) {
        return new S2CChordFxPacket(buf);
    }

    public static void handle(S2CChordFxPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        if (ctx.getDirection().getReceptionSide().isClient()) {
            ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> ChordClientBridge.dispatchFx(msg)));
        }
        ctx.setPacketHandled(true);
    }

    public byte fxType() {
        return fxType;
    }

    public double x() {
        return x;
    }

    public double y() {
        return y;
    }

    public double z() {
        return z;
    }

    public double toX() {
        return toX;
    }

    public double toY() {
        return toY;
    }

    public double toZ() {
        return toZ;
    }

    public int primaryColor() {
        return primaryColor;
    }

    public int inheritedColor() {
        return inheritedColor;
    }

    public byte domainOrdinal() {
        return domainOrdinal;
    }

    public byte inheritedDomainOrdinal() {
        return inheritedDomainOrdinal;
    }

    public float scale() {
        return scale;
    }

    public int durationTicks() {
        return durationTicks;
    }

    public int seed() {
        return seed;
    }
}

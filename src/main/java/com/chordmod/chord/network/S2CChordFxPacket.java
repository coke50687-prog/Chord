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
    /** v0.3.0 Myriad Swords: from=ground impact center, to=overhead Bagua array center, seed=sword rain layout seed. */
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
    /** v0.5.0 Sky Fracture: from=caster chest/shoulders, to=target center, scale=effScale, durationTicks=18. */
    public static final byte FX_SKY_FRACTURE = 38;
    /** v0.5.0 Ethereal Blades: from=caster back origin, to=target center, scale=effScale, durationTicks=16, seed=arc angle seed. */
    public static final byte FX_ETHEREAL_BLADES = 39;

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

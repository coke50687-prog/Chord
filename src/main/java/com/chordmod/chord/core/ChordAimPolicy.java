package com.chordmod.chord.core;

import net.minecraft.world.phys.Vec3;

/**
 * Unified pure-function 3D aim policy shared by server logic and client empty-swing gating.
 *
 * <ul>
 *   <li>{@link #FULL_3D}: preserve the full look pitch, including vertical aim. When the raw
 *       direction is (nearly) vertical the horizontal frame is recovered from
 *       {@code fallbackYawDeg}, so {@code right}/{@code up} never collapse to zero vectors.</li>
 *   <li>{@link #PITCH_CLAMPED}: clamp pitch to the configured limit (default +/-50 degrees)
 *       before rebuilding the forward vector.</li>
 *   <li>{@link #GROUND_HORIZONTAL}: project the aim direction onto the horizontal XZ plane.</li>
 * </ul>
 */
public enum ChordAimPolicy {
    FULL_3D,
    PITCH_CLAMPED,
    GROUND_HORIZONTAL;

    /** Default pitch clamp used by {@link #PITCH_CLAMPED} (degrees). */
    public static final double DEFAULT_PITCH_CLAMP_DEG = 50.0D;

    private static final double VERTICAL_EPSILON = 1.0E-4D;
    private static final double ZERO_EPSILON = 1.0E-12D;

    /**
     * Nested alias for callers that refer to {@code ChordAimPolicy.AimBasis}; it extends the
     * top-level {@link com.chordmod.chord.core.AimBasis} so both spellings are interchangeable.
     */
    public static final class AimBasis extends com.chordmod.chord.core.AimBasis {
        public AimBasis(Vec3 forward, Vec3 right, Vec3 up, float yawDeg, float pitchDeg) {
            super(forward, right, up, yawDeg, pitchDeg);
        }
    }

    /**
     * Resolves a finite, orthonormal aiming basis.
     *
     * @param policy         aiming policy to apply; {@code null} falls back to {@link #FULL_3D}
     * @param rawForward     raw look/aim vector (does not need to be normalized)
     * @param fallbackYawDeg Minecraft-style yaw in degrees used when the raw vector has no
     *                       usable horizontal component (vertical +/-90 degrees)
     */
    public static AimBasis resolve(ChordAimPolicy policy, Vec3 rawForward, float fallbackYawDeg) {
        return resolve(policy, rawForward, fallbackYawDeg, DEFAULT_PITCH_CLAMP_DEG);
    }

    public static AimBasis resolve(ChordAimPolicy policy, Vec3 rawForward, float fallbackYawDeg,
                                   double pitchClampDeg) {
        ChordAimPolicy resolvedPolicy = policy == null ? FULL_3D : policy;
        float yawFallback = Float.isFinite(fallbackYawDeg) ? fallbackYawDeg : 0.0F;
        double clamp = Double.isFinite(pitchClampDeg)
                ? Math.max(0.0D, Math.min(90.0D, pitchClampDeg))
                : DEFAULT_PITCH_CLAMP_DEG;

        Vec3 raw = sanitize(rawForward);
        if (raw == null) {
            return buildFromYawPitch(yawFallback, 0.0D, yawFallback);
        }

        double horizontal = Math.hypot(raw.x, raw.z);
        boolean nearVertical = horizontal < VERTICAL_EPSILON;
        float yaw = nearVertical
                ? yawFallback
                : (float) Math.toDegrees(Math.atan2(-raw.x, raw.z));
        double rawPitch = Math.toDegrees(Math.asin(clampUnit(-raw.y)));

        if (resolvedPolicy == GROUND_HORIZONTAL) {
            return buildFromYawPitch(yaw, 0.0D, yawFallback);
        }
        if (resolvedPolicy == PITCH_CLAMPED) {
            double pitch = Math.max(-clamp, Math.min(clamp, rawPitch));
            return buildFromYawPitch(yaw, pitch, yawFallback);
        }

        // FULL_3D: preserve the exact normalized look direction, but recover a stable
        // horizontal frame from the fallback yaw when the direction is vertical.
        Vec3 forward = raw;
        Vec3 right;
        if (nearVertical) {
            double yawRad = Math.toRadians(yawFallback);
            right = new Vec3(-Math.cos(yawRad), 0.0D, -Math.sin(yawRad));
        } else {
            right = forward.cross(new Vec3(0.0D, 1.0D, 0.0D));
            if (right.lengthSqr() < ZERO_EPSILON) {
                double yawRad = Math.toRadians(yawFallback);
                right = new Vec3(-Math.cos(yawRad), 0.0D, -Math.sin(yawRad));
            } else {
                right = right.normalize();
            }
        }
        Vec3 up = right.cross(forward);
        if (up.lengthSqr() < ZERO_EPSILON) {
            // Extremely defensive fallback; should be unreachable for unit vectors.
            double yawRad = Math.toRadians(yawFallback);
            up = new Vec3(-Math.sin(yawRad), 0.0D, Math.cos(yawRad));
        } else {
            up = up.normalize();
        }
        return new AimBasis(forward, right, up, yaw, (float) rawPitch);
    }

    private static AimBasis buildFromYawPitch(double yawDeg, double pitchDeg, float fallbackYawDeg) {
        double yawRad = Math.toRadians(yawDeg);
        double pitchRad = Math.toRadians(pitchDeg);
        double cosPitch = Math.cos(pitchRad);
        Vec3 forward = new Vec3(-Math.sin(yawRad) * cosPitch,
                -Math.sin(pitchRad),
                Math.cos(yawRad) * cosPitch).normalize();
        double yawRadSafe = Math.toRadians(Double.isFinite(yawDeg) ? yawDeg : fallbackYawDeg);
        Vec3 right = new Vec3(-Math.cos(yawRadSafe), 0.0D, -Math.sin(yawRadSafe)).normalize();
        Vec3 up = right.cross(forward);
        if (up.lengthSqr() < ZERO_EPSILON) {
            up = new Vec3(0.0D, 1.0D, 0.0D);
            if (Math.abs(forward.dot(up)) > 0.999D) {
                up = new Vec3(-Math.sin(yawRadSafe), 0.0D, Math.cos(yawRadSafe));
            }
        } else {
            up = up.normalize();
        }
        return new AimBasis(forward, right, up, (float) yawDeg, (float) pitchDeg);
    }

    private static Vec3 sanitize(Vec3 raw) {
        if (raw == null) {
            return null;
        }
        if (!Double.isFinite(raw.x) || !Double.isFinite(raw.y) || !Double.isFinite(raw.z)) {
            return null;
        }
        double lengthSq = raw.lengthSqr();
        if (lengthSq < ZERO_EPSILON) {
            return null;
        }
        return raw.normalize();
    }

    private static double clampUnit(double value) {
        return Math.max(-1.0D, Math.min(1.0D, value));
    }
}

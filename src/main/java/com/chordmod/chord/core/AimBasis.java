package com.chordmod.chord.core;

import net.minecraft.world.phys.Vec3;

/**
 * Immutable right-handed aiming basis resolved by {@link ChordAimPolicy}.
 *
 * <p>{@code forward} is the normalized aim direction, {@code right} is perpendicular to
 * {@code forward} and horizontal whenever the forward vector is not vertical, and
 * {@code up = right x forward}. All three vectors are guaranteed to be finite, non-zero and
 * orthonormal even when the raw look direction is exactly vertical.</p>
 */
public class AimBasis {
    public final Vec3 forward;
    public final Vec3 right;
    public final Vec3 up;
    public final float yawDeg;
    public final float pitchDeg;

    public AimBasis(Vec3 forward, Vec3 right, Vec3 up, float yawDeg, float pitchDeg) {
        this.forward = forward == null ? new Vec3(0.0D, 0.0D, 1.0D) : forward;
        this.right = right == null ? new Vec3(-1.0D, 0.0D, 0.0D) : right;
        this.up = up == null ? new Vec3(0.0D, 1.0D, 0.0D) : up;
        this.yawDeg = yawDeg;
        this.pitchDeg = pitchDeg;
    }

    public Vec3 forward() {
        return forward;
    }

    public Vec3 right() {
        return right;
    }

    public Vec3 up() {
        return up;
    }

    public float yawDeg() {
        return yawDeg;
    }

    public float pitchDeg() {
        return pitchDeg;
    }

    /** Converts local (forward, right, up) coordinates into a world-space offset. */
    public Vec3 localOffset(double forwardOffset, double rightOffset, double upOffset) {
        return forward.scale(forwardOffset)
                .add(right.scale(rightOffset))
                .add(up.scale(upOffset));
    }

    /** Converts local coordinates relative to {@code origin} into a world-space point. */
    public Vec3 pointFrom(Vec3 origin, double forwardOffset, double rightOffset, double upOffset) {
        Vec3 base = origin == null ? Vec3.ZERO : origin;
        return base.add(localOffset(forwardOffset, rightOffset, upOffset));
    }

    /** Returns true when the basis is orthonormal within {@code epsilon}. */
    public boolean isOrthonormal(double epsilon) {
        double eps = Math.max(0.0D, epsilon);
        return Math.abs(forward.lengthSqr() - 1.0D) <= eps
                && Math.abs(right.lengthSqr() - 1.0D) <= eps
                && Math.abs(up.lengthSqr() - 1.0D) <= eps
                && Math.abs(forward.dot(right)) <= eps
                && Math.abs(forward.dot(up)) <= eps
                && Math.abs(right.dot(up)) <= eps;
    }
}

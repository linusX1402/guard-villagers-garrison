package io.github.linusx1402.garrison.rules;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The strip in front of a spear guard that its lunge sweeps.
 *
 * <p>Why: a charging spear hits everything inside its reach on the way, so a guard must not charge or keep charging
 * with a villager, a player or a golem in that strip. Pure geometry, so it can be tested without a level.
 */
public final class SpearLane {
    /** The spear's {@code AttackRange} max reach in blocks (vanilla {@code Item.Properties.spear}). */
    public static final double REACH = 4.5;
    /** Full width of the lane in blocks; pass half of it to {@link #inLane}. */
    public static final double WIDTH = 1.5;

    private SpearLane() {}

    /**
     * Whether {@code box} touches the lane: the segment from {@code from} along the unit vector {@code dir} for
     * {@code length} blocks, widened by {@code halfWidth} in every direction.
     */
    public static boolean inLane(Vec3 from, Vec3 dir, double length, double halfWidth, AABB box) {
        if (length <= 0) return false;
        AABB wide = box.inflate(halfWidth);
        if (wide.contains(from)) return true;
        return wide.clip(from, from.add(dir.scale(length))).isPresent();
    }

    /** A box that holds the whole lane, for the entity search. */
    public static AABB bounds(Vec3 from, Vec3 dir, double length, double halfWidth) {
        return new AABB(from, from.add(dir.scale(length))).inflate(halfWidth);
    }
}

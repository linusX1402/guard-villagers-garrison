package io.github.linusx1402.garrison.client.screen.preview;

import io.github.linusx1402.garrison.rules.MountKind;
import java.util.ArrayList;
import java.util.List;

/**
 * The pure part of the mount preview: where the riders sit relative to the mount and how large the whole group is drawn.
 * No Minecraft classes, so it runs in a plain unit test. Lengths are in blocks. Frame: the mount stands at the origin
 * (feet), looks along +Z, Y is up.
 */
public final class PreviewLayout {
    private PreviewLayout() {}

    /** Keeps a little air around the group; the same factor the single guard preview always used. */
    static final float HEIGHT_MARGIN = 1.25F;
    static final float WIDTH_MARGIN = 1.15F;
    /** Half of the group's footprint that counts for the width: the view is three-quarter, so not the full length. */
    static final float FOOTPRINT_SHARE = 0.85F;
    /** The model origin sits this far below the feet. */
    static final float FEET_LIFT = 0.0625F;
    /** Width of a guard. */
    public static final float GUARD_WIDTH = 0.6F;

    /** A body in the group. {@code radius} is half its footprint, {@code x,y,z} the middle of its feet. */
    public record Box(float x, float y, float z, float radius, float height) {
        public Box {
            radius = Math.max(radius, 0.05F);
            height = Math.max(height, 0.1F);
        }

        float top() {
            return y + height;
        }

        float reach() {
            return (float) Math.hypot(x, z) + radius;
        }
    }

    /** The picture scale in pixels per block and the height the group's middle sits at. */
    public record Fit(float scale, float centreY, float width, float height) {}

    /** Where a rider sits in the mount's frame: Z along the mount, front seat first. */
    public static float seatZ(MountKind kind, int seat) {
        if (kind == MountKind.CAMEL) return seat == 0 ? 0.5F : -0.7F;
        return 0.0F;
    }

    /** Half the footprint of the mount seen from above (its length, not its width). */
    public static float mountRadius(MountKind kind) {
        return kind == MountKind.CAMEL ? 1.3F : 1.0F;
    }

    /** How many riders the preview draws on the kind: one, or two on a camel when a partner is known. */
    public static int riderCount(MountKind kind, boolean hasPartner) {
        return hasPartner && kind.seats() >= 2 ? 2 : 1;
    }

    /**
     * The mount first, then the riders front to back.
     *
     * @param seatY       height of the seat above the mount's feet (the passenger attachment point)
     * @param riderLift   how far the rider's feet hang below the attachment point (its vehicle attachment, usually negative up)
     * @param mountHeight height of the mount
     * @param riderHeight height of a guard
     */
    public static List<Box> boxes(MountKind kind, int riders, float seatY, float riderLift, float mountHeight, float riderHeight) {
        List<Box> out = new ArrayList<>(riders + 1);
        out.add(new Box(0.0F, 0.0F, 0.0F, mountRadius(kind), mountHeight));
        for (int i = 0; i < riders; i++) {
            out.add(new Box(0.0F, seatY - riderLift, seatZ(kind, i), GUARD_WIDTH / 2.0F, riderHeight));
        }
        return out;
    }

    /** Scale and centre so that all boxes fit a picture of this size in pixels. Never returns a zero or negative scale. */
    public static Fit fit(List<Box> boxes, int widthPx, int heightPx) {
        float minY = Float.MAX_VALUE, maxY = -Float.MAX_VALUE, reach = 0.0F;
        for (Box b : boxes) {
            minY = Math.min(minY, b.y());
            maxY = Math.max(maxY, b.top());
            reach = Math.max(reach, b.reach());
        }
        if (boxes.isEmpty()) {
            minY = 0.0F;
            maxY = 1.0F;
            reach = 0.5F;
        }
        float height = Math.max(0.5F, maxY - minY);
        float width = Math.max(0.5F, 2.0F * reach * FOOTPRINT_SHARE);
        float byHeight = Math.max(1, heightPx) / (height * HEIGHT_MARGIN);
        float byWidth = Math.max(1, widthPx) / (width * WIDTH_MARGIN);
        return new Fit(Math.max(0.1F, Math.min(byHeight, byWidth)), (minY + maxY) / 2.0F + FEET_LIFT, width, height);
    }
}

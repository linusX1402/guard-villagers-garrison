package io.github.linusx1402.garrison.client.orders;

import io.github.linusx1402.garrison.client.screen.TerritoryColours;
import io.github.linusx1402.garrison.network.RideBlockersPayload;
import io.github.linusx1402.garrison.rules.Rideable;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/**
 * Geometry of the blocks that keep a horse from a duty: a red box round the whole block for wall-like causes (ladder, door,
 * narrow gap, low ceiling) and a flat red top-face outline for ground causes (drop, climb, deep water, no path). Pure geometry.
 */
final class RideBlockerScenes {
    private static final int FILL = 0x40000000 | (TerritoryColours.BLOCKED_FOR_RIDERS & 0xFFFFFF);
    private static final double INSET = 0.01;

    private RideBlockerScenes() {}

    static boolean wallLike(Rideable.Reason reason) {
        return switch (reason) {
            case LADDER, DOOR, NARROW, LOW_CEILING -> true;
            default -> false;
        };
    }

    static Scene build(RideBlockersPayload payload) {
        Scene scene = new Scene();
        LongSet ground = new LongOpenHashSet();
        for (RideBlockersPayload.BlockerCell c : payload.cells()) {
            BlockPos p = c.pos();
            if (wallLike(c.reason())) {
                scene.box(p.getX() - INSET, p.getY() - INSET, p.getZ() - INSET, p.getX() + 1 + INSET, p.getY() + 1 + INSET, p.getZ() + 1 + INSET,
                        TerritoryColours.BLOCKED_FOR_RIDERS, FILL);
            } else {
                ground.add(CellOutline.key(p.getX(), p.getY(), p.getZ()));
            }
        }
        CellOutline.draw(ground, scene, TerritoryColours.BLOCKED_FOR_RIDERS, FILL, CellOutline.HOVER_LIFT);
        return scene;
    }

    /** The reason text of the blocker at {@code pos}, or null. */
    static @Nullable Component reasonAt(RideBlockersPayload payload, BlockPos pos) {
        for (RideBlockersPayload.BlockerCell c : payload.cells()) {
            if (c.pos().equals(pos)) return Component.translatable("message.guardvillagersgarrison.ride_blocker." + c.reason().key());
        }
        return null;
    }
}

package io.github.linusx1402.garrison.rules;

import java.util.Optional;
import net.minecraft.core.GlobalPos;

/**
 * The home of a camp guard when it is (re)assigned to a camp or the camp is broken. Pure. A stored home survives only while
 * it can belong to the current camp: same dimension and within {@code maxDistance} blocks of its centre (a player may have
 * moved it near the camp). Any other stored home is a leftover of a camp that no longer exists and gives way to the centre.
 */
public final class CampHome {
    private CampHome() {}

    public static GlobalPos pick(Optional<GlobalPos> stored, GlobalPos centre, int maxDistance) {
        if (stored.isEmpty()) return centre;
        GlobalPos home = stored.get();
        if (!home.dimension().equals(centre.dimension())) return centre;
        long max = maxDistance;
        return home.pos().distSqr(centre.pos()) <= max * max ? home : centre;
    }
}

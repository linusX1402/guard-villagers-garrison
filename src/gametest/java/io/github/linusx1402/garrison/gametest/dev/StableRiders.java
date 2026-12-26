package io.github.linusx1402.garrison.gametest.dev;

import io.github.linusx1402.garrison.worldgen.GuardSpawns;
import java.util.Map;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

/**
 * How many guards the dev tools and tests expect at a building. A building has one guard per marker; a stable also has
 * the riders its spawn jigsaws bring, which no marker shows.
 */
public final class StableRiders {
    /** Mounted guards the spawn jigsaws of each style's stable bring. The desert camel pair is not spawned yet. */
    private static final Map<String, Integer> RIDERS = Map.of("plains", 1, "desert", 0);

    private StableRiders() {}

    public static int riders(String style, String type) {
        return type.equals("stable") ? RIDERS.getOrDefault(style, 0) : 0;
    }

    public static int expectedGuards(String style, String type, StructureTemplate template) {
        return GuardSpawns.markerCount(template) + riders(style, type);
    }
}

package io.github.linusx1402.garrison.command;

import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.Settlement;
import java.util.Comparator;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

/** The settlement a command position "near" means: the one claiming the chunk, else the one whose padding holds it. */
final class LandLookup {
    private LandLookup() {}

    static Optional<Settlement> near(GarrisonData data, ResourceKey<Level> dimension, BlockPos pos) {
        Optional<Settlement> inside = data.settlementAt(dimension, pos);
        return inside.isPresent() ? inside : data.paddingSettlementAt(dimension, pos);
    }

    /** The settlement in the dimension with the nearest centre, however far away. */
    static Optional<Settlement> nearest(GarrisonData data, ResourceKey<Level> dimension, BlockPos pos) {
        return data.settlements().stream().filter(s -> s.dimension().equals(dimension))
                .min(Comparator.comparingDouble(s -> s.horizontalDistance(pos)));
    }

    static boolean anyIn(GarrisonData data, ResourceKey<Level> dimension) {
        return data.settlements().stream().anyMatch(s -> s.dimension().equals(dimension));
    }
}

package io.github.linusx1402.garrison.command;

import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.Settlement;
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

    static boolean anyIn(GarrisonData data, ResourceKey<Level> dimension) {
        return data.settlements().stream().anyMatch(s -> s.dimension().equals(dimension));
    }
}

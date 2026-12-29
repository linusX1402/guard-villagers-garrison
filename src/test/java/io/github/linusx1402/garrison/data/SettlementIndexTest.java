package io.github.linusx1402.garrison.data;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.model.SettlementKind;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.Test;

class SettlementIndexTest {
    private static final int RADIUS = 96;

    /** What the old nearest-centre query returned: the first of the distance-ordered list. */
    private static Optional<Settlement> nearestOf(SettlementIndex index, ResourceKey<Level> dimension, BlockPos pos, int radius) {
        return index.within(dimension, pos, radius).stream().findFirst();
    }

    /** The scan GarrisonData used before the index: nearest within radius, first registered on a tie. */
    private static Optional<Settlement> linear(List<Settlement> all, ResourceKey<Level> dimension, BlockPos pos, int radius) {
        Settlement best = null;
        double bestDistance = Double.MAX_VALUE;
        for (Settlement s : all) {
            if (!s.dimension().equals(dimension)) continue;
            double d = s.horizontalDistance(pos);
            if (d <= radius && d < bestDistance) {
                best = s;
                bestDistance = d;
            }
        }
        return Optional.ofNullable(best);
    }

    private static Settlement settlement(ResourceKey<Level> dimension, int x, int z) {
        return new Settlement(UUID.randomUUID(), SettlementKind.BOARD, dimension, new BlockPos(x, 64, z));
    }

    @Test
    void agreesWithALinearScanOnRandomData() {
        Random random = new Random(42);
        List<Settlement> all = new ArrayList<>();
        SettlementIndex index = new SettlementIndex();
        List<ResourceKey<Level>> dimensions = List.of(Level.OVERWORLD, Level.NETHER);
        for (int i = 0; i < 300; i++) {
            Settlement s = settlement(dimensions.get(random.nextInt(2)), random.nextInt(4000) - 2000, random.nextInt(4000) - 2000);
            all.add(s);
            index.add(s);
        }
        for (int i = 0; i < 4000; i++) {
            ResourceKey<Level> dimension = dimensions.get(random.nextInt(2));
            BlockPos pos = new BlockPos(random.nextInt(4400) - 2200, 64, random.nextInt(4400) - 2200);
            int radius = i % 5 == 0 ? 400 : RADIUS;
            assertEquals(linear(all, dimension, pos, radius), nearestOf(index, dimension, pos, radius), pos + " r=" + radius);
        }
    }

    @Test
    void cellEdgesAndBoundariesAgree() {
        List<Settlement> all = new ArrayList<>();
        SettlementIndex index = new SettlementIndex();
        // Centres on and next to cell borders (multiples of 256), negative ones included.
        for (int x : new int[]{-257, -256, -255, -1, 0, 255, 256, 257}) {
            Settlement s = settlement(Level.OVERWORLD, x, x == 0 ? 256 : -256);
            all.add(s);
            index.add(s);
        }
        for (int x = -400; x <= 400; x += 7) {
            for (int z = -400; z <= 400; z += 7) {
                BlockPos pos = new BlockPos(x, 64, z);
                assertEquals(linear(all, Level.OVERWORLD, pos, RADIUS), nearestOf(index, Level.OVERWORLD, pos, RADIUS), pos.toString());
            }
        }
        // The boundary itself counts, one block further does not.
        Settlement only = settlement(Level.NETHER, 300, 0);
        index.add(only);
        assertEquals(Optional.of(only), nearestOf(index, Level.NETHER, new BlockPos(300 + RADIUS, 0, 0), RADIUS));
        assertEquals(Optional.empty(), nearestOf(index, Level.NETHER, new BlockPos(300 + RADIUS + 1, 0, 0), RADIUS));
    }

    @Test
    void tieGoesToTheFirstRegistered() {
        SettlementIndex index = new SettlementIndex();
        Settlement first = settlement(Level.OVERWORLD, -10, 0);
        Settlement second = settlement(Level.OVERWORLD, 10, 0);
        // Registered second, but in the other cell: the tie must still go to the first.
        index.add(first);
        index.add(second);
        assertEquals(Optional.of(first), nearestOf(index, Level.OVERWORLD, new BlockPos(0, 64, 0), RADIUS));
    }

    @Test
    void removalLeavesTheRestAndHugeRadiiStillWork() {
        Random random = new Random(7);
        List<Settlement> all = new ArrayList<>();
        SettlementIndex index = new SettlementIndex();
        for (int i = 0; i < 100; i++) {
            Settlement s = settlement(Level.OVERWORLD, random.nextInt(2000) - 1000, random.nextInt(2000) - 1000);
            all.add(s);
            index.add(s);
        }
        for (int i = 0; i < 100; i += 3) {
            index.remove(all.get(i).id());
        }
        List<Settlement> left = new ArrayList<>();
        for (int i = 0; i < 100; i++) if (i % 3 != 0) left.add(all.get(i));
        assertEquals(left.size(), index.size());
        for (int i = 0; i < 500; i++) {
            BlockPos pos = new BlockPos(random.nextInt(2400) - 1200, 64, random.nextInt(2400) - 1200);
            assertEquals(linear(left, Level.OVERWORLD, pos, RADIUS), nearestOf(index, Level.OVERWORLD, pos, RADIUS));
            // The command line asks with Integer.MAX_VALUE.
            assertEquals(linear(left, Level.OVERWORLD, pos, Integer.MAX_VALUE), nearestOf(index, Level.OVERWORLD, pos, Integer.MAX_VALUE));
        }
        index.remove(UUID.randomUUID());
        assertTrue(index.size() == left.size());
    }

    @Test
    void dataUsesTheIndexAfterLoad() {
        GarrisonData data = new GarrisonData();
        Settlement a = data.registerSettlement(SettlementKind.VILLAGE, Level.OVERWORLD, new BlockPos(0, 64, 0));
        Settlement b = data.registerSettlement(SettlementKind.VILLAGE, Level.OVERWORLD, new BlockPos(1000, 64, 0));
        var encoded = GarrisonData.CODEC.encodeStart(com.mojang.serialization.JsonOps.INSTANCE, data).getOrThrow();
        GarrisonData loaded = GarrisonData.CODEC.parse(com.mojang.serialization.JsonOps.INSTANCE, encoded).getOrThrow();
        assertEquals(Optional.of(a), loaded.settlementAt(Level.OVERWORLD, new BlockPos(10, 64, 10)));
        assertEquals(Optional.of(b), loaded.settlementAt(Level.OVERWORLD, new BlockPos(1000, 64, 10)));
        assertEquals(Optional.empty(), loaded.settlementAt(Level.OVERWORLD, new BlockPos(500, 64, 0)));
    }

    /** All centres within the radius, nearest first, first registered on a tie: what a stray's drift scan reads. */
    private static List<Settlement> linearWithin(List<Settlement> all, ResourceKey<Level> dimension, BlockPos pos, int radius) {
        List<Settlement> found = new ArrayList<>();
        for (Settlement s : all) {
            if (s.dimension().equals(dimension) && s.horizontalDistance(pos) <= radius) found.add(s);
        }
        // List.sort is stable, so equal distances keep registration order.
        found.sort(java.util.Comparator.comparingDouble(s -> s.horizontalDistance(pos)));
        return found;
    }

    @Test
    void withinListsEveryCentreNearestFirst() {
        Random random = new Random(11);
        List<Settlement> all = new ArrayList<>();
        SettlementIndex index = new SettlementIndex();
        List<ResourceKey<Level>> dimensions = List.of(Level.OVERWORLD, Level.NETHER);
        for (int i = 0; i < 300; i++) {
            Settlement s = settlement(dimensions.get(random.nextInt(2)), random.nextInt(4000) - 2000, random.nextInt(4000) - 2000);
            all.add(s);
            index.add(s);
        }
        for (int i = 0; i < 2000; i++) {
            ResourceKey<Level> dimension = dimensions.get(random.nextInt(2));
            BlockPos pos = new BlockPos(random.nextInt(4400) - 2200, 64, random.nextInt(4400) - 2200);
            // 512 is the default drift range; 40000 forces the scan of every settlement.
            int radius = i % 7 == 0 ? 40000 : i % 2 == 0 ? 512 : RADIUS;
            assertEquals(linearWithin(all, dimension, pos, radius), index.within(dimension, pos, radius), pos + " r=" + radius);
        }
        assertEquals(List.of(), index.within(Level.END, BlockPos.ZERO, 512));
        // Boundary included, ties in registration order.
        SettlementIndex small = new SettlementIndex();
        Settlement first = settlement(Level.OVERWORLD, -10, 0);
        Settlement second = settlement(Level.OVERWORLD, 10, 0);
        Settlement far = settlement(Level.OVERWORLD, 0, 30);
        small.add(far);
        small.add(first);
        small.add(second);
        assertEquals(List.of(first, second, far), small.within(Level.OVERWORLD, BlockPos.ZERO, 30));
        assertEquals(List.of(first, second), small.within(Level.OVERWORLD, BlockPos.ZERO, 29));
    }
}

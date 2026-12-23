package io.github.linusx1402.garrison.worldgen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

class GarrisonQuotaTest {
    private static final Function<String, String> ID = s -> s;
    private static final String BARRACKS = "guardvillagersgarrison:village/plains/barracks";
    private static final String TOWER = "guardvillagersgarrison:village/plains/guard_tower";
    private static final String ARMOURY = "guardvillagersgarrison:village/plains/armoury";
    private static final String STREET = "guardvillagersgarrison:village/plains/streets/garrison_straight_01";
    private static final String HOUSE = "minecraft:village/plains/houses/plains_small_house_1";

    private static GarrisonQuota.Placed placed(int streets, String... types) {
        return new GarrisonQuota.Placed(new HashSet<>(List.of(types)), streets);
    }

    private static List<String> filter(List<String> list, GarrisonQuota.Placed placed, int quota, double promote, long seed) {
        return GarrisonQuota.filter(list, ID, () -> placed, quota, new Random(seed), promote);
    }

    @Test
    void rollFollowsTheWeights() {
        int[] weights = {40, 50, 8, 2};
        int[] counts = new int[4];
        Random seeds = new Random(7);
        int n = 100_000;
        for (int i = 0; i < n; i++) counts[GarrisonQuota.roll(GarrisonQuota.seedFor(seeds.nextLong()), weights)]++;
        for (int i = 0; i < 4; i++) {
            double share = 100.0 * counts[i] / n;
            assertEquals(weights[i], share, 1.0, "share of " + i + " buildings: " + share);
        }
    }

    @Test
    void rollIsDeterministicAndHandlesDegenerateWeights() {
        int[] weights = {40, 50, 8, 2};
        assertEquals(GarrisonQuota.roll(12345L, weights), GarrisonQuota.roll(12345L, weights));
        assertEquals(0, GarrisonQuota.roll(1L, new int[] {0, 0, 0, 0}));
        for (long seed = 0; seed < 200; seed++) assertEquals(3, GarrisonQuota.roll(seed, new int[] {0, 0, 0, 5}));
        for (long seed = 0; seed < 200; seed++) assertEquals(0, GarrisonQuota.roll(seed, new int[] {5, 0, 0, 0}));
    }

    @Test
    void classifiesTemplateIds() {
        assertEquals(GarrisonQuota.Kind.BUILDING, GarrisonQuota.classify(BARRACKS).kind());
        assertEquals("guard_tower", GarrisonQuota.classify(TOWER).type());
        assertEquals("armoury", GarrisonQuota.classify("guardvillagersgarrison:village/snowy/armoury").type());
        assertEquals(GarrisonQuota.Kind.STREET, GarrisonQuota.classify(STREET).kind());
        assertEquals(GarrisonQuota.Kind.OTHER, GarrisonQuota.classify(HOUSE).kind());
        assertEquals(GarrisonQuota.Kind.OTHER, GarrisonQuota.classify("minecraft:village/plains/streets/straight_01").kind());
        assertEquals(GarrisonQuota.Kind.OTHER, GarrisonQuota.classify(null).kind());
    }

    @Test
    void listsWithoutGarrisonElementsAreReturnedUntouched() {
        List<String> list = List.of(HOUSE, "minecraft:village/plains/streets/corner_01");
        assertSame(list, filter(list, placed(0), 0, 1.0, 1));
        assertSame(list, GarrisonQuota.filter(list, ID, () -> { throw new AssertionError("placed must not be read"); }, 0, new Random(1), 1.0));
    }

    @Test
    void neverAllowsASecondBuildingOfTheSameType() {
        List<String> pool = List.of(BARRACKS, TOWER, ARMOURY, BARRACKS, TOWER);
        Set<String> types = new HashSet<>();
        // build a whole village from the pool, as the placer does: ask, take the first candidate, remember its type
        for (int round = 0; round < 6; round++) {
            List<String> candidates = filter(pool, new GarrisonQuota.Placed(types, 3), 3, 0.0, round);
            for (String c : candidates) assertFalse(types.contains(GarrisonQuota.classify(c).type()), c + " was offered twice");
            if (candidates.isEmpty()) break;
            types.add(GarrisonQuota.classify(candidates.get(0)).type());
        }
        assertEquals(Set.of("barracks", "guard_tower", "armoury"), types);
    }

    @Test
    void dropsBuildingsOfTypesAlreadyPlaced() {
        assertEquals(List.of(TOWER, ARMOURY), filter(List.of(BARRACKS, TOWER, ARMOURY), placed(1, "barracks"), 3, 0.0, 1));
    }

    @Test
    void nothingPassesOnceTheQuotaIsReached() {
        List<String> pool = List.of(BARRACKS, TOWER, ARMOURY, STREET, HOUSE);
        for (int quota = 0; quota <= 3; quota++) {
            Set<String> types = new HashSet<>(List.of("barracks", "guard_tower", "armoury").subList(0, quota));
            List<String> out = filter(pool, new GarrisonQuota.Placed(types, quota), quota, 1.0, quota);
            assertEquals(List.of(HOUSE), out, "quota " + quota);
        }
    }

    @Test
    void quotaZeroDropsEverythingGarrison() {
        assertEquals(List.of(HOUSE), filter(List.of(BARRACKS, STREET, HOUSE, TOWER), placed(0), 0, 1.0, 1));
    }

    @Test
    void streetsAreDroppedOnceStreetsReachTheQuota() {
        assertEquals(List.of(HOUSE), filter(List.of(STREET, HOUSE, STREET), placed(1), 1, 1.0, 1));
        assertEquals(List.of(STREET, HOUSE, STREET), filter(List.of(STREET, HOUSE, STREET), placed(1), 2, 0.0, 1));
    }

    @Test
    void streetsMoveToTheFrontWithTheConfiguredChance() {
        List<String> pool = List.of(HOUSE, BARRACKS, STREET, HOUSE, STREET);
        assertEquals(List.of(STREET, STREET, HOUSE, BARRACKS, HOUSE), filter(pool, placed(0), 3, 1.0, 1));
        assertEquals(pool, filter(pool, placed(0), 3, 0.0, 1));

        Random random = new Random(3);
        int front = 0, n = 20_000;
        for (int i = 0; i < n; i++) if (GarrisonQuota.filter(pool, ID, () -> placed(0), 3, random, 0.3).get(0).equals(STREET)) front++;
        assertEquals(30.0, 100.0 * front / n, 1.5);
    }

    @Test
    void streetsAreNotPromotedOnceTheQuotaOfStreetsIsFull() {
        List<String> pool = List.of(HOUSE, STREET);
        assertEquals(List.of(HOUSE), filter(pool, placed(2), 2, 1.0, 1));
    }

    @Test
    void theInputListIsNeverModified() {
        List<String> pool = new ArrayList<>(List.of(BARRACKS, STREET, HOUSE));
        filter(pool, placed(0, "barracks"), 1, 1.0, 1);
        assertEquals(List.of(BARRACKS, STREET, HOUSE), pool);
    }

    @Test
    void villageStateIsDeterministicPerSeed() {
        int[] weights = {40, 50, 8, 2};
        for (long seed = 0; seed < 50; seed++)
            assertEquals(new GarrisonQuota.Village(seed, weights).quota(), new GarrisonQuota.Village(seed, weights).quota());
        assertTrue(new GarrisonQuota.Village(9, weights).quota() <= 3);
    }
}

package io.github.linusx1402.garrison.worldgen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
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
    private static final String STABLE = "guardvillagersgarrison:village/plains/stable";
    private static final List<String> STYLES = List.of("plains", "desert", "savanna", "taiga", "snowy");
    private static final Set<String> STABLE_STYLES = Set.of("plains", "desert");

    private static GarrisonQuota.Placed placed(int streets, String... types) {
        return new GarrisonQuota.Placed(new HashSet<>(List.of(types)), streets);
    }

    private static List<String> filter(List<String> list, GarrisonQuota.Placed placed, int quota, double promote, long seed) {
        return GarrisonQuota.filter(list, ID, () -> placed, quota, new Random(seed), promote);
    }

    @Test
    void rollFollowsTheWeights() {
        int[] weights = {30, 55, 13, 2};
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
        int[] weights = {30, 55, 13, 2};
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

    private static final String TOWER_1 = "guardvillagersgarrison:village/plains/guard_tower_1";
    private static final String TOWER_2 = "guardvillagersgarrison:village/plains/guard_tower_2";
    private static final Map<String, Integer> DEFAULT_WEIGHTS = Map.of("barracks", 2, "guard_tower", 1, "armoury", 1, "stable", 3);

    @Test
    void aVariantSuffixIsLeftOutOfTheType() {
        for (String id : List.of(TOWER, TOWER_1, TOWER_2)) {
            GarrisonQuota.Classified c = GarrisonQuota.classify(id);
            assertEquals(GarrisonQuota.Kind.BUILDING, c.kind(), id);
            assertEquals("guard_tower", c.type(), id);
            assertEquals("plains", c.style(), id);
        }
        assertEquals("barracks", GarrisonQuota.classify("guardvillagersgarrison:village/snowy/barracks_1").type());
        assertEquals(GarrisonQuota.Kind.OTHER, GarrisonQuota.classify(TOWER + "_x").kind());
        assertEquals(GarrisonQuota.Kind.OTHER, GarrisonQuota.classify(TOWER + "_").kind());
    }

    @Test
    void typesAreCountedNotVariants() {
        assertEquals(3, GarrisonQuota.countTypes(List.of(BARRACKS, TOWER_1, TOWER_2, ARMOURY)));
        assertEquals(1, GarrisonQuota.countTypes(List.of(TOWER, TOWER_1, TOWER_2)));
    }

    @Test
    void neverAllowsTheOtherVariantOfAPlacedTower() {
        List<String> pool = List.of(BARRACKS, TOWER_1, TOWER_2, ARMOURY);
        for (String placedTower : List.of(TOWER, TOWER_1, TOWER_2)) {
            String type = GarrisonQuota.classify(placedTower).type();
            for (int seed = 0; seed < 20; seed++) {
                List<String> out = filter(pool, placed(1, type), 3, 0.0, seed);
                assertFalse(out.contains(TOWER_1) || out.contains(TOWER_2), placedTower + " placed, offered " + out);
                assertTrue(out.contains(BARRACKS) && out.contains(ARMOURY));
            }
        }
        // with no tower placed yet, both variants are on offer
        assertTrue(filter(pool, placed(0), 3, 0.0, 1).containsAll(List.of(TOWER_1, TOWER_2)));
    }

    @Test
    void aTypeWithVariantsSharesItsWeightEqually() {
        // plains: barracks 2, towers 1 and 1 (one type of weight 1), armoury 1, stable 3 -> scaled by 2: 4, 1, 1, 2, 6
        List<String> ids = List.of(BARRACKS, TOWER_1, TOWER_2, ARMOURY, STABLE);
        assertEquals(List.of(4, 1, 1, 2, 6), GarrisonQuota.poolWeights(ids, List.of(2, 1, 1, 1, 1), DEFAULT_WEIGHTS));
        // the total weight of the tower type equals its configured weight, relative to the others
        List<Integer> w = GarrisonQuota.poolWeights(ids, List.of(2, 1, 1, 1, 1), Map.of("barracks", 2, "guard_tower", 5, "armoury", 1, "stable", 3));
        assertEquals(List.of(4, 5, 5, 2, 6), w); // 5 * 2 / 2 each: the two towers together weigh 10 of 2 * 11
        // weight 0 removes the type
        assertEquals(List.of(4, 0, 0, 2, 6), GarrisonQuota.poolWeights(ids, List.of(2, 1, 1, 1, 1), Map.of("barracks", 2, "guard_tower", 0, "armoury", 1, "stable", 3)));
    }

    @Test
    void threeVariantsScaleByTheLeastCommonMultiple() {
        String t3 = "guardvillagersgarrison:village/plains/guard_tower_3";
        List<String> ids = List.of(BARRACKS, TOWER_1, TOWER_2, t3, ARMOURY, ARMOURY + "_1");
        // 3 tower variants and 2 armoury variants: scale 6; towers 1*6/3 = 2 each, armouries 1*6/2 = 3 each, barracks 2*6 = 12
        assertEquals(List.of(12, 2, 2, 2, 3, 3), GarrisonQuota.poolWeights(ids, List.of(1, 1, 1, 1, 1, 1), DEFAULT_WEIGHTS));
    }

    @Test
    void aPoolWithoutVariantsKeepsItsWeights() {
        List<String> ids = List.of(BARRACKS, TOWER, ARMOURY, STABLE);
        assertEquals(List.of(2, 1, 1, 3), GarrisonQuota.poolWeights(ids, List.of(7, 7, 7, 7), DEFAULT_WEIGHTS));
        assertEquals(List.of(5, 7), GarrisonQuota.poolWeights(List.of(HOUSE, STREET), List.of(5, 7), DEFAULT_WEIGHTS));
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
    void aStreetThatAlreadyHasItsBuildingIsOfferedNoSecond() {
        GarrisonQuota.Placed have = new GarrisonQuota.Placed(new HashSet<>(List.of("barracks")), 1, true, true);
        assertEquals(List.of(HOUSE), filter(List.of(TOWER, ARMOURY, HOUSE), have, 3, 0.0, 1));
        // another street asking still gets the remaining types
        assertEquals(List.of(TOWER, ARMOURY, HOUSE), filter(List.of(TOWER, ARMOURY, HOUSE), placed(2, "barracks"), 3, 0.0, 1));
    }

    @Test
    void noStreetTooDeepForItsBuilding() {
        assertTrue(GarrisonQuota.roomForStreet(0, 6));
        assertTrue(GarrisonQuota.roomForStreet(4, 6));
        assertFalse(GarrisonQuota.roomForStreet(5, 6), "a street at max depth only gets fallback children");
        assertFalse(GarrisonQuota.roomForStreet(6, 6));
        GarrisonQuota.Placed deep = new GarrisonQuota.Placed(Set.of(), 0, false, false);
        assertEquals(List.of(HOUSE, BARRACKS), filter(List.of(STREET, HOUSE, BARRACKS, STREET), deep, 3, 1.0, 1));
    }

    @Test
    void streetsNeverOutnumberTheBuildingTypesOnOffer() {
        List<String> pool = List.of(STREET, HOUSE);
        assertEquals(List.of(HOUSE), GarrisonQuota.filter(pool, ID, () -> placed(1), 3, new Random(1), 0.0, 1));
        assertEquals(pool, GarrisonQuota.filter(pool, ID, () -> placed(1), 3, new Random(1), 0.0, 2));
        assertEquals(List.of(HOUSE), GarrisonQuota.filter(pool, ID, () -> placed(0), 3, new Random(1), 1.0, 0));
    }

    /**
     * Simulates villages as the placer builds them: every street that gets in asks for its building once (and gets the
     * first candidate left), in any order. No street may be left without a building.
     */
    @Test
    void everyStreetThatIsPlacedStillGetsABuilding() {
        List<String> streetPool = List.of(STREET, HOUSE, STREET);
        List<String> garrisonPool = List.of(BARRACKS, TOWER, ARMOURY, BARRACKS);
        Random random = new Random(11);
        for (int village = 0; village < 2_000; village++) {
            int quota = random.nextInt(4);
            int types = 1 + random.nextInt(3);
            List<String> pool = garrisonPool.stream().filter(b -> !b.equals(ARMOURY) || types >= 3).filter(b -> !b.equals(TOWER) || types >= 2).toList();
            Set<String> placedTypes = new HashSet<>();
            int streets = 0, pending = 0;
            for (int step = 0; step < 30; step++) {
                if (pending > 0 && random.nextBoolean()) {
                    // a pending street places its building: its first entrance asks the garrison pool
                    List<String> out = GarrisonQuota.filter(pool, ID, () -> new GarrisonQuota.Placed(placedTypes, 0, false, true), quota,
                            random, 0.3, types);
                    List<String> buildings = out.stream().filter(b -> GarrisonQuota.classify(b).kind() == GarrisonQuota.Kind.BUILDING).toList();
                    assertFalse(buildings.isEmpty(), "street left empty: quota " + quota + ", types " + types + ", placed " + placedTypes);
                    placedTypes.add(GarrisonQuota.classify(buildings.get(0)).type());
                    pending--;
                } else {
                    int s = streets;
                    List<String> out = GarrisonQuota.filter(streetPool, ID, () -> new GarrisonQuota.Placed(placedTypes, s, false, true), quota,
                            random, 0.3, types);
                    if (out.get(0).equals(STREET)) {
                        streets++;
                        pending++;
                    }
                }
            }
            assertTrue(placedTypes.size() <= Math.min(quota, types));
        }
    }

    @Test
    void classifiesTheStableAndTheStyle() {
        GarrisonQuota.Classified stable = GarrisonQuota.classify(STABLE);
        assertEquals(GarrisonQuota.Kind.BUILDING, stable.kind());
        assertEquals("stable", stable.type());
        assertEquals("plains", stable.style());
        assertEquals("plains", GarrisonQuota.classify(STREET).style());
        assertEquals("", GarrisonQuota.classify(HOUSE).style());
    }

    @Test
    void fourTypesStillMeanAtMostThreeBuildingsAndOneStable() {
        List<String> pool = List.of(BARRACKS, TOWER, ARMOURY, STABLE, STABLE);
        Random random = new Random(5);
        int withStable = 0;
        for (int village = 0; village < 500; village++) {
            List<String> shuffled = new ArrayList<>(pool);
            Collections.shuffle(shuffled, random);
            Set<String> types = new HashSet<>();
            int stables = 0;
            for (int round = 0; round < 6; round++) {
                List<String> out = GarrisonQuota.filter(shuffled, ID, () -> new GarrisonQuota.Placed(types, 3), 3, random, 0.0);
                if (out.isEmpty()) break;
                String type = GarrisonQuota.classify(out.get(0)).type();
                if (type.equals("stable")) stables++;
                assertTrue(types.add(type), type + " offered twice");
            }
            assertEquals(3, types.size());
            assertTrue(stables <= 1);
            withStable += stables;
        }
        assertTrue(withStable > 0, "the stable is never picked");
    }

    @Test
    void theStreetCapFollowsTheStyleOfTheStreet() {
        String desertStreet = "guardvillagersgarrison:village/desert/streets/garrison_straight_01";
        withTypes(Map.of("plains", 4), () -> {
            // quota 1: at most one street
            assertEquals(List.of(STREET, HOUSE), filter(List.of(STREET, HOUSE), placed(0), 1, 0.0, 1));
            assertEquals(List.of(HOUSE), filter(List.of(STREET, HOUSE), placed(1), 1, 0.0, 1));
            // four types, but the quota still stops at three streets
            assertEquals(List.of(STREET, HOUSE), filter(List.of(STREET, HOUSE), placed(2), 3, 0.0, 1));
            assertEquals(List.of(HOUSE), filter(List.of(STREET, HOUSE), placed(3), 3, 0.0, 1));
            // a style without a type gets no street
            assertEquals(List.of(HOUSE), filter(List.of(desertStreet, HOUSE), placed(0), 3, 1.0, 1));
        });
        withTypes(Map.of("plains", 9, "desert", -1), () -> {
            assertEquals(4, GarrisonQuota.typesInPool("plains"));
            assertEquals(0, GarrisonQuota.typesInPool("desert"));
            assertEquals(0, GarrisonQuota.typesInPool("unknown"));
        });
    }

    @Test
    void desert_has_four_types() {
        Map<String, Integer> weights = Map.of("barracks", 2, "guard_tower", 1, "armoury", 1, "stable", 1);
        assertEquals(4, typesAfterReweight("desert", weights));
        String street = "guardvillagersgarrison:village/desert/streets/garrison_straight_01";
        withTypes(Map.of("desert", typesAfterReweight("desert", weights)), () -> {
            assertEquals(4, GarrisonQuota.typesInPool("desert"));
            assertEquals(List.of(street, HOUSE), filter(List.of(street, HOUSE), placed(2), 3, 0.0, 1));
        });
    }

    @Test
    void aStableOnlyConfigLeavesOnlyStableStylesWithStreets() {
        Map<String, Integer> weights = Map.of("barracks", 0, "guard_tower", 0, "armoury", 0, "stable", 1);
        for (String style : STYLES) assertEquals(STABLE_STYLES.contains(style) ? 1 : 0, typesAfterReweight(style, weights), style);
    }

    @Test
    void stableWeightZeroLeavesEveryStyleThreeTypes() {
        Map<String, Integer> weights = Map.of("barracks", 2, "guard_tower", 1, "armoury", 1, "stable", 0);
        for (String style : STYLES) assertEquals(3, typesAfterReweight(style, weights), style);
    }

    /** The pool of a style (only plains and desert have a stable) through the same two steps the server start uses. */
    private static int typesAfterReweight(String style, Map<String, Integer> weights) {
        List<String> buildings = new ArrayList<>(List.of("barracks", "guard_tower", "armoury"));
        if (STABLE_STYLES.contains(style)) buildings.add("stable");
        return GarrisonQuota.countTypes(buildings.stream().map(b -> "guardvillagersgarrison:village/" + style + "/" + b)
                .filter(id -> GarrisonQuota.weightOf(id, 1, weights) > 0).toList());
    }

    private static void withTypes(Map<String, Integer> types, Runnable test) {
        int[] counts = GarrisonQuota.countWeights();
        double promote = GarrisonQuota.promoteChance();
        Map<String, Integer> before = GarrisonQuota.typesByStyle();
        try {
            GarrisonQuota.configure(counts, promote, types);
            test.run();
        } finally {
            GarrisonQuota.configure(counts, promote, before);
        }
    }

    @Test
    void villageStateIsDeterministicPerSeed() {
        int[] weights = {30, 55, 13, 2};
        for (long seed = 0; seed < 50; seed++)
            assertEquals(new GarrisonQuota.Village(seed, weights).quota(), new GarrisonQuota.Village(seed, weights).quota());
        assertTrue(new GarrisonQuota.Village(9, weights).quota() <= 3);
    }

    @Test
    void streetLotNeedsGroundWithinTheRoomBelowAndAbove() {
        // box starts at 63: ground from 49 (16 - 2 below) to 75 (12 above) is fine
        assertTrue(GarrisonQuota.streetLotFits(63, 63, 64));
        assertTrue(GarrisonQuota.streetLotFits(63, 63 - GarrisonQuota.STREET_ROOM_DOWN + 2, 63 + GarrisonQuota.STREET_ROOM_UP));
        assertFalse(GarrisonQuota.streetLotFits(63, 63 - GarrisonQuota.STREET_ROOM_DOWN + 1, 64));
        assertFalse(GarrisonQuota.streetLotFits(63, 63, 63 + GarrisonQuota.STREET_ROOM_UP + 1));
    }
}

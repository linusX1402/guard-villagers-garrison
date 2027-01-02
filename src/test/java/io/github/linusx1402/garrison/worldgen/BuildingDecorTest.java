package io.github.linusx1402.garrison.worldgen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class BuildingDecorTest {
    private static final String MOD = "guardvillagersgarrison";

    @Test
    void onlyTheSeventeenBuildingsMatch() {
        // the buildings that exist: three per style, and the stables of plains and desert
        List<String> buildings = new ArrayList<>(List.of("plains/stable", "desert/stable"));
        for (String style : List.of("plains", "desert", "savanna", "taiga", "snowy"))
            for (String type : List.of("barracks", "guard_tower", "armoury")) buildings.add(style + "/" + type);
        assertEquals(17, buildings.size());
        assertTrue(buildings.contains("plains/stable"));
        assertTrue(buildings.contains("desert/stable"));
        for (String building : buildings) {
            String[] parts = building.split("/");
            assertEquals(Optional.of(new BuildingDecor.Building(parts[0], parts[1])), BuildingDecor.building(MOD, MOD, "village/" + building));
        }
        assertTrue(BuildingDecor.building("minecraft", MOD, "village/plains/barracks").isEmpty());
        assertTrue(BuildingDecor.building(MOD, MOD, "village/plains/streets/garrison_street_1").isEmpty());
        assertTrue(BuildingDecor.building(MOD, MOD, "village/plains/barracks_street").isEmpty());
        assertTrue(BuildingDecor.building(MOD, MOD, "village/zombie/plains/barracks").isEmpty());
        assertTrue(BuildingDecor.building(MOD, MOD, "village/swamp/barracks").isEmpty());
    }

    @Test
    void aVariantSuffixIsLeftOutOfTheType() {
        for (String name : List.of("guard_tower", "guard_tower_1", "guard_tower_2", "guard_tower_12"))
            assertEquals(Optional.of(new BuildingDecor.Building("plains", "guard_tower")), BuildingDecor.building(MOD, MOD, "village/plains/" + name), name);
        assertEquals(Optional.of(new BuildingDecor.Building("snowy", "barracks")), BuildingDecor.building(MOD, MOD, "village/snowy/barracks_1"));
        assertTrue(BuildingDecor.building(MOD, MOD, "village/plains/guard_tower_").isEmpty());
        assertTrue(BuildingDecor.building(MOD, MOD, "village/plains/guard_tower_x").isEmpty());
        assertTrue(BuildingDecor.building(MOD, MOD, "village/plains/guard_tower_1_2").isEmpty());
    }

    @Test
    void onlyTheUpperShelvesOfThePlainsBarracksStayEmpty() {
        for (int y = 0; y < 12; y++) assertEquals(y >= 4, BuildingDecor.shelfStaysEmpty("plains", "barracks", y), "plains barracks y=" + y);
        for (String style : List.of("plains", "desert", "savanna", "taiga", "snowy"))
            for (String type : List.of("barracks", "guard_tower", "armoury", "stable"))
                if (!(type.equals("barracks") && (style.equals("plains") || style.equals("snowy") || style.equals("taiga"))))
                    for (int y = 0; y < 20; y++) assertFalse(BuildingDecor.shelfStaysEmpty(style, type, y), style + "/" + type + " y=" + y);
    }

    @Test
    void theGroundFloorShelfOfTheSnowyBarracksStaysEmpty() {
        for (int y = 0; y < 12; y++) assertEquals(y < 5, BuildingDecor.shelfStaysEmpty("snowy", "barracks", y), "snowy barracks y=" + y);
        assertTrue(BuildingDecor.shelfStaysEmpty("snowy", "barracks", 2));
        assertFalse(BuildingDecor.shelfStaysEmpty("snowy", "barracks", 6));
        assertFalse(BuildingDecor.shelfStaysEmpty("snowy", "barracks", 7));
        assertEquals("barracks_snowy", BuildingDecor.shelfKind("snowy", "barracks"));
        assertEquals(Optional.of(new BuildingDecor.Building("snowy", "barracks")), BuildingDecor.building(MOD, MOD, "village/snowy/barracks_1"));
    }

    @Test
    void shelfKinds() {
        assertEquals("barracks_snowy", BuildingDecor.shelfKind("snowy", "barracks"));
        assertEquals("barracks_plains", BuildingDecor.shelfKind("plains", "barracks"));
        assertEquals("barracks", BuildingDecor.shelfKind("desert", "barracks"));
        assertEquals("barracks", BuildingDecor.shelfKind("taiga", "barracks"));
        assertEquals("armoury", BuildingDecor.shelfKind("snowy", "armoury"));
        assertEquals("guard_tower", BuildingDecor.shelfKind("taiga", "guard_tower"));
    }

    @Test
    void onlyTheStableKeepsItsShelvesEmpty() {
        assertFalse(BuildingDecor.hasShelfLoot("stable"));
        for (String type : List.of("barracks", "guard_tower", "armoury")) assertTrue(BuildingDecor.hasShelfLoot(type), type);
    }

    @Test
    void mixIsDeterministicAndOrderSensitive() {
        assertEquals(BuildingDecor.mix(1, 2, 3), BuildingDecor.mix(1, 2, 3));
        assertNotEquals(BuildingDecor.mix(1, 2), BuildingDecor.mix(2, 1));
        assertNotEquals(BuildingDecor.mix(5, 7, BuildingDecor.SALT_SHELF), BuildingDecor.mix(5, 7, BuildingDecor.SALT_BOOKS));
        Set<Long> seen = new HashSet<>();
        for (long i = 0; i < 10_000; i++) seen.add(BuildingDecor.mix(0, i));
        assertEquals(10_000, seen.size());
        assertNotEquals(0L, BuildingDecor.mix());
    }

    @Test
    void bedColourNeverPicksAnExcludedColourAndRecoloursAboutHalf() {
        for (Map.Entry<String, List<String>> e : BuildingDecor.BED_PALETTE.entrySet()) {
            List<String> palette = e.getValue();
            for (String excluded : palette) {
                int recoloured = 0;
                for (long seed = 1; seed <= 2_000; seed++) {
                    Optional<String> c = BuildingDecor.bedColour(palette, Set.of(excluded), BuildingDecor.mix(seed));
                    if (c.isEmpty()) continue;
                    recoloured++;
                    assertNotEquals(excluded, c.get(), e.getKey());
                    assertTrue(palette.contains(c.get()));
                }
                assertTrue(recoloured > 850 && recoloured < 1150, e.getKey() + " recoloured " + recoloured + "/2000");
            }
        }
        // savanna buildings already use red, so only orange is left; a palette fully used gives no recolour
        for (long seed = 1; seed < 200; seed++) {
            BuildingDecor.bedColour(List.of("orange", "red"), Set.of("red"), seed).ifPresent(c -> assertEquals("orange", c));
            assertTrue(BuildingDecor.bedColour(List.of("orange", "red"), Set.of("red", "orange"), seed).isEmpty());
        }
        assertEquals(BuildingDecor.bedColour(List.of("blue", "white", "red"), Set.of("white"), 42),
                BuildingDecor.bedColour(List.of("blue", "white", "red"), Set.of("white"), 42));
    }

    @Test
    void cushionsTakeTheColourOfTheBeds() {
        assertEquals(Optional.of("blue"), BuildingDecor.cushionColour(Set.of("white"), Optional.of("blue")));
        assertEquals(Optional.of("white"), BuildingDecor.cushionColour(Set.of("white"), Optional.empty()));
        assertEquals(Optional.of("blue"), BuildingDecor.cushionColour(Set.of("white", "red"), Optional.of("blue")));
        assertTrue(BuildingDecor.cushionColour(Set.of("white", "red"), Optional.empty()).isEmpty());
        assertTrue(BuildingDecor.cushionColour(Set.of(), Optional.of("blue")).isEmpty());
        assertTrue(BuildingDecor.cushionColour(Set.of(), Optional.empty()).isEmpty());
    }

    @Test
    void bedColourUsesEveryRemainingColour() {
        Set<String> seen = new HashSet<>();
        for (long seed = 1; seed < 500; seed++)
            BuildingDecor.bedColour(List.of("blue", "white", "red"), Set.of("white"), BuildingDecor.mix(seed)).ifPresent(seen::add);
        assertEquals(Set.of("blue", "red"), seen);
    }

    @Test
    void slotsAreDistinctInRangeAndDeterministic() {
        for (long seed = 0; seed < 500; seed++)
            for (int count = 0; count <= 6; count++) {
                int[] slots = BuildingDecor.slots(6, count, seed);
                assertEquals(count, slots.length);
                Set<Integer> distinct = new HashSet<>();
                for (int s : slots) {
                    assertTrue(s >= 0 && s < 6);
                    assertTrue(distinct.add(s));
                }
                assertEquals(java.util.Arrays.toString(slots), java.util.Arrays.toString(BuildingDecor.slots(6, count, seed)));
            }
        Set<Integer> firsts = new HashSet<>();
        for (long seed = 0; seed < 200; seed++) firsts.add(BuildingDecor.slots(3, 1, seed)[0]);
        assertEquals(Set.of(0, 1, 2), firsts);
        assertThrows(IllegalArgumentException.class, () -> BuildingDecor.slots(3, 4, 0));
        assertFalse(BuildingDecor.slots(3, 0, 0).length > 0);
    }
}

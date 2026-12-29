package io.github.linusx1402.garrison.settlement;

import static org.junit.jupiter.api.Assertions.*;

import io.github.linusx1402.garrison.settlement.WaystoneNaming.Plan;
import io.github.linusx1402.garrison.settlement.WaystoneNaming.Rename;
import io.github.linusx1402.garrison.settlement.WaystoneNaming.Stone;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class WaystoneNamingTest {
    private static Stone stone(String id, String name, long dist2) {
        return new Stone(id, name, dist2);
    }

    @Test
    void anAutomaticNameIsReplacedByTheSettlementName() {
        Plan plan = WaystoneNaming.refresh("Hohenbrück", "", List.of(stone("a", "Cryaircred", 100)), Set.of("Cryaircred"));
        assertEquals(Optional.of(new Rename("a", "Hohenbrück")), plan.rename());
        assertEquals("Hohenbrück", plan.given());
    }

    @Test
    void aTypedNameIsNeverTouched() {
        Plan plan = WaystoneNaming.refresh("Hohenbrück", "", List.of(stone("a", "Mein Turm", 100)), Set.of("Cryaircred"));
        assertEquals(Optional.empty(), plan.rename());
        assertEquals("", plan.given());
    }

    @Test
    void aFailedLookupCountsEverythingAsTyped() {
        // the adapter answers an empty set when reading the generated names failed
        Plan plan = WaystoneNaming.refresh("Hohenbrück", "", List.of(stone("a", "Cryaircred", 100)), Set.of());
        assertEquals(Optional.empty(), plan.rename());
    }

    @Test
    void oldWorldWithoutAGivenNameStillFindsAutomaticOnes() {
        // migration: nothing stored yet (given empty), the waystone has a generated name
        Plan plan = WaystoneNaming.refresh("Alt Dorf", "", List.of(stone("a", "Ruxer", 4)), Set.of("Ruxer"));
        assertEquals("a", plan.rename().orElseThrow().id());
    }

    @Test
    void onlyOneWaystoneCarriesTheName_theNearestAutomaticOne() {
        List<Stone> stones = List.of(stone("far", "Aaa", 900), stone("typed", "Mine", 1), stone("near", "Bbb", 50));
        Plan plan = WaystoneNaming.refresh("Dorf", "", stones, Set.of("Aaa", "Bbb"));
        assertEquals("near", plan.rename().orElseThrow().id());
    }

    @Test
    void whenOneAlreadyCarriesTheNameOthersKeepTheirs() {
        List<Stone> stones = List.of(stone("one", "Dorf", 10), stone("two", "Bbb", 5));
        Plan plan = WaystoneNaming.refresh("Dorf", "Dorf", stones, Set.of("Bbb"));
        assertEquals(Optional.empty(), plan.rename());
        assertEquals("Dorf", plan.given());
    }

    @Test
    void aTypedWaystoneThatHappensToHaveTheNameIsNotOursLater() {
        Plan plan = WaystoneNaming.refresh("Dorf", "", List.of(stone("one", "Dorf", 10)), Set.of());
        assertEquals(Optional.empty(), plan.rename());
        assertEquals("", plan.given(), "not remembered as given, so a later rename leaves it alone");
        Plan later = WaystoneNaming.refresh("Neu", plan.given(), List.of(stone("one", "Dorf", 10)), Set.of());
        assertEquals(Optional.empty(), later.rename());
    }

    @Test
    void renameOnlyTouchesTheWaystoneThatStillCarriesTheGivenName() {
        List<Stone> stones = List.of(stone("ours", "Dorf", 10), stone("typed", "Mein Turm", 1));
        Plan plan = WaystoneNaming.refresh("Neustadt", "Dorf", stones, Set.of());
        assertEquals(Optional.of(new Rename("ours", "Neustadt")), plan.rename());
        assertEquals("Neustadt", plan.given());
    }

    @Test
    void ifThePlayerRenamedOurWaystoneItIsLeftAlone() {
        Plan plan = WaystoneNaming.refresh("Neustadt", "Dorf", List.of(stone("a", "Mein Turm", 10)), Set.of("Cryaircred"));
        assertEquals(Optional.empty(), plan.rename());
        assertEquals("Dorf", plan.given());
    }

    @Test
    void aBlankRenameGoesBackToTheGeneratedNameOnAutomaticWaystonesOnly() {
        // the settlement's shown name is the generated one again; ours carries the custom name we gave
        List<Stone> stones = List.of(stone("ours", "Eigenname", 10), stone("typed", "Mein Turm", 1));
        Plan plan = WaystoneNaming.refresh("Wiesental", "Eigenname", stones, Set.of());
        assertEquals(Optional.of(new Rename("ours", "Wiesental")), plan.rename());
    }

    @Test
    void noSettlementNameOrNoWaystonesMeansNothing() {
        assertEquals(Optional.empty(), WaystoneNaming.refresh("", "x", List.of(stone("a", "Aaa", 1)), Set.of("Aaa")).rename());
        assertEquals(Optional.empty(), WaystoneNaming.refresh("Dorf", "", List.of(), Set.of()).rename());
        assertEquals(Optional.empty(), WaystoneNaming.refresh("Dorf", "", List.of(stone("a", "", 1)), Set.of("")).rename(), "unnamed ones wait for the first-name event");
    }

    @Test
    void firstNameFollowsTheSettlementUnlessTakenOrDissolved() {
        assertEquals(Optional.of("Dorf"), WaystoneNaming.firstName("Dorf", List.of()));
        assertEquals(Optional.of("Dorf"), WaystoneNaming.firstName("Dorf", List.of("Other", "")));
        assertEquals(Optional.empty(), WaystoneNaming.firstName("Dorf", List.of("Dorf")), "never two waystones with the same name");
        assertEquals(Optional.empty(), WaystoneNaming.firstName("", List.of()), "a dissolved or unnamed settlement: Waystones' own name");
    }
}

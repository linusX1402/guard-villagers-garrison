package io.github.linusx1402.garrison.settlement;

import static org.junit.jupiter.api.Assertions.*;

import io.github.linusx1402.garrison.settlement.WaystoneNaming.Rename;
import io.github.linusx1402.garrison.settlement.WaystoneNaming.Stone;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class WaystoneNamingTest {
    private static final Map<String, String> NONE = Map.of();

    private static Stone stone(String id, String name, long dist2) {
        return new Stone(id, name, WaystonesCompat.clean(name), dist2);
    }

    private static Optional<Rename> refresh(String shown, List<Stone> stones, Map<String, String> given, Set<String> automatic) {
        return WaystoneNaming.refresh(shown, stones, given, automatic);
    }

    @Test
    void anAutomaticNameIsReplacedByTheSettlementName() {
        assertEquals(Optional.of(new Rename("a", "Hohenbrück")),
                refresh("Hohenbrück", List.of(stone("a", "Cryaircred", 100)), NONE, Set.of("Cryaircred")));
    }

    @Test
    void aTypedNameIsNeverTouched() {
        assertEquals(Optional.empty(), refresh("Hohenbrück", List.of(stone("a", "Mein Turm", 100)), NONE, Set.of("Cryaircred")));
    }

    @Test
    void aFailedLookupCountsUnknownWaystonesAsTyped() {
        assertEquals(Optional.empty(), refresh("Hohenbrück", List.of(stone("a", "Cryaircred", 100)), NONE, Set.of()));
    }

    @Test
    void aColouredTypedNameIsNotOursAndStillCountsAsShown() {
        // "§bDorf" is not the "Dorf" we gave and not generated: never ours
        assertEquals(Optional.empty(), refresh("Neu", List.of(stone("a", "\u00a7bDorf", 100)), Map.of("a", "Dorf"), Set.of("Dorf")));
        // and it shows the settlement's name, so nothing else is renamed
        assertEquals(Optional.empty(), refresh("Dorf", List.of(stone("a", "\u00a7bDorf", 100), stone("b", "Cryaircred", 5)), NONE, Set.of("Cryaircred")));
    }

    /** B1 case 1: the player types the old generated name back on a waystone we renamed. */
    @Test
    void caseOne_aGeneratedNameTypedBackOnAWaystoneWeNamedStays() {
        Map<String, String> given = Map.of("a", "Dorf");
        // Waystones' used names still contain "Cryaircred", but we remember "Dorf" for this waystone
        assertEquals(Optional.empty(), refresh("Dorf2", List.of(stone("a", "Cryaircred", 100)), given, Set.of("Cryaircred", "Dorf")));
        // while it still has our name, a settlement rename follows
        assertEquals(Optional.of(new Rename("a", "Dorf2")), refresh("Dorf2", List.of(stone("a", "Dorf", 100)), given, Set.of()));
    }

    /** B1 case 2: the settlement's own name is in usedNames; typed back after a settlement rename it stays. */
    @Test
    void caseTwo_theOldSettlementNameTypedBackStays() {
        Map<String, String> given = Map.of("a", "Dorf");
        assertEquals(Optional.empty(), refresh("Neu", List.of(stone("a", "Dorf ", 100)), given, Set.of("Dorf")));
        assertEquals(Optional.empty(), refresh("Neu", List.of(stone("a", "Mein Turm", 100)), given, Set.of("Dorf")));
    }

    /** B1 case 3: a name we once gave, typed on another waystone, is not ours there. */
    @Test
    void caseThree_ourOldNameOnAnotherWaystoneIsNotOurs() {
        Map<String, String> given = Map.of("a", "Alt");
        List<Stone> stones = List.of(stone("a", "Kaputt", 400), stone("b", "Alt", 100));
        // "b" never got a name from us and "Alt" is no generated name: typed
        assertEquals(Optional.empty(), refresh("Neu", stones, given, Set.of("Cryaircred")));
    }

    @Test
    void aWaystoneWeNamedIsPreferredOverAnAutomaticOneEvenWhenFarther() {
        List<Stone> stones = List.of(stone("near", "Cryaircred", 10), stone("far", "Dorf", 900));
        assertEquals(Optional.of(new Rename("far", "Neu")), refresh("Neu", stones, Map.of("far", "Dorf"), Set.of("Cryaircred")));
    }

    @Test
    void theNearestAutomaticOneWinsAndUnnamedOnesAreSkipped() {
        List<Stone> stones = List.of(stone("blank", "", 1), stone("far", "Aaa", 900), stone("near", "Bbb", 50));
        assertEquals(Optional.of(new Rename("near", "Neu")), refresh("Neu", stones, NONE, Set.of("Aaa", "Bbb", "")));
    }

    @Test
    void nothingHappensWhenAWaystoneAlreadyShowsTheName() {
        List<Stone> stones = List.of(stone("a", "Dorf", 500), stone("b", "Cryaircred", 10));
        assertEquals(Optional.empty(), refresh("Dorf", stones, NONE, Set.of("Cryaircred")));
    }

    @Test
    void aBlankSettlementNameDoesNothing() {
        assertEquals(Optional.empty(), refresh(" ", List.of(stone("a", "Cryaircred", 1)), NONE, Set.of("Cryaircred")));
        assertEquals(Optional.empty(), refresh(null, List.of(stone("a", "Cryaircred", 1)), NONE, Set.of("Cryaircred")));
    }

    @Test
    void firstNameSkipsBlankAndTakenNames() {
        assertEquals(Optional.of("Dorf"), WaystoneNaming.firstName("Dorf", List.of("Anders")));
        assertEquals(Optional.empty(), WaystoneNaming.firstName("Dorf", List.of("Dorf")));
        assertEquals(Optional.empty(), WaystoneNaming.firstName("", List.of()));
    }
}

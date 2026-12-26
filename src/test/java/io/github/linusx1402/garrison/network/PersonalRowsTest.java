package io.github.linusx1402.garrison.network;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.linusx1402.garrison.model.GuardKind;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.network.PersonalRows.State;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.Test;

/** M4-S4: the state label of a row from its facts, the row order and the distance. */
class PersonalRowsTest {
    @Test
    void stateFollowsThePriorityOrder() {
        // Not loaded wins over everything the roster remembers.
        assertEquals(State.NOT_LOADED, PersonalRows.stateOf(false, FollowState.NONE, false, true, GuardRole.CAMP));
        assertEquals(State.FOLLOWING_UNLOADED, PersonalRows.stateOf(false, FollowState.NONE, true, false, GuardRole.STAY));
        // Loaded: stuck, then following, holding, camp, duty, stay, idle.
        assertEquals(State.STUCK, PersonalRows.stateOf(true, FollowState.FOLLOWING_YOU, true, true, GuardRole.AREA));
        assertEquals(State.FOLLOWING, PersonalRows.stateOf(true, FollowState.FOLLOWING_YOU, true, false, GuardRole.CAMP));
        assertEquals(State.FOLLOWING, PersonalRows.stateOf(true, FollowState.FOLLOWING_OTHER, true, false, GuardRole.CAMP));
        assertEquals(State.HOLDING, PersonalRows.stateOf(true, FollowState.HOLDING_FOR_YOU, true, false, GuardRole.CAMP));
        assertEquals(State.CAMP, PersonalRows.stateOf(true, FollowState.NONE, false, false, GuardRole.CAMP));
        assertEquals(State.CAMP, PersonalRows.stateOf(true, FollowState.NONE, false, false, GuardRole.CAMP_POST));
        assertEquals(State.DUTY, PersonalRows.stateOf(true, FollowState.NONE, false, false, GuardRole.POST));
        assertEquals(State.DUTY, PersonalRows.stateOf(true, FollowState.NONE, false, false, GuardRole.PATROL));
        assertEquals(State.WAITING, PersonalRows.stateOf(true, FollowState.NONE, false, false, GuardRole.STAY));
        assertEquals(State.IDLE, PersonalRows.stateOf(true, FollowState.NONE, false, false, GuardRole.UNASSIGNED));
        assertEquals(State.IDLE, PersonalRows.stateOf(true, FollowState.NONE, false, false, GuardRole.HOME));
    }

    @Test
    void everyStateHasALowerCaseKey() {
        for (State s : State.values()) assertEquals(s.name().toLowerCase(java.util.Locale.ROOT), s.key());
    }

    private static PersonalRow row(String name, boolean loaded) {
        return new PersonalRow(UUID.nameUUIDFromBytes((name + loaded).getBytes()), loaded ? 1 : -1, name, GuardKind.PERSONAL, GuardRole.STAY, "",
                GlobalPos.of(Level.OVERWORLD, BlockPos.ZERO), loaded, 0, false, FollowState.NONE, false, true, true, "", false);
    }

    @Test
    void loadedRowsComeFirstThenByNameIgnoringCase() {
        List<PersonalRow> rows = new ArrayList<>(List.of(row("zed", true), row("Abe", false), row("beth", true), row("Cy", false), row("Anna", true)));
        rows.sort(PersonalRows.ORDER);
        assertEquals(List.of("Anna", "beth", "zed", "Abe", "Cy"), rows.stream().map(PersonalRow::name).toList());
        List<PersonalRow> again = new ArrayList<>(rows.reversed());
        again.sort(PersonalRows.ORDER);
        assertEquals(rows, again, "the order is stable between two views");
    }

    @Test
    void horizontalDistanceIgnoresHeightAndRounds() {
        assertEquals(0, PersonalRows.horizontal(0, 0));
        assertEquals(5, PersonalRows.horizontal(3, -4));
        assertEquals(141, PersonalRows.horizontal(100, 100));
        assertTrue(PersonalRows.horizontal(-1000, 0) == 1000);
    }
}

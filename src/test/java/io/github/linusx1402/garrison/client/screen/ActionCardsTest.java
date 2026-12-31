package io.github.linusx1402.garrison.client.screen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.linusx1402.garrison.client.screen.ActionCards.Kind;
import io.github.linusx1402.garrison.client.screen.ActionCards.Tab;
import io.github.linusx1402.garrison.model.GuardKind;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.rules.CommandPolicy;
import io.github.linusx1402.garrison.rules.MoveRules;
import java.util.List;
import org.junit.jupiter.api.Test;

class ActionCardsTest {
    private static final int ALL = CommandPolicy.SIMPLE_ORDERS | CommandPolicy.FULL_ORDERS;

    private static ActionCards.Input input(int orders, GuardKind kind, GuardRole role, boolean pair, boolean mayRoam) {
        return new ActionCards.Input(orders, kind, role, true, false, false, false, MoveRules.Kind.NONE, false, false,
                ActionCards.MountState.MOUNT, false, pair, mayRoam, true);
    }

    private static List<Kind> kinds(ActionCards.Input in, Tab tab) {
        return ActionCards.cards(in, tab).stream().map(ActionCards.Card::kind).toList();
    }

    @Test
    void villageGuardCardsLandInTheirTabs() {
        // A village guard: never Follow, Stay or Mount; the owner of the settlement may assign, rename, release.
        int orders = CommandPolicy.Order.ASSIGN.bit() | CommandPolicy.Order.HOME.bit() | CommandPolicy.Order.RENAME.bit()
                | CommandPolicy.Order.RELEASE.bit();
        ActionCards.Input in = input(orders, GuardKind.VILLAGE, GuardRole.AREA, false, false);
        assertEquals(List.of(Kind.ASSIGN, Kind.UNASSIGN, Kind.HOME), kinds(in, Tab.DUTY));
        assertEquals(List.of(), kinds(in, Tab.ORDERS));
        assertEquals(List.of(Kind.SELECT, Kind.RENAME, Kind.RELEASE), kinds(in, Tab.GUARD));
        assertEquals(List.of(Tab.DUTY, Tab.GUARD), ActionCards.tabs(in));
    }

    @Test
    void ownMemberHasAllThreeTabs() {
        ActionCards.Input in = input(ALL, GuardKind.SETTLEMENT_OWNED, GuardRole.HOME, false, false);
        assertEquals(List.of(Tab.ORDERS, Tab.DUTY, Tab.GUARD), ActionCards.tabs(in));
        assertEquals(Tab.ORDERS, ActionCards.shown(in, new GuardPanel.State().tab), "Orders is the tab a fresh panel opens");
        assertEquals(List.of(Kind.ASSIGN, Kind.HOME), kinds(in, Tab.DUTY));
        assertEquals(List.of(Kind.FOLLOW, Kind.MOUNT, Kind.STAY), kinds(in, Tab.ORDERS));
        // Highlight is no card any more.
        assertTrue(ActionCards.tabs(in).stream().flatMap(t -> kinds(in, t).stream()).noneMatch(k -> k.key.equals("highlight")));
    }

    @Test
    void personalGuardHasNoAssignCard() {
        ActionCards.Input in = input(ALL, GuardKind.PERSONAL, GuardRole.HOME, false, false);
        assertFalse(kinds(in, Tab.DUTY).contains(Kind.ASSIGN));
    }

    @Test
    void roamOnlyWhenTheServerOffersIt() {
        assertFalse(kinds(input(ALL, GuardKind.SETTLEMENT_OWNED, GuardRole.HOME, false, false), Tab.DUTY).contains(Kind.ROAM));
        assertEquals(List.of(Kind.ASSIGN, Kind.HOME, Kind.ROAM), kinds(input(ALL, GuardKind.SETTLEMENT_OWNED, GuardRole.HOME, false, true), Tab.DUTY));
        // Without the Home order there is no Roam card even when the flag is set.
        int noHome = ALL & ~CommandPolicy.Order.HOME.bit();
        assertFalse(kinds(input(noHome, GuardKind.SETTLEMENT_OWNED, GuardRole.HOME, false, true), Tab.DUTY).contains(Kind.ROAM));
    }

    @Test
    void camelPairOffersDismountAndDismountBoth() {
        ActionCards.Input in = new ActionCards.Input(ALL, GuardKind.SETTLEMENT_OWNED, GuardRole.HOME, true, false, false, false, MoveRules.Kind.NONE,
                false, false, ActionCards.MountState.DISMOUNT, true, true, false, true);
        assertEquals(List.of(Kind.FOLLOW, Kind.DISMOUNT, Kind.DISMOUNT_BOTH, Kind.SWAP, Kind.STAY), kinds(in, Tab.ORDERS));
    }

    @Test
    void stayTurnsIntoCancelStayWhileHolding() {
        assertEquals(List.of(Kind.FOLLOW, Kind.MOUNT, Kind.CANCEL_STAY),
                kinds(input(ALL, GuardKind.SETTLEMENT_OWNED, GuardRole.STAY, false, false), Tab.ORDERS));
        assertEquals(List.of(Kind.FOLLOW, Kind.MOUNT, Kind.STAY),
                kinds(input(ALL, GuardKind.SETTLEMENT_OWNED, GuardRole.HOME, false, false), Tab.ORDERS));
    }

    @Test
    void mountToggleFollowsTheState() {
        ActionCards.Input base = input(ALL, GuardKind.SETTLEMENT_OWNED, GuardRole.HOME, false, false);
        ActionCards.Input riding = new ActionCards.Input(base.orders(), base.kind(), base.role(), true, false, false, false, MoveRules.Kind.NONE,
                false, true, ActionCards.MountState.DISMOUNT, false, false, false, true);
        assertEquals(List.of(Kind.UNFOLLOW, Kind.DISMOUNT, Kind.STAY), kinds(riding, Tab.ORDERS));
    }

    @Test
    void viewerWithoutOrdersOnlyGetsSelect() {
        ActionCards.Input in = input(0, GuardKind.VILLAGE, GuardRole.HOME, false, false);
        assertEquals(List.of(Tab.GUARD), ActionCards.tabs(in));
        assertEquals(List.of(Kind.SELECT), kinds(in, Tab.GUARD));
    }

    @Test
    void strayHasRecruitAndSelect() {
        ActionCards.Input in = new ActionCards.Input(0, GuardKind.STRAY, GuardRole.HOME, false, true, false, false, MoveRules.Kind.NONE,
                false, false, ActionCards.MountState.MOUNT, false, false, false, false);
        assertEquals(List.of(Kind.RECRUIT, Kind.SELECT), kinds(in, Tab.GUARD));
        assertFalse(ActionCards.cards(in, Tab.GUARD).get(0).active());
        assertFalse(ActionCards.cards(in, Tab.GUARD).get(1).active());
    }

    @Test
    void moveInNeedsTheBoard() {
        ActionCards.Input atGuard = new ActionCards.Input(ALL, GuardKind.PERSONAL, GuardRole.HOME, false, false, false, true, MoveRules.Kind.IN,
                true, false, ActionCards.MountState.MOUNT, false, false, false, true);
        assertFalse(kinds(atGuard, Tab.GUARD).contains(Kind.MOVE_IN));
        ActionCards.Input atBoard = new ActionCards.Input(ALL, GuardKind.PERSONAL, GuardRole.HOME, true, false, false, true, MoveRules.Kind.IN,
                true, false, ActionCards.MountState.MOUNT, false, false, false, true);
        assertTrue(kinds(atBoard, Tab.GUARD).contains(Kind.MOVE_IN));
    }

    @Test
    void shownTabFallsBackToTheFirstWithCards() {
        ActionCards.Input in = input(0, GuardKind.VILLAGE, GuardRole.HOME, false, false);
        assertEquals(Tab.GUARD, ActionCards.shown(in, Tab.DUTY));
        ActionCards.Input full = input(ALL, GuardKind.SETTLEMENT_OWNED, GuardRole.HOME, false, false);
        assertEquals(Tab.ORDERS, ActionCards.shown(full, Tab.ORDERS));
    }
}

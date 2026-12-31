package io.github.linusx1402.garrison.client.screen;

import io.github.linusx1402.garrison.model.GuardKind;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.rules.CommandPolicy.Order;
import io.github.linusx1402.garrison.rules.MoveRules;
import java.util.ArrayList;
import java.util.List;

/**
 * Which command cards a guard's details show, and on which tab. Pure: it only reads what the snapshot says the viewer may
 * do; {@link GuardPanel} turns each {@link Kind} into a card with an icon and an action, and the server checks every order
 * again.
 */
final class ActionCards {
    /** The three tabs of the details column, in the order they are drawn. */
    enum Tab {
        DUTY("duty"), ORDERS("orders"), GUARD("guard");

        final String key;

        Tab(String key) {
            this.key = key;
        }
    }

    /** One card. {@code key} is the lang key suffix: {@code guard.card.<key>} and {@code guard.card.<key>.desc}. */
    enum Kind {
        ASSIGN("assign", Tab.DUTY), UNASSIGN("unassign", Tab.DUTY), HOME("home", Tab.DUTY), ROAM("roam", Tab.DUTY),
        FOLLOW("follow", Tab.ORDERS), UNFOLLOW("unfollow", Tab.ORDERS), MOUNT("mount", Tab.ORDERS), CANCEL_MOUNT("cancel_mount", Tab.ORDERS),
        DISMOUNT("dismount", Tab.ORDERS), DISMOUNT_BOTH("dismount_both", Tab.ORDERS), SWAP("swap", Tab.ORDERS), STAY("stay", Tab.ORDERS), CANCEL_STAY("cancel_stay", Tab.ORDERS),
        RECRUIT("recruit", Tab.GUARD), MOVE_IN("move_in", Tab.GUARD), MOVE_OUT("move_out", Tab.GUARD), SELECT("select", Tab.GUARD),
        RENAME("rename", Tab.GUARD), RELEASE("release", Tab.GUARD);

        final String key;
        final Tab tab;

        Kind(String key, Tab tab) {
            this.key = key;
            this.tab = tab;
        }
    }

    /** What the Mount toggle shows now (the optimistic state of the panel, else the snapshot's). */
    enum MountState { MOUNT, CANCEL, DISMOUNT }

    record Card(Kind kind, boolean active) {}

    /**
     * Everything the card list depends on. {@code pair}: two guards ride one camel (the Dismount card gets off the shown guard, a second card both). {@code recruitOk}/{@code moveOk}: the offer is possible, else its card is greyed out. {@code selectOk}: the viewer
     * holds the scroll and the guard is known.
     */
    record Input(int orders, GuardKind kind, GuardRole role, boolean boardPresent, boolean recruitShown, boolean recruitOk,
                 boolean moveShown, MoveRules.Kind moveKind, boolean moveOk, boolean unfollow, MountState mount, boolean canSwap,
                 boolean pair, boolean mayRoam, boolean selectOk) {}

    private ActionCards() {}

    /** The cards of one tab, in display order. */
    static List<Card> cards(Input in, Tab tab) {
        List<Card> all = new ArrayList<>();
        int orders = in.orders();
        // Duty: where the guard serves. A personal guard has no settlement to serve (not_member): no Assign card.
        if (Order.ASSIGN.in(orders) && in.kind() != GuardKind.PERSONAL) all.add(new Card(Kind.ASSIGN, true));
        GuardRole role = in.role();
        boolean territoryDuty = role == GuardRole.AREA || role == GuardRole.POST || role == GuardRole.PATROL;
        if (territoryDuty && Order.ASSIGN.in(orders) || role.isCamp() && Order.CAMP.in(orders)) all.add(new Card(Kind.UNASSIGN, true));
        if (Order.HOME.in(orders)) all.add(new Card(Kind.HOME, true));
        if (Order.HOME.in(orders) && in.mayRoam()) all.add(new Card(Kind.ROAM, true));
        // Orders: what the guard does now.
        if (Order.FOLLOW.in(orders)) all.add(new Card(in.unfollow() ? Kind.UNFOLLOW : Kind.FOLLOW, true));
        if (Order.MOUNT.in(orders)) {
            all.add(new Card(switch (in.mount()) {
                case MOUNT -> Kind.MOUNT;
                case CANCEL -> Kind.CANCEL_MOUNT;
                case DISMOUNT -> Kind.DISMOUNT;
            }, true));
            if (in.pair()) all.add(new Card(Kind.DISMOUNT_BOTH, true));
            if (in.canSwap()) all.add(new Card(Kind.SWAP, true));
        }
        if (Order.STAY.in(orders)) all.add(new Card(role == GuardRole.STAY ? Kind.CANCEL_STAY : Kind.STAY, true));
        // Guard: the guard itself.
        if (in.recruitShown()) all.add(new Card(Kind.RECRUIT, in.recruitOk()));
        if (in.moveShown() && (in.moveKind() != MoveRules.Kind.IN || in.boardPresent())) {
            all.add(new Card(in.moveKind() == MoveRules.Kind.IN ? Kind.MOVE_IN : Kind.MOVE_OUT, in.moveOk()));
        }
        all.add(new Card(Kind.SELECT, in.selectOk()));
        if (Order.RENAME.in(orders)) all.add(new Card(Kind.RENAME, true));
        if (Order.RELEASE.in(orders)) all.add(new Card(Kind.RELEASE, true));
        return all.stream().filter(c -> c.kind().tab == tab).toList();
    }

    /** The tabs that have at least one card, in order. */
    static List<Tab> tabs(Input in) {
        List<Tab> out = new ArrayList<>();
        for (Tab tab : Tab.values()) if (!cards(in, tab).isEmpty()) out.add(tab);
        return out;
    }

    /** The tab to show: the chosen one when it has cards, else the first that has. Empty when the guard takes no cards at all. */
    static Tab shown(Input in, Tab chosen) {
        List<Tab> tabs = tabs(in);
        if (tabs.contains(chosen)) return chosen;
        return tabs.isEmpty() ? chosen : tabs.get(0);
    }
}

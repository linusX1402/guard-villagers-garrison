package io.github.linusx1402.garrison.rules;

import io.github.linusx1402.garrison.model.GuardKind;
import java.util.Optional;
import java.util.UUID;

/**
 * Permission table of the ownership model (spec Phase 3 "Authority"). Authority comes from the guard's kind and its
 * stored owner only; a leader the guard follows gives none. Trust never replaces the rank.
 *
 * <ul>
 *   <li>Stray: no orders at all (it can only be recruited).</li>
 *   <li>Village guard (member, no owner): a manager of its settlement (the rank when unowned) gives stay, set home, assign (within its own
 *       settlement, checked by the assign order) and rename. It never follows, and without an owner there is nothing
 *       to release.</li>
 *   <li>Camp (Phase 4): only personal guards guard a camp; it is a simple order. Village guards and settlement-owned
 *       members never get it.</li>
 *   <li>Personal guard: the owner gives the simple orders, rename and release without the rank and every order with
 *       it (assign needs it); a player the owner trusts gives every order except release, without the rank.</li>
 *   <li>Settlement-owned guard (a member of a settlement that was moved in by its player): in an owned settlement its
 *       managers (owner, whitelist; no rank) give every order except release, which needs the config
 *       {@code managersMayRemoveGuards}; the guard's own player always releases and gives other orders only as a
 *       manager. In an unowned settlement the own player acts as before (every order with the rank, the simple orders
 *       and release without it) and commanders manage. Personal trust gives nothing over a member; camp never applies.</li>
 * </ul>
 */
public final class CommandPolicy {
    private CommandPolicy() {}

    /** One order a player can give a guard. */
    public enum Order {
        FOLLOW(CommandKind.SIMPLE), STAY(CommandKind.SIMPLE), HOME(CommandKind.SIMPLE),
        ASSIGN(CommandKind.FULL), RENAME(CommandKind.FULL), RELEASE(CommandKind.FULL),
        /** Guard the owner's camp (area or post); personal guards only (spec Phase 4). Appended: bits follow the ordinal. */
        CAMP(CommandKind.SIMPLE),
        /** Mount or dismount (mounted guards); like follow, never for a village guard. Appended: bits follow the ordinal. */
        MOUNT(CommandKind.SIMPLE);

        private final CommandKind kind;

        Order(CommandKind kind) {
            this.kind = kind;
        }

        public CommandKind kind() {
            return kind;
        }

        /** This order's bit in {@link #allowed}. */
        public int bit() {
            return 1 << ordinal();
        }

        /** True when {@code allowed} has this order's bit. */
        public boolean in(int allowed) {
            return (allowed & bit()) != 0;
        }
    }

    /** Bits of the simple orders (follow, stay, set home, guard the camp). */
    public static final int SIMPLE_ORDERS = Order.FOLLOW.bit() | Order.STAY.bit() | Order.HOME.bit() | Order.CAMP.bit()
            | Order.MOUNT.bit();
    /** Bits of the full orders (assign, rename, release). */
    public static final int FULL_ORDERS = Order.ASSIGN.bit() | Order.RENAME.bit() | Order.RELEASE.bit();

    /**
     * @param manages         the player manages the guard's settlement ({@link SettlementRule#manages}); false for a guard
     *                        without a settlement
     * @param settlementOwned the guard's settlement has an owner
     * @param mayRemove       the config lets managers release and take out guards another player moved in
     */
    public static boolean mayOrder(Order order, GuardKind kind, UUID player, boolean hasRank, Optional<UUID> owner,
                                   boolean trustedByOwner, boolean manages, boolean settlementOwned, boolean mayRemove) {
        return switch (kind) {
            case STRAY -> false;
            case VILLAGE -> manages && order != Order.FOLLOW && order != Order.RELEASE && order != Order.CAMP
                    && order != Order.MOUNT;
            case PERSONAL -> {
                if (owner.isEmpty()) yield false; // an owned kind always has an owner; refuse an inconsistent call
                if (owner.get().equals(player)) {
                    // The owner of a personal guard may also rename and dismiss it without the rank; assign still needs it.
                    boolean ownPersonal = order == Order.RENAME || order == Order.RELEASE;
                    yield hasRank || order.kind() == CommandKind.SIMPLE || ownPersonal;
                }
                // Trust works like a whitelist: no rank needed. Dismissing would take the guard from its owner for good.
                yield trustedByOwner && order != Order.RELEASE;
            }
            case SETTLEMENT_OWNED -> {
                if (owner.isEmpty()) yield false;
                if (order == Order.CAMP) yield false; // a member serves its settlement, not a camp
                boolean own = owner.get().equals(player);
                if (own && order == Order.RELEASE) yield true; // always, also without the rank or after a blacklisting
                if (own && !settlementOwned) yield hasRank || order.kind() == CommandKind.SIMPLE; // as before ownership
                if (!manages) yield false; // personal trust gives nothing over a member
                if (order == Order.RELEASE) yield mayRemove;
                yield true;
            }
        };
    }

    /**
     * Taking a member out of its settlement (it becomes a personal guard of its own player). The guard's own player always
     * may; a manager only when the config allows it. Only members are taken out.
     */
    public static boolean mayTakeOut(GuardKind kind, UUID player, Optional<UUID> owner, boolean manages, boolean mayRemove) {
        if (kind != GuardKind.SETTLEMENT_OWNED || owner.isEmpty()) return false;
        return owner.get().equals(player) || (manages && mayRemove);
    }

    /** One bit per {@link Order} the player may give ({@link Order#bit}). */
    public static int allowed(GuardKind kind, UUID player, boolean hasRank, Optional<UUID> owner, boolean trustedByOwner,
                              boolean manages, boolean settlementOwned, boolean mayRemove) {
        int bits = 0;
        for (Order order : Order.values()) {
            if (mayOrder(order, kind, player, hasRank, owner, trustedByOwner, manages, settlementOwned, mayRemove)) bits |= order.bit();
        }
        return bits;
    }

    public static boolean mayEarnRank(double reputation, double threshold, boolean raidWon, int kills, int requiredKills) {
        return reputation >= threshold && (raidWon || kills >= requiredKills);
    }
}

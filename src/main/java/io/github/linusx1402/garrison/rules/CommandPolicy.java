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
 *   <li>Village guard (member, no owner): any player with the rank gives stay, set home, assign (within its own
 *       settlement, checked by the assign order) and rename. It never follows, and without an owner there is nothing
 *       to release.</li>
 *   <li>Camp (Phase 4): only personal guards guard a camp; it is a simple order. Village guards and settlement-owned
 *       members never get it.</li>
 *   <li>Personal guard: the owner gives the simple orders, rename and release without the rank and every order with
 *       it (assign needs it); a player the owner trusts gives every order with the rank and nothing without it.</li>
 *   <li>Settlement-owned guard: the owner gives every order with the rank and the simple orders without it; a player
 *       the owner trusts gives every order with the rank and nothing without it.</li>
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

    public static boolean mayOrder(Order order, GuardKind kind, UUID player, boolean hasRank, Optional<UUID> owner,
                                   boolean trustedByOwner) {
        return switch (kind) {
            case STRAY -> false;
            case VILLAGE -> hasRank && order != Order.FOLLOW && order != Order.RELEASE && order != Order.CAMP
                    && order != Order.MOUNT;
            case PERSONAL, SETTLEMENT_OWNED -> {
                if (owner.isEmpty()) yield false; // an owned kind always has an owner; refuse an inconsistent call
                if (order == Order.CAMP && kind != GuardKind.PERSONAL) yield false; // a member serves its settlement, not a camp
                if (owner.get().equals(player)) {
                    // The owner of a personal guard may also rename and dismiss it without the rank; assign still needs it.
                    boolean ownPersonal = kind == GuardKind.PERSONAL && (order == Order.RENAME || order == Order.RELEASE);
                    yield hasRank || order.kind() == CommandKind.SIMPLE || ownPersonal;
                }
                yield hasRank && trustedByOwner;
            }
        };
    }

    /** One bit per {@link Order} the player may give ({@link Order#bit}). */
    public static int allowed(GuardKind kind, UUID player, boolean hasRank, Optional<UUID> owner, boolean trustedByOwner) {
        int bits = 0;
        for (Order order : Order.values()) {
            if (mayOrder(order, kind, player, hasRank, owner, trustedByOwner)) bits |= order.bit();
        }
        return bits;
    }

    /** Territories: rank, and creator or trusted by the creator. */
    public static boolean mayEditTerritory(UUID player, boolean hasRank, UUID ownerId, boolean trustedByOwner) {
        return hasRank && (player.equals(ownerId) || trustedByOwner);
    }

    public static boolean mayEarnRank(double reputation, double threshold, boolean raidWon, int kills, int requiredKills) {
        return reputation >= threshold && (raidWon || kills >= requiredKills);
    }
}

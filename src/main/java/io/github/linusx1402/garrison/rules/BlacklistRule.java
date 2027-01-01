package io.github.linusx1402.garrison.rules;

/** Whether a settlement guard attacks a blacklisted player on sight. Pure booleans, so the rule is unit-testable. */
public final class BlacklistRule {
    private BlacklistRule() {}

    /**
     * All conditions must hold. {@code member}: the guard is a member of the settlement (any owner, also moved in; a personal
     * guard or a stray is no member). {@code inside}: the player stands in a claimed chunk of the settlement. {@code attackable}: survival or adventure and not spectating. {@code withinChase}: the
     * guard's duty zone allows the chase (true without a zone).
     */
    public static boolean mayAttack(boolean member, boolean blacklisted, boolean sameLevel, boolean inside,
                                    boolean attackable, boolean alive, boolean pvp, boolean withinChase) {
        return member && blacklisted && sameLevel && inside && attackable && alive && pvp && withinChase;
    }
}

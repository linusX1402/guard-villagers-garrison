package io.github.linusx1402.garrison.rules;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class BlacklistRuleTest {
    private static boolean attack(boolean member, boolean black, boolean sameLevel, double dist, boolean attackable,
                                  boolean alive, boolean pvp, boolean chase) {
        return BlacklistRule.mayAttack(member, black, sameLevel, dist, 96, attackable, alive, pvp, chase);
    }

    @Test
    void attacksWhenEverythingHolds() {
        assertTrue(attack(true, true, true, 50, true, true, true, true));
        assertTrue(attack(true, true, true, 96, true, true, true, true), "the radius itself is inside");
    }

    @Test
    void eachConditionAloneStopsIt() {
        assertFalse(attack(false, true, true, 50, true, true, true, true), "personal guard or stray");
        assertFalse(attack(true, false, true, 50, true, true, true, true), "not blacklisted");
        assertFalse(attack(true, true, false, 50, true, true, true, true), "other level");
        assertFalse(attack(true, true, true, 96.5, true, true, true, true), "outside the radius");
        assertFalse(attack(true, true, true, 50, false, true, true, true), "creative or spectator");
        assertFalse(attack(true, true, true, 50, true, false, true, true), "dead");
        assertFalse(attack(true, true, true, 50, true, true, false, true), "PvP off");
        assertFalse(attack(true, true, true, 50, true, true, true, false), "beyond the chase limit");
    }
}

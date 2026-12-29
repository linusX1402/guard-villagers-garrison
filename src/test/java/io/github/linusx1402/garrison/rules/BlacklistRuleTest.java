package io.github.linusx1402.garrison.rules;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class BlacklistRuleTest {
    private static boolean attack(boolean member, boolean black, boolean sameLevel, boolean inside, boolean attackable,
                                  boolean alive, boolean pvp, boolean chase) {
        return BlacklistRule.mayAttack(member, black, sameLevel, inside, attackable, alive, pvp, chase);
    }

    @Test
    void attacksWhenEverythingHolds() {
        assertTrue(attack(true, true, true, true, true, true, true, true), "in a claimed chunk");
    }

    @Test
    void eachConditionAloneStopsIt() {
        assertFalse(attack(false, true, true, true, true, true, true, true), "personal guard or stray");
        assertFalse(attack(true, false, true, true, true, true, true, true), "not blacklisted");
        assertFalse(attack(true, true, false, true, true, true, true, true), "other level");
        assertFalse(attack(true, true, true, false, true, true, true, true), "outside the claimed chunks");
        assertFalse(attack(true, true, true, true, false, true, true, true), "creative or spectator");
        assertFalse(attack(true, true, true, true, true, false, true, true), "dead");
        assertFalse(attack(true, true, true, true, true, true, false, true), "PvP off");
        assertFalse(attack(true, true, true, true, true, true, true, false), "beyond the chase limit");
    }
}

package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.model.GuardRole;

/** Pure rules for guards helping each other: how many come, who may come, cooldown and range. */
public final class HelpRules {
    private HelpRules() {}

    /** 2 helpers for one enemy, one more per further enemy, at most {@code cap}; none without enemies. */
    public static int helpersWanted(int enemies, int cap) {
        return enemies <= 0 ? 0 : Math.min(cap, 1 + enemies);
    }

    /** Only home and area guards of the same settlement that are free (not following, holding, fighting, away or returning) come. */
    public static boolean mayAnswer(GuardRole role, boolean following, boolean holding, boolean hasTarget, boolean away,
                                    boolean returning, boolean sameSettlement) {
        if (role != GuardRole.HOME && role != GuardRole.AREA) return false;
        return !following && !holding && !hasTarget && !away && !returning && sameSettlement;
    }

    public static boolean cooldownPassed(long now, long nextAllowed) {
        return now >= nextAllowed;
    }

    public static boolean withinRange(double horizontalDistance, int range) {
        return horizontalDistance <= range;
    }
}

package io.github.linusx1402.garrison.rules;

import java.util.Optional;
import java.util.UUID;

/** Permission table from the plan (section 4). Trust never replaces the rank. */
public final class CommandPolicy {
    private CommandPolicy() {}

    public static boolean mayCommand(CommandKind kind, UUID player, boolean hasRank,
                                     Optional<UUID> effectiveCommander, boolean trustedByCommander) {
        if (effectiveCommander.isEmpty()) {
            return hasRank;
        }
        if (effectiveCommander.get().equals(player)) {
            return hasRank || kind == CommandKind.SIMPLE;
        }
        return hasRank && trustedByCommander;
    }

    /** Territories: rank, and creator or trusted by the creator. */
    public static boolean mayEditTerritory(UUID player, boolean hasRank, UUID ownerId, boolean trustedByOwner) {
        return hasRank && (player.equals(ownerId) || trustedByOwner);
    }

    public static boolean mayEarnRank(double reputation, double threshold, boolean raidWon, int kills, int requiredKills) {
        return reputation >= threshold && (raidWon || kills >= requiredKills);
    }
}

package io.github.linusx1402.garrison.rules;

/** Whether a player may found a settlement now: the rank and the owned-settlement limit decide. */
public enum FoundState {
    OK,
    NO_RANK,
    LIMIT;

    public static FoundState of(boolean commander, int owned, int limit) {
        if (!commander) return NO_RANK;
        return owned < limit ? OK : LIMIT;
    }
}

package io.github.linusx1402.garrison.settlement;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Which waystone gets a settlement's name, and when. Free of Minecraft and Waystones types: the adapter turns the mod's
 * data into {@link Stone}s. Rules: a name a player typed is never touched; only one waystone carries the settlement's
 * name, so the teleport list never shows it twice; a waystone is ours when it still carries the name we gave
 * ({@code given}) or its name is one Waystones generated ({@code automatic}).
 */
public final class WaystoneNaming {
    private WaystoneNaming() {}

    /** An ordinary waystone inside the settlement; {@code dist2} is the squared horizontal distance to its centre. */
    public record Stone(String id, String name, long dist2) {}

    public record Rename(String id, String name) {}

    /** What to do now, and the name we have given from now on ({@code ""} for none). */
    public record Plan(Optional<Rename> rename, String given) {}

    /**
     * Waystones that already have a name (settlement registered, board opened, settlement renamed).
     *
     * @param shown     the settlement's shown name; blank means do nothing
     * @param given     the name we last gave to a waystone of this settlement, or {@code ""}
     * @param stones    the ordinary waystones inside the settlement
     * @param automatic names Waystones generated; empty when the lookup failed, which makes every name count as typed
     */
    public static Plan refresh(String shown, String given, List<Stone> stones, Set<String> automatic) {
        if (shown == null || shown.isBlank()) return new Plan(Optional.empty(), given);
        boolean carried = false;
        boolean ours = given.equals(shown);
        for (Stone s : stones) {
            if (!s.name().equals(shown)) continue;
            carried = true;
            if (automatic.contains(s.name())) ours = true;
        }
        if (carried) return new Plan(Optional.empty(), ours ? shown : given);
        Comparator<Stone> nearest = Comparator.comparingLong(Stone::dist2);
        Optional<Stone> target = Optional.empty();
        if (!given.isEmpty()) target = stones.stream().filter(s -> s.name().equals(given)).min(nearest);
        if (target.isEmpty()) {
            target = stones.stream().filter(s -> !s.name().isEmpty() && automatic.contains(s.name())).min(nearest);
        }
        return target.map(s -> new Plan(Optional.of(new Rename(s.id(), shown)), shown)).orElseGet(() -> new Plan(Optional.empty(), given));
    }

    /**
     * The name for a waystone that is about to get its first one, or empty to leave Waystones' own name. Empty when the
     * settlement has no name or another waystone of it already carries the name.
     */
    public static Optional<String> firstName(String shown, List<String> otherNames) {
        if (shown == null || shown.isBlank() || otherNames.contains(shown)) return Optional.empty();
        return Optional.of(shown);
    }
}

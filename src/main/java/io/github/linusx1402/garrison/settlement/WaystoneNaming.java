package io.github.linusx1402.garrison.settlement;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Which waystone gets a settlement's name, and when. Free of Minecraft and Waystones types: the adapter turns the mod's
 * data into {@link Stone}s. Rules: a name a player typed is never touched; only one waystone carries the settlement's
 * name, so the teleport list never shows it twice. A waystone is ours when we remember naming it and it still has the
 * name we gave ({@code given}, by waystone id), or, when we never named it, its name is one Waystones generated
 * ({@code automatic}). Names are compared as they are, with no colour codes removed.
 */
public final class WaystoneNaming {
    private WaystoneNaming() {}

    /**
     * An ordinary waystone of the settlement.
     *
     * @param name  the raw name, {@code ""} when unnamed
     * @param plain the name without colour codes, as shown
     * @param dist2 squared horizontal distance to the settlement's centre
     */
    public record Stone(String id, String name, String plain, long dist2) {}

    public record Rename(String id, String name) {}

    /**
     * Waystones that already have a name (settlement registered, board opened, settlement renamed). Renames nothing when
     * a waystone already shows {@code shown}; else the nearest of ours that we named, else the nearest of ours that we
     * did not. Unnamed waystones are skipped.
     *
     * @param shown     the settlement's shown name; blank means do nothing
     * @param stones    the ordinary waystones of the settlement
     * @param given     waystone id to the name we last gave it
     * @param automatic names Waystones generated; empty when the lookup failed, which makes unknown waystones count as typed
     */
    public static Optional<Rename> refresh(String shown, List<Stone> stones, Map<String, String> given, Set<String> automatic) {
        if (shown == null || shown.isBlank()) return Optional.empty();
        for (Stone s : stones) {
            if (s.plain().equals(shown)) return Optional.empty();
        }
        Comparator<Stone> nearest = Comparator.comparingLong(Stone::dist2);
        Optional<Stone> target = stones.stream().filter(s -> given.containsKey(s.id()) && ours(s, given, automatic)).min(nearest);
        if (target.isEmpty()) {
            target = stones.stream().filter(s -> !given.containsKey(s.id()) && ours(s, given, automatic)).min(nearest);
        }
        return target.map(s -> new Rename(s.id(), shown));
    }

    /** Whether we may rename the waystone: never for an unnamed one or one a player typed a name on. */
    static boolean ours(Stone s, Map<String, String> given, Set<String> automatic) {
        if (s.name().isEmpty()) return false;
        String ours = given.get(s.id());
        return ours != null ? ours.equals(s.name()) : automatic.contains(s.name());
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

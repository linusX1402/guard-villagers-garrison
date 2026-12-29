package io.github.linusx1402.garrison.worldgen;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.random.RandomGenerator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * How many garrison buildings one village may get, and which jigsaw candidates stay in the running while it is built.
 * Pure logic (no Minecraft types), so it is unit tested; {@code JigsawPlacerMixin} feeds it the pieces of a village.
 *
 * <p>The rules, with {@code quota} drawn once per village from the configured weights for 0, 1, 2 and 3:
 * <ul>
 *   <li>a garrison building is dropped when its type (barracks, guard tower, armoury, and for plains the stable) is
 *       already in the village, the village already has {@code quota} garrison buildings (at most 3, however many
 *       types there are), or the garrison street asking already has its building
 *       (one building per street);</li>
 *   <li>a garrison street is dropped once the village has {@code quota} garrison streets, or as many as there are
 *       building types in the garrison pool of the street's village style, or when it would sit too deep in the jigsaw tree for its own children to
 *       come from the garrison pool. Together with one building per street this means every garrison street that is
 *       placed still has a building type and a quota slot left for it: no empty garrison streets;</li>
 *   <li>while a street may still be added, the garrison streets move to the front of the candidates with a
 *       configurable chance, so the quota is reached instead of depending on the weight alone.</li>
 * </ul>
 * Lists that hold no garrison element are returned untouched, which keeps every other jigsaw structure inert.
 */
public final class GarrisonQuota {
    /** Template id prefix of garrison pieces (written out in full in the patterns below, see LangKeysPresentTest). */
    private static final String PREFIX = "guardvillagersgarrison:";

    /** What a pool element is, as far as the quota cares. */
    public enum Kind { BUILDING, STREET, OTHER }

    /**
     * A classified template id. {@code type} is the building type (barracks, guard_tower, armoury, stable) and empty
     * otherwise; {@code style} is the village style (plains, desert, ...) of a building or street and empty otherwise.
     */
    public record Classified(Kind kind, String type, String style) {
        static final Classified OTHER = new Classified(Kind.OTHER, "", "");
    }

    /**
     * What the village holds so far and where the candidates would go: the distinct garrison building types, the
     * number of garrison streets, whether the piece asking is a garrison street that already has its building, and
     * whether a garrison street placed now would still get its children from the garrison pool (jigsaw depth).
     */
    public record Placed(Set<String> types, int streets, boolean sourceHasBuilding, boolean roomForStreet) {
        public Placed(Set<String> types, int streets) {
            this(types, streets, false, true);
        }
    }

    private static final Pattern BUILDING = Pattern.compile("^guardvillagersgarrison:village/([a-z]+)/(barracks|guard_tower|armoury|stable)(?:_[0-9]+)?$");
    private static final Pattern STREET = Pattern.compile("^guardvillagersgarrison:village/([a-z]+)/streets/garrison_[a-z0-9_]+$");

    /** Weights for 0, 1, 2 and 3 garrison buildings; copied from the config when a server starts. */
    private static volatile int[] countWeights = {30, 55, 13, 2};
    private static volatile double promoteChance = 0.3;
    /**
     * Building types left in the garrison pool of each style after re-weighting (a type with weight 0 is removed). A
     * style that is not listed has none.
     */
    private static volatile Map<String, Integer> typesByStyle =
            Map.of("plains", 3, "desert", 3, "savanna", 3, "taiga", 3, "snowy", 3);

    private GarrisonQuota() {}

    public static void configure(int[] weightsFor0123, double promote, Map<String, Integer> types) {
        if (weightsFor0123.length != 4) throw new IllegalArgumentException("need weights for 0, 1, 2 and 3 buildings");
        countWeights = weightsFor0123.clone();
        promoteChance = promote;
        Map<String, Integer> clamped = new HashMap<>();
        types.forEach((style, count) -> clamped.put(style, Math.clamp(count, 0, 4)));
        typesByStyle = Map.copyOf(clamped);
    }

    /** Building types in the garrison pool of a village style; 0 for a style that is not configured. */
    public static int typesInPool(String style) {
        return typesByStyle.getOrDefault(style, 0);
    }

    public static Map<String, Integer> typesByStyle() {
        return typesByStyle;
    }

    /**
     * The weight a garrison pool element gets: a building takes the configured weight of its type, everything else
     * keeps {@code own}. 0 removes the element.
     */
    static int weightOf(String id, int own, Map<String, Integer> weights) {
        Classified c = classify(id);
        return c.kind() == Kind.BUILDING ? weights.getOrDefault(c.type(), own) : own;
    }

    /**
     * The weights of the entries of a garrison pool. A type with n variants (templates such as guard_tower_1 and
     * guard_tower_2) shares its configured weight equally: all weights are scaled by the least common multiple of the
     * variant counts, then each variant gets its type's share divided by n. A type with weight 0 gets 0. Entries that are not
     * buildings keep their own weight (scaled like the others). A pool without variants keeps its weights.
     *
     * @param ids  template id of each entry (may be null)
     * @param own  the weight each entry has in the pool file
     */
    static List<Integer> poolWeights(List<String> ids, List<Integer> own, Map<String, Integer> weights) {
        Map<String, Integer> variants = new HashMap<>();
        for (String id : ids) {
            Classified c = classify(id);
            if (c.kind() == Kind.BUILDING) variants.merge(c.type(), 1, Integer::sum);
        }
        long scale = 1;
        for (int n : variants.values()) scale = scale / gcd(scale, n) * n;
        List<Integer> result = new ArrayList<>();
        for (int i = 0; i < ids.size(); i++) {
            Classified c = classify(ids.get(i));
            if (c.kind() != Kind.BUILDING) {
                result.add((int) (own.get(i) * scale));
                continue;
            }
            int configured = weights.getOrDefault(c.type(), own.get(i));
            result.add(configured <= 0 ? 0 : (int) (configured * scale / variants.get(c.type())));
        }
        return result;
    }

    private static long gcd(long a, long b) {
        return b == 0 ? a : gcd(b, a % b);
    }

    /** The number of distinct building types among the template ids of a pool. */
    static int countTypes(Collection<String> ids) {
        Set<String> types = new HashSet<>();
        for (String id : ids) {
            Classified c = classify(id);
            if (c.kind() == Kind.BUILDING) types.add(c.type());
        }
        return types.size();
    }

    /**
     * Whether a garrison street attached by a piece at {@code sourceDepth} gets its own children from the garrison
     * pool. The street sits at {@code sourceDepth + 1}; vanilla only offers a pool's templates (and not just its
     * fallback) to pieces below {@code maxDepth}.
     */
    public static boolean roomForStreet(int sourceDepth, int maxDepth) {
        return sourceDepth + 1 < maxDepth;
    }

    /**
     * How far the ground under a garrison street may lie below the bottom of the street's box, and how far above it.
     * The street's box starts one block below the ground at the street's start; its building stands on the ground at
     * its entrance, which on a slope can be lower or higher. Below that range (a cliff, a ravine) the street is refused.
     */
    public static final int STREET_ROOM_DOWN = 16, STREET_ROOM_UP = 12;

    /**
     * Extra depth reserved under a garrison street, if it is free, for a cellar below its building. A building's children
     * only get the space its street reserved, so a cellar deeper than this never spawns.
     */
    public static final int CELLAR_ROOM = 8;

    private static final AtomicInteger streetsRefused = new AtomicInteger();

    /**
     * Whether the ground under a garrison street (lowest and highest first free height over its box) leaves its
     * building room: at most {@link #STREET_ROOM_DOWN} minus 2 below the box (the building's floor sits one below the
     * ground at its door, and one more for the space reserved under it) and at most {@link #STREET_ROOM_UP} above.
     */
    public static boolean streetLotFits(int boxMinY, int lowestGround, int highestGround) {
        return lowestGround >= boxMinY - STREET_ROOM_DOWN + 2 && highestGround <= boxMinY + STREET_ROOM_UP;
    }

    /** Counts a garrison street refused for its terrain or for lack of room (for the dev check). */
    public static void streetRefused() {
        streetsRefused.incrementAndGet();
    }

    /** Garrison streets refused since the game started (for the dev check). */
    public static int streetsRefused() {
        return streetsRefused.get();
    }

    public static int[] countWeights() {
        return countWeights.clone();
    }

    public static double promoteChance() {
        return promoteChance;
    }

    /** Classifies a template id such as {@code guardvillagersgarrison:village/plains/barracks}; {@code null} is OTHER. */
    public static Classified classify(String id) {
        if (id == null || !id.startsWith(PREFIX)) return Classified.OTHER;
        Matcher building = BUILDING.matcher(id);
        if (building.matches()) return new Classified(Kind.BUILDING, building.group(2), building.group(1));
        Matcher street = STREET.matcher(id);
        if (street.matches()) return new Classified(Kind.STREET, "", street.group(1));
        return Classified.OTHER;
    }

    /** Draws the number of garrison buildings (index of the picked weight). All weights 0 gives 0. */
    public static int roll(long seed, int[] weightsFor0123) {
        long total = 0;
        for (int w : weightsFor0123) total += Math.max(0, w);
        if (total <= 0) return 0;
        long pick = new SplittableRandom(seed).nextLong(total);
        for (int i = 0; i < weightsFor0123.length; i++) {
            pick -= Math.max(0, weightsFor0123[i]);
            if (pick < 0) return i;
        }
        return 0;
    }

    /**
     * Seed for a village from its centre position. Not taken from the world generator's random, so vanilla's random
     * sequence is exactly what it was without the mod.
     */
    public static long seedFor(long centrePos) {
        return (centrePos * 0x9E3779B97F4A7C15L) ^ 0x6A09E667F3BCC909L;
    }

    /** The per-village state: the rolled quota and a random of its own for the street promotion. */
    public static final class Village {
        private final int quota;
        private final SplittableRandom random;

        public Village(long seed, int[] weightsFor0123) {
            this.quota = roll(seed, weightsFor0123);
            this.random = new SplittableRandom(seed ^ 0x3C6EF372FE94F82BL);
        }

        public int quota() {
            return quota;
        }

        public RandomGenerator random() {
            return random;
        }
    }

    /**
     * Applies the rules to the shuffled candidates of one pool. {@code idOf} returns the template id of an element, or
     * null for elements that have none. {@code placed} is only asked for when the list holds a garrison element.
     * The input list is never modified; it is returned as is when nothing has to change.
     */
    public static <T> List<T> filter(List<T> shuffled, Function<T, String> idOf, Supplier<Placed> placed, int quota,
            RandomGenerator random, double promote) {
        // all candidates of one street pool share a style; without a street candidate the number is not used
        int types = 0;
        for (T element : shuffled) {
            Classified c = classify(idOf.apply(element));
            if (c.kind() == Kind.STREET) {
                types = typesInPool(c.style());
                break;
            }
        }
        return filter(shuffled, idOf, placed, quota, random, promote, types);
    }

    /** As above, with the number of building types in the garrison pool given instead of the configured one. */
    public static <T> List<T> filter(List<T> shuffled, Function<T, String> idOf, Supplier<Placed> placed, int quota,
            RandomGenerator random, double promote, int typesInPool) {
        boolean any = false;
        for (T element : shuffled) {
            if (classify(idOf.apply(element)).kind() != Kind.OTHER) {
                any = true;
                break;
            }
        }
        if (!any) return shuffled;

        Placed have = placed.get();
        int buildings = have.types().size();
        // every street placed gets exactly one building, so streets may not outnumber the quota or the types on offer
        boolean streetAllowed = have.roomForStreet() && have.streets() < Math.min(quota, typesInPool);
        List<T> rest = new ArrayList<>(shuffled.size());
        List<T> streets = new ArrayList<>();
        // kept in the original order; streets are split out only to be promoted
        List<T> kept = new ArrayList<>(shuffled.size());
        for (T element : shuffled) {
            Classified c = classify(idOf.apply(element));
            switch (c.kind()) {
                case BUILDING -> {
                    if (have.types().contains(c.type()) || buildings >= quota || have.sourceHasBuilding()) continue;
                    kept.add(element);
                    rest.add(element);
                }
                case STREET -> {
                    if (!streetAllowed) continue;
                    kept.add(element);
                    streets.add(element);
                }
                case OTHER -> {
                    kept.add(element);
                    rest.add(element);
                }
            }
        }
        if (streets.isEmpty() || random.nextDouble() >= promote) return kept;
        List<T> promoted = new ArrayList<>(kept.size());
        promoted.addAll(streets);
        promoted.addAll(rest);
        return promoted;
    }
}

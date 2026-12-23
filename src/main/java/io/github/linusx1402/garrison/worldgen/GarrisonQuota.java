package io.github.linusx1402.garrison.worldgen;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.random.RandomGenerator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * How many garrison buildings one village may get, and which jigsaw candidates stay in the running while it is built.
 * Pure logic (no Minecraft types), so it is unit tested; {@code JigsawPlacerMixin} feeds it the pieces of a village.
 *
 * <p>Three rules, with {@code quota} drawn once per village from the configured weights for 0, 1, 2 and 3:
 * <ul>
 *   <li>a garrison building is dropped when its type (barracks, guard tower, armoury) is already in the village or the
 *       village already has {@code quota} garrison buildings;</li>
 *   <li>a garrison street is dropped once the village has {@code quota} garrison streets;</li>
 *   <li>while there are fewer garrison streets than {@code quota}, the garrison streets move to the front of the
 *       candidates with a configurable chance, so the quota is reached instead of depending on the weight alone.</li>
 * </ul>
 * Lists that hold no garrison element are returned untouched, which keeps every other jigsaw structure inert.
 */
public final class GarrisonQuota {
    /** Template id prefix of garrison pieces (written out in full in the patterns below, see LangKeysPresentTest). */
    private static final String PREFIX = "guardvillagersgarrison:";

    /** What a pool element is, as far as the quota cares. */
    public enum Kind { BUILDING, STREET, OTHER }

    /** A classified template id; {@code type} is the building type (barracks, guard_tower, armoury) and empty otherwise. */
    public record Classified(Kind kind, String type) {
        static final Classified OTHER = new Classified(Kind.OTHER, "");
    }

    /** What the village holds so far: distinct garrison building types and the number of garrison streets. */
    public record Placed(Set<String> types, int streets) {}

    private static final Pattern BUILDING = Pattern.compile("^guardvillagersgarrison:village/[a-z]+/(barracks|guard_tower|armoury)$");
    private static final Pattern STREET = Pattern.compile("^guardvillagersgarrison:village/[a-z]+/streets/garrison_[a-z0-9_]+$");

    /** Weights for 0, 1, 2 and 3 garrison buildings; copied from the config when a server starts. */
    private static volatile int[] countWeights = {40, 50, 8, 2};
    private static volatile double promoteChance = 0.3;

    private GarrisonQuota() {}

    public static void configure(int[] weightsFor0123, double promote) {
        if (weightsFor0123.length != 4) throw new IllegalArgumentException("need weights for 0, 1, 2 and 3 buildings");
        countWeights = weightsFor0123.clone();
        promoteChance = promote;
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
        if (building.matches()) return new Classified(Kind.BUILDING, building.group(1));
        if (STREET.matcher(id).matches()) return new Classified(Kind.STREET, "");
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
        List<T> rest = new ArrayList<>(shuffled.size());
        List<T> streets = new ArrayList<>();
        // kept in the original order; streets are split out only to be promoted
        List<T> kept = new ArrayList<>(shuffled.size());
        for (T element : shuffled) {
            Classified c = classify(idOf.apply(element));
            switch (c.kind()) {
                case BUILDING -> {
                    if (have.types().contains(c.type()) || buildings >= quota) continue;
                    kept.add(element);
                    rest.add(element);
                }
                case STREET -> {
                    if (have.streets() >= quota) continue;
                    kept.add(element);
                    streets.add(element);
                }
                case OTHER -> {
                    kept.add(element);
                    rest.add(element);
                }
            }
        }
        if (streets.isEmpty() || have.streets() >= quota || random.nextDouble() >= promote) return kept;
        List<T> promoted = new ArrayList<>(kept.size());
        promoted.addAll(streets);
        promoted.addAll(rest);
        return promoted;
    }
}

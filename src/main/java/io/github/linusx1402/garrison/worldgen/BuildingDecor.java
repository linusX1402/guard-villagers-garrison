package io.github.linusx1402.garrison.worldgen;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.SplittableRandom;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The pure decisions behind {@link BuildingDecorProcessor}: which templates get decor, seeds, bed colours and slots.
 * No Minecraft types, so it is unit tested directly.
 */
public final class BuildingDecor {
    /**
     * Template path (in the mod namespace) of the garrison buildings; streets and everything else never match. Not every
     * style has a stable (only plains and desert do), a style without one just has no such template.
     */
    private static final Pattern BUILDING = Pattern.compile("village/(plains|desert|savanna|taiga|snowy)/(barracks|guard_tower|armoury|stable)(?:_[0-9]+)?");

    /** Bed colours vanilla uses in the houses of each village style (plan §0.2). */
    public static final Map<String, List<String>> BED_PALETTE = Map.of(
            "plains", List.of("white", "yellow"),
            "desert", List.of("lime", "green", "cyan"),
            "savanna", List.of("orange", "red"),
            "taiga", List.of("purple", "blue"),
            "snowy", List.of("blue", "white", "red"));

    /** Salts, so the rolls of one block or entity do not share a stream. */
    public static final long SALT_BED = 0x6265_64L, SALT_SHELF = 0x7368_656cL, SALT_BOOKS = 0x626f_6f6bL, SALT_STAND = 0x7374_616eL;

    public record Building(String style, String type) {}

    private BuildingDecor() {}

    /** The building a template path names, if it is one of the garrison buildings. */
    public static Optional<Building> building(String namespace, String modId, String path) {
        if (!namespace.equals(modId)) return Optional.empty();
        Matcher m = BUILDING.matcher(path);
        return m.matches() ? Optional.of(new Building(m.group(1), m.group(2))) : Optional.empty();
    }

    /** The shelf loot kind of a building: barracks (barracks_snowy in snowy villages, barracks_plains in plains ones), armoury or guard_tower. */
    public static String shelfKind(String style, String type) {
        if (style.equals("plains") && type.equals("barracks")) return "barracks_plains";
        return type.equals("barracks") && style.equals("snowy") ? "barracks_snowy" : type;
    }

    /** First template y (the layer above the ground) of the plains barracks second floor, whose shelves stay empty. */
    public static final int PLAINS_BARRACKS_UPPER_FLOOR_Y = 4;

    /** First template y of the snowy barracks loft: its shelves below this height (the ground floor) stay empty, the loft ones (y 6 and 7) hold fish. */
    public static final int SNOWY_BARRACKS_LOFT_Y = 5;

    /** First template y of the taiga barracks bed loft: its shelves (between the bed heads) never hold items; the ground floor ones (y 1 and 2) keep the barracks loot. */
    public static final int TAIGA_BARRACKS_UPPER_FLOOR_Y = 4;

    /**
     * Whether the shelf at template-relative height {@code templateY} stays empty although its building has shelf loot: the
     * shelves on the second floor of the plains barracks (y >= {@link #PLAINS_BARRACKS_UPPER_FLOOR_Y}) and the ground floor
     * shelf of the snowy barracks (y < {@link #SNOWY_BARRACKS_LOFT_Y}), and the shelves of the taiga barracks bed loft (y >= {@link #TAIGA_BARRACKS_UPPER_FLOOR_Y}).
     */
    public static boolean shelfStaysEmpty(String style, String type, int templateY) {
        if (!type.equals("barracks")) return false;
        if (style.equals("taiga")) return templateY >= TAIGA_BARRACKS_UPPER_FLOOR_Y;
        return style.equals("plains") ? templateY >= PLAINS_BARRACKS_UPPER_FLOOR_Y : style.equals("snowy") && templateY < SNOWY_BARRACKS_LOFT_Y;
    }

    /** Whether the shelf at this template position is the seat under the cushion in the savanna armoury: a seat never holds items. */
    public static boolean isSeatShelf(String style, String type, int templateX, int templateY, int templateZ) {
        return style.equals("savanna") && type.equals("armoury") && templateX == 3 && templateY == 1 && templateZ == 8;
    }

    /** Whether the shelves of a building get loot; the shelves of a stable stay empty. */
    public static boolean hasShelfLoot(String type) {
        return !type.equals("stable");
    }

    /** Mixes values into one seed (SplitMix64 finaliser per step). Order matters; never returns 0. */
    public static long mix(long... values) {
        long h = 0x9E37_79B9_7F4A_7C15L;
        for (long v : values) {
            h ^= v;
            h *= 0xBF58_476D_1CE4_E5B9L;
            h ^= h >>> 31;
            h *= 0x94D0_49BB_1331_11EBL;
            h ^= h >>> 29;
        }
        return h == 0 ? 1 : h;
    }

    /**
     * The colour all coloured beds of one building get, or empty to keep them: 50% keep, otherwise a uniform pick from
     * {@code palette} minus {@code current} (the colours the template already uses). Empty as well if nothing is left.
     */
    public static Optional<String> bedColour(List<String> palette, Collection<String> current, long seed) {
        SplittableRandom random = new SplittableRandom(seed);
        if (random.nextInt(2) == 0) return Optional.empty();
        List<String> choices = new ArrayList<>(palette);
        choices.removeAll(current);
        if (choices.isEmpty()) return Optional.empty();
        return Optional.of(choices.get(random.nextInt(choices.size())));
    }

    /**
     * The colour every cushion of a building gets, so cushions match the beds: the new bed colour if the beds are
     * recoloured, else the template's bed colour. Empty (keep the cushions) if the template has no coloured bed, or beds of
     * several colours that stay as they are.
     */
    public static Optional<String> cushionColour(Collection<String> templateBeds, Optional<String> newBedColour) {
        if (templateBeds.isEmpty()) return Optional.empty();
        if (newBedColour.isPresent()) return newBedColour;
        return templateBeds.size() == 1 ? Optional.of(templateBeds.iterator().next()) : Optional.empty();
    }

    /** {@code count} distinct slots out of {@code 0..size-1}, in random order (partial Fisher-Yates). */
    public static int[] slots(int size, int count, long seed) {
        if (count < 0 || count > size) throw new IllegalArgumentException(count + " slots out of " + size);
        int[] all = new int[size];
        for (int i = 0; i < size; i++) all[i] = i;
        SplittableRandom random = new SplittableRandom(seed);
        for (int i = 0; i < count; i++) {
            int j = i + random.nextInt(size - i);
            int t = all[i]; all[i] = all[j]; all[j] = t;
        }
        int[] out = new int[count];
        System.arraycopy(all, 0, out, 0, count);
        return out;
    }
}

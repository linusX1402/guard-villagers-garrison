package io.github.linusx1402.garrison.client;

import io.github.linusx1402.garrison.model.GuardKind;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;

/**
 * Splits the board's loaded guards into its two list sections: settlement guards (village and settlement-owned) and
 * personal guards (own and other players' personal guards) and strays, which have their own third list. Inside a section the guards the viewer can
 * control come first; the order the server sent (own first, distance) is kept otherwise. Strays keep the server order and are
 * not part of the personal count. No client classes here, so it runs headless.
 */
public final class BoardGuardSections {
    private BoardGuardSections() {}

    /** {@code personalCount}: the personal guards only; {@code strays} is its own list. */
    public record Split<T>(List<T> settlement, List<T> personal, int personalCount, List<T> strays, int strayCount) {}

    public static <T> Split<T> split(List<T> guards, Function<T, GuardKind> kind, Predicate<T> controllable) {
        List<T> settlementCtl = new ArrayList<>();
        List<T> settlementRest = new ArrayList<>();
        List<T> personalCtl = new ArrayList<>();
        List<T> personalRest = new ArrayList<>();
        List<T> strays = new ArrayList<>();
        for (T g : guards) {
            boolean ctl = controllable.test(g);
            switch (kind.apply(g)) {
                case VILLAGE, SETTLEMENT_OWNED -> (ctl ? settlementCtl : settlementRest).add(g);
                case PERSONAL -> (ctl ? personalCtl : personalRest).add(g);
                case STRAY -> strays.add(g);
            }
        }
        int personalCount = personalCtl.size() + personalRest.size();
        settlementCtl.addAll(settlementRest);
        personalCtl.addAll(personalRest);
        return new Split<>(settlementCtl, personalCtl, personalCount, strays, strays.size());
    }

    /** Stable "controllable first" for lists that need no split. */
    public static <T> List<T> controllableFirst(List<T> guards, Predicate<T> controllable) {
        List<T> out = new ArrayList<>(guards.stream().filter(controllable).toList());
        out.addAll(guards.stream().filter(controllable.negate()).toList());
        return out;
    }

    /** The first of full, shorter, minimal that fits in {@code room}; the minimal one (the count alone) when none does. */
    public static <T> T fitting(ToIntFunction<? super T> width, int room, T full, T shorter, T minimal) {
        if (width.applyAsInt(full) <= room) return full;
        if (width.applyAsInt(shorter) <= room) return shorter;
        return minimal;
    }

    /** B1: the rename field holds the shown name; submitting it unchanged must not make a generated name custom. */
    public static boolean renameIsNoChange(String field, String shownName, boolean shownIsCustom) {
        return !shownIsCustom && field.equals(shownName);
    }
}

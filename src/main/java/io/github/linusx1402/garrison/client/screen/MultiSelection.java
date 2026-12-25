package io.github.linusx1402.garrison.client.screen;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * Which guard rows of the Personal Guards screen are selected (P6). {@code focus} is the one guard whose own controls show
 * while at most one is selected. A plain click selects one row and clears the rest; a shift-click toggles a row in the
 * multi-selection (the first shift-click also keeps the guard that was focused). With two or more selected the combined
 * orders show. Pure logic, no widgets.
 */
final class MultiSelection {
    private @Nullable UUID focus;
    private final Set<UUID> multi = new LinkedHashSet<>();

    @Nullable UUID focus() {
        return focus;
    }

    /** True with two or more guards selected. */
    boolean isMulti() {
        return multi.size() >= 2;
    }

    boolean contains(UUID id) {
        return id.equals(focus) || multi.contains(id);
    }

    /** The selected guards in click order (just the focus when not multi). */
    Set<UUID> ids() {
        if (multi.isEmpty()) return focus == null ? Set.of() : Set.of(focus);
        return new LinkedHashSet<>(multi);
    }

    /** A click on a guard row. */
    void click(UUID id, boolean shift) {
        if (!shift) {
            multi.clear();
            focus = id;
            return;
        }
        if (multi.isEmpty() && focus != null) multi.add(focus);
        if (!multi.remove(id)) {
            multi.add(id);
            focus = id;
        } else if (id.equals(focus)) {
            focus = multi.isEmpty() ? null : multi.iterator().next();
        }
        if (multi.size() <= 1) {
            focus = multi.isEmpty() ? null : multi.iterator().next();
            multi.clear();
        }
    }

    /** A refreshed view: drops every selected id that is no longer listed. */
    void retain(Set<UUID> present) {
        multi.retainAll(present);
        if (focus != null && !present.contains(focus)) focus = multi.isEmpty() ? null : multi.iterator().next();
        if (multi.size() <= 1) {
            if (focus == null && !multi.isEmpty()) focus = multi.iterator().next();
            multi.clear();
        }
    }

    void clearAll() {
        focus = null;
        multi.clear();
    }

    /** Back to the focused guard alone (Esc). */
    void collapse() {
        multi.clear();
    }
}

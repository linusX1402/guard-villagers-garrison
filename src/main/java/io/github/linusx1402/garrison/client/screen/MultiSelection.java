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

    /**
     * A click on a combined row (a camel pair). A plain click selects the pair's guard that is already focused, else the first
     * one ({@code ids} is front first). A shift-click toggles both riders together: all selected, they are all removed, else all are
     * added, so the count is the number of guards, not of rows.
     */
    void clickGroup(java.util.List<UUID> ids, boolean shift) {
        if (ids.size() == 1) {
            click(ids.get(0), shift);
            return;
        }
        if (!shift) {
            multi.clear();
            if (focus == null || !ids.contains(focus)) focus = ids.get(0);
            return;
        }
        Set<UUID> now = new LinkedHashSet<>(ids());
        if (now.containsAll(ids)) now.removeAll(ids);
        else now.addAll(ids);
        multi.clear();
        if (now.size() >= 2) {
            multi.addAll(now);
            UUID last = ids.get(ids.size() - 1);
            focus = now.contains(last) ? last : now.iterator().next();
        } else {
            focus = now.isEmpty() ? null : now.iterator().next();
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

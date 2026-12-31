package io.github.linusx1402.garrison.client.screen;

import io.github.linusx1402.garrison.client.PairRows;
import io.github.linusx1402.garrison.client.RowFilter;
import io.github.linusx1402.garrison.client.RowOrder;
import io.github.linusx1402.garrison.network.GuardEntry;
import io.github.linusx1402.garrison.network.TerritoryEntry;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * The compact guard row of the Scribe's Desk list, built so the Personal Guards screen can use it too: {@link #compact}
 * takes only plain data (names, stuck flag), {@link #of} fills it from a desk entry or a camel pair.
 * Layout: one line: role icon, the name (a pair: both names), then the follow, saddle and lock icons; a stuck guard shows a
 * warning mark. Health, duty and place are in the row's tooltip only. {@link #sorted} puts a section's rows in A to Z order.
 */
final class GuardRows {
    private GuardRows() {}

    /** One line of 16 pixels: icon, name, then the small icons at the right. */
    static final int ROW_H = 16;

    /** A row with the text it sorts by (the name shown, for a pair the front rider's). */
    record Keyed(String key, ScrollList.Row row) {}

    /** The rows of one section, A to Z by shown name (see {@link RowOrder}). */
    static List<ScrollList.Row> sorted(List<Keyed> keyed) {
        List<Keyed> copy = new ArrayList<>(keyed);
        copy.sort((a, b) -> RowOrder.COMPARATOR.compare(a.key(), b.key()));
        List<ScrollList.Row> out = new ArrayList<>();
        for (Keyed k : copy) out.add(k.row());
        return out;
    }

    /** The shared compact row. {@code names}: one per rider (front first). Health and duty belong in the tooltip. */
    static ScrollList.Row compact(List<Component> names, boolean stuck, List<Component> tooltip,
                                  @Nullable Identifier roleIcon, @Nullable ItemStack noDutyItem, boolean selected, Runnable onSelect) {
        Component joined = names.get(0);
        for (int i = 1; i < names.size(); i++) joined = joined.copy().append(" & ").append(names.get(i));
        return new ScrollList.Row(List.of(joined), tooltip, roleIcon, noDutyItem, null, selected, onSelect)
                .withCompact(new ScrollList.Compact(names, stuck));
    }

    /** The rows' own name: for a pair "Ada & Bo", the one in front first. */
    static Component pairName(GuardEntry front, GuardEntry back) {
        return Component.translatable("screen.guardvillagersgarrison.board.pair_name", GuardPanel.rowName(front), GuardPanel.rowName(back));
    }

    /**
     * A desk row for one guard or a camel pair. Selecting a pair row selects the front rider's entity id unless one of the two is
     * already selected (then the choice stays), so the detail column can tell which rider shows.
     */
    static Keyed of(PairRows.Row<GuardEntry> row, List<TerritoryEntry> territories, @Nullable Integer selectedGuard,
                    boolean controllable, java.util.function.IntConsumer select) {
        GuardEntry first = row.members().get(0);
        boolean pair = row instanceof PairRows.Row.Pair<GuardEntry>;
        boolean selected = false;
        for (GuardEntry g : row.members()) selected |= selectedGuard != null && selectedGuard == g.entityId();
        List<Component> names = new ArrayList<>();
        for (GuardEntry g : row.members()) names.add(GuardPanel.rowName(g));
        List<Component> tooltip = new ArrayList<>();
        for (GuardEntry g : row.members()) {
            if (pair) tooltip.add(Component.translatable("screen.guardvillagersgarrison.board.pair_rider", GuardPanel.rowName(g),
                    Component.translatable(g == first ? "screen.guardvillagersgarrison.board.pair_front" : "screen.guardvillagersgarrison.board.pair_back")));
            tooltip.addAll(GuardPanel.rowTooltip(g, territories));
            tooltip.add(Component.translatable("screen.guardvillagersgarrison.board.row_health", Ui.whole(g.health()), Ui.whole(g.maxHealth())));
        }
        boolean mounted = first.status().mounted();
        if (mounted) tooltip.add(GuardPanel.mountedLine(true));
        if (!controllable) tooltip.add(Component.translatable(BoardContext.K + "guard_locked").withStyle(net.minecraft.ChatFormatting.GRAY));
        boolean noDuty = GuardPanel.noDuty(first);
        boolean stuck = row.members().stream().anyMatch(g -> g.status().stuck());
        ScrollList.Row built = compact(names, stuck, tooltip, noDuty ? null : Ui.roleIcon(first.role()),
                noDuty ? new ItemStack(Items.IRON_SWORD) : null, selected, () -> {
                    boolean alreadyOne = false;
                    for (GuardEntry g : row.members()) alreadyOne |= selectedGuard != null && selectedGuard == g.entityId();
                    select.accept(alreadyOne ? selectedGuard : first.entityId());
                }).following(GuardPanel.showsFollowIcon(first.status().follow().state())).mounted(mounted);
        return new Keyed(names.get(0).getString(), controllable ? built : built.asLocked());
    }

    /** Does any rider of the row pass the filter and the search? (A pair shows when either one matches.) */
    static boolean passes(PairRows.Row<GuardEntry> row, RowFilter.Filter filter, String text) {
        for (GuardEntry g : row.members()) {
            if (RowFilter.matches(filter, g.role(), g.health(), g.maxHealth(), g.name(), text)) return true;
        }
        return false;
    }
}

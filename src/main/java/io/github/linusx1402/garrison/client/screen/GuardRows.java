package io.github.linusx1402.garrison.client.screen;

import io.github.linusx1402.garrison.client.PairRows;
import io.github.linusx1402.garrison.client.RowFilter;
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
 * takes only plain data (names, place, health), {@link #of} fills it from a desk entry or a camel pair.
 * Layout: first line name and health ("18/20"), second line the place, a health bar along the bottom edge (two bars side by
 * side for a camel pair), icons for role, follow, saddle and lock at the right of the first line.
 */
final class GuardRows {
    private GuardRows() {}

    /** Row height with two text lines and the health bar. */
    static final int ROW_H = 27;

    /** One guard's health in a row: the bar and the "18/20" text. */
    record Health(float health, float maxHealth) {
        float fraction() {
            return maxHealth <= 0 ? 0f : Math.max(0f, Math.min(1f, health / maxHealth));
        }

        int colour() {
            float f = fraction();
            return f >= RowFilter.HURT_BELOW ? Theme.POSITIVE : f >= 0.4f ? Theme.WARNING : Theme.NEGATIVE;
        }

        Component text() {
            return Component.literal(Ui.whole(health) + "/" + Ui.whole(maxHealth));
        }
    }

    /**
     * The shared compact row. {@code healths}: one entry per rider (a pair has two), shown as the text on the first line and as
     * the bars; empty for a guard whose health is not known (not loaded).
     */
    static ScrollList.Row compact(Component name, Component place, List<Health> healths, List<Component> tooltip,
                                  @Nullable Identifier roleIcon, @Nullable ItemStack noDutyItem, boolean selected, Runnable onSelect) {
        Component badge = null;
        List<ScrollList.Bar> bars = new ArrayList<>();
        for (Health h : healths) {
            bars.add(new ScrollList.Bar(h.fraction(), h.colour()));
            badge = badge == null ? h.text() : badge.copy().append(" · ").append(h.text());
        }
        return new ScrollList.Row(List.of(name, place), tooltip, roleIcon, noDutyItem, badge, selected, onSelect).withBars(bars);
    }

    /** The rows' own name: for a pair "Ada & Bo", the one in front first. */
    static Component pairName(GuardEntry front, GuardEntry back) {
        return Component.translatable("screen.guardvillagersgarrison.board.pair_name", GuardPanel.rowName(front), GuardPanel.rowName(back));
    }

    /**
     * A desk row for one guard or a camel pair. Selecting a pair row selects the front rider's entity id unless one of the two is
     * already selected (then the choice stays), so the detail column can tell which rider shows.
     */
    static ScrollList.Row of(PairRows.Row<GuardEntry> row, List<TerritoryEntry> territories, @Nullable Integer selectedGuard,
                             boolean controllable, java.util.function.IntConsumer select) {
        GuardEntry first = row.members().get(0);
        boolean pair = row instanceof PairRows.Row.Pair<GuardEntry>;
        boolean selected = false;
        for (GuardEntry g : row.members()) selected |= selectedGuard != null && selectedGuard == g.entityId();
        List<Component> lines = GuardPanel.rowLines(first, territories);
        Component name = pair ? pairName(first, row.members().get(1)) : lines.get(0);
        Component place = lines.get(1);
        List<Health> healths = new ArrayList<>();
        for (GuardEntry g : row.members()) healths.add(new Health(g.health(), g.maxHealth()));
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
        ScrollList.Row built = compact(name, place, healths, tooltip, noDuty ? null : Ui.roleIcon(first.role()),
                noDuty ? new ItemStack(Items.IRON_SWORD) : null, selected, () -> {
                    boolean alreadyOne = false;
                    for (GuardEntry g : row.members()) alreadyOne |= selectedGuard != null && selectedGuard == g.entityId();
                    select.accept(alreadyOne ? selectedGuard : first.entityId());
                }).following(GuardPanel.showsFollowIcon(first.status().follow().state())).mounted(mounted);
        return controllable ? built : built.asLocked();
    }

    /** Does any rider of the row pass the filter and the search? (A pair shows when either one matches.) */
    static boolean passes(PairRows.Row<GuardEntry> row, RowFilter.Filter filter, String text) {
        for (GuardEntry g : row.members()) {
            if (RowFilter.matches(filter, g.role(), g.health(), g.maxHealth(), g.name(), text)) return true;
        }
        return false;
    }
}

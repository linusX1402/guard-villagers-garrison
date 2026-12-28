package io.github.linusx1402.garrison.client.screen;

import io.github.linusx1402.garrison.client.BoardGuardSections;
import io.github.linusx1402.garrison.network.BoardSnapshot;
import io.github.linusx1402.garrison.network.GuardEntry;
import io.github.linusx1402.garrison.network.MembersInfo;
import io.github.linusx1402.garrison.network.RosterRow;
import io.github.linusx1402.garrison.rules.SettlementCaps;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** The loaded guards with their orders. */
final class BoardGuardsPage {
    private static final String K = BoardContext.K;

    private BoardGuardsPage() {}

    static void build(BoardContext c) {
        Host host = c.host();
        BoardSnapshot s = c.snap();
        int cx = c.x();
        int listW = c.listW();
        List<RosterRow> unloaded = s.members().unloaded();
        if (s.guards().isEmpty() && unloaded.isEmpty()) {
            int y = Ui.text(host, cx, c.top(), c.w(), settlementHeader(host, s.members(), c.w()));
            y = Ui.text(host, cx, y, c.w(), Component.translatable(K + "no_guards"));
            y = Ui.text(host, cx, y, c.w(), Component.translatable(K + "no_guards_join"), Theme.MUTED);
            Ui.text(host, cx, y, c.w(), Component.translatable(K + "no_guards_how"), Theme.MUTED);
            return;
        }
        // The list column stays put while the detail column scrolls.
        host.fixed(() -> {
        int y = Ui.text(host, cx, c.top(), listW, Component.translatable(K + "guards_note"), Theme.MUTED);
        if (!unloaded.isEmpty()) y = Ui.text(host, cx, y, listW, Component.translatable(K + "guards_unloaded", unloaded.size()), Theme.MUTED);
        var split = BoardGuardSections.split(s.guards(), g -> g.status().kind(), BoardGuardsPage::controllable);
        List<ScrollList.Row> rows = new ArrayList<>();
        int headerRoom = listW - 12 - 8; // scroll arrows and the row's padding
        rows.add(headerRow(settlementHeader(host, s.members(), headerRoom)));
        for (GuardEntry g : split.settlement()) rows.add(guardRow(c, g));
        for (RosterRow r : unloaded) {
            boolean selected = r.guard().equals(c.selectedUnloaded);
            List<Component> tooltip = new ArrayList<>(GuardPanel.unloadedRowTooltip(r, s.territories()));
            if (r.mounted()) tooltip.add(GuardPanel.mountedLine(false));
            rows.add(ScrollList.Row.dimmed(GuardPanel.unloadedRowLines(r, s.territories()), tooltip, selected, () -> {
                        c.selectedUnloaded = r.guard();
                        c.selectedGuard = null;
                        host.rebuildFromTop();
                    }).mounted(r.mounted()));
        }
        if (!split.personal().isEmpty()) {
            rows.add(headerRow(personalHeader(host, split.personalCount(), headerRoom)));
            for (GuardEntry g : split.personal()) rows.add(guardRow(c, g));
        }
        if (!split.strays().isEmpty()) {
            rows.add(headerRow(strayHeader(host, split.strays().size(), headerRoom)));
            for (GuardEntry g : split.strays()) rows.add(guardRow(c, g));
        }
        c.screen().list("guards", cx, y, listW, 33, rows);
        });
        GuardEntry chosen = c.selectedGuard == null ? null : s.guards().stream().filter(g -> g.entityId() == c.selectedGuard).findFirst().orElse(null);
        RosterRow chosenUnloaded = c.selectedUnloaded == null ? null : unloaded.stream().filter(r -> r.guard().equals(c.selectedUnloaded)).findFirst().orElse(null);
        if (chosen == null && chosenUnloaded != null) {
            GuardPanel.buildUnloaded(host, c.detailX(), c.top(), c.detailW(), chosenUnloaded, s.territories());
        } else if (chosen == null) {
            int dy = Ui.text(host, c.detailX(), c.top(), c.detailW(), Component.translatable(K + "pick_guard").withStyle(ChatFormatting.BOLD));
            Ui.text(host, c.detailX(), dy, c.detailW(), Component.translatable(K + "pick_guard_how"), Theme.MUTED);
        } else {
            GuardPanel.build(host, c.detailX(), c.top(), c.detailW(), chosen, s.territories(), Optional.of(c.view.boardPos()), c.guardState);
        }
    }

    /**
     * "Settlement guards (12/32)", in red when the settlement is over its cap. The count is never cut: when the full label
     * does not fit in {@code room} pixels the short one is used, and when that does not fit either, the count alone.
     */
    static Component settlementHeader(Host host, MembersInfo members, int room) {
        int colour = SettlementCaps.over(members.members(), members.cap()) ? Theme.NEGATIVE : Theme.TEXT;
        return BoardGuardSections.fitting((Component c) -> host.font().width(c), room,
                Component.translatable(K + "guards_section_settlement", members.members(), members.cap()).withStyle(ChatFormatting.BOLD),
                Component.translatable(K + "guards_section_settlement_short", members.members(), members.cap()).withStyle(ChatFormatting.BOLD),
                Component.literal(members.members() + "/" + members.cap()).withStyle(ChatFormatting.BOLD)).copy().withColor(colour);
    }

    static Component personalHeader(Host host, int count, int room) {
        return BoardGuardSections.fitting((Component c) -> host.font().width(c), room,
                Component.translatable(K + "guards_section_personal", count).withStyle(ChatFormatting.BOLD),
                Component.translatable(K + "guards_section_personal_short", count).withStyle(ChatFormatting.BOLD),
                Component.literal(Integer.toString(count)).withStyle(ChatFormatting.BOLD)).copy().withColor(Theme.TEXT);
    }

    static Component strayHeader(Host host, int count, int room) {
        return BoardGuardSections.fitting((Component c) -> host.font().width(c), room,
                Component.translatable(K + "guards_section_strays", count).withStyle(ChatFormatting.BOLD),
                Component.translatable(K + "guards_section_strays_short", count).withStyle(ChatFormatting.BOLD),
                Component.literal(Integer.toString(count)).withStyle(ChatFormatting.BOLD)).copy().withColor(Theme.TEXT);
    }

    private static ScrollList.Row headerRow(Component header) {
        return ScrollList.Row.header(header, List.of(header));
    }

    /** The viewer may give this guard at least one order. */
    static boolean controllable(GuardEntry g) {
        return g.status().orders() != 0;
    }

    private static ScrollList.Row guardRow(BoardContext c, GuardEntry g) {
        BoardSnapshot s = c.snap();
        Host host = c.host();
        boolean selected = c.selectedGuard != null && c.selectedGuard == g.entityId();
        ItemStack item = GuardPanel.noDuty(g) ? new ItemStack(Items.IRON_SWORD) : null;
        List<Component> tooltip = GuardPanel.rowTooltip(g, s.territories());
        boolean locked = !controllable(g);
        boolean mounted = g.status().mounted();
        if (mounted || locked) tooltip = new ArrayList<>(tooltip);
        if (mounted) tooltip.add(GuardPanel.mountedLine(true));
        if (locked) {
            tooltip.add(Component.translatable(K + "guard_locked").withStyle(ChatFormatting.GRAY));
        }
        ScrollList.Row row = new ScrollList.Row(GuardPanel.rowLines(g, s.territories()), tooltip,
                GuardPanel.noDuty(g) ? null : Ui.roleIcon(g.role()), item, GuardPanel.rowHealth(g), selected, () -> {
                    c.selectedGuard = g.entityId();
                    c.selectedUnloaded = null;
                    host.rebuildFromTop();
                }).following(GuardPanel.showsFollowIcon(g.status().follow().state())).mounted(mounted);
        return locked ? row.asLocked() : row;
    }
}

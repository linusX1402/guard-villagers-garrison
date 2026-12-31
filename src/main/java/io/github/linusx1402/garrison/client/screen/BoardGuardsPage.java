package io.github.linusx1402.garrison.client.screen;

import io.github.linusx1402.garrison.client.BoardGuardSections;
import io.github.linusx1402.garrison.client.RowFilter;
import io.github.linusx1402.garrison.client.screen.widget.FocusEditBox;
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
        y = filterStrip(c, cx, y, listW);
        RowFilter.Filter filter = c.guardFilter;
        String text = c.guardSearch;
        var split = BoardGuardSections.split(s.guards(), g -> g.status().kind(), BoardGuardsPage::controllable);
        List<ScrollList.Row> rows = new ArrayList<>();
        int headerRoom = listW - 12 - 8; // scroll arrows and the row's padding
        List<ScrollList.Row> settlementRows = new ArrayList<>();
        addGuardRows(c, split.settlement(), settlementRows);
        for (RosterRow r : unloaded) {
            if (!RowFilter.matches(filter, r.role(), 1f, 1f, r.name(), text) || filter == RowFilter.Filter.HURT) continue;
            boolean selected = r.guard().equals(c.selectedUnloaded);
            List<Component> tooltip = new ArrayList<>(GuardPanel.unloadedRowTooltip(r, s.territories()));
            if (r.mounted()) tooltip.add(GuardPanel.mountedLine(false));
            var unloadedLines = GuardPanel.unloadedRowLines(r, s.territories());
            settlementRows.add(ScrollList.Row.dimmed(unloadedLines, tooltip, selected, () -> {
                        c.selectedUnloaded = r.guard();
                        c.selectedGuard = null;
                        host.rebuildFromTop();
                    }).mounted(r.mounted()).withCompact(new ScrollList.Compact(List.of(unloadedLines.get(0)),
                            unloadedLines.size() > 1 ? unloadedLines.get(1) : Component.empty(), r.stuck(), List.of())));
        }
        addSection(c, rows, "settlement", settlementHeader(host, s.members(), headerRoom), settlementRows, true);
        List<ScrollList.Row> personalRows = new ArrayList<>();
        addGuardRows(c, split.personal(), personalRows);
        if (!split.personal().isEmpty()) addSection(c, rows, "personal", personalHeader(host, split.personalCount(), headerRoom), personalRows, false);
        List<ScrollList.Row> strayRows = new ArrayList<>();
        addGuardRows(c, split.strays(), strayRows);
        if (!split.strays().isEmpty()) addSection(c, rows, "strays", strayHeader(host, split.strays().size(), headerRoom), strayRows, false);
        if (rows.stream().allMatch(ScrollList.Row::header)) {
            rows.add(ScrollList.Row.dimmed(List.of(Component.translatable(K + "no_match")), List.of(Component.translatable(K + "no_match")), false, () -> {}));
        }
        c.screen().list("guards", cx, y, listW, GuardRows.ROW_H, rows);
        });
        GuardEntry chosen = c.selectedGuard == null ? null : s.guards().stream().filter(g -> g.entityId() == c.selectedGuard).findFirst().orElse(null);
        RosterRow chosenUnloaded = c.selectedUnloaded == null ? null : unloaded.stream().filter(r -> r.guard().equals(c.selectedUnloaded)).findFirst().orElse(null);
        if (chosen == null && chosenUnloaded != null) {
            GuardPanel.buildUnloaded(host, c.detailX(), c.top(), c.detailW(), chosenUnloaded, s.territories());
        } else if (chosen == null) {
            int dy = Ui.text(host, c.detailX(), c.top(), c.detailW(), Component.translatable(K + "pick_guard").withStyle(ChatFormatting.BOLD));
            Ui.text(host, c.detailX(), dy, c.detailW(), Component.translatable(K + "pick_guard_how"), Theme.MUTED);
        } else {
            int detailY = c.top();
            // A camel pair: Front/Back switch above the details; the list row stays one row for both.
            GuardEntry partner = chosen.status().ride().flatMap(io.github.linusx1402.garrison.network.RideInfo::partner)
                    .flatMap(p -> s.guards().stream().filter(g -> g.entityId() == p.entityId()).findFirst()).orElse(null);
            if (partner != null) {
                boolean frontIsChosen = chosen.status().ride().get().front();
                GuardEntry front = frontIsChosen ? chosen : partner;
                GuardEntry back = frontIsChosen ? partner : chosen;
                detailY = RiderSwitch.build(host, c.detailX(), detailY, c.detailW(), GuardPanel.rowName(front).getString(),
                        GuardPanel.rowName(back).getString(), frontIsChosen, chooseFront -> {
                            c.selectedGuard = (chooseFront ? front : back).entityId();
                            host.rebuild();
                        });
            }
            GuardPanel.build(host, c.detailX(), detailY, c.detailW(), chosen, s.territories(), Optional.of(c.view.boardPos()), c.guardState);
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

    /** A section: its header (click folds it) and, unless folded, its rows. A section with no row left by the filter shows no header, except the settlement one. */
    private static void addSection(BoardContext c, List<ScrollList.Row> out, String key, Component title, List<ScrollList.Row> rows, boolean always) {
        if (rows.isEmpty() && !always) return;
        boolean folded = c.guardSectionsFolded.contains(key);
        Component shown = Component.literal(folded ? "+ " : "- ").append(title);
        out.add(ScrollList.Row.header(shown, List.of(title, Component.translatable(K + "section_fold").withStyle(ChatFormatting.GRAY)), () -> {
            if (!c.guardSectionsFolded.remove(key)) c.guardSectionsFolded.add(key);
            c.host().rebuild();
        }));
        if (!folded) out.addAll(rows);
    }

    /** The guards of one section as compact rows (a camel pair is one row), after the filter and the search. */
    private static void addGuardRows(BoardContext c, List<GuardEntry> guards, List<ScrollList.Row> out) {
        List<io.github.linusx1402.garrison.client.PairRows.Row<GuardEntry>> grouped = io.github.linusx1402.garrison.client.PairRows.group(guards);
        for (var row : grouped) {
            if (!GuardRows.passes(row, c.guardFilter, c.guardSearch)) continue;
            boolean controllable = row.members().stream().anyMatch(BoardGuardsPage::controllable);
            out.add(GuardRows.of(row, c.snap().territories(), c.selectedGuard, controllable, id -> {
                c.selectedGuard = id;
                c.selectedUnloaded = null;
                c.host().rebuildFromTop();
            }));
        }
    }

    /** All / No duty / Hurt and a name search above the list. Returns the next free y. */
    private static int filterStrip(BoardContext c, int x, int y, int w) {
        Host host = c.host();
        RowFilter.Filter[] order = RowFilter.Filter.values();
        String[] keys = {"filter_all", "filter_no_duty", "filter_hurt"};
        int bx = x;
        for (int i = 0; i < order.length; i++) {
            RowFilter.Filter f = order[i];
            Component label = Component.translatable(K + keys[i]);
            int bw = Ui.widthFor(host.font(), label);
            if (c.guardFilter == f) {
                host.add(Ui.selected(label, bx, y, bw, Ui.BUTTON_H));
            } else {
                var b = Ui.button(label, bx, y, bw, Ui.BUTTON_H, btn -> {
                    c.guardFilter = f;
                    host.rebuildFromTop();
                });
                if (f == RowFilter.Filter.HURT) b.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable(K + "filter_hurt_tip")));
                host.add(b);
            }
            bx += bw + 2;
        }
        y += Ui.BUTTON_H + 2;
        FocusEditBox search = new FocusEditBox(host.font(), x, y, w, Ui.BUTTON_H, Component.translatable(K + "search_hint"));
        search.setMaxLength(32);
        search.setHint(Component.translatable(K + "search_hint"));
        search.setValue(c.guardSearch);
        search.setResponder(v -> {
            if (v.equals(c.guardSearch)) return;
            c.guardSearch = v;
            host.rebuildFromTop();
        });
        host.add(search);
        return y + Ui.BUTTON_H + 3;
    }
}

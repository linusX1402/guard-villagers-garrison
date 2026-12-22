package io.github.linusx1402.garrison.client.screen;

import io.github.linusx1402.garrison.network.BoardSnapshot;
import io.github.linusx1402.garrison.network.GuardEntry;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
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
        int y = Ui.text(host, cx, c.top(), listW, Component.translatable(K + "guards_header", s.guards().size()));
        y = Ui.text(host, cx, y, listW, Component.translatable(K + "guards_note"));
        List<ScrollList.Row> rows = new ArrayList<>();
        for (GuardEntry g : s.guards()) {
            boolean selected = c.selectedGuard != null && c.selectedGuard == g.entityId();
            rows.add(new ScrollList.Row(GuardPanel.rowLines(g, s.territories()), GuardPanel.rowTooltip(g, s.territories()), Ui.roleIcon(g.role()), selected, () -> {
                c.selectedGuard = g.entityId();
                host.rebuildFromTop();
            }));
        }
        if (rows.isEmpty()) Ui.text(host, cx, y, listW, Component.translatable(K + "no_guards"));
        else c.screen().list("guards", cx, y, listW, 33, rows);
        GuardEntry chosen = c.selectedGuard == null ? null : s.guards().stream().filter(g -> g.entityId() == c.selectedGuard).findFirst().orElse(null);
        if (chosen == null) Ui.text(host, c.detailX(), c.top(), c.detailW(), Component.translatable(K + "pick_guard"));
        else GuardPanel.build(host, c.detailX(), c.top(), c.detailW(), chosen, s.territories(), Optional.of(c.view.boardPos()), c.guardState);
    }
}

package io.github.linusx1402.garrison.client.screen;

import io.github.linusx1402.garrison.model.GuardRole;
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
            int y = Ui.text(host, cx, c.top(), c.w(), Component.translatable(K + "guards_header", 0).withStyle(ChatFormatting.BOLD));
            y = membersLine(host, cx, y, c.w(), s.members());
            y = Ui.text(host, cx, y, c.w(), Component.translatable(K + "no_guards"));
            y = Ui.text(host, cx, y, c.w(), Component.translatable(K + "no_guards_join"), Theme.MUTED);
            Ui.text(host, cx, y, c.w(), Component.translatable(K + "no_guards_how"), Theme.MUTED);
            return;
        }
        // The list column stays put while the detail column scrolls.
        host.fixed(() -> {
        int y = Ui.text(host, cx, c.top(), listW, Component.translatable(K + "guards_header", s.guards().size() + unloaded.size()).withStyle(ChatFormatting.BOLD));
        y = membersLine(host, cx, y, listW, s.members());
        y = Ui.text(host, cx, y, listW, Component.translatable(K + "guards_note"), Theme.MUTED);
        if (!unloaded.isEmpty()) y = Ui.text(host, cx, y, listW, Component.translatable(K + "guards_unloaded", unloaded.size()), Theme.MUTED);
        List<ScrollList.Row> rows = new ArrayList<>();
        for (int i = 0; i < s.guards().size(); i++) {
            GuardEntry g = s.guards().get(i);
            int number = i + 1;
            boolean selected = c.selectedGuard != null && c.selectedGuard == g.entityId();
            ItemStack item = GuardPanel.noDuty(g) ? new ItemStack(Items.IRON_SWORD) : null;
            rows.add(new ScrollList.Row(GuardPanel.rowLines(g, s.territories(), number), GuardPanel.rowTooltip(g, s.territories(), number),
                    GuardPanel.noDuty(g) ? null : Ui.roleIcon(g.role()), item, GuardPanel.rowHealth(g), selected, () -> {
                        c.selectedGuard = g.entityId();
                        c.selectedUnloaded = null;
                        host.rebuildFromTop();
                    }));
        }
        for (int i = 0; i < unloaded.size(); i++) {
            RosterRow r = unloaded.get(i);
            int number = s.guards().size() + i + 1;
            boolean selected = r.guard().equals(c.selectedUnloaded);
            rows.add(ScrollList.Row.dimmed(GuardPanel.unloadedRowLines(r, s.territories(), number),
                    GuardPanel.unloadedRowTooltip(r, s.territories(), number), selected, () -> {
                        c.selectedUnloaded = r.guard();
                        c.selectedGuard = null;
                        host.rebuildFromTop();
                    }));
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

    /** "Members: 12 / 32" under the header, in red when the settlement is over its cap. Numbers are never cut; it wraps. */
    static int membersLine(Host host, int x, int y, int w, MembersInfo members) {
        int colour = SettlementCaps.over(members.members(), members.cap()) ? Theme.NEGATIVE : Theme.MUTED;
        return Ui.text(host, x, y, w, Component.translatable(K + "guards_members", members.members(), members.cap()), colour);
    }
}

package io.github.linusx1402.garrison.client.screen;

import io.github.linusx1402.garrison.client.screen.widget.ActivityRow;
import io.github.linusx1402.garrison.model.LogEntry;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

/** The recent-activity list, shared by the hub (a few rows and a link) and the Standing page (all of them). */
final class BoardActivity {
    private static final String K = BoardContext.K + "activity.";

    private BoardActivity() {}

    /**
     * Title, up to {@code max} newest rows (or the empty-state sentence) and, when {@code seeAll} is true, a link to
     * Standing. Returns the y below.
     */
    static int build(BoardContext c, int x, int y, int w, int max, boolean seeAll) {
        return build(c, x, y, w, max, seeAll, Integer.MAX_VALUE);
    }

    /** As above; the empty-state sentence takes at most {@code emptyLines} lines, cut with "…" and a tooltip. */
    static int build(BoardContext c, int x, int y, int w, int max, boolean seeAll, int emptyLines) {
        Host host = c.host();
        List<LogEntry> recent = c.snap().recent();
        y = Ui.text(host, x, y, w, Component.translatable(K + "title").withStyle(ChatFormatting.BOLD));
        if (recent.isEmpty()) {
            return Ui.text(host, x, y, w, Component.translatable(K + "empty"), Theme.MUTED, emptyLines);
        }
        for (LogEntry entry : recent.subList(0, Math.min(max, recent.size()))) {
            host.add(new ActivityRow(host.font(), x, y, w, entry));
            y += ActivityRow.ROW_PITCH;
        }
        if (seeAll) {
            y = Ui.buttons(host, x, y + 1, w, List.of(new Ui.Btn(Component.translatable(K + "see_all"), b -> c.open(BoardScreen.Page.STANDING))));
        }
        return y;
    }
}

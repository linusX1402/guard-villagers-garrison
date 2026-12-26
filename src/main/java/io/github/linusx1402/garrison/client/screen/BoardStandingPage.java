package io.github.linusx1402.garrison.client.screen;

import io.github.linusx1402.garrison.model.Limits;
import io.github.linusx1402.garrison.network.BoardAction;
import io.github.linusx1402.garrison.reputation.RankProgress;
import java.util.List;
import net.minecraft.network.chat.Component;

/**
 * Standing and rank on the board: the shared {@link StandingPanel} (bar, ladder, next step, confirm button) plus the
 * activity log and the guide button.
 */
final class BoardStandingPage {
    private static final String K = BoardContext.K;
    private static final int COLUMN_GAP = 6;

    private BoardStandingPage() {}

    static void build(BoardContext c) {
        Host host = c.host();
        int cx = c.x();
        int cw = c.w();
        RankProgress r = c.snap().rank();
        Runnable confirm = () -> c.act(new BoardAction.ConfirmRank());
        int y = StandingPanel.bar(host, cx, c.top(), cw, r);
        if (cw >= BoardHomePage.TWO_COLUMNS_FROM) {
            // Ladder and confirm on the left, the activity beside them, so it is in view without scrolling.
            int leftW = cw * 55 / 100;
            int rightX = cx + leftW + COLUMN_GAP;
            int ly = StandingPanel.body(host, cx, y, leftW, r, confirm);
            int ry = BoardActivity.build(c, rightX, y, cw - leftW - COLUMN_GAP, Limits.ACTIVITY_LOG, false);
            y = Math.max(ly, ry);
        } else {
            y = StandingPanel.body(host, cx, y, cw, r, confirm);
            y = BoardActivity.build(c, cx, y + 4, cw, Limits.ACTIVITY_LOG, false);
        }
        // The empty activity list already says how to earn reputation; do not repeat it.
        if (!c.snap().recent().isEmpty()) y = Ui.text(host, cx, y + 2, cw, Component.translatable(K + "ladder.how"), Theme.MUTED);
        Ui.buttons(host, cx, y, cw, List.of(new Ui.Btn(Component.translatable(K + "ladder.guide"), b -> {
            c.helpState.open(io.github.linusx1402.garrison.client.screen.help.HelpKeys.RANK);
            c.open(BoardScreen.Page.HELP);
        })));
    }
}

package io.github.linusx1402.garrison.client.screen;

import io.github.linusx1402.garrison.client.screen.widget.CheckLine;
import io.github.linusx1402.garrison.client.screen.widget.ProgressBar;
import io.github.linusx1402.garrison.client.screen.widget.SpriteButton;
import io.github.linusx1402.garrison.model.Limits;
import io.github.linusx1402.garrison.network.BoardAction;
import io.github.linusx1402.garrison.reputation.RankProgress;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

/**
 * Standing and rank: the reputation bar, the ladder of what the commander rank needs (each step ticked or open),
 * the next step in one sentence and the confirm button.
 */
final class BoardStandingPage {
    private static final String K = BoardContext.K;
    private static final int LINE_GAP = 2;
    private static final int COLUMN_GAP = 6;

    private BoardStandingPage() {}

    static void build(BoardContext c) {
        Host host = c.host();
        int cx = c.x();
        int cw = c.w();
        RankProgress r = c.snap().rank();
        int y = c.top();
        y = Ui.text(host, cx, y, cw, Component.translatable(K + "ladder.title").withStyle(ChatFormatting.BOLD));
        Component reputation = reputationLabel(r);
        host.add(new ProgressBar(host.font(), cx, y, cw, 11, fraction(r), reputation, reputation));
        y += 15;
        if (cw >= BoardHomePage.TWO_COLUMNS_FROM) {
            // Ladder and confirm on the left, the activity beside them, so it is in view without scrolling.
            int leftW = cw * 55 / 100;
            int rightX = cx + leftW + COLUMN_GAP;
            int ly = ladder(host, cx, y, leftW, r);
            ly = Ui.text(host, cx, ly + 2, leftW, next(r));
            ly = confirm(c, cx, ly + 2, leftW, r);
            int ry = BoardActivity.build(c, rightX, y, cw - leftW - COLUMN_GAP, Limits.ACTIVITY_LOG, false);
            y = Math.max(ly, ry);
        } else {
            y = ladder(host, cx, y, cw, r);
            y = Ui.text(host, cx, y + 2, cw, next(r));
            y = confirm(c, cx, y + 2, cw, r);
            y = BoardActivity.build(c, cx, y + 4, cw, Limits.ACTIVITY_LOG, false);
        }
        // The empty activity list already says how to earn reputation; do not repeat it.
        if (!c.snap().recent().isEmpty()) y = Ui.text(host, cx, y + 2, cw, Component.translatable(K + "ladder.how"), Theme.MUTED);
        Ui.buttons(host, cx, y, cw, List.of(new Ui.Btn(Component.translatable(K + "ladder.guide"), b -> {
            c.helpState.open(io.github.linusx1402.garrison.client.screen.help.HelpKeys.RANK);
            c.open(BoardScreen.Page.HELP);
        })));
    }

    /** The four steps. Returns the y below them. */
    private static int ladder(Host host, int x, int y, int w, RankProgress r) {
        Component service = r.raidWon() ? Component.translatable(K + "ladder.service.raid")
                : r.serviceMet() ? Component.translatable(K + "ladder.service.kills", r.kills(), r.requiredKills())
                : Component.translatable(K + "ladder.service.open", r.kills(), r.requiredKills());
        y = line(host, x, y, w, r.reputationMet(), Component.translatable(K + "ladder.reputation_step", Ui.whole(r.reputation()), Ui.whole(r.threshold())));
        y = line(host, x, y, w, r.serviceMet(), service);
        y = line(host, x, y, w, r.commander(), Component.translatable(K + "ladder.confirm"));
        return line(host, x, y, w, r.commander(), Component.translatable(K + "ladder.commander"));
    }

    private static int line(Host host, int x, int y, int w, boolean met, Component text) {
        CheckLine line = host.add(new CheckLine(host.font(), x, y, w, met, text));
        return y + line.getHeight() + LINE_GAP;
    }

    /** One sentence for the state the player is in. */
    static Component next(RankProgress r) {
        if (r.commander()) return Component.translatable(K + "next.commander");
        if (r.mayConfirm()) return Component.translatable(K + "next.ready");
        String more = Ui.whole(Math.ceil(r.threshold() - r.reputation()));
        if (!r.reputationMet() && !r.serviceMet()) return Component.translatable(K + "next.both", more, r.requiredKills());
        if (!r.reputationMet()) return Component.translatable(K + "next.reputation", more);
        return Component.translatable(K + "next.service", r.requiredKills());
    }

    /** What is missing for the rank, as the reason a disabled confirm button gives. */
    static Component missing(RankProgress r) {
        String key = !r.reputationMet() && !r.serviceMet() ? "both" : !r.reputationMet() ? "reputation" : "service";
        return Component.translatable(K + "ladder.missing." + key);
    }

    private static int confirm(BoardContext c, int x, int y, int w, RankProgress r) {
        Host host = c.host();
        if (r.commander()) {
            return Ui.text(host, x, y, w, Component.translatable(K + "ladder.confirmed"), Theme.POSITIVE);
        }
        return Ui.buttons(host, x, y, w, List.of(new Ui.Btn(Component.translatable(K + "confirm"), r.mayConfirm(), missing(r),
                b -> c.act(new BoardAction.ConfirmRank())).variant(SpriteButton.Variant.GREEN)));
    }

    /** "Reputation 60 / 100", or past the threshold "Reputation 120 (100 needed)"; the bar itself is clamped. */
    static Component reputationLabel(RankProgress r) {
        String key = r.reputation() > r.threshold() ? K + "ladder.reputation_over" : K + "ladder.reputation";
        return Component.translatable(key, Ui.whole(r.reputation()), Ui.whole(r.threshold()));
    }

    static double fraction(RankProgress r) {
        return r.threshold() <= 0 ? 1 : Math.max(0, Math.min(1, r.reputation() / r.threshold()));
    }
}

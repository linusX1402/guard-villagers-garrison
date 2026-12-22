package io.github.linusx1402.garrison.client.screen;

import io.github.linusx1402.garrison.client.screen.widget.ProgressBar;
import io.github.linusx1402.garrison.network.BoardAction;
import io.github.linusx1402.garrison.reputation.RankProgress;
import java.util.List;
import net.minecraft.network.chat.Component;

/** Standing and rank: reputation, defence service, the rank and the confirm button. */
final class BoardStandingPage {
    private static final String K = BoardContext.K;

    private BoardStandingPage() {}

    static void build(BoardContext c) {
        Host host = c.host();
        int cx = c.x();
        int cw = c.w();
        RankProgress r = c.snap().rank();
        int y = c.top();
        Component reputation = Component.translatable(K + "reputation", Ui.number(r.reputation()), Ui.number(r.threshold()),
                Component.translatable(r.reputationMet() ? K + "reached" : K + "not_yet"));
        y = Ui.text(host, cx, y, cw, reputation);
        host.add(new ProgressBar(host.font(), cx, y, cw, 10, fraction(r), null, reputation));
        y += 14;
        y = Ui.text(host, cx, y, cw, Component.translatable(K + "service",
                Component.translatable(r.serviceMet() ? K + "reached" : K + "not_yet"), r.kills(), r.requiredKills(),
                Component.translatable(r.raidWon() ? K + "yes" : K + "no")));
        Component rank = r.commander() ? Component.translatable(K + "rank_commander")
                : r.mayConfirm() ? Component.translatable(K + "rank_ready") : Component.translatable(K + "rank_none");
        y = Ui.text(host, cx, y, cw, Component.translatable(K + "rank", rank));
        y = Ui.text(host, cx, y, cw, Component.translatable(K + "settlement", Component.translatable(K + "kind." + c.snap().kind().getSerializedName()),
                c.snap().centre().getX(), c.snap().centre().getY(), c.snap().centre().getZ()));
        y = Ui.text(host, cx, y + 2, cw, Component.translatable(K + "how"));
        Component why = r.commander() ? Component.translatable(K + "confirm_done") : Component.translatable(K + "confirm_blocked");
        Ui.buttons(host, cx, y + 2, cw, List.of(new Ui.Btn(Component.translatable(K + "confirm"), !r.commander() && r.mayConfirm(), why,
                b -> c.act(new BoardAction.ConfirmRank()))));
    }

    static double fraction(RankProgress r) {
        return r.threshold() <= 0 ? 1 : Math.max(0, Math.min(1, r.reputation() / r.threshold()));
    }
}

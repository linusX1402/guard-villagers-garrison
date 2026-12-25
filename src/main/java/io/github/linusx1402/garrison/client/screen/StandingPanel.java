package io.github.linusx1402.garrison.client.screen;

import io.github.linusx1402.garrison.client.screen.widget.CheckLine;
import io.github.linusx1402.garrison.client.screen.widget.ProgressBar;
import io.github.linusx1402.garrison.client.screen.widget.SpriteButton;
import io.github.linusx1402.garrison.reputation.RankProgress;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/**
 * The body of the Standing and rank page, shared by the Garrison Board and the Personal Guards screen: the reputation bar,
 * the ladder (the commander steps and the 150 and 200 reputation breakpoints, each ticked or open), the next step in one
 * sentence and, where the rank can be confirmed, the Confirm button. The rank is only confirmed at a board, so the
 * personal screen passes no confirm action and gets a hint instead.
 */
final class StandingPanel {
    private static final String K = BoardContext.K;
    private static final int LINE_GAP = 2;

    private StandingPanel() {}

    /** The title and the reputation bar. Returns the y below them. */
    static int bar(Host host, int x, int y, int w, RankProgress r) {
        y = Ui.text(host, x, y, w, Component.translatable(K + "ladder.title").withStyle(ChatFormatting.BOLD));
        Component reputation = reputationLabel(r);
        host.add(new ProgressBar(host.font(), x, y, w, 11, fraction(r), reputation, reputation));
        return y + 15;
    }

    /**
     * The ladder, the next-step sentence and the confirm button (or, with {@code confirm == null} and the rank not yet held,
     * the hint to confirm it at a board). Returns the y below it.
     */
    static int body(Host host, int x, int y, int w, RankProgress r, @Nullable Runnable confirm) {
        y = ladder(host, x, y, w, r);
        y = Ui.text(host, x, y + 2, w, next(r));
        return confirm(host, x, y + 2, w, r, confirm);
    }

    /** The steps: reputation, service, confirm, commander, then the two reputation breakpoints. Returns the y below them. */
    private static int ladder(Host host, int x, int y, int w, RankProgress r) {
        Component service = r.raidWon() ? Component.translatable(K + "ladder.service.raid")
                : r.serviceMet() ? Component.translatable(K + "ladder.service.kills", r.kills(), r.requiredKills())
                : Component.translatable(K + "ladder.service.open", r.kills(), r.requiredKills());
        y = line(host, x, y, w, r.reputationMet(), Component.translatable(K + "ladder.reputation_step", Ui.whole(r.reputation()), Ui.whole(r.threshold())));
        y = line(host, x, y, w, r.serviceMet(), service);
        y = line(host, x, y, w, r.commander(), Component.translatable(K + "ladder.confirm"));
        y = line(host, x, y, w, r.commander(), Component.translatable(K + "ladder.commander"));
        y = line(host, x, y, w, r.recruitMet(), Component.translatable(K + "ladder.recruit_step", Ui.whole(r.recruitReputation())));
        return line(host, x, y, w, r.convertMet(), Component.translatable(K + "ladder.convert_step", Ui.whole(r.convertReputation())));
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

    private static int confirm(Host host, int x, int y, int w, RankProgress r, @Nullable Runnable confirm) {
        if (r.commander()) {
            return Ui.text(host, x, y, w, Component.translatable(K + "ladder.confirmed"), Theme.POSITIVE);
        }
        if (confirm == null) {
            return Ui.text(host, x, y, w, Component.translatable(K + "ladder.confirm_at_board"), Theme.MUTED);
        }
        return Ui.buttons(host, x, y, w, List.of(new Ui.Btn(Component.translatable(K + "confirm"), r.mayConfirm(), missing(r),
                b -> confirm.run()).variant(SpriteButton.Variant.GREEN)));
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

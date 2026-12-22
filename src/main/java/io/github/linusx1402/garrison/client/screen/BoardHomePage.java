package io.github.linusx1402.garrison.client.screen;

import io.github.linusx1402.garrison.client.screen.widget.MenuCard;
import io.github.linusx1402.garrison.client.screen.widget.ProgressBar;
import io.github.linusx1402.garrison.reputation.RankProgress;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * The hub: the settlement and your standing on the left, one big card per page on the right. A panel too narrow for
 * two columns stacks them (summary first, cards below) and the content scrolls.
 */
final class BoardHomePage {
    private static final String K = BoardContext.K;
    /** Content narrower than this stacks the columns. */
    static final int TWO_COLUMNS_FROM = 280;
    private static final int GAP = 6;
    private static final int CARD_GAP = 3;

    private BoardHomePage() {}

    static ItemStack icon(BoardScreen.Page page) {
        return new ItemStack(switch (page) {
            case STANDING -> Items.GOLDEN_HELMET;
            case GUARDS -> Items.IRON_HELMET;
            case TERRITORIES -> Items.FILLED_MAP;
            case TRUST -> Items.EMERALD;
            case HELP -> Items.BOOK;
            case HOME -> Items.AIR;
        });
    }

    static void build(BoardContext c) {
        Host host = c.host();
        int x = c.x();
        int w = c.w();
        int top = c.top();
        boolean wide = w >= TWO_COLUMNS_FROM;
        int leftW = wide ? c.listW() : w;
        int y = summary(c, x, top, leftW);
        if (wide) {
            cards(c, x + leftW + GAP, top, w - leftW - GAP);
        } else {
            cards(c, x, y + 4, w);
        }
    }

    private static int summary(BoardContext c, int x, int y, int w) {
        Host host = c.host();
        Font font = host.font();
        RankProgress r = c.snap().rank();
        var centre = c.snap().centre();
        y = Ui.text(host, x, y, w, Component.translatable(K + "home.settlement"), Theme.MUTED);
        y = Ui.text(host, x, y, w, Component.translatable(K + "home.where", Component.translatable(K + "kind." + c.snap().kind().getSerializedName()),
                centre.getX(), centre.getY(), centre.getZ()));
        y += 3;
        y = Ui.text(host, x, y, w, Component.translatable(K + "home.reputation"), Theme.MUTED);
        Component numbers = Component.translatable(K + "home.numbers", Ui.number(r.reputation()), Ui.number(r.threshold()));
        host.add(new ProgressBar(font, x, y, w, 12, BoardStandingPage.fraction(r), numbers,
                Component.translatable(K + "reputation", Ui.number(r.reputation()), Ui.number(r.threshold()),
                        Component.translatable(r.reputationMet() ? K + "reached" : K + "not_yet"))));
        y += 16;
        y = Ui.text(host, x, y, w, Component.translatable(K + "home.rank"), Theme.MUTED);
        if (r.commander()) {
            y = Ui.text(host, x, y, w, Component.translatable(K + "rank_commander"), Theme.POSITIVE);
            y = Ui.text(host, x, y, w, Component.translatable(K + "home.commander_note"));
        } else if (r.mayConfirm()) {
            y = Ui.text(host, x, y, w, Component.translatable(K + "rank_ready"), Theme.POSITIVE);
            y = Ui.text(host, x, y, w, Component.translatable(K + "home.ready_note"));
        } else {
            y = Ui.text(host, x, y, w, Component.translatable(K + "rank_none"));
            String missing = !r.reputationMet() && !r.serviceMet() ? "both" : !r.reputationMet() ? "reputation" : "service";
            y = Ui.text(host, x, y, w, Component.translatable(K + "home.missing." + missing));
        }
        return y;
    }

    private static void cards(BoardContext c, int x, int y, int w) {
        Host host = c.host();
        Font font = host.font();
        for (BoardScreen.Page page : BoardScreen.Page.values()) {
            if (page == BoardScreen.Page.HOME) continue;
            Component desc = Component.translatable(K + "menu." + page.key() + ".desc");
            MenuCard card = new MenuCard(font, x, y, w, icon(page), Component.translatable(K + "menu." + page.key()), desc, b -> c.open(page));
            host.add(card);
            y += card.getHeight() + CARD_GAP;
        }
    }
}

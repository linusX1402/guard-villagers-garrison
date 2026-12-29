package io.github.linusx1402.garrison.client.screen;

import io.github.linusx1402.garrison.client.screen.widget.ActivityRow;
import io.github.linusx1402.garrison.client.screen.widget.InsetPanel;
import io.github.linusx1402.garrison.client.screen.widget.InkText;
import io.github.linusx1402.garrison.client.screen.widget.MenuCard;
import io.github.linusx1402.garrison.client.screen.widget.ProgressBar;
import io.github.linusx1402.garrison.reputation.RankProgress;
import net.minecraft.ChatFormatting;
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
    private static final int CARD_GAP = 2;
    private static final int INSET_PAD = 4;
    private static final int HOME_ACTIVITY_ROWS = 3;
    private static final int TITLE_H = 11;
    /** Panel content at least this tall has room for the settlement coordinates. */
    private static final int TALL_PANEL = 200;
    private static final int SEE_ALL_H = 19;

    private BoardHomePage() {}

    static ItemStack icon(BoardScreen.Page page) {
        return new ItemStack(switch (page) {
            case LAND -> Items.GRASS_BLOCK;
            case STANDING -> Items.BANNER.blue();
            case GUARDS -> Items.IRON_HELMET;
            case TERRITORIES -> Items.FILLED_MAP;
            case PLAYERS -> Items.EMERALD;
            case SETTLEMENT -> Items.BELL;
            case HELP -> Items.BOOK;
            case HOME -> Items.AIR;
        });
    }

    static void build(BoardContext c) {
        int x = c.x();
        int w = c.w();
        int top = c.top();
        boolean wide = w >= TWO_COLUMNS_FROM;
        int leftW = wide ? w * 2 / 5 : w;
        int y = summary(c, x, top, leftW);
        if (wide) {
            cards(c, x + leftW + GAP, top, w - leftW - GAP);
            int ay = y + 4;
            // Two rows when the column is short, so "See all" stays in view; three when there is room.
            int room = c.host().contentBottom() - ay - TITLE_H - SEE_ALL_H;
            int rows = Math.max(2, Math.min(HOME_ACTIVITY_ROWS, room / ActivityRow.ROW_PITCH));
            // The empty sentence gets the height those rows would have had (at least two lines), then ends in "…".
            BoardActivity.build(c, x, ay, leftW, rows, true, Math.max(2, (c.host().contentBottom() - ay - TITLE_H) / InkText.LINE));
        } else {
            y = cards(c, x, y + 4, w);
            BoardActivity.build(c, x, y + 4, w, HOME_ACTIVITY_ROWS, true);
        }
    }

    /** The settlement and your standing, in an inset block. Returns the y below it. */
    private static int summary(BoardContext c, int x, int top, int w) {
        Host host = c.host();
        Font font = host.font();
        RankProgress r = c.snap().rank();
        var centre = c.snap().centre();
        InsetPanel panel = host.add(new InsetPanel(x, top, w, 20));
        int ix = x + INSET_PAD;
        int iw = w - 2 * INSET_PAD;
        int y = top + INSET_PAD;
        String kind = c.snap().kind().getSerializedName();
        String name = c.snap().settlement().name();
        if (!name.isEmpty()) y = Ui.text(host, ix, y, iw, Component.literal(name).withStyle(ChatFormatting.BOLD));
        y = Ui.text(host, ix, y, iw, Component.translatable(K + "home.kind." + kind), name.isEmpty() ? Theme.TEXT : Theme.MUTED);
        // The coordinates always show. On a short panel the lowest-priority text makes way instead: the next-step
        // sentence wraps (never cut) and "You are a commander." is dropped (the rank line says it).
        boolean shortPanel = host.contentBottom() - top < TALL_PANEL;
        y = Ui.text(host, ix, y, iw, Component.translatable(K + "home.where", centre.getX(), centre.getY(), centre.getZ()), Theme.MUTED);
        y += 2;
        y = Ui.text(host, ix, y, iw, Component.translatable(K + "home.reputation", Ui.whole(r.reputation()), Ui.whole(r.threshold())));
        host.add(new ProgressBar(font, ix, y, iw, 9, StandingPanel.fraction(r), null,
                Component.translatable(K + "reputation", Ui.number(r.reputation()), Ui.number(r.threshold()),
                        Component.translatable(r.reputationMet() ? K + "reached" : K + "not_yet"))));
        y += 13;
        if (r.commander()) {
            y = Ui.text(host, ix, y, iw, Component.translatable(K + "home.rank", Component.translatable(K + "rank_commander").withColor(Theme.POSITIVE)));
            if (!shortPanel) y = Ui.text(host, ix, y, iw, Component.translatable(K + "home.next.commander"));
        } else if (r.mayConfirm()) {
            y = Ui.text(host, ix, y, iw, Component.translatable(K + "home.rank", Component.translatable(K + "rank_ready").withColor(Theme.POSITIVE)));
            y = Ui.text(host, ix, y, iw, Component.translatable(K + "home.next.ready"), Theme.TEXT, 9);
        } else {
            y = Ui.text(host, ix, y, iw, Component.translatable(K + "home.rank", Component.translatable(K + "rank_none")));
            String missing = !r.reputationMet() && !r.serviceMet() ? "both" : !r.reputationMet() ? "reputation" : "service";
            String more = Ui.whole(Math.ceil(r.threshold() - r.reputation()));
            y = Ui.text(host, ix, y, iw, Component.translatable(K + "home.next." + missing, more), Theme.TEXT, 9);
        }
        y += INSET_PAD - 2;
        panel.fitHeight(y - top);
        return y;
    }

    private static int cards(BoardContext c, int x, int y, int w) {
        Host host = c.host();
        Font font = host.font();
        for (BoardScreen.Page page : BoardScreen.Page.values()) {
            if (page == BoardScreen.Page.HOME || (page == BoardScreen.Page.PLAYERS && !c.hasPlayersPage())) continue;
            Component desc = Component.translatable(K + "menu." + page.key() + ".desc");
            MenuCard card = new MenuCard(font, x, y, w, icon(page), Component.translatable(K + "menu." + page.key()), desc, b -> c.open(page));
            host.add(card);
            y += card.getHeight() + CARD_GAP;
        }
        return y;
    }
}

package io.github.linusx1402.garrison.client.screen;

import io.github.linusx1402.garrison.network.AccessView;
import io.github.linusx1402.garrison.network.BoardAction;
import io.github.linusx1402.garrison.network.BoardSnapshot;
import io.github.linusx1402.garrison.network.NetLimits;
import io.github.linusx1402.garrison.network.TrustEntry;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

/**
 * The Players page: the settlement's whitelist and blacklist (owner edits, whitelisted players read) and "My guards", the
 * viewer's personal trust list. An unowned settlement has no Players page.
 */
final class BoardPlayersPage {
    private static final String K = BoardContext.K;

    enum Tab {
        WHITELIST, BLACKLIST, MINE;

        String key() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    private BoardPlayersPage() {}

    static void build(BoardContext c) {
        Host host = c.host();
        BoardSnapshot s = c.snap();
        AccessView a = s.access();
        boolean owned = a.claim() == io.github.linusx1402.garrison.rules.ClaimState.OWNED;
        int x = c.x();
        int w = c.w();
        int y = c.top();
        if (!owned) {
            c.playersTab = Tab.MINE;
            myGuards(c, y);
            return;
        }
        if (c.playersTab == null) c.playersTab = Tab.WHITELIST;
        y = tabs(c, x, y, w) + 2;
        switch (c.playersTab) {
            case WHITELIST -> list(c, y, false);
            case BLACKLIST -> list(c, y, true);
            case MINE -> myGuards(c, y);
        }
    }

    /** The tab row: three buttons that share a row when they fit, else one each row. Returns the y below. */
    private static int tabs(BoardContext c, int x, int y, int w) {
        Host host = c.host();
        Tab[] all = Tab.values();
        Component[] labels = new Component[all.length];
        int total = 2 * (all.length - 1);
        for (int i = 0; i < all.length; i++) {
            labels[i] = Component.translatable(K + "players.tab." + all[i].key());
            total += Ui.widthFor(host.font(), labels[i]);
        }
        boolean oneRow = total <= w;
        int spare = oneRow ? (w - total) / all.length : 0;
        int bx = x;
        for (int i = 0; i < all.length; i++) {
            Tab tab = all[i];
            int bw = oneRow ? Ui.widthFor(host.font(), labels[i]) + spare : w;
            if (tab == c.playersTab) {
                host.add(Ui.selected(labels[i], bx, y, bw, Ui.BUTTON_H));
            } else {
                host.add(Ui.button(labels[i], bx, y, bw, Ui.BUTTON_H, b -> {
                    c.playersTab = tab;
                    c.listName = "";
                    host.rebuild();
                }));
            }
            if (oneRow) bx += bw + 2;
            else y += Ui.ROW_PITCH;
        }
        return oneRow ? y + Ui.ROW_PITCH : y;
    }

    /** One settlement list. The owner edits it; everybody else who gets it sees it read-only. */
    private static void list(BoardContext c, int top, boolean black) {
        Host host = c.host();
        AccessView a = c.snap().access();
        int cx = c.x();
        int cw = c.w();
        boolean owner = a.viewerIsOwner();
        String k = black ? "blacklist" : "whitelist";
        List<TrustEntry> entries = black ? a.blacklist() : a.whitelist();
        int y = Ui.text(host, cx, top, cw, Component.translatable(K + "players." + k + ".header", entries.size(), NetLimits.TRUSTED_PLAYERS)
                .withStyle(ChatFormatting.BOLD));
        y = Ui.text(host, cx, y, cw, Component.translatable(K + "players." + k + ".what", NetLimits.TRUSTED_PLAYERS));
        if (!owner) {
            y = Ui.text(host, cx, y, cw, Component.translatable(K + (a.viewerManages() ? "players.read_only" : "players.no_view")), Theme.MUTED);
        }
        y += 2;
        TrustListPanel.Spec spec = new TrustListPanel.Spec(entries, a.addable(), owner, false, null,
                Component.translatable(K + "players.name_hint"), c.listName, v -> c.listName = v,
                n -> c.act(new BoardAction.ListAdd(n, black)), id -> c.act(new BoardAction.ListRemove(id, black)), K + "players.remove");
        TrustListPanel.build(host, cx, y, cw, spec, a.viewerManages() ? Component.translatable(K + "players." + k + ".none") : null, null);
    }

    /** The viewer's personal trust list: trusted players may command all of the viewer's personal guards. */
    private static void myGuards(BoardContext c, int top) {
        Host host = c.host();
        BoardSnapshot s = c.snap();
        int cx = c.x();
        int cw = c.w();
        boolean commander = s.rank().commander();
        int y = Ui.text(host, cx, top, cw, Component.translatable(K + "trust_header", s.trusted().size(), NetLimits.TRUSTED_PLAYERS)
                .withStyle(ChatFormatting.BOLD));
        y = Ui.text(host, cx, y, cw, Component.translatable(K + "trust_what", NetLimits.TRUSTED_PLAYERS));
        y += 2;
        TrustListPanel.Spec spec = new TrustListPanel.Spec(s.trusted(), s.access().personalAddable(), commander, true,
                Component.translatable(K + "trust_need_rank"), Component.translatable(K + "trust_hint"), c.trustName, v -> c.trustName = v,
                n -> c.act(new BoardAction.AddTrust(n)), id -> c.act(new BoardAction.RemoveTrust(id)), K + "trust_remove");
        TrustListPanel.build(host, cx, y, cw, spec, Component.translatable(K + "trust_none"),
                Component.translatable(commander ? K + "trust_none_how" : K + "trust_none_rank"));
    }
}

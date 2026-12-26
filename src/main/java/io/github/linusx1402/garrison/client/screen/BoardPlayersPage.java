package io.github.linusx1402.garrison.client.screen;

import io.github.linusx1402.garrison.client.screen.widget.FocusEditBox;
import io.github.linusx1402.garrison.client.screen.widget.IconButton;
import io.github.linusx1402.garrison.client.screen.widget.PlayerRow;
import io.github.linusx1402.garrison.client.screen.widget.SpriteButton;
import io.github.linusx1402.garrison.model.Limits;
import io.github.linusx1402.garrison.network.AccessView;
import io.github.linusx1402.garrison.network.BoardAction;
import io.github.linusx1402.garrison.network.BoardSnapshot;
import io.github.linusx1402.garrison.network.NetLimits;
import io.github.linusx1402.garrison.network.TrustEntry;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;

/**
 * The Players page: the settlement's whitelist and blacklist (owner edits, whitelisted players read) and "My guards", the
 * viewer's personal trust list. An unowned settlement has no lists, so it shows only "My guards" and a hint to claim.
 */
final class BoardPlayersPage {
    private static final String K = BoardContext.K;
    private static final int TRASH = 14;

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
            y = Ui.text(host, x, y, w, Component.translatable(K + "players.unowned"), Theme.MUTED);
            y += 2;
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
        if (owner) y = addRow(c, y, black, a);
        if (entries.isEmpty()) {
            if (a.viewerManages()) Ui.text(host, cx, y, cw, Component.translatable(K + "players." + k + ".none"), Theme.MUTED);
            return;
        }
        for (TrustEntry t : entries) {
            Component name = t.name().isEmpty() ? Component.translatable(K + "unknown") : Component.literal(t.name());
            PlayerRow row = new PlayerRow(host.font(), cx, y, cw, name, owner ? TRASH + 6 : 0);
            row.setTooltip(Tooltip.create(name));
            host.add(row);
            if (owner) {
                IconButton trash = new IconButton(IconButton.Kind.TRASH, cx + cw - TRASH - 3, y + (PlayerRow.HEIGHT - TRASH) / 2, TRASH,
                        Component.translatable(K + "players.remove", name), b -> c.act(new BoardAction.ListRemove(t.player(), black)));
                trash.setTooltip(Tooltip.create(Component.translatable(K + "players.remove", name)));
                host.add(trash);
            }
            y += PlayerRow.HEIGHT + 2;
        }
    }

    /** Owner only: clickable names of players online, then a typed name and Add. Returns the y below. */
    private static int addRow(BoardContext c, int y, boolean black, AccessView a) {
        Host host = c.host();
        int cx = c.x();
        int cw = c.w();
        int addW = Math.max(40, host.font().width(Component.translatable(K + "trust_add")) + 14);
        FocusEditBox box = new FocusEditBox(host.font(), cx, y, cw - addW - 3, Ui.BUTTON_H, Component.translatable(K + "trust_field"));
        box.setMaxLength(Limits.NAME_LENGTH);
        box.setHint(Component.translatable(K + "players.name_hint"));
        box.setValue(c.listName);
        host.add(box);
        SpriteButton add = new SpriteButton(host.font(), cx + cw - addW, y, addW, Ui.BUTTON_H, Component.translatable(K + "trust_add"),
                SpriteButton.Variant.GREEN, b -> {
                    c.act(new BoardAction.ListAdd(Limits.clampName(c.listName), black));
                    c.listName = "";
                });
        add.active = !c.listName.isBlank();
        add.whyNot(add.active ? null : Component.translatable(K + "players.type_name"));
        box.setResponder(v -> {
            c.listName = v;
            add.active = !v.isBlank();
            add.whyNot(add.active ? null : Component.translatable(K + "players.type_name"));
        });
        host.add(add);
        host.keepTogether(box, add);
        y += Ui.ROW_PITCH;
        List<String> online = new ArrayList<>();
        for (String n : a.addable()) {
            boolean listed = (black ? a.blacklist() : a.whitelist()).stream().anyMatch(t -> t.name().equalsIgnoreCase(n));
            if (!listed) online.add(n);
        }
        if (online.isEmpty()) return Ui.text(host, cx, y, cw, Component.translatable(K + "players.online_none"), Theme.MUTED) + 2;
        y = Ui.text(host, cx, y, cw, Component.translatable(K + "players.online"), Theme.MUTED);
        int bx = cx;
        for (String n : online) {
            int bw = Math.min(cw, Ui.widthFor(host.font(), Component.literal(n)));
            if (bx > cx && bx + bw > cx + cw) {
                bx = cx;
                y += Ui.ROW_PITCH;
            }
            SpriteButton b = new SpriteButton(host.font(), bx, y, bw, Ui.BUTTON_H, Component.literal(n),
                    SpriteButton.Variant.NORMAL, x -> c.act(new BoardAction.ListAdd(n, black)));
            if (bw < Ui.widthFor(host.font(), Component.literal(n))) b.setTooltip(Tooltip.create(Component.literal(n)));
            host.add(b);
            bx += bw + 2;
        }
        return y + Ui.ROW_PITCH + 2;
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
        int addW = Math.max(40, host.font().width(Component.translatable(K + "trust_add")) + 14);
        FocusEditBox box = new FocusEditBox(host.font(), cx, y, cw - addW - 3, Ui.BUTTON_H, Component.translatable(K + "trust_field"));
        box.setMaxLength(Limits.NAME_LENGTH);
        box.setHint(Component.translatable(K + "trust_hint"));
        box.setValue(c.trustName);
        box.setEditable(commander);
        host.add(box);
        SpriteButton add = new SpriteButton(host.font(), cx + cw - addW, y, addW, Ui.BUTTON_H, Component.translatable(K + "trust_add"),
                SpriteButton.Variant.GREEN, b -> {
                    c.act(new BoardAction.AddTrust(Limits.clampName(c.trustName)));
                    c.trustName = "";
                });
        // Nothing to add while the field is empty; typing wakes the button up without a rebuild.
        add.active = commander && !c.trustName.isBlank();
        box.setResponder(v -> {
            c.trustName = v;
            add.active = commander && !v.isBlank();
        });
        if (!commander) add.whyNot(Component.translatable(K + "trust_need_rank"));
        host.add(add);
        y += Ui.ROW_PITCH + 4;
        if (s.trusted().isEmpty()) {
            y = Ui.text(host, cx, y, cw, Component.translatable(K + "trust_none").withStyle(ChatFormatting.BOLD));
            Ui.text(host, cx, y, cw, Component.translatable(commander ? K + "trust_none_how" : K + "trust_none_rank"), Theme.MUTED);
            return;
        }
        for (TrustEntry t : s.trusted()) {
            Component name = t.name().isEmpty() ? Component.translatable(K + "unknown") : Component.literal(t.name());
            PlayerRow row = new PlayerRow(host.font(), cx, y, cw, name, TRASH + 6);
            row.setTooltip(Tooltip.create(name));
            host.add(row);
            IconButton trash = new IconButton(IconButton.Kind.TRASH, cx + cw - TRASH - 3, y + (PlayerRow.HEIGHT - TRASH) / 2, TRASH,
                    Component.translatable(K + "trust_remove", name), b -> c.act(new BoardAction.RemoveTrust(t.player())));
            trash.setTooltip(Tooltip.create(Component.translatable(K + "trust_remove", name)));
            host.add(trash);
            y += PlayerRow.HEIGHT + 2;
        }
    }
}

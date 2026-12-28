package io.github.linusx1402.garrison.client.screen;

import io.github.linusx1402.garrison.client.screen.widget.FocusEditBox;
import io.github.linusx1402.garrison.client.screen.widget.IconButton;
import io.github.linusx1402.garrison.client.screen.widget.PlayerRow;
import io.github.linusx1402.garrison.client.screen.widget.SpriteButton;
import io.github.linusx1402.garrison.model.Limits;
import io.github.linusx1402.garrison.network.TrustEntry;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;

/**
 * The one player list of the mod: a typed name with Add, the players online now as buttons, then the entries with a
 * trash button. The settlement whitelist, the blacklist and a player's personal trust list all use it; the server
 * decides everything, this only shows what it was sent.
 */
final class TrustListPanel {
    private static final int TRASH = 14;
    private static final String K = BoardContext.K;

    /**
     * What one list shows.
     *
     * @param entries      who is on the list now
     * @param online       names offered as buttons (the server's choice; names already listed are dropped here too)
     * @param editable     the viewer may add and remove
     * @param lockedRow    when not editable: still show the add row, disabled with {@code why}
     * @param why          the reason shown on the disabled row, null when none
     * @param nameHint     the hint of the empty name field
     * @param typed        the name typed so far (kept by the caller across rebuilds)
     * @param onType       the caller keeps the typed name
     * @param add          adds a name (typed or clicked)
     * @param remove       removes a player
     * @param removeKey    lang key of the trash button's label, one argument: the name
     */
    record Spec(List<TrustEntry> entries, List<String> online, boolean editable, boolean lockedRow, Component why, Component nameHint,
                String typed, Consumer<String> onType, Consumer<String> add, Consumer<UUID> remove, String removeKey) {}

    private TrustListPanel() {}

    /** Add row, online names and entries. Returns the y below. {@code empty} is shown in place of the entries (null: nothing). */
    static int build(Host host, int cx, int y, int cw, Spec s, Component empty, Component emptyHow) {
        if (s.editable() || s.lockedRow()) y = addRow(host, cx, y, cw, s);
        if (s.entries().isEmpty()) {
            if (empty == null) return y;
            if (emptyHow == null) return Ui.text(host, cx, y, cw, empty, Theme.MUTED);
            y = Ui.text(host, cx, y, cw, empty.copy().withStyle(net.minecraft.ChatFormatting.BOLD));
            return Ui.text(host, cx, y, cw, emptyHow, Theme.MUTED);
        }
        for (TrustEntry t : s.entries()) {
            Component name = t.name().isEmpty() ? Component.translatable(K + "unknown") : Component.literal(t.name());
            PlayerRow row = new PlayerRow(host.font(), cx, y, cw, name, s.editable() ? TRASH + 6 : 0);
            row.setTooltip(Tooltip.create(name));
            host.add(row);
            if (s.editable()) {
                Component label = Component.translatable(s.removeKey(), name);
                IconButton trash = new IconButton(IconButton.Kind.TRASH, cx + cw - TRASH - 3, y + (PlayerRow.HEIGHT - TRASH) / 2, TRASH,
                        label, b -> s.remove().accept(t.player()));
                trash.setTooltip(Tooltip.create(label));
                host.add(trash);
            }
            y += PlayerRow.HEIGHT + 2;
        }
        return y;
    }

    private static int addRow(Host host, int cx, int y, int cw, Spec s) {
        boolean on = s.editable();
        int addW = Math.max(40, host.font().width(Component.translatable(K + "trust_add")) + 14);
        FocusEditBox box = new FocusEditBox(host.font(), cx, y, cw - addW - 3, Ui.BUTTON_H, Component.translatable(K + "trust_field"));
        box.setMaxLength(Limits.NAME_LENGTH);
        box.setHint(s.nameHint());
        box.setValue(s.typed());
        box.setEditable(on);
        host.add(box);
        String[] typed = {s.typed()};
        SpriteButton add = new SpriteButton(host.font(), cx + cw - addW, y, addW, Ui.BUTTON_H, Component.translatable(K + "trust_add"),
                SpriteButton.Variant.GREEN, b -> {
                    s.add().accept(Limits.clampName(typed[0]));
                    typed[0] = "";
                    s.onType().accept("");
                });
        // Nothing to add while the field is empty; typing wakes the button up without a rebuild.
        Runnable state = () -> {
            add.active = on && !typed[0].isBlank();
            add.whyNot(!on ? s.why() : add.active ? null : Component.translatable(K + "players.type_name"));
        };
        state.run();
        box.setResponder(v -> {
            typed[0] = v;
            s.onType().accept(v);
            state.run();
        });
        host.add(add);
        host.keepTogether(box, add);
        y += Ui.ROW_PITCH;
        if (!on) return y + 2;
        List<String> online = new ArrayList<>();
        for (String n : s.online()) {
            if (s.entries().stream().noneMatch(t -> t.name().equalsIgnoreCase(n))) online.add(n);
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
                    SpriteButton.Variant.NORMAL, x -> s.add().accept(n));
            if (bw < Ui.widthFor(host.font(), Component.literal(n))) b.setTooltip(Tooltip.create(Component.literal(n)));
            host.add(b);
            bx += bw + 2;
        }
        return y + Ui.ROW_PITCH + 2;
    }
}

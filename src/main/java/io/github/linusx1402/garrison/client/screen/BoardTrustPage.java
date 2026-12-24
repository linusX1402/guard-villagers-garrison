package io.github.linusx1402.garrison.client.screen;

import io.github.linusx1402.garrison.client.screen.widget.IconButton;
import io.github.linusx1402.garrison.client.screen.widget.PlayerRow;
import io.github.linusx1402.garrison.client.screen.widget.SpriteButton;
import io.github.linusx1402.garrison.model.Limits;
import io.github.linusx1402.garrison.network.BoardAction;
import io.github.linusx1402.garrison.network.BoardSnapshot;
import io.github.linusx1402.garrison.network.NetLimits;
import io.github.linusx1402.garrison.network.TrustEntry;
import net.minecraft.ChatFormatting;
import io.github.linusx1402.garrison.client.screen.widget.FocusEditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;

/** The trusted players of the commander. */
final class BoardTrustPage {
    private static final String K = BoardContext.K;
    private static final int TRASH = 14;

    private BoardTrustPage() {}

    static void build(BoardContext c) {
        Host host = c.host();
        BoardSnapshot s = c.snap();
        int cx = c.x();
        int cw = c.w();
        boolean commander = s.rank().commander();
        int y = Ui.text(host, cx, c.top(), c.w(), Component.translatable(K + "trust_header", s.trusted().size(), NetLimits.TRUSTED_PLAYERS)
                .withStyle(ChatFormatting.BOLD));
        y = Ui.text(host, cx, y, c.w(), Component.translatable(K + "trust_what", NetLimits.TRUSTED_PLAYERS));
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
            y = Ui.text(host, cx, y, c.w(), Component.translatable(K + "trust_none").withStyle(ChatFormatting.BOLD));
            Ui.text(host, cx, y, c.w(), Component.translatable(commander ? K + "trust_none_how" : K + "trust_none_rank"), Theme.MUTED);
            return;
        }
        for (TrustEntry t : s.trusted()) {
            Component name = t.name().isEmpty() ? Component.translatable(K + "unknown") : Component.literal(t.name());
            host.add(new PlayerRow(host.font(), cx, y, cw, name, TRASH + 6));
            IconButton trash = new IconButton(IconButton.Kind.TRASH, cx + cw - TRASH - 3, y + (PlayerRow.HEIGHT - TRASH) / 2, TRASH,
                    Component.translatable(K + "trust_remove", name), b -> c.act(new BoardAction.RemoveTrust(t.player())));
            trash.setTooltip(Tooltip.create(Component.translatable(K + "trust_remove", name)));
            host.add(trash);
            y += PlayerRow.HEIGHT + 2;
        }
    }
}

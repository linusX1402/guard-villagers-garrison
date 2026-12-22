package io.github.linusx1402.garrison.client.screen;

import io.github.linusx1402.garrison.model.Limits;
import io.github.linusx1402.garrison.network.BoardAction;
import io.github.linusx1402.garrison.network.BoardSnapshot;
import io.github.linusx1402.garrison.network.NetLimits;
import io.github.linusx1402.garrison.network.TrustEntry;
import java.util.List;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

/** The trusted players of the commander. */
final class BoardTrustPage {
    private static final String K = BoardContext.K;

    private BoardTrustPage() {}

    static void build(BoardContext c) {
        Host host = c.host();
        BoardSnapshot s = c.snap();
        int cx = c.x();
        int cw = c.w();
        boolean commander = s.rank().commander();
        int y = Ui.text(host, cx, c.top(), cw, Component.translatable(K + "trust_header", s.trusted().size(), NetLimits.TRUSTED_PLAYERS));
        y = Ui.text(host, cx, y, cw, Component.translatable(K + "trust_what"));
        EditBox box = new EditBox(host.font(), cx, y, cw, Ui.BUTTON_H, Component.translatable(K + "trust_field"));
        box.setMaxLength(Limits.NAME_LENGTH);
        box.setHint(Component.translatable(K + "trust_hint"));
        box.setValue(c.trustName);
        box.setResponder(v -> c.trustName = v);
        box.setEditable(commander);
        host.add(box);
        y = Ui.buttons(host, cx, y + Ui.ROW_PITCH, cw, List.of(new Ui.Btn(Component.translatable(K + "trust_add"), commander,
                Component.translatable(K + "need_rank"), b -> {
                    c.act(new BoardAction.AddTrust(Limits.clampName(c.trustName)));
                    c.trustName = "";
                })));
        if (s.trusted().isEmpty()) {
            Ui.text(host, cx, y, cw, Component.translatable(K + "trust_none"));
            return;
        }
        for (TrustEntry t : s.trusted()) {
            Component name = t.name().isEmpty() ? Component.translatable(K + "unknown") : Component.literal(t.name());
            var text = new net.minecraft.client.gui.components.MultiLineTextWidget(cx, y + 3, name, host.font()).setMaxWidth(cw - 18);
            host.add(text);
            Button b = Button.builder(Component.literal("x"), x2 -> c.act(new BoardAction.RemoveTrust(t.player()))).bounds(cx + cw - 14, y, 14, 14)
                    .createNarration(n -> Component.translatable(K + "trust_remove_narration", name)).build();
            b.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable(K + "trust_remove_narration", name)));
            host.add(b);
            y += Math.max(14, text.getHeight() + 3) + 3;
        }
    }
}

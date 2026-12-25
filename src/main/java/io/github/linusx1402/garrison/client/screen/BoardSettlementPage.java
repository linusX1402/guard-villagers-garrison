package io.github.linusx1402.garrison.client.screen;

import io.github.linusx1402.garrison.client.BoardGuardSections;
import io.github.linusx1402.garrison.model.Limits;
import io.github.linusx1402.garrison.network.BoardAction;
import io.github.linusx1402.garrison.network.BoardSnapshot;
import io.github.linusx1402.garrison.network.SettlementInfo;
import io.github.linusx1402.garrison.client.screen.widget.SpriteButton;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import io.github.linusx1402.garrison.client.screen.widget.FocusEditBox;
import net.minecraft.network.chat.Component;
import io.github.linusx1402.garrison.client.screen.widget.InsetPanel;
import io.github.linusx1402.garrison.network.MembersInfo;
import io.github.linusx1402.garrison.rules.SettlementCaps;

/**
 * The settlement itself: its name and where the name comes from, kind, centre and shape reach, and a Rename control
 * for rank holders, and the Dissolve button with its confirmation.
 */
final class BoardSettlementPage {
    private static final String K = BoardContext.K;
    private static final int INSET_PAD = 4;

    private BoardSettlementPage() {}

    static void build(BoardContext c) {
        Host host = c.host();
        BoardSnapshot s = c.snap();
        SettlementInfo info = s.settlement();
        int x = c.x();
        int w = c.w();
        int y = c.top();
        y = Ui.text(host, x, y, w, Component.literal(info.name()).withStyle(ChatFormatting.BOLD));
        y = Ui.text(host, x, y, w, Component.translatable(K + "settlement.source." + info.nameSource().getSerializedName()), Theme.MUTED);
        y += 2;
        y = Ui.text(host, x, y, w, Component.translatable(K + "settlement.kind",
                Component.translatable(K + "home.kind." + s.kind().getSerializedName())));
        var centre = s.centre();
        y = Ui.text(host, x, y, w, Component.translatable(K + "settlement.centre", centre.getX(), centre.getY(), centre.getZ()));
        y = Ui.text(host, x, y, w, Component.translatable(K + "settlement.reach", info.shapeReach()));
        y = garrison(c, x, y + 2, w);
        y += 4;

        // Rename: labelled field and button on one row, as for territories. Blank goes back to the automatic name.
        boolean mayRename = s.rank().commander();
        // The field starts with the shown name, generated or custom. Clearing it asks for the automatic name.
        boolean shownCustom = info.nameSource() == io.github.linusx1402.garrison.model.NameSource.CUSTOM;
        // Refill after the shown name changes (a rename) unless the player is typing something else.
        if (c.settlementName == null || (!info.name().equals(c.shownSettlementName)
                && (c.settlementName.isBlank() || c.settlementName.equals(c.shownSettlementName)))) {
            c.settlementName = info.name();
        }
        c.shownSettlementName = info.name();
        y = Ui.text(host, x, y, w, Component.translatable(K + "settlement.rename_label"));
        Component renameLabel = Component.translatable(K + "rename");
        int renameW = Ui.widthFor(host.font(), renameLabel);
        FocusEditBox field = new FocusEditBox(host.font(), x, y, w - renameW - 3, Ui.BUTTON_H, Component.translatable(K + "settlement.rename_field"));
        field.setMaxLength(Limits.NAME_LENGTH);
        field.setHint(Component.translatable(K + "settlement.rename_hint"));
        field.setValue(c.settlementName);
        field.setEditable(mayRename);
        host.add(field);
        SpriteButton rename = new SpriteButton(host.font(), x + w - renameW, y, renameW, Ui.BUTTON_H, renameLabel,
                b -> c.act(new BoardAction.RenameSettlement(Limits.clampName(c.settlementName))));
        // Sending a generated name back unchanged would turn it into a custom one, so that is not an action.
        Runnable refresh = () -> {
            boolean unchanged = BoardGuardSections.renameIsNoChange(c.settlementName, info.name(), shownCustom);
            rename.active = mayRename && !unchanged;
            rename.whyNot(!mayRename ? Component.translatable(K + "need_rank")
                    : unchanged ? Component.translatable(K + "settlement.rename_unchanged") : null);
        };
        refresh.run();
        field.setResponder(v -> {
            c.settlementName = v;
            refresh.run();
        });
        host.add(rename);
        host.keepTogether(field, rename);
        y += Ui.ROW_PITCH;
        y = Ui.text(host, x, y, w, Component.translatable(K + "settlement.rename_desc"), Theme.MUTED);

        // Dissolve: rank holders only, with a confirmation that says what is lost. Any rank holder may (DECISIONS.md).
        y += 8;
        y = Ui.text(host, x, y, w, Component.translatable(K + "settlement.dissolve_header").withStyle(ChatFormatting.BOLD));
        if (c.confirmDissolve) {
            y = Ui.text(host, x, y, w, Component.translatable(K + "settlement.dissolve_warning", info.name(), s.territories().size()), Theme.WARNING);
            y += 2;
        }
        List<Ui.Btn> buttons = new ArrayList<>();
        buttons.add(new Ui.Btn(Component.translatable(c.confirmDissolve ? K + "settlement.dissolve_confirm" : K + "settlement.dissolve"),
                mayRename, Component.translatable(K + "need_rank"), b -> {
                    if (c.confirmDissolve) {
                        c.confirmDissolve = false;
                        c.act(new BoardAction.DissolveSettlement(s.settlementId()));
                    } else {
                        c.confirmDissolve = true;
                        host.rebuild();
                    }
                }).variant(SpriteButton.Variant.RED));
        if (c.confirmDissolve) {
            buttons.add(new Ui.Btn(Component.translatable(K + "cancel"), b -> {
                c.confirmDissolve = false;
                host.rebuild();
            }).variant(SpriteButton.Variant.GREY));
        }
        y = Ui.buttons(host, x, y, w, buttons);
        Ui.text(host, x, y + 1, w, Component.translatable(K + "settlement.dissolve_desc"), Theme.MUTED);
    }

    /**
     * The Garrison card: guards against the settlement cap, the viewer's personal guards against their cap, and a line for
     * the upgrades that come later. Numbers go in red when over the cap and are never cut; every line wraps. Returns the y below.
     */
    static int garrison(BoardContext c, int x, int top, int w) {
        Host host = c.host();
        MembersInfo m = c.snap().members();
        int ix = x + INSET_PAD;
        int iw = w - 2 * INSET_PAD;
        InsetPanel panel = host.add(new InsetPanel(x, top, w, 20));
        int y = top + INSET_PAD;
        y = Ui.text(host, ix, y, iw, Component.translatable(K + "garrison_card.title").withStyle(ChatFormatting.BOLD));
        boolean over = SettlementCaps.over(m.members(), m.cap());
        y = Ui.text(host, ix, y, iw, Component.translatable(K + "garrison_card.members", number(m.members(), over), number(m.cap(), false)));
        if (over) y = Ui.text(host, ix, y, iw, Component.translatable(K + "garrison_card.over", m.cap()), Theme.NEGATIVE);
        else if (m.cap() > 0 && m.members() == m.cap()) y = Ui.text(host, ix, y, iw, Component.translatable(K + "garrison_card.full"), Theme.MUTED);
        boolean personalOver = m.personal().count() > m.personal().cap();
        y = Ui.text(host, ix, y, iw, Component.translatable(K + "garrison_card.personal", number(m.personal().count(), personalOver),
                number(m.personal().cap(), false)));
        y = Ui.text(host, ix, y, iw, Component.translatable(K + "garrison_card.upgrades"), Theme.MUTED);
        y += INSET_PAD - 2;
        panel.fitHeight(y - top);
        return y;
    }

    private static Component number(int value, boolean red) {
        var text = Component.literal(String.valueOf(value));
        return red ? text.withColor(Theme.NEGATIVE) : text;
    }
}

package io.github.linusx1402.garrison.client.screen;

import io.github.linusx1402.garrison.client.BoardGuardSections;
import io.github.linusx1402.garrison.model.Limits;
import io.github.linusx1402.garrison.network.AccessView;
import io.github.linusx1402.garrison.network.TrustEntry;
import io.github.linusx1402.garrison.rules.ClaimState;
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
        var land = s.land();
        y = Ui.text(host, x, y, w, Component.translatable(K + "settlement.land_line",
                Component.translatable(K + "settlement.level." + land.level().key()), land.chunks().size(), land.maxChunks()));
        y = Ui.buttons(host, x, y, w, java.util.List.of(new Ui.Btn(Component.translatable(K + "settlement.open_land"), b -> c.open(BoardScreen.Page.LAND))));
        AccessView a = s.access();
        boolean owned = a.claim() == ClaimState.OWNED;
        y = Ui.text(host, x, y, w, owned
                ? Component.translatable(K + "settlement.owner", a.ownerName().isEmpty() ? Component.translatable(K + "unknown") : Component.literal(a.ownerName()))
                : Component.translatable(K + "settlement.owner_none"));
        y = garrison(c, x, y + 2, w);
        y += 4;
        y = access(c, x, y, w);

        // Rename: labelled field and button on one row, as for territories. Blank goes back to the automatic name.
        // The server decides who may: the owner, or an operator for a settlement without an owner.
        boolean mayRename = a.mayRename();
        boolean mayDissolve = a.mayDissolve();
        Component noRename = Component.translatable(K + (owned ? "settlement.only_owner" : "settlement.only_operator"));
        Component noDissolve = Component.translatable(K + "settlement.no_dissolve." + a.dissolve().name().toLowerCase(java.util.Locale.ROOT));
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
            rename.whyNot(!mayRename ? noRename
                    : unchanged ? Component.translatable(K + "settlement.rename_unchanged") : null);
        };
        refresh.run();
        field.setResponder(v -> {
            c.settlementName = v;
            refresh.run();
        });
        host.add(rename);
        y += Ui.ROW_PITCH;
        y = Ui.text(host, x, y, w, Component.translatable(K + "settlement.rename_desc"), Theme.MUTED);
        // Dissolve: same rule as rename, with a confirmation that says what is lost. Abandon sits next to it (owner only).
        y += 8;
        y = Ui.text(host, x, y, w, Component.translatable(K + "settlement.dissolve_header").withStyle(ChatFormatting.BOLD));
        if (c.confirmDissolve) {
            y = Ui.text(host, x, y, w, Component.translatable(K + "settlement.dissolve_warning", info.name(), s.territories().size()), Theme.WARNING);
            y += 2;
        }
        if (c.confirmAbandon) {
            y = Ui.text(host, x, y, w, Component.translatable(K + (a.whitelist().isEmpty() ? "settlement.abandon_warning_open" : "settlement.abandon_warning_list"),
                    info.name()), Theme.WARNING);
            y += 2;
        }
        List<Ui.Btn> buttons = new ArrayList<>();
        if (!c.confirmAbandon) {
            buttons.add(new Ui.Btn(Component.translatable(c.confirmDissolve ? K + "settlement.dissolve_confirm" : K + "settlement.dissolve"),
                    mayDissolve, noDissolve, b -> {
                        if (c.confirmDissolve) {
                            c.confirmDissolve = false;
                            c.act(new BoardAction.DissolveSettlement(s.settlementId()));
                        } else {
                            c.confirmDissolve = true;
                            host.rebuild();
                        }
                    }).variant(SpriteButton.Variant.RED));
        }
        if (!c.confirmDissolve) {
            buttons.add(new Ui.Btn(Component.translatable(c.confirmAbandon ? K + "settlement.abandon_confirm" : K + "settlement.abandon"),
                    a.viewerIsOwner(), Component.translatable(K + "settlement.only_owner"), b -> {
                        if (c.confirmAbandon) {
                            c.confirmAbandon = false;
                            c.act(new BoardAction.Abandon());
                        } else {
                            c.confirmAbandon = true;
                            host.rebuild();
                        }
                    }).variant(SpriteButton.Variant.RED));
        }
        if (c.confirmDissolve || c.confirmAbandon) {
            buttons.add(new Ui.Btn(Component.translatable(K + "cancel"), b -> {
                c.confirmDissolve = false;
                c.confirmAbandon = false;
                host.rebuild();
            }).variant(SpriteButton.Variant.GREY));
        }
        y = Ui.buttons(host, x, y, w, buttons);
        y = Ui.text(host, x, y + 1, w, Component.translatable(K + "settlement.dissolve_desc"), Theme.MUTED);
        Ui.text(host, x, y + 1, w, Component.translatable(K + "settlement.abandon_desc"), Theme.MUTED);
    }

    /**
     * Ownership: Claim with its price for a settlement without an owner; Transfer with an inline confirm for the owner;
     * a short note for everybody else. Returns the y below.
     */
    private static int access(BoardContext c, int x, int y, int w) {
        Host host = c.host();
        AccessView a = c.snap().access();
        if (a.claim() != ClaimState.OWNED) {
            y = Ui.text(host, x, y, w, Component.translatable(K + "settlement.claim_header").withStyle(ChatFormatting.BOLD));
            Component why = switch (a.claim()) {
                case NO_RANK -> Component.translatable(K + "settlement.claim_no_rank");
                case LIMIT -> Component.translatable(K + "settlement.claim_limit");
                case NO_EMERALDS -> Component.translatable(K + "settlement.claim_no_emeralds", a.price());
                case WHITELIST_ONLY -> Component.translatable(K + "settlement.claim_whitelist_only");
                default -> null;
            };
            Component label = a.price() > 0 ? Component.translatable(K + "settlement.claim_priced", a.price()) : Component.translatable(K + "settlement.claim");
            y = Ui.buttons(host, x, y, w, List.of(new Ui.Btn(label, a.claim() == ClaimState.OK, why, b -> c.act(new BoardAction.Claim()))
                    .variant(SpriteButton.Variant.GREEN)));
            y = Ui.text(host, x, y + 1, w, Component.translatable(K + "settlement.claim_desc"), Theme.MUTED);
            return y + 4;
        }
        if (!a.viewerIsOwner()) {
            y = Ui.text(host, x, y, w, Component.translatable(K + (a.viewerManages() ? "settlement.you_whitelisted" : "settlement.you_visitor")), Theme.MUTED);
            return y + 4;
        }
        y = Ui.text(host, x, y, w, Component.translatable(K + "settlement.transfer_header").withStyle(ChatFormatting.BOLD));
        List<TrustEntry> targets = a.transferTargets();
        TrustEntry pick = null;
        for (TrustEntry t : targets) if (t.player().equals(c.transferPick)) pick = t;
        if (pick == null) c.transferPick = null;
        if (targets.isEmpty()) c.transferOpen = false;
        Component noTargets = Component.translatable(K + (a.whitelist().isEmpty() ? "settlement.transfer_no_whitelist" : "settlement.transfer_none_eligible"));
        if (pick != null) {
            String name = pick.name().isEmpty() ? Component.translatable(K + "unknown").getString() : pick.name();
            y = Ui.text(host, x, y, w, Component.translatable(K + "settlement.transfer_warning", name), Theme.WARNING);
            TrustEntry chosen = pick;
            y = Ui.buttons(host, x, y + 2, w, List.of(
                    new Ui.Btn(Component.translatable(K + "settlement.transfer_confirm"), b -> {
                        c.transferPick = null;
                        c.transferOpen = false;
                        c.act(new BoardAction.Transfer(chosen.player()));
                    }).variant(SpriteButton.Variant.RED),
                    new Ui.Btn(Component.translatable(K + "cancel"), b -> {
                        c.transferPick = null;
                        host.rebuild();
                    }).variant(SpriteButton.Variant.GREY)));
            return y + 4;
        }
        y = Ui.buttons(host, x, y, w, List.of(new Ui.Btn(Component.translatable(c.transferOpen ? K + "cancel" : K + "settlement.transfer"),
                !targets.isEmpty() || c.transferOpen, noTargets, b -> {
                    c.transferOpen = !c.transferOpen;
                    host.rebuild();
                })));
        if (c.transferOpen) {
            y = Ui.text(host, x, y, w, Component.translatable(K + "settlement.transfer_pick"), Theme.MUTED);
            for (TrustEntry t : targets) {
                Component n = t.name().isEmpty() ? Component.translatable(K + "unknown") : Component.literal(t.name());
                SpriteButton b = new SpriteButton(host.font(), x, y, w, Ui.BUTTON_H, n, bb -> {
                    c.transferPick = t.player();
                    host.rebuild();
                });
                if (host.font().width(n) + 16 > w) b.setTooltip(net.minecraft.client.gui.components.Tooltip.create(n));
                host.add(b);
                y += Ui.ROW_PITCH;
            }
        } else if (targets.isEmpty()) {
            y = Ui.text(host, x, y, w, noTargets, Theme.MUTED);
        } else {
            y = Ui.text(host, x, y, w, Component.translatable(K + "settlement.transfer_desc"), Theme.MUTED);
        }
        return y + 4;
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

package io.github.linusx1402.garrison.client.screen;

import io.github.linusx1402.garrison.client.screen.LandPageRules.UpgradeBlock;
import io.github.linusx1402.garrison.client.screen.map.LandMapWidget;
import io.github.linusx1402.garrison.client.screen.map.LandSelection;
import io.github.linusx1402.garrison.client.screen.widget.CostRow;
import io.github.linusx1402.garrison.client.screen.widget.InkText;
import io.github.linusx1402.garrison.client.screen.widget.SpriteButton;
import io.github.linusx1402.garrison.land.SettlementLevel;
import io.github.linusx1402.garrison.network.BoardAction;
import io.github.linusx1402.garrison.network.BoardSnapshot;
import io.github.linusx1402.garrison.network.CostLine;
import io.github.linusx1402.garrison.network.LandInfo;
import io.github.linusx1402.garrison.network.UpgradeInfo;
import io.github.linusx1402.garrison.rules.ClaimState;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.ChunkPos;

/**
 * Scribe's desk page "Land": the chunk map to claim and release land, the counts, the level and the upgrade.
 *
 * <p>The desk rebuilds the page on every snapshot refresh, so everything that must last lives in the {@link BoardContext}:
 * the marks ({@code landSelection}, carried over to the new selection with the chunks that are no longer legal dropped),
 * the map's position and zoom and a drag in progress ({@code landView}). Apply and Reset are pinned under the content, so
 * they stay in view; the map and the counts come first and the upgrade follows, beside the map when the window is tall.
 * A mark changes the counts and buttons in place (no rebuild), so a drag is never interrupted by it.
 */
final class BoardLandPage {
    private static final String K = BoardContext.K + "land.";
    private static final String MSG = "message.guardvillagersgarrison.land.";

    private BoardLandPage() {}

    static void build(BoardContext c) {
        Host host = c.host();
        BoardSnapshot s = c.snap();
        LandInfo info = s.land();
        boolean manages = owned(c) && s.access().viewerManages();
        Font font = host.font();
        int x = c.x();
        int w = c.w();

        LandSelection sel = LandSelection.of(info, ChunkPos.containing(s.centre()), manages);
        if (c.landSelection != null) sel.carryOver(c.landSelection);
        c.landSelection = sel;
        // A drag only goes on when the mouse button is still down; the new map widget takes over a drag of the old one.
        if (c.landView.dragging() && !c.screen().isDragging()) c.landView.endDrag();

        Runnable[] refresh = {() -> {}};
        SpriteButton[] buttons = new SpriteButton[2];
        host.footer(y -> {
            int half = (w - 2) / 2;
            buttons[0] = new SpriteButton(font, x, y, half, Ui.BUTTON_H, Component.translatable(K + "apply"), SpriteButton.Variant.GREEN, b -> {
                c.landApplying = true;
                c.act(new BoardAction.ApplyLand(sel.claimMarks().stream().map(ChunkPos::pack).toList(),
                        sel.releaseMarks().stream().map(ChunkPos::pack).toList()));
                refresh[0].run();
            });
            buttons[1] = new SpriteButton(font, x + half + 2, y, w - half - 2, Ui.BUTTON_H, Component.translatable(K + "reset"),
                    SpriteButton.Variant.GREY, b -> {
                        sel.reset();
                        refresh[0].run();
                    });
            host.add(buttons[0]);
            host.add(buttons[1]);
            return y + Ui.BUTTON_H;
        });

        int top = c.top();
        LandPageRules.Layout lay = LandPageRules.layout(w, host.contentBottom() - top);
        var player = Minecraft.getInstance().player;
        ChunkPos here = player == null ? sel.centre() : ChunkPos.containing(player.blockPosition());
        LandMapWidget map = LandMapWidget.interactive(x, top, lay.mapW(), lay.mapH(), font, info, sel, here, () -> refresh[0].run(), c.landView).terrain(c.terrain);
        host.add(map);
        if (c.landView.dragging()) c.screen().setFocused(map);

        int sx = x + lay.mapW() + LandPageRules.GAP;
        int sw = lay.sideW();
        int y = top;
        y = Ui.text(host, sx, y, sw, Component.translatable(K + "level", levelName(info.level())).withStyle(ChatFormatting.BOLD));
        InkText chunks = new InkText(font, sx, y, sw, Component.empty()).maxLines(1);
        host.add(chunks);
        y += InkText.LINE + 2;
        InkText marks = new InkText(font, sx, y, sw, Component.empty(), Theme.MUTED).maxLines(2);
        host.add(marks);
        y += 2 * InkText.LINE + 2;
        int members = s.members().members();
        int cap = s.members().cap();
        y = Ui.text(host, sx, y, sw, Component.translatable(K + "guards", members, cap), members > cap ? Theme.NEGATIVE : Theme.TEXT);
        if (info.pending()) y = Ui.text(host, sx, y, sw, Component.translatable(K + "pending"), Theme.WARNING);
        if (info.chunks().size() > info.maxChunks()) y = Ui.text(host, sx, y, sw, Component.translatable(K + "over_limit"), Theme.NEGATIVE);
        if (!manages) y = Ui.text(host, sx, y, sw, denied(c), Theme.MUTED);

        if (lay.upgradeBeside()) {
            upgrade(c, host, info, sx, y + 4, sw, manages);
        } else {
            upgrade(c, host, info, x, Math.max(y, top + lay.mapH()) + 6, w, manages);
        }

        refresh[0] = () -> {
            chunks.setMessage(Component.translatable(K + "chunks", sel.usedAfter(), sel.maxChunks()));
            chunks.colour(sel.overLimitAfter() ? Theme.NEGATIVE : Theme.TEXT);
            marks.setMessage(sel.hasChanges()
                    ? Component.translatable(K + "marks", sel.claimMarks().size(), sel.releaseMarks().size())
                    : Component.translatable(K + (manages ? "marks_none" : "marks_read_only")));
            Component why = null;
            if (!manages) why = denied(c);
            else if (c.landApplying) why = Component.translatable(K + "applying");
            else if (!sel.hasChanges()) why = Component.translatable(MSG + "empty");
            else if (!sel.canApply()) why = Component.translatable(sel.refusalKey().orElse(MSG + "empty"));
            buttons[0].active = why == null;
            buttons[0].whyNot(why);
            boolean mayReset = manages && sel.hasChanges();
            buttons[1].active = mayReset;
            buttons[1].whyNot(mayReset ? null : manages ? Component.translatable(MSG + "empty") : denied(c));
        };
        refresh[0].run();
    }

    /** Land belongs to an owner: nobody changes that of a settlement without one, such as a natural village. */
    private static boolean owned(BoardContext c) {
        return c.snap().access().claim() == ClaimState.OWNED;
    }

    private static Component denied(BoardContext c) {
        return Component.translatable(MSG + (owned(c) ? "not_manager" : "unowned"));
    }

    private static Component levelName(SettlementLevel level) {
        return Component.translatable(BoardContext.K + "settlement.level." + level.key());
    }

    /** The upgrade section; returns the y below it. */
    private static int upgrade(BoardContext c, Host host, LandInfo info, int x, int y, int w, boolean manages) {
        UpgradeBlock block = LandPageRules.upgradeBlock(info, manages);
        if (block != UpgradeBlock.NONE) c.confirmUpgrade = false;
        UpgradeInfo up = info.upgrade().orElse(null);
        y = Ui.text(host, x, y, w, Component.translatable(K + "upgrade.title").withStyle(ChatFormatting.BOLD));
        boolean pays = up != null && !up.creative() && !up.costs().isEmpty();
        if (up == null) {
            boolean max = info.level().next().isEmpty();
            y = Ui.text(host, x, y, w, Component.translatable(K + (max ? "upgrade.max" : "upgrade.no_price")), Theme.MUTED);
        } else {
            y = Ui.text(host, x, y, w, Component.translatable(K + "upgrade.next", levelName(up.next()), up.nextMaxChunks(), up.nextMaxGuards()));
            boolean lacksReputation = up.reputationHave() < up.reputationNeeded();
            y = Ui.text(host, x, y, w, Component.translatable(K + "upgrade.reputation", Ui.number(up.reputationHave()), Ui.number(up.reputationNeeded())),
                    lacksReputation ? Theme.NEGATIVE : Theme.TEXT);
            if (up.creative()) {
                y = Ui.text(host, x, y, w, Component.translatable(K + "upgrade.free"), Theme.POSITIVE);
            } else {
                y = Ui.text(host, x, y, w, Component.translatable(K + "upgrade.costs"));
                for (CostLine line : up.costs()) {
                    host.add(new CostRow(host.font(), x, y, w, line));
                    y += CostRow.HEIGHT;
                }
                y += 2;
            }
        }
        Component why = block == UpgradeBlock.NONE ? null : Component.translatable(MSG + LandPageRules.reasonKey(block),
                up == null ? "" : Ui.number(up.reputationNeeded()));
        boolean confirming = pays && c.confirmUpgrade;
        if (confirming) y = Ui.text(host, x, y, w, Component.translatable(K + "upgrade.warning"), Theme.WARNING);
        List<Ui.Btn> row = new java.util.ArrayList<>();
        row.add(new Ui.Btn(Component.translatable(K + (confirming ? "upgrade.confirm" : "upgrade.button")), block == UpgradeBlock.NONE, why, b -> {
            if (pays && !c.confirmUpgrade) {
                c.confirmUpgrade = true;
                host.rebuild();
            } else {
                c.confirmUpgrade = false;
                c.act(new BoardAction.UpgradeLevel());
            }
        }).variant(confirming ? SpriteButton.Variant.RED : SpriteButton.Variant.GREEN));
        if (confirming) {
            row.add(new Ui.Btn(Component.translatable(BoardContext.K + "cancel"), b -> {
                c.confirmUpgrade = false;
                host.rebuild();
            }).variant(SpriteButton.Variant.GREY));
        }
        return Ui.buttons(host, x, y, w, row);
    }
}

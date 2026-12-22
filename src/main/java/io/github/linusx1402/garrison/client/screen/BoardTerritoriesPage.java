package io.github.linusx1402.garrison.client.screen;

import io.github.linusx1402.garrison.model.AreaEntry;
import io.github.linusx1402.garrison.model.CircleArea;
import io.github.linusx1402.garrison.model.Limits;
import io.github.linusx1402.garrison.model.Post;
import io.github.linusx1402.garrison.model.RectArea;
import io.github.linusx1402.garrison.network.BatonAction;
import io.github.linusx1402.garrison.network.BatonActionPayload;
import io.github.linusx1402.garrison.network.BoardAction;
import io.github.linusx1402.garrison.network.BoardSnapshot;
import io.github.linusx1402.garrison.network.TerritoryEntry;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

/** Territory list, creation and the details of the selected one. */
final class BoardTerritoriesPage {
    private static final String K = BoardContext.K;

    private BoardTerritoriesPage() {}

    static void build(BoardContext c) {
        Host host = c.host();
        BoardSnapshot s = c.snap();
        boolean commander = s.rank().commander();
        int cx = c.x();
        int listW = c.listW();
        int y = c.top();
        EditBox create = new EditBox(host.font(), cx, y, listW, Ui.BUTTON_H, Component.translatable(K + "create_field"));
        create.setMaxLength(Limits.NAME_LENGTH);
        create.setHint(Component.translatable(K + "create_hint"));
        create.setValue(c.createName);
        create.setResponder(v -> c.createName = v);
        create.setEditable(commander);
        host.add(create);
        y = Ui.buttons(host, cx, y + Ui.ROW_PITCH, listW, List.of(new Ui.Btn(Component.translatable(K + "create"), commander,
                Component.translatable(K + "need_rank"), b -> {
                    c.act(new BoardAction.CreateTerritory(Limits.clampName(c.createName)));
                    c.createName = "";
                })));
        List<ScrollList.Row> rows = new ArrayList<>();
        for (TerritoryEntry t : s.territories()) {
            boolean selected = t.territory().id().equals(c.selectedTerritory);
            rows.add(new ScrollList.Row(List.of(Component.literal(t.territory().name())), List.of(Component.literal(t.territory().name())), null, selected, () -> {
                c.selectedTerritory = t.territory().id();
                c.confirmDelete = false;
                c.renameName = t.territory().name();
                host.rebuildFromTop();
            }));
        }
        if (rows.isEmpty()) Ui.text(host, cx, y, listW, Component.translatable(K + "no_territories"));
        else c.screen().list("territories", cx, y, listW, 15, rows);
        TerritoryEntry chosen = s.territories().stream().filter(t -> t.territory().id().equals(c.selectedTerritory)).findFirst().orElse(null);
        if (chosen == null) Ui.text(host, c.detailX(), c.top(), c.detailW(), Component.translatable(K + "pick_territory"));
        else detail(c, chosen, s, c.detailX(), c.detailW());
    }

    private static void detail(BoardContext c, TerritoryEntry entry, BoardSnapshot s, int x, int w) {
        Host host = c.host();
        var t = entry.territory();
        int y = Ui.text(host, x, c.top(), w, Component.literal(t.name()));
        y = Ui.text(host, x, y, w, Component.translatable(K + "owner", entry.ownerName().isEmpty() ? Component.translatable(K + "unknown") : Component.literal(entry.ownerName())));
        y = Ui.text(host, x, y, w, Component.translatable(K + "counts", t.areas().size(), t.posts().size(), t.patrol().size()));
        Component denied = Component.translatable(K + "may_not_edit");
        EditBox rename = new EditBox(host.font(), x, y, w, Ui.BUTTON_H, Component.translatable(K + "rename_field"));
        rename.setMaxLength(Limits.NAME_LENGTH);
        rename.setValue(c.renameName);
        rename.setResponder(v -> c.renameName = v);
        rename.setEditable(entry.mayEdit());
        host.add(rename);
        y += Ui.ROW_PITCH;
        boolean active = s.activeTerritory().filter(t.id()::equals).isPresent();
        y = Ui.buttons(host, x, y, w, List.of(
                new Ui.Btn(Component.translatable(K + "rename"), entry.mayEdit(), denied, b -> c.act(new BoardAction.RenameTerritory(t.id(), Limits.clampName(c.renameName)))),
                new Ui.Btn(Component.translatable(active ? K + "baton_active" : K + "baton"), s.hasBaton() && entry.mayEdit(),
                        Component.translatable(s.hasBaton() ? K + "may_not_edit" : K + "need_baton"), b -> c.act(new BoardAction.SelectTerritory(t.id()))),
                new Ui.Btn(Component.translatable(c.confirmDelete ? K + "delete_confirm" : K + "delete"), entry.mayEdit(), denied, b -> {
                    if (c.confirmDelete) {
                        c.confirmDelete = false;
                        c.selectedTerritory = null;
                        c.act(new BoardAction.DeleteTerritory(t.id()));
                    } else {
                        c.confirmDelete = true;
                        host.rebuild();
                    }
                })));
        Component removeWhy = Component.translatable(s.hasBaton() ? K + "may_not_edit" : K + "need_baton");
        boolean mayRemove = s.hasBaton() && entry.mayEdit();
        if (t.areas().isEmpty() && t.posts().isEmpty()) {
            Ui.text(host, x, y, w, Component.translatable(K + "nothing_marked"));
            return;
        }
        for (AreaEntry a : t.areas()) {
            Component label = Component.translatable(K + "area." + a.area().type().name().toLowerCase(Locale.ROOT), areaArgs(a));
            y = entryRow(c, x, y, w, label, mayRemove, removeWhy, () -> removeFromTerritory(c, t.id(), new BatonAction.RemoveArea(a.id())));
        }
        for (Post p : t.posts()) {
            Component label = Component.translatable(K + "post", p.pos().getX(), p.pos().getY(), p.pos().getZ());
            y = entryRow(c, x, y, w, label, mayRemove, removeWhy, () -> removeFromTerritory(c, t.id(), new BatonAction.RemovePost(p.id())));
        }
    }

    /** A wrapped line with a small remove button next to it. Returns the y below. */
    private static int entryRow(BoardContext c, int x, int y, int w, Component label, boolean enabled, Component why, Runnable remove) {
        Host host = c.host();
        int bw = 14;
        var text = new net.minecraft.client.gui.components.MultiLineTextWidget(x, y + 3, label, host.font()).setMaxWidth(w - bw - 4);
        host.add(text);
        Button b = Button.builder(Component.literal("x"), x2 -> remove.run()).bounds(x + w - bw, y, bw, bw)
                .createNarration(s -> Component.translatable(K + "remove_narration", label)).build();
        b.active = enabled;
        b.setTooltip(net.minecraft.client.gui.components.Tooltip.create(enabled ? Component.translatable(K + "remove_narration", label) : why));
        host.add(b);
        return y + Math.max(bw, text.getHeight() + 3) + 3;
    }

    private static Object[] areaArgs(AreaEntry entry) {
        return switch (entry.area()) {
            case RectArea r -> new Object[] {r.sizeX(), r.sizeY(), r.sizeZ(), r.minX(), r.minY(), r.minZ()};
            case CircleArea c -> new Object[] {c.radius(), c.maxY() - c.minY() + 1, c.centerX(), c.centerZ()};
        };
    }

    /** Baton edits answer with the baton state only, so ask for a fresh board view right after. */
    private static void removeFromTerritory(BoardContext c, UUID territory, BatonAction action) {
        c.send(new BatonActionPayload(territory, action));
        c.act(new BoardAction.Refresh());
    }
}

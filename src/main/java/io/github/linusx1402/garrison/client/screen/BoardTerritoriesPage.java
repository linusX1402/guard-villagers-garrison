package io.github.linusx1402.garrison.client.screen;

import io.github.linusx1402.garrison.client.screen.map.TerritoryMapWidget;
import io.github.linusx1402.garrison.client.screen.widget.SpriteButton;
import io.github.linusx1402.garrison.client.screen.widget.Swatch;
import io.github.linusx1402.garrison.model.AreaEntry;
import io.github.linusx1402.garrison.model.CircleArea;
import io.github.linusx1402.garrison.model.Limits;
import io.github.linusx1402.garrison.client.orders.DisplayNames;
import io.github.linusx1402.garrison.model.PatrolRoute;
import io.github.linusx1402.garrison.model.Post;
import io.github.linusx1402.garrison.model.RectArea;
import io.github.linusx1402.garrison.network.OrdersAction;
import io.github.linusx1402.garrison.network.OrdersActionPayload;
import io.github.linusx1402.garrison.network.BoardAction;
import io.github.linusx1402.garrison.network.BoardSnapshot;
import io.github.linusx1402.garrison.network.TerritoryEntry;
import io.github.linusx1402.garrison.client.orders.PlaceOrder;
import io.github.linusx1402.garrison.client.screen.widget.SectionHeader;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.IntUnaryOperator;
import net.minecraft.ChatFormatting;
import io.github.linusx1402.garrison.client.screen.widget.FocusEditBox;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Territory list, creation and the details of the selected one. */
final class BoardTerritoriesPage {
    private static final String K = BoardContext.K;
    private static final int ROW_H = 22;
    private static final int TRASH = 14;

    private BoardTerritoriesPage() {}

    static void build(BoardContext c) {
        Host host = c.host();
        BoardSnapshot s = c.snap();
        boolean commander = s.rank().commander();
        int cx = c.x();
        int listW = c.listW();
        int y = c.top();
        // Create row: name field and a green button side by side.
        Component createLabel = Component.translatable(K + "create");
        int createW = Ui.widthFor(host.font(), createLabel);
        FocusEditBox create = new FocusEditBox(host.font(), cx, y, listW - createW - 3, Ui.BUTTON_H, Component.translatable(K + "create_field"));
        create.setMaxLength(Limits.NAME_LENGTH);
        create.setHint(Component.translatable(K + "create_hint"));
        create.setValue(c.createName);
        create.setResponder(v -> c.createName = v);
        create.setEditable(commander);
        host.add(create);
        SpriteButton createButton = new SpriteButton(host.font(), cx + listW - createW, y, createW, Ui.BUTTON_H, createLabel, SpriteButton.Variant.GREEN, b -> {
            c.act(new BoardAction.CreateTerritory(Limits.clampName(c.createName)));
            c.createName = "";
        });
        createButton.active = commander;
        if (!commander) createButton.whyNot(Component.translatable(K + "need_rank"));
        host.add(createButton);
        y += Ui.ROW_PITCH + 4;
        // The map goes under the list when the column has room for a useful one; otherwise it stays in the details.
        boolean leftMap = !s.territories().isEmpty()
                && mapSide(host, listW, host.contentBottom() - (y + leftListH(c, y, s.territories().size()) + 4)) >= LEFT_MAP_MIN;

        List<ScrollList.Row> rows = new ArrayList<>();
        for (int index = 0; index < s.territories().size(); index++) {
            TerritoryEntry t = s.territories().get(index);
            int colourIndex = index;
            var territory = t.territory();
            boolean selected = territory.id().equals(c.selectedTerritory);
            Component name = Component.literal(territory.name());
            Component counts = counts(territory.areas().size(), territory.posts().size());
            Component full = counts(territory.areas().size(), territory.posts().size(), territory.routes().size());
            if (t.status().nothingToGuard()) {
                counts = Component.translatable(K + "nothing_to_guard").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC);
                full = full.copy().append("\n").append(Component.translatable(K + "nothing_to_guard.tip"));
            }
            int beyond = t.status().beyondReach().size();
            if (beyond > 0) {
                counts = counts.copy().append(Component.literal(" !").withColor(Theme.WARNING));
                full = full.copy().append("\n").append(Component.translatable(K + "beyond.tip", s.settlement().shapeReach()).withColor(Theme.WARNING));
            }
            rows.add(new ScrollList.Row(List.of(name, counts), List.of(name, full), Swatch.Shape.SQUARE, TerritoryColours.of(colourIndex), selected, () -> {
                c.selectedTerritory = territory.id();
                c.confirmDelete = false;
                c.renaming = null;
                c.expandedPlace = null;
                c.confirmRoute = null;
                c.renameName = territory.name();
                host.rebuildFromTop();
            }));
        }
        if (rows.isEmpty()) {
            y = Ui.text(host, cx, y, listW, Component.translatable(K + "no_territories").withStyle(ChatFormatting.BOLD));
            Ui.text(host, cx, y, listW, Component.translatable(commander ? K + "territory_what" : K + "territory_what_rank"), Theme.MUTED);
        } else if (leftMap) {
            // The left column stays put while the details scroll: the list (about 40 % of the column), then the map.
            int listTop = y;
            int listH = leftListH(c, y, rows.size());
            int mapTop = listTop + listH + 4;
            int mapSide = mapSide(host, listW, host.contentBottom() - mapTop);
            TerritoryEntry shown = chosenOf(s, c);
            host.fixed(() -> {
                c.screen().list("territories", cx, listTop, listW, ROW_H, rows, listH);
                map(c, s, shown, cx, mapTop, listW, mapSide);
            });
        } else {
            c.screen().list("territories", cx, y, listW, ROW_H, rows);
        }
        TerritoryEntry chosen = chosenOf(s, c);
        int dx = c.detailX();
        int dy0 = c.top();
        if (chosen == null && !rows.isEmpty() && !leftMap) dy0 = map(c, s, null, dx, dy0, c.detailW());
        if (chosen != null) {
            detail(c, chosen, s, dx, dy0, c.detailW(), leftMap ? below -> below : below -> map(c, s, chosen, dx, below, c.detailW()));
        } else if (!rows.isEmpty()) {
            int dy = Ui.text(host, dx, dy0, c.detailW(), Component.translatable(K + "pick_territory").withStyle(ChatFormatting.BOLD));
            Ui.text(host, dx, dy, c.detailW(), Component.translatable(K + "pick_territory_how"), Theme.MUTED);
        } else {
            int dy = Ui.text(host, dx, c.top(), c.detailW(), Component.translatable(K + "territory_header").withStyle(ChatFormatting.BOLD));
            Ui.text(host, dx, dy, c.detailW(), Component.translatable(K + "territory_steps"), Theme.MUTED);
        }
    }

    private static final int MAP_MAX = 110;
    private static final int MAP_MIN = 64;
    /** The least side of the map in the left column; below it the map stays in the details. */
    private static final int LEFT_MAP_MIN = 64;

    /**
     * The read-only map: a square of at most {@link #MAP_MAX} px (less when the column is narrower), or a muted note
     * when the column is narrower than {@link #MAP_MIN} px. It may reach below the visible area; the column scrolls.
     * Returns the y below it.
     */
    private static int map(BoardContext c, BoardSnapshot s, TerritoryEntry chosen, int x, int top, int w) {
        return map(c, s, chosen, x, top, w, Math.min(w, MAP_MAX));
    }

    private static TerritoryEntry chosenOf(BoardSnapshot s, BoardContext c) {
        return s.territories().stream().filter(t -> t.territory().id().equals(c.selectedTerritory)).findFirst().orElse(null);
    }

    /** Height of the left list: its rows, at most about 40 % of the column. */
    private static int leftListH(BoardContext c, int listTop, int rowCount) {
        int columnH = c.host().contentBottom() - c.top();
        return Math.max(ROW_H, Math.min(rowCount * ROW_H, columnH * 40 / 100 - (listTop - c.top())));
    }

    /** The side of the largest square map (legend included) that fits {@code w} wide and {@code room} high. */
    private static int mapSide(Host host, int w, int room) {
        int side = Math.min(w, room);
        while (side > 0 && TerritoryMapWidget.heightFor(host.font(), side) > room) side--;
        return side;
    }

    private static int map(BoardContext c, BoardSnapshot s, TerritoryEntry chosen, int x, int top, int w, int size) {
        Host host = c.host();
        if (size < MAP_MIN) {
            return Ui.text(host, x, top, w, Component.translatable(K + "map.too_small"), Theme.MUTED) + 2;
        }
        int mapX = x + (w - size) / 2;
        var widget = new TerritoryMapWidget(host.font(), mapX, top, size, c.terrain, c.mapZoom, s.territories(), chosen == null ? -1 : s.territories().indexOf(chosen), s.centre())
                .reach(s.settlement().shapeReach()).named(s.settlement().name());
        host.add(widget);
        return top + widget.getHeight() + 4;
    }

    /** "2 areas · 1 post": short enough for a list row; the route count is in the detail and the tooltip. */
    private static Component counts(int areas, int posts) {
        return Component.translatable(areas == 1 ? K + "count.area" : K + "count.areas", areas)
                .append(" · ").append(Component.translatable(posts == 1 ? K + "count.post" : K + "count.posts", posts));
    }

    /** "2 areas · 1 post · 2 routes". */
    private static Component counts(int areas, int posts, int routes) {
        return Component.translatable(areas == 1 ? K + "count.area" : K + "count.areas", areas)
                .append(" · ").append(Component.translatable(posts == 1 ? K + "count.post" : K + "count.posts", posts))
                .append(" · ").append(Component.translatable(routes == 1 ? K + "count.route" : K + "count.routes", routes));
    }

    /** The details of one territory, starting at {@code top}; {@code belowActions} places the map under the buttons. Returns the y below them. */
    static int detail(BoardContext c, TerritoryEntry entry, BoardSnapshot s, int x, int top, int w, IntUnaryOperator belowActions) {
        Host host = c.host();
        var t = entry.territory();
        int colour = TerritoryColours.of(s.territories().indexOf(entry));
        int y = top;
        // Header: swatch, bold name (clipped by wrapping), owner and counts.
        host.add(new Swatch(Swatch.Shape.SQUARE, x, y + 1, colour, Component.literal(t.name())));
        y = Ui.text(host, x + Swatch.SIZE + 4, y, w - Swatch.SIZE - 4, Component.literal(t.name()).withStyle(ChatFormatting.BOLD));
        Component owner = Component.translatable(K + "owner", entry.ownerName().isEmpty() ? Component.translatable(K + "unknown") : Component.literal(entry.ownerName()));
        y = Ui.text(host, x, y, w, owner, Theme.MUTED);
        y = Ui.text(host, x, y, w, counts(t.areas().size(), t.posts().size(), t.routes().size()), Theme.MUTED);
        if (entry.status().nothingToGuard()) {
            y = Ui.text(host, x, y, w, Component.translatable(K + "nothing_to_guard").append(". ").append(Component.translatable(K + "nothing_to_guard.tip")), Theme.MUTED);
        }
        int beyond = entry.status().beyondReach().size();
        if (beyond > 0) {
            y = Ui.text(host, x, y, w, Component.translatable(beyond == 1 ? K + "beyond.one" : K + "beyond.many", beyond, s.settlement().shapeReach()), Theme.WARNING);
        }
        y += 2;

        // Rename: labelled field and button on one row.
        Component denied = Component.translatable(K + "may_not_edit");
        y = Ui.text(host, x, y, w, Component.translatable(K + "rename_label"));
        Component renameLabel = Component.translatable(K + "rename");
        int renameW = Ui.widthFor(host.font(), renameLabel);
        FocusEditBox rename = new FocusEditBox(host.font(), x, y, w - renameW - 3, Ui.BUTTON_H, Component.translatable(K + "rename_field"));
        rename.setMaxLength(Limits.NAME_LENGTH);
        rename.setValue(c.renameName);
        rename.setResponder(v -> c.renameName = v);
        rename.setEditable(entry.mayEdit());
        host.add(rename);
        SpriteButton renameButton = new SpriteButton(host.font(), x + w - renameW, y, renameW, Ui.BUTTON_H, renameLabel,
                b -> c.act(new BoardAction.RenameTerritory(t.id(), Limits.clampName(c.renameName))));
        renameButton.active = entry.mayEdit();
        if (!entry.mayEdit()) renameButton.whyNot(denied);
        host.add(renameButton);
        y += Ui.ROW_PITCH + 2;

        // Edit with orders, with its one-line description.
        boolean active = s.activeTerritory().filter(t.id()::equals).isPresent();
        boolean mayOrders = s.hasOrders() && entry.mayEdit();
        y = Ui.buttons(host, x, y, w, List.of(new Ui.Btn(Component.translatable(active ? K + "orders_active" : K + "orders"), mayOrders,
                Component.translatable(s.hasOrders() ? K + "may_not_edit" : K + "need_orders"), b -> c.act(new BoardAction.SelectTerritory(t.id())))
                .variant(active ? SpriteButton.Variant.GREEN : SpriteButton.Variant.NORMAL)));
        y = Ui.text(host, x, Ui.afterButtons(y), w, Component.translatable(K + "orders_desc"), Theme.MUTED);
        y += 2;

        // Delete needs a second click; Cancel backs out.
        List<Ui.Btn> del = new ArrayList<>();
        del.add(new Ui.Btn(Component.translatable(c.confirmDelete ? K + "delete_confirm" : K + "delete"), entry.mayEdit(), denied, b -> {
            if (c.confirmDelete) {
                c.confirmDelete = false;
                c.selectedTerritory = null;
                c.act(new BoardAction.DeleteTerritory(t.id()));
            } else {
                c.confirmDelete = true;
                host.rebuild();
            }
        }).variant(SpriteButton.Variant.RED));
        if (c.confirmDelete) {
            del.add(new Ui.Btn(Component.translatable(K + "cancel"), b -> {
                c.confirmDelete = false;
                host.rebuild();
            }).variant(SpriteButton.Variant.GREY));
        }
        y = Ui.buttons(host, x, y, w, del);

        // The map sits below the actions, so Rename / Edit with orders / Delete are in view without scrolling.
        y = belowActions.applyAsInt(y);

        // Marked places.
        y = Ui.text(host, x, y + 2, w, Component.translatable(K + "marked_header").withStyle(ChatFormatting.BOLD));
        if (t.areas().isEmpty() && t.posts().isEmpty() && t.routes().isEmpty()) {
            return Ui.text(host, x, y, w, Component.translatable(K + "nothing_marked"), Theme.MUTED);
        }
        Component removeWhy = Component.translatable(s.hasOrders() ? K + "may_not_edit" : K + "need_orders");
        List<Place> areas = new ArrayList<>();
        for (int n = 0; n < t.areas().size(); n++) {
            AreaEntry a = t.areas().get(n);
            Swatch.Shape shape = a.area() instanceof CircleArea ? Swatch.Shape.CIRCLE : Swatch.Shape.SQUARE;
            areas.add(new Place(a.id(), shape, DisplayNames.area(a.name(), n), areaSummary(a),
                    v -> new OrdersAction.RenameArea(a.id(), v), new OrdersAction.RemoveArea(a.id())));
        }
        List<Place> posts = new ArrayList<>();
        for (int n = 0; n < t.posts().size(); n++) {
            Post p = t.posts().get(n);
            posts.add(new Place(p.id(), Swatch.Shape.FLAG, DisplayNames.post(p.name(), n),
                    Component.translatable(K + "post.at", p.pos().getX(), p.pos().getY(), p.pos().getZ()),
                    v -> new OrdersAction.RenamePost(p.id(), v), new OrdersAction.RemovePost(p.id())));
        }
        List<Place> routes = new ArrayList<>();
        for (int n = 0; n < t.routes().size(); n++) {
            PatrolRoute r = t.routes().get(n);
            Component sum = Component.translatable(K + (r.points().size() == 1 ? "route.point" : "route.points"), r.points().size());
            if (r.points().size() >= 2) {
                sum = sum.copy().append(" · ").append(Component.translatable(K + (r.join().filter(j -> j > 0).isPresent() ? "route.back" : "route.loop"), r.join().orElse(0) + 1));
            }
            routes.add(new Place(r.id(), Swatch.Shape.ROUTE, DisplayNames.route(r.name(), n), sum,
                    v -> new OrdersAction.RenameRoute(r.id(), v), new OrdersAction.RemoveRoute(r.id())));
        }
        y = group(c, t.id(), x, y, w, colour, mayOrders, removeWhy, AREAS, new ItemStack(Items.FILLED_MAP), areas);
        y = group(c, t.id(), x, y, w, colour, mayOrders, removeWhy, POSTS, new ItemStack(Items.BANNER.red()), posts);
        return group(c, t.id(), x, y, w, colour, mayOrders, removeWhy, ROUTES, new ItemStack(Items.COMPASS), routes);
    }

    private static final String AREAS = "areas";
    private static final String POSTS = "posts";
    private static final String ROUTES = "routes";
    private static final int INDENT = 8;

    /** One marked place: {@code name} is the shown name, {@code rename} builds the rename action, {@code remove} is the remove action. */
    private record Place(UUID id, Swatch.Shape shape, String name, Component summary,
                         Function<String, OrdersAction> rename, OrdersAction remove) {}

    /** A folding group of marked places: heading with the count, then the rows sorted A to Z. Empty groups are left out. */
    private static int group(BoardContext c, UUID territory, int x, int y, int w, int colour, boolean enabled, Component why,
                             String key, ItemStack icon, List<Place> places) {
        if (places.isEmpty()) return y;
        Host host = c.host();
        boolean open = !c.markedClosed.contains(key);
        Component title = Component.translatable(K + "marked." + key, places.size());
        host.add(new SectionHeader(host.font(), x, y, w, icon, title, open, b -> {
            if (!c.markedClosed.remove(key)) c.markedClosed.add(key);
            host.rebuild();
        }));
        y += SectionHeader.HEIGHT + 3;
        if (!open) return y;
        List<Place> sorted = new ArrayList<>(places);
        sorted.sort(Comparator.comparing(Place::name, PlaceOrder.INSTANCE));
        for (Place p : sorted) y = placeRow(c, territory, x, y, w, colour, enabled, why, p);
        return y + 2;
    }

    /** The row (name and summary, click to expand) and, when expanded, Rename and Remove. Returns the y below. */
    private static int placeRow(BoardContext c, UUID territory, int x, int y, int w, int colour, boolean enabled, Component why, Place p) {
        Host host = c.host();
        boolean expanded = p.id().equals(c.expandedPlace);
        Component name = Component.literal(p.name());
        ScrollList.Row data = new ScrollList.Row(List.of(name, p.summary()), List.of(name, p.summary()), p.shape(), colour, expanded, () -> {
            c.expandedPlace = expanded ? null : p.id();
            c.renaming = null;
            c.confirmRoute = null;
            host.rebuild();
        });
        RowButton row = new RowButton(x, y, w, ROW_H, data, host.font(), b -> data.onSelect().run());
        host.add(row);
        host.keepTogether(row);
        y += ROW_H + 2;
        if (!expanded) return y;

        int bx = x + INDENT;
        int bw = w - INDENT;
        if (p.id().equals(c.renaming)) {
            Component save = Component.translatable(K + "rename");
            int saveW = Ui.widthFor(host.font(), save);
            FocusEditBox field = new FocusEditBox(host.font(), bx, y, bw - saveW - 3, Ui.BUTTON_H, Component.translatable(K + "rename_entry_field"));
            field.setMaxLength(Limits.NAME_LENGTH);
            field.setValue(c.renameEntry);
            field.setResponder(v -> c.renameEntry = v);
            host.add(field);
            SpriteButton saveButton = new SpriteButton(host.font(), x + w - saveW, y, saveW, Ui.BUTTON_H, save,
                    b -> sendEdit(c, territory, p.rename().apply(Limits.clampName(c.renameEntry))));
            host.add(saveButton);
            host.keepTogether(field, saveButton);
            return y + Ui.BUTTON_H + 3;
        }
        boolean asking = p.id().equals(c.confirmRoute);
        List<Ui.Btn> buttons = new ArrayList<>();
        buttons.add(new Ui.Btn(Component.translatable(K + "rename"), enabled, why, b -> {
            c.renaming = p.id();
            c.renameEntry = p.name();
            c.confirmRoute = null;
            host.rebuild();
        }));
        buttons.add(new Ui.Btn(Component.translatable(asking ? K + "remove_confirm" : K + "remove"), enabled, why, b -> {
            if (asking) {
                sendEdit(c, territory, p.remove());
            } else {
                c.confirmRoute = p.id();
                host.rebuild();
            }
        }).variant(SpriteButton.Variant.RED));
        if (asking) {
            buttons.add(new Ui.Btn(Component.translatable(K + "cancel"), b -> {
                c.confirmRoute = null;
                host.rebuild();
            }).variant(SpriteButton.Variant.GREY));
        }
        return Ui.afterButtons(Ui.buttons(host, bx, y, bw, buttons)) + 2;
    }

    private static Component areaSummary(AreaEntry entry) {
        return switch (entry.area()) {
            case RectArea r -> Component.translatable(K + "area.sum.rect", r.sizeX(), r.sizeY(), r.sizeZ());
            case CircleArea c -> Component.translatable(K + "area.sum.circle", c.radius(), c.maxY() - c.minY() + 1);
        };
    }

    /** Orders scroll edits answer with the orders scroll state only, so ask for a fresh board view right after. */
    private static void sendEdit(BoardContext c, UUID territory, OrdersAction action) {
        c.renaming = null;
        c.confirmRoute = null;
        c.send(new OrdersActionPayload(territory, action));
        c.act(new BoardAction.Refresh());
    }
}

package io.github.linusx1402.garrison.client.screen;

import io.github.linusx1402.garrison.client.orders.DisplayNames;
import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.client.highlight.GuardHighlight;
import io.github.linusx1402.garrison.client.screen.help.HelpContext;
import io.github.linusx1402.garrison.client.screen.help.HelpKeys;
import io.github.linusx1402.garrison.client.screen.map.MapTerrain;
import io.github.linusx1402.garrison.client.screen.map.MapZoom;
import io.github.linusx1402.garrison.client.screen.map.TerritoryMapWidget;
import io.github.linusx1402.garrison.client.screen.widget.FocusEditBox;
import io.github.linusx1402.garrison.config.LiveConfig;
import io.github.linusx1402.garrison.network.CampAction;
import io.github.linusx1402.garrison.network.CampActionPayload;
import io.github.linusx1402.garrison.network.TerritoryEntry;
import io.github.linusx1402.garrison.network.TerritoryStatus;
import net.minecraft.core.BlockPos;
import io.github.linusx1402.garrison.client.screen.widget.SpriteButton;
import io.github.linusx1402.garrison.model.GuardKind;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.Limits;
import io.github.linusx1402.garrison.model.Post;
import io.github.linusx1402.garrison.network.FollowState;
import io.github.linusx1402.garrison.network.GuardFocusPayload;
import io.github.linusx1402.garrison.network.PersonalAction;
import io.github.linusx1402.garrison.network.PersonalActionPayload;
import io.github.linusx1402.garrison.network.PersonalRow;
import io.github.linusx1402.garrison.network.PersonalRows;
import io.github.linusx1402.garrison.network.PersonalView;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;

/**
 * The Personal Guards screen (M4-S4), opened with the key J: the player's own guards in two sections (personal guards,
 * then owned settlement guards, which are read-only except Move out), the state of each from the saved roster, and the
 * controls of the selected guard pinned at the bottom. The server builds every view and decides every action; this class
 * only draws and sends. It asks for a fresh view every {@link #REFRESH_TICKS} ticks while it is open.
 *
 * <p>Between the Recall all button and the list: {@link #buildMapSlot} (the map of this dimension with the camp, the player
 * and the loaded guards) and {@link #buildCampButtons} (Help, Set up camp here, Break camp). Camp actions push no personal
 * view, so the screen asks for one itself right after sending them.
 */
public final class PersonalGuardsScreen extends GarrisonScreen {
    static final int REFRESH_TICKS = 40;
    private static final String K = "screen.guardvillagersgarrison.personal.";
    private static final String G = "screen.guardvillagersgarrison.guard.";
    private static final int ROW_H = 33;

    enum Page { MAIN, RENAME, DISMISS, CAMP, BREAK }
    private static final int MAP_SIZE = 64;
    /** The map shrinks to this before it makes way for the list; below it the map block is left out. */
    private static final int MIN_MAP_SIZE = 40;
    /** The list keeps at least this many rows (fewer when there are fewer guards) before the map block takes room. */
    private static final int MIN_LIST_ROWS = 3;
    /** The camp's palette index: the camp blue, which the Garrison Orders scroll draws too. */
    private static final int CAMP_COLOUR = TerritoryColours.CAMP_INDEX;

    private PersonalView view;
    private UUID selected;
    private Page page = Page.MAIN;
    private String name = "";
    /** Optimistic Follow/Unfollow swap: the row object that was showing when the card was clicked. */
    private PersonalRow followFor;
    private FollowState followExpected = FollowState.NONE;
    private int ticks;
    /** The map's terrain image and zoom live as long as the screen, so a new view never resets them. */
    private final MapTerrain terrain = new MapTerrain();
    private final MapZoom mapZoom = new MapZoom();
    /** Set when the guide was opened: the screen asks for a fresh view as soon as it is the current screen again. */
    private boolean refreshNow;

    PersonalGuardsScreen(PersonalView view) {
        super(Component.translatable(K + "title"), 340, 360);
        this.view = view;
    }

    /** The newest view the server sent; S5 reads the camp from it. */
    PersonalView view() {
        return view;
    }

    /** A newer view. Keeps the selection while the guard is still listed; an open rename box is never rebuilt under the typist. */
    void refresh(PersonalView fresh) {
        if (fresh.equals(view)) return;
        view = fresh;
        boolean lost = selected != null && selectedRow() == null;
        if (lost) {
            selected = null;
            page = Page.MAIN;
        }
        if (page == Page.BREAK && fresh.camp().isEmpty()) page = Page.MAIN;
        if (page == Page.RENAME && !lost) return;
        rebuild();
    }

    @Override
    public void removed() {
        terrain.close();
        super.removed();
    }

    @Override
    protected boolean isGone() {
        return minecraft.level == null || minecraft.player == null;
    }

    @Override
    void onRefused() {
        followFor = null;
        rebuild();
    }

    @Override
    public void tick() {
        super.tick();
        // The server pushes after every action of ours; guards also move and change on their own, so ask now and then.
        if (refreshNow || ++ticks % REFRESH_TICKS == 0) {
            refreshNow = false;
            act(new PersonalAction.Refresh());
        }
    }

    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        if (event.isEscape() && page != Page.MAIN) {
            page = Page.MAIN;
            rebuildFromTop();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    protected int buildHeader() {
        return py + Theme.BELOW_TITLE;
    }

    private void act(PersonalAction action) {
        send(new PersonalActionPayload(action));
    }

    // ---- map and camp buttons (M4-S5) ------------------------------------------------------------------------------

    /**
     * The map of the player's dimension on the left (camp area and posts, the player, the loaded personal guards) and the
     * camp's state and the hint on its right. A guard marker selects that guard's row. Returns the y below it.
     */
    int buildMapSlot(int x, int y, int w, int size, boolean withHint) {
        var model = PersonalMapModel.of(view, Component.translatable(K + "map_camp_name").getString());
        List<TerritoryEntry> entries = model.camp().map(t -> List.of(new TerritoryEntry(t, "", false, TerritoryStatus.NONE))).orElse(List.of());
        List<TerritoryMapWidget.Marker> markers = new ArrayList<>();
        for (PersonalMapModel.GuardMarker m : model.guards()) {
            PersonalRow r = m.row();
            markers.add(new TerritoryMapWidget.Marker(m.guard(), m.x(), m.z(), List.of(displayName(r), stateLine(r)),
                    m.guard().equals(selected)));
        }
        add(new TerritoryMapWidget(font, x, y, size, terrain, mapZoom, entries, entries.isEmpty() ? -1 : 0,
                new BlockPos(model.centreX(), 64, model.centreZ()))
                .compact().colourBase(CAMP_COLOUR).fitPlayer()
                .showCentre(!entries.isEmpty(), Component.translatable(K + "map_camp_tip"))
                .markers(markers, this::selectGuard));
        int tx = x + size + 6;
        int tw = w - size - 6;
        int ty = y;
        if (model.campSummary().isPresent()) {
            var c = model.campSummary().get();
            var p = c.centre().pos();
            ty = Ui.text(this, tx, ty, tw, Component.translatable(K + "map_camp", p.getX(), p.getY(), p.getZ()), Theme.TEXT, 1);
            ty = Ui.text(this, tx, ty, tw, Component.translatable(K + "map_posts", c.posts().size(), c.maxPosts()), Theme.TEXT, 1);
        } else if (model.campElsewhere().isPresent()) {
            var at = model.campElsewhere().get();
            var p = at.pos();
            ty = Ui.text(this, tx, ty, tw, Component.translatable(K + "map_camp_elsewhere", GuardPanel.dimensionName(at.dimension().identifier()),
                    p.getX(), p.getY(), p.getZ()), Theme.TEXT, 2);
        } else {
            ty = Ui.text(this, tx, ty, tw, Component.translatable(K + "map_no_camp"), Theme.TEXT, 1);
        }
        if (withHint) ty = Ui.text(this, tx, ty, tw, Component.translatable(K + "camp_hint"), Theme.MUTED, 3);
        return Math.max(y + size, ty) + 2;
    }

    /** A marker on the map was clicked: that guard's row gets selected, as if its list row had been clicked. */
    private void selectGuard(UUID guard) {
        PersonalRow row = null;
        for (PersonalRow r : view.personal()) if (r.guard().equals(guard)) row = r;
        if (row != null) select(row);
    }

    /**
     * Recall all, Help, Set up camp here and Break camp in one row (two when the labels do not fit). The server decides;
     * these only grey out what the view already says is refused.
     */
    int buildCampButtons(int x, int y, int w) {
        boolean hasCamp = view.camp().isPresent();
        boolean alive = minecraft != null && minecraft.player != null && minecraft.player.isAlive();
        Component radius = Component.literal(view.camp().map(c -> Integer.toString(c.maxRadius())).orElseGet(() -> LiveConfig.number(GarrisonConfig.CAMP_MAX_RADIUS)));
        Component posts = Component.literal(view.camp().map(c -> Integer.toString(c.maxPosts())).orElseGet(() -> LiveConfig.number(GarrisonConfig.CAMP_MAX_POSTS)));
        List<Cmd> cmds = new ArrayList<>();
        boolean anyLoaded = view.personal().stream().anyMatch(r -> r.loaded() && sameDimension(r));
        cmds.add(new Cmd(Component.translatable(K + "recall_all"), anyLoaded, Component.translatable(K + "recall_none"),
                () -> act(new PersonalAction.RecallAll()), SpriteButton.Variant.NORMAL, null));
        cmds.add(new Cmd(Component.translatable(K + "help"), true, null, this::openHelp, SpriteButton.Variant.NORMAL,
                Component.translatable(K + "help_tip")));
        cmds.add(new Cmd(Component.translatable(K + "camp_set_up"), !hasCamp && alive,
                Component.translatable(K + (hasCamp ? "camp_set_up_exists" : "camp_set_up_gone")), () -> {
                    send(new CampActionPayload(new CampAction.SetUp()));
                    act(new PersonalAction.Refresh());
                }, SpriteButton.Variant.GREEN, Component.translatable(K + "camp_set_up_tip", radius, posts)));
        cmds.add(new Cmd(Component.translatable(K + "camp_break"), hasCamp, Component.translatable(K + "camp_break_none"), () -> {
            page = Page.BREAK;
            rebuildFromTop();
        }, SpriteButton.Variant.RED, Component.translatable(K + "camp_break_tip")));
        return grid(x, y, w, cmds, true);
    }

    /** The guide on its own screen, back to this one (its state stays in this object). An open question closes first. */
    private void openHelp() {
        page = Page.MAIN;
        refreshNow = true;
        minecraft.gui.setScreen(new HelpScreen(this, HelpContext.EMPTY, HelpKeys.PERSONAL));
    }

    /** "Break your camp? Its guards go home." with Yes and No; nothing is sent before Yes. */
    private int breakConfirm(int x, int y, int w) {
        y = Ui.text(this, x, y, w, Component.translatable(K + "break_confirm"), Theme.NEGATIVE, 2);
        return Ui.buttons(this, x, y, w, List.of(
                new Ui.Btn(Component.translatable(K + "yes"), b -> {
                    page = Page.MAIN;
                    send(new CampActionPayload(new CampAction.Break()));
                    act(new PersonalAction.Refresh());
                    rebuildFromTop();
                }).variant(SpriteButton.Variant.RED),
                new Ui.Btn(Component.translatable(K + "no"), b -> back()).variant(SpriteButton.Variant.GREY)));
    }

    // ---- content -------------------------------------------------------------------------------------------------

    @Override
    protected void buildContent() {
        PersonalRow sel = selectedRow();
        if (sel == null && page != Page.BREAK) page = Page.MAIN;
        PersonalRow chosen = sel;
        footer(fy -> controls(cx, fy, cw, chosen));
        int x = cx;
        int w = cw;
        boolean none = view.personal().isEmpty() && view.settlementOwned().isEmpty();
        // A rename, dismiss or camp question replaces the camp block, so the list keeps its rows next to it.
        boolean block = page == Page.MAIN;
        fixed(() -> {
            int y = contentTop;
            List<ScrollList.Row> rows = none ? List.of() : rows();
            int listMin = none ? 0 : Math.min(rows.size(), MIN_LIST_ROWS) * ROW_H;
            if (block) y = campBlock(x, y, w, listMin);
            if (none) {
                y = Ui.text(this, x, y + 2, w, header(), personalColour(), 2);
                Ui.text(this, x, y, w, Component.translatable(K + "empty"), Theme.MUTED);
                return;
            }
            // Whole rows only; the list takes what is left and never less than one row.
            int fit = Math.max(1, (contentBottom - y) / ROW_H);
            list("personal", x, y, w, ROW_H, rows, fit * ROW_H);
        });
    }

    private Component header() {
        return Component.translatable(K + "header_personal", view.personalCount(), view.personalCap()).withStyle(ChatFormatting.BOLD);
    }

    /**
     * The button row and, when the list keeps its {@code listMin} px, the map with the camp state. The map shrinks first
     * (and loses its hint line), then goes; the buttons always stay. Returns the y below.
     */
    private int campBlock(int x, int y, int w, int listMin) {
        y = buildCampButtons(x, y, w);
        int room = contentBottom - y - listMin - 2;
        int size = Math.min(Math.min(MAP_SIZE, w / 3), room);
        if (size < MIN_MAP_SIZE) return y;
        return buildMapSlot(x, y, w, size, size >= MAP_SIZE);
    }

    private int personalColour() {
        return view.personalCount() > view.personalCap() ? Theme.NEGATIVE : Theme.TEXT;
    }

    private boolean sameDimension(PersonalRow r) {
        return r.lastPos().dimension().equals(view.playerPos().dimension());
    }

    private List<ScrollList.Row> rows() {
        List<ScrollList.Row> rows = new ArrayList<>();
        Component personalHeader = Component.translatable(K + "header_personal", view.personalCount(), view.personalCap())
                .withStyle(ChatFormatting.BOLD).withColor(personalColour());
        rows.add(ScrollList.Row.dimmed(List.of(personalHeader), List.of(personalHeader), false, () -> {}));
        for (PersonalRow r : view.personal()) rows.add(row(r));
        if (!view.settlementOwned().isEmpty()) {
            Component owned = Component.translatable(K + "header_settlement", view.settlementOwnedCount()).withStyle(ChatFormatting.BOLD);
            rows.add(ScrollList.Row.dimmed(List.of(owned), List.of(owned, Component.translatable(K + "settlement_note")), false, () -> {}));
            for (PersonalRow r : view.settlementOwned()) rows.add(row(r));
        }
        return rows;
    }

    private ScrollList.Row row(PersonalRow r) {
        Component name = displayName(r);
        Component state = stateLine(r);
        Component where = whereLine(r);
        Component badge = r.distance() >= 0 ? Component.translatable(K + "distance", r.distance()) : null;
        List<Component> tooltip = new ArrayList<>(List.of(name, state));
        boolean noDuty = r.role() == GuardRole.UNASSIGNED || r.role() == GuardRole.HOME;
        if (!noDuty) tooltip.add(dutyText(r));
        tooltip.add(where);
        if (r.distance() >= 0) tooltip.add(Component.translatable(K + "distance_line", r.distance()));
        GuardPanel.homeLine(r.assignment().home()).ifPresent(tooltip::add);
        if (r.follow().unfollowOffered()) tooltip.add(Component.translatable(G + "following_you"));
        if (!r.loaded()) tooltip.add(Component.translatable(G + "not_loaded"));
        return new ScrollList.Row(List.of(name, state, where), tooltip, noDuty ? null : Ui.roleIcon(r.role()), null, badge,
                r.guard().equals(selected), () -> select(r), 0, null, !r.loaded()).following(GuardPanel.showsFollowIcon(r.follow()));
    }

    /** The exact duty: "Camp post: Gate", "Camp area"; for a settlement guard the role's name (the view has no post or route names). */
    private Component dutyText(PersonalRow r) {
        List<Post> campPosts = view.camp().map(c -> c.posts()).orElse(List.of());
        DutyLabel.Label label = DutyLabel.of(r.role(), r.assignment().post(), r.assignment().route(), Optional.empty(), campPosts, r.place());
        if (label.kind() == DutyLabel.Kind.CAMP_POST && !label.named() && !r.place().isEmpty()) label = new DutyLabel.Label(label.kind(), r.place());
        return GuardPanel.dutyText(label, r.role());
    }

    private void select(PersonalRow r) {
        selected = r.guard();
        page = Page.MAIN;
        followFor = null;
        rebuildFromTop();
    }

    /** The name with its fixed number ("Ulf #2"), not the running index of the list. */
    private static Component displayName(PersonalRow r) {
        return Component.literal(GuardPanel.label(r.name(), r.assignment().number()));
    }

    /** "Following", or "Guarding camp · Camp post 1": the state first, so only a long place name gets cut. */
    private Component stateLine(PersonalRow r) {
        Component state = Component.translatable(K + "state." + PersonalRows.stateOf(r).key());
        if (r.kind() == GuardKind.SETTLEMENT_OWNED && !r.settlementName().isEmpty()) {
            return Component.translatable(K + "state_place", state, r.settlementName());
        }
        return r.place().isEmpty() ? state : Component.translatable(K + "state_place", state, r.place());
    }

    /** "x y z · Overworld": the dimension last, so only it can be cut. The distance is the badge at the row's right edge. */
    private static Component whereLine(PersonalRow r) {
        var pos = r.lastPos().pos();
        return Component.translatable(K + "row_pos", pos.getX(), pos.getY(), pos.getZ(),
                GuardPanel.dimensionName(r.lastPos().dimension().identifier()));
    }

    private PersonalRow selectedRow() {
        if (selected == null) return null;
        for (PersonalRow r : view.personal()) if (r.guard().equals(selected)) return r;
        for (PersonalRow r : view.settlementOwned()) if (r.guard().equals(selected)) return r;
        return null;
    }

    // ---- the controls of the selected guard (pinned at the bottom) -------------------------------------------------

    private int controls(int x, int y, int w, PersonalRow sel) {
        if (page == Page.BREAK) return breakConfirm(x, y + 2, w);
        if (sel == null) return Ui.text(this, x, y + 2, w, Component.translatable(K + "pick"), Theme.MUTED);
        y += 2;
        y = Ui.text(this, x, y, w, displayName(sel).copy().withStyle(ChatFormatting.BOLD), Theme.TEXT, 1);
        return switch (page) {
            case MAIN -> main(x, y, w, sel);
            case RENAME -> rename(x, y, w, sel);
            case DISMISS -> dismiss(x, y, w, sel);
            case CAMP -> camp(x, y, w, sel);
            case BREAK -> breakConfirm(x, y, w);
        };
    }

    /** One button of the grid. {@code why} is the tooltip of a greyed-out button. */
    private record Cmd(Component label, boolean enabled, Component why, Runnable run, SpriteButton.Variant variant, Component tip) {
        Cmd(String key, boolean enabled, Component why, Runnable run) {
            this(Component.translatable(K + "cmd." + key), enabled, why, run, SpriteButton.Variant.NORMAL, null);
        }

        Cmd red() {
            return new Cmd(label, enabled, why, run, SpriteButton.Variant.RED, tip);
        }

        Cmd tip(Component tip) {
            return new Cmd(label, enabled, why, run, variant, tip);
        }
    }

    private FollowState follow(PersonalRow r) {
        if (followFor != null && followFor != r) followFor = null;
        return followFor != null ? followExpected : r.follow();
    }

    private int main(int x, int y, int w, PersonalRow sel) {
        if (sel.kind() == GuardKind.SETTLEMENT_OWNED) {
            y = Ui.text(this, x, y, w, Component.translatable(K + "settlement_hint", sel.settlementName()), Theme.MUTED, 2);
            Component why = Component.translatable(K + (sel.loaded() ? "no_slot" : "not_loaded"));
            List<Cmd> owned = new ArrayList<>();
            owned.add(new Cmd("move_out", sel.mayMoveOut(), why, () -> act(new PersonalAction.MoveOut(sel.guard()))));
            owned.addAll(guardCmds(sel));
            return grid(x, y, w, owned);
        }
        UUID id = sel.guard();
        boolean loaded = sel.loaded();
        Component notLoaded = Component.translatable(K + "not_loaded");
        Component noOrders = Component.translatable(K + (loaded ? "no_orders" : "not_loaded"));
        Component noRank = Component.translatable(K + (loaded ? "no_rank" : "not_loaded"));
        List<Cmd> cmds = new ArrayList<>();
        boolean unfollow = follow(sel).unfollowOffered();
        boolean followOk = loaded && sel.maySimple() && (unfollow || sameDimension(sel));
        Component followWhy = loaded && sel.maySimple() ? Component.translatable(K + "other_dimension") : noOrders;
        cmds.add(new Cmd(unfollow ? "unfollow" : "follow", followOk, followWhy, () -> {
            act(unfollow ? new PersonalAction.Unfollow(id) : new PersonalAction.Follow(id));
            followFor = sel;
            followExpected = unfollow ? FollowState.NONE : FollowState.FOLLOWING_YOU;
            rebuild();
        }));
        cmds.add(new Cmd("stay", loaded && sel.maySimple(), noOrders, () -> act(new PersonalAction.Stay(id))));
        var camp = view.camp();
        boolean posts = camp.isPresent() && !camp.get().posts().isEmpty();
        cmds.add(new Cmd("camp", loaded && sel.maySimple() && camp.isPresent(), Component.translatable(K + (camp.isEmpty() && loaded ? "no_camp" : loaded ? "no_orders" : "not_loaded")), () -> {
            if (posts) {
                page = Page.CAMP;
                rebuildFromTop();
            } else {
                act(new PersonalAction.GuardCamp(id, Optional.empty()));
            }
        }));
        var board = view.nearBoard();
        boolean room = board.isPresent() && board.get().members() < board.get().cap();
        Component moveWhy = !loaded ? notLoaded : board.isEmpty() ? Component.translatable(K + "no_board")
                : Component.translatable(K + "settlement_full", board.get().members(), board.get().cap());
        Cmd moveIn = new Cmd("move_in", loaded && room, moveWhy, () -> act(new PersonalAction.MoveIn(id, board.get().pos())));
        cmds.add(board.isPresent() ? moveIn.tip(Component.translatable(K + "move_in_tip", board.get().settlementName())) : moveIn);
        cmds.add(new Cmd("rename", loaded && sel.mayFull(), noRank, () -> {
            name = sel.name();
            page = Page.RENAME;
            rebuildFromTop();
        }));
        cmds.add(new Cmd("dismiss", loaded && sel.mayFull(), noRank, () -> {
            page = Page.DISMISS;
            rebuildFromTop();
        }).red());
        cmds.addAll(guardCmds(sel));
        return grid(x, y, w, cmds);
    }

    /**
     * Unassign (only for a guard with a duty, with the order that gave it), Highlight (a guard near the client) and Select with
     * scroll (the scroll in a hand; works for unloaded guards too). The server decides; these only grey out what the row says.
     */
    private List<Cmd> guardCmds(PersonalRow sel) {
        List<Cmd> cmds = new ArrayList<>();
        UUID id = sel.guard();
        boolean territoryDuty = sel.role() == GuardRole.AREA || sel.role() == GuardRole.POST || sel.role() == GuardRole.PATROL;
        if (territoryDuty || sel.role().isCamp()) {
            boolean may = sel.loaded() && (territoryDuty ? sel.mayFull() : sel.maySimple());
            Component why = Component.translatable(K + (!sel.loaded() ? "not_loaded" : territoryDuty ? "no_rank" : "no_orders"));
            cmds.add(new Cmd("unassign", may, why, () -> act(new PersonalAction.Unassign(id))));
        }
        boolean near = sel.loaded() && GuardPanel.nearClient(sel.entityId());
        cmds.add(new Cmd("highlight", near, Component.translatable(G + "highlight.far"), () -> {
            if (GuardPanel.nearClient(sel.entityId())) GuardHighlight.highlight(sel.entityId());
        }));
        cmds.add(new Cmd("select", GuardPanel.holdsScroll(), Component.translatable(G + "select.no_scroll"), () -> {
            send(new GuardFocusPayload(Optional.of(id)));
            onClose();
        }));
        return cmds;
    }

    private int grid(int x, int y, int w, List<Cmd> cmds) {
        return grid(x, y, w, cmds, false);
    }

    /**
     * Buttons in 3 columns when the labels fit, else 2 or 1; each row is as high as a button. With {@code flow}, buttons
     * sized to their labels share one row when they all fit (spare width spread evenly), as {@link Ui#buttons} does.
     */
    private int grid(int x, int y, int w, List<Cmd> cmds, boolean flow) {
        if (flow) {
            int total = 2 * (cmds.size() - 1);
            for (Cmd c : cmds) total += Ui.widthFor(font, c.label());
            if (total <= w) {
                int spare = (w - total) / cmds.size();
                int bx = x;
                for (int i = 0; i < cmds.size(); i++) {
                    Cmd c = cmds.get(i);
                    int width = i == cmds.size() - 1 ? x + w - bx : Ui.widthFor(font, c.label()) + spare;
                    place(c, bx, y, width);
                    bx += width + 2;
                }
                return y + Ui.ROW_PITCH;
            }
        }
        int widest = 0;
        for (Cmd c : cmds) widest = Math.max(widest, font.width(c.label()) + 12);
        int cols = Math.max(1, Math.min(3, Math.min(cmds.size(), (w + 2) / (widest + 2))));
        int bw = (w - 2 * (cols - 1)) / cols;
        for (int i = 0; i < cmds.size(); i++) {
            Cmd c = cmds.get(i);
            int col = i % cols;
            int width = col == cols - 1 ? w - col * (bw + 2) : bw;
            place(c, x + col * (bw + 2), y + (i / cols) * Ui.ROW_PITCH, width);
        }
        return y + ((cmds.size() + cols - 1) / cols) * Ui.ROW_PITCH;
    }

    private void place(Cmd c, int bx, int by, int width) {
        SpriteButton b = new SpriteButton(font, bx, by, width, Ui.BUTTON_H, c.label(), c.variant(), btn -> c.run().run());
        b.active = c.enabled();
        if (!c.enabled()) b.whyNot(c.why());
        else if (c.tip() != null) b.setTooltip(Tooltip.create(c.tip()));
        add(b);
    }

    private int rename(int x, int y, int w, PersonalRow sel) {
        FocusEditBox box = new FocusEditBox(font, x, y, w, Ui.BUTTON_H, Component.translatable(G + "name_field"));
        box.setMaxLength(Limits.NAME_LENGTH);
        box.setHint(Component.translatable(G + "name_hint"));
        box.setValue(name);
        box.setResponder(v -> name = v);
        add(box);
        y += Ui.ROW_PITCH + 2;
        return Ui.buttons(this, x, y, w, List.of(
                new Ui.Btn(Component.translatable(G + "save"), b -> {
                    page = Page.MAIN;
                    act(new PersonalAction.Rename(sel.guard(), Limits.clampName(name)));
                    rebuildFromTop();
                }).variant(SpriteButton.Variant.GREEN),
                new Ui.Btn(Component.translatable(G + "cancel"), b -> back()).variant(SpriteButton.Variant.GREY)));
    }

    /** "Dismiss <name> to stray? It leaves your service." with Yes and No; nothing is sent before Yes. */
    private int dismiss(int x, int y, int w, PersonalRow sel) {
        Component who = displayName(sel);
        y = Ui.text(this, x, y, w, Component.translatable(K + "dismiss_confirm", who), Theme.NEGATIVE, 3);
        return Ui.buttons(this, x, y, w, List.of(
                new Ui.Btn(Component.translatable(K + "yes"), b -> {
                    page = Page.MAIN;
                    selected = null;
                    act(new PersonalAction.Dismiss(sel.guard()));
                    rebuildFromTop();
                }).variant(SpriteButton.Variant.RED),
                new Ui.Btn(Component.translatable(K + "no"), b -> back()).variant(SpriteButton.Variant.GREY)));
    }

    /** Which camp spot: the camp area, or one of the posts (names are cut, the tooltip has them whole). */
    private int camp(int x, int y, int w, PersonalRow sel) {
        y = Ui.text(this, x, y, w, Component.translatable(K + "camp_pick"), Theme.MUTED, 1);
        List<Cmd> cmds = new ArrayList<>();
        cmds.add(new Cmd("camp_area", true, null, () -> {
            page = Page.MAIN;
            act(new PersonalAction.GuardCamp(sel.guard(), Optional.empty()));
            rebuildFromTop();
        }));
        List<Post> posts = view.camp().map(c -> c.posts()).orElse(List.of());
        for (int i = 0; i < posts.size(); i++) {
            Post p = posts.get(i);
            Component full = Component.literal(DisplayNames.post(p.name(), i));
            Component shown = full;
            int room = Math.max(40, (w - 4) / 3 - 14);
            if (font.width(full) > room) shown = Component.literal(font.plainSubstrByWidth(full.getString(), room - font.width("\u2026")) + "\u2026");
            // One guard per post: a post another guard holds is greyed out with its holder; the guard's own stays free.
            Optional<String> holder = sel.assignment().post().filter(p.id()::equals).isPresent() ? Optional.empty()
                    : PostSlots.campHolder(p.id(), sel.guard(), view.personal(), Component.translatable("entity.guardvillagers.guard").getString());
            Cmd cmd = new Cmd(shown, holder.isEmpty(), holder.map(h -> Component.translatable(G + "post_taken", h)).orElse(null), () -> {
                page = Page.MAIN;
                act(new PersonalAction.GuardCamp(sel.guard(), Optional.of(p.id())));
                rebuildFromTop();
            }, SpriteButton.Variant.NORMAL, full);
            cmds.add(cmd);
        }
        cmds.add(new Cmd(Component.translatable(G + "cancel"), true, null, this::back, SpriteButton.Variant.GREY, null));
        return grid(x, y, w, cmds);
    }

    private void back() {
        page = Page.MAIN;
        rebuildFromTop();
    }
}

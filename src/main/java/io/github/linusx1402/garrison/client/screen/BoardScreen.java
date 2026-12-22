package io.github.linusx1402.garrison.client.screen;

import io.github.linusx1402.garrison.block.GarrisonBoardBlock;
import io.github.linusx1402.garrison.model.AreaEntry;
import io.github.linusx1402.garrison.model.CircleArea;
import io.github.linusx1402.garrison.model.Limits;
import io.github.linusx1402.garrison.model.Post;
import io.github.linusx1402.garrison.model.RectArea;
import io.github.linusx1402.garrison.network.BatonAction;
import io.github.linusx1402.garrison.network.BatonActionPayload;
import io.github.linusx1402.garrison.network.BoardAction;
import io.github.linusx1402.garrison.network.BoardActionPayload;
import io.github.linusx1402.garrison.network.BoardSnapshot;
import io.github.linusx1402.garrison.network.BoardViewPayload;
import io.github.linusx1402.garrison.network.GuardEntry;
import io.github.linusx1402.garrison.network.NetLimits;
import io.github.linusx1402.garrison.network.TerritoryEntry;
import io.github.linusx1402.garrison.network.TrustEntry;
import io.github.linusx1402.garrison.reputation.RankProgress;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;

/**
 * The Garrison Board: standing, guards, territories and trust. Built from the newest {@link BoardViewPayload};
 * every action goes to the server, whose answer (a result and a fresh snapshot) redraws the screen.
 */
public final class BoardScreen extends GarrisonScreen {
    private static final String K = "screen.guardvillagersgarrison.board.";
    private static final int REFRESH_TICKS = 100;

    enum Tab { STANDING, GUARDS, TERRITORIES, TRUST }

    private BoardViewPayload view;
    private Tab tab = Tab.STANDING;
    private Integer selectedGuard;
    private UUID selectedTerritory;
    private final GuardPanel.State guardState = new GuardPanel.State();
    private String createName = "";
    private String renameName = "";
    private String trustName = "";
    private boolean confirmDelete;
    private int ticks;

    BoardScreen(BoardViewPayload view) {
        super(Component.translatable(K + "title"), 340, 232);
        this.view = view;
    }

    public net.minecraft.core.BlockPos boardPos() {
        return view.boardPos();
    }

    /** A newer snapshot for this board. Keeps the tab, scroll offsets and selections that still make sense. */
    public void refresh(BoardViewPayload fresh) {
        view = fresh;
        BoardSnapshot s = fresh.snapshot();
        if (selectedGuard != null && s.guards().stream().noneMatch(g -> g.entityId() == selectedGuard)) selectedGuard = null;
        if (selectedTerritory != null && s.territories().stream().noneMatch(t -> t.territory().id().equals(selectedTerritory))) {
            selectedTerritory = null;
            confirmDelete = false;
        }
        rebuild();
    }

    private BoardSnapshot snap() {
        return view.snapshot();
    }

    @Override
    protected boolean isGone() {
        var mc = minecraft;
        if (mc.level == null || mc.player == null) return true;
        if (!(mc.level.getBlockState(view.boardPos()).getBlock() instanceof GarrisonBoardBlock)) return true;
        return mc.player.distanceToSqr(Vec3.atCenterOf(view.boardPos())) > NetLimits.BOARD_REACH * NetLimits.BOARD_REACH;
    }

    @Override
    public void tick() {
        super.tick();
        // Guards move and change on the server without telling us; ask for a fresh view now and then.
        if (++ticks % REFRESH_TICKS == 0) send(new BoardActionPayload(view.boardPos(), new BoardAction.Refresh()));
    }

    private void act(BoardAction action) {
        send(new BoardActionPayload(view.boardPos(), action));
    }

    @Override
    protected int buildHeader() {
        int x = cx;
        for (Tab t : Tab.values()) {
            Component label = Component.translatable(K + "tab." + t.name().toLowerCase(Locale.ROOT));
            int w = Ui.widthFor(font, label);
            if (t == tab) {
                add(Ui.selected(label, x, py + Theme.BELOW_TITLE, w, 16));
            } else {
                add(Ui.button(label, x, py + Theme.BELOW_TITLE, w, 16, b -> {
                    tab = t;
                    confirmDelete = false;
                    rebuildFromTop();
                }));
            }
            x += w + 2;
        }
        return py + Theme.BELOW_TITLE + 20;
    }

    @Override
    protected void buildContent() {
        switch (tab) {
            case STANDING -> standing();
            case GUARDS -> guards();
            case TERRITORIES -> territories();
            case TRUST -> trust();
        }
    }

    /** The reputation bar; a widget so it scrolls with the content. The numbers are in the text above it. */
    private static final class Bar extends AbstractWidget {
        private final double fraction;

        Bar(int x, int y, int w, double fraction, Component narration) {
            super(x, y, w, 10, narration);
            this.fraction = fraction;
            this.active = false;
        }

        @Override
        protected void extractWidgetRenderState(GuiGraphicsExtractor graphics) {
            graphics.fill(getX(), getY(), getX() + width, getY() + 10, 0xFF8B8B8B);
            graphics.fill(getX() + 1, getY() + 1, getX() + width - 1, getY() + 9, 0xFF000000);
            graphics.fill(getX() + 2, getY() + 2, getX() + 2 + (int) ((width - 4) * fraction), getY() + 8, 0xFF55FF55);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }
    }

    // ---- standing

    private void standing() {
        RankProgress r = snap().rank();
        int y = contentTop;
        Component reputation = Component.translatable(K + "reputation", Ui.number(r.reputation()), Ui.number(r.threshold()),
                Component.translatable(r.reputationMet() ? K + "reached" : K + "not_yet"));
        y = Ui.text(this, cx, y, cw, reputation);
        add(new Bar(cx, y, cw, r.threshold() <= 0 ? 1 : Math.max(0, Math.min(1, r.reputation() / r.threshold())), reputation));
        y += 14;
        y = Ui.text(this, cx, y, cw, Component.translatable(K + "service",
                Component.translatable(r.serviceMet() ? K + "reached" : K + "not_yet"), r.kills(), r.requiredKills(),
                Component.translatable(r.raidWon() ? K + "yes" : K + "no")));
        Component rank = r.commander() ? Component.translatable(K + "rank_commander")
                : r.mayConfirm() ? Component.translatable(K + "rank_ready") : Component.translatable(K + "rank_none");
        y = Ui.text(this, cx, y, cw, Component.translatable(K + "rank", rank));
        y = Ui.text(this, cx, y, cw, Component.translatable(K + "settlement", Component.translatable(K + "kind." + snap().kind().getSerializedName()),
                snap().centre().getX(), snap().centre().getY(), snap().centre().getZ()));
        y = Ui.text(this, cx, y + 2, cw, Component.translatable(K + "how"));
        Component why = r.commander() ? Component.translatable(K + "confirm_done") : Component.translatable(K + "confirm_blocked");
        Ui.buttons(this, cx, y + 2, cw, List.of(new Ui.Btn(Component.translatable(K + "confirm"), !r.commander() && r.mayConfirm(), why,
                b -> act(new BoardAction.ConfirmRank()))));
    }

    // ---- columns

    private int listW() {
        return cw * 45 / 100;
    }

    private int detailX() {
        return cx + listW() + 6;
    }

    private int detailW() {
        return cw - listW() - 6;
    }

    // ---- guards

    private void guards() {
        BoardSnapshot s = snap();
        int listW = listW();
        int y = Ui.text(this, cx, contentTop, listW, Component.translatable(K + "guards_header", s.guards().size()));
        y = Ui.text(this, cx, y, listW, Component.translatable(K + "guards_note"));
        List<ScrollList.Row> rows = new ArrayList<>();
        for (GuardEntry g : s.guards()) {
            boolean selected = selectedGuard != null && selectedGuard == g.entityId();
            rows.add(new ScrollList.Row(GuardPanel.rowLines(g, s.territories()), GuardPanel.rowTooltip(g, s.territories()), Ui.roleIcon(g.role()), selected, () -> {
                selectedGuard = g.entityId();
                rebuildFromTop();
            }));
        }
        if (rows.isEmpty()) Ui.text(this, cx, y, listW, Component.translatable(K + "no_guards"));
        else list("guards", cx, y, listW, 33, rows);
        GuardEntry chosen = selectedGuard == null ? null : s.guards().stream().filter(g -> g.entityId() == selectedGuard).findFirst().orElse(null);
        if (chosen == null) Ui.text(this, detailX(), contentTop, detailW(), Component.translatable(K + "pick_guard"));
        else GuardPanel.build(this, detailX(), contentTop, detailW(), chosen, s.territories(), Optional.of(view.boardPos()), guardState);
    }

    // ---- territories

    private void territories() {
        BoardSnapshot s = snap();
        boolean commander = s.rank().commander();
        int listW = listW();
        int y = contentTop;
        EditBox create = new EditBox(font, cx, y, listW, Ui.BUTTON_H, Component.translatable(K + "create_field"));
        create.setMaxLength(Limits.NAME_LENGTH);
        create.setHint(Component.translatable(K + "create_hint"));
        create.setValue(createName);
        create.setResponder(v -> createName = v);
        create.setEditable(commander);
        add(create);
        y = Ui.buttons(this, cx, y + Ui.ROW_PITCH, listW, List.of(new Ui.Btn(Component.translatable(K + "create"), commander,
                Component.translatable(K + "need_rank"), b -> {
                    act(new BoardAction.CreateTerritory(Limits.clampName(createName)));
                    createName = "";
                })));
        List<ScrollList.Row> rows = new ArrayList<>();
        for (TerritoryEntry t : s.territories()) {
            boolean selected = t.territory().id().equals(selectedTerritory);
            rows.add(new ScrollList.Row(List.of(Component.literal(t.territory().name())), List.of(Component.literal(t.territory().name())), null, selected, () -> {
                selectedTerritory = t.territory().id();
                confirmDelete = false;
                renameName = t.territory().name();
                rebuildFromTop();
            }));
        }
        if (rows.isEmpty()) Ui.text(this, cx, y, listW, Component.translatable(K + "no_territories"));
        else list("territories", cx, y, listW, 15, rows);
        TerritoryEntry chosen = s.territories().stream().filter(t -> t.territory().id().equals(selectedTerritory)).findFirst().orElse(null);
        if (chosen == null) Ui.text(this, detailX(), contentTop, detailW(), Component.translatable(K + "pick_territory"));
        else territoryDetail(chosen, s, detailX(), detailW());
    }

    private void territoryDetail(TerritoryEntry entry, BoardSnapshot s, int x, int w) {
        var t = entry.territory();
        int y = Ui.text(this, x, contentTop, w, Component.literal(t.name()));
        y = Ui.text(this, x, y, w, Component.translatable(K + "owner", entry.ownerName().isEmpty() ? Component.translatable(K + "unknown") : Component.literal(entry.ownerName())));
        y = Ui.text(this, x, y, w, Component.translatable(K + "counts", t.areas().size(), t.posts().size(), t.patrol().size()));
        Component denied = Component.translatable(K + "may_not_edit");
        EditBox rename = new EditBox(font, x, y, w, Ui.BUTTON_H, Component.translatable(K + "rename_field"));
        rename.setMaxLength(Limits.NAME_LENGTH);
        rename.setValue(renameName);
        rename.setResponder(v -> renameName = v);
        rename.setEditable(entry.mayEdit());
        add(rename);
        y += Ui.ROW_PITCH;
        boolean active = s.activeTerritory().filter(t.id()::equals).isPresent();
        y = Ui.buttons(this, x, y, w, List.of(
                new Ui.Btn(Component.translatable(K + "rename"), entry.mayEdit(), denied, b -> act(new BoardAction.RenameTerritory(t.id(), Limits.clampName(renameName)))),
                new Ui.Btn(Component.translatable(active ? K + "baton_active" : K + "baton"), s.hasBaton() && entry.mayEdit(),
                        Component.translatable(s.hasBaton() ? K + "may_not_edit" : K + "need_baton"), b -> act(new BoardAction.SelectTerritory(t.id()))),
                new Ui.Btn(Component.translatable(confirmDelete ? K + "delete_confirm" : K + "delete"), entry.mayEdit(), denied, b -> {
                    if (confirmDelete) {
                        confirmDelete = false;
                        selectedTerritory = null;
                        act(new BoardAction.DeleteTerritory(t.id()));
                    } else {
                        confirmDelete = true;
                        rebuild();
                    }
                })));
        Component removeWhy = Component.translatable(s.hasBaton() ? K + "may_not_edit" : K + "need_baton");
        boolean mayRemove = s.hasBaton() && entry.mayEdit();
        if (t.areas().isEmpty() && t.posts().isEmpty()) {
            Ui.text(this, x, y, w, Component.translatable(K + "nothing_marked"));
            return;
        }
        for (AreaEntry a : t.areas()) {
            Component label = Component.translatable(K + "area." + a.area().type().name().toLowerCase(Locale.ROOT), areaArgs(a));
            y = entryRow(x, y, w, label, mayRemove, removeWhy, () -> removeFromTerritory(t.id(), new BatonAction.RemoveArea(a.id())));
        }
        for (Post p : t.posts()) {
            Component label = Component.translatable(K + "post", p.pos().getX(), p.pos().getY(), p.pos().getZ());
            y = entryRow(x, y, w, label, mayRemove, removeWhy, () -> removeFromTerritory(t.id(), new BatonAction.RemovePost(p.id())));
        }
    }

    /** A wrapped line with a small remove button next to it. Returns the y below. */
    private int entryRow(int x, int y, int w, Component label, boolean enabled, Component why, Runnable remove) {
        int bw = 14;
        var text = new net.minecraft.client.gui.components.MultiLineTextWidget(x, y + 3, label, font).setMaxWidth(w - bw - 4);
        add(text);
        Button b = Button.builder(Component.literal("x"), x2 -> remove.run()).bounds(x + w - bw, y, bw, bw)
                .createNarration(s -> Component.translatable(K + "remove_narration", label)).build();
        b.active = enabled;
        b.setTooltip(net.minecraft.client.gui.components.Tooltip.create(enabled ? Component.translatable(K + "remove_narration", label) : why));
        add(b);
        return y + Math.max(bw, text.getHeight() + 3) + 3;
    }

    private static Object[] areaArgs(AreaEntry entry) {
        return switch (entry.area()) {
            case RectArea r -> new Object[] {r.sizeX(), r.sizeY(), r.sizeZ(), r.minX(), r.minY(), r.minZ()};
            case CircleArea c -> new Object[] {c.radius(), c.maxY() - c.minY() + 1, c.centerX(), c.centerZ()};
        };
    }

    /** Baton edits answer with the baton state only, so ask for a fresh board view right after. */
    private void removeFromTerritory(UUID territory, BatonAction action) {
        send(new BatonActionPayload(territory, action));
        act(new BoardAction.Refresh());
    }

    // ---- trust

    private void trust() {
        BoardSnapshot s = snap();
        boolean commander = s.rank().commander();
        int y = Ui.text(this, cx, contentTop, cw, Component.translatable(K + "trust_header", s.trusted().size(), NetLimits.TRUSTED_PLAYERS));
        y = Ui.text(this, cx, y, cw, Component.translatable(K + "trust_what"));
        EditBox box = new EditBox(font, cx, y, cw, Ui.BUTTON_H, Component.translatable(K + "trust_field"));
        box.setMaxLength(Limits.NAME_LENGTH);
        box.setHint(Component.translatable(K + "trust_hint"));
        box.setValue(trustName);
        box.setResponder(v -> trustName = v);
        box.setEditable(commander);
        add(box);
        y = Ui.buttons(this, cx, y + Ui.ROW_PITCH, cw, List.of(new Ui.Btn(Component.translatable(K + "trust_add"), commander,
                Component.translatable(K + "need_rank"), b -> {
                    act(new BoardAction.AddTrust(Limits.clampName(trustName)));
                    trustName = "";
                })));
        if (s.trusted().isEmpty()) {
            Ui.text(this, cx, y, cw, Component.translatable(K + "trust_none"));
            return;
        }
        for (TrustEntry t : s.trusted()) {
            Component name = t.name().isEmpty() ? Component.translatable(K + "unknown") : Component.literal(t.name());
            var text = new net.minecraft.client.gui.components.MultiLineTextWidget(cx, y + 3, name, font).setMaxWidth(cw - 18);
            add(text);
            Button b = Button.builder(Component.literal("x"), x2 -> act(new BoardAction.RemoveTrust(t.player()))).bounds(cx + cw - 14, y, 14, 14)
                    .createNarration(n -> Component.translatable(K + "trust_remove_narration", name)).build();
            b.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable(K + "trust_remove_narration", name)));
            add(b);
            y += Math.max(14, text.getHeight() + 3) + 3;
        }
    }
}

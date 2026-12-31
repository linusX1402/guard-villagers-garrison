package io.github.linusx1402.garrison.client.screen;

import io.github.linusx1402.garrison.block.GarrisonBoardBlock;
import io.github.linusx1402.garrison.network.BoardAction;
import io.github.linusx1402.garrison.network.BoardActionPayload;
import io.github.linusx1402.garrison.network.BoardSnapshot;
import io.github.linusx1402.garrison.network.BoardViewPayload;
import io.github.linusx1402.garrison.network.NetLimits;
import java.util.Locale;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;

/**
 * The Scribe's Desk (class and registry id still say board): a hub with a page each for standing, guards, territories, trust, the settlement and help. Built from the
 * newest {@link BoardViewPayload}; every action goes to the server, whose answer (a result and a fresh snapshot)
 * redraws the screen. The pages live in the {@code Board*Page} classes; this class owns the frame and the navigation.
 */
public final class BoardScreen extends GarrisonScreen {
    private static final String K = BoardContext.K;
    private static final int REFRESH_TICKS = 100;

    enum Page {
        HOME, LAND, GUARDS, TERRITORIES, PLAYERS, SETTLEMENT, STANDING, HELP;

        /** Lang key part of this page ({@code board.menu.<key>}). */
        String key() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    private final BoardContext ctx;
    private Page page = Page.HOME;
    private int ticks;

    BoardScreen(BoardViewPayload view) {
        super(Component.translatable(K + "title"), 420, 360);
        this.ctx = new BoardContext(this, view);
    }

    public net.minecraft.core.BlockPos boardPos() {
        return ctx.view.boardPos();
    }

    /** A newer snapshot for this board. Keeps the page, scroll offsets and selections that still make sense. */
    public void refresh(BoardViewPayload fresh) {
        ctx.view = fresh;
        // A fresh view also ends an Apply that got no answer; marks that were applied are no longer legal and drop out.
        ctx.landApplying = false;
        BoardSnapshot s = fresh.snapshot();
        if (ctx.selectedGuard != null && s.guards().stream().noneMatch(g -> g.entityId() == ctx.selectedGuard)) ctx.selectedGuard = null;
        if (ctx.selectedUnloaded != null && s.members().unloaded().stream().noneMatch(r -> r.guard().equals(ctx.selectedUnloaded))) ctx.selectedUnloaded = null;
        if (ctx.selectedTerritory != null && s.territories().stream().noneMatch(t -> t.territory().id().equals(ctx.selectedTerritory))) {
            ctx.selectedTerritory = null;
            ctx.confirmDelete = false;
        }
        if (page == Page.PLAYERS && !ctx.hasPlayersPage()) {
            open(Page.HOME);
            return;
        }
        rebuild();
    }

    /** The answer to Apply arrives before the fresh snapshot: success clears the marks, a refusal keeps them. */
    @Override
    void showResult(io.github.linusx1402.garrison.network.ActionResultPayload result) {
        if (ctx.landApplying) {
            ctx.landApplying = false;
            if (result.success()) ctx.clearLandMarks();
        }
        super.showResult(result);
    }

    @Override
    void onRefused() {
        ctx.guardState.clearFollow();
        rebuild();
    }

    @Override
    public void removed() {
        ctx.terrain.close();
        super.removed();
    }

    void open(Page next) {
        page = next;
        ctx.picker = null;
        ctx.pickerScroll = 0;
        ctx.confirmDelete = false;
        ctx.confirmDissolve = false;
        ctx.confirmAbandon = false;
        ctx.confirmUpgrade = false;
        rebuildFromTop();
    }

    @Override
    protected Component titleText() {
        if (page == Page.HOME) {
            String name = ctx.snap().settlement().name();
            return name.isEmpty() ? title : Component.translatable(K + "home_title", name);
        }
        return Component.translatable(K + "page_title", Component.translatable(K + "menu." + page.key()));
    }

    @Override
    protected boolean hasBack() {
        return page != Page.HOME;
    }

    @Override
    protected void onBack() {
        open(Page.HOME);
    }

    /** Escape on a sub-page goes back to the hub; on the hub it closes. */
    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        if (event.isEscape() && page != Page.HOME) {
            open(Page.HOME);
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    protected boolean isGone() {
        var mc = minecraft;
        BoardViewPayload view = ctx.view;
        if (mc.level == null || mc.player == null) return true;
        if (!(mc.level.getBlockState(view.boardPos()).getBlock() instanceof GarrisonBoardBlock)) return true;
        return mc.player.distanceToSqr(Vec3.atCenterOf(view.boardPos())) > NetLimits.BOARD_REACH * NetLimits.BOARD_REACH;
    }

    @Override
    public void tick() {
        super.tick();
        // Guards move and change on the server without telling us; ask for a fresh view now and then.
        if (++ticks % REFRESH_TICKS == 0) send(new BoardActionPayload(ctx.view.boardPos(), new BoardAction.Refresh()));
    }

    @Override
    protected int buildHeader() {
        return py + Theme.BELOW_TITLE;
    }

    /** The Land page's map takes the height that is there; the layout would change if the panel shrank around it. */
    @Override
    protected boolean fillsPanel() {
        return page == Page.LAND;
    }

    @Override
    protected void buildContent() {
        switch (page) {
            case HOME -> BoardHomePage.build(ctx);
            case LAND -> BoardLandPage.build(ctx);
            case STANDING -> BoardStandingPage.build(ctx);
            case GUARDS -> BoardGuardsPage.build(ctx);
            case TERRITORIES -> BoardTerritoriesPage.build(ctx);
            case PLAYERS -> BoardPlayersPage.build(ctx);
            case SETTLEMENT -> BoardSettlementPage.build(ctx);
            case HELP -> io.github.linusx1402.garrison.client.screen.help.HelpBook.build(this, ctx.helpState,
                    new io.github.linusx1402.garrison.client.screen.help.HelpContext(ctx.snap().rank()), ctx.x(), ctx.top(), ctx.w());
        }
    }
}

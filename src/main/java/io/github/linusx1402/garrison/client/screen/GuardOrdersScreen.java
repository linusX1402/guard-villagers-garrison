package io.github.linusx1402.garrison.client.screen;

import io.github.linusx1402.garrison.network.GuardOrdersSnapshot;
import io.github.linusx1402.garrison.network.GuardOrdersViewPayload;
import io.github.linusx1402.garrison.network.NetLimits;
import java.util.Optional;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;

/** Orders for one guard (sneak + right-click): follow, stay, set home and, with the rank, territory, role and post. */
public final class GuardOrdersScreen extends GarrisonScreen {
    private GuardOrdersSnapshot snapshot;
    private final GuardPanel.State state = new GuardPanel.State();

    GuardOrdersScreen(GuardOrdersViewPayload view) {
        super(Component.translatable("screen.guardvillagersgarrison.orders.title"), 340, 360);
        this.snapshot = view.snapshot();
    }

    public int guardId() {
        return snapshot.guard().entityId();
    }

    public void refresh(GuardOrdersViewPayload fresh) {
        snapshot = fresh.snapshot();
        rebuild();
    }

    @Override
    protected boolean isGone() {
        var mc = minecraft;
        if (mc.level == null || mc.player == null) return true;
        Entity guard = mc.level.getEntity(snapshot.guard().entityId());
        if (guard == null || !guard.isAlive() || guard.isRemoved()) return true;
        return mc.player.distanceToSqr(guard) > NetLimits.GUARD_REACH * NetLimits.GUARD_REACH;
    }

    @Override
    void onRefused() {
        state.clearFollow();
        rebuild();
    }

    @Override
    protected boolean hasBack() {
        return state.page != GuardPanel.Page.MAIN;
    }

    @Override
    protected void onBack() {
        state.page = GuardPanel.Page.MAIN;
        rebuildFromTop();
    }

    @Override
    protected int buildHeader() {
        return py + Theme.BELOW_TITLE;
    }

    @Override
    protected void buildContent() {
        GuardPanel.build(this, cx, contentTop, cw, snapshot.guard(), snapshot.territories(), Optional.empty(), state);
    }
}

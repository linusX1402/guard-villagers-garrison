package io.github.linusx1402.garrison.client.screen;

import io.github.linusx1402.garrison.client.screen.widget.EffectRow;
import io.github.linusx1402.garrison.client.screen.widget.HeartRow;
import io.github.linusx1402.garrison.client.screen.widget.IconButton;
import io.github.linusx1402.garrison.client.screen.widget.InkText;
import io.github.linusx1402.garrison.client.screen.widget.LineClipped;
import io.github.linusx1402.garrison.menu.GuardMenu;
import io.github.linusx1402.garrison.network.ActionResultPayload;
import io.github.linusx1402.garrison.network.GuardOrdersSnapshot;
import io.github.linusx1402.garrison.network.ClientCache;
import io.github.linusx1402.garrison.network.GuardOrdersViewPayload;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

/**
 * The guard screen (right-click on a guard): the six gear slots and the player's inventory on the left, the guard's
 * orders card ({@link GuardPanel}: role, owner or settlement, follow state and the actions the viewer may give) on the
 * right. Without edit access the gear slots are greyed with a lock and refuse every click (the server refuses them too;
 * this is only the look). The card column scrolls when its content is taller than the room.
 */
public final class GuardScreen extends AbstractContainerScreen<GuardMenu> implements Host {
    private static final int LEFT = 174;
    private static final int FULL_W = 360;
    private static final int WINDOW_MARGIN = 8;
    private static final int STRIP = 12;
    private static final int SCROLL_STEP = 18;
    private static final int STATUS_H = 20;
    // Preview box, relative to the panel: armour column ends at x 24 (+1 frame), hand slots start at x 152 (-1 frame);
    // y runs from the first gear slot (31) down; the note line sits under it, above the inventory label (y 106).
    private static final int PREVIEW_W = 64;
    private static final int PREVIEW_H = 54;
    private static final int PREVIEW_X = 25 + (151 - 25 - PREVIEW_W) / 2;
    private static final int PREVIEW_Y = GuardMenu.GEAR_Y;
    private static final int IMAGE_H = GuardMenu.INV_Y + 76 + 8;

    /** Panel width: 360, or less in a narrow window; set in {@link #init()} (imageWidth is final). */
    private int pw = FULL_W;
    private boolean shownEditable;
    private GuardOrdersSnapshot snapshot;
    private final GuardPanel.State state = new GuardPanel.State();
    private Component status = Component.empty();
    private int statusColour = Theme.TEXT;

    private int cardX, cardW, contentTop, contentBottom;
    private int contentScroll;
    private boolean collecting;
    private boolean fixedMode;
    private boolean footerCollecting;
    private final List<AbstractWidget> content = new ArrayList<>();
    private final List<AbstractWidget> fixedWidgets = new ArrayList<>();
    private final List<AbstractWidget> footerPending = new ArrayList<>();
    private final List<List<AbstractWidget>> groups = new ArrayList<>();

    public GuardScreen(GuardMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, FULL_W, IMAGE_H);
        this.snapshot = menu.snapshot();
    }

    public int guardId() {
        return menu.guardId();
    }

    public void refresh(GuardOrdersViewPayload fresh) {
        snapshot = fresh.snapshot();
        rebuild();
    }

    /** The server answered an action: shown under the card; a refusal puts the follow button back. */
    public void showResult(ActionResultPayload result) {
        if (!result.success()) state.clearFollow();
        Component message = result.message();
        status = result.success()
                ? Component.translatable("screen.guardvillagersgarrison.status.ok", message.getString().isEmpty() ? Component.translatable("screen.guardvillagersgarrison.status.done") : message)
                : Component.translatable("screen.guardvillagersgarrison.status.refused", message);
        statusColour = result.success() ? Theme.TEXT : Theme.NEGATIVE;
        rebuild();
    }

    private boolean editable() {
        return minecraft != null && minecraft.player != null && menu.editableFor(minecraft.player);
    }

    @Override
    protected void init() {
        // imageWidth is final in the superclass; the panel is as wide as the window allows up to 360.
        pw = Math.min(FULL_W, width - WINDOW_MARGIN);
        super.init();
        leftPos = (width - pw) / 2;
        updateSlotWidgets();
        shownEditable = editable();
        content.clear();
        fixedWidgets.clear();
        footerPending.clear();
        groups.clear();
        int px = leftPos, py = topPos;
        cardX = px + LEFT;
        cardW = pw - LEFT - 8 - STRIP;
        int closeSize = Theme.CLOSE_SIZE;
        int barY = py + Theme.TITLE_BAR_Y;
        int closeX = px + pw - Theme.PANEL_BORDER + 1 - 3 - closeSize;
        addRenderableWidget(new IconButton(IconButton.Kind.CLOSE, closeX, barY + (Theme.TITLE_BAR_H - closeSize) / 2, closeSize,
                Component.translatable("screen.guardvillagersgarrison.close"), b -> onClose()));
        int titleX = px + Theme.BANNER_X + Theme.BANNER_W + 8;
        addRenderableWidget(new InkText(font, titleX, barY + (Theme.TITLE_BAR_H - 8) / 2 + 1, closeX - 4 - titleX, title, Theme.TITLE).shadow(true).maxLines(1));

        // Left column: the 3D guard between the armour column and the hand slots, the read-only note under it, and the
        // label for the inventory.
        addRenderableWidget(new InkText(font, px + GuardMenu.INV_X, py + GuardMenu.INV_Y - 11, 120,
                Component.translatable("container.inventory"), Theme.TEXT).maxLines(1));
        InkText storeLabel = new InkText(font, px + GuardMenu.INV_X, py + GuardMenu.STORE_Y - 11, PREVIEW_X - GuardMenu.INV_X - 2,
                Component.translatable("screen.guardvillagersgarrison.guard.store"), Theme.TEXT).maxLines(1);
        storeLabel.setTooltip(Tooltip.create(Component.translatable("screen.guardvillagersgarrison.guard.store.tooltip")));
        addRenderableWidget(storeLabel);
        int previewX = px + PREVIEW_X;
        addRenderableWidget(new GuardPreviewWidget(previewX, py + PREVIEW_Y, PREVIEW_W, PREVIEW_H, snapshot.guard()));
        if (!shownEditable) {
            InkText hint = new InkText(font, previewX - 20, py + PREVIEW_Y + PREVIEW_H + 3, PREVIEW_W + 40,
                    Component.translatable("screen.guardvillagersgarrison.guard.readonly_short"), Theme.MUTED).maxLines(1);
            hint.setTooltip(Tooltip.create(Component.translatable("screen.guardvillagersgarrison.guard.readonly")
                    .append("\n").append(Component.translatable("screen.guardvillagersgarrison.guard.readonly_tip"))));
            addRenderableWidget(hint);
        }

        // Effect icons in the free area under the preview, above the pouch label and slots (y 106 and 117). Two rows fit
        // when the read-only hint (y 88-96) is absent; with it, one row goes under the hint.
        int effectsY = py + PREVIEW_Y + PREVIEW_H + (shownEditable ? 4 : 13);
        int effectsH = shownEditable ? 2 * EffectRow.PITCH - 1 : EffectRow.ICON;
        addRenderableWidget(new EffectRow(font, previewX, effectsY, PREVIEW_W, effectsH, menu.guardId()));

        contentTop = py + Theme.BELOW_TITLE;
        int statusY = py + imageHeight - 8 - STATUS_H + 3;
        rideShown = io.github.linusx1402.garrison.client.RideBlockersState.buttonNow();
        contentBottom = statusY - 6 - (rideShown == io.github.linusx1402.garrison.client.RideBlockersState.Button.NONE ? 0 : Ui.BUTTON_H + 2);
        collecting = true;
        GuardPanel.build(this, cardX, contentTop, cardW, snapshot.guard(), snapshot.territories(), Optional.empty(), state);
        collecting = false;
        for (AbstractWidget w : footerPending) addRenderableWidget(w);
        applyScroll();
        addRenderableWidget(new InkText(font, cardX, statusY, cardW + STRIP, status, statusColour).maxLines(2));
        if (rideShown != io.github.linusx1402.garrison.client.RideBlockersState.Button.NONE) {
            addRenderableWidget(Ui.rideBlockersButton(cardX, statusY - 2 - Ui.BUTTON_H, cardW + STRIP, rideShown, this::rebuild));
        }
    }

    private io.github.linusx1402.garrison.client.RideBlockersState.Button rideShown = io.github.linusx1402.garrison.client.RideBlockersState.Button.NONE;

    private void applyScroll() {
        int bottom = contentTop;
        for (AbstractWidget w : content) bottom = Math.max(bottom, w.getBottom());
        int max = Math.max(0, bottom - contentBottom);
        contentScroll = Math.max(0, Math.min(max, contentScroll));
        for (AbstractWidget w : content) {
            w.setY(w.getY() - contentScroll);
            if (w instanceof LineClipped text) {
                text.clipTo(contentTop, contentBottom);
                w.setVisible(w.getBottom() > contentTop && w.getY() < contentBottom);
            } else {
                w.setVisible(w.getY() >= contentTop && w.getBottom() <= contentBottom);
            }
        }
        for (List<AbstractWidget> group : groups) {
            boolean whole = group.stream().allMatch(w -> w.getY() >= contentTop && w.getBottom() <= contentBottom);
            for (AbstractWidget w : group) w.setVisible(whole);
        }
        if (max > 0) {
            int size = STRIP - 2;
            int sx = leftPos + pw - 8 - size;
            IconButton up = new IconButton(IconButton.Kind.SCROLL_UP, sx, contentTop, size,
                    Component.translatable("screen.guardvillagersgarrison.scroll_up"), b -> scrollContent(-SCROLL_STEP));
            up.active = contentScroll > 0;
            IconButton down = new IconButton(IconButton.Kind.SCROLL_DOWN, sx, contentBottom - size, size,
                    Component.translatable("screen.guardvillagersgarrison.scroll_down"), b -> scrollContent(SCROLL_STEP));
            down.active = contentScroll < max;
            addRenderableWidget(up);
            addRenderableWidget(down);
        }
    }

    private void scrollContent(int delta) {
        contentScroll = Math.max(0, contentScroll + delta);
        rebuild();
    }

    @Override
    public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
        if (scrollY != 0 && x >= cardX && x < leftPos + pw && y >= contentTop && y < contentBottom) {
            scrollContent(scrollY > 0 ? -SCROLL_STEP : SCROLL_STEP);
            return true;
        }
        return super.mouseScrolled(x, y, scrollX, scrollY);
    }

    // ---- look -----------------------------------------------------------------------------------------------

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics) {
        super.extractBackground(graphics);
        graphics.blitSprite(GuiPipeline.TEXTURED, Theme.PANEL, leftPos, topPos, pw, imageHeight);
        graphics.blitSprite(GuiPipeline.TEXTURED, Theme.TITLE_BAR, leftPos + Theme.PANEL_BORDER - 1, topPos + Theme.TITLE_BAR_Y,
                pw - 2 * (Theme.PANEL_BORDER - 1), Theme.TITLE_BAR_H);
        graphics.blitSprite(GuiPipeline.TEXTURED, Theme.BANNER, leftPos + Theme.BANNER_X, topPos + Theme.BANNER_Y, Theme.BANNER_W, Theme.BANNER_H);
        for (Slot slot : menu.slots) {
            int sx = leftPos + slot.x, sy = topPos + slot.y;
            graphics.fill(sx - 1, sy - 1, sx + 17, sy + 17, 0xFF5A4630);
            graphics.fill(sx, sy, sx + 16, sy + 16, 0xFF2B2016);
        }
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor graphics) {
        // The title and the inventory label are widgets (they need the parchment ink, not the vanilla grey).
    }

    @Override
    public void extractContents(GuiGraphicsExtractor graphics) {
        super.extractContents(graphics);
        if (shownEditable) return;
        for (int i = 0; i < GuardMenu.STORE_START + GuardMenu.STORE_SLOTS; i++) {
            Slot slot = menu.slots.get(i);
            int sx = leftPos + slot.x, sy = topPos + slot.y;
            graphics.fill(sx, sy, sx + 16, sy + 16, 0x90808080);
            graphics.blitSprite(GuiPipeline.TEXTURED, Theme.LOCK, sx + 8, sy + 8, 9, 9);
        }
    }

    @Override
    protected boolean hasClickedOutside(double mx, double my) {
        return mx < leftPos || my < topPos || mx >= leftPos + pw || my >= topPos + imageHeight;
    }

    /** Live edit access (S4): a recruit or a trust change while the screen is open unlocks or locks the slots. */
    @Override
    protected void containerTick() {
        super.containerTick();
        if (editable() != shownEditable || io.github.linusx1402.garrison.client.RideBlockersState.buttonNow() != rideShown
                || content.stream().anyMatch(w -> w instanceof HeartRow hearts && hearts.outgrown())
                || fixedWidgets.stream().anyMatch(w -> w instanceof HeartRow hearts && hearts.outgrown())) rebuild();
    }

    @Override
    public boolean showsGuardPreview() {
        return false; // this screen draws the 3D guard itself, in the left part
    }

    @Override
    public void removed() {
        // Another screen on top (a recipe viewer) leaves the menu open and returns here, so keep the vitals for that.
        if (minecraft.player == null || minecraft.player.containerMenu != menu) ClientCache.dropVitals();
        GuardPreviewWidget.clearCache();
        super.removed();
    }

    // ---- Host -----------------------------------------------------------------------------------------------

    @Override
    public <T extends AbstractWidget> T add(T widget) {
        if (footerCollecting) {
            footerPending.add(widget);
            return widget;
        }
        if (collecting && !fixedMode) content.add(widget);
        if (collecting && fixedMode) fixedWidgets.add(widget);
        return addRenderableWidget(widget);
    }

    @Override
    public void keepTogether(AbstractWidget... widgets) {
        if (collecting && !fixedMode && !footerCollecting) groups.add(List.of(widgets));
    }

    @Override
    public void rebuild() {
        GuiEventListener focused = getFocused();
        int index = focused == null ? -1 : children().indexOf(focused);
        rebuildWidgets();
        if (index >= 0 && index < children().size() && minecraft.getLastInputType().isKeyboard()) {
            GuiEventListener again = children().get(index);
            if (again instanceof AbstractWidget w && w.isActive()) setInitialFocus(again);
        }
    }

    @Override
    public void rebuildFromTop() {
        contentScroll = 0;
        rebuild();
    }

    @Override
    public Font font() {
        return font;
    }

    @Override
    public void send(CustomPacketPayload payload) {
        ClientPacketDistributor.sendToServer(payload);
    }

    @Override
    public void footer(java.util.function.IntUnaryOperator build) {
        footerCollecting = true;
        int end;
        try {
            end = build.applyAsInt(0);
        } finally {
            footerCollecting = false;
        }
        contentBottom -= end + 2;
        for (AbstractWidget w : footerPending) w.setY(w.getY() + contentBottom + 2);
    }

    @Override
    public void fixed(Runnable build) {
        fixedMode = true;
        try {
            build.run();
        } finally {
            fixedMode = false;
        }
    }

    @Override
    public int contentBottom() {
        return contentBottom;
    }
}

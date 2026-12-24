package io.github.linusx1402.garrison.client.screen;

import io.github.linusx1402.garrison.client.screen.widget.IconButton;
import io.github.linusx1402.garrison.client.screen.widget.InkText;
import io.github.linusx1402.garrison.client.screen.widget.LineClipped;
import io.github.linusx1402.garrison.menu.GuardMenu;
import io.github.linusx1402.garrison.network.ActionResultPayload;
import io.github.linusx1402.garrison.network.GuardOrdersSnapshot;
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
    private static final int LEFT = 178;
    private static final int STRIP = 12;
    private static final int SCROLL_STEP = 18;
    private static final int STATUS_H = 20;
    private static final int IMAGE_H = GuardMenu.INV_Y + 76 + 8;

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
        super(menu, inventory, title, 360, IMAGE_H);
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
        super.init();
        content.clear();
        fixedWidgets.clear();
        footerPending.clear();
        groups.clear();
        int px = leftPos, py = topPos, pw = imageWidth;
        cardX = px + LEFT;
        cardW = pw - LEFT - 8 - STRIP;
        int closeSize = Theme.CLOSE_SIZE;
        int barY = py + Theme.TITLE_BAR_Y;
        int closeX = px + pw - Theme.PANEL_BORDER + 1 - 3 - closeSize;
        addRenderableWidget(new IconButton(IconButton.Kind.CLOSE, closeX, barY + (Theme.TITLE_BAR_H - closeSize) / 2, closeSize,
                Component.translatable("screen.guardvillagersgarrison.close"), b -> onClose()));
        int titleX = px + Theme.BANNER_X + Theme.BANNER_W + 8;
        addRenderableWidget(new InkText(font, titleX, barY + (Theme.TITLE_BAR_H - 8) / 2 + 1, closeX - 4 - titleX, title, Theme.TITLE).shadow(true).maxLines(1));

        // Left column: label for the inventory, and the read-only note between the armour and the hand slots.
        addRenderableWidget(new InkText(font, px + GuardMenu.INV_X, py + GuardMenu.INV_Y - 11, 120,
                Component.translatable("container.inventory"), Theme.TEXT).maxLines(1));
        if (!editable()) {
            InkText hint = new InkText(font, px + GuardMenu.GEAR_X + 26, py + GuardMenu.GEAR_Y, 112,
                    Component.translatable("screen.guardvillagersgarrison.guard.readonly"), Theme.MUTED).maxLines(5);
            hint.setTooltip(Tooltip.create(Component.translatable("screen.guardvillagersgarrison.guard.readonly_tip")));
            addRenderableWidget(hint);
        }

        contentTop = py + Theme.BELOW_TITLE;
        int statusY = py + imageHeight - 8 - STATUS_H + 3;
        contentBottom = statusY - 6;
        collecting = true;
        GuardPanel.build(this, cardX, contentTop, cardW, snapshot.guard(), snapshot.territories(), Optional.empty(), state);
        collecting = false;
        for (AbstractWidget w : footerPending) addRenderableWidget(w);
        applyScroll();
        addRenderableWidget(new InkText(font, cardX, statusY, cardW + STRIP, status, statusColour).maxLines(2));
    }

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
            int sx = leftPos + imageWidth - 8 - size;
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
        if (scrollY != 0 && x >= cardX && x < leftPos + imageWidth && y >= contentTop && y < contentBottom) {
            scrollContent(scrollY > 0 ? -SCROLL_STEP : SCROLL_STEP);
            return true;
        }
        return super.mouseScrolled(x, y, scrollX, scrollY);
    }

    // ---- look -----------------------------------------------------------------------------------------------

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics) {
        super.extractBackground(graphics);
        graphics.blitSprite(GuiPipeline.TEXTURED, Theme.PANEL, leftPos, topPos, imageWidth, imageHeight);
        graphics.blitSprite(GuiPipeline.TEXTURED, Theme.TITLE_BAR, leftPos + Theme.PANEL_BORDER - 1, topPos + Theme.TITLE_BAR_Y,
                imageWidth - 2 * (Theme.PANEL_BORDER - 1), Theme.TITLE_BAR_H);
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
        if (editable()) return;
        for (int i = 0; i < GuardMenu.GEAR_SLOTS; i++) {
            Slot slot = menu.slots.get(i);
            int sx = leftPos + slot.x, sy = topPos + slot.y;
            graphics.fill(sx, sy, sx + 16, sy + 16, 0x90808080);
            graphics.blitSprite(GuiPipeline.TEXTURED, Theme.LOCK, sx + 8, sy + 8, 9, 9);
        }
    }

    @Override
    public void removed() {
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

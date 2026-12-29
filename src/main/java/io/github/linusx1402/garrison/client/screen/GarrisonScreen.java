package io.github.linusx1402.garrison.client.screen;

import io.github.linusx1402.garrison.client.screen.widget.IconButton;
import io.github.linusx1402.garrison.client.screen.widget.InkText;
import io.github.linusx1402.garrison.client.screen.widget.LineClipped;
import io.github.linusx1402.garrison.network.ActionResultPayload;
import net.minecraft.client.gui.GuiPipeline;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

/**
 * Shared frame of both screens. The panel (parchment sprite, wooden title bar, hanging banner) grows to the window (up to 340x232) and the content inside scrolls
 * vertically when it is taller than the space it gets, so no text is ever cut: long text wraps and what does not
 * fit scrolls. The status line has room for three lines. Neither screen pauses the game.
 */
abstract class GarrisonScreen extends Screen implements Host {
    static final int STRIP = 12;
    private static final int STATUS_ROWS = 3;
    private static final int SCROLL_STEP = 18;
    private static final int MIN_H = 120;

    private final int prefW;
    private final int maxH;
    /** Bottom of the content before scrolling, measured by the last layout pass. */
    private int measuredBottom;
    protected int px, py, pw, ph;
    /** Left edge and width of the content (the scroll strip is not included). */
    protected int cx, cw;
    protected int contentTop, contentBottom;
    protected final Map<String, Integer> scroll = new HashMap<>();
    private final List<ScrollList> lists = new ArrayList<>();
    private final List<AbstractWidget> content = new ArrayList<>();
    private final List<List<AbstractWidget>> groups = new ArrayList<>();
    private boolean collecting;
    private boolean fixedMode;
    private boolean footerCollecting;
    private final List<AbstractWidget> footerPending = new ArrayList<>();
    private final List<AbstractWidget> fixedWidgets = new ArrayList<>();
    private final List<ScrollList> fixedLists = new ArrayList<>();
    private int contentScroll;
    private InkText statusWidget;
    private Component status = Component.empty();
    private int statusColour = Theme.TEXT;
    private int statusRowsShown = 1;

    @Override
    public void removed() {
        GuardPreviewWidget.clearCache();
        super.removed();
    }

    /** @param maxH the tallest the panel gets; it is only as tall as its content needs, or the window allows. */
    protected GarrisonScreen(Component title, int prefW, int maxH) {
        super(title);
        this.prefW = prefW;
        this.maxH = maxH;
    }

    /** The text of the title bar; a screen with pages overrides it. */
    protected Component titleText() {
        return title;
    }

    /** Adds the tabs or whatever sits under the title; returns the y where the content starts. */
    protected abstract int buildHeader();

    /** True when the title bar shows a back arrow (a sub-page); {@link #onBack()} is its action. */
    protected boolean hasBack() {
        return false;
    }

    protected void onBack() {}

    protected abstract void buildContent();

    /** True when the thing this screen shows is gone or out of reach. */
    protected abstract boolean isGone();

    @Override
    protected final void init() {
        pw = Math.min(prefW, width - 8);
        int most = Math.min(maxH, height - 8);
        layout(most);
        // Measured with the most room; shrink the panel to what the content needs and lay out again.
        int needed = measuredBottom - py + (ph - (contentBottom - py)) + 2;
        int fitted = Math.min(most, Math.max(needed, Math.min(most, MIN_H)));
        if (fitted < most) {
            clearWidgets();
            layout(fitted);
        }
    }

    private void layout(int panelH) {
        lists.clear();
        fixedLists.clear();
        footerPending.clear();
        fixedWidgets.clear();
        content.clear();
        groups.clear();
        ph = panelH;
        px = (width - pw) / 2;
        py = (height - ph) / 2;
        cx = px + 8;
        cw = pw - 16 - STRIP;
        int closeSize = Theme.CLOSE_SIZE;
        int barY = py + Theme.TITLE_BAR_Y;
        int closeX = px + pw - Theme.PANEL_BORDER + 1 - 3 - closeSize;
        add(new IconButton(IconButton.Kind.CLOSE, closeX, barY + (Theme.TITLE_BAR_H - closeSize) / 2, closeSize,
                Component.translatable("screen.guardvillagersgarrison.close"), b -> onClose()));
        int titleX = px + Theme.BANNER_X + Theme.BANNER_W + 4;
        if (hasBack()) {
            add(new IconButton(IconButton.Kind.BACK, titleX, barY + (Theme.TITLE_BAR_H - closeSize) / 2, closeSize,
                    Component.translatable("screen.guardvillagersgarrison.back"), b -> onBack()));
            titleX += closeSize + 4;
        } else {
            titleX += 4; // air between the banner and a title with no arrow
        }
        int titleW = closeX - 4 - titleX;
        Component titleFull = titleText();
        Component titleShown = titleFull;
        // A long settlement name is cut with an ellipsis; the full title is the tooltip.
        if (font.width(titleFull) > titleW) {
            titleShown = Component.literal(font.plainSubstrByWidth(titleFull.getString(), titleW - font.width("\u2026")) + "\u2026");
        }
        InkText titleInk = new InkText(font, titleX, barY + (Theme.TITLE_BAR_H - 8) / 2 + 1, titleW, titleShown, Theme.TITLE).shadow(true).maxLines(1);
        if (titleShown != titleFull) titleInk.setTooltip(net.minecraft.client.gui.components.Tooltip.create(titleFull));
        add(titleInk);
        contentTop = buildHeader();
        int statusRows = Math.max(1, Math.min(STATUS_ROWS, font.split(status, pw - 16).size()));
        statusRowsShown = statusRows;
        int statusH = statusRows * 9 + 2;
        int statusY = py + ph - statusH - 4;
        rideShown = io.github.linusx1402.garrison.client.RideBlockersState.buttonNow();
        contentBottom = statusY - 3 - (rideShown == io.github.linusx1402.garrison.client.RideBlockersState.Button.NONE ? 0 : Ui.BUTTON_H + 2);
        collecting = true;
        buildContent();
        collecting = false;
        for (AbstractWidget w : footerPending) addRenderableWidget(w);
        measuredBottom = contentTop;
        for (AbstractWidget w : content) measuredBottom = Math.max(measuredBottom, w.getBottom());
        for (AbstractWidget w : fixedWidgets) measuredBottom = Math.max(measuredBottom, w.getBottom());
        applyScroll();
        statusWidget = add(new InkText(font, cx, statusY, pw - 16, status, statusColour).maxLines(STATUS_ROWS));
        if (rideShown != io.github.linusx1402.garrison.client.RideBlockersState.Button.NONE) {
            add(Ui.rideBlockersButton(cx, statusY - 2 - Ui.BUTTON_H, pw - 16, rideShown, this::rebuild));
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
                // Text may straddle an edge: it stays and draws the lines that fit.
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
            int sx = px + pw - 8 - size;
            IconButton up = new IconButton(IconButton.Kind.SCROLL_UP, sx, contentTop, size,
                    Component.translatable("screen.guardvillagersgarrison.scroll_up"), b -> scrollContent(-SCROLL_STEP));
            up.active = contentScroll > 0;
            IconButton down = new IconButton(IconButton.Kind.SCROLL_DOWN, sx, contentBottom - size, size,
                    Component.translatable("screen.guardvillagersgarrison.scroll_down"), b -> scrollContent(SCROLL_STEP));
            down.active = contentScroll < max;
            add(up);
            add(down);
        }
    }

    private void scrollContent(int delta) {
        contentScroll = Math.max(0, contentScroll + delta);
        rebuild();
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics) {
        super.extractBackground(graphics);
        graphics.blitSprite(GuiPipeline.TEXTURED, Theme.PANEL, px, py, pw, ph);
        graphics.blitSprite(GuiPipeline.TEXTURED, Theme.TITLE_BAR, px + Theme.PANEL_BORDER - 1, py + Theme.TITLE_BAR_Y,
                pw - 2 * (Theme.PANEL_BORDER - 1), Theme.TITLE_BAR_H);
        graphics.blitSprite(GuiPipeline.TEXTURED, Theme.BANNER, px + Theme.BANNER_X, py + Theme.BANNER_Y, Theme.BANNER_W, Theme.BANNER_H);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public boolean isInGameUi() {
        return true;
    }

    @Override
    public void tick() {
        super.tick();
        if (isGone()) onClose();
        else if (io.github.linusx1402.garrison.client.RideBlockersState.buttonNow() != rideShown) rebuild();
    }

    /** Server answer to the last action: shown in the status line with a text prefix, not only a colour. */
    /** A refused action: a screen that swapped a card ahead of the answer puts the server state back. */
    void onRefused() {}

    void showResult(ActionResultPayload result) {
        if (!result.success()) onRefused();
        Component message = result.message();
        status = result.success()
                ? Component.translatable("screen.guardvillagersgarrison.status.ok", message.getString().isEmpty() ? Component.translatable("screen.guardvillagersgarrison.status.done") : message)
                : Component.translatable("screen.guardvillagersgarrison.status.refused", message);
        statusColour = result.success() ? Theme.TEXT : Theme.NEGATIVE;
        int rows = Math.max(1, Math.min(STATUS_ROWS, font.split(status, pw - 16).size()));
        if (rows != statusRowsShown) {
            rebuild();
        } else if (statusWidget != null) {
            statusWidget.setMessage(status);
            statusWidget.colour(statusColour);
        }
    }

    /** The land map pans with the right or middle button, which the vanilla drag forwarding (left only) does not pass on. */
    @Override
    public boolean mouseDragged(net.minecraft.client.input.MouseButtonEvent event, double dx, double dy) {
        if (!event.isLeftMouse() && getFocused() instanceof io.github.linusx1402.garrison.client.screen.map.LandMapWidget map) {
            return map.mouseDragged(event, dx, dy);
        }
        return super.mouseDragged(event, dx, dy);
    }

    /** A button released outside the land map still ends its drag. */
    @Override
    public boolean mouseReleased(net.minecraft.client.input.MouseButtonEvent event) {
        if (getFocused() instanceof io.github.linusx1402.garrison.client.screen.map.LandMapWidget map) map.mouseReleased(event);
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
        if (scrollY == 0) return super.mouseScrolled(x, y, scrollX, scrollY);
        // The territory map zooms with the wheel; it takes the scroll before the content column does.
        if (y >= contentTop && y < contentBottom && getChildAt(x, y)
                .filter(c -> (c instanceof io.github.linusx1402.garrison.client.screen.map.TerritoryMapWidget || c instanceof io.github.linusx1402.garrison.client.screen.map.LandMapWidget) && c.mouseScrolled(x, y, scrollX, scrollY))
                .isPresent()) {
            return true;
        }
        for (ScrollList list : fixedLists) {
            if (list.contains(x, y, 0)) {
                list.scrollBy(scrollY > 0 ? -1 : 1, this);
                return true;
            }
        }
        for (ScrollList list : lists) {
            if (list.contains(x, y, contentScroll)) {
                list.scrollBy(scrollY > 0 ? -1 : 1, this);
                return true;
            }
        }
        if (x >= px && x < px + pw && y >= contentTop && y < contentBottom) {
            scrollContent(scrollY > 0 ? -SCROLL_STEP : SCROLL_STEP);
            return true;
        }
        return super.mouseScrolled(x, y, scrollX, scrollY);
    }

    protected ScrollList list(String key, int x, int y, int w, int rowH, List<ScrollList.Row> rows) {
        return list(key, x, y, w, rowH, rows, contentBottom - y);
    }

    /** As above, at most {@code maxH} high (one row at least). */
    protected ScrollList list(String key, int x, int y, int w, int rowH, List<ScrollList.Row> rows, int maxH) {
        int h = Math.max(rowH, Math.min(rows.size() * rowH, Math.min(maxH, contentBottom - y)));
        ScrollList list = new ScrollList(key, scroll, x, y, w, h, rowH, rows);
        (fixedMode ? fixedLists : lists).add(list);
        list.build(this);
        return list;
    }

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
    public int contentScroll() {
        return contentScroll;
    }

    @Override
    public void setContentScroll(int scroll) {
        contentScroll = Math.max(0, scroll);
    }

    @Override
    public void rebuildFromTop() {
        contentScroll = 0;
        rebuild();
    }

    @Override
    public int contentBottom() {
        return contentBottom;
    }

    @Override
    public net.minecraft.client.gui.Font font() {
        return font;
    }

    @Override
    public void send(CustomPacketPayload payload) {
        ClientPacketDistributor.sendToServer(payload);
    }
}

package io.github.linusx1402.garrison.client.screen;

import io.github.linusx1402.garrison.network.ActionResultPayload;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.MultiLineTextWidget;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

/**
 * Shared frame of both screens. The panel grows to the window (up to 340x232) and the content inside scrolls
 * vertically when it is taller than the space it gets, so no text is ever cut: long text wraps and what does not
 * fit scrolls. The status line has room for three lines. Neither screen pauses the game.
 */
abstract class GarrisonScreen extends Screen implements Host {
    static final int STRIP = 12;
    private static final int STATUS_ROWS = 3;
    private static final int SCROLL_STEP = 18;

    private final int prefW;
    private final int prefH;
    protected int px, py, pw, ph;
    /** Left edge and width of the content (the scroll strip is not included). */
    protected int cx, cw;
    protected int contentTop, contentBottom;
    protected final Map<String, Integer> scroll = new HashMap<>();
    private final List<ScrollList> lists = new ArrayList<>();
    private final List<AbstractWidget> content = new ArrayList<>();
    private boolean collecting;
    private int contentScroll;
    private MultiLineTextWidget statusWidget;
    private Component status = Component.empty();
    private int statusRowsShown = 1;

    protected GarrisonScreen(Component title, int prefW, int prefH) {
        super(title);
        this.prefW = prefW;
        this.prefH = prefH;
    }

    /** Adds the tabs or whatever sits under the title; returns the y where the content starts. */
    protected abstract int buildHeader();

    protected abstract void buildContent();

    /** True when the thing this screen shows is gone or out of reach. */
    protected abstract boolean isGone();

    @Override
    protected final void init() {
        lists.clear();
        content.clear();
        pw = Math.min(prefW, width - 8);
        ph = Math.min(prefH, height - 8);
        px = (width - pw) / 2;
        py = (height - ph) / 2;
        cx = px + 6;
        cw = pw - 12 - STRIP;
        Component closeLabel = Component.translatable("screen.guardvillagersgarrison.close");
        int closeW = Ui.widthFor(font, closeLabel);
        add(new MultiLineTextWidget(cx, py + 6, title, font).setMaxWidth(pw - 12 - closeW - 4));
        add(Ui.button(closeLabel, px + pw - 6 - closeW, py + 3, closeW, 14, b -> onClose()));
        contentTop = buildHeader();
        int statusRows = Math.max(1, Math.min(STATUS_ROWS, font.split(status, pw - 12).size()));
        statusRowsShown = statusRows;
        int statusH = statusRows * 9 + 2;
        int statusY = py + ph - statusH - 4;
        contentBottom = statusY - 3;
        collecting = true;
        buildContent();
        collecting = false;
        applyScroll();
        statusWidget = add(new MultiLineTextWidget(cx, statusY, status, font).setMaxWidth(pw - 12).setMaxRows(STATUS_ROWS));
    }

    private void applyScroll() {
        int bottom = contentTop;
        for (AbstractWidget w : content) bottom = Math.max(bottom, w.getBottom());
        int max = Math.max(0, bottom - contentBottom);
        contentScroll = Math.max(0, Math.min(max, contentScroll));
        for (AbstractWidget w : content) {
            w.setY(w.getY() - contentScroll);
            w.setVisible(w.getY() >= contentTop && w.getBottom() <= contentBottom);
        }
        if (max > 0) {
            int sx = px + pw - 6 - (STRIP - 1);
            Button up = Button.builder(Component.literal("^"), b -> scrollContent(-SCROLL_STEP))
                    .bounds(sx, contentTop, STRIP - 1, 12)
                    .createNarration(s -> Component.translatable("screen.guardvillagersgarrison.scroll_up")).build();
            up.active = contentScroll > 0;
            Button down = Button.builder(Component.literal("v"), b -> scrollContent(SCROLL_STEP))
                    .bounds(sx, contentBottom - 12, STRIP - 1, 12)
                    .createNarration(s -> Component.translatable("screen.guardvillagersgarrison.scroll_down")).build();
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
        graphics.fill(px - 1, py - 1, px + pw + 1, py + ph + 1, 0xFF000000);
        graphics.fill(px, py, px + pw, py + ph, 0xFF8B8B8B);
        graphics.fill(px + 1, py + 1, px + pw - 1, py + ph - 1, 0xF0202020);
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
    }

    /** Server answer to the last action: shown in the status line with a text prefix, not only a colour. */
    void showResult(ActionResultPayload result) {
        Component message = result.message();
        status = result.success()
                ? Component.translatable("screen.guardvillagersgarrison.status.ok", message.getString().isEmpty() ? Component.translatable("screen.guardvillagersgarrison.status.done") : message)
                : Component.translatable("screen.guardvillagersgarrison.status.refused", message).withStyle(ChatFormatting.RED);
        int rows = Math.max(1, Math.min(STATUS_ROWS, font.split(status, pw - 12).size()));
        if (rows != statusRowsShown) rebuild();
        else if (statusWidget != null) statusWidget.setMessage(status);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
        if (scrollY == 0) return super.mouseScrolled(x, y, scrollX, scrollY);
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
        int h = Math.max(rowH, Math.min(rows.size() * rowH, contentBottom - y));
        ScrollList list = new ScrollList(key, scroll, x, y, w, h, rowH, rows);
        lists.add(list);
        list.build(this);
        return list;
    }

    @Override
    public <T extends AbstractWidget> T add(T widget) {
        if (collecting) content.add(widget);
        return addRenderableWidget(widget);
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

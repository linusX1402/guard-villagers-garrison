package io.github.linusx1402.garrison.client.screen;

import java.util.List;
import java.util.Optional;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;

/**
 * The scrolled column of a screen: widgets that reach over its top or bottom edge are cut there, not hidden, and the part
 * that is cut off takes no clicks. Shared by the desk and guard screens.
 */
final class ScrolledContent {
    private ScrolledContent() {}

    /** How far a column ending at {@code bottom} can scroll when {@code contentBottom} is the lowest visible y. */
    static int maxScroll(int bottom, int contentBottom) {
        return Math.max(0, bottom - contentBottom);
    }

    /** Whether any part of a widget from {@code y} to {@code end} lies between the edges. */
    static boolean shows(int y, int end, int top, int bottom) {
        return end > top && y < bottom;
    }

    /** Whether a widget that shows is cut by an edge. */
    static boolean cut(int y, int end, int top, int bottom) {
        return y < top || end > bottom;
    }

    /** Moves the widgets up by {@code scroll}, hides those wholly outside and clips the drawing of those on an edge. */
    static void place(Screen screen, List<AbstractWidget> content, int scroll, int top, int bottom) {
        for (AbstractWidget w : content) {
            w.setY(w.getY() - scroll);
            w.setVisible(shows(w.getY(), w.getBottom(), top, bottom));
            if (!w.isVisible() || !cut(w.getY(), w.getBottom(), top, bottom)) continue;
            int i = screen.renderables.indexOf(w);
            if (i < 0) continue;
            Renderable clipped = graphics -> {
                graphics.enableScissor(0, top, screen.width, bottom);
                w.extractRenderState(graphics);
                graphics.disableScissor();
            };
            screen.renderables.set(i, clipped);
        }
    }

    /** The child under the mouse, leaving out scrolled widgets where the column's edge cuts them off. */
    static Optional<GuiEventListener> childAt(List<? extends GuiEventListener> children, List<AbstractWidget> content,
                                              double x, double y, int top, int bottom) {
        boolean inside = y >= top && y < bottom;
        for (GuiEventListener child : children) {
            if (!child.isMouseOver(x, y)) continue;
            if (!inside && child instanceof AbstractWidget w && content.contains(w)) continue;
            return Optional.of(child);
        }
        return Optional.empty();
    }
}

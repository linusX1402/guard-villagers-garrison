package io.github.linusx1402.garrison.client.screen.widget;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import org.jspecify.annotations.Nullable;

/**
 * The text field that had the focus before a screen was rebuilt. A rebuild makes new widgets, on every typed letter of a search and on
 * every refresh from the server, so the focus and the cursor go over to the new field. It is found by its name, not by its place among
 * the widgets: a search changes how many there are.
 *
 * @param name   the field's message
 * @param nth    which of the fields with that name it was, from 0
 * @param cursor where the cursor stood
 */
public record TextFocus(String name, int nth, int cursor) {
    /** The focused text field of a screen; null when something else, or nothing, has the focus. */
    public static @Nullable TextFocus of(@Nullable GuiEventListener focused, List<? extends GuiEventListener> children) {
        if (!(focused instanceof EditBox box)) return null;
        List<EditBox> boxes = boxes(children);
        int index = boxes.indexOf(box);
        if (index < 0) return null;
        List<String> names = names(boxes);
        return new TextFocus(names.get(index), nthOf(names, index), box.getCursorPosition());
    }

    /** The same field among the new widgets, with the cursor back in its place; null when it is gone or cannot be edited now. */
    public @Nullable EditBox find(List<? extends GuiEventListener> children) {
        List<EditBox> boxes = boxes(children);
        int index = indexOf(names(boxes), name, nth);
        if (index < 0 || !boxes.get(index).isActive()) return null;
        EditBox box = boxes.get(index);
        box.setCursorPosition(Math.min(cursor, box.getValue().length()));
        box.setHighlightPos(box.getCursorPosition());
        return box;
    }

    /** How many equal names stand before {@code index}. */
    static int nthOf(List<String> names, int index) {
        int n = 0;
        for (int i = 0; i < index; i++) if (names.get(i).equals(names.get(index))) n++;
        return n;
    }

    /** The place of the {@code nth} (from 0) {@code name}, or -1. */
    static int indexOf(List<String> names, String name, int nth) {
        int n = 0;
        for (int i = 0; i < names.size(); i++) if (names.get(i).equals(name) && n++ == nth) return i;
        return -1;
    }

    private static List<EditBox> boxes(List<? extends GuiEventListener> children) {
        List<EditBox> out = new ArrayList<>();
        for (GuiEventListener c : children) if (c instanceof EditBox b) out.add(b);
        return out;
    }

    private static List<String> names(List<EditBox> boxes) {
        return boxes.stream().map(b -> b.getMessage().getString()).toList();
    }
}

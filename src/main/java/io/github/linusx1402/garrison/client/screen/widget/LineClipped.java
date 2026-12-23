package io.github.linusx1402.garrison.client.screen.widget;

/**
 * A text widget that may sit half inside the scrolled content area: it draws only the lines that lie wholly between
 * the clip edges, so a long paragraph at the edge shows its visible lines instead of vanishing.
 */
public interface LineClipped {
    /** Lines outside {@code [top, bottom]} (screen y) are not drawn. */
    void clipTo(int top, int bottom);
}

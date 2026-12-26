package io.github.linusx1402.garrison.client.screen;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** What the reusable pieces (lists, guard panel) need from the screen that hosts them. */
public interface Host {
    <T extends AbstractWidget> T add(T widget);

    /** The widgets form one row: when the content scrolls, they show together or not at all. */
    void keepTogether(AbstractWidget... widgets);

    /** Rebuilds every widget from the screen's state; keeps scroll positions and selections held in that state. */
    void rebuild();

    /** Rebuilds after a change of what is shown (tab, selection): content scrolls back to the top. */
    void rebuildFromTop();

    /** The content scroll offset in pixels (0 when the host does not scroll). */
    default int contentScroll() {
        return 0;
    }

    /** Sets the content scroll offset; applied on the next layout and clamped to the content. */
    default void setContentScroll(int scroll) {}

    Font font();

    void send(CustomPacketPayload payload);

    /**
     * Pins a block to the bottom of the content area: it does not scroll and the content gets the room above it.
     * Call it before building the scrolling content. {@code build} gets 0 as start y and returns its end y.
     */
    void footer(java.util.function.IntUnaryOperator build);

    /** Everything added by {@code build} stays where it is when the content scrolls (a column that must stay in view). */
    void fixed(Runnable build);

    /** Lowest y (screen pixels, before content scrolling) that content may use. */
    int contentBottom();

    /** False when the screen draws the 3D guard itself and the guard panel's header must not add a second one. */
    default boolean showsGuardPreview() {
        return true;
    }
}

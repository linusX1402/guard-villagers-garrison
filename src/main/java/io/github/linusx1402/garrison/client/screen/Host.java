package io.github.linusx1402.garrison.client.screen;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** What the reusable pieces (lists, guard panel) need from the screen that hosts them. */
interface Host {
    <T extends AbstractWidget> T add(T widget);

    /** The widgets form one row: when the content scrolls, they show together or not at all. */
    void keepTogether(AbstractWidget... widgets);

    /** Rebuilds every widget from the screen's state; keeps scroll positions and selections held in that state. */
    void rebuild();

    /** Rebuilds after a change of what is shown (tab, selection): content scrolls back to the top. */
    void rebuildFromTop();

    Font font();

    void send(CustomPacketPayload payload);

    /** Lowest y (screen pixels, before content scrolling) that content may use. */
    int contentBottom();
}

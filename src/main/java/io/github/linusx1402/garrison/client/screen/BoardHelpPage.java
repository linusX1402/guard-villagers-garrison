package io.github.linusx1402.garrison.client.screen;

import net.minecraft.network.chat.Component;

/** The in-game guide. A stub for now: the short earning rules. */
final class BoardHelpPage {
    private BoardHelpPage() {}

    static void build(BoardContext c) {
        Ui.text(c.host(), c.x(), c.top(), c.w(), Component.translatable(BoardContext.K + "how"));
    }
}

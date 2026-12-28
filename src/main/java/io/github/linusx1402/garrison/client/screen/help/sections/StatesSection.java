package io.github.linusx1402.garrison.client.screen.help.sections;

import io.github.linusx1402.garrison.client.screen.Host;
import io.github.linusx1402.garrison.client.screen.Ui;
import io.github.linusx1402.garrison.client.screen.help.HelpContext;
import io.github.linusx1402.garrison.client.screen.help.HelpKeys;
import net.minecraft.network.chat.Component;

/** Help section "states". */
public final class StatesSection {
    private static final String K = HelpKeys.LANG_PREFIX;

    private StatesSection() {}

    public static int build(Host host, HelpContext c, int x, int y, int w) {
        y = Ui.text(host, x, y, w, Component.translatable(K + "states.stuck", c.stuckAfter(), c.stuckRetryMinutes()));
        y = Ui.text(host, x, y, w, Component.translatable(K + "states.blocked"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "states.hold", c.holdMinutes()));
        y = Ui.text(host, x, y, w, Component.translatable(K + "states.pulled", c.returnDistance()));
        return Ui.text(host, x, y, w, Component.translatable(K + "states.unloaded"));
    }
}

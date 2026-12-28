package io.github.linusx1402.garrison.client.screen.help.sections;

import io.github.linusx1402.garrison.client.screen.Host;
import io.github.linusx1402.garrison.client.screen.Ui;
import io.github.linusx1402.garrison.client.screen.help.HelpContext;
import io.github.linusx1402.garrison.client.screen.help.HelpKeys;
import net.minecraft.network.chat.Component;

/** Help section "sending". */
public final class SendingSection {
    private static final String K = HelpKeys.LANG_PREFIX;

    private SendingSection() {}

    public static int build(Host host, HelpContext c, int x, int y, int w) {
        y = Ui.text(host, x, y, w, Component.translatable(K + "sending.select"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "sending.assign"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "sending.post"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "sending.mount"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "sending.home"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "sending.leave"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "sending.reach", c.scrollOrderRange()));
        y = Ui.text(host, x, y, w, Component.translatable(K + "sending.unassign"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "sending.numbers"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "sending.highlight"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "sending.follow"));
        return Ui.text(host, x, y, w, Component.translatable(K + "sending.places"));
    }
}

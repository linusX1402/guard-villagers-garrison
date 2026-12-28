package io.github.linusx1402.garrison.client.screen.help.sections;

import io.github.linusx1402.garrison.client.screen.Host;
import io.github.linusx1402.garrison.client.screen.Ui;
import io.github.linusx1402.garrison.client.screen.help.HelpContext;
import io.github.linusx1402.garrison.client.screen.help.HelpKeys;
import net.minecraft.network.chat.Component;

/** Help section "rank". */
public final class RankSection {
    private static final String K = HelpKeys.LANG_PREFIX;

    private RankSection() {}

    public static int build(Host host, HelpContext c, int x, int y, int w) {
        y = Ui.text(host, x, y, w, Component.translatable(K + "rank.earn"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "rank.repeat"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "rank.penalty"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "rank.service", c.threshold(), c.requiredKills()));
        return Ui.text(host, x, y, w, Component.translatable(K + "rank.confirm"));
    }
}

package io.github.linusx1402.garrison.client.screen.help.sections;

import io.github.linusx1402.garrison.client.screen.Host;
import io.github.linusx1402.garrison.client.screen.Ui;
import io.github.linusx1402.garrison.client.screen.help.HelpContext;
import io.github.linusx1402.garrison.client.screen.help.HelpKeys;
import net.minecraft.network.chat.Component;

/** Help section "guards". */
public final class GuardsSection {
    private static final String K = HelpKeys.LANG_PREFIX;

    private GuardsSection() {}

    public static int build(Host host, HelpContext c, int x, int y, int w) {
        y = Ui.text(host, x, y, w, Component.translatable(K + "guards.kinds", c.strayVillageRange()));
        y = Ui.text(host, x, y, w, Component.translatable(K + "guards.join"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "guards.names"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "guards.who", c.strayRecruitCost()));
        return Ui.text(host, x, y, w, Component.translatable(K + "guards.list", c.rosterStaleDays()));
    }
}

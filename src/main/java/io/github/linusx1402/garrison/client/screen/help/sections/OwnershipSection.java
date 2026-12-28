package io.github.linusx1402.garrison.client.screen.help.sections;

import io.github.linusx1402.garrison.client.screen.Host;
import io.github.linusx1402.garrison.client.screen.Ui;
import io.github.linusx1402.garrison.client.screen.help.HelpContext;
import io.github.linusx1402.garrison.client.screen.help.HelpKeys;
import net.minecraft.network.chat.Component;

/** Help section "ownership". */
public final class OwnershipSection {
    private static final String K = HelpKeys.LANG_PREFIX;

    private OwnershipSection() {}

    public static int build(Host host, HelpContext c, int x, int y, int w) {
        y = Ui.text(host, x, y, w, Component.translatable(K + "ownership.what"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "ownership.get", c.ownedLimit(), c.claimPrice()));
        y = Ui.text(host, x, y, w, Component.translatable(K + "ownership.owner"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "ownership.lists"));
        return Ui.text(host, x, y, w, Component.translatable(K + (c.managersMayRemoveGuards() ? "ownership.takeout_on" : "ownership.takeout_off")));
    }
}

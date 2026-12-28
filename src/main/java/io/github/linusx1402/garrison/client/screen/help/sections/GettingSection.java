package io.github.linusx1402.garrison.client.screen.help.sections;

import io.github.linusx1402.garrison.client.screen.Host;
import io.github.linusx1402.garrison.client.screen.Ui;
import io.github.linusx1402.garrison.client.screen.help.HelpContext;
import io.github.linusx1402.garrison.client.screen.help.HelpKeys;
import io.github.linusx1402.garrison.network.NetLimits;
import net.minecraft.network.chat.Component;

/** Help section "getting". */
public final class GettingSection {
    private static final String K = HelpKeys.LANG_PREFIX;

    private GettingSection() {}

    public static int build(Host host, HelpContext c, int x, int y, int w) {
        y = Ui.text(host, x, y, w, Component.translatable(K + "getting.caps", c.settlementGuardCap(), c.personalGuardCap()));
        y = Ui.text(host, x, y, w, Component.translatable(K + "getting.recruit", c.recruitMinReputation(), c.recruitBaseCost(), c.recruitCostStep(), c.recruitMountedSurcharge()));
        y = Ui.text(host, x, y, w, Component.translatable(K + "getting.gear", c.gearArmourPercent(), c.gearWeaponPercent(), c.gearOffhandPercent()));
        y = Ui.text(host, x, y, w, Component.translatable(K + "getting.convert", c.convertMinReputation()));
        y = Ui.text(host, x, y, w, Component.translatable(K + "getting.move", (int) NetLimits.ORDERS_REACH));
        return Ui.text(host, x, y, w, Component.translatable(K + "getting.release"));
    }
}

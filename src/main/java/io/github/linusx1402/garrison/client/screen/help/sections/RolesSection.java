package io.github.linusx1402.garrison.client.screen.help.sections;

import io.github.linusx1402.garrison.client.screen.Host;
import io.github.linusx1402.garrison.client.screen.Ui;
import io.github.linusx1402.garrison.client.screen.help.HelpContext;
import io.github.linusx1402.garrison.client.screen.help.HelpKeys;
import io.github.linusx1402.garrison.client.screen.widget.RoleLine;
import io.github.linusx1402.garrison.model.GuardRole;
import java.util.Locale;
import net.minecraft.network.chat.Component;

/** Help section "roles". */
public final class RolesSection {
    private static final String K = HelpKeys.LANG_PREFIX;

    private RolesSection() {}

    public static int build(Host host, HelpContext c, int x, int y, int w) {
        y = Ui.text(host, x, y, w, Component.translatable(K + "roles.intro"));
        for (GuardRole role : new GuardRole[] {GuardRole.HOME, GuardRole.STAY, GuardRole.AREA, GuardRole.POST, GuardRole.PATROL}) {
            RoleLine line = new RoleLine(host.font(), x, y, w, Ui.roleIcon(role), Ui.roleName(role),
                    Component.translatable(K + "roles." + role.name().toLowerCase(Locale.ROOT)));
            host.add(line);
            y += line.getHeight() + 3;
        }
        y = Ui.text(host, x, y + 2, w, Component.translatable(K + "roles.repair", c.repairThresholdPercent(), c.repairAmountPercent(), c.repairRange(), c.repairCooldownMinutes()));
        y = Ui.text(host, x, y, w, Component.translatable(K + "roles.reload"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "orders.open"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "orders.screen"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "orders.simple"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "orders.full"));
        return Ui.text(host, x, y, w, Component.translatable(K + "orders.far"));
    }
}

package io.github.linusx1402.garrison.client.screen.help.sections;

import io.github.linusx1402.garrison.client.orders.OrdersClient;
import io.github.linusx1402.garrison.client.screen.Host;
import io.github.linusx1402.garrison.client.screen.Ui;
import io.github.linusx1402.garrison.client.screen.help.HelpContext;
import io.github.linusx1402.garrison.client.screen.help.HelpKeys;
import io.github.linusx1402.garrison.client.screen.help.HelpRecipes;
import net.minecraft.network.chat.Component;

/** Help section "orders". */
public final class OrdersSection {
    private static final String K = HelpKeys.LANG_PREFIX;

    private OrdersSection() {}

    public static int build(Host host, HelpContext c, int x, int y, int w) {
        y = SectionParts.recipe(host, x, y, w, HelpRecipes.ORDERS_SCROLL);
        y = Ui.text(host, x, y, w, Component.translatable(K + "orders.craft"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "orders.select"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "orders.use"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "orders.modes"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "orders.camp"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "orders.height", OrdersClient.HEIGHT_KEY.getTranslatedKeyMessage()));
        y = Ui.text(host, x, y, w, Component.translatable(K + "orders.names", OrdersClient.RENAME_KEY.getTranslatedKeyMessage()));
        y = Ui.text(host, x, y, w, Component.translatable(K + "orders.routes"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "orders.spacing", c.patrolSpacing()));
        y = Ui.text(host, x, y, w, Component.translatable(K + "orders.join"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "orders.remove"));
        return Ui.text(host, x, y, w, Component.translatable(K + "orders.empty"));
    }
}

package io.github.linusx1402.garrison.client.screen.help.sections;

import io.github.linusx1402.garrison.client.screen.Host;
import io.github.linusx1402.garrison.client.screen.help.HelpContext;
import io.github.linusx1402.garrison.client.screen.help.HelpWidgets;
import static io.github.linusx1402.garrison.client.screen.help.sections.SectionParts.t;
import io.github.linusx1402.garrison.client.orders.OrdersClient;
import io.github.linusx1402.garrison.client.screen.help.HelpRecipes;
import java.util.List;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Help section "orders". */
public final class OrdersSection {
    private OrdersSection() {}

    public static int build(Host host, HelpContext c, int x, int y, int w) {
        y = HelpWidgets.lead(host, x, y, w, t("orders.lead"));
        y = SectionParts.recipe(host, x, y, w, HelpRecipes.ORDERS_SCROLL);
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.WRITABLE_BOOK), t("orders.craft.label"), t("orders.craft"));
        y = HelpWidgets.steps(host, x, y, w, List.of(t("orders.select"), t("orders.use")));
        y = HelpWidgets.keyTable(host, x, y, w, List.of(
                new HelpWidgets.Key(t("orders.k.mode"), t("orders.k.mode.what")),
                new HelpWidgets.Key(t("orders.k.radius"), t("orders.k.radius.what")),
                new HelpWidgets.Key(t("orders.k.height", OrdersClient.HEIGHT_KEY.getTranslatedKeyMessage()), t("orders.k.height.what")),
                new HelpWidgets.Key(t("orders.k.rename", OrdersClient.RENAME_KEY.getTranslatedKeyMessage()), t("orders.k.rename.what"))));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.LEAD), t("orders.routes.label"), t("orders.routes"));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.TRIPWIRE_HOOK), t("orders.join.label"), t("orders.join"));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.COMPASS), t("orders.spacing.label"), t("orders.spacing", c.patrolSpacing()));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.BARRIER), t("orders.remove.label"), t("orders.remove"));
        return HelpWidgets.inset(host, x, y, w, t("good"), List.of(t("orders.several"), t("orders.join_example"), t("orders.spacing_last"),
                t("orders.camp"), t("orders.empty")));
    }
}

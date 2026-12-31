package io.github.linusx1402.garrison.client.screen.help.sections;

import io.github.linusx1402.garrison.client.screen.Host;
import io.github.linusx1402.garrison.client.screen.Ui;
import io.github.linusx1402.garrison.client.screen.help.HelpContext;
import io.github.linusx1402.garrison.client.screen.help.HelpWidgets;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.registry.ModItems;
import static io.github.linusx1402.garrison.client.screen.help.sections.SectionParts.t;
import java.util.List;
import java.util.Locale;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Help section "roles". */
public final class RolesSection {
    private RolesSection() {}

    private static int row(Host host, int x, int y, int w, Item icon, String key, Object... args) {
        return HelpWidgets.iconRow(host, x, y, w, new ItemStack(icon), t(key + ".label"), t(key, args));
    }

    public static int build(Host host, HelpContext c, int x, int y, int w) {
        y = HelpWidgets.lead(host, x, y, w, t("roles.intro"));
        for (GuardRole role : new GuardRole[] {GuardRole.HOME, GuardRole.STAY, GuardRole.AREA, GuardRole.POST, GuardRole.PATROL}) {
            net.minecraft.network.chat.Component text = role == GuardRole.HOME ? t("roles.home", c.homeRadius()) : t("roles." + role.name().toLowerCase(Locale.ROOT));
            y = HelpWidgets.iconRow(host, x, y, w, Ui.roleIcon(role), Ui.roleName(role), text);
        }
        y = row(host, x, y, w, Items.GRASS_BLOCK, "roles.ground");
        y = row(host, x, y, w, Items.COMPASS, "roles.roam");
        y = row(host, x, y, w, Items.GRINDSTONE, "roles.repair", c.repairThresholdPercent(), c.repairAmountPercent(), c.repairRange());
        y = row(host, x, y, w, Items.ANVIL, "roles.cooldown", c.repairCooldownMinutes());
        y = row(host, x, y, w, Items.CROSSBOW, "roles.reload");
        y = row(host, x, y, w, Items.BOOK, "roles.open");
        y = row(host, x, y, w, Items.CHEST, "roles.screen");
        y = row(host, x, y, w, ModItems.ORDERS_SCROLL.get(), "roles.simple");
        y = row(host, x, y, w, Items.LEAD, "roles.simple_village");
        y = row(host, x, y, w, Items.NAME_TAG, "roles.full");
        y = row(host, x, y, w, Items.WRITABLE_BOOK, "roles.full_needs");
        return HelpWidgets.inset(host, x, y, w, t("good"), List.of(t("roles.open_scroll"), t("roles.open_camel"), t("roles.open_bells"),
                t("roles.open_personal"), t("roles.full_village"), t("roles.far")));
    }
}

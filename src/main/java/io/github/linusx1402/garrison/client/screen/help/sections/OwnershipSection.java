package io.github.linusx1402.garrison.client.screen.help.sections;

import io.github.linusx1402.garrison.client.screen.Host;
import io.github.linusx1402.garrison.client.screen.help.HelpContext;
import io.github.linusx1402.garrison.client.screen.help.HelpWidgets;
import static io.github.linusx1402.garrison.client.screen.help.sections.SectionParts.t;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Help section "ownership": who manages an owned settlement, getting one, and the player lists. */
public final class OwnershipSection {
    private OwnershipSection() {}

    public static int build(Host host, HelpContext c, int x, int y, int w) {
        y = HelpWidgets.lead(host, x, y, w, t("ownership.lead"));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.WRITABLE_BOOK), t("ownership.what.label"), t("ownership.what"));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.EMERALD), t("ownership.get.label"), t("ownership.get"));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.GOLD_INGOT), t("ownership.limit.label"), t("ownership.limit", c.ownedLimit(), c.claimPrice()));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.GOLDEN_HELMET), t("ownership.owner.label"), t("ownership.owner"));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.ENDER_PEARL), t("ownership.transfer.label"), t("ownership.transfer"));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.PAPER), t("ownership.lists.label"), t("ownership.lists"));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.BARRIER), t("ownership.blacklist.label"), t("ownership.blacklist"));
        List<Component> bullets = new ArrayList<>();
        bullets.add(t("ownership.lists_only"));
        bullets.add(t("ownership.blacklist_exempt"));
        bullets.add(t("ownership.moved"));
        bullets.add(t("ownership.moved_gear"));
        bullets.add(t(c.managersMayRemoveGuards() ? "ownership.takeout_on" : "ownership.takeout_off"));
        return HelpWidgets.inset(host, x, y, w, t("good"), bullets);
    }
}

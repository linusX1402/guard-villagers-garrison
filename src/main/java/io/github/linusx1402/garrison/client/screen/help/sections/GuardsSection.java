package io.github.linusx1402.garrison.client.screen.help.sections;

import io.github.linusx1402.garrison.client.screen.Host;
import io.github.linusx1402.garrison.client.screen.help.HelpContext;
import io.github.linusx1402.garrison.client.screen.help.HelpWidgets;
import static io.github.linusx1402.garrison.client.screen.help.sections.SectionParts.t;
import java.util.List;
import io.github.linusx1402.garrison.client.screen.Ui;
import io.github.linusx1402.garrison.model.GuardRole;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Help section "guards": the four guard kinds, names and gender, orders, recruiting strays. */
public final class GuardsSection {
    private GuardsSection() {}

    public static int build(Host host, HelpContext c, int x, int y, int w) {
        y = HelpWidgets.lead(host, x, y, w, t("guards.lead"));
        y = HelpWidgets.iconRow(host, x, y, w, Ui.roleIcon(GuardRole.HOME), t("guards.village.label"), t("guards.village"));
        y = HelpWidgets.iconRow(host, x, y, w, Ui.roleIcon(GuardRole.AREA), t("guards.settlement.label"), t("guards.settlement"));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.CAMPFIRE), t("guards.personal.label"), t("guards.personal"));
        y = HelpWidgets.iconRow(host, x, y, w, Ui.roleIcon(GuardRole.PATROL), t("guards.stray.label"), t("guards.stray", c.strayVillageRange()));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.NAME_TAG), t("guards.names.label"), t("guards.names"));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.NAME_TAG), t("guards.names_own.label"), t("guards.names_own"));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.WRITABLE_BOOK), t("guards.rename.label"), t("guards.rename"));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.PLAYER_HEAD), t("guards.gender.label"), t("guards.gender"));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.LEAD), t("guards.orders.label"), t("guards.orders"));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.LEAD), t("guards.orders_own.label"), t("guards.orders_own"));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.EMERALD), t("guards.orders_trust.label"), t("guards.orders_trust"));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.EMERALD), t("guards.who.label"), t("guards.who", c.strayRecruitCost()));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.FILLED_MAP), t("guards.page.label"), t("guards.page"));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.WRITABLE_BOOK), t("guards.details.label"), t("guards.details"));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.CLOCK), t("guards.list.label"), t("guards.list", c.rosterStaleDays()));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.GOAT_HORN), t("guards.horn.label"), t("guards.horn"));
        return HelpWidgets.inset(host, x, y, w, t("good"),
                List.of(t("guards.join"), t("guards.join_move"), t("guards.join_out"), t("guards.members"), t("guards.card"), t("guards.safe")));
    }
}

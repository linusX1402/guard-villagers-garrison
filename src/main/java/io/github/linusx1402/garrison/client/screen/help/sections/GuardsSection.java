package io.github.linusx1402.garrison.client.screen.help.sections;

import io.github.linusx1402.garrison.client.screen.Host;
import io.github.linusx1402.garrison.client.screen.help.HelpContext;
import io.github.linusx1402.garrison.client.screen.help.HelpWidgets;
import static io.github.linusx1402.garrison.client.screen.help.sections.SectionParts.t;
import java.util.List;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Help section "guards": the four guard kinds, names and gender, orders, recruiting strays. */
public final class GuardsSection {
    private GuardsSection() {}

    public static int build(Host host, HelpContext c, int x, int y, int w) {
        y = HelpWidgets.lead(host, x, y, w, t("guards.lead"));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.IRON_HELMET), t("guards.village.label"), t("guards.village"));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.GOLDEN_HELMET), t("guards.settlement.label"), t("guards.settlement"));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.CAMPFIRE), t("guards.personal.label"), t("guards.personal"));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.LEATHER_BOOTS), t("guards.stray.label"), t("guards.stray", c.strayVillageRange()));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.NAME_TAG), t("guards.names.label"), t("guards.names"));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.PLAYER_HEAD), t("guards.gender.label"), t("guards.gender"));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.LEAD), t("guards.orders.label"), t("guards.orders"));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.EMERALD), t("guards.who.label"), t("guards.who", c.strayRecruitCost()));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.FILLED_MAP), t("guards.list.label"), t("guards.list", c.rosterStaleDays()));
        return HelpWidgets.inset(host, x, y, w, t("good"),
                List.of(t("guards.join"), t("guards.members"), t("guards.nostray"), t("guards.card"), t("guards.safe")));
    }
}

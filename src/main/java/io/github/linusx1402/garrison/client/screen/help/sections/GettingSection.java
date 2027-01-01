package io.github.linusx1402.garrison.client.screen.help.sections;

import io.github.linusx1402.garrison.client.screen.Host;
import io.github.linusx1402.garrison.client.screen.help.HelpContext;
import io.github.linusx1402.garrison.client.screen.help.HelpWidgets;
import static io.github.linusx1402.garrison.client.screen.help.sections.SectionParts.t;
import io.github.linusx1402.garrison.network.NetLimits;
import java.util.List;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Help section "getting". */
public final class GettingSection {
    private GettingSection() {}

    public static int build(Host host, HelpContext c, int x, int y, int w) {
        y = HelpWidgets.lead(host, x, y, w, t("getting.lead"));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.IRON_CHESTPLATE), t("getting.caps.label"), t("getting.caps", c.settlementGuardCaps().min(), c.settlementGuardCaps().max(), c.personalGuardCap()));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.EMERALD), t("getting.recruit.label"), t("getting.recruit", c.recruitMinReputation(), c.recruitBaseCost(), c.recruitCostStep(), c.recruitMountedSurcharge()));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.SADDLE), t("getting.mounted.label"), t("getting.mounted", c.recruitMountedSurcharge()));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.IRON_HELMET), t("getting.gear.label"), t("getting.gear", c.gearArmourPercent(), c.gearWeaponPercent(), c.gearOffhandPercent()));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.CLOCK), t("getting.after.label"), t("getting.after"));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.IRON_SWORD), t("getting.convert.label"), t("getting.convert", c.convertMinReputation()));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.BELL), t("getting.move.label"), t("getting.move", (int) NetLimits.ORDERS_REACH));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.BOOK), t("getting.move_rules.label"), t("getting.move_rules"));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.LEAD), t("getting.move_out.label"), t("getting.move_out"));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.BARRIER), t("getting.release.label"), t("getting.release"));
        return HelpWidgets.inset(host, x, y, w, t("good"), List.of(t("getting.caps_over"), t("getting.caps_page"), t("getting.card"),
                t("getting.gear_detail"), t("getting.release_to"), t("getting.release_else")));
    }
}

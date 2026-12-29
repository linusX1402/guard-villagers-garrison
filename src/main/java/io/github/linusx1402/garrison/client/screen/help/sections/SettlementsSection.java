package io.github.linusx1402.garrison.client.screen.help.sections;

import io.github.linusx1402.garrison.client.screen.Host;
import io.github.linusx1402.garrison.client.screen.help.HelpContext;
import io.github.linusx1402.garrison.client.screen.help.HelpRecipes;
import io.github.linusx1402.garrison.client.screen.help.HelpWidgets;
import static io.github.linusx1402.garrison.client.screen.help.sections.SectionParts.t;
import java.util.List;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Help section "settlements": the Scribe's Desk, founding, names, reach, breaking and dissolving. */
public final class SettlementsSection {
    private SettlementsSection() {}

    public static int build(Host host, HelpContext c, int x, int y, int w) {
        y = HelpWidgets.lead(host, x, y, w, t("settlements.lead"));
        y = SectionParts.recipe(host, x, y, w, HelpRecipes.BOARD);
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.BELL), t("settlements.use.label"), t("settlements.use"));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.BANNER.blue()), t("settlements.place.label"), t("settlements.place", c.promptNear(), c.promptFar()));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.WRITABLE_BOOK), t("settlements.found.label"), t("settlements.found"));
        // One row for naming, so the Waystones naming rules can change in one place.
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.NAME_TAG), t("settlements.names.label"), t("settlements.names"));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.PAPER), t("settlements.rename.label"), t("settlements.rename"));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.COMPASS), t("settlements.reach.label"), t("settlements.reach", c.villageReach(), c.boardReach()));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.IRON_PICKAXE), t("settlements.break.label"), t("settlements.break", c.promptNear()));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.TNT), t("settlements.dissolve.label"), t("settlements.dissolve"));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.SPYGLASS), t("settlements.detect.label"),
                t(c.autoDetectVillages() ? "settlements.detect_on" : "settlements.detect_off"));
        return HelpWidgets.inset(host, x, y, w, t("good"),
                List.of(t("settlements.far"), t("settlements.dissolve_guards"), t("settlements.dissolve_owned"),
                        t("settlements.dissolve_strays"), t("settlements.dissolve_unloaded"), t("settlements.commands")));
    }
}

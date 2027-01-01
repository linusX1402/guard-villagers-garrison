package io.github.linusx1402.garrison.client.screen.help.sections;

import io.github.linusx1402.garrison.client.screen.Host;
import io.github.linusx1402.garrison.client.screen.help.HelpContext;
import io.github.linusx1402.garrison.client.screen.help.HelpRecipes;
import io.github.linusx1402.garrison.client.screen.help.HelpWidgets;
import static io.github.linusx1402.garrison.client.screen.help.sections.SectionParts.t;
import io.github.linusx1402.garrison.land.SettlementLevel;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Help section "settlements": the Scribe's Desk, founding, land, levels, names, breaking and dissolving. */
public final class SettlementsSection {
    private SettlementsSection() {}

    public static int build(Host host, HelpContext c, int x, int y, int w) {
        y = HelpWidgets.lead(host, x, y, w, t("settlements.lead"));
        y = SectionParts.recipe(host, x, y, w, HelpRecipes.BOARD);
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.BELL), t("settlements.use.label"), t("settlements.use"));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.BANNER.blue()), t("settlements.place.label"), t("settlements.place"));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.WRITABLE_BOOK), t("settlements.found.label"), t("settlements.found"));
        // One row for naming, so the Waystones naming rules can change in one place.
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.NAME_TAG), t("settlements.names.label"), t("settlements.names"));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.PAPER), t("settlements.rename.label"), t("settlements.rename"));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.COMPASS), t("settlements.land.label"), t("settlements.land"));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.OAK_FENCE), t("settlements.padding.label"), t("settlements.padding"));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.MAP), t("settlements.claim.label"), t("settlements.claim"));
        y = HelpWidgets.lead(host, x, y, w, t("settlements.levels"));
        List<HelpWidgets.Key> levels = new ArrayList<>();
        for (SettlementLevel level : SettlementLevel.values()) {
            HelpContext.Level l = c.level(level);
            Component name = Component.translatable("screen.guardvillagersgarrison.board.settlement.level." + level.key());
            levels.add(new HelpWidgets.Key(name, level == SettlementLevel.OUTPOST ? t("settlements.level", l.chunks(), l.guards())
                    : t("settlements.level_rep", l.chunks(), l.guards(), l.reputation())));
        }
        y = HelpWidgets.keyTable(host, x, y, w, levels);
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.EMERALD), t("settlements.upgrade.label"), t("settlements.upgrade"));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.GOLD_INGOT), t("settlements.border.label"), t("settlements.border"));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.IRON_PICKAXE), t("settlements.break.label"), t("settlements.break"));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.TNT), t("settlements.dissolve.label"), t("settlements.dissolve"));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.OAK_DOOR), t("settlements.abandon.label"), t("settlements.abandon"));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.SPYGLASS), t("settlements.detect.label"),
                t(c.autoDetectVillages() ? "settlements.detect_on" : "settlements.detect_off"));
        return HelpWidgets.inset(host, x, y, w, t("good"),
                List.of(t("settlements.release"), t("settlements.homes"), t("settlements.old"), t("settlements.dissolve_guards"),
                        t("settlements.dissolve_owned"), t("settlements.dissolve_strays"), t("settlements.commands")));
    }
}

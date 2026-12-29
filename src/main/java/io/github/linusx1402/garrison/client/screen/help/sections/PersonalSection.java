package io.github.linusx1402.garrison.client.screen.help.sections;

import io.github.linusx1402.garrison.client.screen.Host;
import io.github.linusx1402.garrison.client.screen.help.HelpContext;
import io.github.linusx1402.garrison.client.screen.help.HelpWidgets;
import static io.github.linusx1402.garrison.client.screen.help.sections.SectionParts.t;
import io.github.linusx1402.garrison.client.screen.PersonalClient;
import java.util.List;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Help section "personal". */
public final class PersonalSection {
    private PersonalSection() {}

    public static int build(Host host, HelpContext c, int x, int y, int w) {
        y = HelpWidgets.lead(host, x, y, w, t("personal.lead"));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.COMPASS), t("personal.screen.label"), t("personal.screen", PersonalClient.OPEN_KEY.getTranslatedKeyMessage(), c.personalGuardCap()));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.PLAYER_HEAD), t("personal.list.label"), t("personal.list", PersonalClient.OPEN_KEY.getTranslatedKeyMessage(), c.personalGuardCap()));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.FILLED_MAP), t("personal.far.label"), t("personal.far"));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.NAME_TAG), t("personal.rows.label"), t("personal.rows"));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.LEAD), t("personal.orders.label"), t("personal.orders"));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.BELL), t("personal.move.label"), t("personal.move"));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.ENDER_PEARL), t("personal.recall.label"), t("personal.recall"));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.SHIELD), t("personal.multi.label"), t("personal.multi"));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.CAMPFIRE), t("personal.camp_what.label"), t("personal.camp_what"));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.OAK_SIGN), t("personal.camp.label"), t("personal.camp", c.campMaxRadius(), c.campMaxPosts()));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.BED.red()), t("personal.camp_set.label"), t("personal.camp_set"));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.TNT), t("personal.camp_break.label"), t("personal.camp_break"));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.IRON_HELMET), t("personal.camp_guards.label"), t("personal.camp_guards"));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.LEATHER_BOOTS), t("personal.camp_route.label"), t("personal.camp_route"));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.WRITABLE_BOOK), t("personal.camp_draw.label"), t("personal.camp_draw"));
        y = HelpWidgets.keyTable(host, x, y, w, List.of(
                new HelpWidgets.Key(t("personal.draw.select"), t("personal.draw.select.what")),
                new HelpWidgets.Key(t("personal.draw.area"), t("personal.draw.area.what")),
                new HelpWidgets.Key(t("personal.draw.post"), t("personal.draw.post.what")),
                new HelpWidgets.Key(t("personal.draw.patrol"), t("personal.draw.patrol.what")),
                new HelpWidgets.Key(t("personal.draw.remove"), t("personal.draw.remove.what"))));
        return HelpWidgets.inset(host, x, y, w, t("good"), List.of(t("personal.states"), t("personal.dismiss"), t("personal.recall_not"),
                t("personal.camp_stays"), t("personal.camp_away"), t("personal.camp_end")));
    }
}

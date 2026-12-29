package io.github.linusx1402.garrison.client.screen.help.sections;

import io.github.linusx1402.garrison.client.screen.Host;
import io.github.linusx1402.garrison.client.screen.help.HelpContext;
import io.github.linusx1402.garrison.client.screen.help.HelpWidgets;
import static io.github.linusx1402.garrison.client.screen.help.sections.SectionParts.t;
import java.util.List;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Help section "sending". */
public final class SendingSection {
    private SendingSection() {}

    public static int build(Host host, HelpContext c, int x, int y, int w) {
        y = HelpWidgets.lead(host, x, y, w, t("sending.lead"));
        y = HelpWidgets.steps(host, x, y, w, List.of(t("sending.select"), t("sending.assign")));
        y = HelpWidgets.keyTable(host, x, y, w, List.of(
                new HelpWidgets.Key(t("sending.k.horse"), t("sending.k.horse.what")),
                new HelpWidgets.Key(t("sending.k.home"), t("sending.k.home.what")),
                new HelpWidgets.Key(t("sending.k.leave"), t("sending.k.leave.what"))));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.CAMPFIRE), t("sending.camp.label"), t("sending.camp"));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.LEAD), t("sending.unassign.label"), t("sending.unassign"));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.NAME_TAG), t("sending.numbers.label"), t("sending.numbers"));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.GLOWSTONE_DUST), t("sending.highlight.label"), t("sending.highlight"));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.ARROW), t("sending.follow.label"), t("sending.follow"));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.FILLED_MAP), t("sending.places.label"), t("sending.places"));
        return HelpWidgets.inset(host, x, y, w, t("good"), List.of(t("sending.post"), t("sending.area"), t("sending.reach", c.scrollOrderRange()),
                t("sending.select_reach"), t("sending.select_card"), t("sending.mount_village"), t("sending.home_card")));
    }
}

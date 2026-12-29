package io.github.linusx1402.garrison.client.screen.help.sections;

import io.github.linusx1402.garrison.client.screen.Host;
import io.github.linusx1402.garrison.client.screen.help.HelpContext;
import io.github.linusx1402.garrison.client.screen.help.HelpWidgets;
import static io.github.linusx1402.garrison.client.screen.help.sections.SectionParts.t;
import java.util.List;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Help section "rank": what earns the commander rank and how to confirm it. */
public final class RankSection {
    private RankSection() {}

    public static int build(Host host, HelpContext c, int x, int y, int w) {
        y = HelpWidgets.lead(host, x, y, w, t("rank.lead"));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.EXPERIENCE_BOTTLE), t("rank.service.label"), t("rank.service", c.threshold(), c.requiredKills()));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.EMERALD), t("rank.earn.label"), t("rank.earn"));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.IRON_SWORD), t("rank.penalty.label"), t("rank.penalty"));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.WRITABLE_BOOK), t("rank.confirm.label"), t("rank.confirm"));
        return HelpWidgets.inset(host, x, y, w, t("good"),
                List.of(t("rank.permanent"), t("rank.repeat"), t("rank.spawner"), t("rank.hostile"), t("rank.hostile_own")));
    }
}

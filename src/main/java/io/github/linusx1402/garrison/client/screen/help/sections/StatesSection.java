package io.github.linusx1402.garrison.client.screen.help.sections;

import io.github.linusx1402.garrison.client.screen.Host;
import io.github.linusx1402.garrison.client.screen.help.HelpContext;
import io.github.linusx1402.garrison.client.screen.help.HelpWidgets;
import static io.github.linusx1402.garrison.client.screen.help.sections.SectionParts.t;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Help section "states". */
public final class StatesSection {
    private StatesSection() {}

    private static int row(Host host, int x, int y, int w, Item icon, String key, Object... args) {
        return HelpWidgets.iconRow(host, x, y, w, new ItemStack(icon), t(key + ".label"), t(key, args));
    }

    public static int build(Host host, HelpContext c, int x, int y, int w) {
        y = HelpWidgets.lead(host, x, y, w, t("states.lead"));
        y = row(host, x, y, w, Items.COBWEB, "states.stuck", c.stuckAfter(), c.stuckRetryMinutes());
        y = row(host, x, y, w, Items.FILLED_MAP, "states.stuck_marks");
        y = row(host, x, y, w, Items.BARRIER, "states.blocked");
        y = row(host, x, y, w, Items.IRON_BARS, "states.blocked_fix");
        y = row(host, x, y, w, Items.CLOCK, "states.hold", c.holdMinutes());
        y = row(host, x, y, w, Items.LEAD, "states.pulled", c.returnDistance());
        return row(host, x, y, w, Items.GLASS, "states.unloaded");
    }
}

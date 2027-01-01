package io.github.linusx1402.garrison.client.screen.help.sections;

import io.github.linusx1402.garrison.client.screen.Host;
import io.github.linusx1402.garrison.client.screen.help.HelpContext;
import io.github.linusx1402.garrison.client.screen.help.HelpWidgets;
import io.github.linusx1402.garrison.registry.ModItems;
import static io.github.linusx1402.garrison.client.screen.help.sections.SectionParts.t;
import java.util.List;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Help section "mounted". */
public final class MountedSection {
    private MountedSection() {}

    private static int row(Host host, int x, int y, int w, Item icon, String key, Object... args) {
        return HelpWidgets.iconRow(host, x, y, w, new ItemStack(icon), t(key + ".label"), t(key, args));
    }

    public static int build(Host host, HelpContext c, int x, int y, int w) {
        y = HelpWidgets.lead(host, x, y, w, t("mounted.lead"));
        y = row(host, x, y, w, Items.SADDLE, "mounted.from", c.mountedGuardsPerVillage(), c.recruitMountedSurcharge());
        y = row(host, x, y, w, Items.GOLDEN_CARROT, "mounted.horses", c.mountSearchRadius());
        y = row(host, x, y, w, Items.APPLE, "mounted.usable");
        y = row(host, x, y, w, ModItems.ORDERS_SCROLL.get(), "mounted.scroll", c.scrollOrderRange());
        y = row(host, x, y, w, Items.BELL, "mounted.command");
        y = row(host, x, y, w, Items.IRON_SPEAR, "mounted.remount", c.remountRadius(), c.remountSeconds());
        y = row(host, x, y, w, Items.FILLED_MAP, "mounted.duties", c.detourFactor(), c.detourSlack());
        y = row(host, x, y, w, Items.GLOWSTONE_DUST, "mounted.refused");
        y = row(host, x, y, w, Items.ARROW, "mounted.follow", c.mountedFollowStart(), c.mountedFollowStop(), c.mountedCatchUp(), c.mountedTeleport());
        y = row(host, x, y, w, Items.CACTUS, "mounted.camels");
        y = row(host, x, y, w, Items.LADDER, "mounted.camel_height");
        y = row(host, x, y, w, Items.SADDLE, "mounted.pair");
        y = row(host, x, y, w, Items.COMPASS, "mounted.swap");
        y = row(host, x, y, w, Items.PAPER, "mounted.pair.list");
        y = row(host, x, y, w, Items.TRIPWIRE_HOOK, "mounted.pair.orders");
        y = row(host, x, y, w, Items.NAME_TAG, "mounted.pair.take");
        y = row(host, x, y, w, Items.SHIELD, "mounted.pair.succession");
        y = row(host, x, y, w, Items.IRON_SWORD, "mounted.pair.over");
        y = row(host, x, y, w, Items.PLAYER_HEAD, "mounted.player");
        y = row(host, x, y, w, Items.CARROT_ON_A_STICK, "mounted.player_off");
        y = row(host, x, y, w, Items.LEAD, "mounted.donkeys");
        y = row(host, x, y, w, Items.HAY_BLOCK, "mounted.stable", c.stableWeight());
        y = row(host, x, y, w, Items.HAY_BLOCK, "mounted.stable_holds");
        y = row(host, x, y, w, Items.SAND, "mounted.desert");
        y = row(host, x, y, w, Items.SAND, "mounted.yard");
        return HelpWidgets.inset(host, x, y, w, t("good"), List.of(t("mounted.keeps"), t("mounted.vanilla"), t("mounted.lunge"),
                t("mounted.click_rider"), t("mounted.no_board"), t("mounted.stable_foot")));
    }
}

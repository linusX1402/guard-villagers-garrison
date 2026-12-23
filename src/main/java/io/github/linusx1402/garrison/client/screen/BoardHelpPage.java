package io.github.linusx1402.garrison.client.screen;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.client.orders.OrdersClient;
import io.github.linusx1402.garrison.client.screen.widget.RoleLine;
import io.github.linusx1402.garrison.client.screen.widget.SectionHeader;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.network.NetLimits;
import io.github.linusx1402.garrison.reputation.RankProgress;
import io.github.linusx1402.garrison.registry.ModItems;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.fml.ModList;

/**
<<<<<<< HEAD
 * The in-game guide: rank, orders, guard roles and orders, trust, and what this mod is. Scrolls with the page. Each
=======
 * The in-game guide: rank, baton, guard roles and orders, trust, and what this mod is. Scrolls with the page. Each
>>>>>>> 767eaa1 (Fold the guide's sections under clickable headings)
 * section folds under its heading (all folded at first); which are open lives in {@link BoardContext#helpOpen}.
 */
final class BoardHelpPage {
    private static final String K = BoardContext.K + "help.";
    private static final int SECTION_GAP = 6;
    /** Gap below a folded heading, so the headings read as a list. */
    private static final int FOLDED_GAP = 2;

    static final String RANK = "rank";
<<<<<<< HEAD
    static final String ORDERS = "orders";
=======
    static final String BATON = "baton";
>>>>>>> 767eaa1 (Fold the guide's sections under clickable headings)
    static final String ROLES = "roles";
    static final String TRUST = "trust";
    static final String ABOUT = "about";

    private BoardHelpPage() {}

    static void build(BoardContext c) {
        Host host = c.host();
        int x = c.x();
        int w = c.w();
        RankProgress r = c.snap().rank();
        int y = c.top();

        y = header(c, y, Items.BANNER.blue(), RANK);
        if (c.helpOpen.contains(RANK)) {
            y = Ui.text(host, x, y, w, Component.translatable(K + "rank.earn"));
            y = Ui.text(host, x, y, w, Component.translatable(K + "rank.repeat"));
            y = Ui.text(host, x, y, w, Component.translatable(K + "rank.penalty"));
            y = Ui.text(host, x, y, w, Component.translatable(K + "rank.service", Ui.whole(r.threshold()), r.requiredKills()));
            y = Ui.text(host, x, y, w, Component.translatable(K + "rank.confirm"));
        }

<<<<<<< HEAD
        y = header(c, gap(c, y, RANK), ModItems.ORDERS_SCROLL.get(), ORDERS);
        if (c.helpOpen.contains(ORDERS)) {
            y = Ui.text(host, x, y, w, Component.translatable(K + "orders.craft"));
            y = Ui.text(host, x, y, w, Component.translatable(K + "orders.select"));
            y = Ui.text(host, x, y, w, Component.translatable(K + "orders.use"));
            y = Ui.text(host, x, y, w, Component.translatable(K + "orders.modes"));
            y = Ui.text(host, x, y, w, Component.translatable(K + "orders.height", OrdersClient.HEIGHT_KEY.getTranslatedKeyMessage()));
            y = Ui.text(host, x, y, w, Component.translatable(K + "orders.names", OrdersClient.RENAME_KEY.getTranslatedKeyMessage()));
            y = Ui.text(host, x, y, w, Component.translatable(K + "orders.routes"));
            y = Ui.text(host, x, y, w, Component.translatable(K + "orders.join"));
            y = Ui.text(host, x, y, w, Component.translatable(K + "orders.remove"));
            y = Ui.text(host, x, y, w, Component.translatable(K + "orders.guard"));
        }

        y = header(c, gap(c, y, ORDERS), Items.IRON_HELMET, ROLES);
=======
        y = header(c, gap(c, y, RANK), Items.GOLD_INGOT, BATON);
        if (c.helpOpen.contains(BATON)) {
            y = Ui.text(host, x, y, w, Component.translatable(K + "baton.craft"));
            y = Ui.text(host, x, y, w, Component.translatable(K + "baton.select"));
            y = Ui.text(host, x, y, w, Component.translatable(K + "baton.use"));
            y = Ui.text(host, x, y, w, Component.translatable(K + "baton.modes"));
            y = Ui.text(host, x, y, w, Component.translatable(K + "baton.height", BatonClient.HEIGHT_KEY.getTranslatedKeyMessage()));
            y = Ui.text(host, x, y, w, Component.translatable(K + "baton.guard"));
        }

        y = header(c, gap(c, y, BATON), Items.IRON_HELMET, ROLES);
>>>>>>> 767eaa1 (Fold the guide's sections under clickable headings)
        if (c.helpOpen.contains(ROLES)) {
            y = Ui.text(host, x, y, w, Component.translatable(K + "roles.intro"));
            for (GuardRole role : new GuardRole[] {GuardRole.HOME, GuardRole.STAY, GuardRole.AREA, GuardRole.POST, GuardRole.PATROL}) {
                RoleLine line = new RoleLine(host.font(), x, y, w, Ui.roleIcon(role), Ui.roleName(role),
                        Component.translatable(K + "roles." + role.name().toLowerCase(java.util.Locale.ROOT)));
                host.add(line);
                y += line.getHeight() + 3;
            }
            y = Ui.text(host, x, y + 2, w, Component.translatable(K + "orders.recruit"));
            y = Ui.text(host, x, y, w, Component.translatable(K + "orders.open"));
            y = Ui.text(host, x, y, w, Component.translatable(K + "orders.simple"));
            y = Ui.text(host, x, y, w, Component.translatable(K + "orders.full"));
            y = Ui.text(host, x, y, w, Component.translatable(K + "orders.far"));
            y = Ui.text(host, x, y, w, Component.translatable(K + "orders.bell"));
        }

        y = header(c, gap(c, y, ROLES), Items.EMERALD, TRUST);
        if (c.helpOpen.contains(TRUST)) {
            y = Ui.text(host, x, y, w, Component.translatable(K + "trust.what"));
            y = Ui.text(host, x, y, w, Component.translatable(K + "trust.limit", NetLimits.TRUSTED_PLAYERS));
        }

        y = header(c, gap(c, y, TRUST), Items.BOOK, ABOUT);
        if (c.helpOpen.contains(ABOUT)) {
            y = Ui.text(host, x, y, w, Component.translatable(K + "about.what"));
            Component version = ModList.get().getModContainerById(GarrisonMod.MOD_ID)
                    .map(m -> Component.translatable(K + "about.version", m.getModInfo().getVersion().toString()))
                    .orElse(null);
            if (version != null) y = Ui.text(host, x, y, w, version, Theme.MUTED);
            Ui.text(host, x, y, w, Component.translatable(K + "about.requires"), Theme.MUTED);
        }
    }

    /** The space before the next heading: a full gap after an open section, a small one after a folded heading. */
    private static int gap(BoardContext c, int y, String previous) {
        return y + (c.helpOpen.contains(previous) ? SECTION_GAP : FOLDED_GAP);
    }

    private static int header(BoardContext c, int y, Item item, String key) {
        return header(c, y, new ItemStack(item), key);
    }

    private static int header(BoardContext c, int y, ItemStack icon, String key) {
        boolean open = c.helpOpen.contains(key);
        SectionHeader header = new SectionHeader(c.host().font(), c.x(), y, c.w(), icon, Component.translatable(K + "h." + key), open, b -> {
            if (!c.helpOpen.remove(key)) c.helpOpen.add(key);
            c.host().rebuild();
        });
        c.host().add(header);
        return y + SectionHeader.HEIGHT + 3;
    }
}

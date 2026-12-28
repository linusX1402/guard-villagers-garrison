package io.github.linusx1402.garrison.client.screen.help;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.client.orders.OrdersClient;
import io.github.linusx1402.garrison.client.screen.Host;
import io.github.linusx1402.garrison.client.screen.PersonalClient;
import io.github.linusx1402.garrison.client.screen.Theme;
import io.github.linusx1402.garrison.client.screen.Ui;
import io.github.linusx1402.garrison.client.screen.widget.RecipeGrid;
import io.github.linusx1402.garrison.client.screen.widget.RoleLine;
import io.github.linusx1402.garrison.client.screen.widget.SectionHeader;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.network.NetLimits;
import io.github.linusx1402.garrison.registry.ModItems;
import java.util.List;
import java.util.Locale;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.fml.ModList;

/**
 * The in-game guide, built once for every screen that shows it (Scribe's Desk, Personal Guards via {@code HelpScreen}):
 * rank, settlements and desks, guard kinds, getting and keeping guards, personal guards and the camp, orders, sending guards, guard roles, trust, and what this mod is. Each section folds under its heading (all folded at first);
 * which are open lives in a {@link HelpState}. New sections are added to {@link #SECTIONS} (and {@link HelpKeys#ORDER}) only.
 */
public final class HelpBook {
    private static final String K = HelpKeys.LANG_PREFIX;
    private static final int SECTION_GAP = 6;
    /** Gap below a folded heading, so the headings read as a list. */
    private static final int FOLDED_GAP = 2;

    /** All sections in display order; same keys, same order as {@link HelpKeys#ORDER}. */
    static final List<HelpSection> SECTIONS = List.of(
            new HelpSection(HelpKeys.RANK, () -> new ItemStack(Items.BANNER.blue()), HelpBook::rank),
            new HelpSection(HelpKeys.SETTLEMENTS, () -> new ItemStack(Items.BELL), HelpBook::settlements),
            new HelpSection(HelpKeys.OWNERSHIP, () -> new ItemStack(Items.WRITABLE_BOOK), HelpBook::ownership),
            new HelpSection(HelpKeys.GUARDS, () -> new ItemStack(Items.SHIELD), HelpBook::guards),
            new HelpSection(HelpKeys.GETTING, () -> new ItemStack(Items.EMERALD), HelpBook::getting),
            new HelpSection(HelpKeys.PERSONAL, () -> new ItemStack(Items.CAMPFIRE), HelpBook::personal),
            new HelpSection(HelpKeys.ORDERS, () -> new ItemStack(ModItems.ORDERS_SCROLL.get()), HelpBook::orders),
            new HelpSection(HelpKeys.SENDING, () -> new ItemStack(Items.LEAD), HelpBook::sending),
            new HelpSection(HelpKeys.MOUNTED, () -> new ItemStack(Items.SADDLE), HelpBook::mounted),
            new HelpSection(HelpKeys.ROLES, () -> new ItemStack(Items.IRON_HELMET), HelpBook::roles),
            new HelpSection(HelpKeys.STATES, () -> new ItemStack(Items.COMPASS), HelpBook::states),
            new HelpSection(HelpKeys.TRUST, () -> new ItemStack(Items.EMERALD), HelpBook::trust),
            new HelpSection(HelpKeys.ENCHANTMENTS, () -> new ItemStack(Items.ENCHANTED_BOOK), HelpBook::enchantments),
            new HelpSection(HelpKeys.ABOUT, () -> new ItemStack(Items.BOOK), HelpBook::about));

    private HelpBook() {}

    /**
     * Adds the whole guide to {@code host} from {@code top}, {@code w} wide at {@code x}. Returns the y below it.
     * Toggling a heading rebuilds the host.
     */
    public static int build(Host host, HelpState state, HelpContext ctx, int x, int top, int w) {
        int y = top;
        for (int i = 0; i < SECTIONS.size(); i++) {
            HelpSection s = SECTIONS.get(i);
            if (i > 0) y += state.isOpen(SECTIONS.get(i - 1).key()) ? SECTION_GAP : FOLDED_GAP;
            boolean open = state.isOpen(s.key());
            host.add(new SectionHeader(host.font(), x, y, w, s.icon().get(), Component.translatable(K + "h." + s.key()), open, b -> {
                state.toggle(s.key());
                host.rebuild();
            }));
            y += SectionHeader.HEIGHT + 3;
            if (open) y = s.body().build(host, ctx, x, y, w);
        }
        return y;
    }

    private static int rank(Host host, HelpContext c, int x, int y, int w) {
        y = Ui.text(host, x, y, w, Component.translatable(K + "rank.earn"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "rank.repeat"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "rank.penalty"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "rank.service", c.threshold(), c.requiredKills()));
        return Ui.text(host, x, y, w, Component.translatable(K + "rank.confirm"));
    }

    private static int settlements(Host host, HelpContext c, int x, int y, int w) {
        y = Ui.text(host, x, y, w, Component.translatable(K + "settlements.craft"));
        y = recipe(host, x, y, w, HelpRecipes.BOARD);
        y = Ui.text(host, x, y, w, Component.translatable(K + "settlements.names"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "settlements.rename"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "settlements.reach", c.villageReach(), c.boardReach()));
        y = Ui.text(host, x, y, w, Component.translatable(K + "settlements.place", c.promptNear(), c.promptFar()));
        y = Ui.text(host, x, y, w, Component.translatable(K + "settlements.break", c.promptNear()));
        y = Ui.text(host, x, y, w, Component.translatable(K + "settlements.dissolve"));
        return Ui.text(host, x, y, w, Component.translatable(K + (c.autoDetectVillages() ? "settlements.detect_on" : "settlements.detect_off")));
    }

    private static int guards(Host host, HelpContext c, int x, int y, int w) {
        y = Ui.text(host, x, y, w, Component.translatable(K + "guards.kinds", c.strayVillageRange()));
        y = Ui.text(host, x, y, w, Component.translatable(K + "guards.join"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "guards.names"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "guards.who", c.strayRecruitCost()));
        return Ui.text(host, x, y, w, Component.translatable(K + "guards.list", c.rosterStaleDays()));
    }

    private static int getting(Host host, HelpContext c, int x, int y, int w) {
        y = Ui.text(host, x, y, w, Component.translatable(K + "getting.caps", c.settlementGuardCap(), c.personalGuardCap()));
        y = Ui.text(host, x, y, w, Component.translatable(K + "getting.recruit", c.recruitMinReputation(), c.recruitBaseCost(), c.recruitCostStep(), c.recruitMountedSurcharge()));
        y = Ui.text(host, x, y, w, Component.translatable(K + "getting.gear", c.gearArmourPercent(), c.gearWeaponPercent(), c.gearOffhandPercent()));
        y = Ui.text(host, x, y, w, Component.translatable(K + "getting.convert", c.convertMinReputation()));
        y = Ui.text(host, x, y, w, Component.translatable(K + "getting.move", (int) NetLimits.ORDERS_REACH));
        return Ui.text(host, x, y, w, Component.translatable(K + "getting.release"));
    }

    private static int personal(Host host, HelpContext c, int x, int y, int w) {
        y = Ui.text(host, x, y, w, Component.translatable(K + "personal.screen", PersonalClient.OPEN_KEY.getTranslatedKeyMessage(), c.personalGuardCap()));
        y = Ui.text(host, x, y, w, Component.translatable(K + "personal.rows"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "personal.orders"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "personal.recall"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "personal.camp", c.campMaxRadius(), c.campMaxPosts()));
        y = Ui.text(host, x, y, w, Component.translatable(K + "personal.camp_draw"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "personal.camp_guards"));
        return Ui.text(host, x, y, w, Component.translatable(K + "personal.camp_route"));
    }

    private static int orders(Host host, HelpContext c, int x, int y, int w) {
        y = recipe(host, x, y, w, HelpRecipes.ORDERS_SCROLL);
        y = Ui.text(host, x, y, w, Component.translatable(K + "orders.craft"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "orders.select"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "orders.use"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "orders.modes"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "orders.camp"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "orders.height", OrdersClient.HEIGHT_KEY.getTranslatedKeyMessage()));
        y = Ui.text(host, x, y, w, Component.translatable(K + "orders.names", OrdersClient.RENAME_KEY.getTranslatedKeyMessage()));
        y = Ui.text(host, x, y, w, Component.translatable(K + "orders.routes"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "orders.spacing", c.patrolSpacing()));
        y = Ui.text(host, x, y, w, Component.translatable(K + "orders.join"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "orders.remove"));
        return Ui.text(host, x, y, w, Component.translatable(K + "orders.empty"));
    }

    private static int sending(Host host, HelpContext c, int x, int y, int w) {
        y = Ui.text(host, x, y, w, Component.translatable(K + "sending.select"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "sending.assign"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "sending.post"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "sending.mount"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "sending.home"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "sending.leave"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "sending.reach", c.scrollOrderRange()));
        y = Ui.text(host, x, y, w, Component.translatable(K + "sending.unassign"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "sending.numbers"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "sending.highlight"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "sending.follow"));
        return Ui.text(host, x, y, w, Component.translatable(K + "sending.places"));
    }

    private static int mounted(Host host, HelpContext c, int x, int y, int w) {
        y = Ui.text(host, x, y, w, Component.translatable(K + "mounted.from", c.recruitMountedSurcharge()));
        y = Ui.text(host, x, y, w, Component.translatable(K + "mounted.horses", c.mountSearchRadius()));
        y = Ui.text(host, x, y, w, Component.translatable(K + "mounted.scroll", c.scrollOrderRange()));
        y = Ui.text(host, x, y, w, Component.translatable(K + "mounted.command"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "mounted.remount", c.remountRadius(), c.remountSeconds()));
        y = Ui.text(host, x, y, w, Component.translatable(K + "mounted.duties", c.detourFactor(), c.detourSlack()));
        y = Ui.text(host, x, y, w, Component.translatable(K + "mounted.vanilla"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "mounted.follow",
                c.mountedFollowStart(), c.mountedFollowStop(), c.mountedCatchUp(), c.mountedTeleport()));
        y = Ui.text(host, x, y, w, Component.translatable(K + "mounted.lunge"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "mounted.camels"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "mounted.pair"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "mounted.pair.orders"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "mounted.pair.succession"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "mounted.player"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "mounted.donkeys"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "mounted.stable", c.stableWeight()));
        return Ui.text(host, x, y, w, Component.translatable(K + "mounted.desert"));
    }

    private static int recipe(Host host, int x, int y, int w, HelpRecipes.Def def) {
        host.add(new RecipeGrid(host.font(), x, y, w, def));
        return y + RecipeGrid.heightFor(host.font(), w, def) + 4;
    }

    private static int roles(Host host, HelpContext c, int x, int y, int w) {
        y = Ui.text(host, x, y, w, Component.translatable(K + "roles.intro"));
        for (GuardRole role : new GuardRole[] {GuardRole.HOME, GuardRole.STAY, GuardRole.AREA, GuardRole.POST, GuardRole.PATROL}) {
            RoleLine line = new RoleLine(host.font(), x, y, w, Ui.roleIcon(role), Ui.roleName(role),
                    Component.translatable(K + "roles." + role.name().toLowerCase(Locale.ROOT)));
            host.add(line);
            y += line.getHeight() + 3;
        }
        y = Ui.text(host, x, y + 2, w, Component.translatable(K + "roles.repair", c.repairThresholdPercent(), c.repairAmountPercent(), c.repairRange(), c.repairCooldownMinutes()));
        y = Ui.text(host, x, y, w, Component.translatable(K + "roles.reload"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "orders.open"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "orders.screen"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "orders.simple"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "orders.full"));
        return Ui.text(host, x, y, w, Component.translatable(K + "orders.far"));
    }

    private static int states(Host host, HelpContext c, int x, int y, int w) {
        y = Ui.text(host, x, y, w, Component.translatable(K + "states.stuck", c.stuckAfter(), c.stuckRetryMinutes()));
        y = Ui.text(host, x, y, w, Component.translatable(K + "states.blocked"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "states.hold", c.holdMinutes()));
        y = Ui.text(host, x, y, w, Component.translatable(K + "states.pulled", c.returnDistance()));
        return Ui.text(host, x, y, w, Component.translatable(K + "states.unloaded"));
    }

    private static int ownership(Host host, HelpContext c, int x, int y, int w) {
        y = Ui.text(host, x, y, w, Component.translatable(K + "ownership.what"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "ownership.get", c.ownedLimit(), c.claimPrice()));
        y = Ui.text(host, x, y, w, Component.translatable(K + "ownership.owner"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "ownership.lists"));
        return Ui.text(host, x, y, w, Component.translatable(K + (c.managersMayRemoveGuards() ? "ownership.takeout_on" : "ownership.takeout_off")));
    }

    private static int trust(Host host, HelpContext c, int x, int y, int w) {
        y = Ui.text(host, x, y, w, Component.translatable(K + "trust.what"));
        return Ui.text(host, x, y, w, Component.translatable(K + "trust.limit", NetLimits.TRUSTED_PLAYERS));
    }

    private static int enchantments(Host host, HelpContext c, int x, int y, int w) {
        y = Ui.text(host, x, y, w, Component.translatable(K + "ench.intro"));
        for (String key : HelpKeys.ENCHANTMENT_ENTRIES) {
            y = Ui.text(host, x, y, w, Component.translatable(K + "ench." + key));
        }
        return y;
    }

    private static int about(Host host, HelpContext c, int x, int y, int w) {
        y = Ui.text(host, x, y, w, Component.translatable(K + "about.what"));
        Component version = ModList.get().getModContainerById(GarrisonMod.MOD_ID)
                .map(m -> Component.translatable(K + "about.version", m.getModInfo().getVersion().toString()))
                .orElse(null);
        if (version != null) y = Ui.text(host, x, y, w, version, Theme.MUTED);
        return Ui.text(host, x, y, w, Component.translatable(K + "about.requires"), Theme.MUTED);
    }
}

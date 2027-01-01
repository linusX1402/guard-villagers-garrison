package io.github.linusx1402.garrison.client.screen.help;

import io.github.linusx1402.garrison.client.screen.Host;
import io.github.linusx1402.garrison.client.screen.widget.SectionHeader;
import io.github.linusx1402.garrison.client.screen.help.sections.AboutSection;
import io.github.linusx1402.garrison.client.screen.help.sections.EnchantmentsSection;
import io.github.linusx1402.garrison.client.screen.help.sections.GettingSection;
import io.github.linusx1402.garrison.client.screen.help.sections.GuardsSection;
import io.github.linusx1402.garrison.client.screen.help.sections.MountedSection;
import io.github.linusx1402.garrison.client.screen.help.sections.OrdersSection;
import io.github.linusx1402.garrison.client.screen.help.sections.OwnershipSection;
import io.github.linusx1402.garrison.client.screen.help.sections.PersonalSection;
import io.github.linusx1402.garrison.client.screen.help.sections.RankSection;
import io.github.linusx1402.garrison.client.screen.help.sections.RolesSection;
import io.github.linusx1402.garrison.client.screen.help.sections.SendingSection;
import io.github.linusx1402.garrison.client.screen.help.sections.SettlementsSection;
import io.github.linusx1402.garrison.client.screen.help.sections.StatesSection;
import io.github.linusx1402.garrison.client.screen.help.sections.TrustSection;
import io.github.linusx1402.garrison.registry.ModItems;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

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
            new HelpSection(HelpKeys.RANK, () -> new ItemStack(Items.BANNER.blue()), RankSection::build),
            new HelpSection(HelpKeys.SETTLEMENTS, () -> new ItemStack(Items.BELL), SettlementsSection::build),
            new HelpSection(HelpKeys.OWNERSHIP, () -> new ItemStack(Items.WRITABLE_BOOK), OwnershipSection::build),
            new HelpSection(HelpKeys.GUARDS, () -> new ItemStack(Items.SHIELD), GuardsSection::build),
            new HelpSection(HelpKeys.GETTING, () -> new ItemStack(Items.EMERALD), GettingSection::build),
            new HelpSection(HelpKeys.PERSONAL, () -> new ItemStack(Items.CAMPFIRE), PersonalSection::build),
            new HelpSection(HelpKeys.ORDERS, () -> new ItemStack(ModItems.ORDERS_SCROLL.get()), OrdersSection::build),
            new HelpSection(HelpKeys.SENDING, () -> new ItemStack(Items.LEAD), SendingSection::build),
            new HelpSection(HelpKeys.MOUNTED, () -> new ItemStack(Items.SADDLE), MountedSection::build),
            new HelpSection(HelpKeys.ROLES, () -> new ItemStack(Items.IRON_HELMET), RolesSection::build),
            new HelpSection(HelpKeys.STATES, () -> new ItemStack(Items.COMPASS), StatesSection::build),
            new HelpSection(HelpKeys.TRUST, () -> new ItemStack(Items.EMERALD), TrustSection::build),
            new HelpSection(HelpKeys.ENCHANTMENTS, () -> new ItemStack(Items.ENCHANTED_BOOK), EnchantmentsSection::build),
            new HelpSection(HelpKeys.ABOUT, () -> new ItemStack(Items.BOOK), AboutSection::build));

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

}

package io.github.linusx1402.garrison.client.screen;

import io.github.linusx1402.garrison.client.screen.map.LandMapWidget;
import io.github.linusx1402.garrison.client.screen.widget.ActivityRow;
import io.github.linusx1402.garrison.client.screen.widget.HomeTile;
import io.github.linusx1402.garrison.client.screen.widget.InkText;
import io.github.linusx1402.garrison.client.screen.widget.ProgressBar;
import io.github.linusx1402.garrison.land.SettlementLevel;
import io.github.linusx1402.garrison.network.LandInfo;
import io.github.linusx1402.garrison.reputation.RankProgress;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;

/**
 * The hub (arithmetic in {@link HomeLayout}): left the map of the claimed land with the settlement's name and level and two groups
 * of bars, "Settlement" and "Your standing"; right the page tiles with the recent activity under them.
 * Nothing scrolls at the smallest window.
 */
final class BoardHomePage {
    private static final String K = BoardContext.K;
    /** Content narrower than this puts the Standing page's columns side by side (shared with that page). */
    static final int TWO_COLUMNS_FROM = 280;

    private BoardHomePage() {}

    static ItemStack icon(BoardScreen.Page page) {
        return new ItemStack(switch (page) {
            case LAND -> Items.GRASS_BLOCK;
            case STANDING -> Items.BANNER.blue();
            case GUARDS -> Items.IRON_HELMET;
            case TERRITORIES -> Items.FILLED_MAP;
            case PLAYERS -> Items.EMERALD;
            case SETTLEMENT -> Items.BELL;
            case HELP -> Items.BOOK;
            case HOME -> Items.AIR;
        });
    }

    static void build(BoardContext c) {
        Host host = c.host();
        Font font = host.font();
        List<BoardScreen.Page> pages = java.util.Arrays.stream(BoardScreen.Page.values())
                .filter(p -> p != BoardScreen.Page.HOME && (p != BoardScreen.Page.PLAYERS || c.hasPlayersPage())).toList();
        int ox = c.x();
        int oy = c.top();
        HomeLayout.Result l = HomeLayout.compute(c.w(), host.contentBottom() - oy, pages.size(), ActivityRow.ROW_PITCH,
                c.snap().recent().size());

        summary(c, l, ox, oy);
        for (int i = 0; i < pages.size(); i++) {
            BoardScreen.Page page = pages.get(i);
            HomeLayout.Rect r = l.tiles().get(i);
            host.add(new HomeTile(font, ox + r.x(), oy + r.y(), r.w(), r.h(), icon(page), Component.translatable(K + "menu." + page.key()),
                    Component.translatable(K + "menu." + page.key() + ".desc"), b -> c.open(page)));
        }
        if (l.activity() != null) {
            HomeLayout.Rect a = l.activity();
            int emptyLines = Math.max(1, (a.h() - HomeLayout.ACTIVITY_TITLE_H) / InkText.LINE);
            BoardActivity.build(c, ox + a.x(), oy + a.y(), a.w(), l.activityRows(), false, emptyLines);
        }
    }

    private static void summary(BoardContext c, HomeLayout.Result l, int ox, int oy) {
        Host host = c.host();
        Font font = host.font();
        RankProgress r = c.snap().rank();
        LandInfo land = c.snap().land();
        var centre = c.snap().centre();

        var player = Minecraft.getInstance().player;
        ChunkPos here = player == null ? ChunkPos.containing(centre) : ChunkPos.containing(player.blockPosition());
        HomeLayout.Rect m = l.map();
        host.add(LandMapWidget.preview(ox + m.x(), oy + m.y(), m.w(), m.h(), font, land, ChunkPos.containing(centre), here,
                () -> c.open(BoardScreen.Page.LAND)).terrain(c.terrain));

        String name = c.snap().settlement().name();
        String kind = c.snap().kind().getSerializedName();
        HomeLayout.Rect n = l.name();
        Component kindText = Component.translatable(K + "home.kind." + kind);
        if (!name.isEmpty()) {
            line(host, ox, oy, n, Component.literal(name).withStyle(ChatFormatting.BOLD), Theme.TEXT, null);
        }
        SettlementLevel level = land.level();
        Component kindLine = Component.translatable(K + "home.level",
                Component.translatable(K + "settlement.level." + level.key()), level.ordinal() + 1, SettlementLevel.values().length);
        Component where = Component.translatable(K + "home.where", centre.getX(), centre.getY(), centre.getZ());
        line(host, ox, oy, l.kind(), kindLine, name.isEmpty() ? Theme.TEXT : Theme.MUTED, Component.empty().append(kindLine).append("\n").append(Component.translatable(K + "settlement.kind", kindText)).append("\n").append(where));

        heading(host, ox, oy, l.settlementHead(), K + "home.group.settlement");
        heading(host, ox, oy, l.standingHead(), K + "home.group.standing");
        int members = c.snap().members().members();
        int cap = c.snap().members().cap();
        bar(host, ox, oy, l.bars().get(0), fraction(land.chunks().size(), land.maxChunks()),
                Component.translatable(K + "home.chunks", land.chunks().size(), land.maxChunks()),
                Component.translatable(K + "home.chunks.narration", land.chunks().size(), land.maxChunks()));
        bar(host, ox, oy, l.bars().get(1), fraction(members, cap), Component.translatable(K + "home.guards", members, cap),
                Component.translatable(K + "home.guards.narration", members, cap));
        Component repNarration = Component.translatable(K + "reputation", Ui.number(r.reputation()), Ui.number(r.threshold()),
                Component.translatable(r.reputationMet() ? K + "reached" : K + "not_yet"));
        bar(host, ox, oy, l.bars().get(2), StandingPanel.fraction(r),
                Component.translatable(K + "home.reputation", Ui.whole(r.reputation()), Ui.whole(r.threshold())), repNarration);

        // The rank, and the next step (a line when there is room, always the tooltip).
        Component rank;
        Component next = null;
        if (r.commander()) {
            rank = Component.translatable(K + "home.rank", Component.translatable(K + "rank_commander").withColor(Theme.POSITIVE));
        } else if (r.mayConfirm()) {
            rank = Component.translatable(K + "home.rank", Component.translatable(K + "rank_ready").withColor(Theme.POSITIVE));
            next = Component.translatable(K + "home.next.ready");
        } else {
            rank = Component.translatable(K + "home.rank", Component.translatable(K + "rank_none"));
            String missing = !r.reputationMet() && !r.serviceMet() ? "both" : !r.reputationMet() ? "reputation" : "service";
            next = Component.translatable(K + "home.next." + missing, Ui.whole(Math.ceil(r.threshold() - r.reputation())));
        }
        line(host, ox, oy, l.rank(), rank, Theme.TEXT, next == null ? null : Component.empty().append(rank).append("\n").append(next));
        if (l.next() != null && next != null) line(host, ox, oy, l.next(), next, Theme.TEXT, null);
    }

    private static void heading(Host host, int ox, int oy, HomeLayout.Rect r, String key) {
        if (r != null) line(host, ox, oy, r, Component.translatable(key).withStyle(ChatFormatting.BOLD), Theme.MUTED, null);
    }

    /** One line of ink text, cut with "…" when too long; the tooltip is the whole text, or the given one. */
    private static void line(Host host, int ox, int oy, HomeLayout.Rect r, Component text, int colour, Component tooltip) {
        InkText t = new InkText(host.font(), ox + r.x(), oy + r.y(), r.w(), text, colour).maxLines(1);
        host.add(t);
        if (tooltip != null) t.setTooltip(Tooltip.create(tooltip));
    }

    private static void bar(Host host, int ox, int oy, HomeLayout.Rect r, double fraction, Component label, Component narration) {
        // A label wider than the bar falls back to the numbers alone; the narration always says the whole thing.
        Component shown = host.font().width(label) > r.w() - 4 ? Component.literal(numbers(label)) : label;
        ProgressBar bar = new ProgressBar(host.font(), ox + r.x(), oy + r.y(), r.w(), r.h(), fraction, shown, narration);
        bar.setTooltip(Tooltip.create(narration));
        host.add(bar);
    }

    /** The part of a bar label after its last space ("Chunks 58/64" becomes "58/64"). */
    static String numbers(Component label) {
        String s = label.getString();
        int i = s.lastIndexOf(' ');
        return i < 0 ? s : s.substring(i + 1);
    }

    private static double fraction(int have, int max) {
        return max <= 0 ? 0 : Math.max(0, Math.min(1, (double) have / max));
    }
}

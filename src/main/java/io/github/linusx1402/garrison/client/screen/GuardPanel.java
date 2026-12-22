package io.github.linusx1402.garrison.client.screen;

import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.Limits;
import io.github.linusx1402.garrison.model.Post;
import io.github.linusx1402.garrison.network.GuardAction;
import io.github.linusx1402.garrison.network.GuardActionPayload;
import io.github.linusx1402.garrison.network.GuardEntry;
import io.github.linusx1402.garrison.network.TerritoryEntry;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import io.github.linusx1402.garrison.client.screen.widget.MenuCard;
import io.github.linusx1402.garrison.client.screen.widget.SpriteButton;

/**
 * The guard details and the actions on one guard, shared by the board's guard tab and the orders screen. The
 * flags in the snapshot only decide what is drawn; the server decides what happens. Everything flows top to
 * bottom with wrapped text, so nothing is cut; the host scrolls what does not fit.
 */
final class GuardPanel {
    private static final String K = "screen.guardvillagersgarrison.guard.";

    enum Page { ORDERS, ASSIGN, MANAGE }

    /** What survives a rebuild. Reset whenever another guard is shown. */
    static final class State {
        int forEntity = Integer.MIN_VALUE;
        Page page = Page.ORDERS;
        String name = "";
        UUID territory;
        GuardRole role = GuardRole.AREA;
        UUID post;
        boolean confirmRelease;

        void sync(GuardEntry guard, List<TerritoryEntry> territories) {
            if (forEntity != guard.entityId()) {
                forEntity = guard.entityId();
                page = Page.ORDERS;
                name = guard.name();
                confirmRelease = false;
                territory = guard.territoryId().filter(id -> territories.stream().anyMatch(t -> t.territory().id().equals(id)))
                        .orElse(territories.isEmpty() ? null : territories.get(0).territory().id());
                role = guard.role() == GuardRole.POST || guard.role() == GuardRole.PATROL ? guard.role() : GuardRole.AREA;
                post = null;
            }
            if (territory != null && territories.stream().noneMatch(t -> t.territory().id().equals(territory))) {
                territory = territories.isEmpty() ? null : territories.get(0).territory().id();
            }
        }
    }

    private GuardPanel() {}

    static Component guardName(GuardEntry guard) {
        return guard.name().isEmpty() ? Component.translatable("entity.guardvillagers.guard") : Component.literal(guard.name());
    }

    static Component territoryName(GuardEntry guard, List<TerritoryEntry> territories) {
        if (guard.territoryId().isEmpty()) return Component.translatable(K + "no_territory");
        return territories.stream().filter(t -> t.territory().id().equals(guard.territoryId().get()))
                .findFirst().<Component>map(t -> Component.literal(t.territory().name()))
                .orElse(Component.translatable(K + "unknown_territory"));
    }

    static Component commanderName(GuardEntry guard) {
        return !guard.commanderName().isEmpty() ? Component.literal(guard.commanderName())
                : Component.translatable(K + (guard.relation() == GuardEntry.Relation.UNCLAIMED ? "unclaimed" : "unknown_commander"));
    }

    /** The lines of a list row: name, territory, commander. Short, so the fixed words never get cut. */
    static List<Component> rowLines(GuardEntry guard, List<TerritoryEntry> territories, int number) {
        Component commander = guard.commanderName().isEmpty() && guard.relation() == GuardEntry.Relation.UNCLAIMED
                ? Component.translatable(K + "no_commander") : commanderName(guard);
        return List.of(rowName(guard, number), territoryName(guard, territories), commander);
    }

    /** The name of a row; unnamed guards are numbered so the rows can be told apart. */
    static Component rowName(GuardEntry guard, int number) {
        return guard.name().isEmpty() ? Component.translatable(K + "numbered", number) : Component.literal(guard.name());
    }

    /** Compact health for the right edge of a row, e.g. "18/20". */
    static Component rowHealth(GuardEntry guard) {
        return Component.literal(Ui.whole(guard.health()) + "/" + Ui.whole(guard.maxHealth()));
    }

    /** The labelled version of a row, for its tooltip. */
    static List<Component> rowTooltip(GuardEntry guard, List<TerritoryEntry> territories, int number) {
        Component territory = Component.translatable(K + "territory", territoryName(guard, territories));
        if (guard.away()) territory = Component.translatable(K + "territory_away", territory);
        return List.of(rowName(guard, number), Component.translatable(K + "role", Ui.roleName(guard.role())), territory,
                Component.translatable(K + "commander", commanderName(guard)));
    }

    /** @return the y below the panel */
    static int build(Host host, int x, int y, int w, GuardEntry guard, List<TerritoryEntry> territories,
                     Optional<BlockPos> boardPos, State state) {
        state.sync(guard, territories);
        y = Ui.text(host, x, y, w, guardName(guard));
        y = Ui.text(host, x, y, w, Component.translatable(K + "state", Ui.roleName(guard.role()),
                Ui.number(guard.health()), Ui.number(guard.maxHealth())));
        y = Ui.text(host, x, y, w, Component.translatable(K + "territory", territoryName(guard, territories))
                .append(guard.away() ? Component.translatable(K + "away") : Component.empty()));
        y = Ui.text(host, x, y, w, Component.translatable(K + "commander", commanderName(guard)));
        y += 2;

        List<Page> pages = new ArrayList<>();
        if (guard.maySimple()) pages.add(Page.ORDERS);
        if (guard.mayFull()) {
            pages.add(Page.ASSIGN);
            pages.add(Page.MANAGE);
        }
        if (pages.isEmpty()) return Ui.text(host, x, y, w, Component.translatable(K + "no_orders"));
        if (!pages.contains(state.page)) state.page = pages.get(0);
        if (pages.size() > 1) y = pageButtons(host, x, y, w, pages, state);
        return switch (state.page) {
            case ORDERS -> orders(host, x, y, w, guard, boardPos);
            case ASSIGN -> assign(host, x, y, w, guard, territories, boardPos, state);
            case MANAGE -> manage(host, x, y, w, guard, boardPos, state);
        };
    }

    private static int pageButtons(Host host, int x, int y, int w, List<Page> pages, State state) {
        var font = host.font();
        List<Component> labels = pages.stream().map(p -> (Component) Component.translatable(K + "page." + p.name().toLowerCase(Locale.ROOT))).toList();
        // A tab strip: equal tabs side by side without gaps; the current one is drawn pressed and underlined.
        int tabW = w / pages.size();
        for (int i = 0; i < pages.size(); i++) {
            Page p = pages.get(i);
            int bx = x + i * tabW;
            int bw = i == pages.size() - 1 ? w - i * tabW : tabW;
            if (p == state.page) {
                host.add(Ui.selected(labels.get(i), bx, y, bw, 16));
            } else {
                host.add(Ui.button(labels.get(i), bx, y, bw, 16, b -> {
                    state.page = p;
                    state.confirmRelease = false;
                    host.rebuildFromTop();
                }));
            }
        }
        return y + 20;
    }

    private static void act(Host host, GuardEntry guard, Optional<BlockPos> boardPos, GuardAction action) {
        host.send(new GuardActionPayload(guard.entityId(), boardPos, action));
    }

    private static int orders(Host host, int x, int y, int w, GuardEntry guard, Optional<BlockPos> boardPos) {
        y = card(host, x, y, w, new ItemStack(Items.LEAD), "follow", b -> act(host, guard, boardPos, new GuardAction.Follow()));
        y = card(host, x, y, w, new ItemStack(Items.BARRIER), "stop", b -> act(host, guard, boardPos, new GuardAction.StopFollowing()));
        y = card(host, x, y, w, new ItemStack(Items.CAMPFIRE), "stay", b -> act(host, guard, boardPos, new GuardAction.Stay()));
        return card(host, x, y, w, new ItemStack(Items.COMPASS), "home", b -> act(host, guard, boardPos, new GuardAction.SetHome()));
    }

    /** A command card: icon, label and a description ({@code guard.<key>} and {@code guard.<key>.desc}); the text is on the card, no tooltip. */
    private static int card(Host host, int x, int y, int w, ItemStack icon, String key, net.minecraft.client.gui.components.Button.OnPress press) {
        Component desc = Component.translatable(K + key + ".desc");
        MenuCard card = new MenuCard(host.font(), x, y, w, icon, Component.translatable(K + key), desc, press);
        host.add(card);
        return y + card.getHeight() + 3;
    }

    private static int assign(Host host, int x, int y, int w, GuardEntry guard, List<TerritoryEntry> territories,
                              Optional<BlockPos> boardPos, State state) {
        if (territories.isEmpty()) return Ui.text(host, x, y, w, Component.translatable(K + "no_territories"));
        TerritoryEntry current = territories.stream().filter(t -> t.territory().id().equals(state.territory)).findFirst().orElse(territories.get(0));
        List<Post> posts = current.territory().posts();
        List<GuardRole> roles = new ArrayList<>(List.of(GuardRole.AREA));
        if (!posts.isEmpty()) roles.add(GuardRole.POST);
        if (!current.territory().patrol().isEmpty()) roles.add(GuardRole.PATROL);
        if (!roles.contains(state.role)) state.role = GuardRole.AREA;
        if (state.role == GuardRole.POST && posts.stream().noneMatch(p -> p.id().equals(state.post))) state.post = posts.get(0).id();

        y = Ui.text(host, x, y, w, Component.translatable(K + "pick_territory", current.territory().name()));
        if (territories.size() > 1) {
            y = Ui.buttons(host, x, y, w, List.of(new Ui.Btn(Component.translatable(K + "next_territory"), b -> {
                state.territory = territories.get((territories.indexOf(current) + 1) % territories.size()).territory().id();
                state.post = null;
                host.rebuild();
            })));
        }
        y = Ui.text(host, x, y, w, Component.translatable(K + "pick_role", Ui.roleName(state.role)));
        if (roles.size() > 1) {
            y = Ui.buttons(host, x, y, w, List.of(new Ui.Btn(Component.translatable(K + "next_role"), b -> {
                state.role = roles.get((roles.indexOf(state.role) + 1) % roles.size());
                host.rebuild();
            })));
        } else {
            y = Ui.text(host, x, y, w, Component.translatable(K + "only_area"));
        }
        boolean post = state.role == GuardRole.POST;
        if (post) {
            Post chosen = posts.stream().filter(p -> p.id().equals(state.post)).findFirst().orElse(posts.get(0));
            y = Ui.text(host, x, y, w, Component.translatable(K + "pick_post", chosen.pos().getX(), chosen.pos().getY(), chosen.pos().getZ()));
            if (posts.size() > 1) {
                y = Ui.buttons(host, x, y, w, List.of(new Ui.Btn(Component.translatable(K + "next_post"), b -> {
                    state.post = posts.get((posts.indexOf(chosen) + 1) % posts.size()).id();
                    host.rebuild();
                })));
            }
        }
        UUID territory = current.territory().id();
        GuardRole role = state.role;
        Optional<UUID> postId = post ? Optional.ofNullable(state.post) : Optional.empty();
        return Ui.buttons(host, x, y, w, List.of(new Ui.Btn(Component.translatable(K + "assign"),
                b -> act(host, guard, boardPos, new GuardAction.Assign(territory, role, postId)))));
    }

    private static int manage(Host host, int x, int y, int w, GuardEntry guard, Optional<BlockPos> boardPos, State state) {
        EditBox box = new EditBox(host.font(), x, y, w, Ui.BUTTON_H, Component.translatable(K + "name_field"));
        box.setMaxLength(Limits.NAME_LENGTH);
        box.setHint(Component.translatable(K + "name_hint"));
        box.setValue(state.name);
        box.setResponder(v -> state.name = v);
        host.add(box);
        y += Ui.ROW_PITCH;
        y = Ui.buttons(host, x, y, w, List.of(
                new Ui.Btn(Component.translatable(K + "rename"), b -> act(host, guard, boardPos, new GuardAction.Rename(Limits.clampName(state.name)))),
                new Ui.Btn(Component.translatable(state.confirmRelease ? K + "release_confirm" : K + "release"), b -> {
                    if (state.confirmRelease) {
                        state.confirmRelease = false;
                        act(host, guard, boardPos, new GuardAction.Release());
                    } else {
                        state.confirmRelease = true;
                        host.rebuild();
                    }
                }).variant(state.confirmRelease ? SpriteButton.Variant.RED : SpriteButton.Variant.NORMAL)));
        if (state.confirmRelease) {
            y = Ui.text(host, x, y, w, Component.translatable(K + "release_desc"), Theme.NEGATIVE);
        }
        return y;
    }
}

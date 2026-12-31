package io.github.linusx1402.garrison.client.screen;

import io.github.linusx1402.garrison.client.GarrisonClientConfig;
import io.github.linusx1402.garrison.client.highlight.GuardHighlight;
import io.github.linusx1402.garrison.client.screen.widget.InkText;
import io.github.linusx1402.garrison.client.screen.widget.MenuCard;
import io.github.linusx1402.garrison.client.screen.widget.HeartRow;
import io.github.linusx1402.garrison.network.GuardVitals;
import io.github.linusx1402.garrison.client.screen.widget.SpriteButton;
import io.github.linusx1402.garrison.client.screen.widget.Swatch;
import io.github.linusx1402.garrison.model.GuardKind;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.rules.CommandPolicy.Order;
import io.github.linusx1402.garrison.naming.GuardGender;
import io.github.linusx1402.garrison.naming.GuardText;
import io.github.linusx1402.garrison.network.RosterRow;
import io.github.linusx1402.garrison.client.orders.DisplayNames;
import io.github.linusx1402.garrison.model.GuardNumber;
import io.github.linusx1402.garrison.model.Limits;
import io.github.linusx1402.garrison.model.Territory;
import io.github.linusx1402.garrison.network.Assigned;
import io.github.linusx1402.garrison.network.GuardFocusPayload;
import io.github.linusx1402.garrison.registry.ModItems;
import io.github.linusx1402.garrison.model.PatrolRoute;
import io.github.linusx1402.garrison.model.Post;
import io.github.linusx1402.garrison.network.FollowState;
import io.github.linusx1402.garrison.network.GuardAction;
import io.github.linusx1402.garrison.network.GuardActionPayload;
import io.github.linusx1402.garrison.network.GuardEntry;
import io.github.linusx1402.garrison.network.GuardStatus;
import io.github.linusx1402.garrison.rules.MoveRules;
import io.github.linusx1402.garrison.rules.RecruitRules;
import io.github.linusx1402.garrison.network.BoardAction;
import io.github.linusx1402.garrison.network.BoardActionPayload;
import io.github.linusx1402.garrison.network.TerritoryEntry;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import io.github.linusx1402.garrison.client.screen.widget.FocusEditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * The guard details and the actions on one guard, shared by the board's guard tab and the orders screen: a header
 * (name, role, health, territory, commander) and either the command cards or one of the sub-pages (assign, rename,
 * release). The flags in the snapshot only decide what is drawn; the server decides what happens. Everything flows
 * top to bottom, so the host scrolls what does not fit.
 */
final class GuardPanel {
    private static final String K = "screen.guardvillagersgarrison.guard.";
    /** Narrowest card that still has room for its label and two lines of description. */
    private static final int MIN_CARD_W = 130;
    private static final int GAP = 2;

    enum Page { MAIN, ASSIGN, RENAME, RELEASE, RECRUIT, DISMOUNT }
    /** What the mount card offers: Mount (saddle), Cancel mounting while an order stands (barrier), Dismount while mounted (barrier). */
    enum MountCard { MOUNT, CANCEL, DISMOUNT }

    /** What survives a rebuild. Reset whenever another guard is shown. */
    static final class State {
        int forEntity = Integer.MIN_VALUE;
        Page page = Page.MAIN;
        /** The chosen tab; stays while the screen is open and another guard is shown. */
        ActionCards.Tab tab = ActionCards.Tab.DUTY;
        String name = "";
        /** The He / She / They choice on the rename page; null = not touched, the guard's own gender shows. */
        GuardGender pick;
        UUID territory;
        GuardRole role = GuardRole.AREA;
        UUID post;
        UUID route;

        /**
         * Optimistic Follow/Unfollow swap: {@code followFor} is the exact snapshot entry that was showing when the card was
         * clicked, {@code followExpected} the state the click should produce. A newer snapshot (another entry object) or a
         * refusal drops it, so a stale override never outlives the next snapshot.
         */
        GuardEntry followFor;
        FollowState followExpected = FollowState.NONE;

        /** The state to draw for {@code guard}: the override while its snapshot is still the one that was clicked. */
        FollowState follow(GuardEntry guard) {
            if (followFor != null && followFor != guard) followFor = null;
            return followFor != null ? followExpected : guard.status().follow().state();
        }

        /** The card was clicked: show the other half of the toggle at once. */
        void toggled(GuardEntry guard) {
            followFor = guard;
            followExpected = follow(guard).unfollowOffered() ? FollowState.NONE : FollowState.FOLLOWING_YOU;
        }

        /** Same idea for the Mount / Cancel mounting / Dismount card. */
        GuardEntry mountFor;
        MountCard mountExpected = MountCard.MOUNT;

        MountCard mountCard(GuardEntry guard) {
            if (mountFor != null && mountFor != guard) mountFor = null;
            if (mountFor != null) return mountExpected;
            return guard.status().mounted() ? MountCard.DISMOUNT : guard.status().mountOrdered() ? MountCard.CANCEL : MountCard.MOUNT;
        }

        void mountToggled(GuardEntry guard) {
            MountCard now = mountCard(guard) == MountCard.MOUNT ? MountCard.CANCEL : MountCard.MOUNT;
            mountFor = guard;
            mountExpected = now;
        }

        /** The server refused the action: show the snapshot's state again. */
        void clearFollow() {
            followFor = null;
            mountFor = null;
        }

        void sync(GuardEntry guard, List<TerritoryEntry> territories) {
            if (forEntity != guard.entityId()) {
                forEntity = guard.entityId();
                page = Page.MAIN;
                name = guard.name();
                pick = null;
                territory = guard.territoryId().filter(id -> territories.stream().anyMatch(t -> t.territory().id().equals(id)))
                        .orElse(territories.isEmpty() ? null : territories.get(0).territory().id());
                role = guard.role() == GuardRole.POST || guard.role() == GuardRole.PATROL ? guard.role() : GuardRole.AREA;
                post = null;
                route = guard.routeId().orElse(null);
            }
            if (territory != null && territories.stream().noneMatch(t -> t.territory().id().equals(territory))) {
                territory = territories.isEmpty() ? null : territories.get(0).territory().id();
            }
        }
    }

    private GuardPanel() {}

    /** The shown name of a guard with its fixed number: "Ulf #2", "Guard #3". No number (0) shows the plain name. */
    static String label(String name, int number) {
        return GuardNumber.label(name.isEmpty() ? Component.translatable("entity.guardvillagers.guard").getString() : name, number);
    }

    static Component guardName(GuardEntry guard) {
        return Component.literal(label(guard.name(), guard.status().assignment().number()));
    }

    /** The guard has to be in the client's world for a highlight (it is outlined where it stands). */
    static boolean nearClient(int entityId) {
        Minecraft mc = Minecraft.getInstance();
        return entityId >= 0 && mc.level != null && mc.level.getEntity(entityId) != null;
    }

    /** The orders scroll is in a hand (the server checks it again; a selection needs it). */
    static boolean holdsScroll() {
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null && (mc.player.getMainHandItem().is(ModItems.ORDERS_SCROLL.get())
                || mc.player.getOffhandItem().is(ModItems.ORDERS_SCROLL.get()));
    }

    /** The follow icon goes in the rows of guards that follow (or hold for) the viewer, unless the player switched it off. */
    static boolean showsFollowIcon(FollowState state) {
        return state.unfollowOffered() && GarrisonClientConfig.FOLLOW_MARKER.get();
    }

    static void closeScreen() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.gui.screen() != null) mc.gui.screen().onClose();
    }

    static Optional<Territory> territoryOf(Optional<UUID> id, List<TerritoryEntry> territories) {
        if (id.isEmpty()) return Optional.empty();
        return territories.stream().map(TerritoryEntry::territory).filter(t -> t.id().equals(id.get())).findFirst();
    }

    // ---- duty text ----------------------------------------------------------------------------------------------

    static DutyLabel.Label dutyOf(GuardEntry guard, List<TerritoryEntry> territories) {
        Optional<UUID> route = guard.routeId().isPresent() ? guard.routeId() : guard.status().assignment().route();
        return DutyLabel.of(guard.role(), guard.status().assignment().post(), route, territoryOf(guard.territoryId(), territories), List.of(),
                guard.status().assignment().place());
    }

    /** "Post: Gate", "Route: Wall walk", "Area: Eastwatch", "Camp area", "Camp post: Gate"; the role's name when the name is unknown. */
    static Component dutyText(DutyLabel.Label label, GuardRole role) {
        return switch (label.kind()) {
            case POST -> label.named() ? Component.translatable(K + "where.post", label.name()) : Ui.roleName(role);
            case ROUTE -> label.named() ? Component.translatable(K + "where.route", label.name()) : Ui.roleName(role);
            case AREA -> label.named() ? Component.translatable(K + "where.area", label.name()) : Ui.roleName(role);
            case CAMP_AREA -> Component.translatable(K + "where.camp_area");
            case CAMP_POST -> label.named() ? Component.translatable(K + "where.camp_post", label.name()) : Ui.roleName(role);
            case CAMP_ROUTE -> label.named() ? Component.translatable(K + "where.camp_route", label.name()) : Ui.roleName(role);
            case NONE -> Ui.roleName(role);
        };
    }

    /** The duty of a loaded guard as one text; "No duty" for home and no role. */
    static Component dutyText(GuardEntry guard, List<TerritoryEntry> territories) {
        if (noDuty(guard)) return Component.translatable(K + "no_duty");
        return dutyText(dutyOf(guard, territories), guard.role());
    }

    /** "Home: x y z · 40 blocks" in the viewer's dimension, else "Home: The Nether". Empty when no home is stored. */
    static Optional<Component> homeLine(Optional<GlobalPos> home) {
        Minecraft mc = Minecraft.getInstance();
        if (home.isEmpty() || mc.player == null || mc.level == null) return Optional.empty();
        GlobalPos viewer = GlobalPos.of(mc.level.dimension(), mc.player.blockPosition());
        return DutyLabel.Home.of(home, viewer).map(h -> h.distance() < 0
                ? Component.translatable(K + "home_other", dimensionName(h.dimension()))
                : Component.translatable(K + "home", h.pos().getX(), h.pos().getY(), h.pos().getZ(), h.distance()));
    }

    static Component territoryName(GuardEntry guard, List<TerritoryEntry> territories) {
        if (territories.isEmpty() && guard.territoryId().isPresent() && !guard.status().assignment().place().isEmpty()) {
            return Component.literal(guard.status().assignment().place());
        }
        return territoryName(guard.territoryId(), territories);
    }

    static Component territoryName(Optional<UUID> territoryId, List<TerritoryEntry> territories) {
        if (territoryId.isEmpty()) return Component.translatable(K + "no_territory");
        return territories.stream().filter(t -> t.territory().id().equals(territoryId.get()))
                .findFirst().<Component>map(t -> Component.literal(t.territory().name()))
                .orElse(Component.translatable(K + "unknown_territory"));
    }

    static Component commanderName(GuardEntry guard) {
        return !guard.commanderName().isEmpty() ? Component.literal(guard.commanderName())
                : Component.translatable(K + (guard.relation() == GuardEntry.Relation.UNCLAIMED ? "unclaimed" : "unknown_commander"));
    }

    /**
     * The third line of a list row, from the kind: "Village guard", "Owner: %s", "Personal · %s" or "Stray". The fixed
     * words come first, so only a long owner name is cut (the tooltip has it in full).
     */
    static Component kindLine(GuardKind kind, Component owner, boolean ownerIsViewer) {
        return switch (kind) {
            case VILLAGE -> Component.translatable(K + "row_kind.village");
            case SETTLEMENT_OWNED -> ownerIsViewer ? Component.translatable(K + "row_kind.owned_you") : Component.translatable(K + "row_kind.owned", owner);
            case PERSONAL -> ownerIsViewer ? Component.translatable(K + "row_kind.personal_you") : Component.translatable(K + "row_kind.personal", owner);
            case STRAY -> Component.translatable(K + "row_kind.stray");
        };
    }

    /** The kind as a header line: "Village guard", "Settlement guard", "Personal guard" or "Stray". */
    static Component kindName(GuardKind kind) {
        return Component.translatable(switch (kind) {
            case VILLAGE -> K + "kind.village";
            case SETTLEMENT_OWNED -> K + "kind.settlement";
            case PERSONAL -> K + "kind.personal";
            case STRAY -> K + "kind.stray";
        });
    }

    /** The lines of a list row: name, territory, kind and owner. Short, so the fixed words never get cut. */
    static List<Component> rowLines(GuardEntry guard, List<TerritoryEntry> territories) {
        Component commander = kindLine(guard.status().kind(), commanderName(guard), guard.status().ownership().ownerIsViewer());
        // A stray or a personal guard has no territory to name: the second line says what it does instead.
        Component territory = outsideTerritories(guard) ? dutyText(guard, territories) : rowPlace(guard, territories);
        // The fixed word goes first, so a long territory name is what gets cut.
        if (guard.status().stuck()) territory = Component.translatable(K + "row_stuck").withColor(Theme.WARNING).append(territory);
        return List.of(rowName(guard), territory, commander);
    }

    /** The second line of a row: the exact duty ("Post: Gate · Eastwatch"), else the territory. */
    private static Component rowPlace(GuardEntry guard, List<TerritoryEntry> territories) {
        Component territory = territoryName(guard, territories);
        if (noDuty(guard)) return territory;
        DutyLabel.Label duty = dutyOf(guard, territories);
        if (duty.kind() == DutyLabel.Kind.NONE) return territory;
        Component text = dutyText(duty, guard.role());
        return duty.coversTerritory() || guard.territoryId().isEmpty() ? text : Component.translatable(K + "row_role_territory", text, territory);
    }

    /** A stray or a personal guard with no territory: "No territory" would only be noise, so the screens leave the line out. */
    static boolean outsideTerritories(GuardEntry guard) {
        GuardKind kind = guard.status().kind();
        return guard.territoryId().isEmpty() && (kind == GuardKind.STRAY || kind == GuardKind.PERSONAL);
    }

    /** Home and no role are not duties; the screens say "No duty" for both and show no role icon. */
    static boolean noDuty(GuardEntry guard) {
        return guard.role() == GuardRole.UNASSIGNED || guard.role() == GuardRole.HOME;
    }

    static Component roleText(GuardEntry guard) {
        return noDuty(guard) ? Component.translatable(K + "no_duty") : Ui.roleName(guard.role());
    }

    /** The name of a row; guards with the same name carry their fixed number so the rows can be told apart. */
    static Component rowName(GuardEntry guard) {
        return guardName(guard);
    }

    /** Compact health for the right edge of a row, e.g. "18/20". */
    static Component rowHealth(GuardEntry guard) {
        return Component.literal(Ui.whole(guard.health()) + "/" + Ui.whole(guard.maxHealth()));
    }

    /** The labelled version of a row, for its tooltip. */
    static List<Component> rowTooltip(GuardEntry guard, List<TerritoryEntry> territories) {
        Component territory = Component.translatable(K + "territory", territoryName(guard, territories));
        if (guard.away()) territory = Component.translatable(K + "territory_away", territory);
        // A guard with a duty: the exact post, route or area in place of the bare role.
        Component role = noDuty(guard) ? Component.translatable(K + "role", roleText(guard)) : dutyText(guard, territories);
        List<Component> lines = new ArrayList<>(List.of(rowName(guard), role));
        if (!outsideTerritories(guard)) lines.add(territory);
        lines.add(Component.translatable(K + "kind", kindName(guard.status().kind())));
        if (guard.status().follow().state().unfollowOffered()) lines.add(Component.translatable(K + "following_you"));
        homeLine(guard.status().assignment().home()).ifPresent(lines::add);
        if (!guard.status().ownership().settlementName().isEmpty()) lines.add(settlementLine(guard));
        lines.add(ownerLine(guard));
        if (hasOrigin(guard)) lines.add(originLine(guard));
        if (guard.status().stuck()) lines.add(stuckText(guard).withColor(Theme.WARNING));
        return lines;
    }

    /** "Stuck: can't reach its post", by the role the guard cannot get to. */
    static MutableComponent stuckText(GuardEntry guard) {
        return Component.translatable(switch (guard.role()) {
            case POST, CAMP_POST -> K + "stuck_post";
            case AREA, CAMP -> K + "stuck_area";
            case PATROL, CAMP_ROUTE -> K + "stuck_patrol";
            default -> K + "stuck_home";
        });
    }

    // ---- members that are not loaded ----------------------------------------------------------------------------

    /** "Role · Territory" for a row of an unloaded member; the role alone when it has no territory. "none" when it has no duty. */
    private static Component unloadedRole(RosterRow row, List<TerritoryEntry> territories) {
        boolean none = row.role() == GuardRole.UNASSIGNED || row.role() == GuardRole.HOME;
        DutyLabel.Label duty = DutyLabel.of(row.role(), row.assignment().post(), row.assignment().route(),
                territoryOf(row.territory(), territories), List.of(), row.assignment().place());
        Component role = none ? Component.translatable(K + "unclaimed") : dutyText(duty, row.role());
        if (row.territory().isEmpty() || duty.coversTerritory()) return role;
        return Component.translatable(K + "row_role_territory", role, territoryName(row.territory(), territories));
    }

    static Component unloadedName(RosterRow row) {
        return Component.literal(label(row.name(), row.assignment().number()));
    }

    /** "Owner: you", "Owner: <name>", "Owner: none" (no owner) or "Owner: an unknown player". The stored owner only. */
    static Component ownerLine(GuardEntry guard) {
        if (guard.status().ownership().ownerIsViewer()) return Component.translatable(K + "owner_you");
        return Component.translatable(K + "owner", commanderName(guard));
    }

    static Component ownerLine(RosterRow row) {
        if (row.ownerIsViewer()) return Component.translatable(K + "owner_you");
        return Component.translatable(K + "owner", row.kind().isOwned() ? ownerOf(row) : Component.translatable(K + "unclaimed"));
    }

    static Component settlementLine(GuardEntry guard) {
        return Component.translatable(K + "settlement", guard.status().ownership().settlementName());
    }

    /** True when the origin settlement still exists and differs from the one the guard is a member of. */
    static boolean hasOrigin(GuardEntry guard) {
        var own = guard.status().ownership();
        return !own.originName().isEmpty() && !own.originName().equals(own.settlementName());
    }

    static Component originLine(GuardEntry guard) {
        return Component.translatable(K + "origin", guard.status().ownership().originName());
    }

    static Component ownerOf(RosterRow row) {
        return row.ownerName().isEmpty() ? Component.translatable(K + "unknown_commander") : Component.literal(row.ownerName());
    }

    /**
     * A readable dimension name: the vanilla ones from lang keys, any other from the id path in title case
     * ("the_aether" becomes "The Aether").
     */
    static Component dimensionName(Identifier id) {
        if (id.getNamespace().equals("minecraft")) {
            switch (id.getPath()) {
                case "overworld", "the_nether", "the_end" -> {
                    return Component.translatable(K + "dimension." + id.getPath());
                }
                default -> { }
            }
        }
        StringBuilder out = new StringBuilder();
        for (String word : id.getPath().split("[_/\\s]+")) {
            if (word.isEmpty()) continue;
            if (out.length() > 0) out.append(' ');
            out.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
        }
        return Component.literal(out.length() == 0 ? id.toString() : out.toString());
    }

    /** "Last seen at x y z" on a line of its own (so the triple wraps as a whole), then "In <dimension>". */
    static List<Component> lastSeen(RosterRow row) {
        var pos = row.lastPos().pos();
        return List.of(Component.translatable(K + "last_seen", pos.getX(), pos.getY(), pos.getZ()),
                Component.translatable(K + "seen_dimension", dimensionName(row.lastPos().dimension().identifier())));
    }

    /** The three lines of an unloaded row: name, kind/owner, last known duty. All muted by the row itself. */
    static List<Component> unloadedRowLines(RosterRow row, List<TerritoryEntry> territories) {
        // The dimension is in the detail pane; the owner comes first so only the duty text can be cut.
        return List.of(unloadedName(row), kindLine(row.kind(), ownerOf(row), row.ownerIsViewer()),
                Component.translatable(K + "row_last_duty", unloadedRole(row, territories)));
    }

    static List<Component> unloadedRowTooltip(RosterRow row, List<TerritoryEntry> territories) {
        List<Component> lines = new ArrayList<>();
        lines.add(unloadedName(row));
        lines.add(Component.translatable(K + "not_loaded"));
        lines.add(Component.translatable(K + "kind", kindName(row.kind())));
        lines.add(ownerLine(row));
        lines.add(Component.translatable(K + "last_duty", unloadedRole(row, territories)));
        homeLine(row.assignment().home()).ifPresent(lines::add);
        lines.addAll(lastSeen(row));
        return lines;
    }

    /**
     * Detail of a member that is not loaded: what the roster knows, and the cards that work without the guard in the world.
     * Highlight needs it near the client (greyed out with the reason); Select with scroll is offered for the viewer's own
     * guards (the roster has no order bits for others; the server decides). Unassign needs a loaded guard, so it is not here.
     */
    static int buildUnloaded(Host host, int x, int y, int w, RosterRow row, List<TerritoryEntry> territories) {
        Font font = host.font();
        Component full = unloadedName(row);
        Component shown = full;
        if (font.width(full) > w) shown = Component.literal(font.plainSubstrByWidth(full.getString(), w - font.width("\u2026")) + "\u2026");
        InkText name = new InkText(font, x, y, w, shown.copy().withStyle(ChatFormatting.BOLD)).maxLines(1);
        if (shown != full) name.setTooltip(Tooltip.create(full));
        host.add(name);
        y += name.getHeight() + 2;
        y = Ui.text(host, x, y, w, kindName(row.kind()), Theme.MUTED);
        y = Ui.text(host, x, y, w, ownerLine(row));
        y = Ui.text(host, x, y, w, Component.translatable(K + "not_loaded"), Theme.MUTED);
        y = Ui.text(host, x, y, w, Component.translatable(K + "last_duty", unloadedRole(row, territories)));
        if (row.stuck()) y = Ui.text(host, x, y, w, Component.translatable(K + "stuck_when_seen"), Theme.WARNING);
        Optional<Component> home = homeLine(row.assignment().home());
        if (home.isPresent()) y = Ui.text(host, x, y, w, home.get());
        for (Component line : lastSeen(row)) y = Ui.text(host, x, y, w, line);
        y = Ui.text(host, x, y + 2, w, Component.translatable(K + "unloaded_hint"), Theme.MUTED);
        List<CardSpec> cards = new ArrayList<>();
        cards.add(highlightCard(-1));
        if (row.ownerIsViewer()) cards.add(selectCard(host, row.guard()));
        return cards(host, x, y + 2, w, cards, 0);
    }

    /** @return the y below the panel */
    static int build(Host host, int x, int y, int w, GuardEntry guard, List<TerritoryEntry> territories,
                     Optional<BlockPos> boardPos, State state) {
        state.sync(guard, territories);
        int orders = guard.status().orders();
        if (state.page == Page.ASSIGN && !Order.ASSIGN.in(orders) || state.page == Page.RENAME && !Order.RENAME.in(orders)
                || state.page == Page.RELEASE && !Order.RELEASE.in(orders) || state.page == Page.RECRUIT && !guard.status().recruit().shown()
                || state.page == Page.DISMOUNT && guard.status().ride().flatMap(io.github.linusx1402.garrison.network.RideInfo::partner).isEmpty()) {
            state.page = Page.MAIN;
        }
        // Recruit and release are one confirm page in place of the header and the cards; nothing is sent before its button.
        if (state.page == Page.RECRUIT) {
            return RecruitPage.build(host, x, y, w, RecruitPage.Input.of(guard, RecruitPage.Mode.RECRUIT), () -> {
                state.page = Page.MAIN;
                act(host, guard, boardPos, new GuardAction.Recruit());
                host.rebuildFromTop();
            }, () -> go(host, state, Page.MAIN));
        }
        if (state.page == Page.RELEASE) {
            return RecruitPage.build(host, x, y, w, RecruitPage.Input.of(guard, RecruitPage.Mode.DISMISS), () -> {
                state.page = Page.MAIN;
                act(host, guard, boardPos, new GuardAction.Release());
                host.rebuildFromTop();
            }, () -> go(host, state, Page.MAIN));
        }
        // A sub-page on a short panel gets the guard's name only, so its own controls (territories, buttons) have room.
        boolean compact = state.page != Page.MAIN && host.contentBottom() - y < COMPACT_BELOW;
        y = compact ? compactHeader(host, x, y, w, guard) : header(host, x, y, w, guard, territories);
        y += 2;
        boolean offered = guard.status().recruit().shown() || boardPos.isPresent() && guard.status().move().shown();
        if (orders == 0 && !offered) {
            // A stray takes no orders from anyone. Without a Recruit card (a worldgen guard still waiting for its village)
            // say so instead of the general "no orders".
            if (guard.status().kind() == GuardKind.STRAY) return Ui.text(host, x, y, w, Component.translatable(K + "stray_pending_hint"), Theme.MUTED);
            return Ui.text(host, x, y, w, Component.translatable(K + "no_orders"));
        }
        return switch (state.page) {
            case MAIN, RECRUIT, RELEASE -> main(host, x, y, w, guard, boardPos, state);
            case DISMOUNT -> dismountPage(host, x, y, w, guard, boardPos, state);
            case ASSIGN -> assign(host, x, y, w, guard, territories, boardPos, state);
            case RENAME -> rename(host, x, y, w, guard, boardPos, state);
        };
    }

    // ---- header -------------------------------------------------------------------------------------------

    /**
     * Preview placement rule: the 3D guard sits at the right edge of the header, as tall as the header text (at least
     * {@link #PREVIEW_MIN_H}), and the header text gets the width left of it. Wide column (>= {@link #PREVIEW_MIN_COLUMN}):
     * always, 46 px wide. Narrow column (>= {@link #PREVIEW_NARROW_COLUMN}, the board's detail column): 36 px wide and only
     * when the window is at least {@link #PREVIEW_NARROW_GUI_H} GUI px tall (a stable test, the panel height itself depends on the content), so the command cards
     * (compact ones at GUI height 240) never lose room; otherwise nothing is drawn and nothing moves.
     */
    private static final int PREVIEW_MIN_COLUMN = 210;
    private static final int PREVIEW_NARROW_COLUMN = 150;
    private static final int PREVIEW_NARROW_GUI_H = 300;
    private static final int PREVIEW_W = 46;
    private static final int PREVIEW_NARROW_W = 36;
    private static final int PREVIEW_MIN_H = 40;
    private static final int PREVIEW_GAP = 4;

    private static int header(Host host, int x, int y, int w, GuardEntry guard, List<TerritoryEntry> territories) {
        boolean wide = w >= PREVIEW_MIN_COLUMN;
        boolean preview = host.showsGuardPreview() && (wide || w >= PREVIEW_NARROW_COLUMN && net.minecraft.client.Minecraft.getInstance().getWindow().getGuiScaledHeight() >= PREVIEW_NARROW_GUI_H);
        int pw = wide ? PREVIEW_W : PREVIEW_NARROW_W;
        int top = wide ? y : y + 2; // the narrow board preview gets a small gap under the header band
        int end = headerText(host, x, y, preview ? w - pw - PREVIEW_GAP : w, guard, territories);
        if (!preview) return end;
        int h = Math.max(PREVIEW_MIN_H, end - top - 2);
        host.add(new GuardPreviewWidget(x + w - pw, top, pw, h, guard));
        return Math.max(end, top + h);
    }

    /** Panels whose content area is shorter than this show only the guard's name above a sub-page. */
    private static final int COMPACT_BELOW = 300;

    /** The guard's name alone (cut with a tooltip when long): the header of a sub-page on a short panel. */
    private static int compactHeader(Host host, int x, int y, int w, GuardEntry guard) {
        Font font = host.font();
        Component full = guardName(guard);
        Component shown = full;
        if (font.width(full) > w) shown = Component.literal(font.plainSubstrByWidth(full.getString(), w - font.width("\u2026")) + "\u2026");
        InkText name = new InkText(font, x, y, w, shown.copy().withStyle(ChatFormatting.BOLD)).maxLines(1);
        if (shown != full) name.setTooltip(Tooltip.create(full));
        host.add(name);
        return y + name.getHeight() + 2;
    }

    private static int headerText(Host host, int x, int y, int w, GuardEntry guard, List<TerritoryEntry> territories) {
        Font font = host.font();
        Component full = guardName(guard);
        Component shown = full;
        // A mounted guard gets a saddle icon at the right end of the name line; the name gives up its width.
        boolean mounted = guard.status().mounted();
        int nameW = (mounted ? w - MOUNT_ICON - 2 : w) - HighlightIcon.SIZE - 3;
        if (font.width(full) > nameW) {
            shown = Component.literal(font.plainSubstrByWidth(full.getString(), nameW - font.width("\u2026")) + "\u2026");
        }
        InkText name = new InkText(font, x, y, nameW, shown.copy().withStyle(ChatFormatting.BOLD)).maxLines(1);
        if (shown != full) name.setTooltip(Tooltip.create(full));
        host.add(name);
        // Highlight: a small icon right behind the name.
        int hlX = x + Math.min(nameW, font.width(shown.copy().withStyle(ChatFormatting.BOLD))) + 3;
        host.add(new HighlightIcon(hlX, y, guard.entityId()));
        if (mounted) host.add(new MountIcon(x + w - MOUNT_ICON, y, Component.translatable(K + "status.mounted")));
        y += name.getHeight() + 2;
        // Two guards on one camel: who sits where, and with whom.
        var ride = guard.status().ride();
        if (ride.isPresent() && ride.get().partner().isPresent()) {
            y = Ui.text(host, x, y, w, Component.translatable(K + (ride.get().front() ? "seat.front" : "seat.back"),
                    label(ride.get().partner().get().name(), 0)), Theme.MUTED, 2);
        }

        // A guard without territory has "home" or no role at all; neither is a duty, so say so instead of "Home".
        boolean noDuty = noDuty(guard);
        Component roleText = roleText(guard);
        Identifier icon = noDuty ? null : Ui.roleIcon(guard.role());
        int tx = x;
        if (icon != null) {
            host.add(new RoleIcon(icon, x, y - 1, roleText));
            tx += 16;
        }
        // The role keeps its line; the hearts sit below it.
        Ui.text(host, tx, y, font.width(roleText) + 2, roleText);
        y += 12;
        int id = guard.entityId();
        GuardVitals vitals = guard.vitals();
        float snapHp = vitals.health(), snapMax = vitals.maxHealth();
        HeartRow hearts = new HeartRow(x, y, w,
                () -> LiveHealth.health(id, snapHp), () -> LiveHealth.maxHealth(id, snapMax),
                () -> LiveVitals.absorption(id, vitals), () -> LiveVitals.heartStyle(id, vitals), Ui::number);
        host.add(hearts);
        y += hearts.getHeight() + 4;

        y = Ui.text(host, x, y, w, kindName(guard.status().kind()), Theme.MUTED);
        var own = guard.status().ownership();
        // Settlement, owner and origin name the guard's place and owner (the stored owner, never the leader). A long name is
        // cut to two lines with "…" and the whole text as tooltip.
        if (!own.settlementName().isEmpty()) y = Ui.text(host, x, y, w, settlementLine(guard), Theme.TEXT, 2);
        y = Ui.text(host, x, y, w, ownerLine(guard), Theme.TEXT, 2);
        if (hasOrigin(guard)) y = Ui.text(host, x, y, w, originLine(guard), Theme.TEXT, 2);
        if (!outsideTerritories(guard)) {
            y = Ui.text(host, x, y, w, Component.translatable(K + "territory", territoryName(guard, territories))
                    .append(guard.away() ? Component.translatable(K + "away") : Component.empty()));
        }
        if (guard.status().stuck()) y = Ui.text(host, x, y, w, stuckText(guard), Theme.WARNING);
        // The exact post or route. An area guard's territory line says it all, and a camp area needs no second line.
        DutyLabel.Label duty = dutyOf(guard, territories);
        if (!noDuty(guard) && duty.named() && duty.kind() != DutyLabel.Kind.AREA) y = Ui.text(host, x, y, w, dutyText(duty, guard.role()), Theme.TEXT, 2);
        Optional<Component> home = homeLine(guard.status().assignment().home());
        if (home.isPresent()) y = Ui.text(host, x, y, w, home.get(), Theme.TEXT, 2);
        // Which of the two modes: a home circle or the whole settlement.
        switch (guard.status().assignment().mode()) {
            case CIRCLE -> y = Ui.text(host, x, y, w, Component.translatable(K + "mode.circle",
                    io.github.linusx1402.garrison.config.LiveConfig.number(io.github.linusx1402.garrison.GarrisonConfig.HOME_RADIUS)), Theme.MUTED);
            case SETTLEMENT -> y = Ui.text(host, x, y, w, Component.translatable(K + "mode.settlement"), Theme.MUTED);
            default -> { }
        }
        return y;
    }

    /** A 12x12 sprite that only narrates its text. */
    private static final class RoleIcon extends AbstractWidget {
        private final Identifier sprite;

        RoleIcon(Identifier sprite, int x, int y, Component description) {
            super(x, y, 12, 12, description);
            this.sprite = sprite;
            this.active = false;
        }

        @Override
        protected void extractWidgetRenderState(GuiGraphicsExtractor graphics) {
            graphics.blitSprite(GuiPipeline.TEXTURED, sprite, getX(), getY(), 12, 12);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            output.add(NarratedElementType.TITLE, getMessage());
        }
    }

    /** The list tooltip line of a mounted guard; for one that is not loaded it is what the roster last saw. */
    static Component mountedLine(boolean loaded) {
        return Component.translatable(K + (loaded ? "status.mounted" : "status.mounted_unloaded"));
    }

    /** As tall as the name line: a taller icon would stick out of the content area, and a widget that does is hidden. */
    private static final int MOUNT_ICON = 11;

    /** A saddle item that only shows (and narrates) its tooltip text: the guard rides its own mount. */
    private static final class MountIcon extends AbstractWidget {
        private final ItemStack stack = new ItemStack(Items.SADDLE);

        MountIcon(int x, int y, Component description) {
            super(x, y, MOUNT_ICON, MOUNT_ICON, description);
            this.active = false;
            setTooltip(Tooltip.create(description));
        }

        @Override
        protected void extractWidgetRenderState(GuiGraphicsExtractor graphics) {
            graphics.pose().pushMatrix();
            graphics.pose().translate(getX(), getY());
            graphics.pose().scale(MOUNT_ICON / 16F, MOUNT_ICON / 16F);
            graphics.item(stack, 0, 0);
            graphics.pose().popMatrix();
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            output.add(NarratedElementType.TITLE, getMessage());
        }
    }

    // ---- main page: command cards ---------------------------------------------------------------------------

    private static void act(Host host, GuardEntry guard, Optional<BlockPos> boardPos, GuardAction action) {
        host.send(new GuardActionPayload(guard.entityId(), boardPos, action));
    }

    /**
     * One command card. {@code description} replaces the card's own {@code .desc} text when set; an inactive card is
     * greyed out and does nothing. {@code lineWhenCompact}: a compact card also shows its description as a muted line
     * below it, so numbers and reasons are readable without hovering.
     */
    private record CardSpec(ItemStack icon, String key, Button.OnPress press, Component description, boolean active,
                            boolean lineWhenCompact) {
        CardSpec(ItemStack icon, String key, Button.OnPress press) {
            this(icon, key, press, Component.translatable(K + "card." + key + ".desc"), true, false);
        }
    }

    /** The Recruit card's text: the cost when the viewer may recruit, else why not. Numbers are never cut. */
    static Component recruitText(GuardStatus.RecruitOffer offer) {
        return switch (offer.reason()) {
            case NO_REPUTATION -> Component.translatable(K + "recruit.no_reputation", offer.needed(), offer.reputation());
            case NOT_MANAGER -> Component.translatable(K + "recruit.not_manager");
            case NO_SLOT -> Component.translatable(K + (offer.pair() ? "recruit.no_slot_pair" : "recruit.no_slot"), offer.slots());
            case NO_EMERALDS -> Component.translatable(K + "recruit.no_emeralds", offer.cost(), offer.emeralds());
            default -> Component.translatable(K + (offer.pair() ? "card.recruit.desc_pair" : "card.recruit.desc"), offer.cost());
        };
    }

    /** The Move in / Move out card's text: what it does when the move is possible, else why not. Numbers are never cut. */
    static Component moveText(GuardStatus.MoveOffer offer) {
        return switch (offer.reason()) {
            case FULL -> Component.translatable(K + "move.full", offer.count(), offer.cap());
            case NO_SLOT -> Component.translatable(K + "move.no_slot", offer.cap());
            case TOO_FAR -> Component.translatable(K + "move.too_far");
            case NOT_MANAGER -> Component.translatable(K + "move.not_manager");
            case OK -> Component.translatable(offer.kind() == MoveRules.Kind.OUT ? K + "card.move_out.desc" : K + "card.move_in.desc");
        };
    }

    /** What the card list depends on, read from the snapshot and the panel's optimistic toggles. */
    private static ActionCards.Input input(GuardEntry guard, Optional<BlockPos> boardPos, State state) {
        GuardStatus st = guard.status();
        GuardStatus.RecruitOffer offer = st.recruit();
        GuardStatus.MoveOffer move = st.move();
        boolean known = !st.guard().equals(GuardStatus.NO_GUARD);
        return new ActionCards.Input(st.orders(), st.kind(), guard.role(), boardPos.isPresent(), offer.shown(),
                offer.reason() == RecruitRules.Reason.OK, move.shown(), move.kind(), move.reason() == MoveRules.Reason.OK,
                state.follow(guard).unfollowOffered(), ActionCards.MountState.valueOf(state.mountCard(guard).name()), st.canSwap(),
                st.ride().flatMap(io.github.linusx1402.garrison.network.RideInfo::partner).isPresent(), st.assignment().mayRoam(),
                known && holdsScroll());
    }

    private static final int TAB_H = 14;

    /** The tab buttons: the shown one is underlined and inactive. */
    private static int tabBar(Host host, int x, int y, int w, List<ActionCards.Tab> tabs, ActionCards.Tab shown, State state) {
        int n = tabs.size();
        int bw = (w - GAP * (n - 1)) / n;
        int bx = x;
        for (ActionCards.Tab tab : tabs) {
            Component label = Component.translatable(K + "tab." + tab.key);
            int width = tab == tabs.get(n - 1) ? x + w - bx : bw;
            if (tab == shown) host.add(Ui.selected(label, bx, y, width, TAB_H));
            else host.add(Ui.button(label, bx, y, width, TAB_H, b -> {
                state.tab = tab;
                host.rebuildFromTop();
            }));
            bx += bw + GAP;
        }
        return y + TAB_H + 3;
    }

    /** The icon and the action of one card of {@link ActionCards}. */
    private static CardSpec spec(Host host, GuardEntry guard, Optional<BlockPos> boardPos, State state, ActionCards.Card card) {
        GuardStatus.RecruitOffer offer = guard.status().recruit();
        GuardStatus.MoveOffer move = guard.status().move();
        String key = card.kind().key;
        return switch (card.kind()) {
            case ASSIGN -> new CardSpec(new ItemStack(Items.FILLED_MAP), key, b -> go(host, state, Page.ASSIGN));
            case UNASSIGN -> new CardSpec(new ItemStack(Items.MAP), key, b -> act(host, guard, boardPos, new GuardAction.Unassign()));
            case HOME -> new CardSpec(new ItemStack(Items.BED.red()), key, b -> act(host, guard, boardPos, new GuardAction.SetHome()));
            case ROAM -> new CardSpec(new ItemStack(Items.COMPASS), key, b -> act(host, guard, boardPos, new GuardAction.RoamSettlement()));
            case FOLLOW, UNFOLLOW -> {
                // One toggle; the click swaps it at once, the next snapshot or a refusal puts the server's state back.
                boolean unfollow = card.kind() == ActionCards.Kind.UNFOLLOW;
                yield new CardSpec(new ItemStack(unfollow ? Items.BARRIER : Items.LEAD), key, b -> {
                    act(host, guard, boardPos, unfollow ? new GuardAction.StopFollowing() : new GuardAction.Follow());
                    state.toggled(guard);
                    host.rebuild();
                });
            }
            case MOUNT, CANCEL_MOUNT, DISMOUNT -> {
                boolean mount = card.kind() == ActionCards.Kind.MOUNT;
                yield new CardSpec(new ItemStack(mount ? Items.SADDLE : Items.BARRIER), key, b -> {
                    act(host, guard, boardPos, mount ? new GuardAction.Mount() : new GuardAction.Dismount());
                    state.mountToggled(guard);
                    host.rebuild();
                });
            }
            case DISMOUNT_CHOOSE -> new CardSpec(new ItemStack(Items.BARRIER), key, b -> go(host, state, Page.DISMOUNT));
            case SWAP -> new CardSpec(new ItemStack(Items.ENDER_PEARL), key, b -> act(host, guard, boardPos, new GuardAction.SwapSeats()));
            case STAY -> new CardSpec(new ItemStack(Items.SHIELD), key, b -> act(host, guard, boardPos, new GuardAction.Stay()));
            case RECRUIT -> new CardSpec(new ItemStack(Items.EMERALD), key, b -> go(host, state, Page.RECRUIT), recruitText(offer), card.active(), true);
            case MOVE_IN, MOVE_OUT -> {
                boolean in = card.kind() == ActionCards.Kind.MOVE_IN;
                // Moving in happens at the board only, for the owner. Taking out is also offered at the guard itself.
                yield new CardSpec(new ItemStack(in ? Items.BELL : Items.OAK_DOOR), key, b -> {
                    if (in) host.send(new BoardActionPayload(boardPos.get(), new BoardAction.MoveIn(guard.entityId())));
                    else act(host, guard, boardPos, new GuardAction.MoveOut());
                }, moveText(move), card.active(), true);
            }
            case SELECT -> selectCard(host, guard.status().guard());
            case RENAME -> new CardSpec(new ItemStack(Items.NAME_TAG), key, b -> {
                state.pick = null;
                go(host, state, Page.RENAME);
            });
            case RELEASE -> new CardSpec(new ItemStack(Items.IRON_DOOR), key, b -> go(host, state, Page.RELEASE));
        };
    }

    private static int main(Host host, int x, int y, int w, GuardEntry guard, Optional<BlockPos> boardPos, State state) {
        // One card per order the server allows (the server checks every order again), sorted into tabs. A tab that does
        // not fit scrolls with the column; the descriptions stay readable.
        int orders = guard.status().orders();
        ActionCards.Input in = input(guard, boardPos, state);
        List<ActionCards.Tab> tabs = ActionCards.tabs(in);
        ActionCards.Tab shown = ActionCards.shown(in, state.tab);
        if (tabs.size() > 1) y = tabBar(host, x, y, w, tabs, shown, state);
        List<CardSpec> specs = new ArrayList<>();
        for (ActionCards.Card card : ActionCards.cards(in, shown)) specs.add(spec(host, guard, boardPos, state, card));
        // An owner without the rank gets a hint under the cards.
        boolean simpleOnly = orders != 0 && !Order.ASSIGN.in(orders) && guard.relation() == GuardEntry.Relation.OWN;
        String hintKey = Order.RENAME.in(orders) ? "assign_only" : "simple_only";
        y = cards(host, x, y, w, specs, 0, false);
        // A stray only has the Recruit card: say what it is instead of the general "no orders".
        if (orders == 0 && guard.status().kind() == GuardKind.STRAY) return Ui.text(host, x, y + 2, w, GuardText.of(K + "stray_hint", guard.gender()), Theme.MUTED);
        if (orders == 0) return Ui.text(host, x, y + 2, w, Component.translatable(K + "no_orders"), Theme.MUTED);
        if (simpleOnly) y = Ui.text(host, x, y + 2, w, Component.translatable(K + hintKey), Theme.MUTED);
        return y;
    }

    /** Two guards on one camel: who gets off. The shown guard sends its own Dismount, the partner's goes to the partner. */
    private static int dismountPage(Host host, int x, int y, int w, GuardEntry guard, Optional<BlockPos> boardPos, State state) {
        var ride = guard.status().ride().get();
        var partner = ride.partner().get();
        y = Ui.text(host, x, y, w, Component.translatable(K + "dismount.title").withStyle(ChatFormatting.BOLD));
        Component own = Component.translatable(K + (ride.front() ? "dismount.seat_front" : "dismount.seat_back"), label(guard.name(), guard.status().assignment().number()));
        Component other = Component.translatable(K + (ride.front() ? "dismount.seat_back" : "dismount.seat_front"), label(partner.name(), 0));
        Ui.Btn ownBtn = new Ui.Btn(own, b -> {
            state.page = Page.MAIN;
            act(host, guard, boardPos, new GuardAction.Dismount());
            host.rebuildFromTop();
        });
        Ui.Btn otherBtn = new Ui.Btn(other, b -> {
            state.page = Page.MAIN;
            host.send(new GuardActionPayload(partner.entityId(), boardPos, new GuardAction.Dismount()));
            host.rebuildFromTop();
        });
        y = Ui.buttons(host, x, y + 2, w, List.of(ride.front() ? ownBtn : otherBtn));
        y = Ui.buttons(host, x, y, w, List.of(ride.front() ? otherBtn : ownBtn));
        y = Ui.buttons(host, x, y, w, List.of(new Ui.Btn(Component.translatable(K + "dismount.both"), b -> {
            state.page = Page.MAIN;
            act(host, guard, boardPos, new GuardAction.DismountBoth());
            host.rebuildFromTop();
        })));
        return Ui.buttons(host, x, y, w, List.of(new Ui.Btn(Component.translatable(K + "dismount.back"), b -> go(host, state, Page.MAIN))
                .variant(SpriteButton.Variant.GREY)));
    }

    /** Highlight: a client-side glow for a few seconds, no packet. Greyed out with the reason while the guard is not near. */
    private static CardSpec highlightCard(int entityId) {
        boolean near = nearClient(entityId);
        return new CardSpec(new ItemStack(Items.SPECTRAL_ARROW), "highlight", b -> {
            if (nearClient(entityId)) GuardHighlight.highlight(entityId);
        }, Component.translatable(K + (near ? "card.highlight.desc" : "highlight.far")), near, !near);
    }

    /** Select with scroll: the server selects the guard for the orders scroll, and the screen closes. Needs the scroll in a hand. */
    private static CardSpec selectCard(Host host, UUID guard) {
        boolean known = !guard.equals(GuardStatus.NO_GUARD);
        boolean scroll = holdsScroll();
        return new CardSpec(new ItemStack(ModItems.ORDERS_SCROLL.get()), "select", b -> {
            host.send(new GuardFocusPayload(Optional.of(guard)));
            closeScreen();
        }, Component.translatable(K + (scroll ? "card.select.desc" : "select.no_scroll")), known && scroll, !scroll);
    }

    private static void go(Host host, State state, Page page) {
        state.page = page;
        host.rebuildFromTop();
    }

    /** Cards two per row when the column is wide enough, else one per row. Both cards of a row get the same height. */
    private static int cards(Host host, int x, int y, int w, List<CardSpec> specs, int reserve) {
        return cards(host, x, y, w, specs, reserve, true);
    }

    /** {@code compactWhenShort} false: the cards keep their descriptions and the host scrolls what does not fit. */
    private static int cards(Host host, int x, int y, int w, List<CardSpec> specs, int reserve, boolean compactWhenShort) {
        Font font = host.font();
        boolean two = (w - GAP) / 2 >= MIN_CARD_W;
        int per = two ? 2 : 1;
        int cardW = two ? (w - GAP) / 2 : w;
        // Full cards when they all fit under the header, else one-line cards (description in the tooltip).
        int fullH = 0;
        for (int i = 0; i < specs.size(); i += per) {
            int rowH = 0;
            for (int j = i; j < Math.min(specs.size(), i + per); j++) {
                rowH = Math.max(rowH, MenuCard.heightFor(font, cardW, specs.get(j).description()));
            }
            fullH += rowH + GAP;
        }
        boolean compact = compactWhenShort && y + fullH + reserve > host.contentBottom();
        for (int i = 0; i < specs.size(); i += per) {
            List<MenuCard> row = new ArrayList<>();
            for (int j = i; j < Math.min(specs.size(), i + per); j++) {
                CardSpec s = specs.get(j);
                boolean second = two && j - i == 1;
                int cx = x + (j - i) * (cardW + GAP);
                int width = second ? w - cardW - GAP : cardW;
                MenuCard card = new MenuCard(font, cx, y, width, s.icon(), Component.translatable(K + "card." + s.key()),
                        s.description(), compact, s.press());
                card.active = s.active();
                row.add(card);
            }
            int h = row.stream().mapToInt(MenuCard::getHeight).max().orElse(0);
            for (MenuCard card : row) {
                card.setHeight(h);
                host.add(card);
            }
            y += h + (compact ? 1 : GAP);
            if (compact) {
                // A compact card hides its description in the tooltip; cost and reasons also go on a muted line below.
                for (int j = i; j < Math.min(specs.size(), i + per); j++) {
                    if (specs.get(j).lineWhenCompact()) y = Ui.text(host, x, y, w, specs.get(j).description(), Theme.MUTED) + 1;
                }
            }
        }
        return y;
    }

    // ---- sub-pages ------------------------------------------------------------------------------------------

    private static int pageHeading(Host host, GuardEntry guard, int x, int y, int w, String key) {
        return pageHeading(host, guard, x, y, w, key, Theme.MUTED);
    }

    private static int pageHeading(Host host, GuardEntry guard, int x, int y, int w, String key, int introColour) {
        y = Ui.text(host, x, y, w, Component.translatable(K + "card." + key).withStyle(ChatFormatting.BOLD));
        return Ui.text(host, x, y, w, GuardText.of(K + "page." + key + ".intro", guard.gender()), introColour);
    }

    /** The primary button followed by a grey Cancel that returns to the command cards. */
    private static int withCancel(Host host, int x, int y, int w, State state, Ui.Btn primary) {
        return Ui.buttons(host, x, y, w, List.of(primary,
                new Ui.Btn(Component.translatable(K + "cancel"), b -> go(host, state, Page.MAIN)).variant(SpriteButton.Variant.GREY)));
    }

    private static int assign(Host host, int x, int y, int w, GuardEntry guard, List<TerritoryEntry> territories,
                              Optional<BlockPos> boardPos, State state) {
        y = pageHeading(host, guard, x, y, w, "assign");
        // A non-member has no settlement to serve yet: say how it gets one (the server refuses with not_member).
        // Nothing else on the page then: no Territory heading, no Duty row, no Apply.
        if (guard.status().kind() == GuardKind.PERSONAL) {
            y = Ui.text(host, x, y + 2, w, GuardText.of(K + "assign_move_in_first", guard.gender()), Theme.MUTED);
            return Ui.buttons(host, x, y, w, List.of(new Ui.Btn(Component.translatable(K + "back"), b -> go(host, state, Page.MAIN))
                    .variant(SpriteButton.Variant.GREY)));
        }
        if (territories.isEmpty()) {
            y = Ui.text(host, x, y + 2, w, Component.translatable(K + "no_territories"));
            return Ui.buttons(host, x, y, w, List.of(new Ui.Btn(Component.translatable(K + "back"), b -> go(host, state, Page.MAIN))
                    .variant(SpriteButton.Variant.GREY)));
        }
        Font font = host.font();
        TerritoryEntry current = territories.stream().filter(t -> t.territory().id().equals(state.territory)).findFirst().orElse(territories.get(0));
        List<Post> posts = current.territory().posts();
        List<PatrolRoute> routes = current.territory().routes();
        io.github.linusx1402.garrison.network.TerritoryStatus coverage = current.status();
        // Roles the territory cannot serve are disabled; the selection moves to the first one it can.
        if (coverage.lacks(state.role)) {
            for (GuardRole r : new GuardRole[]{GuardRole.AREA, GuardRole.POST, GuardRole.PATROL}) {
                if (!coverage.lacks(r)) {
                    state.role = r;
                    break;
                }
            }
        }
        boolean nothing = coverage.nothingToGuard();
        if (nothing) state.role = GuardRole.AREA;
        // A post is never preselected, and a post another guard holds cannot be chosen (the guard's own stays free).
        Optional<UUID> ownPost = guard.status().assignment().post();
        String someone = Component.translatable(K + "someone").getString();
        List<Assigned> assigned = coverage.assigned();
        java.util.function.Function<Post, Optional<String>> holder = p -> PostSlots.holder(p.id(), ownPost, assigned, someone);
        if (state.post != null && posts.stream().noneMatch(p -> p.id().equals(state.post) && holder.apply(p).isEmpty())) state.post = null;
        boolean allTaken = !posts.isEmpty() && posts.stream().allMatch(p -> holder.apply(p).isPresent());
        if (state.role == GuardRole.PATROL && routes.stream().noneMatch(r -> r.id().equals(state.route) && r.points().size() >= 2)) {
            state.route = routes.stream().filter(r -> r.points().size() >= 2).map(PatrolRoute::id).findFirst().orElse(null);
        }

        boolean post = state.role == GuardRole.POST;
        UUID territory = current.territory().id();
        GuardRole role = state.role;
        Optional<UUID> postId = post ? Optional.ofNullable(state.post) : Optional.empty();
        Optional<UUID> routeId = state.role == GuardRole.PATROL ? Optional.ofNullable(state.route) : Optional.empty();

        // Duty and Apply/Cancel stay pinned at the bottom; only the territories (and posts) scroll.
        host.footer(fy -> {
            fy = Ui.text(host, x, fy + 2, w, Component.translatable(K + "step.duty").withStyle(ChatFormatting.BOLD));
            GuardRole[] roles = {GuardRole.AREA, GuardRole.POST, GuardRole.PATROL};
            boolean oneRow = (w - 4) / 3 >= Ui.widthFor(font, Component.translatable(K + "duty.patrol"));
            int bw = oneRow ? (w - 4) / 3 : w;
            for (int i = 0; i < roles.length; i++) {
                GuardRole r = roles[i];
                boolean ok = !coverage.lacks(r);
                int bx = oneRow ? x + i * (bw + 2) : x;
                int width = oneRow && i == 2 ? w - 2 * (bw + 2) : bw;
                SpriteButton b = new SpriteButton(font, bx, fy, width, Ui.BUTTON_H, Component.translatable(K + "duty." + key(r)), button -> {
                    state.role = r;
                    host.rebuild();
                });
                if (r == state.role) {
                    b.selected();
                } else if (!ok) {
                    b.active = false;
                    b.whyNot(Component.translatable(K + (r == GuardRole.POST ? "no_posts" : r == GuardRole.PATROL ? "no_patrol" : "no_area")));
                }
                host.add(b);
                if (!oneRow) fy += Ui.ROW_PITCH;
            }
            if (oneRow) fy += Ui.ROW_PITCH;
            fy = Ui.text(host, x, fy, w, Component.translatable(K + "duty." + key(state.role) + ".desc"), Theme.MUTED);
            // A post duty needs a free post picked: say why Apply is greyed out.
            boolean noPost = post && postId.isEmpty();
            Component why = Component.translatable(K + (nothing ? "nothing_to_guard" : allTaken ? "posts_taken" : "pick_post"));
            return withCancel(host, x, fy + 2, w, state, new Ui.Btn(Component.translatable(K + "apply"), !nothing && !noPost,
                    why, b -> {
                state.page = Page.MAIN;
                act(host, guard, boardPos, new GuardAction.Assign(territory, role, postId, routeId));
            }).variant(SpriteButton.Variant.GREEN));
        });

        y = Ui.text(host, x, y + 2, w, Component.translatable(K + "step.territory").withStyle(ChatFormatting.BOLD));
        for (int index = 0; index < territories.size(); index++) {
            TerritoryEntry t = territories.get(index);
            int colourIndex = index;
            Component name = Component.literal(t.territory().name());
            UUID id = t.territory().id();
            ScrollList.Row row = new ScrollList.Row(List.of(name), List.of(name), Swatch.Shape.SQUARE, TerritoryColours.of(colourIndex), t == current, () -> {
                state.territory = id;
                state.post = null;
                state.route = null;
                host.rebuild();
            });
            host.add(new RowButton(x, y, w, 16, row, font, b -> row.onSelect().run()));
            y += 18;
        }
        if (post) {
            y = Ui.text(host, x, y + 2, w, Component.translatable(K + "step.post").withStyle(ChatFormatting.BOLD));
            int colour = TerritoryColours.of(territories.indexOf(current));
            for (int i = 0; i < posts.size(); i++) {
                Post p = posts.get(i);
                Component label = Component.literal(DisplayNames.post(p.name(), i));
                Component where = Component.translatable(K + "post_row", p.pos().getX(), p.pos().getY(), p.pos().getZ());
                Optional<String> taken = holder.apply(p);
                if (taken.isPresent()) {
                    // Taken by another guard: greyed out with the holder's name, and not choosable.
                    Component by = Component.literal(taken.get());
                    Component why = Component.translatable(K + "post_taken", taken.get());
                    ScrollList.Row row = new ScrollList.Row(List.of(label), List.of(label, where, why), null, null, by, false, () -> {}, colour,
                            Swatch.Shape.FLAG, true);
                    RowButton b = new RowButton(x, y, w, 16, row, font, btn -> {});
                    b.active = false;
                    host.add(b);
                    y += 18;
                    continue;
                }
                ScrollList.Row row = new ScrollList.Row(List.of(label), List.of(label, where), Swatch.Shape.FLAG, colour, p.id().equals(state.post), () -> {
                    state.post = p.id();
                    host.rebuild();
                });
                host.add(new RowButton(x, y, w, 16, row, font, b -> row.onSelect().run()));
                y += 18;
            }
        }
        if (state.role == GuardRole.PATROL) {
            y = Ui.text(host, x, y + 2, w, Component.translatable(K + "step.route").withStyle(ChatFormatting.BOLD));
            int colour = TerritoryColours.of(territories.indexOf(current));
            for (int i = 0; i < routes.size(); i++) {
                PatrolRoute r = routes.get(i);
                boolean ok = r.points().size() >= 2;
                Component label = Component.literal(DisplayNames.route(r.name(), i));
                Component count = Component.translatable(K + (r.points().size() == 1 ? "route_point" : "route_points"), r.points().size());
                // Any number of guards may walk a route; the badge says how many do (and the points).
                int walking = coverage.assignedAt(r.id()).map(Assigned::count).orElse(0);
                Component guards = Component.translatable(K + (walking == 1 ? "route_guard" : "route_guards"), walking);
                Component badge = Component.translatable(K + "route_badge", Component.translatable(K + "route_pts", r.points().size()), guards);
                UUID id = r.id();
                ScrollList.Row row = new ScrollList.Row(List.of(label), List.of(label, count, guards), null, null, badge,
                        ok && id.equals(state.route), () -> {
                            state.route = id;
                            host.rebuild();
                        }, colour, Swatch.Shape.ROUTE);
                RowButton b = new RowButton(x, y, w, 16, row, font, btn -> row.onSelect().run());
                if (!ok) {
                    b.active = false;
                    b.setTooltip(Tooltip.create(Component.translatable(K + "route_short")));
                }
                host.add(b);
                y += 18;
            }
        }
        return y;
    }

    private static String key(GuardRole role) {
        return role.name().toLowerCase(Locale.ROOT);
    }

    private static Ui.Btn genderButton(String key, GuardGender value, GuardGender shown, Host host, State state) {
        return new Ui.Btn(Component.translatable(K + key), b -> {
            state.pick = value;
            host.rebuildFromTop();
        }).variant(value == shown ? SpriteButton.Variant.GREEN : SpriteButton.Variant.GREY);
    }

    private static int rename(Host host, int x, int y, int w, GuardEntry guard, Optional<BlockPos> boardPos, State state) {
        y = pageHeading(host, guard, x, y, w, "rename") + 2;
        FocusEditBox box = new FocusEditBox(host.font(), x, y, w, Ui.BUTTON_H, Component.translatable(K + "name_field"));
        box.setMaxLength(Limits.NAME_LENGTH);
        box.setHint(Component.translatable(K + "name_hint"));
        box.setValue(state.name);
        box.setResponder(v -> state.name = v);
        host.add(box);
        y += Ui.ROW_PITCH + 2;
        // He / She / They: the chosen one is green; a click only switches the choice, Save sends it.
        GuardGender shown = state.pick != null ? state.pick : guard.gender();
        y = Ui.buttons(host, x, y, w, List.of(genderButton("gender_he", GuardGender.MALE, shown, host, state),
                genderButton("gender_she", GuardGender.FEMALE, shown, host, state),
                genderButton("gender_they", GuardGender.NEUTRAL, shown, host, state)));
        return withCancel(host, x, y, w, state, new Ui.Btn(Component.translatable(K + "save"), b -> {
            state.page = Page.MAIN;
            // Untouched = no choice sent, the server keeps the guard's gender.
            act(host, guard, boardPos, new GuardAction.Rename(Limits.clampName(state.name), Optional.ofNullable(state.pick)));
        }).variant(SpriteButton.Variant.GREEN));
    }
}

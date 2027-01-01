package io.github.linusx1402.garrison.network;

import io.github.linusx1402.garrison.ai.DutyState;
import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.command.Authority;
import io.github.linusx1402.garrison.command.Homes;
import io.github.linusx1402.garrison.command.OwnershipService;
import io.github.linusx1402.garrison.command.SettlementService;
import io.github.linusx1402.garrison.model.SettlementAccess;
import io.github.linusx1402.garrison.rules.SettlementRule;
import io.github.linusx1402.garrison.command.Moving;
import io.github.linusx1402.garrison.command.PostHolders;
import net.minecraft.core.BlockPos;
import io.github.linusx1402.garrison.command.TerritoryService;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.BlockedSpot;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.GuardKind;
import io.github.linusx1402.garrison.model.PlayerStanding;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.model.Territory;
import io.github.linusx1402.garrison.registry.ModAttachments;
import io.github.linusx1402.garrison.registry.ModDataComponents;
import io.github.linusx1402.garrison.reputation.ReputationService;
import io.github.linusx1402.garrison.model.RosterEntry;
import io.github.linusx1402.garrison.settlement.Memberships;
import io.github.linusx1402.garrison.settlement.RosterLookup;
import io.github.linusx1402.garrison.rules.CommandPolicy;
import io.github.linusx1402.garrison.rules.PostRules;
import io.github.linusx1402.garrison.rules.SettlementCaps;
import io.github.linusx1402.garrison.settlement.Caps;
import io.github.linusx1402.garrison.rules.Footing;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Builds what clients draw. Only the viewer's own rank progress and trust list go out, and only loaded guards
 * are listed (members are found through the saved roster, M3a-S3; unloaded ones are not shown yet).
 */
public final class SnapshotFactory {
    private SnapshotFactory() {}

    /** The board snapshot with the settlement's centre standing in for the board's position (tests). */
    public static BoardSnapshot board(ServerPlayer player, ServerLevel level, Settlement settlement) {
        return board(player, level, settlement, settlement.center());
    }

    /** {@code boardPos}: where the board stands; the Move in card measures "near the board" from it. */
    public static BoardSnapshot board(ServerPlayer player, ServerLevel level, Settlement settlement, BlockPos boardPos) {
        MinecraftServer server = level.getServer();
        GarrisonData data = GarrisonData.get(server);
        ItemStack orders = TerritoryService.findOrders(player);
        Optional<UUID> active = orders.isEmpty() ? Optional.empty()
                : Optional.ofNullable(orders.get(ModDataComponents.ACTIVE_TERRITORY.get()));
        List<Guard> listed = listedGuards(player, level, data, settlement);
        List<GuardEntry> guards = listed.stream().map(g -> entry(player, g, data, Moving.offer(player, g, level, boardPos, settlement))).toList();
        MembersInfo members = members(server, level, data, settlement, listed.size(), player.getUUID());
        return new BoardSnapshot(ReputationService.progress(player), settlement.id(), settlement.kind(), settlement.center(),
                territories(player, data, settlement, stuckMarks(listed)), !orders.isEmpty(), active,
                guards, trusted(server, data, player.getUUID()),
                data.recentActivity(player.getUUID(), settlement.id()), new SettlementInfo(
                data.name(settlement.id()), data.names(settlement.id()).source()), members, access(player, server, data, settlement.id()),
                LandSnapshots.of(player, data, settlement, boardPos));
    }

    /**
     * The members the board cannot list as loaded guards: roster entries that {@link RosterLookup#loaded} does not find
     * in the board's level (unloaded, or loaded in another dimension, where orders do not reach). Newest {@code lastSeen}
     * first, then name; cut so that loaded plus unloaded rows stay within {@link NetLimits#LISTED_GUARDS}.
     */
    static MembersInfo members(MinecraftServer server, ServerLevel level, GarrisonData data, Settlement settlement, int loadedRows,
                               UUID viewer) {
        List<RosterEntry> all = data.members(settlement.id());
        List<RosterRow> unloaded = all.stream()
                .filter(e -> RosterLookup.loaded(server, e).filter(g -> g.level() == level).isEmpty())
                .sorted(Comparator.comparingLong(RosterEntry::lastSeen).reversed().thenComparing(RosterEntry::name).thenComparing(RosterEntry::guard))
                .limit(Math.max(0, NetLimits.LISTED_GUARDS - loadedRows))
                .map(e -> RosterRow.of(e, e.owner().map(o -> nameOf(server, data, o)).orElse(""), e.owner().filter(viewer::equals).isPresent(),
                        data.guardNumber(e.guard()), PlaceNames.of(data, PlaceNames.campFor(data::camp, e.owner(), viewer), e)))
                .toList();
        return new MembersInfo(unloaded, all.size(), SettlementCaps.capFor(data, settlement),
                new MembersInfo.Personal(Caps.personal(data, viewer), SettlementCaps.personalCap()));
    }

    public static GuardOrdersSnapshot orders(ServerPlayer player, Guard guard) {
        GarrisonData data = GarrisonData.get(guard.level().getServer());
        boolean mayAssign = CommandPolicy.Order.ASSIGN.in(Authority.allowed(player, guard));
        List<TerritoryEntry> territories = Memberships.actingSettlement(data, guard)
                .filter(s -> mayAssign)
                .map(s -> territories(player, data, s, stuckMarks(settlementGuards(guard.level().getServer(), data, s))))
                .orElse(List.of());
        return new GuardOrdersSnapshot(entry(player, guard, data), territories);
    }

    /**
     * What the orders scroll renderer needs; {@link OrdersTerritoryPayload#EMPTY} when it is not applicable. The camp part
     * goes to every holder who has a camp (no rank needed); the territory part only to ranked players, and not while the
     * scroll has the camp selected.
     */
    public static OrdersTerritoryPayload orders(ServerPlayer player) {
        if (!Authority.isActing(player) || !(player.level() instanceof ServerLevel level)) return OrdersTerritoryPayload.EMPTY;
        ItemStack stack = TerritoryService.heldOrders(player);
        if (stack.isEmpty()) return OrdersTerritoryPayload.EMPTY;
        GarrisonData data = GarrisonData.get(level.getServer());
        CampInfo camp = campInfo(data, player.getUUID(), stack);
        List<Assigned> assigned = new ArrayList<>(camp.camp().map(c -> assigned(level.getServer(), data.ownedGuards(player.getUUID()),
                List.of(c.view(player.getUUID())), c.id())).orElse(List.of()));
        OrdersTerritoryPayload campOnly = camp.camp().isEmpty() ? OrdersTerritoryPayload.EMPTY : OrdersTerritoryPayload.campOnly(camp, assigned);
        if (camp.drawsCamp()) return campOnly;

        UUID activeId = stack.get(ModDataComponents.ACTIVE_TERRITORY.get());
        Optional<Settlement> settlement;
        if (activeId == null) {
            settlement = displayedAt(data, level, player.blockPosition());
        } else {
            settlement = data.territory(activeId).flatMap(t -> data.settlement(t.settlementId()))
                    .filter(s -> s.dimension().equals(level.dimension()));
            if (settlement.isEmpty()) return campOnly;
        }
        if (settlement.isEmpty() || !Authority.manages(player, settlement.get().id())) return campOnly;
        List<Territory> territories = List.copyOf(data.territoriesOf(settlement.get().id()));
        assigned.addAll(assigned(level.getServer(), data.members(settlement.get().id()), territories, null));
        return new OrdersTerritoryPayload(Optional.ofNullable(activeId), territories,
                Optional.of(OrdersFrame.of(settlement.get().center(), data.land(settlement.get().id()).map(io.github.linusx1402.garrison.land.SettlementLand::chunks).orElse(Set.of()), data.name(settlement.get().id()))), camp, assigned);
    }

    /**
     * The settlement the scroll shows at {@code pos}: the one whose claimed chunk they stand in, else the one whose padding they stand in.
     * For display only; orders and other rules keep using {@link GarrisonData#settlementAt}.
     */
    public static Optional<Settlement> displayedAt(GarrisonData data, ServerLevel level, BlockPos pos) {
        Optional<Settlement> inside = data.settlementAt(level.dimension(), pos);
        if (inside.isPresent()) return inside;
        return data.paddingSettlementAt(level.dimension(), pos);
    }

    /**
     * The guards of {@code roster} per shape of the territories (a camp comes as its territory view, with {@code campId}):
     * live duties for loaded guards, the saved roster for the others. In the order of the territories, and with the
     * lowest UUID as the named guard, so an unchanged state gives an equal list.
     */
    static List<Assigned> assigned(MinecraftServer server, List<RosterEntry> roster, Collection<Territory> territories, @Nullable UUID campId) {
        List<Assigned> out = new ArrayList<>();
        if (territories.isEmpty()) return out;
        Map<UUID, List<UUID>> guards = PostRules.tally(PostHolders.claims(server, roster), campId);
        for (Territory t : territories) {
            for (UUID shape : shapes(t)) {
                List<UUID> there = guards.getOrDefault(shape, List.of());
                if (!there.isEmpty()) out.add(new Assigned(shape, there.size(), PostHolders.shownName(server, Collections.min(there))));
            }
        }
        return out;
    }

    /** The territory's own id (its areas), then its posts and routes. */
    private static List<UUID> shapes(Territory t) {
        List<UUID> shapes = new ArrayList<>(List.of(t.id()));
        t.posts().forEach(p -> shapes.add(p.id()));
        t.routes().forEach(r -> shapes.add(r.id()));
        return shapes;
    }

    /** The holder's own camp with the live limits; selected when {@code stack} carries the camp marker. */
    static CampInfo campInfo(GarrisonData data, UUID owner, ItemStack stack) {
        return data.camp(owner).map(c -> new CampInfo(Optional.of(c), io.github.linusx1402.garrison.GarrisonConfig.CAMP_MAX_RADIUS.get(),
                io.github.linusx1402.garrison.GarrisonConfig.CAMP_MAX_POSTS.get(), stack.has(ModDataComponents.ACTIVE_CAMP.get())))
                .orElse(CampInfo.NONE);
    }

    /**
     * A guard the board of {@code settlement} may act on: a member of the settlement, wherever it stands, or a guard
     * within {@link NetLimits#ORDERS_REACH} of the viewer that the viewer may give at least one order to and that is no
     * member of another settlement (the viewer's own guards, and personal guards of players who trust the viewer), or a
     * stray within that distance (read-only: it takes no orders).
     * Where a guard stands does not make it a member.
     */
    public static boolean listedOnBoard(ServerPlayer player, Settlement settlement, Guard guard) {
        if (Memberships.isMemberOf(guard.getData(ModAttachments.GUARD_DUTY), settlement.id())) return true;
        return player.distanceTo(guard) <= NetLimits.ORDERS_REACH && nearbyListable(player, settlement, guard);
    }

    // ---- parts ----------------------------------------------------------------------------------------------

    /** Owned by the viewer (stored owner only; a leader owns nothing). */
    private static boolean isOwn(ServerPlayer player, Guard guard) {
        return guard.getData(ModAttachments.GUARD_DUTY).owner().filter(player.getUUID()::equals).isPresent();
    }

    /** A non-member guard the viewer may order: listed when it stands near the viewer. */
    private static boolean nearbyListable(ServerPlayer player, Settlement settlement, Guard guard) {
        GarrisonData data = GarrisonData.get(player.level().getServer());
        boolean otherMember = Memberships.settlementOf(data, guard.getData(ModAttachments.GUARD_DUTY))
                .filter(s -> !s.id().equals(settlement.id())).isPresent();
        if (otherMember) return false;
        // A stray near the viewer is listed read-only: it belongs to no one and takes no orders.
        return Authority.allowed(player, guard) != 0 || Authority.kindOf(data, guard.getData(ModAttachments.GUARD_DUTY)) == GuardKind.STRAY;
    }

    private static List<TerritoryEntry> territories(ServerPlayer player, GarrisonData data, Settlement settlement,
                                                    Map<UUID, List<StuckMark>> stuck) {
        List<TerritoryEntry> out = new ArrayList<>();
        Collection<Territory> found = data.territoriesOf(settlement.id());
        List<Assigned> assigned = assigned(player.level().getServer(), data.members(settlement.id()), found, null);
        for (Territory t : found) {
            List<UUID> shapes = shapes(t);
            TerritoryStatus status = new TerritoryStatus(blockedNow(player, data, t), stuck.getOrDefault(t.id(), List.of()),
                    io.github.linusx1402.garrison.model.Coverage.missing(t),
                    io.github.linusx1402.garrison.land.LandShapes.outside(t, data.land(t.settlementId()).map(io.github.linusx1402.garrison.land.SettlementLand::chunks).orElse(java.util.Set.of())),
                    assigned.stream().filter(a -> shapes.contains(a.shape())).toList());
            out.add(new TerritoryEntry(t, ownerNameOf(player.level().getServer(), data, t.settlementId()), Authority.mayEditTerritory(player, t), status));
        }
        return out;
    }

    /**
     * The territory's blocked spots after a fresh look: a spot whose chunk is loaded and that has room to stand again
     * (the floor was put back, the territory was edited) loses its mark. Unloaded spots keep theirs; nothing is loaded.
     */
    private static List<BlockedSpot> blockedNow(ServerPlayer player, GarrisonData data, Territory t) {
        List<BlockedSpot> marks = data.blocked(t.id());
        if (marks.isEmpty() || !(player.level() instanceof ServerLevel level)) return marks;
        boolean sameLevel = data.settlement(t.settlementId()).filter(s -> s.dimension().equals(level.dimension())).isPresent();
        if (!sameLevel) return marks;
        for (BlockedSpot m : marks) {
            if (level.isLoaded(m.pos()) && Footing.check(level, m.pos()).isEmpty()) data.clearBlocked(t.id(), m.shape(), m.point());
        }
        return data.blocked(t.id());
    }

    /** Per territory, the stuck guards among {@code guards} with the post, route or area each cannot reach. */
    public static Map<UUID, List<StuckMark>> stuckMarks(Collection<Guard> guards) {
        Map<UUID, List<StuckMark>> out = new HashMap<>();
        for (Guard g : guards) {
            DutyState state = DutyState.of(g);
            Optional<UUID> territory = g.getData(ModAttachments.GUARD_DUTY).territoryId();
            Optional<UUID> target = state.stuckTarget();
            if (!state.isStuck() || territory.isEmpty() || target.isEmpty()) continue;
            out.computeIfAbsent(territory.get(), k -> new ArrayList<>()).add(new StuckMark(target.get(), cut(g.getName().getString())));
        }
        return out;
    }

    /** Loaded members of the settlement in the settlement's level, from the saved roster (no box scan, no position test). */
    private static List<Guard> settlementGuards(MinecraftServer server, GarrisonData data, Settlement settlement) {
        List<Guard> found = new ArrayList<>();
        for (RosterEntry entry : List.copyOf(data.members(settlement.id()))) {
            RosterLookup.loaded(server, entry)
                    .filter(g -> g.level().dimension().equals(settlement.dimension()))
                    .filter(g -> Memberships.isMemberOf(g.getData(ModAttachments.GUARD_DUTY), settlement.id()))
                    .ifPresent(found::add);
        }
        return found;
    }

    private static List<Guard> listedGuards(ServerPlayer player, ServerLevel level, GarrisonData data, Settlement settlement) {
        Map<Integer, Guard> found = new LinkedHashMap<>();
        for (Guard g : settlementGuards(level.getServer(), data, settlement)) {
            if (g.level() == level) found.put(g.getId(), g);
        }
        AABB near = player.getBoundingBox().inflate(NetLimits.ORDERS_REACH);
        for (Guard g : level.getEntitiesOfClass(Guard.class, near, Guard::isAlive)) {
            if (found.containsKey(g.getId()) || player.distanceTo(g) > NetLimits.ORDERS_REACH) continue;
            if (nearbyListable(player, settlement, g)) found.put(g.getId(), g);
        }
        // The viewer's controllable guards come first, so the cap never cuts them for guards they cannot order.
        Map<Integer, Boolean> controllable = new HashMap<>();
        for (Guard g : found.values()) controllable.put(g.getId(), Authority.allowed(player, g) != 0);
        return found.values().stream()
                .sorted(Comparator.comparing((Guard g) -> !controllable.get(g.getId()))
                        .thenComparing(g -> !isOwn(player, g))
                        .thenComparing(g -> Authority.kindOf(data, g.getData(ModAttachments.GUARD_DUTY)) == GuardKind.STRAY)
                        .thenComparingDouble(g -> g.distanceToSqr(settlement.center().getX(), settlement.center().getY(), settlement.center().getZ())))
                .limit(NetLimits.LISTED_GUARDS)
                .toList();
    }

    static GuardEntry entry(ServerPlayer player, Guard guard, GarrisonData data) {
        return entry(player, guard, data, GuardStatus.MoveOffer.NONE);
    }

    /** {@code move}: the board's Move in / Move out card (board snapshots only; the Guard Orders view has none). */
    static GuardEntry entry(ServerPlayer player, Guard guard, GarrisonData data, GuardStatus.MoveOffer move) {
        GuardDuty duty = guard.getData(ModAttachments.GUARD_DUTY);
        // A pair acts as one (the driver holds the duty): the back rider shows what the driver does; name, health, owner, kind and rights stay its own.
        GuardDuty shown = io.github.linusx1402.garrison.ai.Seats.pairOf(guard).isPresent()
                ? io.github.linusx1402.garrison.ai.Seats.driverOf(guard).getData(ModAttachments.GUARD_DUTY) : duty;
        Optional<UUID> owner = duty.owner();
        GuardEntry.Relation relation = owner.isEmpty() ? GuardEntry.Relation.UNCLAIMED
                : owner.get().equals(player.getUUID()) ? GuardEntry.Relation.OWN : GuardEntry.Relation.OTHER;
        String name = guard.hasCustomName() ? cut(guard.getCustomName().getString()) : "";
        int orders = Authority.allowed(player, guard);
        // Away from the desk the guard screen still offers Take out, to whoever the server rule allows.
        if (!move.shown()) move = Moving.takeOutOffer(player, guard, data);
        return new GuardEntry(guard.getId(), name, shown.role(), shown.territoryId(),
                owner.map(c -> nameOf(player.level().getServer(), data, c)).orElse(""),
                GuardVitals.of(guard), relation,
                (orders & CommandPolicy.SIMPLE_ORDERS) != 0, (orders & CommandPolicy.FULL_ORDERS) != 0,
                DutyState.of(guard).isAway(), GuardEquipment.of(guard), shown.routeId(),
                new GuardStatus(DutyState.of(guard).isStuck(), Authority.kindOf(data, duty), orders,
                        io.github.linusx1402.garrison.command.Recruiting.offer(player, guard), move,
                        ownership(player, data, duty),
                        new GuardStatus.Follow(io.github.linusx1402.garrison.ai.FollowStates.of(guard, player)), guard.getUUID(),
                        GuardAssignment.of(shown.postId(), shown.routeId(), data.guardNumber(guard.getUUID()), shown.home(),
                                PlaceNames.of(data, PlaceNames.campFor(data::camp, duty.owner(), player.getUUID()), shown), shown.role(),
                                Homes.centre(data, duty.membership().settlement())),
                        io.github.linusx1402.garrison.ai.Seats.ridesLinkedMount(guard), canSwap(player, guard),
                        io.github.linusx1402.garrison.ai.Seats.mountOrdered(guard),
                        RideInfo.of(guard)),
                io.github.linusx1402.garrison.naming.GuardGenders.of(guard));
    }

    /** Two guards share a camel and the viewer may give the Mount order to both. */
    static boolean canSwap(ServerPlayer player, Guard guard) {
        return io.github.linusx1402.garrison.ai.Seats.partner(guard).filter(other -> guard.getVehicle().getPassengers().size() == 2
                && Authority.mayOrder(player, guard, CommandPolicy.Order.MOUNT) && Authority.mayOrder(player, other, CommandPolicy.Order.MOUNT)).isPresent();
    }

    /** Owner (the stored one), member settlement and origin of a guard, for the viewer. Names, except the settlement id the screens use to find the settlement. */
    static GuardStatus.Ownership ownership(ServerPlayer player, GarrisonData data, GuardDuty duty) {
        Optional<UUID> owner = duty.owner();
        String settlement = Memberships.settlementOf(data, duty).map(s -> cut(data.name(s.id()))).orElse("");
        String origin = duty.membership().origin().flatMap(data::settlement).map(s -> cut(data.name(s.id()))).orElse("");
        return new GuardStatus.Ownership(owner.map(o -> nameOf(player.level().getServer(), data, o)).orElse(""),
                owner.filter(player.getUUID()::equals).isPresent(), settlement, origin,
                Memberships.settlementOf(data, duty).map(s -> s.id()));
    }

    /**
     * Owner, lists and what {@code viewer} may do about them. The lists go only to the owner and whitelisted players (other
     * players' names stay private); the addable and transfer lists only to the owner.
     */
    static AccessView access(ServerPlayer viewer, MinecraftServer server, GarrisonData data, UUID settlementId) {
        SettlementAccess access = data.access(settlementId);
        UUID id = viewer.getUUID();
        boolean owner = SettlementRule.ownerOnly(access, id);
        boolean manages = Authority.manages(viewer, settlementId);
        boolean operator = SettlementService.isOperator(viewer);
        List<TrustEntry> white = List.of();
        List<TrustEntry> black = List.of();
        List<String> addable = List.of();
        List<TrustEntry> targets = List.of();
        if (manages && access.owner().isPresent()) {
            white = entries(server, data, access.whitelist());
            black = entries(server, data, access.blacklist());
        }
        if (owner) {
            addable = server.getPlayerList().getPlayers().stream()
                    .filter(p -> !p.getUUID().equals(id) && !access.whitelist().contains(p.getUUID()) && !access.blacklist().contains(p.getUUID()))
                    .map(p -> cut(p.getGameProfile().name())).sorted(String.CASE_INSENSITIVE_ORDER).limit(NetLimits.TRUSTED_PLAYERS).toList();
            int limit = GarrisonConfig.OWNED_SETTLEMENT_LIMIT.get();
            targets = white.stream().filter(e -> data.standing(e.player()).commander() && data.ownedCount(e.player()) < limit).toList();
        }
        return new AccessView(ownerNameOf(server, data, settlementId), owner, manages,
                SettlementRule.mayRename(access, id, operator), data.settlement(settlementId).map(s -> SettlementService.dissolveCheck(viewer, s)).orElse(SettlementRule.Dissolve.ONLY_OWNER), OwnershipService.claimState(viewer, settlementId),
                OwnershipService.price(viewer), white, black, addable, targets,
                io.github.linusx1402.garrison.command.TrustService.addable(viewer));
    }

    private static List<TrustEntry> entries(MinecraftServer server, GarrisonData data, java.util.Collection<UUID> players) {
        return players.stream().map(p -> new TrustEntry(p, nameOf(server, data, p)))
                .sorted(Comparator.comparing(TrustEntry::name, String.CASE_INSENSITIVE_ORDER).thenComparing(TrustEntry::player))
                .limit(NetLimits.TRUSTED_PLAYERS).toList();
    }

    static List<TrustEntry> trusted(MinecraftServer server, GarrisonData data, UUID owner) {
        PlayerStanding standing = data.standing(owner);
        return standing.trusted().stream().map(id -> new TrustEntry(id, nameOf(server, data, id)))
                .sorted(Comparator.comparing(TrustEntry::name, String.CASE_INSENSITIVE_ORDER).thenComparing(TrustEntry::player))
                .limit(NetLimits.TRUSTED_PLAYERS).toList();
    }

    /** The settlement owner's name, or empty when the settlement has no owner. */
    public static String ownerNameOf(MinecraftServer server, GarrisonData data, UUID settlementId) {
        return data.access(settlementId).owner().map(o -> nameOf(server, data, o)).orElse("");
    }

    /** Online name, else the last name the mod saw, else empty. Never asks for a profile. */
    public static String nameOf(MinecraftServer server, GarrisonData data, UUID id) {
        ServerPlayer online = server.getPlayerList().getPlayer(id);
        return cut(online != null ? online.getGameProfile().name() : data.standing(id).lastKnownName());
    }

    private static String cut(String text) {
        return text.length() <= NetLimits.TEXT ? text : text.substring(0, NetLimits.TEXT);
    }
}

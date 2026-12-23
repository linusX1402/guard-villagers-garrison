package io.github.linusx1402.garrison.network;

import io.github.linusx1402.garrison.ai.DutyState;
import io.github.linusx1402.garrison.command.Authority;
import io.github.linusx1402.garrison.command.TerritoryService;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.BlockedSpot;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.GuardKind;
import io.github.linusx1402.garrison.model.PlayerStanding;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.model.ShapeReach;
import io.github.linusx1402.garrison.model.Territory;
import io.github.linusx1402.garrison.registry.ModAttachments;
import io.github.linusx1402.garrison.registry.ModDataComponents;
import io.github.linusx1402.garrison.reputation.ReputationService;
import io.github.linusx1402.garrison.model.RosterEntry;
import io.github.linusx1402.garrison.settlement.Memberships;
import io.github.linusx1402.garrison.settlement.RosterLookup;
import io.github.linusx1402.garrison.rules.CommandKind;
import io.github.linusx1402.garrison.rules.Footing;
import java.util.Collection;
import java.util.HashMap;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Builds what clients draw. Only the viewer's own rank progress and trust list go out, and only loaded guards
 * are listed (members are found through the saved roster, M3a-S3; unloaded ones are not shown yet).
 */
public final class SnapshotFactory {
    private SnapshotFactory() {}

    public static BoardSnapshot board(ServerPlayer player, ServerLevel level, Settlement settlement) {
        MinecraftServer server = level.getServer();
        GarrisonData data = GarrisonData.get(server);
        ItemStack orders = TerritoryService.findOrders(player);
        Optional<UUID> active = orders.isEmpty() ? Optional.empty()
                : Optional.ofNullable(orders.get(ModDataComponents.ACTIVE_TERRITORY.get()));
        List<Guard> listed = listedGuards(player, level, data, settlement);
        List<GuardEntry> guards = listed.stream().map(g -> entry(player, g, data)).toList();
        MembersInfo members = members(server, level, data, settlement, listed.size());
        return new BoardSnapshot(ReputationService.progress(player), settlement.id(), settlement.kind(), settlement.center(),
                territories(player, data, data.territoriesOf(settlement.id()), stuckMarks(listed)), !orders.isEmpty(), active,
                guards, trusted(server, data, player.getUUID()),
                data.recentActivity(player.getUUID(), settlement.id()), new SettlementInfo(ShapeReach.of(settlement),
                data.name(settlement.id()), data.names(settlement.id()).source()), members);
    }

    /**
     * The members the board cannot list as loaded guards: roster entries that {@link RosterLookup#loaded} does not find
     * in the board's level (unloaded, or loaded in another dimension, where orders do not reach). Newest {@code lastSeen}
     * first, then name; cut so that loaded plus unloaded rows stay within {@link NetLimits#LISTED_GUARDS}.
     */
    static MembersInfo members(MinecraftServer server, ServerLevel level, GarrisonData data, Settlement settlement, int loadedRows) {
        List<RosterEntry> all = data.members(settlement.id());
        List<RosterRow> unloaded = all.stream()
                .filter(e -> RosterLookup.loaded(server, e).filter(g -> g.level() == level).isEmpty())
                .sorted(Comparator.comparingLong(RosterEntry::lastSeen).reversed().thenComparing(RosterEntry::name).thenComparing(RosterEntry::guard))
                .limit(Math.max(0, NetLimits.LISTED_GUARDS - loadedRows))
                .map(e -> RosterRow.of(e, e.owner().map(o -> nameOf(server, data, o)).orElse("")))
                .toList();
        return new MembersInfo(unloaded, all.size());
    }

    public static GuardOrdersSnapshot orders(ServerPlayer player, Guard guard) {
        GarrisonData data = GarrisonData.get(guard.level().getServer());
        List<TerritoryEntry> territories = Memberships.actingSettlement(data, guard)
                .map(s -> territories(player, data, data.territoriesOf(s.id()), stuckMarks(settlementGuards(guard.level().getServer(), data, s))))
                .orElse(List.of());
        return new GuardOrdersSnapshot(entry(player, guard, data), territories);
    }

    /** What the orders scroll renderer needs; {@link OrdersTerritoryPayload#EMPTY} when it is not applicable. */
    public static OrdersTerritoryPayload orders(ServerPlayer player) {
        if (!Authority.isActing(player) || !(player.level() instanceof ServerLevel level)) return OrdersTerritoryPayload.EMPTY;
        ItemStack stack = TerritoryService.heldOrders(player);
        GarrisonData data = GarrisonData.get(level.getServer());
        if (stack.isEmpty() || !data.standing(player.getUUID()).commander()) return OrdersTerritoryPayload.EMPTY;

        UUID activeId = stack.get(ModDataComponents.ACTIVE_TERRITORY.get());
        Optional<Settlement> settlement;
        if (activeId == null) {
            settlement = data.settlementAt(level.dimension(), player.blockPosition());
        } else {
            settlement = data.territory(activeId).flatMap(t -> data.settlement(t.settlementId()))
                    .filter(s -> s.dimension().equals(level.dimension()));
            if (settlement.isEmpty()) return OrdersTerritoryPayload.EMPTY;
        }
        if (settlement.isEmpty()) return OrdersTerritoryPayload.EMPTY;
        return new OrdersTerritoryPayload(Optional.ofNullable(activeId), List.copyOf(data.territoriesOf(settlement.get().id())),
                Optional.of(new OrdersFrame(settlement.get().center(), ShapeReach.of(settlement.get()))));
    }

    /**
     * A guard the board of {@code settlement} may act on: a member of the settlement, wherever it stands, or one of the
     * viewer's own guards nearby. Where a guard stands does not make it a member.
     */
    public static boolean listedOnBoard(ServerPlayer player, Settlement settlement, Guard guard) {
        if (Memberships.isMemberOf(guard.getData(ModAttachments.GUARD_DUTY), settlement.id())) return true;
        return isOwn(player, guard) && player.distanceTo(guard) <= NetLimits.ORDERS_REACH;
    }

    // ---- parts ----------------------------------------------------------------------------------------------

    private static boolean isOwn(ServerPlayer player, Guard guard) {
        return Authority.effectiveCommander(guard).filter(player.getUUID()::equals).isPresent();
    }

    private static List<TerritoryEntry> territories(ServerPlayer player, GarrisonData data, Collection<Territory> found,
                                                    Map<UUID, List<StuckMark>> stuck) {
        List<TerritoryEntry> out = new ArrayList<>();
        for (Territory t : found) {
            TerritoryStatus status = new TerritoryStatus(blockedNow(player, data, t), stuck.getOrDefault(t.id(), List.of()),
                    io.github.linusx1402.garrison.model.Coverage.missing(t),
                    data.settlement(t.settlementId()).map(s -> ShapeReach.beyond(t, s.center(), ShapeReach.of(s))).orElse(List.of()));
            out.add(new TerritoryEntry(t, nameOf(player.level().getServer(), data, t.ownerId()), Authority.mayEditTerritory(player, t), status));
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
            if (isOwn(player, g)) found.putIfAbsent(g.getId(), g);
        }
        return found.values().stream()
                .sorted(Comparator.comparing((Guard g) -> !isOwn(player, g))
                        .thenComparingDouble(g -> g.distanceToSqr(settlement.center().getX(), settlement.center().getY(), settlement.center().getZ())))
                .limit(NetLimits.LISTED_GUARDS)
                .toList();
    }

    static GuardEntry entry(ServerPlayer player, Guard guard, GarrisonData data) {
        GuardDuty duty = guard.getData(ModAttachments.GUARD_DUTY);
        Optional<UUID> commander = Authority.effectiveCommander(guard);
        GuardEntry.Relation relation = commander.isEmpty() ? GuardEntry.Relation.UNCLAIMED
                : commander.get().equals(player.getUUID()) ? GuardEntry.Relation.OWN : GuardEntry.Relation.OTHER;
        String name = guard.hasCustomName() ? cut(guard.getCustomName().getString()) : "";
        return new GuardEntry(guard.getId(), name, duty.role(), duty.territoryId(),
                commander.map(c -> nameOf(player.level().getServer(), data, c)).orElse(""),
                guard.getHealth(), guard.getMaxHealth(), relation,
                Authority.mayCommand(player, guard, CommandKind.SIMPLE), Authority.mayCommand(player, guard, CommandKind.FULL),
                DutyState.of(guard).isAway(), GuardEquipment.of(guard), duty.routeId(), new GuardStatus(DutyState.of(guard).isStuck(), GuardKind.of(duty)));
    }

    private static List<TrustEntry> trusted(MinecraftServer server, GarrisonData data, UUID owner) {
        PlayerStanding standing = data.standing(owner);
        return standing.trusted().stream().map(id -> new TrustEntry(id, nameOf(server, data, id)))
                .sorted(Comparator.comparing(TrustEntry::name, String.CASE_INSENSITIVE_ORDER).thenComparing(TrustEntry::player))
                .limit(NetLimits.TRUSTED_PLAYERS).toList();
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

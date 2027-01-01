package io.github.linusx1402.garrison.command;

import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.ai.DutyState;
import io.github.linusx1402.garrison.ai.GuardDuties;
import io.github.linusx1402.garrison.ai.Rosters;
import io.github.linusx1402.garrison.model.DissolveOutcome;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.registry.ModAttachments;
import io.github.linusx1402.garrison.rules.DissolveRule;
import io.github.linusx1402.garrison.rules.SettlementCaps;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.core.GlobalPos;
import tallestegg.guardvillagers.common.entities.Guard;
import io.github.linusx1402.garrison.model.RosterEntry;
import io.github.linusx1402.garrison.settlement.Memberships;
import io.github.linusx1402.garrison.settlement.RosterLookup;
import io.github.linusx1402.garrison.model.Names;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.model.SettlementKind;
import io.github.linusx1402.garrison.model.Territory;
import io.github.linusx1402.garrison.network.OrdersSync;
import java.util.List;
import java.util.UUID;
import io.github.linusx1402.garrison.land.LandGeometry;
import net.minecraft.server.level.ServerLevel;
import io.github.linusx1402.garrison.settlement.SettlementNaming;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;

/** Board actions on the settlement itself. The caller has checked the board (reach, level, its settlement). */
public final class SettlementService {
    private static final String KEY = "message.guardvillagersgarrison.settlement.";

    private SettlementService() {}

    /** What {@link #found} did: the result, and the new settlement when it succeeded. */
    public record Founded(GuardOrders.Result result, @Nullable Settlement settlement) {}

    /** How many settlements the player owns and the limit, for the found check. */
    public static io.github.linusx1402.garrison.rules.FoundState foundState(MinecraftServer server, UUID player) {
        GarrisonData data = GarrisonData.get(server);
        return io.github.linusx1402.garrison.rules.FoundState.of(data.standing(player).commander(), data.ownedCount(player),
                io.github.linusx1402.garrison.GarrisonConfig.OWNED_SETTLEMENT_LIMIT.get());
    }

    /**
     * Founds a BOARD settlement at {@code pos} for the player in one step: rank, owned-settlement limit and name are
     * checked first, then it is registered, owned by the player and given the cleaned name as its custom name.
     * Nothing is changed when a check fails.
     */
    public static Founded found(ServerPlayer player, net.minecraft.server.level.ServerLevel level, net.minecraft.core.BlockPos pos, @Nullable String raw) {
        MinecraftServer server = player.level().getServer();
        if (!Authority.isActing(player)) return new Founded(refuse("denied"), null);
        switch (foundState(server, player.getUUID())) {
            case NO_RANK -> { return new Founded(refuse("found_no_rank"), null); }
            case LIMIT -> { return new Founded(new GuardOrders.Result(Component.translatable(KEY + "found_limit",
                    io.github.linusx1402.garrison.GarrisonConfig.OWNED_SETTLEMENT_LIMIT.get())), null); }
            case OK -> { }
        }
        String name = raw == null ? null : TerritoryService.cleanName(raw);
        if (name == null) return new Founded(refuse("bad_name"), null);
        GarrisonData data = GarrisonData.get(server);
        if (data.nameTaken(Names.key(name), null)) return new Founded(refuse("name_taken"), null);
        // Land is free only when no settlement claims the chunk and none pads it; the desk handler checks this too, this is the last guard.
        if (!data.chunkFree(level.dimension(), LandGeometry.of(pos), null)) return new Founded(refuse("land_taken"), null);
        Settlement created = io.github.linusx1402.garrison.block.GarrisonBoardBlock.found(level, pos);
        data.setAccess(created.id(), data.access(created.id()).withOwner(Optional.of(player.getUUID())));
        data.setCustomName(created.id(), name);
        SettlementNaming.refresh(server, created);
        return new Founded(GuardOrders.Result.OK, created);
    }

    /**
     * Renames the settlement: the owner, or an operator when it is unowned; the name is cleaned like a territory name and may not look like another
     * settlement's name ({@link Names#key}). A blank name drops the custom name, so the generated name shows again
     * (and, with Waystones, waystones that still carry the old name we gave get the new one).
     */
    public static GuardOrders.Result rename(ServerPlayer player, Settlement settlement, @Nullable String raw) {
        MinecraftServer server = player.level().getServer();
        GuardOrders.Result denied = checkRename(player, settlement.id());
        if (denied != null) return denied;
        GarrisonData data = GarrisonData.get(server);
        if (raw == null || raw.isBlank()) {
            data.setCustomName(settlement.id(), "");
            SettlementNaming.refresh(server, settlement);
            return GuardOrders.Result.OK;
        }
        String name = TerritoryService.cleanName(raw);
        if (name == null) return refuse("bad_name");
        if (data.nameTaken(Names.key(name), settlement.id())) return refuse("name_taken");
        data.setCustomName(settlement.id(), name);
        SettlementNaming.refresh(server, settlement);
        return GuardOrders.Result.OK;
    }

    /** Operators are players with gamemaster permission, like the /garrison settlement commands. */
    public static boolean isOperator(ServerPlayer player) {
        return player.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER);
    }

    /** Rename: the owner of an owned settlement, an operator for an unowned one. Null when allowed. */
    private static GuardOrders.Result checkRename(ServerPlayer player, UUID settlementId) {
        if (!Authority.isActing(player)) return refuse("denied");
        io.github.linusx1402.garrison.model.SettlementAccess access = GarrisonData.get(player.level().getServer()).access(settlementId);
        if (io.github.linusx1402.garrison.rules.SettlementRule.mayRename(access, player.getUUID(), isOperator(player))) return null;
        return refuse(access.owner().isPresent() ? "only_owner" : "only_operators");
    }

    /** Who may dissolve from the desk, see {@link io.github.linusx1402.garrison.rules.SettlementRule#dissolve}. Rank and room come from the server's data. */
    public static io.github.linusx1402.garrison.rules.SettlementRule.Dissolve dissolveCheck(ServerPlayer player, Settlement settlement) {
        GarrisonData data = GarrisonData.get(player.level().getServer());
        UUID id = player.getUUID();
        boolean room = data.ownedCount(id) < io.github.linusx1402.garrison.GarrisonConfig.OWNED_SETTLEMENT_LIMIT.get();
        return io.github.linusx1402.garrison.rules.SettlementRule.dissolve(settlement.kind() == io.github.linusx1402.garrison.model.SettlementKind.VILLAGE,
                data.access(settlement.id()), id, data.standing(id).commander(), room);
    }

    /**
     * What a dissolve did: the shown name it had, how many territories went, how many members went back to their
     * owners and how many became strays (loaded and unloaded members alike).
     */
    public record Dissolved(String name, int territories, int returned, int strays) {}

    /**
     * Board action: see {@link #dissolveCheck}: who may dissolve the board's own settlement. The
     * caller has checked the board; {@code id} must be that board's settlement, so a stale or foreign id changes nothing.
     * Returns the refusal, or the outcome in {@code done}.
     */
    public static GuardOrders.Result dissolve(ServerPlayer player, Settlement boardSettlement, UUID id, Consumer<Dissolved> done) {
        MinecraftServer server = player.level().getServer();
        if (!Authority.isActing(player)) return refuse("denied");
        io.github.linusx1402.garrison.rules.SettlementRule.Dissolve check = dissolveCheck(player, boardSettlement);
        if (!check.allowed()) return refuse("dissolve_" + check.name().toLowerCase(java.util.Locale.ROOT));
        if (!boardSettlement.id().equals(id) || GarrisonData.get(server).settlement(id).isEmpty()) return refuse("foreign_settlement");
        done.accept(dissolve(server, boardSettlement));
        return GuardOrders.Result.OK;
    }

    /** The board's success line: name, territories deleted, guards returned to their owners, guards that became strays. */
    public static Component doneMessage(Dissolved done) {
        return Component.translatable(KEY + "dissolve_done", done.name(), done.territories(), done.returned(), done.strays());
    }

    /**
     * The one dissolve path (board button and operator command; the callers check who may), spec Phase 3 "Dissolve".
     * Territories go through the territory removal, so every guard assigned to one goes home to the old centre and
     * tombstones keep that centre for unloaded guards. Then {@link DissolveRule} decides for every member on the
     * roster (the live duty for a loaded one): village guards become strays; owned members go back to their owners as
     * personal guards (HOME at the old centre) while the owner has free personal slots, oldest membership first; the
     * rest lose their owner and become strays (UNASSIGNED, no home, so they wander and may drift to a village).
     * Loaded guards change at once; for unloaded ones the roster changes at once (personal entry or none) and a saved
     * {@link DissolveOutcome} is applied by {@code DutyState.repair} when they load. Owners who are online get one line.
     * Then the settlement itself goes: record, name, board bindings, activity entries. Standings, trust and
     * tombstones stay. A dissolved village is marked so detection does not register it again on the next guard tick.
     * Open board screens of the settlement are closed; open guard screens get a fresh view.
     */
    public static Dissolved dissolve(MinecraftServer server, Settlement settlement) {
        GarrisonData data = GarrisonData.get(server);
        String name = data.name(settlement.id());
        ServerLevel level = server.getLevel(settlement.dimension());
        List<Territory> territories = List.copyOf(data.territoriesOf(settlement.id()));
        for (Territory t : territories) TerritoryService.remove(server, level, settlement, t.id());

        GlobalPos centre = GlobalPos.of(settlement.dimension(), settlement.center());
        long now = Rosters.now(server);
        List<DissolveRule.Member> members = new ArrayList<>();
        Map<UUID, RosterEntry> entries = new LinkedHashMap<>();
        Map<UUID, Guard> live = new LinkedHashMap<>();
        Map<UUID, Integer> personalNow = new HashMap<>();
        for (RosterEntry entry : List.copyOf(data.members(settlement.id()))) {
            Optional<Guard> loaded = RosterLookup.loaded(server, entry);
            Optional<UUID> owner;
            long since;
            if (loaded.isPresent()) {
                GuardDuty duty = loaded.get().getData(ModAttachments.GUARD_DUTY);
                // The roster may lag behind the live duty: a guard that is no member here any more is not touched.
                if (!Memberships.isMemberOf(duty, settlement.id())) continue;
                owner = duty.owner();
                since = duty.membership().memberSince();
                live.put(entry.guard(), loaded.get());
            } else {
                owner = entry.owner();
                since = entry.memberSince();
            }
            entries.put(entry.guard(), entry);
            members.add(new DissolveRule.Member(entry.guard(), owner, since));
            owner.ifPresent(o -> personalNow.computeIfAbsent(o, k -> data.personalGuards(k).size()));
        }
        Map<UUID, DissolveRule.Outcome> outcomes = DissolveRule.decide(members, personalNow, SettlementCaps.personalCap());

        int returned = 0;
        int strays = 0;
        Map<UUID, int[]> perOwner = new LinkedHashMap<>();
        for (DissolveRule.Member m : members) {
            DissolveRule.Outcome outcome = outcomes.get(m.guard());
            Guard guard = live.get(m.guard());
            if (guard != null) {
                applyLive(guard, outcome, centre);
            } else {
                RosterEntry entry = entries.get(m.guard());
                if (outcome == DissolveRule.Outcome.PERSONAL) {
                    data.putRoster(new RosterEntry(entry.guard(), entry.name(), entry.owner(), Optional.empty(), GuardRole.HOME,
                            Optional.empty(), entry.lastPos(), entry.lastSeen(), 0L, entry.stuck(), entry.following(), entry.origin(),
                            Optional.empty(), Optional.empty(), Optional.of(centre), entry.mounted()));
                } else {
                    data.removeRoster(entry.guard());
                }
                data.putDissolveOutcome(new DissolveOutcome(entry.guard(), outcome, settlement.id(), centre, now));
            }
            if (outcome == DissolveRule.Outcome.PERSONAL) returned++;
            else strays++;
            m.owner().ifPresent(o -> perOwner.computeIfAbsent(o, k -> new int[2])[outcome == DissolveRule.Outcome.PERSONAL ? 0 : 1]++);
        }

        if (settlement.kind() == SettlementKind.VILLAGE) data.markDissolved(settlement.dimension(), settlement.center());
        OrdersSync.closeBoards(server, settlement.id(), Component.translatable(KEY + "dissolved", name));
        data.removeSettlement(settlement.id());
        perOwner.forEach((owner, counts) -> {
            ServerPlayer player = server.getPlayerList().getPlayer(owner);
            if (player != null) player.sendSystemMessage(Component.translatable(KEY + "dissolve_owner", name, counts[0], counts[1]));
        });
        OrdersSync.pushAllGuardViews(server);
        OrdersSync.refreshAll(server);
        return new Dissolved(name, territories.size(), returned, strays);
    }

    /**
     * Applies a dissolve outcome to a loaded guard (the dissolve itself, and {@code DutyState.repair} through
     * {@link #outcomeDuty}). A stray also stops following and the base-mod patrol.
     */
    public static void applyLive(Guard guard, DissolveRule.Outcome outcome, GlobalPos centre) {
        if (outcome == DissolveRule.Outcome.STRAY) {
            guard.setFollowing(false);
            guard.setPatrolling(false);
        }
        DutyState.of(guard).orderGiven();
        GuardDuties.set(guard, outcomeDuty(guard.getData(ModAttachments.GUARD_DUTY), outcome, centre));
    }

    /**
     * The duty after a dissolve outcome. PERSONAL: leaves the settlement, keeps its owner and leader, HOME at the old
     * centre, no territory, post or route. STRAY: no owner, leader, role, home, territory, post, route or membership
     * (UNASSIGNED); the origin is kept (recruit costs count owned guards only).
     */
    public static GuardDuty outcomeDuty(GuardDuty duty, DissolveRule.Outcome outcome, @Nullable GlobalPos centre) {
        return switch (outcome) {
            case PERSONAL -> Memberships.left(duty).withRole(GuardRole.HOME).withHome(Optional.of(centre))
                    .withTerritoryId(Optional.empty()).withPostId(Optional.empty()).withRouteId(Optional.empty());
            case STRAY -> GuardDuty.UNASSIGNED.withMembership(duty.membership().left());
        };
    }

    private static GuardOrders.Result refuse(String key) {
        return new GuardOrders.Result(Component.translatable(KEY + key));
    }
}

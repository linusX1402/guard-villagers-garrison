package io.github.linusx1402.garrison.network;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.ai.DutyState;
import io.github.linusx1402.garrison.ai.FollowStates;
import io.github.linusx1402.garrison.block.GarrisonBoardBlock;
import io.github.linusx1402.garrison.command.Authority;
import io.github.linusx1402.garrison.command.Homes;
import io.github.linusx1402.garrison.reputation.ReputationService;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.Camp;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.GuardKind;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.Post;
import io.github.linusx1402.garrison.model.RosterEntry;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.registry.ModAttachments;
import io.github.linusx1402.garrison.rules.CommandPolicy;
import io.github.linusx1402.garrison.rules.MoveRules;
import io.github.linusx1402.garrison.rules.SettlementCaps;
import io.github.linusx1402.garrison.settlement.Caps;
import io.github.linusx1402.garrison.settlement.Memberships;
import io.github.linusx1402.garrison.settlement.RosterLookup;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Builds the {@link PersonalView} (M4-S4). It is kept out of {@link SnapshotFactory} on purpose. Only the viewer's own
 * roster goes in, from saved data plus guards that are already loaded: no chunk is loaded, and no entity is looked up for a
 * guard whose chunk is not loaded.
 */
public final class PersonalSnapshots {
    private PersonalSnapshots() {}

    public static PersonalView of(ServerPlayer player) {
        MinecraftServer server = player.level().getServer();
        GarrisonData data = GarrisonData.get(server);
        UUID owner = player.getUUID();
        GlobalPos here = GlobalPos.of(player.level().dimension(), player.blockPosition());
        int personalCap = SettlementCaps.personalCap();
        int personalSlots = Caps.personal(data, owner);

        List<RosterEntry> personal = data.personalGuards(owner);
        List<RosterEntry> members = data.ownedGuards(owner).stream().filter(e -> e.kind() == GuardKind.SETTLEMENT_OWNED).toList();

        Optional<Camp> camp = data.camp(owner);
        List<PersonalRow> personalRows = rows(server, data, player, here, personal, camp, personalSlots, personalCap, NetLimits.PERSONAL_ROWS);
        List<PersonalRow> memberRows = rows(server, data, player, here, members, camp, personalSlots, personalCap, Integer.MAX_VALUE);
        Optional<CampSummary> summary = camp.map(c -> CampSummary.of(c, GarrisonConfig.CAMP_MAX_RADIUS.get(), GarrisonConfig.CAMP_MAX_POSTS.get()));
        return new PersonalView(personalRows, memberRows, summary, nearBoard(player, data), here, Authority.hasRank(server, owner),
                personalCap, personal.size(), members.size(), ReputationService.progress(player),
                SnapshotFactory.trusted(server, data, owner), io.github.linusx1402.garrison.command.TrustService.addable(player),
                PersonalRows.tally(memberRows));
    }

    private static List<PersonalRow> rows(MinecraftServer server, GarrisonData data, ServerPlayer player, GlobalPos here,
                                          List<RosterEntry> entries, Optional<Camp> camp, int personalSlots, int personalCap, int limit) {
        List<PersonalRow> out = new ArrayList<>(Math.min(entries.size(), limit));
        for (RosterEntry e : List.copyOf(entries)) out.add(row(server, data, player, here, e, camp, personalSlots, personalCap));
        out.sort(PersonalRows.ORDER);
        return out.size() > limit ? new ArrayList<>(out.subList(0, limit)) : out;
    }

    static PersonalRow row(MinecraftServer server, GarrisonData data, ServerPlayer player, GlobalPos here, RosterEntry e,
                           Optional<Camp> camp, int personalSlots, int personalCap) {
        Optional<Guard> live = RosterLookup.loaded(server, e);
        if (live.isEmpty()) {
            String place = PlaceNames.of(data, camp, e);
            String settlement = e.settlement().filter(id -> data.settlement(id).isPresent()).map(data::name).orElse("");
            return new PersonalRow(e.guard(), -1, e.name(), e.kind(), e.role(), place, e.lastPos(), false,
                    distance(here, e.lastPos()), e.stuck(), FollowState.NONE, e.following(), false, false, settlement, false,
                    GuardAssignment.of(e.post(), e.route(), data.guardNumber(e.guard()), e.home(), place, e.role(), Homes.centre(data, e.settlement())), e.mounted(), Optional.empty(), "", false,
                    io.github.linusx1402.garrison.naming.GuardGender.NEUTRAL, e.settlement().filter(id -> data.settlement(id).isPresent()));
        }
        Guard g = live.get();
        GuardDuty duty = g.getData(ModAttachments.GUARD_DUTY);
        GuardKind kind = Authority.kindOf(data, duty);
        int orders = Authority.allowed(player, g);
        GlobalPos at = GlobalPos.of(g.level().dimension(), g.blockPosition());
        String settlement = Memberships.settlementOf(data, duty).map(s -> data.name(s.id())).orElse("");
        boolean moveOut = kind == GuardKind.SETTLEMENT_OWNED && MoveRules.moveOut(personalSlots, personalCap) == MoveRules.Reason.OK;
        Optional<Guard> partner = io.github.linusx1402.garrison.ai.Seats.pairOf(g);
        // A pair acts as one (the driver holds the duty): the back rider shows what the driver does, its name, health and rights stay its own.
        Guard driver = partner.isPresent() ? io.github.linusx1402.garrison.ai.Seats.driverOf(g) : g;
        GuardDuty shown = driver.getData(ModAttachments.GUARD_DUTY);
        String place = PlaceNames.of(data, camp, shown);
        return new PersonalRow(g.getUUID(), g.getId(), g.hasCustomName() ? g.getCustomName().getString() : "", kind, shown.role(), place,
                at, true, distance(here, at), DutyState.of(g).isStuck(), FollowStates.of(g, player), driver.isFollowing(),
                (orders & CommandPolicy.SIMPLE_ORDERS) != 0, (orders & CommandPolicy.FULL_ORDERS) != 0, settlement, moveOut,
                GuardAssignment.of(shown.postId(), shown.routeId(), data.guardNumber(g.getUUID()), shown.home(), place, shown.role(), Homes.centre(data, duty.membership().settlement())),
                io.github.linusx1402.garrison.ai.Seats.ridesLinkedMount(g), partner.map(Guard::getUUID),
                partner.map(o -> o.hasCustomName() ? o.getCustomName().getString() : "").orElse(""),
                partner.isPresent() && (Authority.allowed(player, partner.get()) & CommandPolicy.FULL_ORDERS) != 0,
                io.github.linusx1402.garrison.naming.GuardGenders.of(g), Memberships.settlementOf(data, duty).map(Settlement::id),
                RideInfo.of(g), Optional.of(GuardEquipment.of(g)), Optional.of(GuardVitals.of(g)));
    }

    /** Horizontal blocks when both are in the same dimension, else -1. */
    static int distance(GlobalPos from, GlobalPos to) {
        if (!from.dimension().equals(to.dimension())) return -1;
        return PersonalRows.horizontal(from.pos().getX() - to.pos().getX(), from.pos().getZ() - to.pos().getZ());
    }

    /**
     * The nearest bound Scribe's Desk within {@link NetLimits#BOARD_REACH} of the player in the player's level. Only loaded
     * blocks are read (the player stands there, so they are), and {@link BoardAccess} reads without founding anything.
     */
    static Optional<PersonalView.NearBoard> nearBoard(ServerPlayer player, GarrisonData data) {
        if (!(player.level() instanceof ServerLevel level)) return Optional.empty();
        int reach = (int) Math.ceil(NetLimits.BOARD_REACH);
        BlockPos centre = player.blockPosition();
        List<BlockPos> boards = new ArrayList<>();
        for (BlockPos p : BlockPos.betweenClosed(centre.offset(-reach, -reach, -reach), centre.offset(reach, reach, reach))) {
            if (!level.isLoaded(p) || !(level.getBlockState(p).getBlock() instanceof GarrisonBoardBlock)) continue;
            if (player.distanceToSqr(Vec3.atCenterOf(p)) <= NetLimits.BOARD_REACH * NetLimits.BOARD_REACH) boards.add(p.immutable());
        }
        boards.sort(Comparator.comparingDouble(p -> player.distanceToSqr(Vec3.atCenterOf(p))));
        for (BlockPos pos : boards) {
            BoardAccess access = BoardAccess.resolve(player, pos, false);
            if (access.refusal() != null || access.settlement() == null) continue;
            Settlement s = access.settlement();
            return Optional.of(new PersonalView.NearBoard(pos, data.name(s.id()), Caps.members(data, s), SettlementCaps.capFor(data, s)));
        }
        return Optional.empty();
    }
}

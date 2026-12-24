package io.github.linusx1402.garrison.gametest;

import static io.github.linusx1402.garrison.gametest.M3aArena.duty;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.block.GarrisonBoardBlock;
import io.github.linusx1402.garrison.command.GuardOrders;
import io.github.linusx1402.garrison.command.SettlementService;
import io.github.linusx1402.garrison.command.TerritoryService;
import io.github.linusx1402.garrison.command.TrustService;
import io.github.linusx1402.garrison.model.AreaEntry;
import io.github.linusx1402.garrison.model.CircleArea;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.GuardKind;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.Membership;
import io.github.linusx1402.garrison.model.RosterEntry;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.model.SettlementKind;
import io.github.linusx1402.garrison.model.Territory;
import io.github.linusx1402.garrison.network.BoardSnapshot;
import io.github.linusx1402.garrison.network.GuardAction;
import io.github.linusx1402.garrison.network.GuardActionPayload;
import io.github.linusx1402.garrison.network.GuardEntry;
import io.github.linusx1402.garrison.network.NetLimits;
import io.github.linusx1402.garrison.network.OrdersAction;
import io.github.linusx1402.garrison.network.OrdersActionPayload;
import io.github.linusx1402.garrison.network.RosterRow;
import io.github.linusx1402.garrison.network.ServerHandlers;
import io.github.linusx1402.garrison.network.SnapshotFactory;
import io.github.linusx1402.garrison.registry.ModBlocks;
import io.github.linusx1402.garrison.registry.ModDataComponents;
import io.github.linusx1402.garrison.registry.ModItems;
import io.github.linusx1402.garrison.settlement.SettlementDetector;
import io.github.linusx1402.garrison.worldgen.GuardSpawns;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.PoiTypeTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.GuardEntityType;
import tallestegg.guardvillagers.common.entities.Guard;

/** Phase 3 "Model" (M3a-S3): explicit membership, worldgen members, assigning joins, roster lookups instead of positions. */
// Dedicated-server dist only: the integrated server of runClient would otherwise sync these tests to the client and fail the join.
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class MembershipGameTests {
    private static final int Z = -104_000;

    private MembershipGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        M3aArena.register(event, "membership_worldgen_joins_village", 300, -90_000, Z, MembershipGameTests::worldgenJoinsVillage);
        M3aArena.register(event, "membership_worldgen_without_village_pending", 300, -92_000, Z, MembershipGameTests::worldgenWithoutVillage);
        M3aArena.register(event, "membership_stray_adopts_nothing", 900, -94_000, Z, MembershipGameTests::strayAdoptsNothing);
        M3aArena.register(event, "membership_not_by_position", 300, -96_000, Z, MembershipGameTests::notByPosition);
        M3aArena.register(event, "membership_board_assign_needs_move_in", 300, -98_000, Z, MembershipGameTests::boardAssignJoins);
        M3aArena.register(event, "membership_scroll_assign_members_only", 300, -100_000, Z, MembershipGameTests::scrollAssignJoins);
        M3aArena.register(event, "membership_territory_delete_far_member", 300, -102_000, Z, MembershipGameTests::deleteFindsFarMember);
        M3aArena.register(event, "membership_trust_far_follower", 300, -104_000, Z, MembershipGameTests::trustFindsFarFollower);
        M3aArena.register(event, "membership_dissolve_members_leave", 300, -106_000, Z, MembershipGameTests::dissolveMembersLeave);
        M3aArena.register(event, "membership_board_lists_unloaded", 300, -110_000, Z, MembershipGameTests::boardListsUnloaded);
        M3aArena.register(event, "membership_board_unloaded_cap", 300, -112_000, Z, MembershipGameTests::boardUnloadedCap);
        M3aArena.register(event, "membership_release_without_origin_strays", 300, -108_000, Z, MembershipGameTests::releaseWithoutOrigin);
    }

    // ---- helpers --------------------------------------------------------------------------------------------

    private static Settlement settlement(M3aArena a, SettlementKind kind, BlockPos centre) {
        Settlement s = a.data().registerSettlement(kind, a.level.dimension(), centre, 1);
        a.onRelease(() -> a.data().removeSettlement(s.id()));
        return s;
    }

    private static GuardDuty memberOf(Settlement s) {
        return GuardDuty.UNASSIGNED.withMembership(Membership.NONE.joined(s.id(), 1L));
    }

    private static boolean isMember(Guard guard, Settlement s) {
        return duty(guard).membership().settlement().equals(Optional.of(s.id()));
    }

    private static boolean listed(List<RosterEntry> entries, Guard guard) {
        return entries.stream().anyMatch(e -> e.guard().equals(guard.getUUID()));
    }

    private static boolean listed(BoardSnapshot snapshot, Guard guard) {
        return snapshot.guards().stream().map(GuardEntry::entityId).anyMatch(id -> id == guard.getId());
    }

    private static Territory territoryWithArea(M3aArena a, Settlement s, UUID owner) {
        Territory t = Territory.create(UUID.randomUUID(), "Gate", s.id(), owner).withAreas(List.of(new AreaEntry(UUID.randomUUID(),
                CircleArea.of(s.center().getX(), s.center().getZ(), 5, s.center().getY() - 2, s.center().getY() + 8))));
        a.data().putTerritory(t);
        return t;
    }

    private static GlobalPos centre(Settlement s) {
        return GlobalPos.of(s.dimension(), s.center());
    }

    /** A bell whose point of interest is taken: the detector finds a village centred on it. */
    private static BlockPos bellVillage(M3aArena a, BlockPos bell) {
        a.level.setBlockAndUpdate(bell, Blocks.BELL.defaultBlockState());
        SettlementDetector.clearNoVillageCache();
        a.check(a.level.getPoiManager().take(type -> type.is(PoiTypeTags.VILLAGE), (type, p) -> p.equals(bell), bell, 1).isPresent(),
                "point of interest at " + bell + " can be taken");
        a.onRelease(() -> {
            a.level.removeBlock(bell, false);
            a.data().settlementAt(a.level.dimension(), bell).filter(s -> s.center().equals(bell))
                    .ifPresent(s -> a.data().removeSettlement(s.id()));
        });
        return bell;
    }

    // ---- worldgen ---------------------------------------------------------------------------------------------

    /** A worldgen guard is pending until its first tick, then a member of the detected village with a home at its centre. */
    private static void worldgenJoinsVillage(M3aArena a) {
        BlockPos bell = bellVillage(a, a.ground(10, 0));
        Guard guard = GuardSpawns.spawn(a.level, a.ground(0, 2), RandomSource.create(7), false);
        a.check(guard != null, "spawned");
        a.track(guard);
        a.check(duty(guard).membership().pendingVillage() || duty(guard).membership().isMember(),
                "pending before its first tick (or already resolved): " + duty(guard));
        a.later(5, () -> {
            Settlement village = a.data().settlementAt(a.level.dimension(), bell).orElseThrow(() -> new AssertionError("village registered"));
            a.check(village.kind() == SettlementKind.VILLAGE && village.center().equals(bell), "the village at the bell: " + village);
            GuardDuty d = duty(guard);
            a.check(isMember(guard, village) && !d.membership().pendingVillage(), "a member of the village: " + d);
            a.check(d.commander().isEmpty() && GuardKind.of(d) == GuardKind.VILLAGE, "with no owner: " + d);
            a.check(d.role() == GuardRole.HOME && d.home().equals(Optional.of(centre(village))), "home at the centre: " + d);
            a.check(listed(a.data().members(village.id()), guard), "on the village roster: " + a.data().members(village.id()));
            a.finish();
        });
    }

    /** With no village around, a worldgen guard stays pending and is a stray meanwhile. */
    private static void worldgenWithoutVillage(M3aArena a) {
        SettlementDetector.clearNoVillageCache();
        Guard guard = GuardSpawns.spawn(a.level, a.ground(0, 0), RandomSource.create(9), true);
        a.check(guard != null, "spawned");
        a.track(guard);
        a.later(5, () -> {
            GuardDuty d = duty(guard);
            a.check(d.membership().pendingVillage() && !d.membership().isMember(), "still pending: " + d);
            a.check(GuardKind.of(d) == GuardKind.STRAY && d.role() == GuardRole.UNASSIGNED && d.home().isEmpty(), "a stray meanwhile: " + d);
            a.check(a.data().rosterEntry(guard.getUUID()).isEmpty(), "on no roster");
            a.finish();
        });
    }

    /** A default guard standing in a village is a stray: no home, no membership, even after the 600-tick search. */
    private static void strayAdoptsNothing(M3aArena a) {
        Settlement village = settlement(a, SettlementKind.VILLAGE, a.ground(0, 0));
        Guard guard = a.guard(a.ground(2, 2), GuardDuty.UNASSIGNED, true);
        a.later(700, () -> {
            GuardDuty d = duty(guard);
            a.check(d.role() == GuardRole.UNASSIGNED && d.home().isEmpty(), "no home: " + d);
            a.check(!d.membership().isMember() && !isMember(guard, village), "no membership: " + d);
            a.check(a.data().rosterEntry(guard.getUUID()).isEmpty(), "on no roster");
            a.finish();
        });
    }

    // ---- listing ----------------------------------------------------------------------------------------------

    /** A member in another settlement is still listed on its own board, not there; a non-member only as an own nearby guard. */
    private static void notByPosition(M3aArena a) {
        BlockPos far = a.ground(300, 0);
        a.forceThen(far, () -> {
            Settlement home = settlement(a, SettlementKind.BOARD, a.ground(0, 0));
            Settlement other = settlement(a, SettlementKind.BOARD, a.ground(300, 0));
            ServerPlayer viewer = a.player(a.ground(300, 2), true);
            ServerPlayer stranger = a.player(a.ground(300, 2), true);
            Guard member = a.guard(a.ground(302, 4), memberOf(home), true);
            Guard own = a.guard(a.ground(301, 6), GuardDuty.UNASSIGNED.withCommander(Optional.of(viewer.getUUID())), true);
            a.check(a.data().settlementAt(a.level.dimension(), member.blockPosition()).map(Settlement::id).equals(Optional.of(other.id())),
                    "the member stands in the other settlement");

            BoardSnapshot homeBoard = SnapshotFactory.board(viewer, a.level, home);
            BoardSnapshot otherBoard = SnapshotFactory.board(viewer, a.level, other);
            a.check(listed(homeBoard, member), "the member is listed on its own board, wherever it stands");
            a.check(!listed(otherBoard, member), "and not on the board of the settlement it stands in");
            a.check(SnapshotFactory.listedOnBoard(viewer, home, member) && !SnapshotFactory.listedOnBoard(viewer, other, member),
                    "the board actions follow the same rule");

            a.check(listed(otherBoard, own) && SnapshotFactory.listedOnBoard(viewer, other, own), "an own nearby non-member is listed for its owner");
            a.check(!listed(SnapshotFactory.board(stranger, a.level, other), own) && !SnapshotFactory.listedOnBoard(stranger, other, own),
                    "but not for anyone else: standing there makes it no member");
            a.finish();
        });
    }

    // ---- assigning --------------------------------------------------------------------------------------------

    /**
     * M3b-S3: assigning no longer joins. A personal guard assigned through S's board is refused ({@code order.not_member})
     * and changes nothing; once its owner moves it in at the board it is an owned member of S and is assigned. A member of S
     * is refused for T.
     */
    private static void boardAssignJoins(M3aArena a) {
        BlockPos boardPos = a.ground(0, 0);
        a.level.setBlock(boardPos, ModBlocks.GARRISON_BOARD.get().defaultBlockState(), 3);
        a.onRelease(() -> a.level.removeBlock(boardPos, false));
        Settlement s = GarrisonBoardBlock.resolveSettlement(a.level, boardPos);
        a.onRelease(() -> a.data().removeSettlement(s.id()));
        Settlement t = settlement(a, SettlementKind.BOARD, a.ground(150, 0));
        ServerPlayer player = a.player(a.ground(1, 1), true);
        Territory gate = territoryWithArea(a, s, player.getUUID());
        Territory wall = territoryWithArea(a, t, player.getUUID());

        Guard personal = a.guard(a.ground(3, 2), GuardDuty.UNASSIGNED.withCommander(Optional.of(player.getUUID())), true);
        GuardDuty unassigned = duty(personal);
        ServerHandlers.onGuardAction(player, new GuardActionPayload(personal.getId(), Optional.of(boardPos),
                new GuardAction.Assign(gate.id(), GuardRole.AREA, Optional.empty(), Optional.empty())));
        a.check(duty(personal).equals(unassigned), "a personal guard assigned through the board changes nothing: " + duty(personal));
        GuardOrders.Result notMember = GuardOrders.assign(player, personal, gate.id(), GuardRole.AREA, Optional.empty());
        a.check(!notMember.success() && notMember.refusal().getContents() instanceof TranslatableContents nm
                && nm.getKey().equals("message.guardvillagersgarrison.order.not_member"), "refused: not a member: " + notMember.refusal());

        ServerHandlers.onBoardAction(player, new io.github.linusx1402.garrison.network.BoardActionPayload(boardPos,
                new io.github.linusx1402.garrison.network.BoardAction.MoveIn(personal.getId())));
        ServerHandlers.onGuardAction(player, new GuardActionPayload(personal.getId(), Optional.of(boardPos),
                new GuardAction.Assign(gate.id(), GuardRole.AREA, Optional.empty(), Optional.empty())));
        GuardDuty d = duty(personal);
        a.check(d.role() == GuardRole.AREA && isMember(personal, s) && GuardKind.of(d) == GuardKind.SETTLEMENT_OWNED
                && d.commander().equals(Optional.of(player.getUUID())), "moved in, then assigned through the board: an owned member of S: " + d);
        RosterEntry entry = a.data().members(s.id()).stream().filter(e -> e.guard().equals(personal.getUUID())).findFirst()
                .orElseThrow(() -> new AssertionError("on S's roster"));
        a.check(entry.owner().equals(Optional.of(player.getUUID())) && a.data().personalGuards(player.getUUID()).isEmpty(),
                "the roster shows the owner and no personal guard any more: " + entry);

        GuardDuty before = duty(personal);
        GuardOrders.Result refused = GuardOrders.assign(player, personal, wall.id(), GuardRole.AREA, Optional.empty());
        a.check(!refused.success() && refused.refusal().getContents() instanceof TranslatableContents tc
                && tc.getKey().equals("message.guardvillagersgarrison.order.other_settlement"), "a member of S is refused for T: " + refused.refusal());
        a.check(duty(personal).equals(before), "and nothing changes: " + duty(personal));
        a.finish();
    }

    /**
     * M3b-S3: by scroll, a personal guard standing in S is not assigned (it is no member); an owned member of S is assigned
     * to S's territory even while it stands outside S (membership, not position, decides).
     */
    private static void scrollAssignJoins(M3aArena a) {
        BlockPos far = a.ground(300, 0);
        a.forceThen(far, () -> {
            Settlement s = settlement(a, SettlementKind.BOARD, a.ground(0, 0));
            ServerPlayer player = a.player(a.ground(1, 1), true);
            Territory gate = territoryWithArea(a, s, player.getUUID());
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.ORDERS_SCROLL.get()));
            player.getMainHandItem().set(ModDataComponents.ACTIVE_TERRITORY.get(), gate.id());

            Guard inside = a.guard(a.ground(3, 2), GuardDuty.UNASSIGNED.withCommander(Optional.of(player.getUUID())), true);
            ServerHandlers.onOrdersAction(player, new OrdersActionPayload(gate.id(), new OrdersAction.AssignArea(inside.getUUID())));
            a.check(duty(inside).equals(GuardDuty.UNASSIGNED.withCommander(Optional.of(player.getUUID()))) && !isMember(inside, s),
                    "a personal guard standing in S is not assigned and joins nothing: " + duty(inside));
            a.check(!listed(a.data().members(s.id()), inside), "not on S's roster");

            Guard outside = a.guard(a.ground(302, 2), memberOf(s).withCommander(Optional.of(player.getUUID())), true);
            player.setPos(outside.getX() + 2, outside.getY(), outside.getZ());
            a.check(a.data().settlementAt(a.level.dimension(), outside.blockPosition()).isEmpty(), "it stands in no settlement");
            ServerHandlers.onOrdersAction(player, new OrdersActionPayload(gate.id(), new OrdersAction.AssignArea(outside.getUUID())));
            a.check(duty(outside).role() == GuardRole.AREA && duty(outside).territoryId().equals(Optional.of(gate.id())),
                    "an owned member of S outside S is assigned to S's territory: " + duty(outside));
            a.finish();
        });
    }

    // ---- roster lookups ---------------------------------------------------------------------------------------

    /** Deleting a territory finds a loaded member 300 blocks away (outside the old box) through the roster. */
    private static void deleteFindsFarMember(M3aArena a) {
        BlockPos far = a.ground(300, 0);
        a.forceThen(far, () -> {
            Settlement s = settlement(a, SettlementKind.BOARD, a.ground(0, 0));
            Territory gate = territoryWithArea(a, s, UUID.randomUUID());
            Guard member = a.guard(a.ground(300, 2), memberOf(s).withRole(GuardRole.AREA).withTerritoryId(Optional.of(gate.id())), true);
            a.later(2, () -> {
                a.check(listed(a.data().members(s.id()), member), "the far member is on the roster");
                a.check(TerritoryService.adminDelete(a.level.getServer(), gate.id()), "deleted");
                GuardDuty d = duty(member);
                a.check(d.role() == GuardRole.HOME && d.home().equals(Optional.of(centre(s))) && d.territoryId().isEmpty(),
                        "sent home at once, found through the roster: " + d);
                a.finish();
            });
        });
    }

    /** Trust removal ends the follow of a far loaded guard of the sender at once, found through the roster. */
    private static void trustFindsFarFollower(M3aArena a) {
        BlockPos far = a.ground(300, 0);
        a.forceThen(far, () -> {
            ServerPlayer sender = a.player(a.ground(0, 0), true);
            ServerPlayer leader = a.player(a.ground(300, 2), true);
            a.data().updateStanding(sender.getUUID(), st -> st.withTrusted(leader.getUUID(), true));
            Guard follower = a.guard(a.ground(301, 4), GuardDuty.UNASSIGNED.withCommander(Optional.of(sender.getUUID()))
                    .withRole(GuardRole.HOME).withHome(Optional.of(GlobalPos.of(a.level.dimension(), a.ground(0, 0))))
                    .withLeader(Optional.of(leader.getUUID())), true);
            follower.setFollowing(true);
            a.check(listed(a.data().ownedGuards(sender.getUUID()), follower), "the follower is on the sender's roster");
            a.check(TrustService.remove(sender, leader.getUUID()).success(), "trust removed");
            a.check(!follower.isFollowing() && duty(follower).leader().isEmpty(), "the far follow ends at once: " + duty(follower));
            a.finish();
        });
    }

    // ---- dissolve and release ---------------------------------------------------------------------------------

    /**
     * Loaded members leave: owned ones become personal, unowned ones strays. A member unloaded during the dissolve (removed
     * with UNLOADED_TO_CHUNK, then a fresh guard entity with the same saved duty) leaves on its first tick.
     */
    private static void dissolveMembersLeave(M3aArena a) {
        Settlement s = settlement(a, SettlementKind.BOARD, a.ground(0, 0));
        UUID owner = UUID.randomUUID();
        GlobalPos home = centre(s);
        Guard owned = a.guard(a.ground(2, 2), memberOf(s).withCommander(Optional.of(owner)).withRole(GuardRole.HOME).withHome(Optional.of(home)), true);
        Guard village = a.guard(a.ground(4, 2), memberOf(s).withRole(GuardRole.HOME).withHome(Optional.of(home)), true);
        Guard unloaded = a.guard(a.ground(6, 2), memberOf(s).withRole(GuardRole.HOME).withHome(Optional.of(home)), true);
        a.later(2, () -> {
            a.check(a.data().members(s.id()).size() == 3, "three members on the roster: " + a.data().members(s.id()));
            GuardDuty saved = duty(unloaded);
            unloaded.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
            SettlementService.dissolve(a.level.getServer(), s);
            a.check(GuardKind.of(duty(owned)) == GuardKind.PERSONAL && listed(a.data().personalGuards(owner), owned),
                    "the owned member is a personal guard of its owner: " + duty(owned));
            a.check(GuardKind.of(duty(village)) == GuardKind.STRAY && a.data().rosterEntry(village.getUUID()).isEmpty(),
                    "the unowned member is a stray, off the roster: " + duty(village));
            a.check(a.data().members(s.id()).isEmpty(), "nobody is a member any more");
            a.check(a.data().rosterEntry(unloaded.getUUID()).isEmpty(), "the unloaded unowned member left the roster with the settlement");

            Guard back = GuardEntityType.GUARD.get().create(a.level, EntitySpawnReason.LOAD);
            back.setPos(unloaded.getX(), unloaded.getY(), unloaded.getZ());
            back.setNoAi(true);
            back.setData(io.github.linusx1402.garrison.registry.ModAttachments.GUARD_DUTY, saved);
            a.level.addFreshEntity(back);
            a.track(back);
            a.check(duty(back).membership().isMember(), "it loads with the old membership");
            a.later(3, () -> {
                a.check(!duty(back).membership().isMember() && GuardKind.of(duty(back)) == GuardKind.STRAY,
                        "and leaves on its first tick: " + duty(back));
                a.finish();
            });
        });
    }

    /**
     * Release clears owner and duty. Guards without an origin (never recruited from a settlement) become strays, an owned
     * member too: it leaves its settlement (M3b-S2; before, release kept the membership).
     */
    private static void releaseWithoutOrigin(M3aArena a) {
        Settlement s = settlement(a, SettlementKind.BOARD, a.ground(0, 0));
        ServerPlayer player = a.player(a.ground(1, 1), true);
        Guard member = a.guard(a.ground(3, 2), memberOf(s).withCommander(Optional.of(player.getUUID())).withRole(GuardRole.STAY)
                .withHome(Optional.of(GlobalPos.of(a.level.dimension(), a.ground(3, 2)))), true);
        Guard personal = a.guard(a.ground(5, 2), GuardDuty.UNASSIGNED.withCommander(Optional.of(player.getUUID())).withRole(GuardRole.STAY)
                .withHome(Optional.of(GlobalPos.of(a.level.dimension(), a.ground(5, 2)))), true);
        a.check(GuardOrders.release(player, member).success() && GuardOrders.release(player, personal).success(), "released");
        GuardDuty m = duty(member);
        a.check(m.commander().isEmpty() && m.leader().isEmpty() && !m.membership().isMember() && GuardKind.of(m) == GuardKind.STRAY,
                "the owned member without an origin is a stray now: " + m);
        a.check(GuardKind.of(duty(personal)) == GuardKind.STRAY, "the personal guard is a stray: " + duty(personal));
        a.check(a.data().members(s.id()).isEmpty() && a.data().rosterEntry(member.getUUID()).isEmpty()
                && a.data().rosterEntry(personal.getUUID()).isEmpty(), "the roster follows: both off it");
        a.later(3, () -> {
            a.check(duty(member).role() == GuardRole.UNASSIGNED && duty(member).home().isEmpty(), "the stray adopts nothing: " + duty(member));
            a.check(duty(personal).role() == GuardRole.UNASSIGNED && duty(personal).home().isEmpty(), "the stray adopts nothing: " + duty(personal));
            a.finish();
        });
    }

    // ---- unloaded members on the board (M3a-S4) ----------------------------------------------------------------

    private static GuardRow kinds(BoardSnapshot snapshot, Guard guard) {
        return snapshot.guards().stream().filter(g -> g.entityId() == guard.getId()).findFirst()
                .map(g -> new GuardRow(g.status().kind(), g.commanderName())).orElse(null);
    }

    private record GuardRow(GuardKind kind, String owner) {}

    /** Loaded members are listed with their kind; an unloaded member is a roster row with its last position and owner. */
    private static void boardListsUnloaded(M3aArena a) {
        Settlement s = settlement(a, SettlementKind.BOARD, a.ground(0, 0));
        Settlement t = settlement(a, SettlementKind.BOARD, a.ground(150, 0));
        ServerPlayer viewer = a.player(a.ground(1, 1), true);
        UUID absent = UUID.randomUUID();
        a.data().updateStanding(absent, st -> st.withLastKnownName("Weißenfels-Jürgen"));
        GlobalPos home = centre(s);

        Guard village = a.guard(a.ground(2, 2), memberOf(s).withRole(GuardRole.HOME).withHome(Optional.of(home)), true);
        Guard owned = a.guard(a.ground(4, 2), memberOf(s).withCommander(Optional.of(viewer.getUUID())).withRole(GuardRole.HOME).withHome(Optional.of(home)), true);
        Guard personal = a.guard(a.ground(6, 2), GuardDuty.UNASSIGNED.withCommander(Optional.of(viewer.getUUID())), true);
        Guard foreign = a.guard(a.ground(8, 2), memberOf(t).withRole(GuardRole.HOME), true);
        Guard gone = a.guard(a.ground(10, 2), memberOf(s).withCommander(Optional.of(absent)).withRole(GuardRole.HOME).withHome(Optional.of(home)), true);
        Guard goneVillage = a.guard(a.ground(12, 2), memberOf(s).withRole(GuardRole.HOME).withHome(Optional.of(home)), true);
        a.later(3, () -> {
            BoardSnapshot before = SnapshotFactory.board(viewer, a.level, s);
            a.check(listed(before, gone) && listed(before, goneVillage), "all members are loaded rows first");
            a.check(before.members().unloaded().isEmpty() && before.members().members() == 4, "no unloaded rows, 4 members: " + before.members());

            GlobalPos goneAt = GlobalPos.of(a.level.dimension(), gone.blockPosition());
            gone.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
            goneVillage.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
            BoardSnapshot snap = SnapshotFactory.board(viewer, a.level, s);

            GuardRow v = kinds(snap, village);
            GuardRow o = kinds(snap, owned);
            GuardRow p = kinds(snap, personal);
            a.check(v != null && v.kind() == GuardKind.VILLAGE && v.owner().isEmpty(), "village guard row: " + v);
            a.check(o != null && o.kind() == GuardKind.SETTLEMENT_OWNED && o.owner().equals(SnapshotFactory.nameOf(a.level.getServer(), a.data(), viewer.getUUID())),
                    "owned member row has its owner: " + o);
            a.check(p != null && p.kind() == GuardKind.PERSONAL, "the viewer's personal guard row: " + p);
            a.check(kinds(snap, foreign) == null && snap.members().unloaded().stream().noneMatch(r -> r.guard().equals(foreign.getUUID())),
                    "a member of another settlement is in neither list");
            a.check(!listed(snap, gone) && !listed(snap, goneVillage), "unloaded members are not among the loaded guards");
            a.check(snap.members().members() == 4, "the member count stays 4: " + snap.members());
            a.check(snap.members().unloaded().size() == 2, "two roster rows: " + snap.members().unloaded());
            RosterRow row = snap.members().unloaded().stream().filter(r -> r.guard().equals(gone.getUUID())).findFirst()
                    .orElseThrow(() -> new AssertionError("the owned unloaded member is a roster row"));
            a.check(row.lastPos().equals(goneAt) && row.kind() == GuardKind.SETTLEMENT_OWNED && row.ownerName().equals("Weißenfels-Jürgen"),
                    "its last position and its owner's last known name: " + row);
            a.check(snap.members().unloaded().stream().anyMatch(r -> r.guard().equals(goneVillage.getUUID()) && r.kind() == GuardKind.VILLAGE && r.ownerName().isEmpty()),
                    "the unloaded village guard has no owner name");
            a.check(snap.members().unloaded().stream().noneMatch(r -> r.guard().equals(village.getUUID()) || r.guard().equals(owned.getUUID())),
                    "loaded members are no roster rows");

            // A stale entity id of a guard that has unloaded is refused and changes nothing.
            List<net.minecraft.network.protocol.common.custom.CustomPacketPayload> got = new java.util.ArrayList<>();
            io.github.linusx1402.garrison.network.GarrisonNetwork.intercept(viewer.getUUID(), got::add);
            String saved = a.data().rosterEntry(gone.getUUID()).toString() + duty(village) + duty(owned);
            ServerHandlers.onGuardAction(viewer, new GuardActionPayload(gone.getId(), Optional.empty(), new GuardAction.Stay()));
            io.github.linusx1402.garrison.network.ActionResultPayload result = got.stream()
                    .filter(io.github.linusx1402.garrison.network.ActionResultPayload.class::isInstance)
                    .map(io.github.linusx1402.garrison.network.ActionResultPayload.class::cast).reduce((x, y) -> y).orElse(null);
            a.check(result != null && !result.success() && result.message().getContents() instanceof TranslatableContents tc
                    && tc.getKey().equals("message.guardvillagersgarrison.net.unknown_guard"), "unknown_guard for the stale id: " + result);
            a.check(saved.equals(a.data().rosterEntry(gone.getUUID()).toString() + duty(village) + duty(owned)), "nothing changed");
            a.finish();
        });
    }

    /** Loaded plus unloaded rows together never pass the list cap, loaded first; the member count stays the real one. */
    private static void boardUnloadedCap(M3aArena a) {
        Settlement s = settlement(a, SettlementKind.BOARD, a.ground(0, 0));
        ServerPlayer viewer = a.player(a.ground(1, 1), true);
        GlobalPos at = centre(s);
        int total = NetLimits.LISTED_GUARDS + 22;
        Guard loaded = a.guard(a.ground(2, 2), memberOf(s).withRole(GuardRole.HOME), true);
        for (int i = 0; i < total; i++) {
            // Saved-only members: roster entries with no entity. The newest lastSeen must come first.
            a.data().putRoster(new RosterEntry(new UUID(7L, i), i % 5 == 0 ? "" : "Wächter " + i, Optional.empty(), Optional.of(s.id()),
                    GuardRole.HOME, Optional.empty(), at, 1000L + i, 1L, false, false));
        }
        a.onRelease(() -> {
            for (int i = 0; i < total; i++) a.data().removeRoster(new UUID(7L, i));
        });
        a.later(3, () -> {
            BoardSnapshot snap = SnapshotFactory.board(viewer, a.level, s);
            int rows = snap.guards().size() + snap.members().unloaded().size();
            a.check(listed(snap, loaded), "the loaded member is listed");
            a.check(rows == NetLimits.LISTED_GUARDS, "loaded plus unloaded rows fill the cap exactly: " + rows);
            a.check(snap.members().members() == total + 1, "members counts all of them: " + snap.members().members());
            List<RosterRow> unloaded = snap.members().unloaded();
            a.check(unloaded.get(0).guard().equals(new UUID(7L, total - 1)), "newest lastSeen first: " + unloaded.get(0));
            a.check(unloaded.get(1).lastPos().equals(at) && unloaded.size() == NetLimits.LISTED_GUARDS - snap.guards().size(), "cut after the cap");
            a.finish();
        });
    }
}

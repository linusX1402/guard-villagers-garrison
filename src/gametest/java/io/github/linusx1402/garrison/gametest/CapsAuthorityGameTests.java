package io.github.linusx1402.garrison.gametest;

import static io.github.linusx1402.garrison.gametest.M3aArena.duty;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.ai.DutyState;
import io.github.linusx1402.garrison.ai.Rosters;
import io.github.linusx1402.garrison.command.Authority;
import io.github.linusx1402.garrison.command.Gates;
import io.github.linusx1402.garrison.command.GuardOrders;
import io.github.linusx1402.garrison.command.Moving;
import io.github.linusx1402.garrison.model.AreaEntry;
import io.github.linusx1402.garrison.model.CircleArea;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.GuardKind;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.Membership;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.model.SettlementKind;
import io.github.linusx1402.garrison.model.Territory;
import io.github.linusx1402.garrison.network.BoardSnapshot;
import io.github.linusx1402.garrison.network.GuardEntry;
import io.github.linusx1402.garrison.network.SnapshotFactory;
import io.github.linusx1402.garrison.rules.CommandPolicy.Order;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.common.entities.Guard;

/** Phase 3 "Caps" and "Authority" (M3b-S1): per-order authority by guard kind and stored owner, caps on every join path. */
// Dedicated-server dist only: the integrated server of runClient would otherwise sync these tests to the client and fail the join.
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class CapsAuthorityGameTests {
    private static final int Z = -116_000;
    private static final String ORDER = "message.guardvillagersgarrison.order.";

    private CapsAuthorityGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        M3aArena.register(event, "caps_village_guard_orders", 100, -90_000, Z, CapsAuthorityGameTests::villageGuardOrders);
        M3aArena.register(event, "caps_member_other_settlement", 100, -92_000, Z, CapsAuthorityGameTests::memberOtherSettlement);
        M3aArena.register(event, "caps_stray_takes_no_orders", 100, -94_000, Z, CapsAuthorityGameTests::strayTakesNoOrders);
        M3aArena.register(event, "caps_owner_without_rank", 100, -96_000, Z, CapsAuthorityGameTests::ownerWithoutRank);
        M3aArena.register(event, "caps_trusted_player_orders", 100, -98_000, Z, CapsAuthorityGameTests::trustedPlayerOrders);
        M3aArena.register(event, "caps_village_follow_stops", 200, -100_000, Z, CapsAuthorityGameTests::villageFollowStops);
        M3aArena.register(event, "caps_assign_settlement_full", 100, -102_000, Z, CapsAuthorityGameTests::assignSettlementFull);
        M3aArena.register(event, "caps_pending_guard_waits_for_room", 100, -104_000, Z, CapsAuthorityGameTests::pendingWaitsForRoom);
        M3aArena.register(event, "caps_board_members_against_cap", 100, -106_000, Z, CapsAuthorityGameTests::boardMembersAgainstCap);
        M3aArena.register(event, "caps_board_lists_trusted_guards", 100, -108_000, Z, CapsAuthorityGameTests::boardListsTrustedGuards);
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

    private static GuardDuty ownedBy(ServerPlayer player) {
        return GuardDuty.UNASSIGNED.withCommander(Optional.of(player.getUUID()));
    }

    /** A guard with {@code duty}, written to the roster at once (counts for the caps). */
    private static Guard guard(M3aArena a, BlockPos pos, GuardDuty duty) {
        Guard guard = a.guard(pos, duty, true);
        Rosters.update(guard);
        return guard;
    }

    private static Territory territoryWithArea(M3aArena a, Settlement s, UUID owner) {
        Territory t = Territory.create(UUID.randomUUID(), "Gate", s.id()).withAreas(List.of(new AreaEntry(UUID.randomUUID(),
                CircleArea.of(s.center().getX(), s.center().getZ(), 5, s.center().getY() - 2, s.center().getY() + 8))));
        a.data().putTerritory(t);
        return t;
    }

    private static boolean isMember(Guard guard, Settlement s) {
        return duty(guard).membership().settlement().equals(Optional.of(s.id()));
    }

    /** The refusal key of a result, or "ok". */
    private static String key(GuardOrders.Result result) {
        if (result.success()) return "ok";
        return result.refusal().getContents() instanceof TranslatableContents tc ? tc.getKey().replace(ORDER, "") : result.refusal().getString();
    }

    private static boolean listed(BoardSnapshot snapshot, Guard guard) {
        return snapshot.guards().stream().map(GuardEntry::entityId).anyMatch(id -> id == guard.getId());
    }

    /** Runs {@code body} with {@code settlementGuardCap} at {@code cap}, restored in every exit path (same tick). */
    private static <T> T withSettlementCap(int cap, Supplier<T> body) {
        int before = GarrisonConfig.SETTLEMENT_GUARD_CAP.get();
        GarrisonConfig.SETTLEMENT_GUARD_CAP.set(cap);
        try {
            return body.get();
        } finally {
            GarrisonConfig.SETTLEMENT_GUARD_CAP.set(before);
        }
    }

    // ---- authority ------------------------------------------------------------------------------------------

    /** A ranked non-owner orders a village guard to stay, go home and guard a territory of its settlement; never to follow. */
    private static void villageGuardOrders(M3aArena a) {
        Settlement s = settlement(a, SettlementKind.BOARD, a.ground(0, 0));
        ServerPlayer commander = a.player(a.ground(1, 1), true);
        Territory gate = territoryWithArea(a, s, commander.getUUID());
        Guard village = guard(a, a.ground(3, 2), memberOf(s));
        a.check(Authority.kindOf(village) == GuardKind.VILLAGE, "a village guard: " + duty(village));
        a.check(Authority.allowed(commander, village) == (Order.STAY.bit() | Order.HOME.bit() | Order.ASSIGN.bit() | Order.RENAME.bit()),
                "stay, home, assign and rename: " + Integer.toBinaryString(Authority.allowed(commander, village)));

        a.check(key(GuardOrders.stay(commander, village)).equals("ok") && duty(village).role() == GuardRole.STAY, "stay: " + duty(village));
        a.check(key(GuardOrders.setHome(commander, village)).equals("ok") && duty(village).role() == GuardRole.HOME, "home: " + duty(village));
        a.check(key(GuardOrders.assign(commander, village, gate.id(), GuardRole.AREA, Optional.empty())).equals("ok")
                && duty(village).role() == GuardRole.AREA && isMember(village, s), "assigned within its settlement: " + duty(village));
        GuardDuty before = duty(village);
        String follow = key(GuardOrders.follow(commander, village));
        a.check(follow.equals("village_no_follow"), "follow is refused: " + follow);
        a.check(duty(village).equals(before) && !village.isFollowing(), "nothing changes: " + duty(village));
        a.check(key(GuardOrders.release(commander, village)).equals("not_owned"), "nothing to release");
        a.check(duty(village).owner().isEmpty() && Authority.kindOf(village) == GuardKind.VILLAGE, "still unowned: no order claims it");

        ServerPlayer plain = a.player(a.ground(1, 1), false);
        a.check(Authority.allowed(plain, village) == 0 && key(GuardOrders.stay(plain, village)).equals("denied"), "no rank, no orders");
        a.finish();
    }

    /** A member of S assigned to a territory of T is refused (existing behaviour). */
    private static void memberOtherSettlement(M3aArena a) {
        Settlement s = settlement(a, SettlementKind.BOARD, a.ground(0, 0));
        Settlement t = settlement(a, SettlementKind.BOARD, a.ground(150, 0));
        ServerPlayer commander = a.player(a.ground(1, 1), true);
        Territory wall = territoryWithArea(a, t, commander.getUUID());
        Guard village = guard(a, a.ground(3, 2), memberOf(s));
        GuardDuty before = duty(village);
        String result = key(GuardOrders.assign(commander, village, wall.id(), GuardRole.AREA, Optional.empty()));
        a.check(result.equals("other_settlement"), "refused for T: " + result);
        a.check(duty(village).equals(before), "nothing changes");

        ServerPlayer owner = a.player(a.ground(1, 1), true);
        Guard ownedMember = guard(a, a.ground(4, 2), memberOf(s).withCommander(Optional.of(owner.getUUID())));
        result = key(GuardOrders.assign(owner, ownedMember, territoryWithArea(a, t, owner.getUUID()).id(), GuardRole.AREA, Optional.empty()));
        a.check(result.equals("other_settlement"), "an owned member of S too: " + result);
        a.finish();
    }

    /** A stray takes no order; the bell's base route still calls it, while a village guard ignores the bell. */
    private static void strayTakesNoOrders(M3aArena a) {
        Settlement s = settlement(a, SettlementKind.BOARD, a.ground(0, 0));
        ServerPlayer commander = a.player(a.ground(1, 1), true);
        Territory gate = territoryWithArea(a, s, commander.getUUID());
        Guard stray = guard(a, a.ground(3, 2), GuardDuty.UNASSIGNED);
        a.check(Authority.kindOf(stray) == GuardKind.STRAY && Authority.allowed(commander, stray) == 0, "a stray, no orders");
        List<Supplier<GuardOrders.Result>> orders = List.of(
                () -> GuardOrders.follow(commander, stray), () -> GuardOrders.stopFollowing(commander, stray),
                () -> GuardOrders.stay(commander, stray), () -> GuardOrders.setHome(commander, stray),
                () -> GuardOrders.assign(commander, stray, gate.id(), GuardRole.AREA, Optional.empty()),
                () -> GuardOrders.rename(commander, stray, "Bob"), () -> GuardOrders.release(commander, stray));
        for (int i = 0; i < orders.size(); i++) {
            String result = key(orders.get(i).get());
            a.check(result.equals("stray"), "order " + i + " is refused as a stray: " + result);
        }
        a.check(duty(stray).equals(GuardDuty.UNASSIGNED) && !stray.hasCustomName(), "the stray is untouched: " + duty(stray));

        ServerPlayer hero = a.player(a.ground(2, 2), false);
        a.check(Gates.bellMayFollow(hero, stray, true), "the bell's base route still calls a stray");
        a.check(duty(stray).leader().isEmpty() && duty(stray).owner().isEmpty(), "base route: nobody becomes leader or owner");
        a.check(!Gates.bellMayFollow(hero, stray, false), "without the base check the stray does not answer");

        Guard village = guard(a, a.ground(4, 2), memberOf(s));
        a.check(!Gates.bellMayFollow(hero, village, true) && !village.isFollowing(), "a village guard ignores the bell");
        a.check(!Gates.bellMayFollow(commander, village, true), "also a commander's bell");
        a.finish();
    }

    /** An owner without the rank gives the simple orders, rename and release of a personal guard; assign needs the rank. */
    private static void ownerWithoutRank(M3aArena a) {
        Settlement s = settlement(a, SettlementKind.BOARD, a.ground(0, 0));
        ServerPlayer owner = a.player(a.ground(1, 1), false);
        Territory gate = territoryWithArea(a, s, owner.getUUID());
        Guard guard = guard(a, a.ground(3, 2), ownedBy(owner));
        a.check(key(GuardOrders.follow(owner, guard)).equals("ok") && guard.isFollowing(), "follow");
        a.check(key(GuardOrders.stay(owner, guard)).equals("ok") && duty(guard).role() == GuardRole.STAY, "stay");
        a.check(key(GuardOrders.setHome(owner, guard)).equals("ok") && duty(guard).role() == GuardRole.HOME, "home");
        a.check(key(GuardOrders.assign(owner, guard, gate.id(), GuardRole.AREA, Optional.empty())).equals("denied"), "assign denied");
        a.check(key(GuardOrders.rename(owner, guard, "Bob")).equals("ok"), "P1: an owner renames a personal guard without the rank");
        // P1: release of a personal guard needs no rank either (PersonalViewGameTests dismissWithoutRank); it would end ownership here.
        // As a member of a settlement the guard is a settlement guard again: rename and release need the rank.
        a.check(key(Moving.moveIn(owner, guard, a.level, s.center(), s)).equals("ok"), "moved into S, still without the rank");
        a.check(key(GuardOrders.rename(owner, guard, "Rex")).equals("denied"), "settlement guard: rename denied without the rank");
        // Release at the guard itself needs no rank for its own player; another rankless player is still refused.
        ServerPlayer stranger = a.player(a.ground(1, 2), false);
        a.check(key(GuardOrders.release(stranger, guard)).equals("denied") && duty(guard).owner().equals(Optional.of(owner.getUUID())),
                "settlement guard: release by a player without rights denied");
        Guard second = guard(a, a.ground(3, 3), ownedBy(owner));
        a.check(key(Moving.moveIn(owner, second, a.level, s.center(), s)).equals("ok"), "second guard moved into S");
        a.check(key(GuardOrders.release(owner, second)).equals("ok") && duty(second).owner().isEmpty(),
                "settlement guard: its own player releases it without the rank");

        a.data().updateStanding(owner.getUUID(), st -> st.withCommander(true));
        a.check(key(GuardOrders.assign(owner, guard, gate.id(), GuardRole.AREA, Optional.empty())).equals("ok")
                && isMember(guard, s) && duty(guard).owner().equals(Optional.of(owner.getUUID())), "with the rank: assign (a member of S, still owned): " + duty(guard));
        a.check(key(GuardOrders.rename(owner, guard, "Bob")).equals("ok"), "rename");
        a.check(key(GuardOrders.release(owner, guard)).equals("ok") && duty(guard).owner().isEmpty(), "release");
        a.finish();
    }

    /** A trusted, ranked player orders another player's personal guard; an untrusted one is denied. */
    private static void trustedPlayerOrders(M3aArena a) {
        ServerPlayer owner = a.player(a.ground(1, 1), true);
        ServerPlayer friend = a.player(a.ground(1, 2), true);
        ServerPlayer stranger = a.player(a.ground(1, 3), true);
        a.data().updateStanding(owner.getUUID(), st -> st.withTrusted(friend.getUUID(), true));
        Guard guard = guard(a, a.ground(3, 2), ownedBy(owner));
        a.check(Authority.allowed(friend, guard) == (io.github.linusx1402.garrison.rules.CommandPolicy.SIMPLE_ORDERS | io.github.linusx1402.garrison.rules.CommandPolicy.FULL_ORDERS), "the trusted player may give every order (M4-S2: camp included)");
        a.check(key(GuardOrders.stay(friend, guard)).equals("ok") && key(GuardOrders.follow(friend, guard)).equals("ok"), "and does");
        a.check(duty(guard).owner().equals(Optional.of(owner.getUUID())), "the owner stays the owner");
        GuardDuty before = duty(guard);
        a.check(key(GuardOrders.stay(stranger, guard)).equals("denied") && key(GuardOrders.follow(stranger, guard)).equals("denied"),
                "an untrusted ranked player is denied");
        a.check(duty(guard).equals(before), "nothing changes");
        a.finish();
    }

    /** A village guard that still follows someone stops on its next duty ticks and keeps its home. */
    private static void villageFollowStops(M3aArena a) {
        Settlement s = settlement(a, SettlementKind.BOARD, a.ground(0, 0));
        ServerPlayer leader = a.player(a.ground(1, 1), true);
        GlobalPos home = GlobalPos.of(a.level.dimension(), s.center());
        Guard village = guard(a, a.ground(3, 2), memberOf(s).withRole(GuardRole.HOME).withHome(Optional.of(home))
                .withLeader(Optional.of(leader.getUUID())));
        village.setFollowing(true);
        a.later(5, () -> {
            a.check(!village.isFollowing() && duty(village).leader().isEmpty(), "stopped following: " + duty(village));
            a.check(duty(village).role() == GuardRole.HOME && duty(village).home().equals(Optional.of(home)), "kept its home: " + duty(village));
            a.check(isMember(village, s) && duty(village).owner().isEmpty(), "still a village guard of S");
            a.finish();
        });
    }

    // ---- caps -----------------------------------------------------------------------------------------------

    /** With cap 1 and one member, a personal guard cannot move into S; the member is still assigned. */
    private static void assignSettlementFull(M3aArena a) {
        Settlement s = settlement(a, SettlementKind.BOARD, a.ground(0, 0));
        ServerPlayer commander = a.player(a.ground(1, 1), true);
        Territory gate = territoryWithArea(a, s, commander.getUUID());
        Guard member = guard(a, a.ground(3, 2), memberOf(s));
        Guard personal = guard(a, a.ground(4, 2), ownedBy(commander));
        a.check(a.data().members(s.id()).size() == 1, "S has one member: " + a.data().members(s.id()));
        // M3b-S3: assigning no longer joins; a non-member is refused whatever the cap, and moving in is the join path.
        a.check(key(GuardOrders.assign(commander, personal, gate.id(), GuardRole.AREA, Optional.empty())).equals("not_member"),
                "a personal guard is refused at S's territory: not a member");
        withSettlementCap(1, () -> {
            GuardOrders.Result refused = Moving.moveIn(commander, personal, a.level, s.center(), s);
            a.check(key(refused).equals("move_full"), "moving in is refused, S is full: " + refused.refusal());
            a.check(refused.refusal().getString().contains("1 / 1"), "the message names the count and the cap: " + refused.refusal().getString());
            a.check(!duty(personal).membership().isMember() && duty(personal).role() == GuardRole.UNASSIGNED,
                    "the guard stays a non-member: " + duty(personal));
            a.check(key(GuardOrders.assign(commander, member, gate.id(), GuardRole.AREA, Optional.empty())).equals("ok")
                    && duty(member).role() == GuardRole.AREA, "a member of S is still assigned: " + duty(member));
            return null;
        });
        a.check(key(Moving.moveIn(commander, personal, a.level, s.center(), s)).equals("ok") && isMember(personal, s),
                "with the default cap it moves in: " + duty(personal));
        a.check(key(GuardOrders.assign(commander, personal, gate.id(), GuardRole.AREA, Optional.empty())).equals("ok"), "and is assigned");
        a.finish();
    }

    /**
     * Cap 0: a pending worldgen guard stays pending (a stray) after a search; with room it joins on the next search. The
     * resolve path ({@link DutyState#resolvePendingVillage}) is called directly, within one tick, so the lowered cap never
     * outlives this test body.
     */
    private static void pendingWaitsForRoom(M3aArena a) {
        Settlement village = settlement(a, SettlementKind.VILLAGE, a.ground(0, 0));
        Guard pending = a.guard(a.ground(3, 2), GuardDuty.UNASSIGNED.withMembership(Membership.PENDING_VILLAGE), true);
        withSettlementCap(0, () -> {
            DutyState.resolvePendingVillage(pending, duty(pending), a.level);
            return null;
        });
        a.check(duty(pending).membership().pendingVillage() && Authority.kindOf(pending) == GuardKind.STRAY,
                "a full settlement leaves it pending, a stray: " + duty(pending));
        a.check(a.data().members(village.id()).isEmpty(), "S has no member");
        DutyState.resolvePendingVillage(pending, duty(pending), a.level);
        a.check(isMember(pending, village) && !duty(pending).membership().pendingVillage() && duty(pending).role() == GuardRole.HOME,
                "with room it joins on the next search: " + duty(pending));
        a.finish();
    }

    /** The snapshot carries the cap; 3 members against cap 2 say 3 / 2. */
    private static void boardMembersAgainstCap(M3aArena a) {
        Settlement s = settlement(a, SettlementKind.BOARD, a.ground(0, 0));
        ServerPlayer viewer = a.player(a.ground(1, 1), true);
        guard(a, a.ground(3, 2), ownedBy(viewer)); // a personal guard of the viewer
        BoardSnapshot plain = SnapshotFactory.board(viewer, a.level, s);
        a.check(plain.members().cap() == GarrisonConfig.SETTLEMENT_GUARD_CAP.get(), "the cap is the config value: " + plain.members());
        a.check(plain.members().personal().count() == 1 && plain.members().personal().cap() == GarrisonConfig.PERSONAL_GUARD_CAP.get(),
                "the viewer's personal count and cap: " + plain.members().personal());
        for (int i = 0; i < 3; i++) guard(a, a.ground(4 + i, 4), memberOf(s));
        BoardSnapshot over = withSettlementCap(2, () -> SnapshotFactory.board(viewer, a.level, s));
        a.check(over.members().members() == 3 && over.members().cap() == 2, "3 / 2: " + over.members());
        a.finish();
    }

    /** A trusted player's personal guard nearby is listed for the trusted viewer; not for an untrusted one; another settlement's member never. */
    private static void boardListsTrustedGuards(M3aArena a) {
        Settlement s = settlement(a, SettlementKind.BOARD, a.ground(0, 0));
        Settlement t = settlement(a, SettlementKind.BOARD, a.ground(150, 0));
        ServerPlayer owner = a.player(a.ground(1, 1), true);
        ServerPlayer friend = a.player(a.ground(20, 20), true);
        ServerPlayer stranger = a.player(a.ground(20, 20), true);
        a.data().updateStanding(owner.getUUID(), st -> st.withTrusted(friend.getUUID(), true));
        Guard personal = guard(a, a.ground(22, 22), ownedBy(owner));
        Guard otherMember = guard(a, a.ground(21, 21), memberOf(t));
        Guard otherOwnedMember = guard(a, a.ground(21, 23), memberOf(t).withCommander(Optional.of(friend.getUUID())));

        BoardSnapshot forFriend = SnapshotFactory.board(friend, a.level, s);
        a.check(listed(forFriend, personal) && SnapshotFactory.listedOnBoard(friend, s, personal),
                "the trusted viewer sees and may act on the owner's personal guard");
        BoardSnapshot forStranger = SnapshotFactory.board(stranger, a.level, s);
        a.check(!listed(forStranger, personal) && !SnapshotFactory.listedOnBoard(stranger, s, personal), "the untrusted viewer does not");
        a.check(!listed(forFriend, otherMember) && !SnapshotFactory.listedOnBoard(friend, s, otherMember),
                "a member of another settlement next to the viewer is not listed");
        a.check(!listed(forFriend, otherOwnedMember) && !SnapshotFactory.listedOnBoard(friend, s, otherOwnedMember),
                "not even the viewer's own member of another settlement");
        GuardEntry entry = forFriend.guards().stream().filter(g -> g.entityId() == personal.getId()).findFirst().orElseThrow();
        a.check(entry.relation() == GuardEntry.Relation.OTHER && entry.status().orders() == (io.github.linusx1402.garrison.rules.CommandPolicy.SIMPLE_ORDERS | io.github.linusx1402.garrison.rules.CommandPolicy.FULL_ORDERS) && entry.maySimple() && entry.mayFull(),
                "the row: another player's guard with every order: " + entry);
        a.finish();
    }
}

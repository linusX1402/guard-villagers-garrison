package io.github.linusx1402.garrison.gametest;

import static io.github.linusx1402.garrison.gametest.M3aArena.duty;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.ai.Rosters;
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
import io.github.linusx1402.garrison.network.ActionResultPayload;
import io.github.linusx1402.garrison.network.BoardAction;
import io.github.linusx1402.garrison.network.BoardActionPayload;
import io.github.linusx1402.garrison.network.BoardSnapshot;
import io.github.linusx1402.garrison.network.GarrisonNetwork;
import io.github.linusx1402.garrison.network.GuardAction;
import io.github.linusx1402.garrison.network.GuardActionPayload;
import io.github.linusx1402.garrison.network.GuardEntry;
import io.github.linusx1402.garrison.network.GuardStatus;
import io.github.linusx1402.garrison.network.OrdersAction;
import io.github.linusx1402.garrison.network.OrdersActionPayload;
import io.github.linusx1402.garrison.network.ServerHandlers;
import io.github.linusx1402.garrison.network.SnapshotFactory;
import io.github.linusx1402.garrison.registry.ModBlocks;
import io.github.linusx1402.garrison.registry.ModDataComponents;
import io.github.linusx1402.garrison.registry.ModItems;
import io.github.linusx1402.garrison.rules.MoveRules;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Phase 3 "Personal guards and strays" (M3b-S3): the conversion gate on the base mod's villager conversion, moving an own
 * guard into and out of a settlement at its board, the end of "assigning joins", and the board's Move in / Move out offer.
 */
// Dedicated-server dist only: the integrated server of runClient would otherwise sync these tests to the client and fail the join.
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class MoveConvertGameTests {
    private static final int Z = -124_000;
    private static final String ORDER = "message.guardvillagersgarrison.order.";
    private static final String NET = "message.guardvillagersgarrison.net.";

    private MoveConvertGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        M3aArena.register(event, "move_convert_gate", 100, -90_000, Z, MoveConvertGameTests::convertGate);
        M3aArena.register(event, "move_in_at_board", 200, -92_000, Z, MoveConvertGameTests::moveIn);
        M3aArena.register(event, "move_out_at_board", 100, -94_000, Z, MoveConvertGameTests::moveOut);
        M3aArena.register(event, "move_no_join_by_assign", 100, -96_000, Z, MoveConvertGameTests::noJoinByAssign);
        M3aArena.register(event, "move_snapshot_offer", 100, -98_000, Z, MoveConvertGameTests::snapshotOffer);
    }

    // ---- helpers --------------------------------------------------------------------------------------------

    private static Settlement settlement(M3aArena a, BlockPos centre) {
        Settlement s = a.data().registerSettlement(SettlementKind.BOARD, a.level.dimension(), centre, 1);
        a.onRelease(() -> a.data().removeSettlement(s.id()));
        return s;
    }

    /** A Garrison Board at {@code pos}, bound to {@code s}; removed in every exit path. */
    private static BlockPos board(M3aArena a, Settlement s, BlockPos pos) {
        a.level.setBlock(pos, ModBlocks.GARRISON_BOARD.get().defaultBlockState(), 3);
        a.data().bind(a.level.dimension(), pos, s.id());
        a.onRelease(() -> a.level.removeBlock(pos, false));
        return pos;
    }

    private static Territory territoryWithArea(M3aArena a, Settlement s, UUID owner) {
        Territory t = Territory.create(UUID.randomUUID(), "Gate", s.id(), owner).withAreas(List.of(new AreaEntry(UUID.randomUUID(),
                CircleArea.of(s.center().getX(), s.center().getZ(), 5, s.center().getY() - 2, s.center().getY() + 8))));
        a.data().putTerritory(t);
        return t;
    }

    private static GuardDuty memberOf(Settlement s) {
        return GuardDuty.UNASSIGNED.withMembership(Membership.NONE.joined(s.id(), 1L));
    }

    private static GuardDuty ownedBy(ServerPlayer player) {
        return GuardDuty.UNASSIGNED.withCommander(Optional.of(player.getUUID()));
    }

    /** A guard with {@code duty}, on the roster at once (counts for caps). */
    private static Guard guard(M3aArena a, BlockPos pos, GuardDuty duty) {
        Guard guard = a.guard(pos, duty, true);
        Rosters.update(guard);
        return guard;
    }

    private static List<CustomPacketPayload> listen(ServerPlayer player) {
        List<CustomPacketPayload> got = new ArrayList<>();
        GarrisonNetwork.intercept(player.getUUID(), got::add);
        return got;
    }

    private static List<Component> actionBar(ServerPlayer player) {
        List<Component> got = new ArrayList<>();
        GarrisonNetwork.interceptActionBar(player.getUUID(), got::add);
        return got;
    }

    private static String key(Component message) {
        return message.getContents() instanceof TranslatableContents tc ? tc.getKey() : message.getString();
    }

    /** The key of the last result: the refusal, or "ok:" and the success message. */
    private static String resultKey(List<CustomPacketPayload> got) {
        for (int i = got.size() - 1; i >= 0; i--) {
            if (got.get(i) instanceof ActionResultPayload r) return (r.success() ? "ok:" : "") + key(r.message());
        }
        return "none";
    }

    private static String lastKey(List<Component> got) {
        return got.isEmpty() ? "none" : key(got.get(got.size() - 1));
    }

    private static void board(ServerPlayer player, BlockPos board, BoardAction action) {
        ServerHandlers.onBoardAction(player, new BoardActionPayload(board, action));
    }

    private static boolean onRoster(List<RosterEntry> entries, Guard guard) {
        return entries.stream().anyMatch(e -> e.guard().equals(guard.getUUID()));
    }

    private static <T> T withCap(ModConfigSpec.IntValue value, int cap, Supplier<T> body) {
        int before = value.get();
        value.set(cap);
        try {
            return body.get();
        } finally {
            value.set(before);
        }
    }

    private static GuardEntry entryOf(BoardSnapshot snapshot, Guard guard) {
        return snapshot.guards().stream().filter(e -> e.entityId() == guard.getId()).findFirst()
                .orElseThrow(() -> new AssertionError("guard listed on the board"));
    }

    // ---- conversion -----------------------------------------------------------------------------------------

    /** A villager to convert, adult, no profession (on the base mod's default list). */
    private static Villager villager(M3aArena a, BlockPos pos) {
        Villager villager = EntityTypes.VILLAGER.create(a.level, EntitySpawnReason.COMMAND);
        villager.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
        villager.setNoAi(true);
        villager.setPersistenceRequired();
        a.level.addFreshEntity(villager);
        a.track(villager);
        return villager;
    }

    private static List<Guard> guardsNear(M3aArena a, BlockPos pos) {
        List<Guard> found = a.level.getEntitiesOfClass(Guard.class, new AABB(pos).inflate(4), Guard::isAlive);
        found.forEach(a::track);
        return found;
    }

    /**
     * Through the real event ({@code Player.interactOn(entity, hand, location)}, which posts {@code PlayerInteractEvent.EntityInteract}): reputation
     * 199 → refused, the villager stays and the sword is kept; 200 with a full personal cap → refused for the slot; 200
     * with a free slot → the base mod converts and the guard is the player's personal guard. The base mod's Hero of the
     * Village option is off by default; the player gets the effect anyway, so the test does not depend on it.
     */
    private static void convertGate(M3aArena a) {
        ServerPlayer player = a.helper.makeMockServerPlayerInLevel(); // has a connection, so effects and messages can be sent
        BlockPos at = a.ground(3, 2);
        player.setPos(at.getX() + 1.5, at.getY(), at.getZ() + 0.5);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
        player.setShiftKeyDown(true);
        player.setPose(Pose.CROUCHING);
        player.addEffect(new MobEffectInstance(MobEffects.HERO_OF_THE_VILLAGE, 6000));
        a.check(player.isCrouching(), "the player crouches");
        List<Component> bar = actionBar(player);
        Villager villager = villager(a, at);

        a.data().updateStanding(player.getUUID(), s -> s.withReputation(199));
        player.interactOn(villager, InteractionHand.MAIN_HAND, villager.position());
        a.check(villager.isAlive() && !villager.isRemoved() && guardsNear(a, at).isEmpty(), "reputation 199: no conversion");
        a.check(player.getMainHandItem().is(Items.IRON_SWORD) && player.getMainHandItem().getCount() == 1, "the sword is kept");
        a.check(lastKey(bar).equals(ORDER + "convert_reputation"), "told why: " + lastKey(bar));

        a.data().updateStanding(player.getUUID(), s -> s.withReputation(200));
        withCap(GarrisonConfig.PERSONAL_GUARD_CAP, 0, () -> {
            player.interactOn(villager, InteractionHand.MAIN_HAND, villager.position());
            return null;
        });
        a.check(villager.isAlive() && !villager.isRemoved() && guardsNear(a, at).isEmpty(), "no free personal slot: no conversion");
        a.check(player.getMainHandItem().getCount() == 1, "the sword is kept");
        a.check(lastKey(bar).equals(ORDER + "convert_slot"), "told why: " + lastKey(bar));

        int told = bar.size();
        player.interactOn(villager, InteractionHand.MAIN_HAND, villager.position());
        List<Guard> converted = guardsNear(a, at);
        a.check(villager.isRemoved() && converted.size() == 1, "reputation 200 and a free slot: converted (" + converted.size() + " guards)");
        Guard guard = converted.get(0);
        a.check(duty(guard).owner().equals(Optional.of(player.getUUID())) && GuardKind.of(duty(guard)) == GuardKind.PERSONAL,
                "the player's personal guard: " + duty(guard));
        a.check(bar.size() == told, "no refusal message");
        a.finish();
    }

    // ---- moving in and out ----------------------------------------------------------------------------------

    /**
     * Own personal guard 10 blocks from the board → member of S, still owned, HOME at S's centre; S full → move_full; another
     * player's (trusting) personal guard → move_not_owner; own personal guard 200 blocks away but loaded → moves in; a
     * stray → move_not_personal.
     */
    private static void moveIn(M3aArena a) {
        BlockPos far = a.ground(200, 0);
        a.forceThen(far, () -> {
            Settlement s = settlement(a, a.ground(0, 0));
            BlockPos boardPos = board(a, s, a.ground(0, 0));
            ServerPlayer player = a.player(a.ground(1, 1), false);
            List<CustomPacketPayload> got = listen(player);
            Guard near = guard(a, a.ground(10, 0), ownedBy(player).withRole(GuardRole.STAY)
                    .withHome(Optional.of(GlobalPos.of(a.level.dimension(), a.ground(10, 0)))));
            a.check(onRoster(a.data().personalGuards(player.getUUID()), near), "a personal guard on the roster");

            board(player, boardPos, new BoardAction.MoveIn(near.getId()));
            a.check(resultKey(got).equals("ok:" + NET + "moved_in"), "moved in: " + resultKey(got));
            GuardDuty d = duty(near);
            a.check(d.membership().settlement().equals(Optional.of(s.id())) && d.owner().equals(Optional.of(player.getUUID()))
                    && GuardKind.of(d) == GuardKind.SETTLEMENT_OWNED, "an owned member of S: " + d);
            a.check(onRoster(a.data().members(s.id()), near) && !onRoster(a.data().personalGuards(player.getUUID()), near),
                    "on S's roster, no longer personal");

            Guard second = guard(a, a.ground(-6, 3), ownedBy(player));
            int members = a.data().members(s.id()).size();
            GuardDuty before = duty(second);
            withCap(GarrisonConfig.SETTLEMENT_GUARD_CAP, members, () -> {
                board(player, boardPos, new BoardAction.MoveIn(second.getId()));
                return null;
            });
            a.check(resultKey(got).equals(ORDER + "move_full"), "S is full: " + resultKey(got));
            a.check(duty(second).equals(before), "nothing changes: " + duty(second));

            ServerPlayer other = a.player(a.ground(2, 1), true);
            a.data().updateStanding(other.getUUID(), st -> st.withTrusted(player.getUUID(), true));
            Guard theirs = guard(a, a.ground(4, -3), ownedBy(other));
            board(player, boardPos, new BoardAction.MoveIn(theirs.getId()));
            a.check(resultKey(got).equals(ORDER + "move_not_owner"), "someone else's guard, even trusting: " + resultKey(got));
            a.check(GuardKind.of(duty(theirs)) == GuardKind.PERSONAL, "it stays their personal guard");

            Guard distant = guard(a, a.ground(200, 2), ownedBy(player));
            a.check(distant.distanceTo(player) > 150, "far from the board");
            board(player, boardPos, new BoardAction.MoveIn(distant.getId()));
            a.check(resultKey(got).equals("ok:" + NET + "moved_in") && duty(distant).membership().settlement().equals(Optional.of(s.id())),
                    "a loaded guard on the personal roster moves in from afar: " + resultKey(got));

            Guard stray = guard(a, a.ground(-3, -3), GuardDuty.UNASSIGNED);
            board(player, boardPos, new BoardAction.MoveIn(stray.getId()));
            a.check(resultKey(got).equals(ORDER + "move_not_personal"), "a stray: " + resultKey(got));
            a.check(GuardKind.of(duty(stray)) == GuardKind.STRAY, "it stays a stray");

            a.later(5, () -> {
                a.check(duty(near).role() == GuardRole.HOME && duty(near).home().equals(Optional.of(GlobalPos.of(s.dimension(), s.center()))),
                        "settles HOME at S's centre: " + duty(near));
                a.finish();
            });
        });
    }

    /** Own owned member of S → personal, STAY at its spot, territory cleared; personal cap full → move_slot; member of T → move_not_member. */
    private static void moveOut(M3aArena a) {
        Settlement s = settlement(a, a.ground(0, 0));
        Settlement t = settlement(a, a.ground(150, 0));
        BlockPos boardPos = board(a, s, a.ground(0, 0));
        ServerPlayer player = a.player(a.ground(1, 1), true);
        List<CustomPacketPayload> got = listen(player);
        Territory gate = territoryWithArea(a, s, player.getUUID());
        BlockPos stood = a.ground(3, 2);
        Guard member = guard(a, stood, memberOf(s).withCommander(Optional.of(player.getUUID()))
                .withRole(GuardRole.AREA).withTerritoryId(Optional.of(gate.id())));

        board(player, boardPos, new BoardAction.MoveOut(member.getId()));
        a.check(resultKey(got).equals("ok:" + NET + "moved_out"), "moved out: " + resultKey(got));
        GuardDuty d = duty(member);
        a.check(GuardKind.of(d) == GuardKind.PERSONAL && d.owner().equals(Optional.of(player.getUUID())), "a personal guard: " + d);
        a.check(d.role() == GuardRole.STAY && d.home().equals(Optional.of(GlobalPos.of(a.level.dimension(), member.blockPosition())))
                && d.territoryId().isEmpty(), "waits where it stands, territory cleared: " + d);
        a.check(onRoster(a.data().personalGuards(player.getUUID()), member) && !onRoster(a.data().members(s.id()), member),
                "on the owner's personal roster, off S's");

        Guard second = guard(a, a.ground(-3, 2), memberOf(s).withCommander(Optional.of(player.getUUID())));
        int personal = a.data().personalGuards(player.getUUID()).size();
        GuardDuty before = duty(second);
        withCap(GarrisonConfig.PERSONAL_GUARD_CAP, personal, () -> {
            board(player, boardPos, new BoardAction.MoveOut(second.getId()));
            return null;
        });
        a.check(resultKey(got).equals(ORDER + "move_slot"), "no free personal slot: " + resultKey(got));
        a.check(duty(second).equals(before), "nothing changes");

        Guard ofT = guard(a, a.ground(4, -2), memberOf(t).withCommander(Optional.of(player.getUUID())));
        board(player, boardPos, new BoardAction.MoveOut(ofT.getId()));
        a.check(resultKey(got).equals(ORDER + "move_not_member"), "a member of T at S's board: " + resultKey(got));
        a.check(duty(ofT).membership().settlement().equals(Optional.of(t.id())), "it stays in T");
        a.finish();
    }

    // ---- no join by assigning -------------------------------------------------------------------------------

    /** A personal guard is refused through S's board and by scroll with not_member; its Guard Orders view lists no territories. */
    private static void noJoinByAssign(M3aArena a) {
        Settlement s = settlement(a, a.ground(0, 0));
        BlockPos boardPos = board(a, s, a.ground(0, 0));
        ServerPlayer player = a.player(a.ground(1, 1), true);
        List<CustomPacketPayload> got = listen(player);
        Territory gate = territoryWithArea(a, s, player.getUUID());
        Guard personal = guard(a, a.ground(3, 2), ownedBy(player));
        GuardDuty before = duty(personal);

        ServerHandlers.onGuardAction(player, new GuardActionPayload(personal.getId(), Optional.of(boardPos),
                new GuardAction.Assign(gate.id(), GuardRole.AREA, Optional.empty(), Optional.empty())));
        a.check(resultKey(got).equals(ORDER + "not_member"), "board assign of a personal guard: " + resultKey(got));
        a.check(duty(personal).equals(before), "nothing changes: " + duty(personal));

        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.ORDERS_SCROLL.get()));
        player.getMainHandItem().set(ModDataComponents.ACTIVE_TERRITORY.get(), gate.id());
        a.check(a.data().settlementAt(a.level.dimension(), personal.blockPosition()).map(Settlement::id).equals(Optional.of(s.id())),
                "it stands in S");
        got.clear();
        ServerHandlers.onOrdersAction(player, new OrdersActionPayload(gate.id(), new OrdersAction.AssignArea(personal.getUUID())));
        a.check(resultKey(got).equals(ORDER + "not_member"), "scroll assign: " + resultKey(got));
        a.check(duty(personal).equals(before), "nothing changes: " + duty(personal));

        a.check(SnapshotFactory.orders(player, personal).territories().isEmpty(), "the Guard Orders view lists no territories");
        a.finish();
    }

    // ---- snapshot -------------------------------------------------------------------------------------------

    /** Own personal guard: IN, OK; with S full: IN, FULL with the numbers; own owned member: OUT; someone else's guard: none. */
    private static void snapshotOffer(M3aArena a) {
        Settlement s = settlement(a, a.ground(0, 0));
        BlockPos boardPos = board(a, s, a.ground(0, 0));
        ServerPlayer player = a.player(a.ground(1, 1), false);
        ServerPlayer other = a.player(a.ground(2, 1), true);
        Guard personal = guard(a, a.ground(3, 2), ownedBy(player));
        Guard member = guard(a, a.ground(-3, 2), memberOf(s).withCommander(Optional.of(player.getUUID())));
        Guard theirs = guard(a, a.ground(4, -2), memberOf(s).withCommander(Optional.of(other.getUUID())));

        BoardSnapshot snap = SnapshotFactory.board(player, a.level, s, boardPos);
        GuardStatus.MoveOffer in = entryOf(snap, personal).status().move();
        a.check(in.kind() == MoveRules.Kind.IN && in.reason() == MoveRules.Reason.OK, "own personal guard: Move in, OK: " + in);
        GuardStatus.MoveOffer out = entryOf(snap, member).status().move();
        a.check(out.kind() == MoveRules.Kind.OUT && out.reason() == MoveRules.Reason.OK, "own owned member: Move out: " + out);
        a.check(!entryOf(snap, theirs).status().move().shown(), "someone else's member: no move card");

        int members = a.data().members(s.id()).size();
        GuardStatus.MoveOffer full = withCap(GarrisonConfig.SETTLEMENT_GUARD_CAP, members,
                () -> entryOf(SnapshotFactory.board(player, a.level, s, boardPos), personal).status().move());
        a.check(full.kind() == MoveRules.Kind.IN && full.reason() == MoveRules.Reason.FULL && full.count() == members && full.cap() == members,
                "S full: greyed out with the numbers: " + full);
        a.check(!SnapshotFactory.orders(player, personal).guard().status().move().shown(), "the Guard Orders view has no move card");
        a.finish();
    }
}

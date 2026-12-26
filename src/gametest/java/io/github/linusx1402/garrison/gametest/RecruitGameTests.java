package io.github.linusx1402.garrison.gametest;

import static io.github.linusx1402.garrison.gametest.M3aArena.duty;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.ai.Rosters;
import io.github.linusx1402.garrison.command.GuardOrders;
import io.github.linusx1402.garrison.command.Recruiting;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.GuardKind;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.Membership;
import io.github.linusx1402.garrison.model.RosterEntry;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.model.SettlementKind;
import io.github.linusx1402.garrison.network.ActionResultPayload;
import io.github.linusx1402.garrison.network.BoardSnapshot;
import io.github.linusx1402.garrison.network.GarrisonNetwork;
import io.github.linusx1402.garrison.network.GuardAction;
import io.github.linusx1402.garrison.network.GuardActionPayload;
import io.github.linusx1402.garrison.network.GuardEntry;
import io.github.linusx1402.garrison.network.GuardOrdersViewPayload;
import io.github.linusx1402.garrison.network.GuardStatus;
import io.github.linusx1402.garrison.menu.GuardMenu;
import io.github.linusx1402.garrison.network.GuardScreens;
import io.github.linusx1402.garrison.network.ServerHandlers;
import io.github.linusx1402.garrison.network.SnapshotFactory;
import io.github.linusx1402.garrison.registry.ModBlocks;
import io.github.linusx1402.garrison.rules.RecruitRules.Reason;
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
import net.minecraft.server.permissions.LevelBasedPermissionSet;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Phase 3 "Village guards" (M3b-S2): recruiting a village guard through the board and the Guard Orders paths, the refusals,
 * the per-viewer Recruit offer in the snapshot, strays listed near the viewer, and the release rule (back to the origin
 * while it exists and has room, else a stray).
 */
// Dedicated-server dist only: the integrated server of runClient would otherwise sync these tests to the client and fail the join.
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class RecruitGameTests {
    private static final int Z = -120_000;
    private static final String ORDER = "message.guardvillagersgarrison.order.";
    private static final String NET = "message.guardvillagersgarrison.net.";

    private RecruitGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        M3aArena.register(event, "recruit_board_and_costs", 100, -90_000, Z, RecruitGameTests::boardAndCosts);
        M3aArena.register(event, "recruit_refusals_change_nothing", 100, -92_000, Z, RecruitGameTests::refusals);
        M3aArena.register(event, "recruit_creative_is_free", 100, -94_000, Z, RecruitGameTests::creativeFree);
        M3aArena.register(event, "recruit_without_rank", 100, -96_000, Z, RecruitGameTests::withoutRank);
        M3aArena.register(event, "recruit_snapshot_offer", 100, -98_000, Z, RecruitGameTests::snapshotOffer);
        M3aArena.register(event, "recruit_gear_surcharge", 100, -108_000, Z, RecruitGameTests::gearSurcharge);
        M3aArena.register(event, "recruit_strays_listed_nearby", 200, -100_000, Z, RecruitGameTests::straysListed);
        M3aArena.register(event, "recruit_release_back_to_origin", 200, -102_000, Z, RecruitGameTests::releaseBackToOrigin);
        M3aArena.register(event, "recruit_release_origin_full_or_gone", 100, -104_000, Z, RecruitGameTests::releaseFullOrGone);
        M3aArena.register(event, "recruit_release_command_same_rule", 100, -106_000, Z, RecruitGameTests::releaseCommand);
    }

    // ---- helpers --------------------------------------------------------------------------------------------

    private static Settlement settlement(M3aArena a, BlockPos centre) {
        Settlement s = a.data().registerSettlement(SettlementKind.BOARD, a.level.dimension(), centre, 1);
        a.onRelease(() -> a.data().removeSettlement(s.id()));
        return s;
    }

    /** A Scribe's Desk at {@code pos}, bound to {@code s}; removed in every exit path. */
    private static BlockPos board(M3aArena a, Settlement s, BlockPos pos) {
        a.level.setBlock(pos, ModBlocks.GARRISON_BOARD.get().defaultBlockState(), 3);
        a.data().bind(a.level.dimension(), pos, s.id());
        a.onRelease(() -> a.level.removeBlock(pos, false));
        return pos;
    }

    private static GuardDuty memberOf(Settlement s) {
        return GuardDuty.UNASSIGNED.withMembership(Membership.NONE.joined(s.id(), 1L));
    }

    /** A guard with {@code duty}, on the roster at once (counts for caps and costs). */
    private static Guard guard(M3aArena a, BlockPos pos, GuardDuty duty) {
        Guard guard = a.guard(pos, duty, true);
        Rosters.update(guard);
        return guard;
    }

    /** A mock player in the given game mode near {@code pos}, with this reputation and these emeralds in its inventory. */
    private static ServerPlayer player(M3aArena a, BlockPos pos, GameType mode, double reputation, int emeralds) {
        ServerPlayer player = (ServerPlayer) a.helper.makeMockServerPlayer(mode);
        player.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
        a.data().updateStanding(player.getUUID(), s -> s.withReputation(reputation));
        if (emeralds > 0) player.getInventory().add(new ItemStack(Items.EMERALD, emeralds));
        return player;
    }

    private static ServerPlayer survivor(M3aArena a, BlockPos pos, double reputation, int emeralds) {
        return player(a, pos, GameType.SURVIVAL, reputation, emeralds);
    }

    private static List<CustomPacketPayload> listen(ServerPlayer player) {
        List<CustomPacketPayload> got = new ArrayList<>();
        GarrisonNetwork.intercept(player.getUUID(), got::add);
        return got;
    }

    private static ActionResultPayload lastResult(List<CustomPacketPayload> got) {
        for (int i = got.size() - 1; i >= 0; i--) if (got.get(i) instanceof ActionResultPayload r) return r;
        return null;
    }

    private static String key(Component message) {
        return message.getContents() instanceof TranslatableContents tc ? tc.getKey() : message.getString();
    }

    private static Object[] args(Component message) {
        return message.getContents() instanceof TranslatableContents tc ? tc.getArgs() : new Object[0];
    }

    /** The key of the last result: the refusal, or the success message. */
    private static String resultKey(List<CustomPacketPayload> got) {
        ActionResultPayload r = lastResult(got);
        return r == null ? "none" : (r.success() ? "ok:" : "") + key(r.message());
    }

    private static void recruit(ServerPlayer player, Guard guard, Optional<BlockPos> board) {
        ServerHandlers.onGuardAction(player, new GuardActionPayload(guard.getId(), board, new GuardAction.Recruit()));
    }

    private static boolean onRoster(List<RosterEntry> entries, Guard guard) {
        return entries.stream().anyMatch(e -> e.guard().equals(guard.getUUID()));
    }

    private static GlobalPos centre(Settlement s) {
        return GlobalPos.of(s.dimension(), s.center());
    }

    private static <T> T withCap(net.neoforged.neoforge.common.ModConfigSpec.IntValue value, int cap, Supplier<T> body) {
        int before = value.get();
        value.set(cap);
        try {
            return body.get();
        } finally {
            value.set(before);
        }
    }

    /** Checks that the guard was recruited by {@code player} from {@code from}: owned, no member, origin, STAY where it stands. */
    private static void recruited(M3aArena a, Guard guard, ServerPlayer player, Settlement from, BlockPos stood) {
        GuardDuty d = duty(guard);
        a.check(d.owner().equals(Optional.of(player.getUUID())) && !d.membership().isMember()
                && d.membership().origin().equals(Optional.of(from.id())), "owned, no member, origin S: " + d);
        a.check(d.role() == GuardRole.STAY && d.home().equals(Optional.of(GlobalPos.of(a.level.dimension(), stood)))
                && d.territoryId().isEmpty() && d.leader().isEmpty(), "stays where it stands: " + d);
        a.check(GuardKind.of(d) == GuardKind.PERSONAL, "a personal guard");
        a.check(onRoster(a.data().personalGuards(player.getUUID()), guard)
                && a.data().rosterEntry(guard.getUUID()).flatMap(RosterEntry::origin).equals(Optional.of(from.id())),
                "on the player's personal roster with origin S");
        a.check(!onRoster(a.data().members(from.id()), guard), "gone from the settlement's members");
    }

    // ---- recruiting -----------------------------------------------------------------------------------------

    /** Board path: 8 emeralds, then 12 for a second guard from S; 8 again from another settlement T through Guard Orders. */
    private static void boardAndCosts(M3aArena a) {
        Settlement s = settlement(a, a.ground(0, 0));
        Settlement t = settlement(a, a.ground(150, 0));
        BlockPos boardPos = board(a, s, a.ground(0, 0));
        ServerPlayer player = survivor(a, a.ground(1, 1), 200, 20);
        List<CustomPacketPayload> got = listen(player);
        BlockPos stood = a.ground(3, 2);
        Guard first = guard(a, stood, memberOf(s));
        Guard second = guard(a, a.ground(4, -2), memberOf(s));
        Guard fromT = guard(a, a.ground(-3, 2), memberOf(t));

        recruit(player, first, Optional.of(boardPos));
        a.check(resultKey(got).equals("ok:" + NET + "recruited") && args(lastResult(got).message())[0].equals(8),
                "recruited for 8: " + resultKey(got));
        recruited(a, first, player, s, stood);
        a.check(Recruiting.emeralds(player) == 12, "8 emeralds taken: " + Recruiting.emeralds(player));
        a.check(a.data().ownedFrom(player.getUUID(), s.id()) == 1, "one owned from S");

        recruit(player, second, Optional.of(boardPos));
        a.check(resultKey(got).equals("ok:" + NET + "recruited") && args(lastResult(got).message())[0].equals(12),
                "the second from S costs 12: " + resultKey(got));
        a.check(Recruiting.emeralds(player) == 0, "12 more taken: " + Recruiting.emeralds(player));

        player.getInventory().add(new ItemStack(Items.EMERALD, 8));
        recruit(player, fromT, Optional.empty()); // Guard Orders path: within 8 blocks, no board
        a.check(resultKey(got).equals("ok:" + NET + "recruited") && args(lastResult(got).message())[0].equals(8),
                "a guard from T costs 8 again: " + resultKey(got));
        recruited(a, fromT, player, t, a.ground(-3, 2));
        a.check(Recruiting.emeralds(player) == 0, "8 taken");

        player.getInventory().add(new ItemStack(Items.EMERALD, 20));
        Guard far = guard(a, a.ground(12, 0), memberOf(s));
        GuardDuty before = duty(far);
        recruit(player, far, Optional.empty());
        a.check(resultKey(got).equals(NET + "too_far"), "beyond 8 blocks without a board: " + resultKey(got));
        a.check(duty(far).equals(before) && Recruiting.emeralds(player) == 20, "nothing changes");
        a.finish();
    }

    /** Each refusal sends its key and takes nothing: reputation, slots, emeralds, and guards that are not recruitable (strays are, see StrayRecruitGameTests). */
    private static void refusals(M3aArena a) {
        Settlement s = settlement(a, a.ground(0, 0));
        Guard village = guard(a, a.ground(3, 2), memberOf(s));

        ServerPlayer low = survivor(a, a.ground(1, 1), 149, 20);
        refused(a, low, village, ORDER + "recruit_reputation", 20);

        ServerPlayer full = survivor(a, a.ground(1, 1), 200, 20);
        guard(a, a.ground(5, 2), GuardDuty.UNASSIGNED.withCommander(Optional.of(full.getUUID())));
        withCap(GarrisonConfig.PERSONAL_GUARD_CAP, 1, () -> {
            refused(a, full, village, ORDER + "recruit_slot", 20);
            return null;
        });

        ServerPlayer poor = survivor(a, a.ground(1, 1), 200, 7);
        refused(a, poor, village, ORDER + "recruit_emeralds", 7);

        ServerPlayer rich = survivor(a, a.ground(1, 1), 200, 20);
        Guard ownedMember = guard(a, a.ground(-3, -2), memberOf(s).withCommander(Optional.of(UUID.randomUUID())));
        refused(a, rich, ownedMember, ORDER + "recruit_not_recruitable", 20);
        Guard pending = guard(a, a.ground(3, -2), GuardDuty.UNASSIGNED.withMembership(Membership.PENDING_VILLAGE));
        refused(a, rich, pending, ORDER + "recruit_not_recruitable", 20);
        a.finish();
    }

    private static void refused(M3aArena a, ServerPlayer player, Guard guard, String expected, int emeralds) {
        List<CustomPacketPayload> got = listen(player);
        GuardDuty before = duty(guard);
        recruit(player, guard, Optional.empty());
        a.check(resultKey(got).equals(expected), "expected " + expected + " but got " + resultKey(got));
        a.check(duty(guard).equals(before), expected + ": the guard is unchanged: " + duty(guard));
        a.check(Recruiting.emeralds(player) == emeralds, expected + ": no emeralds taken: " + Recruiting.emeralds(player));
    }

    /** A creative player recruits without emeralds; nothing is taken. */
    private static void creativeFree(M3aArena a) {
        Settlement s = settlement(a, a.ground(0, 0));
        ServerPlayer creative = player(a, a.ground(1, 1), GameType.CREATIVE, 200, 0);
        List<CustomPacketPayload> got = listen(creative);
        Guard village = guard(a, a.ground(3, 2), memberOf(s));
        recruit(creative, village, Optional.empty());
        a.check(resultKey(got).equals("ok:" + NET + "recruited") && args(lastResult(got).message())[0].equals(0), "free: " + resultKey(got));
        recruited(a, village, creative, s, a.ground(3, 2));
        a.finish();
    }

    /** Recruiting needs no rank: a player with 150 reputation opens the Guard Orders view of a village guard and recruits it. */
    private static void withoutRank(M3aArena a) {
        Settlement s = settlement(a, a.ground(0, 0));
        ServerPlayer plain = survivor(a, a.ground(1, 1), 150, 8);
        List<CustomPacketPayload> got = listen(plain);
        Guard village = guard(a, a.ground(3, 2), memberOf(s));
        GuardScreens.open(plain, village);
        a.check(plain.containerMenu instanceof GuardMenu, "the guard screen opens without the rank: " + got);
        GuardStatus status = ((GuardMenu) plain.containerMenu).snapshot().guard().status();
        a.check(status.orders() == 0 && status.recruit().reason() == Reason.OK && status.recruit().cost() == 8,
                "no orders, an active Recruit card for 8: " + status);
        recruit(plain, village, Optional.empty());
        a.check(resultKey(got).equals("ok:" + NET + "recruited"), "recruited without the rank: " + resultKey(got));
        recruited(a, village, plain, s, a.ground(3, 2));
        a.check(Recruiting.emeralds(plain) == 0, "8 emeralds taken");
        a.finish();
    }

    /** A geared village guard costs more than a bare one (iron armour and sword: 8 + 50% = 12), and exactly that is charged. */
    private static void gearSurcharge(M3aArena a) {
        Settlement s = settlement(a, a.ground(0, 0));
        ServerPlayer player = survivor(a, a.ground(1, 1), 150, 12);
        Guard bare = guard(a, a.ground(3, 2), memberOf(s));
        Guard geared = guard(a, a.ground(5, 2), memberOf(s));
        geared.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        geared.setItemSlot(net.minecraft.world.entity.EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
        geared.setItemSlot(net.minecraft.world.entity.EquipmentSlot.LEGS, new ItemStack(Items.IRON_LEGGINGS));
        geared.setItemSlot(net.minecraft.world.entity.EquipmentSlot.FEET, new ItemStack(Items.IRON_BOOTS));
        geared.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        a.check(Recruiting.offer(player, bare).cost() == 8, "bare costs 8: " + Recruiting.offer(player, bare));
        a.check(Recruiting.offer(player, geared).cost() == 12, "geared costs 12: " + Recruiting.offer(player, geared));
        recruit(player, geared, Optional.empty());
        a.check(Recruiting.emeralds(player) == 0, "exactly 12 emeralds taken: " + Recruiting.emeralds(player));
        a.finish();
    }

    /** The offer is per viewer: too few emeralds give NO_EMERALDS with cost and count; an owned guard has no offer. */
    private static void snapshotOffer(M3aArena a) {
        Settlement s = settlement(a, a.ground(0, 0));
        ServerPlayer viewer = survivor(a, a.ground(1, 1), 200, 3);
        ServerPlayer other = survivor(a, a.ground(1, 1), 10, 50);
        Guard village = guard(a, a.ground(3, 2), memberOf(s));
        Guard own = guard(a, a.ground(5, 2), GuardDuty.UNASSIGNED.withCommander(Optional.of(viewer.getUUID())));

        GuardStatus.RecruitOffer offer = SnapshotFactory.orders(viewer, village).guard().status().recruit();
        a.check(offer.reason() == Reason.NO_EMERALDS && offer.cost() == 8 && offer.emeralds() == 3, "too few emeralds: " + offer);
        GuardStatus.RecruitOffer low = SnapshotFactory.orders(other, village).guard().status().recruit();
        a.check(low.reason() == Reason.NO_REPUTATION && low.reputation() == 10 && low.needed() == 150, "another viewer: " + low);
        a.check(SnapshotFactory.orders(viewer, own).guard().status().recruit().reason() == Reason.NONE, "an owned guard has no offer");

        BoardSnapshot board = SnapshotFactory.board(viewer, a.level, s);
        GuardEntry row = board.guards().stream().filter(g -> g.entityId() == village.getId()).findFirst().orElse(null);
        a.check(row != null && row.status().recruit().equals(offer), "the board row carries the same offer: " + row);
        a.finish();
    }

    /** A stray within 64 blocks of the viewer is listed (no orders, a Recruit offer since M3c-S1, listedOnBoard); one 100 blocks away is not. */
    private static void straysListed(M3aArena a) {
        a.forceThen(a.corner.offset(100, 0, 0), () -> {
            Settlement s = settlement(a, a.ground(0, 0));
            ServerPlayer viewer = survivor(a, a.ground(1, 1), 200, 20);
            Guard near = guard(a, a.ground(20, 0), GuardDuty.UNASSIGNED);
            Guard far = guard(a, a.ground(100, 0), GuardDuty.UNASSIGNED);
            BoardSnapshot board = SnapshotFactory.board(viewer, a.level, s);
            GuardEntry row = board.guards().stream().filter(g -> g.entityId() == near.getId()).findFirst().orElse(null);
            a.check(row != null && row.status().kind() == GuardKind.STRAY && row.status().orders() == 0
                    && row.status().recruit().shown(), "the near stray is listed with only a Recruit offer: " + row);
            a.check(SnapshotFactory.listedOnBoard(viewer, s, near), "listed on the board");
            a.check(board.guards().stream().noneMatch(g -> g.entityId() == far.getId()) && !SnapshotFactory.listedOnBoard(viewer, s, far),
                    "the far stray is not listed");
            a.finish();
        });
    }

    // ---- release --------------------------------------------------------------------------------------------

    private static ServerPlayer rankedSurvivor(M3aArena a, int emeralds) {
        ServerPlayer p = survivor(a, a.ground(1, 1), 200, emeralds);
        a.data().updateStanding(p.getUUID(), st -> st.withCommander(true));
        return p;
    }

    /** Recruited from S and released: an unowned member of S again, HOME at S's centre after its next search. No refund. */
    private static void releaseBackToOrigin(M3aArena a) {
        Settlement s = settlement(a, a.ground(0, 0));
        ServerPlayer player = rankedSurvivor(a, 20);
        Guard guard = guard(a, a.ground(3, 2), memberOf(s));
        a.check(Recruiting.recruit(player, guard).success(), "recruited");
        a.check(GuardOrders.release(player, guard).success(), "released");
        GuardDuty d = duty(guard);
        a.check(d.owner().isEmpty() && d.membership().settlement().equals(Optional.of(s.id())) && d.membership().memberSince() > 0
                && GuardKind.of(d) == GuardKind.VILLAGE, "an unowned member of S: " + d);
        a.check(onRoster(a.data().members(s.id()), guard) && a.data().personalGuards(player.getUUID()).isEmpty(), "on S's roster again");
        a.check(Recruiting.emeralds(player) == 12, "no refund: " + Recruiting.emeralds(player));
        a.later(3, () -> {
            a.check(duty(guard).role() == GuardRole.HOME && duty(guard).home().equals(Optional.of(centre(s))),
                    "settles HOME at S's centre: " + duty(guard));
            a.finish();
        });
    }

    /** Recruited from S, then S is full (cap lowered) or gone: release makes a stray that keeps its origin. A converted owned member too. */
    private static void releaseFullOrGone(M3aArena a) {
        Settlement s = settlement(a, a.ground(0, 0));
        Settlement gone = settlement(a, a.ground(150, 0));
        ServerPlayer player = rankedSurvivor(a, 40);
        Guard toFull = guard(a, a.ground(3, 2), memberOf(s));
        guard(a, a.ground(4, 2), memberOf(s)); // stays a member: S keeps one member
        a.check(Recruiting.recruit(player, toFull).success(), "recruited from S");
        withCap(GarrisonConfig.SETTLEMENT_GUARD_CAP, 1, () -> {
            a.check(GuardOrders.release(player, toFull).success(), "released while S is full");
            return null;
        });
        GuardDuty d = duty(toFull);
        a.check(GuardKind.of(d) == GuardKind.STRAY && d.membership().origin().equals(Optional.of(s.id())), "a stray with origin S: " + d);
        a.check(a.data().rosterEntry(toFull.getUUID()).isEmpty() && a.data().members(s.id()).size() == 1, "off the roster");

        Guard toGone = guard(a, a.ground(-3, 2), memberOf(gone));
        a.check(Recruiting.recruit(player, toGone).success(), "recruited from the second settlement");
        a.data().removeSettlement(gone.id());
        a.check(GuardOrders.release(player, toGone).success(), "released after its origin is gone");
        a.check(GuardKind.of(duty(toGone)) == GuardKind.STRAY, "a stray: " + duty(toGone));

        Guard converted = guard(a, a.ground(-3, -2), memberOf(s).withCommander(Optional.of(player.getUUID())));
        a.check(GuardOrders.release(player, converted).success(), "an owned member without an origin is released");
        a.check(GuardKind.of(duty(converted)) != GuardKind.STRAY && duty(converted).commander().isEmpty()
                        && duty(converted).membership().settlement().equals(Optional.of(s.id())),
                "it stays in S as an unowned member, not a stray (decision 10): " + duty(converted));
        a.check(a.data().members(s.id()).stream().anyMatch(e -> e.guard().equals(converted.getUUID()) && e.owner().isEmpty()),
                "the roster keeps it as an unowned member of S");
        a.check(Recruiting.emeralds(player) == 40 - 8 - 8, "no refund: " + Recruiting.emeralds(player));
        a.finish();
    }

    /** {@code /garrison release} follows the same rule; a village guard it reaches stays in its village. */
    private static void releaseCommand(M3aArena a) {
        Settlement s = settlement(a, a.ground(0, 0));
        ServerPlayer player = survivor(a, a.ground(1, 1), 200, 20);
        Guard back = guard(a, a.ground(3, 2), memberOf(s));
        Guard toStray = guard(a, a.ground(-3, 2), GuardDuty.UNASSIGNED.withCommander(Optional.of(player.getUUID())));
        Guard village = guard(a, a.ground(5, 2), memberOf(s).withRole(GuardRole.STAY)
                .withHome(Optional.of(GlobalPos.of(a.level.dimension(), a.ground(5, 2)))));
        a.check(Recruiting.recruit(player, back).success(), "recruited");
        var server = a.level.getServer();
        for (Guard g : List.of(back, toStray, village)) {
            server.getCommands().performPrefixedCommand(server.createCommandSourceStack()
                    .withPermission(LevelBasedPermissionSet.GAMEMASTER).withSuppressedOutput(), "garrison release " + g.getStringUUID());
        }
        a.check(GuardKind.of(duty(back)) == GuardKind.VILLAGE && duty(back).membership().settlement().equals(Optional.of(s.id())),
                "the recruited guard goes back to S: " + duty(back));
        a.check(GuardKind.of(duty(toStray)) == GuardKind.STRAY, "a personal guard without an origin becomes a stray: " + duty(toStray));
        a.check(GuardKind.of(duty(village)) == GuardKind.VILLAGE && duty(village).role() == GuardRole.UNASSIGNED,
                "a village guard stays in its village, without its duty: " + duty(village));
        a.check(Recruiting.emeralds(player) == 12, "no refund");
        a.finish();
    }
}

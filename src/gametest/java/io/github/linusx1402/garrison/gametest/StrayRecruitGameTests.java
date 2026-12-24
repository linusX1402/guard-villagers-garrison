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
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Phase 3 "Personal guards and strays" (M3c-S1): recruiting a stray for the flat {@code strayRecruitCost} and a free
 * personal slot, without reputation or rank, through the board and Guard Orders paths of {@link ServerHandlers}; the
 * refusals; the per-viewer offer in both snapshots; creative; and release of a recruited stray (no origin: a stray again).
 */
// Dedicated-server dist only: the integrated server of runClient would otherwise sync these tests to the client and fail the join.
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class StrayRecruitGameTests {
    private static final int Z = -132_000;
    private static final String ORDER = "message.guardvillagersgarrison.order.";
    private static final String NET = "message.guardvillagersgarrison.net.";

    private StrayRecruitGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        M3aArena.register(event, "stray_recruit_ok", 100, -90_000, Z, StrayRecruitGameTests::recruitOk);
        M3aArena.register(event, "stray_recruit_refusals", 100, -92_000, Z, StrayRecruitGameTests::refusals);
        M3aArena.register(event, "stray_recruit_snapshot", 200, -94_000, Z, StrayRecruitGameTests::snapshot);
        M3aArena.register(event, "stray_recruit_creative", 100, -96_000, Z, StrayRecruitGameTests::creative);
        M3aArena.register(event, "stray_recruit_release", 100, -98_000, Z, StrayRecruitGameTests::release);
        M3aArena.register(event, "stray_recruit_gear_surcharge", 100, -100_000, Z, StrayRecruitGameTests::gearSurcharge);
    }

    // ---- helpers --------------------------------------------------------------------------------------------

    private static Settlement settlement(M3aArena a, BlockPos centre) {
        Settlement s = a.data().registerSettlement(SettlementKind.BOARD, a.level.dimension(), centre, 1);
        a.onRelease(() -> a.data().removeSettlement(s.id()));
        return s;
    }

    private static BlockPos board(M3aArena a, Settlement s, BlockPos pos) {
        a.level.setBlock(pos, ModBlocks.GARRISON_BOARD.get().defaultBlockState(), 3);
        a.data().bind(a.level.dimension(), pos, s.id());
        a.onRelease(() -> a.level.removeBlock(pos, false));
        return pos;
    }

    private static Guard guard(M3aArena a, BlockPos pos, GuardDuty duty) {
        Guard guard = a.guard(pos, duty, true);
        Rosters.update(guard);
        return guard;
    }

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

    private static String resultKey(List<CustomPacketPayload> got) {
        ActionResultPayload r = lastResult(got);
        return r == null ? "none" : (r.success() ? "ok:" : "") + key(r.message());
    }

    private static void recruit(ServerPlayer player, int entityId, Optional<BlockPos> board) {
        ServerHandlers.onGuardAction(player, new GuardActionPayload(entityId, board, new GuardAction.Recruit()));
    }

    private static boolean onRoster(List<RosterEntry> entries, Guard guard) {
        return entries.stream().anyMatch(e -> e.guard().equals(guard.getUUID()));
    }

    /** Owned by {@code player}, no member, no origin, STAY where it stood, on the personal roster. */
    private static void recruitedStray(M3aArena a, Guard guard, ServerPlayer player, BlockPos stood) {
        GuardDuty d = duty(guard);
        a.check(d.owner().equals(Optional.of(player.getUUID())) && !d.membership().isMember()
                && d.membership().origin().isEmpty(), "owned, no member, no origin: " + d);
        a.check(d.role() == GuardRole.STAY && d.home().equals(Optional.of(GlobalPos.of(a.level.dimension(), stood)))
                && d.territoryId().isEmpty() && d.leader().isEmpty(), "stays where it stands: " + d);
        a.check(GuardKind.of(d) == GuardKind.PERSONAL, "a personal guard");
        a.check(onRoster(a.data().personalGuards(player.getUUID()), guard)
                && a.data().rosterEntry(guard.getUUID()).flatMap(RosterEntry::origin).isEmpty(),
                "on the player's personal roster without an origin");
    }

    private static GuardOrdersViewPayload lastView(List<CustomPacketPayload> got) {
        return got.stream().filter(GuardOrdersViewPayload.class::isInstance).map(GuardOrdersViewPayload.class::cast)
                .reduce((x, y) -> y).orElse(null);
    }

    // ---- tests ----------------------------------------------------------------------------------------------

    /**
     * Board path through {@code ServerHandlers.onGuardAction}: a stray 10 blocks away, a viewer with no rank and 0
     * reputation, 6 emeralds. A second stray, released earlier with an origin, loses it (Guard Orders path).
     */
    private static void recruitOk(M3aArena a) {
        Settlement s = settlement(a, a.ground(0, 0));
        BlockPos boardPos = board(a, s, a.ground(0, 0));
        ServerPlayer player = survivor(a, a.ground(1, 1), 0, 6);
        List<CustomPacketPayload> got = listen(player);
        BlockPos stood = a.ground(11, 1);
        Guard stray = guard(a, stood, GuardDuty.UNASSIGNED);

        recruit(player, stray.getId(), Optional.of(boardPos));
        a.check(resultKey(got).equals("ok:" + NET + "recruited") && args(lastResult(got).message())[0].equals(6),
                "recruited for 6: " + resultKey(got));
        recruitedStray(a, stray, player, stood);
        a.check(Recruiting.emeralds(player) == 0, "6 emeralds taken: " + Recruiting.emeralds(player));
        a.check(a.data().ownedFrom(player.getUUID(), s.id()) == 0, "counts towards no settlement's cost");

        player.getInventory().add(new ItemStack(Items.EMERALD, 6));
        BlockPos stood2 = a.ground(3, -2);
        Guard withOrigin = guard(a, stood2, GuardDuty.UNASSIGNED.withMembership(Membership.NONE.withOrigin(Optional.of(s.id()))));
        recruit(player, withOrigin.getId(), Optional.empty()); // Guard Orders path: within 8 blocks
        a.check(resultKey(got).equals("ok:" + NET + "recruited"), "a stray with an old origin is recruited: " + resultKey(got));
        recruitedStray(a, withOrigin, player, stood2);
        a.check(Recruiting.emeralds(player) == 0, "flat 6 again, no step");
        a.finish();
    }

    /** Too few emeralds, no slot, a pending village guard, an unloaded stray: each refused, nothing changes. */
    private static void refusals(M3aArena a) {
        Guard stray = guard(a, a.ground(3, 2), GuardDuty.UNASSIGNED);

        ServerPlayer poor = survivor(a, a.ground(1, 1), 0, 5);
        refused(a, poor, stray, ORDER + "recruit_emeralds", 5);
        List<CustomPacketPayload> got = listen(poor);
        recruit(poor, stray.getId(), Optional.empty());
        Object[] args = lastResult(got) == null ? new Object[0] : args(lastResult(got).message());
        a.check(args.length == 2 && args[0].equals(6) && args[1].equals(5), "cost 6, have 5: " + List.of(args));

        ServerPlayer full = survivor(a, a.ground(1, 1), 0, 20);
        guard(a, a.ground(5, 2), GuardDuty.UNASSIGNED.withCommander(Optional.of(full.getUUID())));
        int before = GarrisonConfig.PERSONAL_GUARD_CAP.get();
        GarrisonConfig.PERSONAL_GUARD_CAP.set(1);
        try {
            refused(a, full, stray, ORDER + "recruit_slot", 20);
        } finally {
            GarrisonConfig.PERSONAL_GUARD_CAP.set(before);
        }

        ServerPlayer rich = survivor(a, a.ground(1, 1), 0, 20);
        Guard pending = guard(a, a.ground(3, -2), GuardDuty.UNASSIGNED.withMembership(Membership.PENDING_VILLAGE));
        a.check(SnapshotFactory.orders(rich, pending).guard().status().recruit().reason() == Reason.NONE,
                "a pending village guard has no Recruit card");
        a.check(!Recruiting.offered(rich, pending), "not offered");
        refused(a, rich, pending, ORDER + "recruit_not_recruitable", 20);

        Guard gone = guard(a, a.ground(-3, 2), GuardDuty.UNASSIGNED);
        int goneId = gone.getId();
        gone.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
        List<CustomPacketPayload> heard = listen(rich);
        recruit(rich, goneId, Optional.empty());
        a.check(resultKey(heard).equals(NET + "unknown_guard"), "an unloaded stray cannot be targeted: " + resultKey(heard));
        a.check(Recruiting.emeralds(rich) == 20 && a.data().personalGuards(rich.getUUID()).isEmpty(), "nothing changes");
        a.finish();
    }

    private static void refused(M3aArena a, ServerPlayer player, Guard guard, String expected, int emeralds) {
        List<CustomPacketPayload> got = listen(player);
        GuardDuty before = duty(guard);
        recruit(player, guard.getId(), Optional.empty());
        a.check(resultKey(got).equals(expected), "expected " + expected + " but got " + resultKey(got));
        a.check(duty(guard).equals(before), expected + ": the guard is unchanged: " + duty(guard));
        a.check(Recruiting.emeralds(player) == emeralds, expected + ": no emeralds taken: " + Recruiting.emeralds(player));
    }

    /** Board entry offer (OK for 6, NO_EMERALDS with none), the Guard Orders view opens with it, a stray beyond 64 is not listed. */
    private static void snapshot(M3aArena a) {
        a.forceThen(a.corner.offset(100, 0, 0), () -> {
            Settlement s = settlement(a, a.ground(0, 0));
            ServerPlayer viewer = survivor(a, a.ground(1, 1), 0, 6);
            ServerPlayer broke = survivor(a, a.ground(1, 1), 0, 0);
            Guard near = guard(a, a.ground(20, 0), GuardDuty.UNASSIGNED);
            Guard far = guard(a, a.ground(100, 0), GuardDuty.UNASSIGNED);

            BoardSnapshot board = SnapshotFactory.board(viewer, a.level, s);
            GuardEntry row = board.guards().stream().filter(g -> g.entityId() == near.getId()).findFirst().orElse(null);
            a.check(row != null && row.status().kind() == GuardKind.STRAY && row.status().orders() == 0, "the near stray is listed: " + row);
            GuardStatus.RecruitOffer offer = row.status().recruit();
            a.check(offer.reason() == Reason.OK && offer.cost() == 6 && offer.needed() == 0 && offer.reputation() == 0,
                    "OK for 6, no reputation shown: " + offer);
            GuardEntry brokeRow = SnapshotFactory.board(broke, a.level, s).guards().stream()
                    .filter(g -> g.entityId() == near.getId()).findFirst().orElse(null);
            a.check(brokeRow != null && brokeRow.status().recruit().reason() == Reason.NO_EMERALDS
                    && brokeRow.status().recruit().emeralds() == 0, "0 emeralds: NO_EMERALDS: " + brokeRow);
            a.check(board.guards().stream().noneMatch(g -> g.entityId() == far.getId()) && !SnapshotFactory.listedOnBoard(viewer, s, far),
                    "the far stray is not listed");

            Guard close = guard(a, a.ground(3, 2), GuardDuty.UNASSIGNED);
            List<CustomPacketPayload> got = listen(viewer);
            GuardScreens.open(viewer, close);
            a.check(viewer.containerMenu instanceof GuardMenu, "the guard screen of a stray opens: " + got);
            GuardStatus status = ((GuardMenu) viewer.containerMenu).snapshot().guard().status();
            a.check(status.orders() == 0 && status.recruit().reason() == Reason.OK && status.recruit().cost() == 6,
                    "no orders, an active Recruit card for 6: " + status);
            a.finish();
        });
    }

    /** A geared stray costs more than a bare one: 6 + a crossbow (10%, rounded) is 7, and exactly that is charged. */
    private static void gearSurcharge(M3aArena a) {
        a.forceThen(a.corner.offset(100, 0, 0), () -> {
            ServerPlayer player = survivor(a, a.ground(1, 1), 0, 7);
            Guard bare = guard(a, a.ground(20, 0), GuardDuty.UNASSIGNED);
            Guard geared = guard(a, a.ground(24, 0), GuardDuty.UNASSIGNED);
            geared.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, new ItemStack(Items.CROSSBOW));
            a.check(Recruiting.offer(player, bare).cost() == 6, "bare stray costs 6: " + Recruiting.offer(player, bare));
            a.check(Recruiting.offer(player, geared).cost() == 7, "crossbow stray costs 7: " + Recruiting.offer(player, geared));
            Recruiting.Outcome out = Recruiting.recruit(player, geared);
            a.check(out.paid() == 7 && Recruiting.emeralds(player) == 0, "7 charged: " + out);
            a.finish();
        });
    }

    /** A creative player with no emeralds and no reputation recruits a stray for nothing. */
    private static void creative(M3aArena a) {
        ServerPlayer creative = player(a, a.ground(1, 1), GameType.CREATIVE, 0, 0);
        List<CustomPacketPayload> got = listen(creative);
        Guard stray = guard(a, a.ground(3, 2), GuardDuty.UNASSIGNED);
        a.check(SnapshotFactory.orders(creative, stray).guard().status().recruit().cost() == 0, "the card shows 0");
        recruit(creative, stray.getId(), Optional.empty());
        a.check(resultKey(got).equals("ok:" + NET + "recruited") && args(lastResult(got).message())[0].equals(0), "free: " + resultKey(got));
        recruitedStray(a, stray, creative, a.ground(3, 2));
        a.finish();
    }

    /** A recruited stray has no origin, so release makes it a stray again, off the roster. */
    private static void release(M3aArena a) {
        settlement(a, a.ground(0, 0)); // a settlement nearby must not catch it
        ServerPlayer player = survivor(a, a.ground(1, 1), 0, 6);
        a.data().updateStanding(player.getUUID(), st -> st.withCommander(true));
        Guard stray = guard(a, a.ground(3, 2), GuardDuty.UNASSIGNED);
        a.check(Recruiting.recruit(player, stray).success(), "recruited");
        a.check(GuardOrders.release(player, stray).success(), "released");
        GuardDuty d = duty(stray);
        a.check(GuardKind.of(d) == GuardKind.STRAY && d.owner().isEmpty() && d.membership().origin().isEmpty()
                && d.role() == GuardRole.UNASSIGNED, "a stray again: " + d);
        a.check(a.data().rosterEntry(stray.getUUID()).isEmpty() && a.data().personalGuards(player.getUUID()).isEmpty(), "off the roster");
        a.check(Recruiting.emeralds(player) == 0, "no refund");
        a.finish();
    }
}

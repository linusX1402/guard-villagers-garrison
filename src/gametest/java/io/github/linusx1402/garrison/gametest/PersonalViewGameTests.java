package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.ai.Rosters;
import io.github.linusx1402.garrison.command.Authority;
import io.github.linusx1402.garrison.command.CampService;
import io.github.linusx1402.garrison.command.GuardOrders;
import io.github.linusx1402.garrison.command.PersonalService;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.GuardKind;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.Membership;
import io.github.linusx1402.garrison.model.RosterEntry;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.model.SettlementKind;
import io.github.linusx1402.garrison.network.ActionResultPayload;
import io.github.linusx1402.garrison.network.FollowState;
import io.github.linusx1402.garrison.network.GarrisonNetwork;
import io.github.linusx1402.garrison.network.PersonalAction;
import io.github.linusx1402.garrison.network.PersonalActionPayload;
import io.github.linusx1402.garrison.network.PersonalRow;
import io.github.linusx1402.garrison.network.PersonalSnapshots;
import io.github.linusx1402.garrison.network.PersonalView;
import io.github.linusx1402.garrison.network.PersonalViewPayload;
import io.github.linusx1402.garrison.network.ServerHandlers;
import io.github.linusx1402.garrison.registry.ModBlocks;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.level.Level;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.GuardEntityType;
import tallestegg.guardvillagers.common.entities.Guard;

/** M4-S4: the Personal Guards view (what it lists, from where) and the actions of the Personal Guards screen. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class PersonalViewGameTests {
    private static final int Z = -172_000;
    private static final String P = "message.guardvillagersgarrison.personal.";
    private static final String NET = "message.guardvillagersgarrison.net.";
    private static final String ORDER = "message.guardvillagersgarrison.order.";
    private static final String CAMP = "message.guardvillagersgarrison.camp.";

    private PersonalViewGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        M3aArena.register(event, "personal_view_lists_own_only", 100, 0, Z, PersonalViewGameTests::listsOwnOnly);
        M3aArena.register(event, "personal_view_unloaded_from_roster", 100, 2_000, Z, PersonalViewGameTests::unloadedFromRoster);
        M3aArena.register(event, "personal_follow_stay_camp_actions", 200, 4_000, Z, PersonalViewGameTests::followStayCamp);
        M3aArena.register(event, "personal_follow_other_level_refused", 400, 6_000, Z, PersonalViewGameTests::followOtherLevel);
        M3aArena.register(event, "personal_recall_all_counts", 200, 8_000, Z, PersonalViewGameTests::recallAll);
        M3aArena.register(event, "personal_follow_all_toggle", 200, 22_000, Z, PersonalViewGameTests::followAllToggle);
        M3aArena.register(event, "personal_dismiss_rename_without_rank", 200, 10_000, Z, PersonalViewGameTests::dismissWithoutRank);
        M3aArena.register(event, "personal_move_in_requires_board", 200, 12_000, Z, PersonalViewGameTests::moveInRequiresBoard);
        M3aArena.register(event, "personal_move_out_from_anywhere", 200, 14_000, Z, PersonalViewGameTests::moveOutFromAnywhere);
        M3aArena.register(event, "personal_foreign_uuid_refused", 200, 16_000, Z, PersonalViewGameTests::foreignUuidRefused);
        M3aArena.register(event, "personal_refresh_rate_limited", 200, 18_000, Z, PersonalViewGameTests::refreshRateLimited);
        M3aArena.register(event, "personal_view_over_cap", 100, 20_000, Z, PersonalViewGameTests::overCap);
        M3aArena.register(event, "personal_multi_counts_per_guard", 200, 24_000, Z, PersonalViewGameTests::multiOrdersCountPerGuard);
        M3aArena.register(event, "personal_multi_dismiss_without_rank", 200, 26_000, Z, PersonalViewGameTests::multiDismissWithoutRank);
        M3aArena.register(event, "personal_multi_unfollow_only_following", 200, 28_000, Z, PersonalViewGameTests::multiUnfollowOnlyFollowing);
        M3aArena.register(event, "personal_multi_move_out_cap_midway", 200, 30_000, Z, PersonalViewGameTests::multiMoveOutCapMidway);
    }

    // ---- helpers --------------------------------------------------------------------------------------------------

    private static ServerPlayer player(M3aArena a, BlockPos at, boolean rank) {
        ServerPlayer player = a.player(at, rank);
        player.setPos(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        player.setOnGround(true);
        return player;
    }

    private static List<CustomPacketPayload> listen(ServerPlayer player) {
        List<CustomPacketPayload> got = new ArrayList<>();
        GarrisonNetwork.intercept(player.getUUID(), got::add);
        return got;
    }

    private static Guard personal(M3aArena a, BlockPos pos, ServerPlayer owner) {
        Guard guard = a.guard(pos, GuardDuty.UNASSIGNED.withCommander(Optional.of(owner.getUUID())), true);
        Rosters.update(guard);
        a.onRelease(() -> a.data().removeRoster(guard.getUUID()));
        return guard;
    }

    /** A roster entry with no guard behind it (an unloaded guard), at a position nothing loads. */
    private static RosterEntry rosterOnly(M3aArena a, ServerPlayer owner, String name, BlockPos far, boolean following) {
        RosterEntry entry = new RosterEntry(UUID.randomUUID(), name, Optional.of(owner.getUUID()), Optional.empty(), GuardRole.STAY,
                Optional.empty(), GlobalPos.of(a.level.dimension(), far), 0L, 0L, false, following);
        a.data().putRoster(entry);
        a.onRelease(() -> a.data().removeRoster(entry.guard()));
        return entry;
    }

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

    private static String keyOf(Component message) {
        return message.getContents() instanceof TranslatableContents t ? t.getKey() : message.getString();
    }

    private static ActionResultPayload lastResult(List<CustomPacketPayload> box) {
        for (int i = box.size() - 1; i >= 0; i--) if (box.get(i) instanceof ActionResultPayload r) return r;
        return null;
    }

    /** "ok" or the key of the refusal of the last result, "none" when no result came. */
    private static String result(List<CustomPacketPayload> box) {
        ActionResultPayload r = lastResult(box);
        if (r == null) return "none";
        return r.success() ? "ok" : keyOf(r.message());
    }

    private static PersonalView lastView(List<CustomPacketPayload> box) {
        for (int i = box.size() - 1; i >= 0; i--) if (box.get(i) instanceof PersonalViewPayload v) return v.view();
        return null;
    }

    private static int views(List<CustomPacketPayload> box) {
        return (int) box.stream().filter(p -> p instanceof PersonalViewPayload).count();
    }

    private static void act(ServerPlayer player, PersonalAction action) {
        ServerHandlers.onPersonalAction(player, new PersonalActionPayload(action));
    }

    private static PersonalRow row(PersonalView view, Guard guard) {
        return view.personal().stream().filter(r -> r.guard().equals(guard.getUUID())).findFirst().orElse(null);
    }

    private static GuardDuty duty(Guard guard) {
        return M3aArena.duty(guard);
    }

    // ---- tests ----------------------------------------------------------------------------------------------------

    private static void listsOwnOnly(M3aArena a) {
        ServerPlayer mine = player(a, a.ground(2, 2), false);
        ServerPlayer other = player(a, a.ground(3, 3), false);
        Guard g1 = personal(a, a.ground(4, 4), mine);
        Guard g2 = personal(a, a.ground(5, 5), mine);
        Guard foreign = personal(a, a.ground(6, 6), other);
        Settlement s = settlement(a, a.ground(0, 0));
        Guard member = a.guard(a.ground(7, 7), GuardDuty.UNASSIGNED.withCommander(Optional.of(mine.getUUID()))
                .withMembership(Membership.NONE.joined(s.id(), 1L)), true);
        Rosters.update(member);
        a.onRelease(() -> a.data().removeRoster(member.getUUID()));
        Guard stray = a.guard(a.ground(8, 8), GuardDuty.UNASSIGNED, true);

        PersonalView view = PersonalSnapshots.of(mine);
        a.check(view.personal().size() == 2 && row(view, g1) != null && row(view, g2) != null, "my two personal guards: " + view.personal().size());
        a.check(view.personal().stream().noneMatch(r -> r.guard().equals(foreign.getUUID()) || r.guard().equals(stray.getUUID())),
                "no foreign guard, no stray in my list");
        a.check(view.settlementOwned().size() == 1 && view.settlementOwned().getFirst().guard().equals(member.getUUID())
                && view.settlementOwned().getFirst().kind() == GuardKind.SETTLEMENT_OWNED, "my settlement guard in its own section");
        a.check(view.personalCount() == 2 && view.settlementOwnedCount() == 1, "counts: " + view.personalCount() + "/" + view.settlementOwnedCount());
        a.check(row(view, g1).loaded() && row(view, g1).entityId() == g1.getId() && row(view, g1).maySimple(), "a loaded row has its entity id and orders");
        a.check(row(view, g1).mayFull(), "P1: the owner of a personal guard may rename and dismiss it without the rank");
        PersonalView theirs = PersonalSnapshots.of(other);
        a.check(theirs.personal().size() == 1 && theirs.personal().getFirst().guard().equals(foreign.getUUID()) && theirs.settlementOwned().isEmpty(),
                "the other player sees only theirs");
        a.finish();
    }

    private static void unloadedFromRoster(M3aArena a) {
        ServerPlayer owner = player(a, a.ground(2, 2), false);
        BlockPos far = new BlockPos(a.corner.getX() + 400_000, 70, a.corner.getZ());
        RosterEntry entry = rosterOnly(a, owner, "Ghost", far, true);
        a.check(!a.level.isLoaded(far), "the chunk is not loaded before");
        PersonalView view = PersonalSnapshots.of(owner);
        PersonalRow r = view.personal().stream().filter(x -> x.guard().equals(entry.guard())).findFirst().orElse(null);
        a.check(r != null, "an entry without a guard is listed");
        a.check(!r.loaded() && r.entityId() == -1, "not loaded, no entity id");
        a.check(r.lastPos().equals(entry.lastPos()) && r.name().equals("Ghost"), "the roster's position and name: " + r.lastPos());
        a.check(r.savedFollowing() && r.follow() == FollowState.NONE, "following only as the saved label");
        a.check(!r.maySimple() && !r.mayFull(), "no orders for an unloaded guard");
        a.check(r.distance() > 399_000, "distance from the roster position: " + r.distance());
        a.check(!a.level.isLoaded(far), "building the view loaded no chunk");
        a.finish();
    }

    private static void followStayCamp(M3aArena a) {
        ServerPlayer owner = player(a, a.ground(2, 2), false);
        List<CustomPacketPayload> box = listen(owner);
        a.onRelease(() -> a.data().removeCamp(owner.getUUID()));
        Guard guard = personal(a, a.ground(14, 4), owner);

        act(owner, new PersonalAction.Follow(guard.getUUID()));
        a.check(result(box).equals("ok") && guard.isFollowing() && duty(guard).leader().equals(Optional.of(owner.getUUID())),
                "follows from 12 blocks away, no rank needed: " + result(box));
        a.check(row(lastView(box), guard).follow() == FollowState.FOLLOWING_YOU, "the pushed view says following you");
        act(owner, new PersonalAction.Unfollow(guard.getUUID()));
        a.check(result(box).equals("ok") && !guard.isFollowing() && duty(guard).leader().isEmpty(), "unfollow: " + result(box));
        act(owner, new PersonalAction.Stay(guard.getUUID()));
        a.check(result(box).equals("ok") && duty(guard).role() == GuardRole.STAY, "stay: " + result(box));

        act(owner, new PersonalAction.GuardCamp(guard.getUUID(), Optional.empty()));
        a.check(result(box).equals(CAMP + "no_camp_for_guard"), "no camp yet: " + result(box));
        a.check(CampService.setUp(owner).success(), "set up camp");
        a.check(CampService.addPost(owner, a.ground(5, 2), "").success(), "post");
        UUID post = a.data().camp(owner.getUUID()).orElseThrow().posts().getFirst().id();
        act(owner, new PersonalAction.GuardCamp(guard.getUUID(), Optional.empty()));
        a.check(result(box).equals("ok") && duty(guard).role() == GuardRole.CAMP, "guard the camp area: " + result(box));
        act(owner, new PersonalAction.GuardCamp(guard.getUUID(), Optional.of(post)));
        a.check(result(box).equals("ok") && duty(guard).role() == GuardRole.CAMP_POST && duty(guard).postId().equals(Optional.of(post)), "a camp post");
        PersonalRow r = row(lastView(box), guard);
        a.check(r.role() == GuardRole.CAMP_POST && r.place().equals("Camp post 1"), "the row names the post: " + r.place());
        a.check(lastView(box).camp().isPresent() && lastView(box).camp().get().posts().size() == 1, "the view carries the camp for the map");

        act(owner, new PersonalAction.Rename(guard.getUUID(), "Rex"));
        a.check(result(box).equals("ok") && guard.getCustomName() != null && guard.getCustomName().getString().equals("Rex"), "P1: rename without the rank: " + result(box));
        a.check(row(lastView(box), guard).name().equals("Rex"), "the view shows the new name");
        a.finish();
    }

    /** The Nether, when this test server has it: a guard there cannot be told to follow a player in the overworld. */
    private static void followOtherLevel(M3aArena a) {
        ServerLevel nether = a.level.getServer().getLevel(Level.NETHER);
        a.check(PersonalService.otherLevel(a.level, a.level) == false, "the same level is not another");
        if (nether == null) {
            // This harness has one level: the level rule itself is all there is to check.
            Level fake = a.level.getServer().getLevel(Level.END);
            a.check(fake == null || PersonalService.otherLevel(a.level, fake), "another level is another level");
            a.finish();
            return;
        }
        a.check(PersonalService.otherLevel(a.level, nether), "the Nether is another level");
        ServerPlayer owner = player(a, a.ground(2, 2), false);
        List<CustomPacketPayload> box = listen(owner);
        BlockPos spot = new BlockPos(a.corner.getX() / 8, 70, a.corner.getZ() / 8);
        int cx = spot.getX() >> 4;
        int cz = spot.getZ() >> 4;
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) nether.setChunkForced(cx + x, cz + z, true);
        Guard[] guard = new Guard[1];
        a.onRelease(() -> {
            if (guard[0] != null) {
                a.data().removeRoster(guard[0].getUUID());
                guard[0].discard();
            }
            for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) nether.setChunkForced(cx + x, cz + z, false);
        });
        a.helper.startSequence().thenWaitUntil(() -> a.check(nether.isPositionEntityTicking(spot), "nether chunks tick")).thenExecute(() -> a.guarded(() -> {
            Guard g = GuardEntityType.GUARD.get().create(nether, EntitySpawnReason.COMMAND);
            g.setPos(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5);
            g.setPersistenceRequired();
            g.setNoAi(true);
            g.setData(io.github.linusx1402.garrison.registry.ModAttachments.GUARD_DUTY,
                    GuardDuty.UNASSIGNED.withCommander(Optional.of(owner.getUUID())));
            nether.addFreshEntity(g);
            guard[0] = g;
            Rosters.update(g);
            act(owner, new PersonalAction.Follow(g.getUUID()));
            a.check(result(box).equals(P + "other_dimension") && !g.isFollowing(), "follow across levels refused: " + result(box));
            act(owner, new PersonalAction.Unfollow(g.getUUID()));
            a.check(result(box).equals("ok"), "unfollow works at any distance: " + result(box));
            act(owner, new PersonalAction.RecallAll());
            a.check(result(box).startsWith("message") && !g.isFollowing(), "recall skips a guard in another level");
            a.finish();
        }));
    }

    private static void recallAll(M3aArena a) {
        ServerPlayer owner = player(a, a.ground(2, 2), false);
        ServerPlayer empty = player(a, a.ground(3, 3), false);
        List<CustomPacketPayload> box = listen(owner);
        List<CustomPacketPayload> emptyBox = listen(empty);
        act(empty, new PersonalAction.RecallAll());
        a.check(result(emptyBox).equals(P + "no_guards"), "no guards: " + result(emptyBox));

        Guard near = personal(a, a.ground(4, 4), owner);
        Guard far = personal(a, a.ground(14, 4), owner);
        rosterOnly(a, owner, "Ghost", new BlockPos(a.corner.getX() + 300_000, 70, a.corner.getZ()), false);
        Settlement s = settlement(a, a.ground(0, 0));
        Guard member = a.guard(a.ground(6, 6), GuardDuty.UNASSIGNED.withCommander(Optional.of(owner.getUUID()))
                .withMembership(Membership.NONE.joined(s.id(), 1L)), true);
        Rosters.update(member);
        a.onRelease(() -> a.data().removeRoster(member.getUUID()));

        act(owner, new PersonalAction.RecallAll());
        ActionResultPayload r = lastResult(box);
        a.check(r != null && r.success(), "recall succeeded: " + result(box));
        TranslatableContents t = (TranslatableContents) r.message().getContents();
        a.check(t.getKey().equals(P + "recall_all") && t.getArgs()[0].equals(2) && t.getArgs()[1].equals(1),
                "2 follow, 1 could not (the unloaded one): " + java.util.Arrays.toString(t.getArgs()));
        a.check(near.isFollowing() && far.isFollowing(), "both loaded guards follow, at any distance");
        a.check(!member.isFollowing(), "a settlement guard is not recalled");
        a.finish();
    }

    /** P5: FollowAll(true) makes every loaded personal guard follow, FollowAll(false) stops those that follow the sender. */
    private static void followAllToggle(M3aArena a) {
        ServerPlayer owner = player(a, a.ground(2, 2), false);
        List<CustomPacketPayload> box = listen(owner);
        Guard one = personal(a, a.ground(4, 4), owner);
        Guard two = personal(a, a.ground(14, 4), owner);
        Guard idle = personal(a, a.ground(6, 6), owner);
        act(owner, new PersonalAction.FollowAll(false));
        a.check(result(box).equals(P + "none_following"), "nobody follows yet: " + result(box));
        a.check(a.data().personalGuards(owner.getUUID()).size() == 3, "three personal guards");
        act(owner, new PersonalAction.FollowAll(true));
        a.check(result(box).equals("ok") && one.isFollowing() && two.isFollowing() && idle.isFollowing(), "all follow: " + result(box));
        a.check(GuardOrders.stopFollowing(owner, idle).success() && !idle.isFollowing(), "one stops on its own");
        act(owner, new PersonalAction.FollowAll(false));
        ActionResultPayload r = lastResult(box);
        a.check(r != null && r.success(), "stop succeeded: " + result(box));
        TranslatableContents t = (TranslatableContents) r.message().getContents();
        a.check(t.getKey().equals(P + "unfollow_all") && t.getArgs()[0].equals(2) && t.getArgs()[1].equals(0),
                "2 stopped, none failed (the one that stopped is not counted): " + java.util.Arrays.toString(t.getArgs()));
        a.check(!one.isFollowing() && !two.isFollowing(), "both stopped following");
        a.check(duty(one).leader().isEmpty() && duty(two).leader().isEmpty(), "no leader left");
        a.finish();
    }

    private static void dismissWithoutRank(M3aArena a) {
        ServerPlayer owner = player(a, a.ground(2, 2), false);
        List<CustomPacketPayload> box = listen(owner);
        Guard guard = personal(a, a.ground(4, 4), owner);
        a.check(!Authority.hasRank(a.level.getServer(), owner.getUUID()), "the owner has no rank");
        act(owner, new PersonalAction.Dismiss(guard.getUUID()));
        a.check(result(box).equals("ok"), "P1: dismiss without the rank: " + result(box));
        a.check(duty(guard).owner().isEmpty() && io.github.linusx1402.garrison.command.Authority.kindOf(guard) == GuardKind.STRAY, "it is a stray now");
        a.check(a.data().rosterEntry(guard.getUUID()).isEmpty(), "it left the roster");
        a.check(row(lastView(box), guard) == null && lastView(box).personalCount() == 0, "the pushed view no longer lists it");
        a.finish();
    }

    // ---- P6: one order for several guards ---------------------------------------------------------------------------

    private static void multiOrdersCountPerGuard(M3aArena a) {
        ServerPlayer owner = player(a, a.ground(2, 2), false);
        ServerPlayer other = player(a, a.ground(3, 3), false);
        List<CustomPacketPayload> box = listen(owner);
        Guard g1 = personal(a, a.ground(4, 4), owner);
        Guard g2 = personal(a, a.ground(5, 5), owner);
        Guard foreign = personal(a, a.ground(6, 6), other);
        List<UUID> all = List.of(g1.getUUID(), g2.getUUID(), foreign.getUUID(), g1.getUUID());
        act(owner, new PersonalAction.Multi(all, PersonalAction.MultiOrder.STAY, Optional.empty()));
        a.check(result(box).equals("ok"), "stay for 2 of 3: " + result(box));
        a.check(duty(g1).role() == GuardRole.STAY && duty(g2).role() == GuardRole.STAY, "both own guards stay");
        a.check(duty(foreign).role() != GuardRole.STAY, "the foreign guard is untouched");
        PersonalService.Done done = PersonalService.multi(owner, all, PersonalAction.MultiOrder.STAY);
        a.check(done.message() != null && done.message().getContents() instanceof TranslatableContents t
                && t.getArgs().length == 3 && "2".equals(String.valueOf(t.getArgs()[0])) && "3".equals(String.valueOf(t.getArgs()[1])),
                "the text counts 2 of 3 (duplicates dropped)");
        a.check(!PersonalService.multi(owner, List.of(foreign.getUUID()), PersonalAction.MultiOrder.STAY).success(), "only a foreign id: failed");
        a.finish();
    }

    /** Three guards, only one follows: Unfollow counts 1 of 3, and 0 of 3 once none follows. */
    private static void multiUnfollowOnlyFollowing(M3aArena a) {
        ServerPlayer owner = player(a, a.ground(2, 2), false);
        Guard g1 = personal(a, a.ground(4, 4), owner);
        Guard g2 = personal(a, a.ground(5, 5), owner);
        Guard g3 = personal(a, a.ground(6, 6), owner);
        a.check(GuardOrders.follow(owner, g1).success(), "g1 follows");
        List<UUID> all = List.of(g1.getUUID(), g2.getUUID(), g3.getUUID());
        PersonalService.Done done = PersonalService.multi(owner, all, PersonalAction.MultiOrder.UNFOLLOW);
        a.check(done.success() && countsOf(done, "1", "3"), "unfollow counts 1 of 3: " + done.message());
        done = PersonalService.multi(owner, all, PersonalAction.MultiOrder.UNFOLLOW);
        a.check(!done.success() && countsOf(done, "0", "3"), "none following: 0 of 3: " + done.result().refusal());
        a.finish();
    }

    /** Personal cap 2 with one personal guard: of two members moving out only the first finds a slot. */
    private static void multiMoveOutCapMidway(M3aArena a) {
        Settlement s = settlement(a, a.ground(0, 0));
        ServerPlayer owner = player(a, a.ground(2, 2), false);
        int cap = GarrisonConfig.PERSONAL_GUARD_CAP.get();
        GarrisonConfig.PERSONAL_GUARD_CAP.set(2);
        a.onRelease(() -> GarrisonConfig.PERSONAL_GUARD_CAP.set(cap));
        personal(a, a.ground(3, 3), owner);
        List<UUID> members = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            Guard m = a.guard(a.ground(4 + i, 4), GuardDuty.UNASSIGNED.withCommander(Optional.of(owner.getUUID()))
                    .withMembership(Membership.NONE.joined(s.id(), 1L)), true);
            Rosters.update(m);
            a.onRelease(() -> a.data().removeRoster(m.getUUID()));
            members.add(m.getUUID());
        }
        PersonalService.Done done = PersonalService.multi(owner, members, PersonalAction.MultiOrder.MOVE_OUT);
        a.check(done.success() && countsOf(done, "1", "2"), "cap reached midway: 1 of 2: " + done.message());
        a.finish();
    }

    private static boolean countsOf(PersonalService.Done done, String ok, String total) {
        // The text the player gets: the message on success, the refusal when no guard took the order.
        Component text = done.success() ? done.message() : done.result().refusal();
        return text != null && text.getContents() instanceof TranslatableContents t
                && t.getArgs().length == 3 && ok.equals(String.valueOf(t.getArgs()[0])) && total.equals(String.valueOf(t.getArgs()[1]));
    }

    private static void multiDismissWithoutRank(M3aArena a) {
        ServerPlayer owner = player(a, a.ground(2, 2), false);
        List<CustomPacketPayload> box = listen(owner);
        Guard g1 = personal(a, a.ground(4, 4), owner);
        Guard g2 = personal(a, a.ground(5, 5), owner);
        a.check(!Authority.hasRank(a.level.getServer(), owner.getUUID()), "no rank");
        act(owner, new PersonalAction.Multi(List.of(g1.getUUID(), g2.getUUID()), PersonalAction.MultiOrder.DISMISS, Optional.empty()));
        a.check(result(box).equals("ok"), "P1: dismiss both without rank: " + result(box));
        a.check(Authority.kindOf(g1) == GuardKind.STRAY && Authority.kindOf(g2) == GuardKind.STRAY, "both are strays now");
        a.finish();
    }

    private static void moveInRequiresBoard(M3aArena a) {
        BlockPos boardAt = a.ground(0, 0);
        Settlement s = settlement(a, boardAt);
        BlockPos board = board(a, s, boardAt);
        ServerPlayer far = player(a, a.ground(14, 14), false);
        ServerPlayer near = player(a, a.ground(2, 2), false);
        List<CustomPacketPayload> farBox = listen(far);
        List<CustomPacketPayload> nearBox = listen(near);
        Guard farGuard = personal(a, a.ground(13, 13), far);
        Guard nearGuard = personal(a, a.ground(3, 2), near);

        a.check(PersonalSnapshots.of(far).nearBoard().isEmpty(), "no board in reach from 19 blocks");
        a.check(PersonalSnapshots.of(near).nearBoard().map(b -> b.pos().equals(board)).orElse(false), "the board is in reach from 3 blocks");
        act(far, new PersonalAction.MoveIn(farGuard.getUUID(), board));
        a.check(result(farBox).equals(NET + "too_far"), "far from the board: " + result(farBox));
        a.check(duty(farGuard).membership().settlement().isEmpty(), "nothing changed");
        act(near, new PersonalAction.MoveIn(nearGuard.getUUID(), board));
        a.check(result(nearBox).equals("ok"), "near the board: " + result(nearBox));
        a.check(duty(nearGuard).membership().settlement().equals(Optional.of(s.id())) && duty(nearGuard).owner().equals(Optional.of(near.getUUID())),
                "member and still owned");
        a.check(lastView(nearBox).personal().isEmpty() && lastView(nearBox).settlementOwned().size() == 1, "it moved to the settlement section");
        act(near, new PersonalAction.MoveIn(nearGuard.getUUID(), board));
        a.check(result(nearBox).equals(P + "settlement_guard"), "a member is not moved in twice: " + result(nearBox));
        a.finish();
    }

    private static void moveOutFromAnywhere(M3aArena a) {
        Settlement s = settlement(a, a.ground(0, 0));
        ServerPlayer owner = player(a, a.ground(14, 14), false);
        List<CustomPacketPayload> box = listen(owner);
        Guard member = a.guard(a.ground(1, 1), GuardDuty.UNASSIGNED.withCommander(Optional.of(owner.getUUID()))
                .withMembership(Membership.NONE.joined(s.id(), 1L)), true);
        Rosters.update(member);
        a.onRelease(() -> a.data().removeRoster(member.getUUID()));
        act(owner, new PersonalAction.Follow(member.getUUID()));
        a.check(result(box).equals(P + "settlement_guard"), "settlement guards are read-only: " + result(box));
        act(owner, new PersonalAction.MoveOut(member.getUUID()));
        a.check(result(box).equals("ok"), "move out from 19 blocks away, no board in reach: " + result(box));
        a.check(duty(member).membership().settlement().isEmpty() && duty(member).owner().equals(Optional.of(owner.getUUID())), "personal again");
        a.check(lastView(box).personalCount() == 1 && lastView(box).settlementOwnedCount() == 0, "counts moved");
        int cap = GarrisonConfig.PERSONAL_GUARD_CAP.get();
        GarrisonConfig.PERSONAL_GUARD_CAP.set(1);
        a.onRelease(() -> GarrisonConfig.PERSONAL_GUARD_CAP.set(cap));
        Guard second = a.guard(a.ground(2, 1), GuardDuty.UNASSIGNED.withCommander(Optional.of(owner.getUUID()))
                .withMembership(Membership.NONE.joined(s.id(), 1L)), true);
        Rosters.update(second);
        a.onRelease(() -> a.data().removeRoster(second.getUUID()));
        act(owner, new PersonalAction.MoveOut(second.getUUID()));
        a.check(result(box).equals(ORDER + "move_slot"), "no free personal slot: " + result(box));
        a.check(duty(second).membership().settlement().isPresent(), "it stays a member");
        a.finish();
    }

    private static void foreignUuidRefused(M3aArena a) {
        ServerPlayer mine = player(a, a.ground(2, 2), true);
        ServerPlayer other = player(a, a.ground(3, 3), true);
        List<CustomPacketPayload> box = listen(mine);
        Guard foreign = personal(a, a.ground(5, 5), other);
        Guard stray = a.guard(a.ground(6, 6), GuardDuty.UNASSIGNED, true);
        GuardDuty before = duty(foreign);
        GuardDuty strayBefore = duty(stray);
        List<PersonalAction> attempts = List.of(new PersonalAction.Follow(foreign.getUUID()), new PersonalAction.Unfollow(foreign.getUUID()),
                new PersonalAction.Stay(foreign.getUUID()), new PersonalAction.GuardCamp(foreign.getUUID(), Optional.empty()),
                new PersonalAction.MoveOut(foreign.getUUID()), new PersonalAction.Dismiss(foreign.getUUID()),
                new PersonalAction.Rename(foreign.getUUID(), "Mine"), new PersonalAction.Follow(stray.getUUID()),
                new PersonalAction.Dismiss(stray.getUUID()), new PersonalAction.Follow(UUID.randomUUID()),
                new PersonalAction.MoveIn(foreign.getUUID(), a.ground(5, 5)));
        for (PersonalAction attempt : attempts) {
            box.clear();
            act(mine, attempt);
            String got = result(box);
            boolean refused = got.equals(NET + "unknown_guard") || got.equals(NET + "no_board");
            a.check(refused, attempt + " refused cleanly: " + got);
            a.check(lastView(box) == null, "a refusal pushes no view: " + attempt);
        }
        a.check(duty(foreign).equals(before) && duty(stray).equals(strayBefore) && !foreign.isFollowing(), "nothing changed");
        a.check(a.data().rosterEntry(foreign.getUUID()).map(e -> e.owner().equals(Optional.of(other.getUUID()))).orElse(false), "still the other's");
        a.finish();
    }

    private static void refreshRateLimited(M3aArena a) {
        ServerPlayer owner = player(a, a.ground(2, 2), false);
        List<CustomPacketPayload> box = listen(owner);
        for (int i = 0; i < 12; i++) act(owner, new PersonalAction.Refresh());
        a.check(views(box) == 4, "a burst of 4 views, the rest dropped: " + views(box));
        a.check(lastResult(box) == null, "a limited refresh is dropped silently, no answer");
        a.later(45, () -> {
            int before = views(box);
            for (int i = 0; i < 12; i++) act(owner, new PersonalAction.Refresh());
            int gained = views(box) - before;
            a.check(gained >= 1 && gained <= 3, "about one per second comes back: " + gained);
            a.check(lastResult(box) == null, "still no answer to a limited refresh");
            a.finish();
        });
    }

    private static void overCap(M3aArena a) {
        ServerPlayer owner = player(a, a.ground(2, 2), false);
        int cap = GarrisonConfig.PERSONAL_GUARD_CAP.get();
        try {
            GarrisonConfig.PERSONAL_GUARD_CAP.set(8);
            for (int i = 0; i < 9; i++) rosterOnly(a, owner, "G" + i, new BlockPos(a.corner.getX() + 300_000 + i, 70, a.corner.getZ()), false);
            PersonalView view = PersonalSnapshots.of(owner);
            a.check(view.personalCount() == 9 && view.personalCap() == 8 && view.personal().size() == 9,
                    "9 of 8 renders and counts right: " + view.personalCount() + "/" + view.personalCap() + " rows " + view.personal().size());
        } finally {
            GarrisonConfig.PERSONAL_GUARD_CAP.set(cap);
        }
        a.finish();
    }
}

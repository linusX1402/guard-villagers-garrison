package io.github.linusx1402.garrison.gametest;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.command.SettlementService;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.AreaEntry;
import io.github.linusx1402.garrison.model.CircleArea;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.PatrolRoute;
import io.github.linusx1402.garrison.model.Post;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.model.SettlementKind;
import io.github.linusx1402.garrison.model.Territory;
import io.github.linusx1402.garrison.network.ActionResultPayload;
import io.github.linusx1402.garrison.network.BoardAction;
import io.github.linusx1402.garrison.network.BoardActionPayload;
import io.github.linusx1402.garrison.network.BoardClosedPayload;
import io.github.linusx1402.garrison.network.BoardViewPayload;
import io.github.linusx1402.garrison.network.GarrisonNetwork;
import io.github.linusx1402.garrison.network.ServerHandlers;
import io.github.linusx1402.garrison.registry.ModAttachments;
import io.github.linusx1402.garrison.registry.ModBlocks;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.ParseContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.LevelBasedPermissionSet;
import net.minecraft.server.players.ServerOpListEntry;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.GuardEntityType;
import tallestegg.guardvillagers.common.entities.Guard;

/** Phase 2.6 (M2-S4): dissolving a settlement, from the service, the board and the operator command. */
// Dedicated-server dist only: the integrated server of runClient would otherwise sync these tests to the client and fail the join.
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class SettlementDissolveGameTests {
    private static int arenas;
    /** Settlement radius + maximum return distance + 1: the box that territory edits scanned before the roster (M3a-S3). */
    private static final int OLD_BOX_REACH = 96 + 160 + 1;

    private SettlementDissolveGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        register(event, "dissolve_sends_guards_home", SettlementDissolveGameTests::guardsHome);
        register(event, "dissolve_board_action", SettlementDissolveGameTests::boardAction);
        register(event, "dissolve_then_reuse_board", SettlementDissolveGameTests::reuseBoard);
        register(event, "dissolve_command", SettlementDissolveGameTests::command);
    }

    private static void register(RegisterGameTestsEvent event, String name, Consumer<Arena> body) {
        Identifier id = Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, name);
        var env = event.registerEnvironment(id);
        event.registerTest(id, new GarrisonGameTests.LambdaTest(
                new TestData<>(env, Identifier.withDefaultNamespace("empty"), 20_400, 1, true), helper -> {
                    Arena arena = new Arena(helper);
                    helper.startSequence().thenWaitUntil(() -> helper.assertTrue(TickingArea.loaded(arena.ready()), "chunks tick"))
                            .thenExecute(() -> arena.guarded(() -> body.accept(arena)));
                }));
    }

    /** A strip of forced chunks along +x, 0 to 320 blocks from the centre, far from every other test. */
    private static final class Arena {
        final GameTestHelper helper;
        final ServerLevel level;
        final BlockPos centre;
        private boolean released;

        Arena(GameTestHelper helper) {
            this.helper = helper;
            this.level = helper.getLevel();
            BlockPos corner = helper.absolutePos(BlockPos.ZERO).offset(-90_000 - 2000 * arenas++, 0, -96_000);
            this.centre = new BlockPos(corner.getX(), 64, corner.getZ());
            forceChunks(true);
        }

        private void forceChunks(boolean forced) {
            int cx = centre.getX() >> 4;
            int cz = centre.getZ() >> 4;
            for (int x = -1; x <= 20; x++) for (int z = -1; z <= 1; z++) level.setChunkForced(cx + x, cz + z, forced);
        }

        /** Every forced chunk: a guard added to a chunk that is not entity-ticking yet does not tick (M3a-S3: this made
         *  dissolve_sends_guards_home flaky, its far guards stand 297 blocks out). */
        boolean ready() {
            int cx = centre.getX() >> 4;
            int cz = centre.getZ() >> 4;
            for (int x = -1; x <= 20; x++) {
                for (int z = -1; z <= 1; z++) {
                    if (!level.isPositionEntityTicking(new BlockPos(((cx + x) << 4) + 8, centre.getY(), ((cz + z) << 4) + 8))) return false;
                }
            }
            return true;
        }

        BlockPos at(int x, int z) {
            return centre.offset(x, 0, z);
        }

        GarrisonData data() {
            return GarrisonData.get(level.getServer());
        }

        Settlement home() {
            return data().registerSettlement(SettlementKind.BOARD, level.dimension(), centre);
        }

        GlobalPos globalCentre() {
            return GlobalPos.of(level.dimension(), centre);
        }

        /** Runs the body; any failure releases the chunks before it is rethrown. */
        void guarded(Runnable body) {
            try {
                body.run();
            } catch (RuntimeException | Error e) {
                release();
                throw e;
            }
        }

        void later(int ticks, Runnable body) {
            helper.runAfterDelay(ticks, () -> guarded(body));
        }

        void finish() {
            release();
            helper.succeed();
        }

        void check(boolean condition, String message) {
            helper.assertTrue(condition, message);
        }

        private void release() {
            if (released) return;
            released = true;
            forceChunks(false);
        }

        ServerPlayer player(BlockPos near, List<CustomPacketPayload> inbox) {
            ServerPlayer player = helper.makeMockServerPlayerInLevel();
            player.setPos(near.getX() + 2.5, near.getY(), near.getZ() + 0.5);
            GarrisonNetwork.intercept(player.getUUID(), inbox::add);
            return player;
        }

        void board(BlockPos pos) {
            level.setBlock(pos.below(), Blocks.STONE.defaultBlockState(), 3);
            BlockState state = ModBlocks.GARRISON_BOARD.get().defaultBlockState();
            level.setBlock(pos, state, 3);
        }

        Guard guard(BlockPos at, GuardDuty duty) {
            Guard guard = GuardEntityType.GUARD.get().create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
            guard.setPos(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
            guard.setPersistenceRequired();
            guard.setData(ModAttachments.GUARD_DUTY, duty);
            level.addFreshEntity(guard);
            return guard;
        }

        Territory territory(Settlement settlement, String name, UUID owner, BlockPos post, BlockPos routeStart) {
            Territory t = Territory.create(UUID.randomUUID(), name, settlement.id());
            t = t.withAreas(List.of(new AreaEntry(UUID.randomUUID(), new CircleArea(settlement.center().getX(), settlement.center().getZ(), 10, 60, 80))));
            t = t.withPosts(List.of(new Post(UUID.randomUUID(), post, "Gate")));
            t = t.withRoutes(List.of(new PatrolRoute(UUID.randomUUID(), "Loop", List.of(routeStart, routeStart.offset(4, 0, 0)), Optional.empty())));
            data().putTerritory(t);
            return t;
        }
    }

    // ---- helpers --------------------------------------------------------------------------------------------

    private static GuardDuty duty(Guard guard) {
        return guard.getData(ModAttachments.GUARD_DUTY);
    }

    /** An assigned guard is a member of the territory's settlement (invariant I1, M3a-S3), as every assign makes it. */
    private static GuardDuty assigned(GuardRole role, Territory t) {
        GuardDuty d = GuardDuty.UNASSIGNED.withRole(role).withTerritoryId(Optional.of(t.id()))
                .withMembership(io.github.linusx1402.garrison.model.Membership.NONE.joined(t.settlementId(), 1L));
        return switch (role) {
            case POST -> d.withPostId(Optional.of(t.posts().get(0).id()));
            case PATROL -> d.withRouteId(Optional.of(t.routes().get(0).id()));
            default -> d;
        };
    }

    private static boolean homeAt(Guard guard, GlobalPos centre) {
        GuardDuty d = duty(guard);
        return d.role() == GuardRole.HOME && d.home().equals(Optional.of(centre)) && d.territoryId().isEmpty()
                && d.postId().isEmpty() && d.routeId().isEmpty();
    }

    /** The last result the player got: "ok", the refusal key, or "none". */
    private static String lastResult(List<CustomPacketPayload> inbox) {
        for (int i = inbox.size() - 1; i >= 0; i--) {
            if (inbox.get(i) instanceof ActionResultPayload r) {
                return r.success() ? "ok" : r.message().getContents() instanceof TranslatableContents t ? t.getKey() : "?";
            }
        }
        return "none";
    }

    private static boolean closed(List<CustomPacketPayload> inbox, BlockPos board) {
        return inbox.stream().anyMatch(p -> p instanceof BoardClosedPayload c && c.board().equals(board));
    }

    private static BoardViewPayload lastView(List<CustomPacketPayload> inbox) {
        for (int i = inbox.size() - 1; i >= 0; i--) if (inbox.get(i) instanceof BoardViewPayload v) return v;
        return null;
    }

    // ---- tests ----------------------------------------------------------------------------------------------

    /**
     * Territories deleted, data gone, tombstones kept (M2-S4), with the Phase 3 dissolve rule (M3c-S3): owned members of
     * every role go back to their owner, HOME at the old centre; a village guard becomes a stray; non-members keep their
     * home. Guards that load after the dissolve (no saved outcome) get the same result through repair and the tombstone.
     */
    private static void guardsHome(Arena a) {
        Settlement home = a.home();
        UUID owner = UUID.randomUUID();
        BlockPos spot = a.at(6, 6);
        Territory one = a.territory(home, "Gate", owner, spot, a.at(-8, 4));
        Territory two = a.territory(home, "Wall", owner, a.at(7, 7), a.at(-8, 10));
        GarrisonData data = a.data();
        data.setCustomName(home.id(), "Hohenbrück");
        data.bind(a.level.dimension(), a.at(150, 0), home.id());
        data.recordActivity(owner, home.id(), io.github.linusx1402.garrison.model.LogKind.TRADE, 1, 10);
        data.updateStanding(owner, s -> s.withCommander(true));
        Guard area = a.guard(a.at(3, 3), owned(assigned(GuardRole.AREA, one), owner));
        Guard post = a.guard(a.at(4, 3), owned(assigned(GuardRole.POST, one), owner));
        Guard patrol = a.guard(a.at(5, 3), owned(assigned(GuardRole.PATROL, two), owner));
        Guard village = a.guard(a.at(6, 3), assigned(GuardRole.AREA, two));
        GlobalPos elsewhere = GlobalPos.of(a.level.dimension(), a.at(-30, 0));
        Guard stay = a.guard(a.at(3, 5), GuardDuty.UNASSIGNED.withRole(GuardRole.STAY).withHome(Optional.of(elsewhere)));
        Guard homeGuard = a.guard(a.at(4, 5), GuardDuty.UNASSIGNED.withRole(GuardRole.HOME).withHome(Optional.of(elsewhere)));
        // Far out (it used to be outside the box territory edits scanned); the roster finds it.
        Guard far = a.guard(a.at(OLD_BOX_REACH + 40, 0), owned(assigned(GuardRole.AREA, one), owner));

        SettlementService.Dissolved done = SettlementService.dissolve(a.level.getServer(), home);
        a.check(done.territories() == 2 && done.name().equals("Hohenbrück"), "reports name and count: " + done);
        a.check(done.returned() == 4 && done.strays() == 1, "four go back to their owner, the village guard strays: " + done);
        a.check(data.settlement(home.id()).isEmpty() && data.settlementAt(a.level.dimension(), a.centre).isEmpty(), "the settlement is gone from the index");
        a.check(data.territory(one.id()).isEmpty() && data.territory(two.id()).isEmpty(), "territories gone");
        a.check(data.names(home.id()).custom().isEmpty(), "its custom name is gone");
        a.check(data.binding(a.level.dimension(), a.at(150, 0)).isEmpty(), "bindings gone");
        a.check(data.recentActivity(owner, home.id()).isEmpty(), "activity entries gone");
        a.check(data.standing(owner).commander(), "standings stay");
        for (Territory t : List.of(one, two)) {
            a.check(data.tombstone(t.id()).filter(ts -> ts.centre().equals(a.globalCentre())).isPresent(), "tombstone with the centre for " + t.name());
        }
        a.check(homeAt(area, a.globalCentre()) && homeAt(post, a.globalCentre()) && homeAt(patrol, a.globalCentre()) && homeAt(far, a.globalCentre()),
                "owned area, post, patrol and far guards are home at the old centre: " + duty(area) + duty(post) + duty(patrol) + duty(far));
        for (Guard g : List.of(area, post, patrol, far)) {
            a.check(duty(g).owner().equals(Optional.of(owner)) && !duty(g).membership().isMember(), "back with its owner: " + duty(g));
        }
        a.check(duty(village).owner().isEmpty() && duty(village).role() == GuardRole.UNASSIGNED && duty(village).home().isEmpty()
                && !duty(village).membership().isMember(), "the village guard is a stray: " + duty(village));
        a.check(duty(stay).role() == GuardRole.STAY && duty(stay).home().equals(Optional.of(elsewhere)), "a STAY guard keeps its home");
        a.check(duty(homeGuard).role() == GuardRole.HOME && duty(homeGuard).home().equals(Optional.of(elsewhere)), "a HOME guard keeps its home");

        // Unloaded-style guards: they still carry a deleted territory and the gone settlement, with no saved outcome.
        // Their first tick repairs them (the owner has free personal slots). Polled with a deadline instead of a fixed
        // 30-tick wait: a guard added far out may start ticking a few ticks late; the failure message says why.
        Guard late = a.guard(a.at(OLD_BOX_REACH + 41, 4), owned(assigned(GuardRole.POST, two), owner));
        Guard lateVillage = a.guard(a.at(OLD_BOX_REACH + 42, 4), assigned(GuardRole.AREA, one));
        long spawnedAt = a.level.getGameTime();
        waitFor(a, 200, () -> homeAt(late, a.globalCentre()) && !duty(lateVillage).membership().isMember(),
                () -> "a guard that loads after the dissolve goes to the stored centre: " + duty(late) + " / " + duty(lateVillage)
                        + "; alive " + late.isAlive() + ", ticks " + late.tickCount + ", entity ticking "
                        + a.level.isPositionEntityTicking(late.blockPosition()) + ", at " + late.blockPosition(),
                () -> {
                    // Evidence for the old flake (30-tick wait): how long the late guard took, logged on every run.
                    com.mojang.logging.LogUtils.getLogger().info("dissolve_sends_guards_home: late guard repaired at game time {} (spawned at {}), its tickCount {}",
                            a.level.getGameTime(), spawnedAt, late.tickCount);
                    a.check(duty(late).owner().equals(Optional.of(owner)), "it keeps its owner: " + duty(late));
                    a.check(duty(lateVillage).owner().isEmpty() && duty(lateVillage).role() == GuardRole.UNASSIGNED
                            && duty(lateVillage).home().isEmpty(), "a late village guard becomes a stray: " + duty(lateVillage));
                    a.finish();
                });
    }

    private static GuardDuty owned(GuardDuty duty, UUID owner) {
        return duty.withCommander(Optional.of(owner));
    }

    /** Polls every tick until {@code done}, then runs {@code then}; at the deadline fails with {@code why} (chunks are released either way). */
    private static void waitFor(Arena a, int ticksLeft, java.util.function.BooleanSupplier done, java.util.function.Supplier<String> why, Runnable then) {
        a.later(1, () -> {
            if (done.getAsBoolean()) then.run();
            else if (ticksLeft <= 0) a.check(false, why.get());
            else waitFor(a, ticksLeft - 1, done, why, then);
        });
    }

    /** Refusals and the accepted action, and who is told. */
    private static void boardAction(Arena a) {
        Settlement home = a.home();
        BlockPos board = a.at(4, 0);
        a.board(board);
        BlockPos otherBoard = a.at(250, 0);
        a.board(otherBoard);
        Settlement other = a.data().registerSettlement(SettlementKind.BOARD, a.level.dimension(), otherBoard);
        Territory gate = a.territory(home, "Gate", UUID.randomUUID(), a.at(6, 6), a.at(-8, 4));

        List<CustomPacketPayload> inbox = new ArrayList<>();
        List<CustomPacketPayload> viewerInbox = new ArrayList<>();
        List<CustomPacketPayload> strangerInbox = new ArrayList<>();
        ServerPlayer actor = a.player(board, inbox);
        ServerPlayer viewer = a.player(board.offset(0, 0, 2), viewerInbox);
        ServerPlayer stranger = a.player(otherBoard, strangerInbox);
        ServerHandlers.openBoard(viewer, board);
        ServerHandlers.openBoard(stranger, otherBoard);
        a.check(lastView(viewerInbox) != null && lastView(strangerInbox) != null, "both viewers have a board open");
        viewerInbox.clear();
        strangerInbox.clear();

        // Founded by a player and given up: it has to be claimed first, also by a commander.
        ServerHandlers.onBoardAction(actor, new BoardActionPayload(board, new BoardAction.DissolveSettlement(home.id())));
        a.check("message.guardvillagersgarrison.settlement.dissolve_claim_first".equals(lastResult(inbox)), "no owner: " + lastResult(inbox));
        a.data().updateStanding(actor.getUUID(), s -> s.withCommander(true));
        ServerHandlers.onBoardAction(actor, new BoardActionPayload(board, new BoardAction.DissolveSettlement(home.id())));
        a.check("message.guardvillagersgarrison.settlement.dissolve_claim_first".equals(lastResult(inbox)), "not for a commander either: " + lastResult(inbox));
        a.data().setAccess(home.id(), io.github.linusx1402.garrison.model.SettlementAccess.NONE.withOwner(java.util.Optional.of(actor.getUUID())));
        // A foreign id (another settlement) and a made-up one.
        ServerHandlers.onBoardAction(actor, new BoardActionPayload(board, new BoardAction.DissolveSettlement(other.id())));
        a.check("message.guardvillagersgarrison.settlement.foreign_settlement".equals(lastResult(inbox)), "foreign id: " + lastResult(inbox));
        ServerHandlers.onBoardAction(actor, new BoardActionPayload(board, new BoardAction.DissolveSettlement(UUID.randomUUID())));
        a.check("message.guardvillagersgarrison.settlement.foreign_settlement".equals(lastResult(inbox)), "stale id: " + lastResult(inbox));
        // Beyond board reach.
        actor.setPos(Vec3.atCenterOf(board).add(40, 0, 0));
        ServerHandlers.onBoardAction(actor, new BoardActionPayload(board, new BoardAction.DissolveSettlement(home.id())));
        a.check("message.guardvillagersgarrison.net.too_far".equals(lastResult(inbox)), "beyond reach: " + lastResult(inbox));
        a.check(a.data().settlement(home.id()).isPresent() && a.data().territory(gate.id()).isPresent(), "nothing changed so far");
        a.check(viewerInbox.isEmpty() && strangerInbox.isEmpty(), "nobody was told anything");

        actor.setPos(board.getX() + 2.5, board.getY(), board.getZ() + 0.5);
        ServerHandlers.onBoardAction(actor, new BoardActionPayload(board, new BoardAction.DissolveSettlement(home.id())));
        a.check("ok".equals(lastResult(inbox)), "accepted with the rank: " + lastResult(inbox));
        a.check(a.data().settlement(home.id()).isEmpty() && a.data().territory(gate.id()).isEmpty(), "dissolved");
        a.check(a.data().settlement(other.id()).isPresent(), "the other settlement is untouched");
        a.check(closed(viewerInbox, board), "the viewer of that board is told to close it");
        a.check(closed(inbox, board), "the actor's screen closes too");
        a.check(!closed(strangerInbox, otherBoard) && strangerInbox.stream().noneMatch(p -> p instanceof BoardClosedPayload),
                "a viewer of another settlement hears nothing");
        a.finish();
    }

    /** After a dissolve an old board runs the normal resolver again: found, or join, not an error. */
    private static void reuseBoard(Arena a) {
        Settlement home = a.home();
        BlockPos desk = a.at(3, 0);
        a.board(desk);
        // A second board that joined the settlement from the padding of the land the new settlement will claim.
        BlockPos joined = new BlockPos(((desk.getX() >> 4) + 2) * 16 + 8, desk.getY(), desk.getZ());
        a.board(joined);
        a.data().bind(a.level.dimension(), joined, home.id());
        List<CustomPacketPayload> inbox = new ArrayList<>();
        ServerPlayer player = a.player(desk, inbox);
        a.data().updateStanding(player.getUUID(), s -> s.withCommander(true));
        a.data().setAccess(home.id(), io.github.linusx1402.garrison.model.SettlementAccess.NONE.withOwner(java.util.Optional.of(player.getUUID())));
        ServerHandlers.openBoard(player, desk);
        a.check(lastView(inbox) != null && lastView(inbox).snapshot().settlementId().equals(home.id()), "the desk shows the settlement");

        inbox.clear();
        ServerHandlers.onBoardAction(player, new BoardActionPayload(desk, new BoardAction.DissolveSettlement(home.id())));
        a.check(closed(inbox, desk), "the screen closes");
        a.check(a.data().binding(a.level.dimension(), joined).isEmpty(), "the joined board is unbound");

        inbox.clear();
        ServerHandlers.openBoard(player, desk);
        a.check(lastView(inbox) == null && inbox.stream().anyMatch(p -> p instanceof io.github.linusx1402.garrison.network.BoardPromptPayload bp && bp.candidate().isEmpty()),
                "the desk no longer founds by itself: it asks");
        ServerHandlers.onPromptAnswer(player, new io.github.linusx1402.garrison.network.BoardPromptAnswerPayload(desk, java.util.Optional.empty(), false, "Second Home"));
        BoardViewPayload view = lastView(inbox);
        a.check(view != null && view.open() && !view.snapshot().settlementId().equals(home.id()), "the answer founds a new settlement and opens");
        a.check(lastResult(inbox).equals("none"), "no error: " + lastResult(inbox));
        a.check(a.data().settlement(view.snapshot().settlementId()).filter(s -> s.center().equals(desk)).isPresent(), "centred on the desk");
        UUID newId = view.snapshot().settlementId();

        inbox.clear();
        player.setPos(joined.getX() + 2.5, joined.getY(), joined.getZ() + 0.5);
        ServerHandlers.openBoard(player, joined);
        view = lastView(inbox);
        // Two chunks from the desk: the padding of its new settlement, so the normal resolver offers joining (prompt), it does not fail.
        a.check(view == null && inbox.stream().anyMatch(p -> p instanceof io.github.linusx1402.garrison.network.BoardPromptPayload bp && bp.candidate().equals(java.util.Optional.of(newId))),
                "the formerly joined board gets the normal prompt: " + lastResult(inbox));
        a.finish();
    }

    /** list and dissolve, with the confirm step, the permission level and the console. */
    private static void command(Arena a) {
        Settlement home = a.home();
        a.data().setCustomName(home.id(), "Weißenfels");
        Territory gate = a.territory(home, "Gate", UUID.randomUUID(), a.at(6, 6), a.at(-8, 4));
        List<Component> output = new ArrayList<>();
        CommandSourceStack console = console(a, output);
        String pos = a.centre.getX() + " " + a.centre.getY() + " " + a.centre.getZ();

        a.check(run(a, console, "garrison settlement list") instanceof Integer n && n >= 1, "list runs");
        String listed = output.stream().map(Component::getString).reduce("", (x, y) -> x + "\n" + y);
        a.check(listed.contains("Weißenfels") && listed.contains(pos) && listed.contains("territories: 1")
                && listed.contains("/garrison settlement dissolve " + pos), "the list shows name, centre and the command: " + listed);

        output.clear();
        Object preview = run(a, console, "garrison settlement dissolve " + pos);
        a.check(preview instanceof Integer p && p == 0, "without confirm: " + preview);
        a.check(a.data().settlement(home.id()).isPresent() && a.data().territory(gate.id()).isPresent(), "without confirm nothing changes");
        a.check(output.getFirst().getString().contains("Weißenfels") && output.getFirst().getString().contains("confirm"), "the preview names it and asks to confirm");

        // Below the permission level: an unknown command, nothing happens.
        ServerPlayer player = a.player(a.centre, new ArrayList<>());
        a.check("".equals(run(a, player.createCommandSourceStack(), "garrison settlement dissolve " + pos + " confirm")), "a plain player gets no such command");
        a.check(a.data().settlement(home.id()).isPresent(), "refused below the permission level");

        // A position far from every settlement.
        a.check("commands.guardvillagersgarrison.settlement.not_near".equals(run(a, console, "garrison settlement dissolve " + (a.centre.getX() + 5000) + " 64 " + a.centre.getZ() + " confirm")),
                "a position far from every settlement is refused");

        // As an operator, from where the player stands (default position).
        var players = a.level.getServer().getPlayerList();
        players.getOps().add(new ServerOpListEntry(player.nameAndId(), LevelBasedPermissionSet.GAMEMASTER, false));
        player.setPos(Vec3.atCenterOf(a.centre));
        try {
            a.check("commands.guardvillagersgarrison.settlement.no_settlement".equals(run(a, player.createCommandSourceStack().withLevel(a.level.getServer().getLevel(net.minecraft.world.level.Level.END)),
                    "garrison settlement dissolve")), "another dimension has none");
            output.clear();
            Object done = run(a, console, "garrison settlement dissolve " + pos + " confirm");
            a.check(done instanceof Integer d && d == 1, "with confirm it dissolves: " + done);
        } finally {
            players.deop(player.nameAndId());
        }
        a.check(a.data().settlement(home.id()).isEmpty() && a.data().territory(gate.id()).isEmpty(), "dissolved from the console");
        a.check(output.getFirst().getString().contains("Weißenfels"), "the result names the settlement");
        a.finish();
    }

    // ---- command plumbing -----------------------------------------------------------------------------------

    private static CommandSourceStack console(Arena a, List<Component> output) {
        return a.level.getServer().createCommandSourceStack().withSource(new CommandSource() {
            @Override
            public void sendSystemMessage(Component message) {
                output.add(message);
            }

            @Override
            public boolean acceptsSuccess() {
                return true;
            }

            @Override
            public boolean acceptsFailure() {
                return true;
            }

            @Override
            public boolean shouldInformAdmins() {
                return false;
            }
        }).withLevel(a.level);
    }

    /** The result of the command, or the translation key of its error ("" for a vanilla syntax error). */
    private static Object run(Arena a, CommandSourceStack source, String command) {
        try {
            var parsed = a.level.getServer().getCommands().parseBox().parse(command, ParseContext.of(source)).unpack();
            return parsed.executeAll(source, (context, success, result) -> {});
        } catch (CommandSyntaxException e) {
            return e.getRawMessage() instanceof Component c && c.getContents() instanceof TranslatableContents t
                    && t.getKey().startsWith("commands.guardvillagersgarrison.") ? t.getKey() : "";
        }
    }
}

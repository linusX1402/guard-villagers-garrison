package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.block.GarrisonBoardBlock;
import io.github.linusx1402.garrison.command.GuardOrders;
import io.github.linusx1402.garrison.command.Authority;
import io.github.linusx1402.garrison.command.SettlementService;
import io.github.linusx1402.garrison.model.SettlementAccess;
import java.util.Optional;
import io.github.linusx1402.garrison.command.TerritoryService;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.*;
import io.github.linusx1402.garrison.network.SnapshotFactory;
import io.github.linusx1402.garrison.network.ActionResultPayload;
import io.github.linusx1402.garrison.network.BoardAction;
import io.github.linusx1402.garrison.network.BoardActionPayload;
import io.github.linusx1402.garrison.network.BoardViewPayload;
import io.github.linusx1402.garrison.network.GarrisonNetwork;
import io.github.linusx1402.garrison.network.ServerHandlers;
import io.github.linusx1402.garrison.registry.ModBlocks;
import io.github.linusx1402.garrison.settlement.SettlementNaming;
import io.github.linusx1402.garrison.settlement.WaystonesCompat;
import java.util.ArrayList;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import io.github.linusx1402.garrison.settlement.SettlementDetector;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.PoiTypeTags;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;

/** Phase 2: the shape reach of villages and boards, shapes beyond it, and the autoDetectVillages switch. */
// Dedicated-server dist only: the integrated server of runClient would otherwise sync these tests to the client and fail the join.
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class SettlementGameTests {
    private static final String TERRITORY = "message.guardvillagersgarrison.territory.";
    private static int arenas;

    private SettlementGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        register(event, "settlement_village_reach", SettlementGameTests::villageReach);
        register(event, "settlement_board_reach", SettlementGameTests::boardReach);
        register(event, "settlement_far_shapes_in_snapshot_and_route_extend", SettlementGameTests::farShapes);
        register(event, "settlement_auto_detect_off", SettlementGameTests::autoDetectOff);
        register(event, "settlement_rename_at_board", SettlementGameTests::renameAtBoard);
        register(event, "settlement_ownership_rights", SettlementGameTests::ownershipRights);
        register(event, "settlement_names_without_waystones", SettlementGameTests::namesWithoutWaystones);
    }

    private static void register(RegisterGameTestsEvent event, String name, Consumer<Arena> body) {
        Identifier id = Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, name);
        var env = event.registerEnvironment(id);
        event.registerTest(id, new GarrisonGameTests.LambdaTest(
                new TestData<>(env, Identifier.withDefaultNamespace("empty"), 20_400, 1, true), helper -> {
                    Arena arena = new Arena(helper);
                    helper.startSequence().thenWaitUntil(() -> helper.assertTrue(TickingArea.loaded(arena.ready()), "chunks tick"))
                            .thenExecute(() -> {
                                try {
                                    body.accept(arena);
                                } catch (RuntimeException | Error e) {
                                    arena.release();
                                    throw e;
                                }
                            });
                }));
    }

    /** A strip of forced chunks along +x, 0 to 224 blocks from the centre, far from every other test. */
    private static final class Arena {
        final GameTestHelper helper;
        final ServerLevel level;
        final BlockPos centre;
        private boolean released;

        Arena(GameTestHelper helper) {
            this.helper = helper;
            this.level = helper.getLevel();
            BlockPos corner = helper.absolutePos(BlockPos.ZERO).offset(-60_000 - 1000 * arenas++, 0, 60_000);
            // A fixed height: the test world may be void, where the heightmap sits at the world bottom.
            this.centre = new BlockPos(corner.getX(), 64, corner.getZ());
            forceChunks(true);
        }

        private void forceChunks(boolean forced) {
            int cx = centre.getX() >> 4;
            int cz = centre.getZ() >> 4;
            for (int x = -1; x <= 14; x++) for (int z = -1; z <= 1; z++) level.setChunkForced(cx + x, cz + z, forced);
        }

        boolean ready() {
            return level.isPositionEntityTicking(centre) && level.isPositionEntityTicking(at(200, 0)) && level.isPositionEntityTicking(at(-8, 0));
        }

        /** Same height everywhere: the spots are made standable by {@link #pad}. */
        BlockPos at(int x, int z) {
            return centre.offset(x, 0, z);
        }

        void pad(BlockPos spot) {
            level.setBlock(spot.below(), Blocks.STONE.defaultBlockState(), 3);
            level.setBlock(spot, Blocks.AIR.defaultBlockState(), 3);
            level.setBlock(spot.above(), Blocks.AIR.defaultBlockState(), 3);
        }

        GarrisonData data() {
            return GarrisonData.get(level.getServer());
        }

        ServerPlayer player(BlockPos pos) {
            ServerPlayer player = helper.makeMockServerPlayerInLevel();
            player.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
            data().updateStanding(player.getUUID(), s -> s.withCommander(true));
            return player;
        }

        Territory territory(Settlement in, ServerPlayer owner) {
            Territory t = Territory.create(UUID.randomUUID(), "T", in.id());
            data().putTerritory(t);
            return t;
        }

        void check(boolean condition, String message) {
            helper.assertTrue(condition, message);
        }

        void release() {
            if (released) return;
            released = true;
            forceChunks(false);
        }

        void succeed() {
            release();
            helper.succeed();
        }
    }

    private static String key(GuardOrders.Result result) {
        return result.success() ? "ok" : ((TranslatableContents) result.refusal().getContents()).getKey();
    }

    private static void expect(Arena a, String what, String key, GuardOrders.Result result) {
        a.check(key.equals(key(result)), what + ": expected " + key + " but got " + key(result));
    }

    private static void villageReach(Arena a) {
        Settlement s = a.data().registerSettlement(SettlementKind.VILLAGE, a.level.dimension(), a.centre);
        a.check(ShapeReach.of(s) == 128, "a village reaches 96 + 32: " + ShapeReach.of(s));
        ServerPlayer p = a.player(a.at(110, 0));
        Territory t = a.territory(s, p);
        a.pad(a.at(128, 0));
        expect(a, "post at 128", "ok", TerritoryService.addPost(p, t.id(), a.at(128, 0), ""));
        expect(a, "post at 129", TERRITORY + "shape_far_centre", TerritoryService.addPost(p, t.id(), a.at(129, 0), ""));
        int cx = a.centre.getX();
        int cz = a.centre.getZ();
        int y = a.centre.getY();
        expect(a, "area with its farthest corner at 129", TERRITORY + "shape_far_centre",
                TerritoryService.addArea(p, t.id(), RectArea.of(cx + 100, y, cz, cx + 128, y + 3, cz + 16)));
        expect(a, "area with its farthest corner inside 128", "ok",
                TerritoryService.addArea(p, t.id(), RectArea.of(cx + 100, y, cz, cx + 127, y + 3, cz + 15)));
        a.succeed();
    }

    private static void boardReach(Arena a) {
        Settlement s = a.data().registerSettlement(SettlementKind.BOARD, a.level.dimension(), a.centre);
        a.check(ShapeReach.of(s) == 192, "a board settlement reaches 192: " + ShapeReach.of(s));
        ServerPlayer p = a.player(a.at(170, 0));
        Territory t = a.territory(s, p);
        a.pad(a.at(192, 0));
        expect(a, "post at 192", "ok", TerritoryService.addPost(p, t.id(), a.at(192, 0), ""));
        expect(a, "post at 193", TERRITORY + "shape_far_centre", TerritoryService.addPost(p, t.id(), a.at(193, 0), ""));
        a.succeed();
    }

    private static void farShapes(Arena a) {
        Settlement s = a.data().registerSettlement(SettlementKind.VILLAGE, a.level.dimension(), a.centre);
        ServerPlayer p = a.player(a.at(110, 0));
        UUID postId = UUID.randomUUID();
        UUID routeId = UUID.randomUUID();
        BlockPos near = a.at(100, 0);
        BlockPos far = a.at(150, 0);
        Territory t = Territory.create(UUID.randomUUID(), "Far", s.id())
                .withPosts(List.of(new Post(postId, far, "Far")))
                .withRoutes(List.of(new PatrolRoute(routeId, "Road", List.of(near, far))));
        a.data().putTerritory(t);
        var status = SnapshotFactory.board(p, a.level, s).territories().stream()
                .filter(e -> e.territory().id().equals(t.id())).findFirst().orElseThrow().status();
        a.check(status.beyondReach().contains(postId) && status.beyondReach().contains(routeId) && status.beyondReach().size() == 2,
                "post and route beyond the reach are reported: " + status.beyondReach());
        a.check(SnapshotFactory.board(p, a.level, s).settlement().shapeReach() == 128, "the snapshot carries the reach");

        expect(a, "extend a route with a far point", TERRITORY + "route_beyond_reach",
                TerritoryService.insertRoutePoint(p, t.id(), routeId, 0, near, a.at(125, 0)));
        expect(a, "finish a route with a far point", TERRITORY + "route_beyond_reach",
                TerritoryService.finishRoute(p, t.id(), routeId, 0, near));
        expect(a, "remove the far point", "ok", TerritoryService.removeRoutePoint(p, t.id(), routeId, 1, far));
        a.pad(a.at(120, 0));
        expect(a, "extend once the far point is gone", "ok", TerritoryService.insertRoutePoint(p, t.id(), routeId, 0, near, a.at(120, 0)));
        var after = SnapshotFactory.board(p, a.level, s).territories().stream()
                .filter(e -> e.territory().id().equals(t.id())).findFirst().orElseThrow().status();
        a.check(after.beyondReach().equals(List.of(postId)), "only the post is still beyond the reach: " + after.beyondReach());
        a.succeed();
    }

    private static void autoDetectOff(Arena a) {
        BlockPos bell = a.at(30, 0);
        a.level.setBlockAndUpdate(bell, Blocks.BELL.defaultBlockState());
        a.check(a.level.getPoiManager().take(type -> type.is(PoiTypeTags.VILLAGE), (type, p) -> p.equals(bell), bell, 1).isPresent(),
                "bell point of interest can be taken");
        a.check(a.data().settlementAt(a.level.dimension(), bell).isEmpty(), "the village is not registered yet");
        int before = a.data().settlements().size();
        boolean old = GarrisonConfig.AUTO_DETECT_VILLAGES.get();
        try {
            GarrisonConfig.AUTO_DETECT_VILLAGES.set(false);
            SettlementDetector.clearNoVillageCache();
            a.check(SettlementDetector.findOrRegister(a.level, a.at(20, 0)).isEmpty(), "nothing is found with detection off");
            a.check(a.data().settlements().size() == before, "nothing is registered with detection off");
            Settlement founded = GarrisonBoardBlock.resolveSettlement(a.level, a.at(20, 0));
            a.check(founded.kind() == SettlementKind.VILLAGE && founded.center().equals(bell),
                    "a board still registers the village at its bell: " + founded);
            a.check(a.data().settlements().size() == before + 1, "exactly the village was registered");
            a.check(SettlementDetector.findOrRegister(a.level, a.at(20, 0)).isPresent(), "a registered village stays known");
        } finally {
            GarrisonConfig.AUTO_DETECT_VILLAGES.set(old);
            a.level.removeBlock(bell, false);
        }
        a.succeed();
    }

    // ---- names (M2-S2) --------------------------------------------------------------------------------------

    private static final String SETTLEMENT = "message.guardvillagersgarrison.settlement.";

    /** The last result the player got: "ok", or the refusal key. */
    private static String lastResult(List<CustomPacketPayload> inbox) {
        for (int i = inbox.size() - 1; i >= 0; i--) {
            if (inbox.get(i) instanceof ActionResultPayload r) {
                return r.success() ? "ok" : r.message().getContents() instanceof TranslatableContents t ? t.getKey() : "?";
            }
        }
        return "none";
    }

    private static void rename(Arena a, ServerPlayer player, List<CustomPacketPayload> inbox, String name, String expected, String what) {
        inbox.clear();
        ServerHandlers.onBoardAction(player, new BoardActionPayload(a.centre, new BoardAction.RenameSettlement(name)));
        a.check(expected.equals(lastResult(inbox)), what + ": expected " + expected + " but got " + lastResult(inbox));
    }

    private static void renameAtBoard(Arena a) {
        a.pad(a.centre);
        a.level.setBlock(a.centre, ModBlocks.GARRISON_BOARD.get().defaultBlockState(), 3);
        Settlement s = GarrisonBoardBlock.resolveSettlement(a.level, a.centre);
        Settlement other = a.data().registerSettlement(SettlementKind.BOARD, a.level.dimension(), a.at(200, 0), 1);
        a.check(!other.id().equals(s.id()), "two settlements");
        String generated = a.data().name(s.id());
        a.check(!generated.isEmpty() && a.data().names(s.id()).source() == NameSource.GENERATED, "a new settlement has a generated name: " + generated);

        ServerPlayer stranger = a.helper.makeMockServerPlayerInLevel();
        stranger.setPos(a.centre.getX() + 2.5, a.centre.getY(), a.centre.getZ() + 0.5);
        List<CustomPacketPayload> strangerInbox = new ArrayList<>();
        GarrisonNetwork.intercept(stranger.getUUID(), strangerInbox::add);
        rename(a, stranger, strangerInbox, "Rabenfels", SETTLEMENT + "only_operators", "unowned: a stranger may not");
        a.check(generated.equals(a.data().name(s.id())), "a refusal changes nothing");

        ServerPlayer commander = a.player(a.at(2, 1));
        List<CustomPacketPayload> inbox = new ArrayList<>();
        GarrisonNetwork.intercept(commander.getUUID(), inbox::add);
        rename(a, commander, inbox, "Rabenfels", SETTLEMENT + "only_operators", "unowned: even a commander may not rename");
        a.data().setAccess(s.id(), io.github.linusx1402.garrison.model.SettlementAccess.NONE.withOwner(java.util.Optional.of(commander.getUUID())));
        rename(a, stranger, strangerInbox, "Rabenfels", SETTLEMENT + "only_owner", "owned: only the owner");
        rename(a, commander, inbox, "Bad\u0001Name", SETTLEMENT + "bad_name", "a control character");
        rename(a, commander, inbox, "\u00a7cRed", SETTLEMENT + "bad_name", "a section sign");
        a.data().setCustomName(other.id(), "Burg Eisenwacht");
        rename(a, commander, inbox, "  Burg \u200bEisenwacht ", SETTLEMENT + "name_taken", "another settlement's name");
        a.check(generated.equals(a.data().name(s.id())), "refusals change nothing");

        rename(a, commander, inbox, "  Weißenfels\u200b ", "ok", "with the rank");
        a.check("Weißenfels".equals(a.data().name(s.id())), "the cleaned name is stored: " + a.data().name(s.id()));
        a.check(a.data().names(s.id()).source() == NameSource.CUSTOM, "a custom name");
        BoardViewPayload view = null;
        for (CustomPacketPayload p : inbox) if (p instanceof BoardViewPayload v) view = v;
        a.check(view != null && "Weißenfels".equals(view.snapshot().settlement().name())
                && view.snapshot().settlement().nameSource() == NameSource.CUSTOM, "the fresh board view carries the name");
        a.check("Weißenfels".equals(SnapshotFactory.board(commander, a.level, s).settlement().name()), "the snapshot carries the name");
        rename(a, commander, inbox, "Weißenfels", "ok", "its own name again is fine");

        rename(a, commander, inbox, "   ", "ok", "a blank name");
        a.check(generated.equals(a.data().name(s.id())) && a.data().names(s.id()).source() == NameSource.GENERATED,
                "blank goes back to the generated name: " + a.data().name(s.id()));
        a.data().setCustomName(other.id(), "");
        a.succeed();
    }

    /** Owned: owner and whitelisted (no rank) edit territories, a stranger commander does not; only the owner renames. */
    private static void ownershipRights(Arena a) {
        Settlement s = a.data().registerSettlement(SettlementKind.BOARD, a.level.dimension(), a.centre);
        a.pad(a.centre);
        ServerPlayer owner = a.player(a.at(1, 1));
        ServerPlayer friend = a.helper.makeMockServerPlayerInLevel();
        friend.setPos(a.centre.getX() + 2.5, a.centre.getY(), a.centre.getZ() + 0.5);
        ServerPlayer stranger = a.player(a.at(2, 2));
        a.check(!a.data().standing(friend.getUUID()).commander(), "the whitelisted player has no rank");

        // Unowned: the rank decides for territories; a commander may not rename, a rankless player may not create.
        a.check(TerritoryService.create(owner, s, "Open").result().success(), "unowned: a commander creates a territory");
        a.check(!TerritoryService.create(friend, s, "No").result().success(), "unowned: no rank, no territory");
        a.check(key(SettlementService.rename(owner, s, "Newname")).endsWith("only_operators"), "unowned: a commander may not rename");

        a.data().setAccess(s.id(), SettlementAccess.NONE.withOwner(Optional.of(owner.getUUID())).withWhitelisted(friend.getUUID()));
        Territory t = a.data().territoriesOf(s.id()).iterator().next();
        a.check(Authority.mayEditTerritory(owner, t), "the owner edits");
        a.check(Authority.mayEditTerritory(friend, t), "a whitelisted player without rank edits");
        a.check(!Authority.mayEditTerritory(stranger, t), "a stranger commander does not");
        a.check(TerritoryService.create(friend, s, "Friend").result().success(), "the whitelisted player creates");
        a.check(!TerritoryService.create(stranger, s, "Nope").result().success(), "the stranger commander cannot create");
        a.check(TerritoryService.rename(friend, t.id(), "Renamed").success() && !TerritoryService.rename(stranger, t.id(), "Hijack").success(), "rename: friend yes, stranger no");

        a.check(key(SettlementService.rename(friend, s, "Friendname")).endsWith("only_owner"), "a whitelisted player may not rename the settlement");
        a.check(key(SettlementService.rename(stranger, s, "Strangername")).endsWith("only_owner"), "a stranger may not rename the settlement");
        a.check(SettlementService.rename(owner, s, "Ownername").success(), "the owner renames");
        a.succeed();
    }

    private static void namesWithoutWaystones(Arena a) {
        a.check(!WaystonesCompat.get().active(), "without the waystones mod the compat is off");
        Settlement s = a.data().registerSettlement(SettlementKind.BOARD, a.level.dimension(), a.centre);
        String before = a.data().name(s.id());
        SettlementNaming.refresh(a.level.getServer(), s);
        a.check(before.equals(a.data().name(s.id())) && a.data().names(s.id()).source() == NameSource.GENERATED, "the name stays generated");
        a.check(a.data().names(s.id()).given().isEmpty(), "no waystone name given");
        a.succeed();
    }
}

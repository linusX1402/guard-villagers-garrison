package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.block.GarrisonBoardBlock;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.model.SettlementKind;
import io.github.linusx1402.garrison.model.Territory;
import io.github.linusx1402.garrison.network.ActionResultPayload;
import io.github.linusx1402.garrison.network.BoardAction;
import io.github.linusx1402.garrison.network.BoardActionPayload;
import io.github.linusx1402.garrison.network.BoardPromptAnswerPayload;
import io.github.linusx1402.garrison.network.BoardPromptPayload;
import io.github.linusx1402.garrison.network.BoardViewPayload;
import io.github.linusx1402.garrison.network.GarrisonNetwork;
import io.github.linusx1402.garrison.network.ServerHandlers;
import io.github.linusx1402.garrison.registry.ModBlocks;
import io.github.linusx1402.garrison.registry.ModItems;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import org.jspecify.annotations.Nullable;

/** Phase 2.3 and 2.4 (M2-S3): the join-or-found prompt of a board near a settlement, bindings, and breaking a board. */
// Dedicated-server dist only: the integrated server of runClient would otherwise sync these tests to the client and fail the join.
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class BoardPromptGameTests {
    private static final String NET = "message.guardvillagersgarrison.net.";
    private static int arenas;

    private BoardPromptGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        register(event, "board_prompt_padding_refuses_founding", BoardPromptGameTests::paddingRefusesFounding);
        register(event, "board_prompt_found_claims_land", BoardPromptGameTests::foundClaimsLand);
        register(event, "board_prompt_join_and_break", BoardPromptGameTests::joinAndBreak);
        register(event, "board_prompt_found", BoardPromptGameTests::found);
        register(event, "board_prompt_found_refusals", BoardPromptGameTests::foundRefusals);
        register(event, "board_prompt_refusals", BoardPromptGameTests::refusals);
        register(event, "board_prompt_no_prompt_inside_or_beyond", BoardPromptGameTests::insideOrBeyond);
        register(event, "board_prompt_without_player", BoardPromptGameTests::withoutPlayer);
        register(event, "board_place_does_nothing", BoardPromptGameTests::placeDoesNothing);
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
                                    arena.release();
                                    helper.succeed();
                                } catch (RuntimeException | Error e) {
                                    arena.release();
                                    throw e;
                                }
                            });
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
            BlockPos corner = helper.absolutePos(BlockPos.ZERO).offset(-90_000 - 2000 * arenas++, 0, -90_000);
            // A fixed height: the test world may be void, where the heightmap sits at the world bottom.
            this.centre = new BlockPos(corner.getX(), 64, corner.getZ());
            forceChunks(true);
        }

        private void forceChunks(boolean forced) {
            int cx = centre.getX() >> 4;
            int cz = centre.getZ() >> 4;
            for (int x = -1; x <= 20; x++) for (int z = -1; z <= 1; z++) level.setChunkForced(cx + x, cz + z, forced);
        }

        boolean ready() {
            return level.isPositionEntityTicking(centre) && level.isPositionEntityTicking(at(310, 0));
        }

        BlockPos at(int x, int z) {
            return centre.offset(x, 0, z);
        }

        /** The middle of the chunk {@code dx} chunks east of the home chunk: 1 is claimed, 2 is padding, 3 and more are free. */
        BlockPos inChunk(int dx) {
            return new BlockPos(((centre.getX() >> 4) + dx) * 16 + 8, 64, centre.getZ());
        }

        /** A spot in the padding ring of the home settlement. */
        BlockPos pad() {
            return inChunk(2);
        }

        /** A free spot, well outside the home settlement's padding. */
        BlockPos free() {
            return inChunk(8);
        }

        GarrisonData data() {
            return GarrisonData.get(level.getServer());
        }

        /** The settlement the ring is measured from, centred on the arena. */
        Settlement home() {
            return data().registerSettlement(SettlementKind.BOARD, level.dimension(), centre);
        }

        void stand(ServerPlayer player, BlockPos near) {
            player.setPos(near.getX() + 2.5, near.getY(), near.getZ() + 0.5);
        }

        ServerPlayer player(BlockPos near, List<CustomPacketPayload> inbox) {
            ServerPlayer player = helper.makeMockServerPlayerInLevel();
            player.setPos(near.getX() + 2.5, near.getY(), near.getZ() + 0.5);
            GarrisonNetwork.intercept(player.getUUID(), inbox::add);
            return player;
        }

        /** Sets the board block and calls its placement hook, as a player (or nobody) placing it would. Does nothing else. */
        void put(BlockPos pos, @Nullable LivingEntity by) {
            level.setBlock(pos.below(), Blocks.STONE.defaultBlockState(), 3);
            BlockState state = ModBlocks.GARRISON_BOARD.get().defaultBlockState();
            level.setBlock(pos, state, 3);
            ModBlocks.GARRISON_BOARD.get().setPlacedBy(level, pos, state, by, new ItemStack(ModItems.GARRISON_BOARD.get()));
        }

        /** Places the board and, for a player, right-clicks it at once: placing alone does nothing, so the click does the work. */
        void place(BlockPos pos, @Nullable LivingEntity by) {
            put(pos, by);
            if (by instanceof ServerPlayer player) ServerHandlers.openBoard(player, pos);
        }

        void check(boolean condition, String message) {
            helper.assertTrue(condition, message);
        }

        void release() {
            if (released) return;
            released = true;
            forceChunks(false);
        }
    }

    // ---- helpers --------------------------------------------------------------------------------------------

    private static @Nullable BoardPromptPayload lastPrompt(List<CustomPacketPayload> inbox) {
        for (int i = inbox.size() - 1; i >= 0; i--) if (inbox.get(i) instanceof BoardPromptPayload p) return p;
        return null;
    }

    private static @Nullable BoardViewPayload lastView(List<CustomPacketPayload> inbox) {
        for (int i = inbox.size() - 1; i >= 0; i--) if (inbox.get(i) instanceof BoardViewPayload v) return v;
        return null;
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

    private static void checkPrompt(Arena a, List<CustomPacketPayload> inbox, Settlement candidate, BlockPos board, String what) {
        BoardPromptPayload prompt = lastPrompt(inbox);
        a.check(prompt != null, what + ": a prompt was sent");
        a.check(prompt.board().equals(board) && prompt.candidate().equals(Optional.of(candidate.id())), what + ": the prompt names the candidate");
        a.check(prompt.candidateName().equals(a.data().name(candidate.id())), what + ": the prompt carries the name: " + prompt.candidateName());
        a.check(lastView(inbox) == null, what + ": no board view");
    }

    /** A prompt for a board on free land: no candidate, founding offered. */
    private static void checkFree(Arena a, List<CustomPacketPayload> inbox, BlockPos board, String what) {
        BoardPromptPayload prompt = lastPrompt(inbox);
        a.check(prompt != null, what + ": a prompt was sent");
        a.check(prompt.board().equals(board) && prompt.candidate().isEmpty() && prompt.candidateName().isEmpty(), what + ": no candidate");
        a.check(lastView(inbox) == null, what + ": no board view");
    }

    // ---- tests ----------------------------------------------------------------------------------------------

    /**
     * Server rules for the padding (the client only shows them): a found answer is refused whatever the prompt said, also
     * when the client sends no candidate; land that was claimed or padded after the prompt opened is re-resolved at answer time.
     */
    private static void paddingRefusesFounding(Arena a) {
        Settlement home = a.home();
        int settlements = a.data().settlements().size();
        BlockPos pad = a.pad();
        List<CustomPacketPayload> inbox = new ArrayList<>();
        ServerPlayer player = a.player(pad, inbox);
        rank(a, player);
        a.place(pad, player);
        checkPrompt(a, inbox, home, pad, "desk in the padding");

        for (Optional<UUID> candidate : List.of(Optional.of(home.id()), Optional.<UUID>empty())) {
            inbox.clear();
            ServerHandlers.onPromptAnswer(player, new BoardPromptAnswerPayload(pad, candidate, false, "Rivermark"));
            a.check(a.data().settlements().size() == settlements, "found in the padding registers nothing");
            a.check(a.data().binding(a.level.dimension(), pad).isEmpty(), "and binds nothing");
            a.check(lastView(inbox) == null, "and opens nothing");
            a.check(!"ok".equals(lastResult(inbox)), "and is refused: " + lastResult(inbox));
        }
        inbox.clear();
        ServerHandlers.onPromptAnswer(player, new BoardPromptAnswerPayload(pad, Optional.of(home.id()), false, "Rivermark"));
        a.check(("message.guardvillagersgarrison.net.found_in_padding").equals(lastResult(inbox)), "with the padding reason: " + lastResult(inbox));
        a.check(lastPrompt(inbox) != null && lastPrompt(inbox).candidate().equals(Optional.of(home.id())), "and asks again with join only");

        // The direct service call guards the land too.
        var done = io.github.linusx1402.garrison.command.SettlementService.found(player, a.level, pad, "Rivermark");
        a.check(done.settlement() == null && a.data().settlements().size() == settlements, "found() itself refuses padded land");

        // Open the prompt on free land, then a neighbour claims the spot: the stale found answer is refused.
        BlockPos free = a.free();
        inbox.clear();
        a.stand(player, free);
        a.place(free, player);
        checkFree(a, inbox, free, "free land");
        a.data().registerSettlement(SettlementKind.BOARD, a.level.dimension(), free.offset(0, 0, 0));
        int afterClaim = a.data().settlements().size();
        inbox.clear();
        ServerHandlers.onPromptAnswer(player, new BoardPromptAnswerPayload(free, Optional.empty(), false, "Latecomer"));
        a.check(a.data().settlements().size() == afterClaim, "claimed meanwhile: nothing is founded");
        // Same for padding that appeared meanwhile.
        BlockPos next = a.inChunk(11);
        inbox.clear();
        a.stand(player, next);
        a.place(next, player);
        checkFree(a, inbox, next, "second free spot");
        a.data().registerSettlement(SettlementKind.BOARD, a.level.dimension(), a.inChunk(13));
        int afterPad = a.data().settlements().size();
        inbox.clear();
        ServerHandlers.onPromptAnswer(player, new BoardPromptAnswerPayload(next, Optional.empty(), false, "Latecomer"));
        a.check(a.data().settlements().size() == afterPad, "padded meanwhile: nothing is founded");
        a.check(lastResult(inbox).equals(NET + "prompt_stale") || lastPrompt(inbox) != null, "and the player is asked again: " + lastResult(inbox));
    }

    /** Founding on free land: 3x3 land, Outpost; next to a settlement the claim shrinks and stays connected; dissolving frees it. */
    private static void foundClaimsLand(Arena a) {
        Settlement home = a.home();
        BlockPos free = a.free();
        List<CustomPacketPayload> inbox = new ArrayList<>();
        ServerPlayer player = a.player(free, inbox);
        rank(a, player);
        a.place(free, player);
        ServerHandlers.onPromptAnswer(player, new BoardPromptAnswerPayload(free, Optional.empty(), false, "Rivermark"));
        Settlement founded = a.data().settlementAt(a.level.dimension(), free).orElseThrow();
        var land = a.data().land(founded.id()).orElseThrow();
        a.check(land.chunks().size() == 9 && land.contains(io.github.linusx1402.garrison.land.LandGeometry.of(free)), "3x3 land around the desk: " + land.chunks().size());
        a.check(land.level() == io.github.linusx1402.garrison.land.SettlementLevel.OUTPOST, "founded as an Outpost");
        a.check(a.data().settlementAt(a.level.dimension(), a.at(0, 0)).filter(s -> s.id().equals(home.id())).isPresent(),
                "the home land is untouched: " + a.data().settlementAt(a.level.dimension(), a.at(0, 0)) + " vs " + home);

        // Dissolve releases the chunks.
        io.github.linusx1402.garrison.command.SettlementService.dissolve(a.level.getServer(), founded);
        a.check(a.data().settlementAt(a.level.dimension(), free).isEmpty(), "dissolving frees the desk chunk");
        a.check(land.chunks().stream().allMatch(c -> a.data().chunkFree(a.level.dimension(), c, null) || a.data().paddingSettlementAt(a.level.dimension(), c.getWorldPosition()).isPresent()),
                "no chunk of the old land is still claimed");
        a.check(land.chunks().stream().noneMatch(c -> a.data().settlementAtChunk(a.level.dimension(), c).isPresent()), "every chunk is unowned again");

        // Next to a settlement: a desk right behind the padding ring loses the padded column.
        BlockPos next = a.inChunk(3);
        a.stand(player, next);
        a.place(next, player);
        ServerHandlers.onPromptAnswer(player, new BoardPromptAnswerPayload(next, Optional.empty(), false, "Edgetown"));
        Settlement edge = a.data().settlementAt(a.level.dimension(), next).orElseThrow();
        var edgeLand = a.data().land(edge.id()).orElseThrow();
        a.check(edgeLand.chunks().size() < 9 && !edgeLand.chunks().isEmpty(), "next to a padded chunk the claim shrinks: " + edgeLand.chunks().size());
        a.check(io.github.linusx1402.garrison.land.LandGeometry.connected(edgeLand.chunks()), "and stays connected");
        a.check(edgeLand.chunks().stream().noneMatch(c -> a.data().settlementAtChunk(a.level.dimension(), c).filter(s -> s.id().equals(home.id())).isPresent()),
                "none of it is home land");
    }

    /** Placed 150 blocks out: prompt, refusals, join, then break and place again. */
    private static void joinAndBreak(Arena a) {
        Settlement home = a.home();
        Territory gate = Territory.create(UUID.randomUUID(), "Gate", home.id());
        a.data().putTerritory(gate);
        String name = a.data().name(home.id());
        int settlements = a.data().settlements().size();
        BlockPos board = a.pad();
        List<CustomPacketPayload> inbox = new ArrayList<>();
        ServerPlayer player = a.player(board, inbox);

        a.place(board, player);
        a.check(a.data().settlements().size() == settlements, "placing in the padding registers nothing");
        a.check(a.data().settlementAt(a.level.dimension(), board).isEmpty(), "nothing covers the board");
        checkPrompt(a, inbox, home, board, "placement");

        inbox.clear();
        ServerHandlers.openBoard(player, board);
        checkPrompt(a, inbox, home, board, "using it again");

        inbox.clear();
        ServerHandlers.onBoardAction(player, new BoardActionPayload(board, new BoardAction.CreateTerritory("North")));
        a.check((NET + "board_unbound").equals(lastResult(inbox)), "a board action is refused: " + lastResult(inbox));
        a.check(lastView(inbox) == null, "no board view after a refused action");
        inbox.clear();
        ServerHandlers.onBoardAction(player, new BoardActionPayload(board, new BoardAction.Refresh()));
        a.check((NET + "board_unbound").equals(lastResult(inbox)), "Refresh is refused: " + lastResult(inbox));
        a.check(a.data().settlements().size() == settlements, "Refresh founds nothing");
        a.check(a.data().binding(a.level.dimension(), board).isEmpty(), "no binding yet");

        inbox.clear();
        ServerHandlers.onPromptAnswer(player, new BoardPromptAnswerPayload(board, Optional.of(home.id()), true, ""));
        a.check(a.data().binding(a.level.dimension(), board).filter(home.id()::equals).isPresent(), "join saves the binding");
        BoardViewPayload view = lastView(inbox);
        a.check(view != null && view.open() && view.boardPos().equals(board), "join opens the board");
        a.check(view.snapshot().settlementId().equals(home.id()), "the board shows the candidate");
        a.check(view.snapshot().territories().stream().anyMatch(t -> t.territory().id().equals(gate.id())), "with its territories");
        a.check(a.data().settlementAt(a.level.dimension(), board).isEmpty(), "the settlement did not grow");
        a.check(a.data().settlements().size() == settlements, "join registers nothing");

        // A joined board works like any board of the settlement.
        inbox.clear();
        ServerHandlers.openBoard(player, board);
        a.check(lastPrompt(inbox) == null && lastView(inbox) != null && lastView(inbox).snapshot().settlementId().equals(home.id()),
                "using the joined board opens it");
        inbox.clear();
        ServerHandlers.onBoardAction(player, new BoardActionPayload(board, new BoardAction.Refresh()));
        a.check(lastView(inbox) != null && lastView(inbox).snapshot().settlementId().equals(home.id()), "Refresh works on a joined board");

        // 2.4: breaking keeps everything but the binding.
        a.level.removeBlock(board, false);
        a.check(a.data().binding(a.level.dimension(), board).isEmpty(), "breaking drops the binding");
        a.check(a.data().settlement(home.id()).isPresent(), "breaking keeps the settlement");
        a.check(a.data().territory(gate.id()).isPresent(), "breaking keeps the territories");
        a.check(name.equals(a.data().name(home.id())), "breaking keeps the name");

        inbox.clear();
        a.place(board, player);
        checkPrompt(a, inbox, home, board, "placed again in the ring");

        // A lost binding (board replaced without neighbour updates) is pruned when the position is read.
        a.data().bind(a.level.dimension(), board, home.id());
        a.level.setBlock(board, Blocks.STONE.defaultBlockState(), 2);
        a.check(a.data().binding(a.level.dimension(), board).isPresent(), "a silent replacement leaves the binding");
        a.check(GarrisonBoardBlock.resolve(a.level, board, false) instanceof io.github.linusx1402.garrison.block.BoardResolution.Padding,
                "the resolver ignores a binding without a board");
        a.check(a.data().binding(a.level.dimension(), board).isEmpty(), "and prunes it");

        // On claimed land a board reconnects without a question.
        BlockPos inside = a.inChunk(1);
        List<CustomPacketPayload> inbox2 = new ArrayList<>();
        ServerPlayer near = a.player(inside, inbox2);
        a.place(inside, near);
        a.check(lastPrompt(inbox2) == null, "no prompt on claimed land");
        ServerHandlers.openBoard(near, inside);
        a.check(lastView(inbox2) != null && lastView(inbox2).snapshot().settlementId().equals(home.id()), "the board inside reconnects");
        a.level.removeBlock(inside, false);
        a.check(a.data().settlement(home.id()).isPresent() && a.data().territory(gate.id()).isPresent(), "an unbound board breaks without loss");
        a.place(inside, near);
        a.check(GarrisonBoardBlock.resolveSettlement(a.level, inside).id().equals(home.id()), "and reconnects when placed again");
    }

    private static void rank(Arena a, ServerPlayer player) {
        a.data().updateStanding(player.getUUID(), s -> s.withCommander(true));
    }

    private static void found(Arena a) {
        Settlement home = a.home();
        int settlements = a.data().settlements().size();
        BlockPos board = a.free();
        List<CustomPacketPayload> inbox = new ArrayList<>();
        ServerPlayer player = a.player(board, inbox);
        rank(a, player);
        a.place(board, player);
        checkFree(a, inbox, board, "placement");
        a.check(lastPrompt(inbox).found() == io.github.linusx1402.garrison.rules.FoundState.OK, "a commander may found");
        a.check(a.data().settlements().size() == settlements, "placement founds nothing");

        inbox.clear();
        ServerHandlers.onPromptAnswer(player, new BoardPromptAnswerPayload(board, Optional.empty(), false, "Rivermark"));
        a.check(a.data().settlements().size() == settlements + 1, "found registers one settlement");
        Settlement founded = a.data().settlementAt(a.level.dimension(), board).orElseThrow();
        a.check(!founded.id().equals(home.id()) && founded.kind() == SettlementKind.BOARD && founded.center().equals(board),
                "a BOARD settlement centred on the board: " + founded);
        a.check(a.data().access(founded.id()).owner().equals(Optional.of(player.getUUID())), "the founder owns it");
        a.check(a.data().names(founded.id()).custom().equals("Rivermark") && a.data().name(founded.id()).equals("Rivermark"),
                "under the chosen name as a custom name");
        a.check(a.data().binding(a.level.dimension(), board).isEmpty(), "found saves no binding");
        BoardViewPayload view = lastView(inbox);
        a.check(view != null && view.open() && view.snapshot().settlementId().equals(founded.id()), "found opens the new board");
        a.check(GarrisonBoardBlock.resolveSettlement(a.level, board).id().equals(founded.id()), "the board resolves to it");

        // The board is bound now: a second answer does nothing.
        inbox.clear();
        ServerHandlers.onPromptAnswer(player, new BoardPromptAnswerPayload(board, Optional.of(home.id()), true, ""));
        a.check(a.data().binding(a.level.dimension(), board).isEmpty(), "a second answer binds nothing");
        a.check(inbox.isEmpty() && a.data().settlements().size() == settlements + 1, "a second answer does nothing");
    }

    /** No rank, at the limit, a bad or taken name, a blacklisted join, and closing: nothing is founded or bound. */
    private static void foundRefusals(Arena a) {
        Settlement home = a.home();
        int settlements = a.data().settlements().size();
        BlockPos board = a.free();
        List<CustomPacketPayload> inbox = new ArrayList<>();
        ServerPlayer player = a.player(board, inbox);
        a.place(board, player);
        a.check(lastPrompt(inbox).found() == io.github.linusx1402.garrison.rules.FoundState.NO_RANK, "no rank: the prompt says so");

        String key = "message.guardvillagersgarrison.settlement.";
        ServerHandlers.onPromptAnswer(player, new BoardPromptAnswerPayload(board, Optional.empty(), false, "Rivermark"));
        a.check((key + "found_no_rank").equals(lastResult(inbox)), "no rank: " + lastResult(inbox));
        a.check(a.data().settlements().size() == settlements, "no rank founds nothing");

        rank(a, player);
        for (String bad : new String[] {"", "   ", "bad\u0007name"}) {
            inbox.clear();
            ServerHandlers.onPromptAnswer(player, new BoardPromptAnswerPayload(board, Optional.empty(), false, bad));
            a.check((key + "bad_name").equals(lastResult(inbox)), "bad name: " + lastResult(inbox));
        }
        inbox.clear();
        ServerHandlers.onPromptAnswer(player, new BoardPromptAnswerPayload(board, Optional.empty(),
                false, a.data().name(home.id())));
        a.check((key + "name_taken").equals(lastResult(inbox)), "taken name: " + lastResult(inbox));
        a.check(a.data().settlements().size() == settlements, "bad and taken names found nothing");

        // The limit counts owned settlements, however they were acquired.
        int limit = io.github.linusx1402.garrison.GarrisonConfig.OWNED_SETTLEMENT_LIMIT.get();
        for (int i = 0; i < limit; i++) {
            Settlement other = a.data().registerSettlement(SettlementKind.BOARD, a.level.dimension(), a.at(0, 400 + 400 * i));
            a.data().setAccess(other.id(), a.data().access(other.id()).withOwner(Optional.of(player.getUUID())));
        }
        int withOthers = a.data().settlements().size();
        inbox.clear();
        ServerHandlers.onPromptAnswer(player, new BoardPromptAnswerPayload(board, Optional.empty(), false, "Rivermark"));
        a.check((key + "found_limit").equals(lastResult(inbox)), "at the limit: " + lastResult(inbox));
        a.check(a.data().settlements().size() == withOthers, "the limit founds nothing");
        inbox.clear();
        ServerHandlers.openBoard(player, board);
        a.check(lastPrompt(inbox) != null && lastPrompt(inbox).found() == io.github.linusx1402.garrison.rules.FoundState.LIMIT
                && lastPrompt(inbox).limit() == limit, "the prompt shows the limit");

        // A blacklist keeps a player out of the join, not out of founding.
        a.data().setAccess(home.id(), a.data().access(home.id()).withOwner(Optional.of(UUID.randomUUID()))
                .withBlacklisted(player.getUUID()));
        BlockPos pad = a.pad();
        a.stand(player, pad);
        a.place(pad, player);
        inbox.clear();
        ServerHandlers.onPromptAnswer(player, new BoardPromptAnswerPayload(pad, Optional.of(home.id()), true, ""));
        a.check((NET + "join_blacklisted").equals(lastResult(inbox)), "blacklisted join: " + lastResult(inbox));
        a.check(a.data().binding(a.level.dimension(), pad).isEmpty(), "a refused join binds nothing");
        a.check(lastView(inbox) == null, "and opens nothing");
    }

    private static void refusals(Arena a) {
        Settlement home = a.home();
        int settlements = a.data().settlements().size();
        BlockPos board = a.pad();
        List<CustomPacketPayload> inbox = new ArrayList<>();
        ServerPlayer player = a.player(board, inbox);
        a.place(board, player);

        List<CustomPacketPayload> farInbox = new ArrayList<>();
        ServerPlayer far = a.player(a.at(170, 0), farInbox);
        ServerHandlers.onPromptAnswer(far, new BoardPromptAnswerPayload(board, Optional.of(home.id()), true, ""));
        a.check((NET + "too_far").equals(lastResult(farInbox)), "beyond board reach: " + lastResult(farInbox));

        inbox.clear();
        ServerHandlers.onPromptAnswer(player, new BoardPromptAnswerPayload(board.east(), Optional.of(home.id()), true, ""));
        a.check((NET + "no_board").equals(lastResult(inbox)), "not a board: " + lastResult(inbox));

        inbox.clear();
        ServerHandlers.onPromptAnswer(player, new BoardPromptAnswerPayload(board, Optional.of(UUID.randomUUID()), true, ""));
        a.check((NET + "prompt_stale").equals(lastResult(inbox)), "stale candidate: " + lastResult(inbox));
        checkPrompt(a, inbox, home, board, "after a stale answer");

        a.check(a.data().binding(a.level.dimension(), board).isEmpty(), "refusals bind nothing");
        a.check(a.data().settlements().size() == settlements, "refusals found nothing");
        a.check(a.data().binding(a.level.dimension(), board.east()).isEmpty(), "nothing is bound at the wrong position");
    }

    private static void insideOrBeyond(Arena a) {
        Settlement home = a.home();
        int settlements = a.data().settlements().size();
        BlockPos inside = a.inChunk(1);
        List<CustomPacketPayload> inbox = new ArrayList<>();
        ServerPlayer player = a.player(inside, inbox);
        a.place(inside, player);
        a.check(lastPrompt(inbox) == null, "no prompt at 90 blocks");
        a.check(GarrisonBoardBlock.resolveSettlement(a.level, inside).id().equals(home.id()), "at 90 blocks the board joins");

        BlockPos beyond = a.at(200, 0);
        List<CustomPacketPayload> inbox2 = new ArrayList<>();
        ServerPlayer player2 = a.player(beyond, inbox2);
        rank(a, player2);
        a.place(beyond, player2);
        a.check(a.data().settlements().size() == settlements, "at 200 blocks placement founds nothing");
        BoardPromptPayload prompt = lastPrompt(inbox2);
        a.check(prompt != null && prompt.candidate().isEmpty() && prompt.found() == io.github.linusx1402.garrison.rules.FoundState.OK,
                "at 200 blocks the prompt has no candidate");
        inbox2.clear();
        ServerHandlers.openBoard(player2, beyond);
        a.check(lastPrompt(inbox2) != null && lastView(inbox2) == null && a.data().settlements().size() == settlements, "using it founds nothing either");
        ServerHandlers.onPromptAnswer(player2, new BoardPromptAnswerPayload(beyond, Optional.empty(), false, "Far Field"));
        a.check(a.data().settlements().size() == settlements + 1, "the answer founds");
        Settlement founded = a.data().settlementAt(a.level.dimension(), beyond).orElseThrow();
        a.check(founded.center().equals(beyond) && founded.kind() == SettlementKind.BOARD, "a BOARD settlement at the board");
        a.check(a.data().access(founded.id()).owner().equals(Optional.of(player2.getUUID())), "owned by the founder");
    }

    private static void withoutPlayer(Arena a) {
        Settlement home = a.home();
        int settlements = a.data().settlements().size();

        // Refresh only reads: a board with nothing near it is refused, not founded.
        BlockPos lonely = a.at(300, 0);
        a.level.setBlock(lonely.below(), Blocks.STONE.defaultBlockState(), 3);
        a.level.setBlock(lonely, ModBlocks.GARRISON_BOARD.get().defaultBlockState(), 3);
        List<CustomPacketPayload> lonelyInbox = new ArrayList<>();
        ServerPlayer visitor = a.player(lonely, lonelyInbox);
        ServerHandlers.onBoardAction(visitor, new BoardActionPayload(lonely, new BoardAction.Refresh()));
        a.check((NET + "board_unbound").equals(lastResult(lonelyInbox)), "Refresh on an unbound board: " + lastResult(lonelyInbox));
        a.check(a.data().settlements().size() == settlements, "Refresh founds nothing");

        BlockPos ring = a.pad();
        a.place(ring, null);
        a.check(a.data().settlements().size() == settlements, "placed by nobody in the ring: nothing is founded");
        a.check(a.data().binding(a.level.dimension(), ring).isEmpty(), "and nothing is bound");
        List<CustomPacketPayload> inbox = new ArrayList<>();
        ServerPlayer player = a.player(ring, inbox);
        ServerHandlers.openBoard(player, ring);
        checkPrompt(a, inbox, home, ring, "the first player to use it");

        // Outside the ring placement by nobody founds nothing either; inside the radius it joins.
        a.place(lonely, null);
        a.check(a.data().settlements().size() == settlements, "placed by nobody beyond the ring: nothing is founded");
        BlockPos inside = a.inChunk(1);
        a.place(inside, null);
        a.check(a.data().settlements().size() == settlements, "placed by nobody inside the radius: joins");
        Settlement joined = GarrisonBoardBlock.resolve(a.level, inside, false).settlementOrNull();
        a.check(joined != null && joined.id().equals(home.id()), "joins the home settlement");
    }

    /** Placing a desk does nothing (no binding, no settlement, no packet); the right-click joins, or prompts. */
    private static void placeDoesNothing(Arena a) {
        Settlement home = a.home();
        int settlements = a.data().settlements().size();

        BlockPos inside = a.inChunk(1);
        List<CustomPacketPayload> insideInbox = new ArrayList<>();
        ServerPlayer inCommander = a.player(inside, insideInbox);
        rank(a, inCommander);
        a.put(inside, inCommander);
        a.check(a.data().binding(a.level.dimension(), inside).isEmpty(), "inside a settlement: placing binds nothing");
        a.check(a.data().settlements().size() == settlements && insideInbox.isEmpty(), "inside a settlement: no settlement, no packet");
        ServerHandlers.openBoard(inCommander, inside);
        a.check(lastView(insideInbox) != null && lastView(insideInbox).snapshot().settlementId().equals(home.id()), "the right-click joins");

        BlockPos ring = a.pad();
        List<CustomPacketPayload> ringInbox = new ArrayList<>();
        ServerPlayer ringCommander = a.player(ring, ringInbox);
        rank(a, ringCommander);
        a.put(ring, ringCommander);
        a.check(a.data().binding(a.level.dimension(), ring).isEmpty(), "in the ring: placing binds nothing");
        a.check(a.data().settlements().size() == settlements && ringInbox.isEmpty(), "in the ring: no settlement, no packet");
        ServerHandlers.openBoard(ringCommander, ring);
        checkPrompt(a, ringInbox, home, ring, "the right-click");

        BlockPos empty = a.at(300, 0);
        List<CustomPacketPayload> emptyInbox = new ArrayList<>();
        ServerPlayer emptyCommander = a.player(empty, emptyInbox);
        rank(a, emptyCommander);
        a.put(empty, emptyCommander);
        a.check(a.data().binding(a.level.dimension(), empty).isEmpty(), "on empty ground: placing binds nothing");
        a.check(a.data().settlements().size() == settlements && emptyInbox.isEmpty(), "on empty ground: no settlement, no packet");
        ServerHandlers.openBoard(emptyCommander, empty);
        BoardPromptPayload prompt = lastPrompt(emptyInbox);
        a.check(prompt != null && prompt.candidate().isEmpty() && a.data().settlements().size() == settlements, "the right-click asks, founds nothing");
    }
}

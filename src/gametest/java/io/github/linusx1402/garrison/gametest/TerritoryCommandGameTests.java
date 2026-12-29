package io.github.linusx1402.garrison.gametest;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.command.GuardOrders;
import io.github.linusx1402.garrison.command.TerritoryService;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.model.SettlementKind;
import io.github.linusx1402.garrison.model.Territory;
import io.github.linusx1402.garrison.network.OrdersTerritoryPayload;
import io.github.linusx1402.garrison.network.GarrisonNetwork;
import io.github.linusx1402.garrison.registry.ModAttachments;
import io.github.linusx1402.garrison.registry.ModDataComponents;
import io.github.linusx1402.garrison.registry.ModItems;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.ParseContext;
import net.minecraft.commands.ServerPlayerSuggestionContext;
import net.minecraft.commands.SuggestionBox;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.LevelBasedPermissionSet;
import net.minecraft.server.players.ServerOpListEntry;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.GuardEntityType;
import tallestegg.guardvillagers.common.entities.Guard;

/** S12a: the operator command that lists and deletes territories. */
// Dedicated-server dist only: the integrated server of runClient would otherwise sync these tests to the client and fail the join.
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class TerritoryCommandGameTests {
    /** Far from every other test, so "nearest settlement" always means one of these. */
    private static int nextX = 3_000_000;

    private TerritoryCommandGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        register(event, "territory_command_operator_deletes", 20_000, TerritoryCommandGameTests::operatorDeletes);
        register(event, "territory_command_refused_without_permission", TerritoryCommandGameTests::refusedWithoutPermission);
        register(event, "territory_command_names", TerritoryCommandGameTests::names);
        register(event, "territory_command_lookalikes", TerritoryCommandGameTests::lookalikes);
        register(event, "territory_command_needs_nearby_settlement", TerritoryCommandGameTests::needsNearbySettlement);
        register(event, "territory_command_console", TerritoryCommandGameTests::console);
    }

    private static void register(RegisterGameTestsEvent event, String name, Consumer<GameTestHelper> body) {
        register(event, name, 60, body);
    }

    private static void register(RegisterGameTestsEvent event, String name, int ticks, Consumer<GameTestHelper> body) {
        Identifier id = Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, name);
        var env = event.registerEnvironment(id);
        event.registerTest(id, new GarrisonGameTests.LambdaTest(
                new TestData<>(env, Identifier.withDefaultNamespace("empty"), ticks, 1, true), body));
    }

    // ---- fixtures -------------------------------------------------------------------------------------------

    private static MinecraftServer server(GameTestHelper helper) {
        return helper.getLevel().getServer();
    }

    private static GarrisonData data(GameTestHelper helper) {
        return GarrisonData.get(server(helper));
    }

    private static Settlement settlement(GameTestHelper helper) {
        nextX += 10_000;
        return data(helper).registerSettlement(SettlementKind.BOARD, helper.getLevel().dimension(), new BlockPos(nextX, 64, 0));
    }

    private static Territory territory(GameTestHelper helper, Settlement settlement, String name, UUID owner) {
        Territory t = Territory.create(UUID.randomUUID(), name, settlement.id());
        data(helper).putTerritory(t);
        return t;
    }

    private static boolean exists(GameTestHelper helper, Territory t) {
        return data(helper).territory(t.id()).isPresent();
    }

    @SuppressWarnings("deprecation")
    private static ServerPlayer player(GameTestHelper helper) {
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        Vec3 at = helper.absoluteVec(new Vec3(1.5, 1, 1.5));
        player.setPos(at.x, at.y, at.z);
        return player;
    }

    private static CommandSourceStack at(CommandSourceStack source, Settlement settlement) {
        return source.withPosition(Vec3.atCenterOf(settlement.center().offset(20, 0, 5)));
    }

    /** The console's own source, with its output collected. */
    private static CommandSourceStack console(GameTestHelper helper, List<Component> output) {
        return server(helper).createCommandSourceStack().withSource(new CommandSource() {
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
        });
    }

    /** The result of the command, or the translation key of its error ("" for a vanilla syntax error). */
    private static Object run(GameTestHelper helper, CommandSourceStack source, String command) {
        try {
            // Parsed with the source's own permissions, exactly as a typed command, but errors are thrown instead of sent.
            var parsed = server(helper).getCommands().parseBox().parse(command, ParseContext.of(source)).unpack();
            return parsed.executeAll(source, (context, success, result) -> {});
        } catch (CommandSyntaxException e) {
            return e.getRawMessage() instanceof Component c && c.getContents() instanceof TranslatableContents t
                    && t.getKey().startsWith("commands.guardvillagersgarrison.") ? t.getKey() : "";
        }
    }

    /** Runs the body while the player is an operator and stands near the settlement; both are undone afterwards. */
    private static void asOperatorAt(GameTestHelper helper, ServerPlayer player, Settlement settlement, Runnable body) {
        var players = server(helper).getPlayerList();
        Vec3 before = player.position();
        // Not PlayerList.op: the test server's default operator level is the lowest one.
        players.getOps().add(new ServerOpListEntry(player.nameAndId(), LevelBasedPermissionSet.GAMEMASTER, false));
        player.setPos(Vec3.atCenterOf(settlement.center()));
        try {
            body.run();
        } finally {
            player.setPos(before);
            players.deop(player.nameAndId());
        }
    }

    /** The subcommands of /garrison that this player's client knows, or null when it does not know /garrison. */
    private static List<String> commandTree(GameTestHelper helper, ServerPlayer player) {
        var garrison = server(helper).getCommands().suggestionBox().toPacket(player)
                .getRoot(SuggestionBox.COMMAND_NODE_BUILDER).getChild("garrison");
        return garrison == null ? null : garrison.getChildren().stream().map(n -> n.getName()).sorted().toList();
    }

    private static List<String> suggest(GameTestHelper helper, ServerPlayer player, String typed) {
        // What the server answers when this player's client asks for completions.
        return server(helper).getCommands().suggestionBox().parse(typed, new ServerPlayerSuggestionContext(player))
                .computeSuggestions().join().getList().stream().map(s -> s.getText()).toList();
    }

    private static void expect(GameTestHelper helper, boolean condition, String message) {
        helper.assertTrue(condition, message);
    }

    private static void same(GameTestHelper helper, Object actual, Object expected, String message) {
        helper.assertTrue(expected.equals(actual), message + ": expected " + expected + ", got " + actual);
    }

    // ---- tests ----------------------------------------------------------------------------------------------

    private static void operatorDeletes(GameTestHelper helper) {
        ServerPlayer owner = player(helper);
        data(helper).updateStanding(owner.getUUID(), s -> s.withCommander(true));
        Settlement settlement = settlement(helper);
        BlockPos spot = settlement.center().offset(2, 0, 2);
        helper.getLevel().setChunkForced(spot.getX() >> 4, spot.getZ() >> 4, true);
        // Guards are only found in a chunk that is entity-ticking, which takes the server a few ticks to reach.
        helper.startSequence().thenWaitUntil(() -> expect(helper, helper.getLevel().isPositionEntityTicking(spot), "the settlement's chunk ticks"))
                .thenExecute(() -> operatorDeletesAt(helper, owner, settlement));
    }

    private static void operatorDeletesAt(GameTestHelper helper, ServerPlayer owner, Settlement settlement) {
        Territory target = territory(helper, settlement, "Gate", owner.getUUID());
        Territory other = territory(helper, settlement, "Wall", owner.getUUID());
        Guard guard = guard(helper, owner, target, settlement);
        Guard bystander = guard(helper, owner, other, settlement);

        // The owner's client draws the territory through the orders; it must hear about the deletion at once.
        ItemStack orders = new ItemStack(ModItems.ORDERS_SCROLL.get());
        orders.set(ModDataComponents.ACTIVE_TERRITORY.get(), target.id());
        List<CustomPacketPayload> sent = new ArrayList<>();
        GarrisonNetwork.intercept(owner.getUUID(), sent::add);
        owner.setItemInHand(InteractionHand.MAIN_HAND, orders);
        io.github.linusx1402.garrison.network.OrdersSync.sync(owner);
        expect(helper, sent.getLast() instanceof OrdersTerritoryPayload p && !p.isEmpty(), "the owner's client knows the territory");

        // A real operator account without rank or trust, not a raised permission on the source.
        ServerPlayer op = player(helper);
        asOperatorAt(helper, op, settlement, () -> same(helper, run(helper, op.createCommandSourceStack(), "garrison territory delete Gate"),
                1, "the operator deletes another player's territory"));
        expect(helper, !exists(helper, target) && exists(helper, other), "only that territory is gone");
        GuardDuty expected = GuardDuty.UNASSIGNED.withCommander(Optional.of(owner.getUUID())).withRole(GuardRole.HOME)
                .withHome(Optional.of(GlobalPos.of(settlement.dimension(), settlement.center())))
                .withMembership(io.github.linusx1402.garrison.model.Membership.NONE.joined(settlement.id(), 1L));
        same(helper, guard.getData(ModAttachments.GUARD_DUTY), expected, "its guard goes home and keeps its commander");
        same(helper, bystander.getData(ModAttachments.GUARD_DUTY).territoryId(), Optional.of(other.id()), "other guards are untouched");
        expect(helper, sent.getLast() instanceof OrdersTerritoryPayload p && p.isEmpty(), "the owner's client is updated: " + sent.getLast());
        release(helper, settlement, guard, bystander);
        helper.succeed();
    }

    /**
     * The guard stands at the settlement, as territory edits find guards by a box around it. Its chunk is loaded for
     * the test and released by {@link #release}.
     */
    private static Guard guard(GameTestHelper helper, ServerPlayer commander, Territory territory, Settlement settlement) {
        ServerLevel level = helper.getLevel();
        BlockPos at = settlement.center().offset(2, 0, 2);
        level.setChunkForced(at.getX() >> 4, at.getZ() >> 4, true);
        level.getChunk(at.getX() >> 4, at.getZ() >> 4);
        Guard guard = GuardEntityType.GUARD.get().create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        guard.setPos(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        guard.setPersistenceRequired();
        // A member of the territory's settlement, as every assigned guard is (invariant I1, M3a-S3).
        guard.setData(ModAttachments.GUARD_DUTY, GuardDuty.UNASSIGNED.withRole(GuardRole.AREA)
                .withCommander(Optional.of(commander.getUUID())).withTerritoryId(Optional.of(territory.id()))
                .withMembership(io.github.linusx1402.garrison.model.Membership.NONE.joined(settlement.id(), 1L)));
        level.addFreshEntity(guard);
        return guard;
    }

    private static void release(GameTestHelper helper, Settlement settlement, Guard... guards) {
        for (Guard g : guards) g.discard();
        BlockPos at = settlement.center().offset(2, 0, 2);
        helper.getLevel().setChunkForced(at.getX() >> 4, at.getZ() >> 4, false);
    }

    private static void refusedWithoutPermission(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        // Even the rank and owning the territory do not open the command.
        data(helper).updateStanding(player.getUUID(), s -> s.withCommander(true));
        Settlement settlement = settlement(helper);
        Territory t = territory(helper, settlement, "Gate", player.getUUID());
        CommandSourceStack source = at(player.createCommandSourceStack(), settlement);
        same(helper, run(helper, source, "garrison territory delete Gate"), "", "delete is an unknown command");
        same(helper, run(helper, source, "garrison territory list"), "", "list is an unknown command");
        expect(helper, exists(helper, t), "the territory is still there");
        expect(helper, suggest(helper, player, "garrison territory delete ").isEmpty(), "no territory names leak");
        expect(helper, suggest(helper, player, "garrison territory list ").isEmpty(), "no settlement positions leak");
        expect(helper, commandTree(helper, player) == null, "the client never hears of /garrison");
        // Control: the same player as an operator.
        asOperatorAt(helper, player, settlement, () -> {
            same(helper, commandTree(helper, player), List.of("commander", "release", "reputation", "settlement", "territory"), "control: an operator's client knows all of it");
            same(helper, suggest(helper, player, "garrison territory delete "), List.of("Gate"), "control: names are suggested");
            same(helper, run(helper, player.createCommandSourceStack(), "garrison territory delete Gate"), 1, "control: it works");
        });
        helper.succeed();
    }

    private static void names(GameTestHelper helper) {
        Settlement settlement = settlement(helper);
        ServerPlayer op = player(helper);
        UUID owner = UUID.randomUUID();
        Territory spaced = territory(helper, settlement, "North \"Old\" Gate", owner);
        Territory twinA = territory(helper, settlement, "Twin", owner);
        Territory twinB = territory(helper, settlement, "Twin", UUID.randomUUID());
        // Named like the short form of twin A, so that form no longer means one territory.
        Territory impostor = territory(helper, settlement, "Twin#" + twinA.id().toString().substring(0, 8), owner);
        // A name no client can type in a command.
        Territory untypable = territory(helper, settlement, "\u00a7cRed", owner);
        String prefix = "garrison territory delete ";

        asOperatorAt(helper, op, settlement, () -> {
            CommandSourceStack source = op.createCommandSourceStack();
            List<String> all = suggest(helper, op, prefix);
            same(helper, all.size(), 5, "every territory is suggested once, " + all);
            expect(helper, all.contains("\"North \\\"Old\\\" Gate\""), "a name with spaces and quotes is quoted: " + all);
            expect(helper, all.contains("\"Twin#" + twinB.id().toString().substring(0, 8) + "\""), "a duplicate name gets a suffix: " + all);
            expect(helper, all.contains(twinA.id().toString()), "a contested suffix falls back to the ID: " + all);
            expect(helper, all.contains(untypable.id().toString()) || all.contains("\"" + untypable.id() + "\""), "an untypable name uses the ID: " + all);
            same(helper, suggest(helper, op, prefix + "nor").size(), 1, "typing without a quote finds the name");
            same(helper, suggest(helper, op, prefix + "\"North \\\"O").size(), 1, "typing on inside the quotes finds it too");

            same(helper, run(helper, source, prefix + "Twin"), "commands.guardvillagersgarrison.territory.ambiguous", "a duplicate name alone");
            same(helper, run(helper, source, prefix + "Nobody"), "commands.guardvillagersgarrison.territory.unknown", "an unknown name");
            same(helper, data(helper).territoriesOf(settlement.id()).size(), 5, "refusals delete nothing");

            // Each suggestion deletes exactly its own territory.
            same(helper, run(helper, source, prefix + "\"North \\\"Old\\\" Gate\""), 1, "quoted name");
            expect(helper, !exists(helper, spaced), "the spaced one is gone");
            same(helper, run(helper, source, prefix + twinA.id()), 1, "full ID");
            expect(helper, !exists(helper, twinA) && exists(helper, twinB) && exists(helper, impostor), "only twin A is gone");
            for (String suggestion : suggest(helper, op, prefix)) same(helper, run(helper, source, prefix + suggestion), 1, suggestion);
            expect(helper, data(helper).territoriesOf(settlement.id()).isEmpty(), "every suggestion worked");
        });
        helper.succeed();
    }

    private static void lookalikes(GameTestHelper helper) {
        Settlement settlement = settlement(helper);
        ServerPlayer op = player(helper);
        data(helper).updateStanding(op.getUUID(), s -> s.withCommander(true));
        UUID steve = UUID.randomUUID();
        data(helper).updateStanding(steve, s -> s.withLastKnownName("LookalikeSteve"));

        // New names: hidden characters never get in, through create or rename.
        var created = TerritoryService.create(op, settlement, "\u202eGa\u200cte\u2069 ");
        expect(helper, created.result().success(), "a name with hidden characters is accepted without them");
        same(helper, data(helper).territory(created.id()).orElseThrow().name(), "Gate", "create cleans");
        expect(helper, TerritoryService.rename(op, created.id(), "T\u00fcr\u200b \u5317").success(), "rename accepted");
        same(helper, data(helper).territory(created.id()).orElseThrow().name(), "T\u00fcr \u5317", "rename cleans and keeps other languages");
        expect(helper, !TerritoryService.rename(op, created.id(), "\u00a7kx").success() && !TerritoryService.rename(op, created.id(), "\u200b").success(),
                "a section sign or nothing visible is refused");
        data(helper).removeTerritory(created.id());
        // The owner shown in the list is now the settlement's owner; its name is the text a hostile territory name tries to imitate.
        data(helper).setAccess(settlement.id(), io.github.linusx1402.garrison.model.SettlementAccess.NONE.withOwner(Optional.of(steve)));

        // Names saved before that rule.
        Territory gate = territory(helper, settlement, "Gate", steve);
        Territory fake = territory(helper, settlement, "Gate\u200c", UUID.randomUUID());
        Territory forged = territory(helper, settlement, "\u202eWall\", owner: Nobody", steve);
        List<Component> output = new ArrayList<>();
        CommandSourceStack console = at(console(helper, output), settlement);
        same(helper, run(helper, console, "garrison territory list"), 3, "all three are listed");
        String text = String.join("\n", output.stream().map(Component::getString).toList());
        expect(helper, text.contains(data(helper).name(settlement.id()) + " ("), "the list names the settlement: " + text);
        expect(helper, text.chars().noneMatch(c -> Character.getType(c) == Character.FORMAT), "no hidden characters in the output");
        expect(helper, text.contains("\"Wall\\\", owner: Nobody\", owner: LookalikeSteve"), "a name cannot close its quotes: " + text);
        expect(helper, text.contains(fake.id().toString()) && text.contains(forged.id().toString()), "names with hidden characters go by ID: " + text);

        String prefix = "garrison territory delete ";
        for (String typed : List.of("Gate", "\"Gate\u200c\"", "\"\uff27ate\"")) {
            same(helper, run(helper, console, prefix + typed), "commands.guardvillagersgarrison.territory.ambiguous", "lookalikes are ambiguous");
        }
        try {
            server(helper).getCommands().parseBox().parse(prefix + "Gate", ParseContext.of(console)).unpack().executeAll(console, (c, ok, r) -> {});
            expect(helper, false, "the command is refused");
        } catch (CommandSyntaxException e) {
            String message = e.getMessage();
            expect(helper, message.contains(gate.id() + ", owner: LookalikeSteve") && message.contains(fake.id().toString()), "the refusal offers the IDs: " + message);
        }
        expect(helper, exists(helper, gate) && exists(helper, fake), "refusals delete nothing");
        same(helper, run(helper, console, prefix + fake.id()), 1, "the ID works");
        expect(helper, exists(helper, gate) && !exists(helper, fake), "and means only that one");
        same(helper, run(helper, console, prefix + "Gate"), 1, "now the name is unique");
        helper.succeed();
    }

    private static BlockPos chunkEast(Settlement s, int chunks) {
        return new BlockPos(((s.center().getX() >> 4) + chunks) * 16 + 8, s.center().getY(), s.center().getZ());
    }

    private static void needsNearbySettlement(GameTestHelper helper) {
        Settlement settlement = settlement(helper);
        Territory gate = territory(helper, settlement, "Gate", UUID.randomUUID());
        CommandSourceStack console = console(helper, new ArrayList<>());
        // "Near" is the land and the padding ring: chunk 2 east of the centre chunk is the ring, chunk 3 is too far.
        BlockPos ring = chunkEast(settlement, 2);
        BlockPos beyond = chunkEast(settlement, 3);
        CommandSourceStack far = console.withPosition(Vec3.atCenterOf(beyond));
        String notNear = "commands.guardvillagersgarrison.territory.not_near";
        same(helper, run(helper, far, "garrison territory delete Gate"), notNear, "two chunks beyond the land");
        same(helper, run(helper, far, "garrison territory delete Gate " + beyond.getX() + " 64 " + beyond.getZ()), notNear, "a position outside it");
        same(helper, run(helper, far, "garrison territory list"), notNear, "list needs a position near the land too");
        expect(helper, exists(helper, gate), "nothing was deleted");

        ServerPlayer op = player(helper);
        asOperatorAt(helper, op, settlement, () -> {
            same(helper, suggest(helper, op, "garrison territory delete "), List.of("Gate"), "inside the settlement names are suggested");
            same(helper, suggest(helper, op, "execute in minecraft:the_nether run garrison territory delete "), List.of(), "not behind /execute");
            same(helper, suggest(helper, op, "execute in minecraft:the_nether run garrison territory list "), List.of(), "nor positions");
            op.setPos(Vec3.atCenterOf(beyond));
            same(helper, suggest(helper, op, "garrison territory delete "), List.of(), "nor where the command would be refused");
        });
        same(helper, run(helper, console.withPosition(Vec3.atCenterOf(ring)), "garrison territory delete Gate"), 1, "in the padding ring it works");
        helper.succeed();
    }

    private static void console(GameTestHelper helper) {
        Settlement near = settlement(helper);
        Settlement far = settlement(helper);
        Territory nearGate = territory(helper, near, "Gate", UUID.randomUUID());
        Territory farGate = territory(helper, far, "Gate", UUID.randomUUID());
        List<Component> output = new ArrayList<>();
        CommandSourceStack console = console(helper, output);
        String farPos = far.center().getX() + " 64 0";

        ServerPlayer op = player(helper);
        asOperatorAt(helper, op, near, () -> {
            List<String> centres = suggest(helper, op, "garrison territory list ");
            expect(helper, centres.contains(farPos), "settlement centres are suggested: " + centres);
        });
        same(helper, run(helper, console, "garrison territory list " + farPos), 1, "the console lists by position");
        same(helper, output.size(), 2, "a header and one line per territory");
        String line = output.getLast().getString();
        expect(helper, line.contains("/garrison territory delete Gate " + farPos) && line.contains("owner: nobody"), "the line shows how to delete, and that nobody owns the settlement: " + line);
        UUID farOwner = UUID.randomUUID();
        data(helper).updateStanding(farOwner, s -> s.withLastKnownName("ConsoleOwner"));
        data(helper).setAccess(far.id(), io.github.linusx1402.garrison.model.SettlementAccess.NONE.withOwner(Optional.of(farOwner)));
        same(helper, run(helper, console, "garrison territory list " + farPos), 1, "the owned settlement is listed again");
        expect(helper, output.getLast().getString().contains("owner: ConsoleOwner"), "an owned settlement shows its owner's name: " + output.getLast().getString());
        same(helper, run(helper, console, "garrison territory delete Gate " + farPos), 1, "and deletes by position");
        expect(helper, !exists(helper, farGate) && exists(helper, nearGate), "only in the addressed settlement");
        same(helper, run(helper, console, "garrison territory list " + farPos), 0, "an empty settlement lists nothing");
        same(helper, run(helper, at(console, near), "garrison territory delete Gate"), 1, "without a position the nearest settlement counts");
        expect(helper, !exists(helper, nearGate), "the near one is gone");

        // No test registers a settlement in the End.
        CommandSourceStack end = console.withLevel(server(helper).getLevel(Level.END));
        for (String command : List.of("list", "delete Gate")) {
            same(helper, run(helper, end, "garrison territory " + command), "commands.guardvillagersgarrison.territory.no_settlement",
                    command + " without any settlement");
        }
        helper.succeed();
    }
}

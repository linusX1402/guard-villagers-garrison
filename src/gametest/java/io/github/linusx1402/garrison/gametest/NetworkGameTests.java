package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.block.GarrisonBoardBlock;
import io.github.linusx1402.garrison.command.TerritoryService;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.*;
import io.github.linusx1402.garrison.menu.GuardMenu;
import io.github.linusx1402.garrison.network.*;
import io.github.linusx1402.garrison.registry.ModAttachments;
import io.github.linusx1402.garrison.registry.ModBlocks;
import io.github.linusx1402.garrison.registry.ModDataComponents;
import io.github.linusx1402.garrison.registry.ModItems;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import tallestegg.guardvillagers.GuardEntityType;
import tallestegg.guardvillagers.common.entities.Guard;

/** S08: payload handlers, territory and trust services, guard gestures, snapshots. Handlers are called directly with mock players. */
// Dedicated-server dist only: the integrated server of runClient would otherwise sync these tests to the client and fail the join.
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class NetworkGameTests {
    /** P1: a rankless owner of a personal guard has RENAME and RELEASE bits but not ASSIGN. */
    private static boolean rankRenameReleaseNoAssign(int orders) {
        return io.github.linusx1402.garrison.rules.CommandPolicy.Order.RENAME.in(orders) && io.github.linusx1402.garrison.rules.CommandPolicy.Order.RELEASE.in(orders)
                && !io.github.linusx1402.garrison.rules.CommandPolicy.Order.ASSIGN.in(orders);
    }

    private static int arenas;

    private NetworkGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        register(event, "net_board_snapshot", NetworkGameTests::boardSnapshot);
        register(event, "net_snapshot_equipment", NetworkGameTests::equipmentInSnapshot);
        register(event, "net_board_accepts", NetworkGameTests::boardAccepts);
        register(event, "net_board_refuses", NetworkGameTests::boardRefuses);
        register(event, "net_guard_actions", NetworkGameTests::guardActions);
        register(event, "net_orders_accepts", NetworkGameTests::ordersAccepts);
        register(event, "net_orders_refuses", NetworkGameTests::ordersRefuses);
        register(event, "net_orders_area_names", NetworkGameTests::ordersAreaNames);
        register(event, "net_orders_sync", NetworkGameTests::ordersSync);
        register(event, "net_gestures", NetworkGameTests::gestures);
        register(event, "net_rate_limit", NetworkGameTests::rateLimit);
        register(event, "net_live_views_per_settlement", NetworkGameTests::liveViews);
        register(event, "net_board_lists_guards_by_box", NetworkGameTests::boxScan);
        register(event, "net_trust_removal_boxes", NetworkGameTests::trustRemovalBoxes);
        register(event, "net_personal_trust", NetworkGameTests::personalTrust);
        register(event, "net_classes_load_on_server", NetworkGameTests::classesLoad);
    }

    private static void register(RegisterGameTestsEvent event, String name, Consumer<Arena> body) {
        Identifier id = Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, name);
        var env = event.registerEnvironment(id);
        event.registerTest(id, new GarrisonGameTests.LambdaTest(
                // The server ticks as fast as it can, so loading the arena takes many ticks.
                new TestData<>(env, Identifier.withDefaultNamespace("empty"), 20_000, 1, true), helper -> {
                    Arena arena = new Arena(helper);
                    helper.startSequence().thenWaitUntil(() -> helper.assertTrue(TickingArea.loaded(arena.ready()), "chunks tick"))
                            .thenExecute(() -> {
                                arena.prepare();
                                body.accept(arena);
                            });
                }));
    }

    // ---- fixtures -------------------------------------------------------------------------------------------

    /** Flat ground far from every other test; a board stands at the centre and founds the arena's settlement. */
    private static final class Arena {
        private static final int CHUNKS = 3;
        final GameTestHelper helper;
        final ServerLevel level;
        final BlockPos centre;
        Settlement settlement;
        private final List<Entity> spawned = new ArrayList<>();

        Arena(GameTestHelper helper) {
            this.helper = helper;
            this.level = helper.getLevel();
            BlockPos corner = helper.absolutePos(BlockPos.ZERO).offset(40_000 + 1000 * arenas++, 0, 0);
            forceChunks(corner, true);
            this.centre = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, corner);
        }

        private void forceChunks(BlockPos around, boolean forced) {
            int cx = around.getX() >> 4;
            int cz = around.getZ() >> 4;
            for (int x = -CHUNKS; x <= CHUNKS; x++) {
                for (int z = -CHUNKS; z <= CHUNKS; z++) level.setChunkForced(cx + x, cz + z, forced);
            }
        }

        boolean ready() {
            int r = CHUNKS * 16 - 16;
            return level.isPositionEntityTicking(centre) && level.isPositionEntityTicking(at(44, 2)) && level.isPositionEntityTicking(at(r, 0)) && level.isPositionEntityTicking(at(-r, 0))
                    && level.isPositionEntityTicking(at(0, r)) && level.isPositionEntityTicking(at(0, -r));
        }

        void prepare() {
            // A stone floor and open air around the centre, whatever the terrain is.
            for (int x = -12; x <= 12; x++) {
                for (int z = -12; z <= 12; z++) {
                    level.setBlock(centre.offset(x, -1, z), Blocks.STONE.defaultBlockState(), 3);
                    for (int y = 0; y <= 6; y++) level.setBlock(centre.offset(x, y, z), Blocks.AIR.defaultBlockState(), 3);
                }
            }
            level.setBlock(centre, ModBlocks.GARRISON_BOARD.get().defaultBlockState(), 3);
            settlement = GarrisonBoardBlock.resolveSettlement(level, centre);
        }

        BlockPos at(int x, int z) {
            return centre.offset(x, 0, z);
        }

        GarrisonData data() {
            return GarrisonData.get(level.getServer());
        }

        ServerPlayer player(boolean rank, BlockPos pos) {
            ServerPlayer player = helper.makeMockServerPlayerInLevel();
            player.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
            if (rank) data().updateStanding(player.getUUID(), s -> s.withCommander(true));
            return player;
        }

        ServerPlayer player(boolean rank) {
            return player(rank, at(2, 0));
        }

        Guard guard(BlockPos pos, GuardDuty duty) {
            return guard(level, pos, duty);
        }

        Guard guard(ServerLevel in, BlockPos pos, GuardDuty duty) {
            Guard mob = GuardEntityType.GUARD.get().create(in, EntitySpawnReason.COMMAND);
            mob.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
            mob.setPersistenceRequired();
            mob.setData(ModAttachments.GUARD_DUTY, duty);
            in.addFreshEntity(mob);
            spawned.add(mob);
            return mob;
        }

        Territory territory(Settlement in, ServerPlayer owner, String name) {
            Territory t = Territory.create(UUID.randomUUID(), name, in.id());
            data().putTerritory(t);
            return t;
        }

        /** A territory with one area, so every role that needs an area can be assigned. */
        Territory territoryWithArea(Settlement in, ServerPlayer owner, String name) {
            Territory t = territory(in, owner, name).withAreas(List.of(new AreaEntry(UUID.randomUUID(),
                    io.github.linusx1402.garrison.model.CircleArea.of(centre.getX(), centre.getZ(), 5, centre.getY() - 2, centre.getY() + 8))));
            data().putTerritory(t);
            return t;
        }

        /** A second settlement 44 blocks away; guards standing near it belong to it, not to the first. */
        Settlement otherSettlement() {
            return data().registerSettlement(SettlementKind.BOARD, level.dimension(), at(44, 0));
        }

        String state() {
            return GarrisonData.CODEC.encodeStart(NbtOps.INSTANCE, data()).getOrThrow().toString();
        }

        void check(boolean condition, String message) {
            helper.assertTrue(condition, message);
        }

        void succeed() {
            spawned.forEach(Entity::discard);
            forceChunks(centre, false);
            helper.succeed();
        }
    }

    private static final class Inbox {
        final List<CustomPacketPayload> got = new ArrayList<>();

        <T extends CustomPacketPayload> List<T> all(Class<T> type) {
            return got.stream().filter(type::isInstance).map(type::cast).toList();
        }

        <T extends CustomPacketPayload> T last(Class<T> type) {
            List<T> all = all(type);
            return all.isEmpty() ? null : all.get(all.size() - 1);
        }

        void clear() {
            got.clear();
        }
    }

    private static Inbox listen(ServerPlayer player) {
        Inbox inbox = new Inbox();
        GarrisonNetwork.intercept(player.getUUID(), inbox.got::add);
        return inbox;
    }

    private static GuardDuty duty(Guard guard) {
        return guard.getData(ModAttachments.GUARD_DUTY);
    }

    /** An unowned member of {@code settlement} (a village guard). */
    private static GuardDuty memberOf(Settlement settlement) {
        return GuardDuty.UNASSIGNED.withMembership(io.github.linusx1402.garrison.model.Membership.NONE.joined(settlement.id(), 1L));
    }

    private static GuardDuty commandedBy(ServerPlayer player) {
        return GuardDuty.UNASSIGNED.withCommander(Optional.of(player.getUUID()));
    }

    private static void hold(ServerPlayer player) {
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.ORDERS_SCROLL.get()));
    }

    private static void board(ServerPlayer player, BlockPos pos, BoardAction action) {
        ServerHandlers.onBoardAction(player, new BoardActionPayload(pos, action));
    }

    private static void guardAction(ServerPlayer player, Guard guard, Optional<BlockPos> board, GuardAction action) {
        ServerHandlers.onGuardAction(player, new GuardActionPayload(guard.getId(), board, action));
    }

    private static void orders(ServerPlayer player, UUID territory, OrdersAction action) {
        ServerHandlers.onOrdersAction(player, new OrdersActionPayload(territory, action));
    }

    /** The key of the last refusal sent to the player, or null when the last result was a success or there was none. */
    private static String refusalKey(Inbox inbox) {
        ActionResultPayload last = inbox.last(ActionResultPayload.class);
        if (last == null || last.success()) return null;
        return last.message().getContents() instanceof TranslatableContents t ? t.getKey() : "?";
    }

    private static boolean succeeded(Inbox inbox) {
        ActionResultPayload last = inbox.last(ActionResultPayload.class);
        return last != null && last.success();
    }

    /** Runs {@code call}; it must answer with a refusal carrying {@code key} and leave the world data as it was. */
    private static void refused(Arena a, Inbox inbox, String key, String what, Runnable call) {
        String before = a.state();
        inbox.clear();
        call.run();
        String got = refusalKey(inbox);
        a.check(key.equals(got), what + ": expected refusal " + key + " but got " + got);
        a.check(before.equals(a.state()), what + ": world data changed");
    }

    private static void accepted(Arena a, Inbox inbox, String what, Runnable call) {
        inbox.clear();
        call.run();
        a.check(succeeded(inbox), what + ": expected success but got " + refusalKey(inbox));
    }

    private static final String NET = "message.guardvillagersgarrison.net.";
    private static final String TERRITORY = "message.guardvillagersgarrison.territory.";
    private static final String TRUST = "message.guardvillagersgarrison.trust.";
    private static final String ORDER = "message.guardvillagersgarrison.order.";

    // ---- snapshots ------------------------------------------------------------------------------------------

    private static void boardSnapshot(Arena a) {
        Settlement other = a.otherSettlement();
        a.check(!other.id().equals(a.settlement.id()), "second settlement exists");
        ServerPlayer viewer = a.player(true);
        ServerPlayer stranger = a.player(false);
        ServerPlayer friend = a.player(true);
        Inbox inbox = listen(viewer);
        a.data().updateStanding(viewer.getUUID(), s -> s.withTrusted(friend.getUUID(), true).withLastKnownName("Viewer").withReputation(42));
        a.data().updateStanding(friend.getUUID(), s -> s.withTrusted(stranger.getUUID(), true).withReputation(321));

        // Members of the board's settlement (M3a-S3: membership, not position, lists a guard on the board).
        Guard free = a.guard(a.at(10, 0), memberOf(a.settlement));
        Guard own = a.guard(a.at(-10, 0), commandedBy(viewer).withRole(GuardRole.HOME).withMembership(memberOf(a.settlement).membership()));
        Guard theirs = a.guard(a.at(0, 10), commandedBy(friend).withMembership(memberOf(a.settlement).membership()));
        Guard faraway = a.guard(a.at(44, 0), memberOf(other)); // M3b-S2: a stray this near would be listed read-only
        Guard ownFaraway = a.guard(a.at(44, 2), commandedBy(viewer));
        Territory mine = a.territory(a.settlement, viewer, "Mine");
        Territory friends = a.territory(a.settlement, friend, "Friends");
        a.territory(other, viewer, "Elsewhere");

        GarrisonBoardBlock.openBoard(viewer, a.centre);
        BoardViewPayload view = inbox.last(BoardViewPayload.class);
        a.check(view != null && view.open() && view.boardPos().equals(a.centre), "opening the board sends an open view");
        BoardSnapshot s = view.snapshot();
        a.check(s.settlementId().equals(a.settlement.id()) && s.centre().equals(a.settlement.center()), "snapshot of the board's settlement");
        a.check(s.rank().reputation() == 42 && s.rank().commander(), "own rank progress");
        Set<Integer> listed = s.guards().stream().map(GuardEntry::entityId).collect(Collectors.toSet());
        a.check(listed.equals(Set.of(free.getId(), own.getId(), theirs.getId(), ownFaraway.getId())),
                "settlement guards plus own nearby guards, not the other settlement's: " + listed + " (other settlement's member is " + faraway.getId() + ", own far is " + ownFaraway.getId() + " alive=" + ownFaraway.isAlive()
                + " found=" + (a.level.getEntity(ownFaraway.getId()) != null) + " pos=" + ownFaraway.blockPosition() + " player=" + viewer.blockPosition() + ")");
        GuardEntry ownEntry = s.guards().stream().filter(g -> g.entityId() == own.getId()).findFirst().orElseThrow();
        GuardEntry theirEntry = s.guards().stream().filter(g -> g.entityId() == theirs.getId()).findFirst().orElseThrow();
        GuardEntry freeEntry = s.guards().stream().filter(g -> g.entityId() == free.getId()).findFirst().orElseThrow();
        a.check(ownEntry.relation() == GuardEntry.Relation.OWN && ownEntry.maySimple() && ownEntry.mayFull()
                && ownEntry.role() == GuardRole.HOME, "own guard entry");
        // Unowned settlement: a commander manages it, so orders on a member another player moved in are expected; no rank gets none (strangerView below).
        a.check(theirEntry.relation() == GuardEntry.Relation.OTHER && theirEntry.maySimple() && theirEntry.mayFull(), "other player's member in an unowned settlement: a commander manages it");
        a.check(freeEntry.relation() == GuardEntry.Relation.UNCLAIMED && freeEntry.mayFull() && freeEntry.commanderName().isEmpty(), "unclaimed guard");
        // Unowned settlement: every commander manages all its territories, whoever made them; without the rank none (below).
        a.check(s.territories().stream().map(t -> t.territory().id()).collect(Collectors.toSet()).equals(Set.of(mine.id(), friends.id()))
                        && s.territories().stream().allMatch(TerritoryEntry::mayEdit),
                "territories of the settlement only, all editable for a commander");
        a.check(s.trusted().size() == 1 && s.trusted().get(0).player().equals(friend.getUUID()), "own trust list only");
        a.check(s.activeTerritory().isEmpty() && !s.hasOrders(), "no orders, no active territory");

        // Another viewer gets neither the first player's trust list nor their reputation.
        Inbox strangerInbox = listen(stranger);
        GarrisonBoardBlock.openBoard(stranger, a.centre);
        BoardSnapshot ss = strangerInbox.last(BoardViewPayload.class).snapshot();
        a.check(ss.trusted().isEmpty() && ss.rank().reputation() == 0 && !ss.rank().commander(), "stranger sees only their own standing");
        GuardEntry strangerView = ss.guards().stream().filter(g -> g.entityId() == own.getId()).findFirst().orElseThrow();
        a.check(strangerView.relation() == GuardEntry.Relation.OTHER && !strangerView.maySimple(), "stranger may not order that guard");
        a.check(ss.territories().size() == 2 && ss.territories().stream().noneMatch(TerritoryEntry::mayEdit), "a player without rank edits no territory");
        GuardEntry strangerOnTheirs = ss.guards().stream().filter(g -> g.entityId() == theirs.getId()).findFirst().orElseThrow();
        a.check(!strangerOnTheirs.maySimple() && !strangerOnTheirs.mayFull(), "a player without rank gets no orders on another player's member either");
        a.check(ss.guards().stream().noneMatch(g -> g.entityId() == ownFaraway.getId()), "own far guard of another player is not listed");

        // Orders view.
        GuardScreens.open(viewer, free);
        GuardOrdersSnapshot orders = viewer.containerMenu instanceof GuardMenu m ? m.snapshot() : null;
        a.check(orders != null && orders.guard().entityId() == free.getId()
                && orders.territories().size() == 2, "orders view of a guard lists its settlement's territories");
        a.succeed();
    }

    private static void equipmentInSnapshot(Arena a) {
        ServerPlayer viewer = a.player(true);
        Inbox inbox = listen(viewer);
        Guard armed = a.guard(a.at(6, 0), commandedBy(viewer));
        Guard bare = a.guard(a.at(-6, 0), memberOf(a.settlement)); // a member: listed on the board (M3a-S3)
        armed.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        armed.setItemSlot(net.minecraft.world.entity.EquipmentSlot.CHEST, new ItemStack(Items.DIAMOND_CHESTPLATE));
        armed.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        armed.setItemSlot(net.minecraft.world.entity.EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD));
        bare.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, ItemStack.EMPTY);
        bare.setItemSlot(net.minecraft.world.entity.EquipmentSlot.CHEST, ItemStack.EMPTY);
        bare.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        bare.setItemSlot(net.minecraft.world.entity.EquipmentSlot.OFFHAND, ItemStack.EMPTY);

        GarrisonBoardBlock.openBoard(viewer, a.centre);
        BoardViewPayload view = inbox.last(BoardViewPayload.class);
        GuardEntry row = view.snapshot().guards().stream().filter(g -> g.entityId() == armed.getId()).findFirst().orElseThrow();
        GuardEquipment eq = row.equipment();
        a.check(eq.head().is(Items.IRON_HELMET) && eq.chest().is(Items.DIAMOND_CHESTPLATE) && eq.mainHand().is(Items.IRON_SWORD)
                && eq.offHand().is(Items.SHIELD), "armour, sword and shield are in the snapshot row");
        a.check(eq.legs().isEmpty() && eq.feet().isEmpty(), "unarmoured slots stay empty");
        a.check(eq.head() != armed.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD)
                && eq.head().getCount() == 1, "the row carries copies, not the live stacks");
        a.check(eq.variant().equals(armed.getVariant()), "skin variant is carried");
        ItemStack heavy = new ItemStack(Items.IRON_HELMET);
        heavy.set(net.minecraft.core.component.DataComponents.DYED_COLOR, new net.minecraft.world.item.component.DyedItemColor(0xFF0000));
        heavy.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("Heavy"));
        heavy.set(net.minecraft.core.component.DataComponents.LORE, new net.minecraft.world.item.component.ItemLore(
                java.util.List.of(net.minecraft.network.chat.Component.literal("x".repeat(500)))));
        ItemStack light = GuardEquipment.previewOf(heavy);
        a.check(light.is(Items.IRON_HELMET) && light.has(net.minecraft.core.component.DataComponents.DYED_COLOR)
                && light.get(net.minecraft.core.component.DataComponents.LORE).lines().isEmpty()
                && !light.has(net.minecraft.core.component.DataComponents.CUSTOM_NAME),
                "preview keeps render components (dye) and strips heavy ones (lore, name)");
        GuardEntry bareRow = view.snapshot().guards().stream().filter(g -> g.entityId() == bare.getId()).findFirst().orElseThrow();
        a.check(bareRow.equipment().head().isEmpty() && bareRow.equipment().mainHand().isEmpty()
                && bareRow.equipment().offHand().isEmpty(), "bare guard has empty slots");

        // The same row survives the real wire codec with the server's registries.
        net.minecraft.network.RegistryFriendlyByteBuf buf = new net.minecraft.network.RegistryFriendlyByteBuf(
                io.netty.buffer.Unpooled.buffer(), a.level.registryAccess());
        GuardEntry.STREAM_CODEC.encode(buf, row);
        a.check(GuardEntry.STREAM_CODEC.decode(buf).equipment().equals(eq), "equipment round-trips with the server registries");

        GuardScreens.open(viewer, armed);
        GuardOrdersSnapshot orders = viewer.containerMenu instanceof GuardMenu m ? m.snapshot() : null;
        a.check(orders.guard().equipment().equals(eq), "orders view carries the same equipment");
        a.succeed();
    }

    // ---- board actions --------------------------------------------------------------------------------------

    private static void boardAccepts(Arena a) {
        ServerPlayer owner = a.player(true);
        Inbox inbox = listen(owner);
        BlockPos board = a.centre;

        accepted(a, inbox, "create", () -> board(owner, board, new BoardAction.CreateTerritory("  North wall  ")));
        Territory created = a.data().territoriesOf(a.settlement.id()).stream().findFirst().orElseThrow();
        a.check(created.name().equals("North wall")
                && created.settlementId().equals(a.settlement.id()), "created territory: trimmed name, board's settlement");
        a.check(inbox.last(BoardViewPayload.class) != null && !inbox.last(BoardViewPayload.class).open(), "an update view follows an action");

        accepted(a, inbox, "rename", () -> board(owner, board, new BoardAction.RenameTerritory(created.id(), "Gate")));
        a.check(a.data().territory(created.id()).orElseThrow().name().equals("Gate"), "renamed");

        // Select writes the orders scroll in the inventory (not only the hand).
        owner.getInventory().setItem(20, new ItemStack(ModItems.ORDERS_SCROLL.get()));
        accepted(a, inbox, "select", () -> board(owner, board, new BoardAction.SelectTerritory(created.id())));
        a.check(created.id().equals(owner.getInventory().getItem(20).get(ModDataComponents.ACTIVE_TERRITORY.get())), "orders scroll stores the territory");

        // Removing a post leaves its guard an area guard; deleting the territory sends guards home.
        UUID postId = UUID.randomUUID();
        a.data().putTerritory(a.data().territory(created.id()).orElseThrow().withPosts(List.of(new Post(postId, a.at(4, 4)))));
        Guard area = a.guard(a.at(5, 0), commandedBy(owner).withRole(GuardRole.AREA).withTerritoryId(Optional.of(created.id())).withMembership(memberOf(a.settlement).membership()));
        Guard post = a.guard(a.at(6, 0), commandedBy(owner).withRole(GuardRole.POST).withTerritoryId(Optional.of(created.id())).withPostId(Optional.of(postId)).withMembership(memberOf(a.settlement).membership()));
        owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.ORDERS_SCROLL.get()));
        a.check(TerritoryService.removePost(owner, created.id(), postId).success(), "post removed");
        a.check(duty(post).role() == GuardRole.AREA && duty(post).postId().isEmpty() && duty(post).territoryId().equals(Optional.of(created.id())),
                "removing a post leaves the guard an area guard of the territory");
        accepted(a, inbox, "delete", () -> board(owner, board, new BoardAction.DeleteTerritory(created.id())));
        a.check(a.data().territory(created.id()).isEmpty(), "deleted");
        for (Guard g : List.of(area, post)) {
            GuardDuty d = duty(g);
            a.check(d.role() == GuardRole.HOME && d.territoryId().isEmpty() && d.postId().isEmpty()
                            && d.home().equals(Optional.of(GlobalPos.of(a.level.dimension(), a.settlement.center())))
                            && d.commander().equals(Optional.of(owner.getUUID())),
                    "deleted territory sends guards home to the settlement centre");
        }

        // Trust: a player known by name only, then an online one.
        UUID offline = UUID.randomUUID();
        a.data().updateStanding(offline, s -> s.withLastKnownName("Zed_Offline"));
        accepted(a, inbox, "trust offline", () -> board(owner, board, new BoardAction.AddTrust("zed_offline")));
        a.check(a.data().standing(owner.getUUID()).trusts(offline), "known player trusted (case-insensitive)");
        BoardSnapshot snap = inbox.last(BoardViewPayload.class).snapshot();
        a.check(snap.trusted().size() == 1 && snap.trusted().get(0).name().equals("Zed_Offline"), "trust list shows the known name");
        ServerPlayer bystander = a.player(false);
        String bystanderName = bystander.getGameProfile().name();
        ServerPlayer found = a.level.getServer().getPlayerList().getPlayerByName(bystanderName);
        // Mock players share one name, so this may be a player of another test that already trusts someone.
        var foundTrusts = a.data().standing(found.getUUID()).trusted();
        inbox.clear();
        board(owner, board, new BoardAction.AddTrust(bystanderName));
        if (found.getUUID().equals(owner.getUUID())) {
            a.check((TRUST + "self").equals(refusalKey(inbox)), "the name resolved to the sender: refused");
        } else {
            a.check(succeeded(inbox) && a.data().standing(owner.getUUID()).trusts(found.getUUID()), "online player trusted by name");
            a.check(a.data().standing(found.getUUID()).trusted().equals(foundTrusts), "their own trust list is untouched");
        }
        accepted(a, inbox, "untrust", () -> board(owner, board, new BoardAction.RemoveTrust(offline)));
        a.check(!a.data().standing(owner.getUUID()).trusts(offline), "trust removed");

        // Refresh sends a view and no result.
        inbox.clear();
        board(owner, board, new BoardAction.Refresh());
        a.check(inbox.last(BoardViewPayload.class) != null && inbox.last(ActionResultPayload.class) == null, "refresh answers with a view only");

        // Rank confirmation needs reputation and service.
        ServerPlayer rookie = a.player(false);
        Inbox rookieInbox = listen(rookie);
        refused(a, rookieInbox, NET + "rank_not_ready", "confirm without requirements", () -> board(rookie, board, new BoardAction.ConfirmRank()));
        a.data().updateStanding(rookie.getUUID(), s -> s.withReputation(GarrisonConfig.REPUTATION_THRESHOLD.get() + 1).withRaidWon(true));
        accepted(a, rookieInbox, "confirm", () -> board(rookie, board, new BoardAction.ConfirmRank()));
        a.check(a.data().standing(rookie.getUUID()).commander(), "rank granted");
        a.succeed();
    }

    private static void boardRefuses(Arena a) {
        Settlement other = a.otherSettlement();
        ServerPlayer owner = a.player(true);
        ServerPlayer rankless = a.player(false);
        ServerPlayer rival = a.player(true);
        ServerPlayer far = a.player(true, a.at(11, 11));
        Inbox ownerBox = listen(owner);
        Inbox ranklessBox = listen(rankless);
        Inbox rivalBox = listen(rival);
        Inbox farBox = listen(far);
        BlockPos board = a.centre;
        Territory mine = a.territory(a.settlement, owner, "Mine");
        Territory foreign = a.territory(other, owner, "Foreign");
        ServerLevel nether = a.level.getServer().getLevel(Level.NETHER);
        a.check(nether != null, "the test server has a nether level");
        Settlement netherSettlement = a.data().registerSettlement(SettlementKind.BOARD, Level.NETHER, a.centre);
        Territory netherTerritory = a.territory(netherSettlement, owner, "Nether");
        hold(owner);
        hold(rival);

        refused(a, ranklessBox, TERRITORY + "no_rank", "create without rank", () -> board(rankless, board, new BoardAction.CreateTerritory("X")));
        a.data().setAccess(a.settlement.id(), io.github.linusx1402.garrison.model.SettlementAccess.NONE.withOwner(java.util.Optional.of(owner.getUUID())));
        refused(a, ownerBox, TERRITORY + "bad_name", "overlong name", () -> board(owner, board, new BoardAction.CreateTerritory("x".repeat(33))));
        refused(a, ownerBox, TERRITORY + "bad_name", "blank name", () -> board(owner, board, new BoardAction.CreateTerritory("   ")));
        refused(a, ownerBox, TERRITORY + "bad_name", "control character", () -> board(owner, board, new BoardAction.CreateTerritory("a\nb")));
        refused(a, ownerBox, TERRITORY + "bad_name", "overlong rename", () -> board(owner, board, new BoardAction.RenameTerritory(mine.id(), "y".repeat(40))));
        refused(a, farBox, NET + "too_far", "board 15 blocks away", () -> board(far, board, new BoardAction.CreateTerritory("X")));
        refused(a, ownerBox, NET + "no_board", "no board at that position", () -> board(owner, a.at(3, 3), new BoardAction.CreateTerritory("X")));
        refused(a, ownerBox, NET + "no_board", "forged position far outside the world", () -> board(owner, new BlockPos(0, 100_000, 0), new BoardAction.Refresh()));
        refused(a, ownerBox, NET + "foreign_territory", "territory of another settlement (rename)", () -> board(owner, board, new BoardAction.RenameTerritory(foreign.id(), "Z")));
        refused(a, ownerBox, NET + "foreign_territory", "territory of another settlement (delete)", () -> board(owner, board, new BoardAction.DeleteTerritory(foreign.id())));
        refused(a, ownerBox, NET + "foreign_territory", "territory of another settlement (select)", () -> board(owner, board, new BoardAction.SelectTerritory(foreign.id())));
        refused(a, ownerBox, NET + "foreign_territory", "territory of another dimension", () -> board(owner, board, new BoardAction.DeleteTerritory(netherTerritory.id())));
        refused(a, ownerBox, NET + "unknown_territory", "unknown territory id", () -> board(owner, board, new BoardAction.DeleteTerritory(UUID.randomUUID())));
        refused(a, ownerBox, TERRITORY + "wrong_dimension", "service: territory of another dimension", () -> {
            var r = TerritoryService.rename(owner, netherTerritory.id(), "Z");
            ownerBox.got.add(new ActionResultPayload(r.success(), r.success() ? Component.empty() : r.refusal()));
        });
        refused(a, rivalBox, TERRITORY + "denied", "wrong owner (rename)", () -> board(rival, board, new BoardAction.RenameTerritory(mine.id(), "Mine now")));
        refused(a, rivalBox, TERRITORY + "denied", "wrong owner (delete)", () -> board(rival, board, new BoardAction.DeleteTerritory(mine.id())));
        refused(a, rivalBox, TERRITORY + "denied", "wrong owner (select)", () -> board(rival, board, new BoardAction.SelectTerritory(mine.id())));
        refused(a, ranklessBox, TERRITORY + "denied", "no rank (rename)", () -> board(rankless, board, new BoardAction.RenameTerritory(mine.id(), "Q")));
        ServerPlayer noOrders = a.player(true);
        a.data().setAccess(a.settlement.id(), a.data().access(a.settlement.id()).withWhitelisted(noOrders.getUUID()));
        Inbox noOrdersBox = listen(noOrders);
        UUID ownTerritory = a.territory(a.settlement, noOrders, "NoOrders").id();
        refused(a, noOrdersBox, TERRITORY + "no_scroll", "select without an orders scroll", () -> board(noOrders, board, new BoardAction.SelectTerritory(ownTerritory)));

        // Full list: the 33rd territory is refused.
        ServerPlayer filler = a.player(true);
        a.data().setAccess(a.settlement.id(), a.data().access(a.settlement.id()).withWhitelisted(filler.getUUID()));
        Inbox fillerBox = listen(filler);
        int have = a.data().territoriesOf(a.settlement.id()).size();
        for (int i = have; i < Limits.TERRITORIES_PER_SETTLEMENT; i++) a.territory(a.settlement, filler, "F" + i);
        refused(a, fillerBox, TERRITORY + "limit_territories", "33rd territory", () -> board(filler, board, new BoardAction.CreateTerritory("One more")));

        // Trust.
        refused(a, ranklessBox, TRUST + "no_rank", "trust without rank", () -> board(rankless, board, new BoardAction.AddTrust("test-mock-player")));
        refused(a, ownerBox, TRUST + "unknown_player", "unknown name", () -> board(owner, board, new BoardAction.AddTrust("Nobody_Here")));
        refused(a, ownerBox, TRUST + "bad_name", "overlong trust name", () -> board(owner, board, new BoardAction.AddTrust("n".repeat(33))));
        refused(a, ownerBox, TRUST + "not_trusted", "remove someone not trusted", () -> board(owner, board, new BoardAction.RemoveTrust(UUID.randomUUID())));
        refused(a, ranklessBox, TRUST + "no_rank", "untrust without rank", () -> board(rankless, board, new BoardAction.RemoveTrust(UUID.randomUUID())));
        UUID known = UUID.randomUUID();
        a.data().updateStanding(known, s -> s.withLastKnownName("Known_One"));
        a.data().updateStanding(owner.getUUID(), s -> {
            for (int i = 0; i < NetLimits.TRUSTED_PLAYERS; i++) s = s.withTrusted(UUID.randomUUID(), true);
            return s;
        });
        refused(a, ownerBox, TRUST + "full", "full trust list", () -> board(owner, board, new BoardAction.AddTrust("Known_One")));
        refused(a, rivalBox, TRUST + "not_trusted", "removal only reaches the sender's own list", () -> board(rival, board, new BoardAction.RemoveTrust(known)));
        a.check(a.data().standing(owner.getUUID()).trusted().size() == NetLimits.TRUSTED_PLAYERS, "other players' lists untouched");
        a.succeed();
    }

    // ---- guard actions --------------------------------------------------------------------------------------

    private static void guardActions(Arena a) {
        Settlement other = a.otherSettlement();
        ServerPlayer owner = a.player(true);
        ServerPlayer rankless = a.player(false);
        ServerPlayer rival = a.player(true);
        Inbox box = listen(owner);
        Inbox ranklessBox = listen(rankless);
        Inbox rivalBox = listen(rival);
        BlockPos board = a.centre;
        Territory territory = a.territoryWithArea(a.settlement, owner, "T");
        Territory foreign = a.territory(other, owner, "Foreign");
        UUID postId = UUID.randomUUID();
        a.data().putTerritory(territory.withPosts(List.of(new Post(postId, a.at(5, 5)))));

        // M3b-S3: only members are assigned; the owner's guard is an owned member of the board's settlement (moved in).
        Guard near = a.guard(a.at(4, 2), memberOf(a.settlement).withCommander(Optional.of(owner.getUUID())));
        Optional<BlockPos> noBoard = Optional.empty();
        accepted(a, box, "follow", () -> guardAction(owner, near, noBoard, new GuardAction.Follow()));
        a.check(near.isFollowing() && duty(near).leader().equals(Optional.of(owner.getUUID())), "follows");
        accepted(a, box, "stop", () -> guardAction(owner, near, noBoard, new GuardAction.StopFollowing()));
        a.check(!near.isFollowing(), "stopped");
        accepted(a, box, "stay", () -> guardAction(owner, near, noBoard, new GuardAction.Stay()));
        a.check(duty(near).role() == GuardRole.STAY && duty(near).commander().equals(Optional.of(owner.getUUID())), "stay keeps the owner");
        accepted(a, box, "home", () -> guardAction(owner, near, noBoard, new GuardAction.SetHome()));
        a.check(duty(near).role() == GuardRole.STAY && duty(near).heldHome().isPresent(), "a new home does not end the hold");
        accepted(a, box, "cancel stay", () -> guardAction(owner, near, noBoard, new GuardAction.CancelStay()));
        a.check(duty(near).role() == GuardRole.HOME, "home");
        accepted(a, box, "assign", () -> guardAction(owner, near, noBoard, new GuardAction.Assign(territory.id(), GuardRole.POST, Optional.of(postId), Optional.empty())));
        a.check(duty(near).role() == GuardRole.POST && duty(near).postId().equals(Optional.of(postId)), "assigned to the post");
        accepted(a, box, "rename", () -> guardAction(owner, near, noBoard, new GuardAction.Rename("Rex")));
        a.check(near.getCustomName().getString().equals("Rex"), "renamed");
        a.check(box.last(GuardOrdersViewPayload.class) != null, "an orders update follows");
        accepted(a, box, "release", () -> guardAction(owner, near, noBoard, new GuardAction.Release()));
        a.check(duty(near).role() == GuardRole.UNASSIGNED && duty(near).commander().isEmpty() && duty(near).leader().isEmpty()
                        && duty(near).membership().settlement().equals(Optional.of(a.settlement.id())),
                "released: no owner, no duty; an owned member without an origin stays in its settlement, unowned (decision 10): " + duty(near));
        a.check(a.data().members(a.settlement.id()).stream().anyMatch(e -> e.guard().equals(near.getUUID()) && e.owner().isEmpty()),
                "the roster keeps it as an unowned member");

        // Refusals leave the guard as it was. The settlement is owned now: a ranked player who is not whitelisted manages nothing here.
        a.data().setAccess(a.settlement.id(), io.github.linusx1402.garrison.model.SettlementAccess.NONE.withOwner(Optional.of(owner.getUUID())));
        Guard mine = a.guard(a.at(4, -2), memberOf(a.settlement).withCommander(Optional.of(owner.getUUID())).withRole(GuardRole.HOME)
                .withHome(Optional.of(net.minecraft.core.GlobalPos.of(a.level.dimension(), a.at(4, -2)))));
        GuardDuty before = duty(mine);
        refused(a, ranklessBox, ORDER + "denied", "no rank, someone else's guard", () -> guardAction(rankless, mine, noBoard, new GuardAction.Stay()));
        refused(a, rivalBox, ORDER + "denied", "ranked but not whitelisted", () -> guardAction(rival, mine, noBoard, new GuardAction.Stay()));
        refused(a, ranklessBox, ORDER + "denied", "no rank, full order", () -> guardAction(rankless, mine, noBoard, new GuardAction.Release()));
        refused(a, box, NET + "foreign_territory", "territory of another settlement", () -> guardAction(owner, mine, noBoard, new GuardAction.Assign(foreign.id(), GuardRole.AREA, Optional.empty(), Optional.empty())));
        refused(a, box, NET + "unknown_territory", "unknown territory", () -> guardAction(owner, mine, noBoard, new GuardAction.Assign(UUID.randomUUID(), GuardRole.AREA, Optional.empty(), Optional.empty())));
        refused(a, box, ORDER + "bad_post", "post of no territory", () -> guardAction(owner, mine, noBoard, new GuardAction.Assign(territory.id(), GuardRole.POST, Optional.of(UUID.randomUUID()), Optional.empty())));
        refused(a, box, ORDER + "bad_name", "overlong guard name", () -> guardAction(owner, mine, noBoard, new GuardAction.Rename("g".repeat(40))));
        a.check(duty(mine).equals(before) && mine.getCustomName() == null, "refused orders changed nothing");

        // Distance: 8 blocks without a board.
        Guard distant = a.guard(a.at(11, 5), commandedBy(owner));
        refused(a, box, NET + "too_far", "guard 11 blocks away", () -> guardAction(owner, distant, noBoard, new GuardAction.Stay()));
        refused(a, box, NET + "unknown_guard", "unknown entity id", () -> ServerHandlers.onGuardAction(owner, new GuardActionPayload(-5, noBoard, new GuardAction.Stay())));
        refused(a, box, NET + "unknown_guard", "an entity that is not a guard", () -> ServerHandlers.onGuardAction(owner, new GuardActionPayload(owner.getId(), noBoard, new GuardAction.Stay())));
        Guard dead = a.guard(a.at(3, 3), commandedBy(owner));
        dead.discard();
        refused(a, box, NET + "unknown_guard", "removed guard", () -> guardAction(owner, dead, noBoard, new GuardAction.Stay()));

        // Wrong dimension: the guard exists, but in another level.
        ServerLevel nether = a.level.getServer().getLevel(Level.NETHER);
        nether.getChunk(0, 0);
        Guard elsewhere = a.guard(nether, new BlockPos(2, 70, 2), commandedBy(owner));
        refused(a, box, NET + "unknown_guard", "guard in another dimension", () -> guardAction(owner, elsewhere, noBoard, new GuardAction.Stay()));
        refused(a, box, NET + "unknown_guard", "guard in another dimension, through a board", () -> guardAction(owner, elsewhere, Optional.of(board), new GuardAction.Stay()));

        // From the board: the limit is the settlement, not 8 blocks.
        // M3b-S3: only members are assigned; an owned member of the board's settlement 30 blocks away.
        Guard listed = a.guard(a.at(-30, 0), memberOf(a.settlement).withCommander(Optional.of(owner.getUUID())));
        accepted(a, box, "board action on a guard 30 blocks away", () -> guardAction(owner, listed, Optional.of(board), new GuardAction.Stay()));
        a.check(duty(listed).role() == GuardRole.STAY, "board stay");
        a.check(box.last(BoardViewPayload.class) != null, "a board update follows a board action");
        // A member of the other settlement (M3b-S2: an unowned non-member near the viewer is a stray and is listed read-only).
        Guard otherSettlementGuard = a.guard(a.at(44, 0), memberOf(other));
        refused(a, rivalBox, NET + "not_listed", "guard of another settlement from this board", () -> guardAction(rival, otherSettlementGuard, Optional.of(board), new GuardAction.Stay()));
        Guard nearBoard = a.guard(a.at(1, 1), GuardDuty.UNASSIGNED);
        refused(a, rivalBox, NET + "too_far", "board action from far from the board", () -> {
            rival.setPos(a.at(20, 20).getX(), a.centre.getY(), a.at(20, 20).getZ());
            guardAction(rival, nearBoard, Optional.of(board), new GuardAction.Stay());
        });
        refused(a, box, NET + "no_board", "board action with a position that holds no board", () -> guardAction(owner, listed, Optional.of(a.at(1, 1)), new GuardAction.Stay()));
        refused(a, box, NET + "foreign_territory", "board assign with a foreign territory", () -> guardAction(owner, listed, Optional.of(board),
                new GuardAction.Assign(foreign.id(), GuardRole.AREA, Optional.empty(), Optional.empty())));
        accepted(a, box, "board assign", () -> guardAction(owner, listed, Optional.of(board), new GuardAction.Assign(territory.id(), GuardRole.AREA, Optional.empty(), Optional.empty())));
        a.check(duty(listed).role() == GuardRole.AREA, "board assign");
        a.succeed();
    }

    // ---- orders scroll actions --------------------------------------------------------------------------------------

    /** Areas from a save without names load as "Area n"; RenameArea shares the post and route name rules. */
    private static void ordersAreaNames(Arena a) {
        ServerPlayer owner = a.player(true);
        Inbox box = listen(owner);
        hold(owner);
        int cx = a.centre.getX();
        int cy = a.centre.getY();
        int cz = a.centre.getZ();
        Territory fresh = a.territory(a.settlement, owner, "Names").withAreas(List.of(
                new AreaEntry(UUID.randomUUID(), RectArea.of(cx - 5, cy, cz - 5, cx + 5, cy + 10, cz + 5), "Field"),
                new AreaEntry(UUID.randomUUID(), CircleArea.of(cx + 20, cz, 10, cy, cy + 5), "Ring")));
        // The same territory as a save from before area names: the "name" fields are gone.
        var json = Territory.CODEC.encodeStart(com.mojang.serialization.JsonOps.INSTANCE, fresh).getOrThrow().getAsJsonObject();
        for (var e : json.getAsJsonArray("areas")) e.getAsJsonObject().remove("name");
        Territory old = Territory.CODEC.parse(com.mojang.serialization.JsonOps.INSTANCE, json).getOrThrow();
        a.data().putTerritory(old);
        UUID id = old.id();
        a.check(old.areas().get(0).name().equals("Area 1") && old.areas().get(1).name().equals("Area 2"),
                "old save areas get 'Area n': " + old.areas());
        UUID first = old.areas().get(0).id();
        UUID second = old.areas().get(1).id();

        accepted(a, box, "rename area", () -> orders(owner, id, new OrdersAction.RenameArea(first, "  Orchard ")));
        a.check(a.data().territory(id).orElseThrow().areas().get(0).name().equals("Orchard"), "area renamed and trimmed");
        accepted(a, box, "add a third area", () -> orders(owner, id, new OrdersAction.AddArea(RectArea.of(cx - 8, cy, cz + 8, cx - 4, cy + 4, cz + 12))));
        a.check(a.data().territory(id).orElseThrow().areas().get(2).name().equals("Area 1"), "smallest unused 'Area n' after the rename");
        refused(a, box, TERRITORY + "duplicate_name", "area takes another area's name in another case",
                () -> orders(owner, id, new OrdersAction.RenameArea(second, "ORCHARD")));
        accepted(a, box, "named post", () -> orders(owner, id, new OrdersAction.AddPost(a.at(4, 4), "Gate")));
        refused(a, box, TERRITORY + "duplicate_name", "area takes a post's name",
                () -> orders(owner, id, new OrdersAction.RenameArea(second, "gate")));
        refused(a, box, TERRITORY + "duplicate_name", "post takes an area's name",
                () -> orders(owner, id, new OrdersAction.AddPost(a.at(-4, 4), "orchard")));
        refused(a, box, TERRITORY + "bad_name", "blank area name", () -> orders(owner, id, new OrdersAction.RenameArea(second, "  ")));
        refused(a, box, TERRITORY + "bad_name", "overlong area name", () -> orders(owner, id, new OrdersAction.RenameArea(second, "a".repeat(40))));
        refused(a, box, TERRITORY + "unknown_area", "rename an unknown area", () -> orders(owner, id, new OrdersAction.RenameArea(UUID.randomUUID(), "Moat")));

        ServerPlayer rival = a.player(true);
        Inbox rivalBox = listen(rival);
        hold(rival);
        a.data().setAccess(a.settlement.id(), io.github.linusx1402.garrison.model.SettlementAccess.NONE.withOwner(java.util.Optional.of(owner.getUUID())));
        refused(a, rivalBox, TERRITORY + "denied", "rival renames an area", () -> orders(rival, id, new OrdersAction.RenameArea(second, "Mine")));
        a.succeed();
    }

    private static void ordersAccepts(Arena a) {
        TestLand.give(a.data(), a.settlement, 8); // shapes out to 30 blocks, whatever the chunk alignment
        ServerPlayer owner = a.player(true);
        Inbox box = listen(owner);
        hold(owner);
        Territory t = a.territory(a.settlement, owner, "T");
        UUID id = t.id();
        BlockPos spot = a.at(4, 4);
        int cx = a.centre.getX();
        int cy = a.centre.getY();
        int cz = a.centre.getZ();

        accepted(a, box, "rect area", () -> orders(owner, id, new OrdersAction.AddArea(RectArea.of(cx - 5, cy, cz - 5, cx + 5, cy + 10, cz + 5))));
        accepted(a, box, "circle area", () -> orders(owner, id, new OrdersAction.AddArea(CircleArea.of(cx + 20, cz, 10, cy, cy + 5))));
        Territory current = a.data().territory(id).orElseThrow();
        a.check(current.areas().size() == 2, "two areas");
        a.check(current.areas().get(0).name().equals("Area 1") && current.areas().get(1).name().equals("Area 2"),
                "new areas get 'Area n': " + current.areas());
        accepted(a, box, "post", () -> orders(owner, id, new OrdersAction.AddPost(spot, "")));
        // Near-full floors take posts too (Footing).
        a.level.setBlock(a.at(-6, 6).below(), Blocks.SOUL_SAND.defaultBlockState(), 3);
        a.level.setBlock(a.at(-7, 6).below(), Blocks.DIRT_PATH.defaultBlockState(), 3);
        accepted(a, box, "post on soul sand", () -> orders(owner, id, new OrdersAction.AddPost(a.at(-6, 6), "")));
        accepted(a, box, "post on a dirt path", () -> orders(owner, id, new OrdersAction.AddPost(a.at(-7, 6), "")));
        current = a.data().territory(id).orElseThrow();
        a.check(current.posts().size() == 3, "three posts stored");
        a.check(current.posts().get(0).name().equals("Post 1") && current.posts().get(1).name().equals("Post 2")
                && current.posts().get(2).name().equals("Post 3"), "blank post names get 'Post n': " + current.posts());
        UUID areaId = current.areas().get(0).id();
        UUID postId = current.posts().get(0).id();
        UUID soulPost = current.posts().get(1).id();
        UUID pathPost = current.posts().get(2).id();
        accepted(a, box, "rename post", () -> orders(owner, id, new OrdersAction.RenamePost(postId, "  North gate ")));
        a.check(a.data().territory(id).orElseThrow().posts().get(0).name().equals("North gate"), "post renamed and trimmed");
        accepted(a, box, "named post", () -> orders(owner, id, new OrdersAction.AddPost(a.at(5, -5), "Tower")));
        UUID towerPost = a.data().territory(id).orElseThrow().posts().get(3).id();
        a.check(a.data().territory(id).orElseThrow().posts().get(3).name().equals("Tower"), "named post stored");
        accepted(a, box, "remove tower post", () -> orders(owner, id, new OrdersAction.RemovePost(towerPost)));
        accepted(a, box, "remove soul sand post", () -> orders(owner, id, new OrdersAction.RemovePost(soulPost)));
        accepted(a, box, "remove path post", () -> orders(owner, id, new OrdersAction.RemovePost(pathPost)));

        // Routes: default names, insert, finish, remove point, rename, assign, remove route.
        accepted(a, box, "start route 1", () -> orders(owner, id, new OrdersAction.StartRoute("", spot)));
        accepted(a, box, "start route 2", () -> orders(owner, id, new OrdersAction.StartRoute("   ", a.at(-4, 4))));
        current = a.data().territory(id).orElseThrow();
        a.check(current.routes().size() == 2 && current.routes().get(0).name().equals("Route 1")
                && current.routes().get(1).name().equals("Route 2"), "default route names: " + current.routes());
        UUID r1 = current.routes().get(0).id();
        UUID r2 = current.routes().get(1).id();
        BlockPos p1 = a.at(-2, -4);
        BlockPos p2 = a.at(2, -4);
        accepted(a, box, "insert after the first point", () -> orders(owner, id, new OrdersAction.InsertRoutePoint(r1, 0, spot, p2)));
        accepted(a, box, "insert between two points", () -> orders(owner, id, new OrdersAction.InsertRoutePoint(r1, 0, spot, p1)));
        a.check(a.data().territory(id).orElseThrow().route(r1).orElseThrow().points().equals(List.of(spot, p1, p2)), "inserted in order");
        accepted(a, box, "finish at the middle point", () -> orders(owner, id, new OrdersAction.FinishRoute(r1, 1, p1)));
        a.check(a.data().territory(id).orElseThrow().route(r1).orElseThrow().join().equals(Optional.of(1)), "join stored");
        accepted(a, box, "remove the join point", () -> orders(owner, id, new OrdersAction.RemoveRoutePoint(r1, 1, p1)));
        PatrolRoute moved = a.data().territory(id).orElseThrow().route(r1).orElseThrow();
        a.check(moved.points().equals(List.of(spot, p2, p1)) && moved.join().equals(Optional.of(2)), "join point re-appended: " + moved);
        accepted(a, box, "rename route", () -> orders(owner, id, new OrdersAction.RenameRoute(r1, "Wall walk")));
        a.check(a.data().territory(id).orElseThrow().route(r1).orElseThrow().name().equals("Wall walk"), "route renamed");

        // Assigning guards to routes: by scroll click and by the guard order.
        Guard walker = a.guard(a.at(1, 1), memberOf(a.settlement).withCommander(Optional.of(owner.getUUID()))); // M3b-S3: a member is assigned
        accepted(a, box, "give route 2 a second point", () -> orders(owner, id, new OrdersAction.InsertRoutePoint(r2, 0, a.at(-4, 4), a.at(-6, 4))));
        accepted(a, box, "assign route by scroll", () -> orders(owner, id, new OrdersAction.AssignRoute(walker.getUUID(), r2)));
        GuardDuty walking = duty(walker);
        a.check(walking.role() == GuardRole.PATROL && walking.routeId().equals(Optional.of(r2))
                && walking.territoryId().equals(Optional.of(id)), "guard walks route 2: " + walking);
        Guard other = a.guard(a.at(2, 1), memberOf(a.settlement).withCommander(Optional.of(owner.getUUID())));
        accepted(a, box, "assign route by guard action", () -> guardAction(owner, other, Optional.empty(),
                new GuardAction.Assign(id, GuardRole.PATROL, Optional.empty(), Optional.of(r1))));
        a.check(duty(other).role() == GuardRole.PATROL && duty(other).routeId().equals(Optional.of(r1)), "guard walks route 1");
        accepted(a, box, "assign patrol without a route", () -> guardAction(owner, other, Optional.empty(),
                new GuardAction.Assign(id, GuardRole.PATROL, Optional.empty(), Optional.empty())));
        a.check(duty(other).routeId().isEmpty(), "no route chosen: the first one");
        accepted(a, box, "assign the route again", () -> guardAction(owner, other, Optional.empty(),
                new GuardAction.Assign(id, GuardRole.PATROL, Optional.empty(), Optional.of(r1))));
        accepted(a, box, "an area order clears the route", () -> guardAction(owner, walker, Optional.empty(),
                new GuardAction.Assign(id, GuardRole.AREA, Optional.empty(), Optional.empty())));
        a.check(duty(walker).routeId().isEmpty(), "area guard has no route");
        accepted(a, box, "assign route 2 again", () -> orders(owner, id, new OrdersAction.AssignRoute(walker.getUUID(), r2)));

        accepted(a, box, "remove route 2", () -> orders(owner, id, new OrdersAction.RemoveRoute(r2)));
        a.check(a.data().territory(id).orElseThrow().routes().size() == 1, "route removed");
        a.check(duty(walker).routeId().isEmpty() && duty(walker).role() == GuardRole.PATROL, "guard on the removed route loses it");
        a.check(duty(other).routeId().equals(Optional.of(r1)), "guard on another route keeps it");

        // The last point of a route takes the route with it.
        accepted(a, box, "start a one point route", () -> orders(owner, id, new OrdersAction.StartRoute("Solo", a.at(6, -6))));
        PatrolRoute solo = a.data().territory(id).orElseThrow().routes().get(1);
        a.check(solo.name().equals("Solo"), "named route");
        accepted(a, box, "remove the only point", () -> orders(owner, id, new OrdersAction.RemoveRoutePoint(solo.id(), 0, a.at(6, -6))));
        a.check(a.data().territory(id).orElseThrow().routes().size() == 1, "empty route dropped");
        accepted(a, box, "remove area", () -> orders(owner, id, new OrdersAction.RemoveArea(areaId)));
        a.check(a.data().territory(id).orElseThrow().areas().size() == 1, "area removed");
        // Removing the post sends its post guards back to the area.
        Guard postGuard = a.guard(a.at(1, 1), commandedBy(owner).withRole(GuardRole.POST).withTerritoryId(Optional.of(id)).withPostId(Optional.of(postId)).withMembership(memberOf(a.settlement).membership()));
        accepted(a, box, "remove post", () -> orders(owner, id, new OrdersAction.RemovePost(postId)));
        a.check(a.data().territory(id).orElseThrow().posts().isEmpty() && duty(postGuard).role() == GuardRole.AREA && duty(postGuard).postId().isEmpty(),
                "post removed, guard back on the area");

        // A whitelisted player may edit too (trust gives nothing over a settlement).
        ServerPlayer helper2 = a.player(true);
        Inbox helperBox = listen(helper2);
        hold(helper2);
        a.data().setAccess(a.settlement.id(), io.github.linusx1402.garrison.model.SettlementAccess.NONE.withOwner(java.util.Optional.of(owner.getUUID())).withWhitelisted(helper2.getUUID()));
        accepted(a, helperBox, "whitelisted editor", () -> orders(helper2, id, new OrdersAction.AddPost(spot, "")));
        a.succeed();
    }

    private static void ordersRefuses(Arena a) {
        TestLand.give(a.data(), a.settlement, 8); // claims 128 blocks for sure and at most 143 around the centre
        ServerPlayer owner = a.player(true);
        ServerPlayer rival = a.player(true);
        ServerPlayer rankless = a.player(false);
        ServerPlayer empty = a.player(true);
        Inbox box = listen(owner);
        Inbox rivalBox = listen(rival);
        Inbox ranklessBox = listen(rankless);
        Inbox emptyBox = listen(empty);
        hold(owner);
        hold(rival);
        a.data().setAccess(a.settlement.id(), io.github.linusx1402.garrison.model.SettlementAccess.NONE.withOwner(java.util.Optional.of(owner.getUUID())));
        hold(rankless);
        Territory t = a.territory(a.settlement, owner, "T");
        UUID id = t.id();
        int cx = a.centre.getX();
        int cy = a.centre.getY();
        int cz = a.centre.getZ();
        BlockPos spot = a.at(4, 4);

        refused(a, emptyBox, NET + "no_scroll", "no orders scroll in hand", () -> orders(empty, id, new OrdersAction.AddPost(spot, "")));
        refused(a, ranklessBox, TERRITORY + "denied", "no rank", () -> orders(rankless, id, new OrdersAction.AddPost(spot, "")));
        refused(a, rivalBox, TERRITORY + "denied", "wrong owner", () -> orders(rival, id, new OrdersAction.AddPost(spot, "")));
        refused(a, box, TERRITORY + "unknown_territory", "unknown territory", () -> orders(owner, UUID.randomUUID(), new OrdersAction.AddPost(spot, "")));
        refused(a, box, TERRITORY + "shape_size", "rectangle 129 wide", () -> orders(owner, id, new OrdersAction.AddArea(RectArea.of(cx, cy, cz, cx + 128, cy + 2, cz + 5))));
        refused(a, box, TERRITORY + "shape_size", "rectangle 65 high", () -> orders(owner, id, new OrdersAction.AddArea(RectArea.of(cx, cy, cz, cx + 5, cy + 64, cz + 5))));
        refused(a, box, TERRITORY + "shape_size", "circle radius 65", () -> orders(owner, id, new OrdersAction.AddArea(CircleArea.of(cx, cz, 65, cy, cy + 3))));
        refused(a, box, TERRITORY + "shape_size", "circle radius 0", () -> orders(owner, id, new OrdersAction.AddArea(CircleArea.of(cx, cz, 0, cy, cy + 3))));
        refused(a, box, TERRITORY + "shape_bounds", "below the world", () -> orders(owner, id, new OrdersAction.AddArea(RectArea.of(cx, a.level.getMinY() - 5, cz, cx + 3, a.level.getMinY() + 2, cz + 3))));
        refused(a, box, TERRITORY + "shape_bounds", "above the world", () -> orders(owner, id, new OrdersAction.AddArea(RectArea.of(cx, a.level.getMaxY() - 2, cz, cx + 3, a.level.getMaxY() + 5, cz + 3))));
        refused(a, box, TERRITORY + "shape_bounds", "absurd coordinates", () -> orders(owner, id, new OrdersAction.AddArea(RectArea.of(Integer.MIN_VALUE, cy, cz, Integer.MAX_VALUE, cy + 3, cz + 3))));
        refused(a, box, TERRITORY + "shape_bounds", "absurd circle", () -> orders(owner, id, new OrdersAction.AddArea(CircleArea.of(Integer.MAX_VALUE, cz, 60, cy, cy + 3))));
        refused(a, box, TERRITORY + "shape_outside_land", "shape reaching beyond the claimed chunks (143 blocks out at most)", () -> orders(owner, id,
                new OrdersAction.AddArea(RectArea.of(cx + 150, cy, cz, cx + 193, cy + 3, cz + 3))));
        refused(a, box, TERRITORY + "shape_far_player", "shape more than 64 blocks from the player", () -> orders(owner, id,
                new OrdersAction.AddArea(RectArea.of(cx + 100, cy, cz, cx + 120, cy + 3, cz + 3))));
        refused(a, box, TERRITORY + "shape_outside_land", "post 193 blocks from the centre, beyond the claimed chunks", () -> orders(owner, id, new OrdersAction.AddPost(a.at(193, 0), "")));
        refused(a, box, TERRITORY + "shape_far_player", "post 70 blocks from the player", () -> orders(owner, id, new OrdersAction.AddPost(a.at(70, 0), "")));
        refused(a, box, TERRITORY + "shape_bounds", "post above the world", () -> orders(owner, id, new OrdersAction.AddPost(new BlockPos(cx, a.level.getMaxY() + 1, cz), "")));
        refused(a, box, TERRITORY + "no_floor", "post in mid-air", () -> orders(owner, id, new OrdersAction.AddPost(a.centre.above(8), "")));
        a.level.setBlock(a.at(6, 6), Blocks.STONE.defaultBlockState(), 3);
        refused(a, box, TERRITORY + "no_headroom", "post inside a block", () -> orders(owner, id, new OrdersAction.StartRoute("", a.at(6, 6))));
        a.level.setBlock(a.at(7, 7).above(), Blocks.STONE.defaultBlockState(), 3);
        refused(a, box, TERRITORY + "no_headroom", "post under a low ceiling", () -> orders(owner, id, new OrdersAction.StartRoute("", a.at(7, 7))));
        ServerPlayer owner2 = a.player(true);
        a.data().setAccess(a.settlement.id(), a.data().access(a.settlement.id()).withWhitelisted(owner2.getUUID()));
        Inbox box2 = listen(owner2);
        hold(owner2);
        UUID id2 = a.territory(a.settlement, owner2, "Routes").id();
        refused(a, box2, TERRITORY + "unknown_route", "unknown route", () -> orders(owner2, id2, new OrdersAction.RemoveRoutePoint(UUID.randomUUID(), 0, spot)));
        refused(a, box2, TERRITORY + "unknown_route", "remove an unknown route", () -> orders(owner2, id2, new OrdersAction.RemoveRoute(UUID.randomUUID())));
        refused(a, box2, TERRITORY + "unknown_route", "rename an unknown route", () -> orders(owner2, id2, new OrdersAction.RenameRoute(UUID.randomUUID(), "x")));
        refused(a, box2, TERRITORY + "unknown_post", "rename an unknown post", () -> orders(owner2, id2, new OrdersAction.RenamePost(UUID.randomUUID(), "x")));
        refused(a, box2, TERRITORY + "bad_name", "overlong post name", () -> orders(owner2, id2, new OrdersAction.AddPost(spot, "p".repeat(40))));
        refused(a, box2, TERRITORY + "bad_name", "route name with a control character", () -> orders(owner2, id2, new OrdersAction.StartRoute("a\u0001b", spot)));
        accepted(a, box2, "start a route", () -> orders(owner2, id2, new OrdersAction.StartRoute("Loop", spot)));
        UUID route = a.data().territory(id2).orElseThrow().routes().getFirst().id();
        refused(a, box2, TERRITORY + "bad_name", "overlong rename", () -> orders(owner2, id2, new OrdersAction.RenameRoute(route, "r".repeat(40))));
        refused(a, box2, TERRITORY + "bad_name", "blank rename", () -> orders(owner2, id2, new OrdersAction.RenameRoute(route, "  ")));
        refused(a, box2, TERRITORY + "patrol_too_short", "finish a one point route", () -> orders(owner2, id2, new OrdersAction.FinishRoute(route, 0, spot)));
        refused(a, box2, TERRITORY + "bad_index", "insert after a missing index", () -> orders(owner2, id2, new OrdersAction.InsertRoutePoint(route, 3, spot, a.at(-3, 3))));
        refused(a, box2, TERRITORY + "bad_index", "remove a missing index", () -> orders(owner2, id2, new OrdersAction.RemoveRoutePoint(route, -1, spot)));
        refused(a, box2, TERRITORY + "stale_patrol", "insert with an outdated point", () -> orders(owner2, id2, new OrdersAction.InsertRoutePoint(route, 0, a.at(-1, -1), a.at(-3, 3))));
        refused(a, box2, TERRITORY + "stale_patrol", "remove with an outdated point", () -> orders(owner2, id2, new OrdersAction.RemoveRoutePoint(route, 0, a.at(-1, -1))));
        refused(a, box2, TERRITORY + "duplicate_spot", "the same block twice in a route", () -> orders(owner2, id2, new OrdersAction.InsertRoutePoint(route, 0, spot, spot)));
        accepted(a, box2, "second point", () -> orders(owner2, id2, new OrdersAction.InsertRoutePoint(route, 0, spot, a.at(-3, 3))));
        refused(a, box2, TERRITORY + "bad_index", "finish at a missing index", () -> orders(owner2, id2, new OrdersAction.FinishRoute(route, 2, spot)));
        refused(a, box2, TERRITORY + "stale_patrol", "finish with an outdated point", () -> orders(owner2, id2, new OrdersAction.FinishRoute(route, 1, spot)));
        refused(a, box2, TERRITORY + "patrol_spacing", "route point 70 blocks away (also beyond the 64 block spacing, which is checked first)", () -> orders(owner2, id2, new OrdersAction.InsertRoutePoint(route, 1, a.at(-3, 3), a.at(70, 0))));

        // Route assignment: wrong owner2, far guard, foreign route, wrong role.
        Guard mine = a.guard(a.at(1, 1), commandedBy(owner2));
        refused(a, rivalBox, NET + "unknown_guard", "assign someone else's guard to a route", () -> orders(rival, id2, new OrdersAction.AssignRoute(mine.getUUID(), route)));
        refused(a, box2, ORDER + "bad_route", "assign to a route of no territory", () -> orders(owner2, id2, new OrdersAction.AssignRoute(mine.getUUID(), UUID.randomUUID())));
        refused(a, box2, NET + "unknown_guard", "assign an unknown guard", () -> orders(owner2, id2, new OrdersAction.AssignRoute(UUID.randomUUID(), route)));
        refused(a, box2, ORDER + "bad_route", "route with the area role", () -> guardAction(owner2, mine, Optional.empty(),
                new GuardAction.Assign(id2, GuardRole.AREA, Optional.empty(), Optional.of(route))));
        refused(a, box2, ORDER + "bad_route", "unknown route in a guard order", () -> guardAction(owner2, mine, Optional.empty(),
                new GuardAction.Assign(id2, GuardRole.PATROL, Optional.empty(), Optional.of(UUID.randomUUID()))));
        var ownerPos = owner2.position();
        refused(a, box2, ORDER + "not_member", "a far guard is refused for its membership, not for the distance", () -> {
            owner2.setPos(a.at(0, 66).getX() + 0.5, ownerPos.y, a.at(0, 66).getZ() + 0.5);
            orders(owner2, id2, new OrdersAction.AssignRoute(mine.getUUID(), route));
        });
        owner2.setPos(ownerPos.x, ownerPos.y, ownerPos.z);
        a.check(duty(mine).routeId().isEmpty(), "refused assignments changed nothing");
        // A route id that exists in another territory of the same owner is unknown here.
        UUID id3 = a.territory(a.settlement, owner2, "Other").id();
        refused(a, box2, TERRITORY + "unknown_route", "insert into another territory's route", () -> orders(owner2, id3, new OrdersAction.InsertRoutePoint(route, 0, spot, a.at(-2, 2))));
        refused(a, box2, TERRITORY + "unknown_route", "remove another territory's route", () -> orders(owner2, id3, new OrdersAction.RemoveRoute(route)));
        refused(a, box2, ORDER + "bad_route", "assign to another territory's route", () -> orders(owner2, id3, new OrdersAction.AssignRoute(mine.getUUID(), route)));
        refused(a, box2, ORDER + "bad_route", "guard order with another territory's route", () -> guardAction(owner2, mine, Optional.empty(),
                new GuardAction.Assign(id3, GuardRole.PATROL, Optional.empty(), Optional.of(route))));
        a.check(a.data().territory(id2).orElseThrow().routes().getFirst().points().size() == 2, "the route is unchanged");
        // Route and post edits go through the same authority check as areas.
        refused(a, rivalBox, TERRITORY + "denied", "rival starts a route", () -> orders(rival, id2, new OrdersAction.StartRoute("", spot)));
        refused(a, rivalBox, TERRITORY + "denied", "rival renames a post", () -> orders(rival, id2, new OrdersAction.RenamePost(UUID.randomUUID(), "x")));
        refused(a, ranklessBox, TERRITORY + "denied", "rankless starts a route", () -> orders(rankless, id2, new OrdersAction.StartRoute("", spot)));
        refused(a, box, TERRITORY + "unknown_area", "unknown area", () -> orders(owner, id, new OrdersAction.RemoveArea(UUID.randomUUID())));
        refused(a, box, TERRITORY + "unknown_post", "unknown post", () -> orders(owner, id, new OrdersAction.RemovePost(UUID.randomUUID())));

        // Unloaded chunk: a spot 100 blocks out, with the player standing 62 blocks out on the same line.
        ServerPlayer edge = a.player(true, a.at(0, 62));
        Inbox edgeBox = listen(edge);
        hold(edge);
        a.data().setAccess(a.settlement.id(), a.data().access(a.settlement.id()).withWhitelisted(edge.getUUID()));
        UUID edgeTerritory = a.territory(a.settlement, edge, "Edge").id();
        BlockPos beyond = a.at(0, 100);
        a.check(!a.level.isLoaded(beyond), "the test spot lies in an unloaded chunk");
        refused(a, edgeBox, TERRITORY + "unloaded", "post in an unloaded chunk", () -> orders(edge, edgeTerritory, new OrdersAction.AddPost(beyond, "")));

        // Another dimension's territory, even for its owner.
        Settlement netherSettlement = a.data().registerSettlement(SettlementKind.BOARD, Level.NETHER, a.centre);
        UUID netherTerritory = a.territory(netherSettlement, owner, "N").id();
        refused(a, box, TERRITORY + "wrong_dimension", "territory in another dimension", () -> orders(owner, netherTerritory, new OrdersAction.AddPost(spot, "")));

        // Full lists.
        Territory full = a.territory(a.settlement, owner, "Full");
        List<AreaEntry> areas = new ArrayList<>();
        List<Post> posts = new ArrayList<>();
        List<BlockPos> patrol = new ArrayList<>();
        for (int i = 0; i < 32; i++) {
            areas.add(new AreaEntry(UUID.randomUUID(), RectArea.of(cx, cy, cz, cx + 1, cy + 1, cz + 1)));
            posts.add(new Post(UUID.randomUUID(), a.at(-10, i % 8)));
            patrol.add(a.at(-9, i % 8));
        }
        Territory fullStored = full.withAreas(areas).withPosts(posts).withRoutes(TestRoutes.of(patrol));
        a.data().putTerritory(fullStored);
        refused(a, box, TERRITORY + "limit_areas", "33rd area", () -> orders(owner, full.id(), new OrdersAction.AddArea(RectArea.of(cx, cy, cz, cx + 2, cy + 2, cz + 2))));
        refused(a, box, TERRITORY + "limit_posts", "33rd post", () -> orders(owner, full.id(), new OrdersAction.AddPost(spot, "")));
        refused(a, box, TERRITORY + "limit_patrol", "33rd patrol point", () -> orders(owner, full.id(),
                new OrdersAction.InsertRoutePoint(fullStored.routes().getFirst().id(), 0, patrol.getFirst(), spot)));
        List<PatrolRoute> eight = new ArrayList<>();
        for (int i = 0; i < Limits.ROUTES_PER_TERRITORY; i++) eight.add(new PatrolRoute(UUID.randomUUID(), "r" + i, List.of(a.at(-5, i))));
        a.data().putTerritory(fullStored.withRoutes(eight));
        refused(a, box, TERRITORY + "limit_routes", "9th route", () -> orders(owner, full.id(), new OrdersAction.StartRoute("", spot)));
        a.succeed();
    }

    // ---- orders scroll sync -----------------------------------------------------------------------------------------

    private static void ordersSync(Arena a) {
        Settlement other = a.otherSettlement();
        ServerPlayer owner = a.player(true);
        Inbox box = listen(owner);
        Territory t1 = a.territory(a.settlement, owner, "One");
        Territory t2 = a.territory(a.settlement, owner, "Two");
        Territory elsewhere = a.territory(other, owner, "Elsewhere");

        OrdersSync.sync(owner);
        a.check(box.all(OrdersTerritoryPayload.class).isEmpty(), "no orders scroll: nothing sent");
        hold(owner);
        OrdersSync.sync(owner);
        OrdersTerritoryPayload first = box.last(OrdersTerritoryPayload.class);
        a.check(first != null && first.active().isEmpty() && first.territories().size() == 2, "orders scroll without selection: the settlement's territories");
        int sent = box.all(OrdersTerritoryPayload.class).size();
        OrdersSync.sync(owner);
        a.check(box.all(OrdersTerritoryPayload.class).size() == sent, "unchanged state is not sent twice");

        owner.getMainHandItem().set(ModDataComponents.ACTIVE_TERRITORY.get(), t1.id());
        OrdersSync.sync(owner);
        OrdersTerritoryPayload second = box.last(OrdersTerritoryPayload.class);
        a.check(second.active().equals(Optional.of(t1.id())) && second.territories().stream().map(Territory::id).collect(Collectors.toSet()).equals(Set.of(t1.id(), t2.id())),
                "active territory plus the settlement's other territories");
        a.check(second.territories().stream().noneMatch(t -> t.id().equals(elsewhere.id())), "other settlement excluded");

        // A territory change goes out at once.
        a.data().putTerritory(t2.withName("Renamed"));
        OrdersSync.refreshAll(a.level.getServer());
        a.check(box.last(OrdersTerritoryPayload.class).territories().stream().anyMatch(t -> t.name().equals("Renamed")), "change pushed");

        // Active territory of another dimension is not applicable: cleared.
        Settlement netherSettlement = a.data().registerSettlement(SettlementKind.BOARD, Level.NETHER, a.centre);
        Territory nether = a.territory(netherSettlement, owner, "N");
        owner.getMainHandItem().set(ModDataComponents.ACTIVE_TERRITORY.get(), nether.id());
        OrdersSync.sync(owner);
        a.check(box.last(OrdersTerritoryPayload.class).isEmpty(), "territory of another dimension clears the orders scroll state");

        // Deleted territory clears too.
        owner.getMainHandItem().set(ModDataComponents.ACTIVE_TERRITORY.get(), t1.id());
        OrdersSync.sync(owner);
        a.check(!box.last(OrdersTerritoryPayload.class).isEmpty(), "valid again");
        a.data().removeTerritory(t1.id());
        OrdersSync.sync(owner);
        a.check(box.last(OrdersTerritoryPayload.class).isEmpty(), "deleted active territory clears");

        // Putting the orders scroll away clears; a player without rank never gets one.
        owner.getMainHandItem().set(ModDataComponents.ACTIVE_TERRITORY.get(), t2.id());
        OrdersSync.sync(owner);
        a.check(!box.last(OrdersTerritoryPayload.class).isEmpty(), "valid again (2)");
        owner.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        OrdersSync.sync(owner);
        a.check(box.last(OrdersTerritoryPayload.class).isEmpty(), "unequipped: cleared");

        ServerPlayer rankless = a.player(false);
        Inbox ranklessBox = listen(rankless);
        hold(rankless);
        OrdersSync.sync(rankless);
        a.check(ranklessBox.all(OrdersTerritoryPayload.class).isEmpty(), "no rank: nothing sent");
        a.succeed();
    }

    // ---- gestures -------------------------------------------------------------------------------------------

    private static InteractionResult interact(ServerPlayer player, Entity target, boolean[] canceled) {
        var event = new PlayerInteractEvent.EntityInteract(player, InteractionHand.MAIN_HAND, target, Vec3.ZERO);
        NeoForge.EVENT_BUS.post(event);
        canceled[0] = event.isCanceled();
        return event.getCancellationResult();
    }

    /** The scroll click on an area with the guard selected. */
    private static void assignArea(ServerPlayer player, Territory territory, Guard guard) {
        ServerHandlers.onOrdersAction(player, new OrdersActionPayload(territory.id(), new OrdersAction.AssignArea(guard.getUUID())));
    }

    private static void gestures(Arena a) {
        ServerPlayer owner = a.player(true);
        ServerPlayer rankless = a.player(false);
        Inbox box = listen(owner);
        Inbox ranklessBox = listen(rankless);
        Territory t = a.territoryWithArea(a.settlement, owner, "T");
        // M3b-S3: only members are assigned; the owner's guard is an owned member of the settlement (moved in).
        GuardDuty owned = memberOf(a.settlement).withCommander(Optional.of(owner.getUUID()));
        Guard guard = a.guard(a.at(3, 1), owned);
        boolean[] canceled = new boolean[1];

        // C1: a plain right-click, sneaking or not, with any item but lead, name tag or spawn egg opens our guard screen
        // (a real server-side GuardMenu) and consumes the click; duty and base owner stay as they were.
        var baseOwner = guard.getOwnerId();
        InteractionResult plain = interact(owner, guard, canceled);
        a.check(canceled[0] && plain == InteractionResult.SUCCESS_SERVER && owner.containerMenu instanceof io.github.linusx1402.garrison.menu.GuardMenu gm
                && gm.guardId() == guard.getId(), "empty-handed right-click is consumed and opens the guard screen");
        a.check(duty(guard).equals(owned) && java.util.Objects.equals(baseOwner, guard.getOwnerId()), "the screen leaves duty and base owner unchanged");
        owner.closeContainer();
        owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.APPLE));
        owner.setShiftKeyDown(true);
        interact(owner, guard, canceled);
        a.check(canceled[0] && owner.containerMenu instanceof io.github.linusx1402.garrison.menu.GuardMenu, "sneaking with another item opens the guard screen too");
        a.check(duty(guard).equals(owned), "sneak-click leaves the duty alone");
        owner.closeContainer();
        owner.setShiftKeyDown(false);
        // Lead, name tag and spawn egg keep their own interaction.
        for (ItemStack passThrough : new ItemStack[] {new ItemStack(Items.LEAD), new ItemStack(Items.NAME_TAG), new ItemStack(Items.VILLAGER_SPAWN_EGG)}) {
            owner.setItemInHand(InteractionHand.MAIN_HAND, passThrough);
            interact(owner, guard, canceled);
            a.check(!canceled[0] && !(owner.containerMenu instanceof io.github.linusx1402.garrison.menu.GuardMenu), passThrough.getItem() + " passes through");
        }
        hold(owner);
        // Villagers are not guards.
        Entity villager = EntityTypes.VILLAGER.create(a.level, EntitySpawnReason.COMMAND);
        interact(owner, villager, canceled);
        a.check(!canceled[0], "other entities are left alone");

        // Orders scroll click without an active territory: message, no change, event still consumed.
        InteractionResult result = interact(owner, guard, canceled);
        a.check(canceled[0] && result == InteractionResult.SUCCESS_SERVER && duty(guard).equals(owned), "orders scroll without territory: consumed, nothing assigned");

        owner.getMainHandItem().set(ModDataComponents.ACTIVE_TERRITORY.get(), t.id());
        result = interact(owner, guard, canceled);
        a.check(canceled[0] && result == InteractionResult.SUCCESS_SERVER && duty(guard).equals(owned),
                "with a territory too: the click only selects, on the client's request");
        ServerHandlers.onGuardFocus(owner, new GuardFocusPayload(Optional.of(guard.getUUID())));
        a.check(box.last(GuardFocusViewPayload.class).focus().filter(f -> f.guard().equals(guard.getUUID())).isPresent() && duty(guard).equals(owned),
                "selected, nothing assigned");
        assignArea(owner, t, guard);
        a.check(duty(guard).role() == GuardRole.AREA && duty(guard).territoryId().equals(Optional.of(t.id()))
                && duty(guard).commander().equals(Optional.of(owner.getUUID())), "the click on the area assigns the guard as an area guard");

        // Unranked player, or a guard of someone else: refused.
        hold(rankless);
        rankless.getMainHandItem().set(ModDataComponents.ACTIVE_TERRITORY.get(), t.id());
        Guard free = a.guard(a.at(3, -1), GuardDuty.UNASSIGNED);
        interact(rankless, free, canceled);
        a.check(canceled[0], "an unranked orders scroll click is consumed as well");
        assignArea(rankless, t, free);
        a.check(duty(free).equals(GuardDuty.UNASSIGNED), "unranked orders scroll click assigns nothing");
        ServerPlayer rival = a.player(true);
        hold(rival);
        rival.getMainHandItem().set(ModDataComponents.ACTIVE_TERRITORY.get(), t.id());
        GuardDuty before = duty(guard);
        assignArea(rival, t, guard);
        a.check(duty(guard).equals(before), "another player's guard and territory: nothing changes");
        // Territory of another settlement, guard here.
        Settlement other = a.otherSettlement();
        Territory foreign = a.territory(other, owner, "Foreign");
        hold(owner);
        owner.getMainHandItem().set(ModDataComponents.ACTIVE_TERRITORY.get(), foreign.id());
        assignArea(owner, foreign, free);
        assignArea(owner, foreign, guard);
        a.check(duty(free).equals(GuardDuty.UNASSIGNED) && duty(guard).equals(before), "territory of another settlement is not applied");

        // Sneak + empty hand: the guard screen, whose menu carries the orders snapshot (no separate orders view any more).
        owner.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        owner.setShiftKeyDown(true);
        box.clear();
        result = interact(owner, guard, canceled);
        a.check(canceled[0] && result == InteractionResult.SUCCESS_SERVER && owner.containerMenu instanceof io.github.linusx1402.garrison.menu.GuardMenu gm
                && gm.guardId() == guard.getId() && gm.snapshot().guard().entityId() == guard.getId(),
                "sneak + empty hand opens the guard screen with the guard's orders");
        rankless.setShiftKeyDown(true);
        rankless.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        interact(rankless, guard, canceled);
        a.check(canceled[0] && rankless.containerMenu instanceof io.github.linusx1402.garrison.menu.GuardMenu rm
                && rm.snapshot().guard().status().orders() == 0, "no authority: the screen opens read-only, no orders offered");
        // The unranked player's own recruit offers simple orders in the same screen.
        Guard recruit = a.guard(a.at(-3, 1), commandedBy(rankless));
        interact(rankless, recruit, canceled);
        a.check(rankless.containerMenu instanceof io.github.linusx1402.garrison.menu.GuardMenu om
                && rankRenameReleaseNoAssign(om.snapshot().guard().status().orders()),
                "own recruit: screen opens, rename and release offered (P1), assign not");
        // Sneak + orders scroll opens the screen too.
        hold(owner);
        owner.closeContainer();
        interact(owner, guard, canceled);
        a.check(owner.containerMenu instanceof io.github.linusx1402.garrison.menu.GuardMenu, "sneak + orders scroll opens the guard screen");
        owner.setShiftKeyDown(false);
        a.succeed();
    }

    // ---- rate limit -----------------------------------------------------------------------------------------

    private static void rateLimit(Arena a) {
        ServerPlayer spammer = a.player(true);
        ServerPlayer calm = a.player(true);
        Inbox box = listen(spammer);
        Inbox calmBox = listen(calm);
        for (int i = 0; i < 100; i++) board(spammer, a.centre, new BoardAction.Refresh());
        int views = box.all(BoardViewPayload.class).size();
        a.check(views == 30, "a burst of 30 is served, got " + views);
        a.check((NET + "rate_limited").equals(refusalKey(box)), "the rest is refused with a message");
        board(calm, a.centre, new BoardAction.Refresh());
        a.check(calmBox.last(BoardViewPayload.class) != null, "other players are not affected");
        a.succeed();
    }

    // ---- lookups and live views (Phase 1.9, 1.10) ---------------------------------------------------------

    /** Chunks around {@code at} load and tick on their own; the test waits for it, then runs {@code body}. */
    private static void whenFarTicks(Arena a, BlockPos at, Runnable body) {
        a.forceChunks(at, true);
        a.helper.startSequence().thenWaitUntil(() -> a.check(a.level.isPositionEntityTicking(at), "far chunks tick"))
                .thenExecute(() -> {
                    for (int x = -12; x <= 12; x++) {
                        for (int z = -12; z <= 12; z++) {
                            a.level.setBlock(at.offset(x, -1, z), Blocks.STONE.defaultBlockState(), 3);
                            for (int y = 0; y <= 6; y++) a.level.setBlock(at.offset(x, y, z), Blocks.AIR.defaultBlockState(), 3);
                        }
                    }
                    body.run();
                });
    }

    private static void liveViews(Arena a) {
        BlockPos far = a.at(300, 0);
        whenFarTicks(a, far, () -> {
            a.level.setBlock(far, ModBlocks.GARRISON_BOARD.get().defaultBlockState(), 3);
            Settlement other = GarrisonBoardBlock.resolveSettlement(a.level, far);
            a.check(!other.id().equals(a.settlement.id()), "the far board is another settlement");
            ServerPlayer p1 = a.player(true);
            ServerPlayer p2 = a.player(true);
            ServerPlayer p3 = a.player(true, a.at(302, 0));
            a.data().updateStanding(p1.getUUID(), s -> s.withTrusted(p2.getUUID(), true));
            Territory t = a.territory(a.settlement, p1, "Gate");
            Guard guard = a.guard(a.at(3, 1), commandedBy(p1));
            Inbox b1 = listen(p1);
            Inbox b2 = listen(p2);
            Inbox b3 = listen(p3);
            board(p1, a.centre, new BoardAction.Refresh());
            board(p2, a.centre, new BoardAction.Refresh());
            board(p3, far, new BoardAction.Refresh());
            GuardScreens.open(p2, guard);
            a.check(p2.containerMenu instanceof GuardMenu, "the trusted player opened the guard screen");
            b1.clear();
            b2.clear();
            b3.clear();

            board(p1, a.centre, new BoardAction.RenameTerritory(t.id(), "Renamed"));
            BoardViewPayload pushed = b2.last(BoardViewPayload.class);
            a.check(pushed != null && !pushed.open(), "player 2 (same board open) gets a fresh snapshot");
            a.check(pushed.snapshot().territories().stream().anyMatch(e -> e.territory().name().equals("Renamed")),
                    "and it shows the edit");
            a.check(b3.all(BoardViewPayload.class).isEmpty(), "player 3 (another settlement's board) gets nothing");
            a.check(b1.all(BoardViewPayload.class).size() == 1, "the sender gets exactly their own answer, not a second push");

            b1.clear();
            b2.clear();
            b3.clear();
            guardAction(p1, guard, Optional.empty(), new GuardAction.Stay());
            GuardOrdersViewPayload view = b2.last(GuardOrdersViewPayload.class);
            a.check(view != null, "an order on a guard refreshes the orders view of its other viewer");
            a.check(b3.all(GuardOrdersViewPayload.class).isEmpty() && b3.all(BoardViewPayload.class).isEmpty(), "player 3 still gets nothing");

            // A viewer who stopped asking (closed the screen) is dropped after the lease.
            b2.clear();
            p2.setPos(far.getX() + 0.5, far.getY(), far.getZ() + 0.5);
            board(p1, a.centre, new BoardAction.RenameTerritory(t.id(), "Again"));
            a.check(b2.all(BoardViewPayload.class).isEmpty(), "a viewer who walked away from the board is not sent the view");
            a.forceChunks(far, false);
            a.succeed();
        });
    }

    /**
     * M3a-S3: the board lists the settlement's members from the roster, wherever they stand, plus the viewer's own guards
     * nearby. A guard standing in the settlement is not listed for that (this replaced the box scan of Phase 1.9).
     */
    private static void boxScan(Arena a) {
        BlockPos far = a.at(300, 0);
        whenFarTicks(a, far, () -> {
            ServerPlayer owner = a.player(true);
            Guard inside = a.guard(a.at(10, 0), commandedBy(owner));
            Guard edge = a.guard(a.at(44, 0), memberOf(a.settlement));
            Guard standing = a.guard(a.at(6, 0), GuardDuty.UNASSIGNED);
            Guard farMember = a.guard(far.offset(0, 0, 2), memberOf(a.settlement));
            Guard outside = a.guard(far, GuardDuty.UNASSIGNED);
            Guard ownOutside = a.guard(far.offset(2, 0, 0), commandedBy(owner));
            Inbox box = listen(owner);
            board(owner, a.centre, new BoardAction.Refresh());
            List<Integer> listed = box.last(BoardViewPayload.class).snapshot().guards().stream().map(GuardEntry::entityId).toList();
            a.check(listed.contains(inside.getId()), "an own guard near the viewer is listed");
            a.check(listed.contains(edge.getId()), "a member in the outer part of the settlement is listed");
            a.check(listed.contains(farMember.getId()), "a member far outside the settlement is listed (roster, not a box)");
            // M3b-S2: an unowned non-member is a stray; near the viewer it is listed read-only (no orders).
            a.check(listed.contains(standing.getId()), "a stray near the viewer is listed (read-only)");
            a.check(!listed.contains(outside.getId()), "a non-member far away is not listed");
            a.check(!listed.contains(ownOutside.getId()), "nor is an own non-member far from the player");
            inside.discard();
            edge.discard();
            standing.discard();
            farMember.discard();
            outside.discard();
            ownOutside.discard();
            a.forceChunks(far, false);
            a.succeed();
        });
    }

    /** The trust list from the personal guards screen: add by name, remove, no rank, self, full, and the names offered. */
    private static void personalTrust(Arena a) {
        ServerPlayer owner = a.player(true);
        ServerPlayer rankless = a.player(false);
        Inbox box = listen(owner);
        Inbox ranklessBox = listen(rankless);
        UUID offline = UUID.randomUUID();
        a.data().updateStanding(offline, s -> s.withLastKnownName("Pers_Offline"));

        accepted(a, box, "add by name", () -> personal(owner, new PersonalAction.AddTrusted("pers_offline")));
        a.check(a.data().standing(owner.getUUID()).trusts(offline), "the known player is trusted");
        PersonalView view = box.last(PersonalViewPayload.class).view();
        a.check(view.trusted().size() == 1 && view.trusted().get(0).name().equals("Pers_Offline"), "the refreshed view lists them");
        refused(a, box, TRUST + "already", "adding twice", () -> personal(owner, new PersonalAction.AddTrusted("Pers_Offline")));
        refused(a, box, TRUST + "unknown_player", "unknown name", () -> personal(owner, new PersonalAction.AddTrusted("Nobody_Here")));
        refused(a, ranklessBox, TRUST + "no_rank", "add without the rank", () -> personal(rankless, new PersonalAction.AddTrusted("Pers_Offline")));
        refused(a, ranklessBox, TRUST + "no_rank", "remove without the rank", () -> personal(rankless, new PersonalAction.RemoveTrusted(offline)));
        refused(a, box, TRUST + "not_trusted", "remove someone not trusted", () -> personal(owner, new PersonalAction.RemoveTrusted(UUID.randomUUID())));
        // Mock players share one name: the name resolves to the first of them, which is the sender only sometimes.
        var named = a.level.getServer().getPlayerList().getPlayerByName(owner.getGameProfile().name());
        if (named != null && named.getUUID().equals(owner.getUUID())) {
            refused(a, box, TRUST + "self", "trusting oneself", () -> personal(owner, new PersonalAction.AddTrusted(owner.getGameProfile().name())));
        }

        // Names offered: online players except the viewer and the trusted; none without the rank.
        a.check(PersonalSnapshots.of(rankless).addable().isEmpty(), "no names without the rank");
        List<ServerPlayer> online = a.level.getServer().getPlayerList().getPlayers();
        long others = online.stream().filter(p -> !p.getUUID().equals(owner.getUUID())).count();
        a.check(PersonalSnapshots.of(owner).addable().size() == Math.min(others, NetLimits.TRUSTED_PLAYERS),
                "every other online player is offered, up to the cap (mock players of other tests stay online): " + others);
        // This test's own player: mock players left by other tests may share one id (store_menu_two_editors), which would drop two names.
        a.data().updateStanding(owner.getUUID(), s -> s.withTrusted(rankless.getUUID(), true));
        a.check(PersonalSnapshots.of(owner).addable().size() == Math.min(others - 1, NetLimits.TRUSTED_PLAYERS), "a trusted player is no longer offered");

        accepted(a, box, "remove", () -> personal(owner, new PersonalAction.RemoveTrusted(offline)));
        a.check(!a.data().standing(owner.getUUID()).trusts(offline), "trust removed");

        a.data().updateStanding(owner.getUUID(), s -> {
            for (int i = 0; i < NetLimits.TRUSTED_PLAYERS; i++) s = s.withTrusted(UUID.randomUUID(), true);
            return s;
        });
        refused(a, box, TRUST + "full", "full list", () -> personal(owner, new PersonalAction.AddTrusted("Pers_Offline")));
        a.succeed();
    }

    private static void personal(ServerPlayer player, PersonalAction action) {
        ServerHandlers.onPersonalAction(player, new PersonalActionPayload(action));
    }

    /**
     * Trust removal ends follows through the roster (M3a-S3): every loaded guard the sender owns that the target leads is
     * ended at once, however far away it is (this replaced the box lookups of Phase 1.9).
     */
    private static void trustRemovalBoxes(Arena a) {
        BlockPos mid = a.at(200, 0);
        BlockPos far = a.at(400, 0);
        a.forceChunks(mid, true);
        whenFarTicks(a, far, () -> a.helper.startSequence()
                .thenWaitUntil(() -> a.check(a.level.isPositionEntityTicking(mid), "mid chunks tick"))
                .thenExecute(() -> {
                    ServerPlayer sender = a.player(true);
                    ServerPlayer leader = a.player(true);
                    a.data().updateStanding(sender.getUUID(), s -> s.withTrusted(leader.getUUID(), true));
                    a.territory(a.settlement, sender, "Owned");
                    GuardDuty led = commandedBy(sender).withLeader(Optional.of(leader.getUUID()));
                    Guard nearFollower = a.guard(a.at(5, 0), led);
                    Guard midFollower = a.guard(mid, led);
                    Guard farFollower = a.guard(far, led);
                    nearFollower.setFollowing(true);
                    midFollower.setFollowing(true);
                    farFollower.setFollowing(true);
                    a.check(io.github.linusx1402.garrison.command.TrustService.remove(sender, leader.getUUID()).success(), "trust removed");
                    a.check(!nearFollower.isFollowing(), "a follower next to the players is ended at once");
                    a.check(!midFollower.isFollowing(), "a follower 200 blocks away is ended at once");
                    a.check(!farFollower.isFollowing() && duty(farFollower).leader().isEmpty(), "a follower 400 blocks away is ended at once too");
                    a.forceChunks(mid, false);
                    a.forceChunks(far, false);
                    a.succeed();
                }));
    }

    // ---- server classes -------------------------------------------------------------------------------------

    private static void classesLoad(Arena a) {
        // Every class of the network package initialises on the GameTest server, which has no client side.
        for (Class<?> type : List.of(GarrisonNetwork.class, ServerHandlers.class, SnapshotFactory.class, OrdersSync.class,
                ClientHooks.class, ClientCache.class, BoardActionPayload.class, GuardActionPayload.class, OrdersActionPayload.class,
                BoardViewPayload.class, GuardOrdersViewPayload.class, OrdersTerritoryPayload.class, ActionResultPayload.class)) {
            try {
                Class.forName(type.getName(), true, type.getClassLoader());
            } catch (ClassNotFoundException | LinkageError e) {
                a.check(false, type.getName() + " failed to load on the server: " + e);
            }
        }
        a.check(ClientCache.board().isEmpty() && ClientCache.orders().isEmpty(), "client cache starts empty");
        a.succeed();
    }
}

package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.command.Authority;
import io.github.linusx1402.garrison.command.GuardOrders;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.Post;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.model.SettlementKind;
import io.github.linusx1402.garrison.model.Territory;
import io.github.linusx1402.garrison.registry.ModAttachments;
import io.github.linusx1402.garrison.rules.CommandKind;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.LevelBasedPermissionSet;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.server.players.ServerOpListEntry;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BellBlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import tallestegg.guardvillagers.GuardEntityType;
import tallestegg.guardvillagers.GuardVillagerTags;
import tallestegg.guardvillagers.HandlerEvents;
import tallestegg.guardvillagers.common.entities.Guard;
import tallestegg.guardvillagers.common.entities.GuardContainer;
import tallestegg.guardvillagers.networking.GuardFollowPacket;
import tallestegg.guardvillagers.networking.GuardSetPatrolPosPacket;

/** S06: authority matrix, guard orders and the four gates on the base mod. */
// Dedicated-server dist only: the integrated server of runClient would otherwise sync these tests to the client and fail the join.
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class OrdersGameTests {
    private OrdersGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        register(event, "authority_matrix", OrdersGameTests::authorityMatrix);
        register(event, "orders_simple_and_denied", OrdersGameTests::ordersSimpleAndDenied);
        register(event, "orders_claim_rules", OrdersGameTests::claimRules);
        register(event, "orders_assign_checks", OrdersGameTests::assignChecks);
        register(event, "orders_rename_literal", OrdersGameTests::renameLiteral);
        register(event, "orders_empty_territory_refused", OrdersGameTests::emptyTerritoryRefused);
        register(event, "orders_patrol_spacing", OrdersGameTests::patrolSpacing);
        register(event, "orders_patrol_closing_spacing", OrdersGameTests::patrolClosingSpacing);
        register(event, "orders_release", OrdersGameTests::releaseClears);
        register(event, "operators_have_no_bypass", OrdersGameTests::operatorNoBypass);
        register(event, "mixin_get_owner_follows_leader", OrdersGameTests::getOwnerMixin);
        register(event, "mixin_convert_records_recruiter", OrdersGameTests::convertMixin);
        register(event, "convert_with_spear", OrdersGameTests::convertWithSpear);
        register(event, "mixin_follow_packet", OrdersGameTests::followPacket);
        register(event, "mixin_follow_packet_forged", OrdersGameTests::followPacketForged);
        register(event, "mixin_patrol_packet", OrdersGameTests::patrolPacket);
        register(event, "mixin_patrol_packet_forged", OrdersGameTests::patrolPacketForged);
        register(event, "mixin_bell_stranger", OrdersGameTests::bellStranger);
        register(event, "bell_changes_no_follow", OrdersGameTests::bellChangesNoFollow);
        register(event, "release_command", OrdersGameTests::releaseCommand);
    }

    private static void register(RegisterGameTestsEvent event, String name, Consumer<GameTestHelper> body) {
        Identifier id = Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, name);
        var env = event.registerEnvironment(id);
        event.registerTest(id, new GarrisonGameTests.LambdaTest(
                new TestData<>(env, Identifier.withDefaultNamespace("empty"), 60, 1, true), body));
    }

    // ---- fixtures -------------------------------------------------------------------------------------------

    private static GarrisonData data(GameTestHelper helper) {
        return GarrisonData.get(helper.getLevel().getServer());
    }

    private static ServerPlayer player(GameTestHelper helper, boolean rank) {
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        Vec3 at = helper.absoluteVec(new Vec3(1.5, 1, 1.5));
        player.setPos(at.x, at.y, at.z);
        if (rank) data(helper).updateStanding(player.getUUID(), s -> s.withCommander(true));
        return player;
    }

    private static Guard guard(GameTestHelper helper) {
        return helper.spawn(GuardEntityType.GUARD.get(), new BlockPos(2, 1, 2));
    }

    private static Guard guard(GameTestHelper helper, GuardDuty duty) {
        Guard guard = guard(helper);
        guard.setData(ModAttachments.GUARD_DUTY, duty);
        return guard;
    }

    private static GuardDuty commandedBy(ServerPlayer player) {
        return GuardDuty.UNASSIGNED.withCommander(Optional.of(player.getUUID()));
    }

    private static GuardDuty duty(Guard guard) {
        return guard.getData(ModAttachments.GUARD_DUTY);
    }

    private static void open(ServerPlayer player, Guard guard) {
        player.containerMenu = new GuardContainer(player.containerMenu.containerId + 1, player.getInventory(), guard.guardInventory, guard);
    }

    private static void expect(GameTestHelper helper, boolean condition, String message) {
        helper.assertTrue(condition, message);
    }

    private static void expectDenied(GameTestHelper helper, GuardOrders.Result result, String what) {
        expect(helper, !result.success() && result.refusal() != null, what + " must be refused with a message");
    }

    /** A payload context whose work runs at once; the real one runs it on the main thread, which we are on. */
    private static IPayloadContext context(ServerPlayer player) {
        return (IPayloadContext) Proxy.newProxyInstance(IPayloadContext.class.getClassLoader(),
                new Class<?>[]{IPayloadContext.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "player" -> player;
                    case "enqueueWork" -> {
                        if (args[0] instanceof Runnable r) {
                            r.run();
                            yield CompletableFuture.completedFuture(null);
                        }
                        yield CompletableFuture.completedFuture(((Supplier<?>) args[0]).get());
                    }
                    default -> throw new UnsupportedOperationException(method.getName());
                });
    }

    // ---- matrix ---------------------------------------------------------------------------------------------

    /** OWN is a personal guard (P1: its owner renames and releases without the rank); OWN_MEMBER is a guard of an unowned settlement, OWN_MEMBER_OWNED one of a settlement owned by someone else (the own player does not manage it). */
    private enum Owner { OWN, OWN_MEMBER, OWN_MEMBER_OWNED, UNCLAIMED, OTHER, OTHER_TRUSTS }

    /** The permission table (M3b-S1: an unclaimed guard here is a stray, which takes no orders), written out independently of CommandPolicy. */
    private static boolean expected(Owner owner, boolean rank, CommandKind kind) {
        return switch (owner) {
            case OWN -> true; // simple orders, and rename and release (P1); mayCommand(FULL) counts any full bit
            // Unowned settlement: as before ownership, and the own player may always release (so a full bit is always held).
            case OWN_MEMBER -> true;
            // Owned by someone else and not managed: only release at the guard itself (a full bit); simple orders are refused.
            case OWN_MEMBER_OWNED -> kind == CommandKind.FULL;
            case UNCLAIMED -> false;
            case OTHER -> false;
            case OTHER_TRUSTS -> true; // trust needs no rank
        };
    }

    private static void authorityMatrix(GameTestHelper helper) {
        for (Owner owner : Owner.values()) {
            for (boolean rank : new boolean[]{false, true}) {
                for (CommandKind kind : CommandKind.values()) {
                    ServerPlayer actor = player(helper, rank);
                    ServerPlayer other = player(helper, true);
                    Guard guard = switch (owner) {
                        case OWN -> guard(helper, commandedBy(actor));
                        case OWN_MEMBER -> guard(helper, commandedBy(actor).withMembership(
                                io.github.linusx1402.garrison.model.Membership.NONE.joined(settlementAt(helper).id(), 1L)));
                        case OWN_MEMBER_OWNED -> {
                            UUID id = settlementAt(helper).id();
                            data(helper).setAccess(id, io.github.linusx1402.garrison.model.SettlementAccess.NONE.withOwner(Optional.of(other.getUUID())));
                            yield guard(helper, commandedBy(actor).withMembership(
                                    io.github.linusx1402.garrison.model.Membership.NONE.joined(id, 1L)));
                        }
                        case UNCLAIMED -> guard(helper);
                        case OTHER, OTHER_TRUSTS -> guard(helper, commandedBy(other));
                    };
                    if (owner == Owner.OTHER_TRUSTS) {
                        data(helper).updateStanding(other.getUUID(), s -> s.withTrusted(actor.getUUID(), true));
                    }
                    boolean actual = Authority.mayCommand(actor, guard, kind);
                    expect(helper, actual == expected(owner, rank, kind),
                            owner + " rank=" + rank + " " + kind + " expected " + expected(owner, rank, kind));
                }
            }
        }
        helper.succeed();
    }

    // ---- orders ---------------------------------------------------------------------------------------------

    private static void ordersSimpleAndDenied(GameTestHelper helper) {
        ServerPlayer owner = player(helper, false);
        Guard own = guard(helper, commandedBy(owner));
        expect(helper, GuardOrders.follow(owner, own).success(), "own recruit follows without rank or Hero");
        expect(helper, own.isFollowing() && duty(own).leader().equals(Optional.of(owner.getUUID())), "follow sets leader");
        expect(helper, GuardOrders.stay(owner, own, new BlockPos(5, 6, 7)).success(), "own recruit stays");
        expect(helper, !own.isFollowing() && duty(own).leader().isEmpty() && duty(own).role() == GuardRole.STAY
                && duty(own).home().get().pos().equals(new BlockPos(5, 6, 7)), "stay ends following and sets the spot");
        expect(helper, GuardOrders.setHome(owner, own).success() && duty(own).role() == GuardRole.STAY, "set home during a hold keeps the hold");
        expect(helper, GuardOrders.cancelStay(owner, own).success() && duty(own).role() == GuardRole.HOME, "own recruit cancels the hold");
        expect(helper, GuardOrders.follow(owner, own).success(), "follows again");
        expect(helper, GuardOrders.stopFollowing(owner, own).success() && !own.isFollowing()
                && duty(own).leader().isEmpty(), "stop following clears leader");
        // P1: the owner of a personal guard renames and releases it without the rank; assign still needs it (release is last).
        GuardDuty before = duty(own);
        expectDenied(helper, GuardOrders.assign(owner, own, UUID.randomUUID(), GuardRole.AREA, Optional.empty()), "assign without rank");
        expect(helper, duty(own).equals(before) && own.getCustomName() == null, "denied assign changes nothing");
        // A guard of an unowned settlement still needs the rank for rename; its own player may release it without rank.
        Guard member = guard(helper, commandedBy(owner).withMembership(
                io.github.linusx1402.garrison.model.Membership.NONE.joined(settlementAt(helper).id(), 1L)));
        GuardDuty memberBefore = duty(member);
        expectDenied(helper, GuardOrders.rename(owner, member, "Bob"), "member rename without rank");
        expect(helper, duty(member).equals(memberBefore) && member.getCustomName() == null, "denied member orders change nothing");
        expect(helper, GuardOrders.release(owner, member).success() && duty(member).owner().isEmpty(),
                "own player releases a member without rank");
        // Another player without rights over the settlement is still refused.
        ServerPlayer outsider = player(helper, false);
        Guard ownersMember = guard(helper, commandedBy(owner).withMembership(
                io.github.linusx1402.garrison.model.Membership.NONE.joined(settlementAt(helper).id(), 1L)));
        GuardDuty ownersMemberBefore = duty(ownersMember);
        expectDenied(helper, GuardOrders.release(outsider, ownersMember), "member release by a player without rights");
        expect(helper, duty(ownersMember).equals(ownersMemberBefore), "denied release changes nothing");
        expect(helper, GuardOrders.rename(owner, own, "Bob").success() && own.getCustomName() != null
                && own.getCustomName().getString().equals("Bob"), "P1: rename of an own personal guard without rank");
        expect(helper, GuardOrders.release(owner, own).success() && duty(own).owner().isEmpty(), "P1: release of an own personal guard without rank");

        // A stranger without rank on someone else's guard, and on an unclaimed one.
        ServerPlayer stranger = player(helper, false);
        Guard theirs = guard(helper, commandedBy(owner));
        GuardDuty theirsBefore = duty(theirs);
        expectDenied(helper, GuardOrders.follow(stranger, theirs), "stranger follow");
        expectDenied(helper, GuardOrders.stay(stranger, theirs), "stranger stay");
        expectDenied(helper, GuardOrders.setHome(stranger, theirs), "stranger home");
        expectDenied(helper, GuardOrders.stopFollowing(stranger, theirs), "stranger stop");
        expect(helper, duty(theirs).equals(theirsBefore), "stranger changed nothing");
        Guard free = guard(helper);
        expectDenied(helper, GuardOrders.stay(stranger, free), "rankless player on unclaimed guard");
        expect(helper, duty(free).equals(GuardDuty.UNASSIGNED), "unclaimed guard untouched");

        // Removed guards are not available even to the commander.
        Guard gone = guard(helper, commandedBy(owner));
        gone.discard();
        expectDenied(helper, GuardOrders.stay(owner, gone), "removed guard");
        helper.succeed();
    }

    /** M3b-S1: no order claims a guard. A ranked player's orders to an unclaimed guard (a stray) are refused and claim nothing. */
    private static void claimRules(GameTestHelper helper) {
        ServerPlayer ranked = player(helper, true);
        Guard free = guard(helper);
        expect(helper, refusedWith(GuardOrders.follow(ranked, free), "stray") && !free.isFollowing(), "a stray does not follow orders");
        expect(helper, refusedWith(GuardOrders.stay(ranked, free), "stray") && duty(free).commander().isEmpty(), "stay claims nothing");
        expect(helper, refusedWith(GuardOrders.setHome(ranked, free), "stray") && duty(free).equals(GuardDuty.UNASSIGNED), "set home claims nothing");
        // A trusted rank on another player's guard does not take it over.
        ServerPlayer boss = player(helper, true);
        data(helper).updateStanding(boss.getUUID(), s -> s.withTrusted(ranked.getUUID(), true));
        Guard bossGuard = guard(helper, commandedBy(boss));
        expect(helper, GuardOrders.stay(ranked, bossGuard).success()
                && duty(bossGuard).commander().equals(Optional.of(boss.getUUID())), "trusted order keeps the commander");
        helper.succeed();
    }

    private static void assignChecks(GameTestHelper helper) {
        var data = data(helper);
        ServerPlayer owner = player(helper, true);
        ServerPlayer stranger = player(helper, true);
        Settlement settlement = data.registerSettlement(SettlementKind.BOARD, helper.getLevel().dimension(),
                helper.absolutePos(new BlockPos(0, 1, 0)));
        UUID post = UUID.randomUUID();
        Territory territory = new Territory(UUID.randomUUID(), "T", settlement.id(),
                List.of(area()), List.of(new Post(post, BlockPos.ZERO)), List.of());
        data.putTerritory(territory);
        data.setAccess(settlement.id(), io.github.linusx1402.garrison.model.SettlementAccess.NONE.withOwner(Optional.of(owner.getUUID())));

        // M3b-S3: only members are assigned; the owner's own guard is an owned member of the settlement.
        GuardDuty member = GuardDuty.UNASSIGNED.withMembership(io.github.linusx1402.garrison.model.Membership.NONE.joined(settlement.id(), 1L));
        Guard guard = guard(helper, member.withCommander(Optional.of(owner.getUUID())));
        expect(helper, GuardOrders.assign(owner, guard, territory.id(), GuardRole.AREA, Optional.empty()).success(), "owner assigns area");
        expect(helper, duty(guard).role() == GuardRole.AREA && duty(guard).territoryId().equals(Optional.of(territory.id()))
                && duty(guard).commander().equals(Optional.of(owner.getUUID())), "assign records territory, the owner stays");
        expectDenied(helper, GuardOrders.assign(owner, guard, territory.id(), GuardRole.POST, Optional.of(UUID.randomUUID())), "post of another territory");
        expectDenied(helper, GuardOrders.assign(owner, guard, territory.id(), GuardRole.POST, Optional.empty()), "post role without post");
        expectDenied(helper, GuardOrders.assign(owner, guard, territory.id(), GuardRole.AREA, Optional.of(post)), "post given for area role");
        expectDenied(helper, GuardOrders.assign(owner, guard, territory.id(), GuardRole.STAY, Optional.empty()), "non-assignment role");
        UUID shortRoute = UUID.randomUUID();
        data.putTerritory(territory.withRoutes(List.of(new io.github.linusx1402.garrison.model.PatrolRoute(shortRoute, "Short", List.of(BlockPos.ZERO)))));
        expectDenied(helper, GuardOrders.assignRoute(owner, guard, territory.id(), shortRoute), "one-point route");
        data.putTerritory(territory);
        expectDenied(helper, GuardOrders.assign(owner, guard, UUID.randomUUID(), GuardRole.AREA, Optional.empty()), "unknown territory");
        expect(helper, GuardOrders.assign(owner, guard, territory.id(), GuardRole.POST, Optional.of(post)).success()
                && duty(guard).postId().equals(Optional.of(post)), "post assignment");

        // A ranked stranger may not edit the owner's territory, even with their own guard.
        Guard free = guard(helper, member.withCommander(Optional.of(stranger.getUUID())));
        expectDenied(helper, GuardOrders.assign(stranger, free, territory.id(), GuardRole.AREA, Optional.empty()), "territory not editable");
        expect(helper, duty(free).equals(member.withCommander(Optional.of(stranger.getUUID()))), "guard untouched after refused assign");
        data.setAccess(settlement.id(), data.access(settlement.id()).withWhitelisted(stranger.getUUID()));
        expect(helper, GuardOrders.assign(stranger, free, territory.id(), GuardRole.AREA, Optional.empty()).success(), "whitelisted player assigns");
        // Own territory, but a guard whose commander does not trust them.
        ServerPlayer third = player(helper, true);
        Guard ownersGuard = guard(helper, commandedBy(owner));
        Territory thirds = Territory.create(UUID.randomUUID(), "3", settlement.id());
        data.putTerritory(thirds);
        expectDenied(helper, GuardOrders.assign(third, ownersGuard, thirds.id(), GuardRole.AREA, Optional.empty()), "guard of an untrusting commander");
        helper.succeed();
    }

    private static boolean refusedWith(GuardOrders.Result result, String key) {
        return !result.success() && result.refusal().getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents t
                && t.getKey().endsWith("." + key);
    }

    private static Settlement settlementAt(GameTestHelper helper) {
        return data(helper).registerSettlement(SettlementKind.BOARD, helper.getLevel().dimension(),
                helper.absolutePos(new BlockPos(0, 1, 0)));
    }

    private static io.github.linusx1402.garrison.model.AreaEntry area() {
        return new io.github.linusx1402.garrison.model.AreaEntry(UUID.randomUUID(),
                io.github.linusx1402.garrison.model.CircleArea.of(0, 0, 5, 60, 70));
    }

    /** Phase 1.7: a territory with nothing for the chosen role refuses the assignment, every other still works. */
    private static void emptyTerritoryRefused(GameTestHelper helper) {
        var data = data(helper);
        ServerPlayer owner = player(helper, true);
        Settlement settlement = settlementAt(helper);
        UUID post = UUID.randomUUID();
        // M3b-S3: only members are assigned, so the owner's own guard is an owned member of the settlement.
        GuardDuty owned = commandedBy(owner).withMembership(io.github.linusx1402.garrison.model.Membership.NONE.joined(settlement.id(), 1L));
        Guard guard = guard(helper, owned);

        Territory empty = Territory.create(UUID.randomUUID(), "Empty", settlement.id());
        data.putTerritory(empty);
        expect(helper, refusedWith(GuardOrders.assign(owner, guard, empty.id(), GuardRole.AREA, Optional.empty()), "nothing_area"), "area without areas");
        expect(helper, refusedWith(GuardOrders.assign(owner, guard, empty.id(), GuardRole.POST, Optional.of(post)), "nothing_post"), "post without posts");
        expect(helper, refusedWith(GuardOrders.assign(owner, guard, empty.id(), GuardRole.PATROL, Optional.empty()), "nothing_patrol"), "patrol without routes");
        expect(helper, duty(guard).equals(owned), "refused assignments leave the guard untouched");

        // A one-point route is not a patrol.
        var shortRoute = new io.github.linusx1402.garrison.model.PatrolRoute(UUID.randomUUID(), "Short", List.of(BlockPos.ZERO));
        Territory shortOnly = new Territory(UUID.randomUUID(), "Short", settlement.id(), List.of(), List.of(), List.of(shortRoute));
        data.putTerritory(shortOnly);
        expect(helper, refusedWith(GuardOrders.assign(owner, guard, shortOnly.id(), GuardRole.PATROL, Optional.empty()), "nothing_patrol"), "patrol with only a one-point route");

        // The valid roles still go through.
        var route = new io.github.linusx1402.garrison.model.PatrolRoute(UUID.randomUUID(), "Loop", List.of(BlockPos.ZERO, new BlockPos(5, 0, 0)));
        Territory full = new Territory(UUID.randomUUID(), "Full", settlement.id(), List.of(area()),
                List.of(new Post(post, BlockPos.ZERO)), List.of(route));
        data.putTerritory(full);
        expect(helper, GuardOrders.assign(owner, guard, full.id(), GuardRole.AREA, Optional.empty()).success(), "area assignment");
        expect(helper, GuardOrders.assign(owner, guard, full.id(), GuardRole.POST, Optional.of(post)).success(), "post assignment");
        expect(helper, GuardOrders.assignRoute(owner, guard, full.id(), route.id()).success(), "route assignment");
        helper.succeed();
    }

    /** Phase 1.8: a route point farther than maxPatrolSpacing from its neighbours is refused; startRoute has none. */
    private static void patrolSpacing(GameTestHelper helper) {
        var data = data(helper);
        ServerPlayer owner = player(helper, true);
        Settlement settlement = settlementAt(helper);
        int max = io.github.linusx1402.garrison.GarrisonConfig.MAX_PATROL_SPACING.get();
        TestLand.give(data, settlement, 2 * max / 16 + 3); // routes reach 2 * max from the centre, whatever the chunk alignment
        BlockPos a = helper.absolutePos(new BlockPos(1, 1, 1));
        BlockPos b = a.east(2);
        var route = new io.github.linusx1402.garrison.model.PatrolRoute(UUID.randomUUID(), "R", List.of(a, b));
        Territory t = new Territory(UUID.randomUUID(), "T", settlement.id(), List.of(), List.of(), List.of(route));
        data.putTerritory(t);
        BlockPos far = b.east(max + 1);
        expect(helper, refusedWith(io.github.linusx1402.garrison.command.TerritoryService.insertRoutePoint(owner, t.id(), route.id(), 1, b, far), "patrol_spacing"),
                "appended point too far from the previous one");
        // Between two points: far from the next neighbour even though close to the previous one.
        BlockPos nearPrev = a.east(1);
        var wide = new io.github.linusx1402.garrison.model.PatrolRoute(route.id(), "R", List.of(a, a.east(max)));
        data.putTerritory(t.withRoutes(List.of(wide)));
        expect(helper, refusedWith(io.github.linusx1402.garrison.command.TerritoryService.insertRoutePoint(owner, t.id(), route.id(), 0, a, a.south(max + 1)),
                "patrol_spacing"), "inserted point too far from the previous neighbour");
        expect(helper, !refusedWith(io.github.linusx1402.garrison.command.TerritoryService.insertRoutePoint(owner, t.id(), route.id(), 0, a, nearPrev), "patrol_spacing"),
                "a near point is not refused for spacing");
        helper.succeed();
    }

    /** M3d-S4: an open route (no join) checks consecutive points only; a closed route (with a join) also checks its closing link. */
    private static void patrolClosingSpacing(GameTestHelper helper) {
        var data = data(helper);
        ServerPlayer owner = player(helper, true);
        Settlement settlement = settlementAt(helper);
        int max = io.github.linusx1402.garrison.GarrisonConfig.MAX_PATROL_SPACING.get();
        TestLand.give(data, settlement, 2 * max / 16 + 3); // routes reach 2 * max from the centre, whatever the chunk alignment
        BlockPos a = helper.absolutePos(new BlockPos(1, 1, 1));
        BlockPos b = a.east(max);
        BlockPos c = b.east(max);
        var route = new io.github.linusx1402.garrison.model.PatrolRoute(UUID.randomUUID(), "R", List.of(a, b));
        Territory t = new Territory(UUID.randomUUID(), "T", settlement.id(), List.of(), List.of(), List.of(route));
        data.putTerritory(t);
        // C is max from B but 2*max from A: an open route (no join) only checks consecutive points, so this is fine.
        expect(helper, !refusedWith(io.github.linusx1402.garrison.command.TerritoryService.insertRoutePoint(owner, t.id(), route.id(), 1, b, c), "patrol_spacing"),
                "appended point far from point 0 of an open route is not refused");
        // Joined back to B (index 1), the same C is only max from its closing target.
        var joined = new io.github.linusx1402.garrison.model.PatrolRoute(route.id(), "R", List.of(a, b), java.util.Optional.of(1));
        data.putTerritory(t.withRoutes(List.of(joined)));
        expect(helper, !refusedWith(io.github.linusx1402.garrison.command.TerritoryService.insertRoutePoint(owner, t.id(), route.id(), 1, b, c), "patrol_spacing"),
                "a point within reach of the join point is not refused for spacing");
        // Finishing a long route back to its first point is refused; the stored route stays as it was.
        var longRoute = new io.github.linusx1402.garrison.model.PatrolRoute(route.id(), "R", List.of(a, b, c));
        data.putTerritory(t.withRoutes(List.of(longRoute)));
        expect(helper, refusedWith(io.github.linusx1402.garrison.command.TerritoryService.finishRoute(owner, t.id(), route.id(), 0, a), "patrol_spacing"),
                "finish back to a point too far away");
        expect(helper, !refusedWith(io.github.linusx1402.garrison.command.TerritoryService.finishRoute(owner, t.id(), route.id(), 1, b), "patrol_spacing"),
                "finish back to a point within reach");
        helper.succeed();
    }

    private static void renameLiteral(GameTestHelper helper) {
        ServerPlayer ranked = player(helper, true);
        Guard guard = guard(helper, commandedBy(ranked));
        expect(helper, GuardOrders.rename(ranked, guard, "  Bob  ").success() && guard.getCustomName().getString().equals("Bob"), "trims");
        String tricky = "{\"text\":\"x\"}[@a]";
        expect(helper, GuardOrders.rename(ranked, guard, tricky).success() && guard.getCustomName().getString().equals(tricky), "literal text");
        expect(helper, GuardOrders.rename(ranked, guard, "x".repeat(32)).success(), "32 characters allowed");
        expectDenied(helper, GuardOrders.rename(ranked, guard, "x".repeat(33)), "33 characters");
        expectDenied(helper, GuardOrders.rename(ranked, guard, "a\nb"), "control character");
        expect(helper, guard.getCustomName().getString().equals("x".repeat(32)), "refused rename keeps the old name");
        helper.succeed();
    }

    private static void releaseClears(GameTestHelper helper) {
        ServerPlayer ranked = player(helper, true);
        Guard guard = guard(helper, commandedBy(ranked).withRole(GuardRole.POST).withTerritoryId(Optional.of(UUID.randomUUID()))
                .withPostId(Optional.of(UUID.randomUUID())).withLeader(Optional.of(ranked.getUUID())));
        guard.setFollowing(true);
        guard.setPatrolling(true);
        expect(helper, GuardOrders.release(ranked, guard).success(), "ranked commander releases");
        expect(helper, duty(guard).equals(GuardDuty.UNASSIGNED) && !guard.isFollowing() && !guard.isPatrolling(), "release resets everything");
        helper.succeed();
    }

    private static void operatorNoBypass(GameTestHelper helper) {
        // Operators are ordinary players for orders: no rank means no authority over another player's guard.
        ServerPlayer op = player(helper, false);
        var list = helper.getLevel().getServer().getPlayerList();
        // Not PlayerList.op: the test server's default operator level is the lowest one.
        list.getOps().add(new ServerOpListEntry(op.nameAndId(), LevelBasedPermissionSet.OWNER, false));
        boolean control = op.permissions().hasPermission(Permissions.COMMANDS_OWNER);
        ServerPlayer boss = player(helper, true);
        Guard guard = guard(helper, commandedBy(boss));
        boolean simple = Authority.mayCommand(op, guard, CommandKind.SIMPLE);
        boolean full = Authority.mayCommand(op, guard, CommandKind.FULL);
        GuardOrders.Result release = GuardOrders.release(op, guard);
        list.deop(op.nameAndId());
        expect(helper, control, "control: the player has the highest operator level");
        expect(helper, !simple && !full, "operator without rank has no authority");
        expectDenied(helper, release, "operator release through orders");
        helper.succeed();
    }

    // ---- mixins ---------------------------------------------------------------------------------------------

    private static void getOwnerMixin(GameTestHelper helper) {
        ServerPlayer leader = player(helper, false);
        ServerPlayer opener = player(helper, false);
        Guard guard = guard(helper, commandedBy(leader).withLeader(Optional.of(leader.getUUID())));
        expect(helper, guard.getOwner() == null, "not following: base result (no owner id set)");
        guard.setFollowing(true);
        expect(helper, guard.getOwner() == leader, "following: the leader is the owner, no Hero needed");
        guard.setOwnerId(opener.getUUID()); // what the base mod does when the inventory is opened
        expect(helper, guard.getOwner() == leader, "opening the inventory does not redirect the guard");
        guard.setData(ModAttachments.GUARD_DUTY, duty(guard).withLeader(Optional.empty()));
        expect(helper, guard.getOwner() != leader, "no leader: base result");
        helper.succeed();
    }

    private static void convertMixin(GameTestHelper helper) {
        ServerPlayer recruiter = player(helper, false);
        Villager villager = helper.spawn(EntityTypes.VILLAGER, new BlockPos(2, 1, 2));
        try {
            Method convert = HandlerEvents.class.getDeclaredMethod("convertVillager", LivingEntity.class, Player.class);
            convert.setAccessible(true);
            convert.invoke(null, villager, recruiter);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("could not call convertVillager", e);
        }
        var guards = helper.getLevel().getEntitiesOfClass(Guard.class, helper.getBounds().inflate(8));
        boolean found = guards.stream().anyMatch(g -> duty(g).commander().equals(Optional.of(recruiter.getUUID())));
        expect(helper, found, "converted guard has the converting player as commander");
        helper.succeed();
    }

    /** The base mod's convert tag lists the weapons that turn a villager into a guard; ours adds the spears. */
    private static void convertWithSpear(GameTestHelper helper) {
        ItemStack spear = new ItemStack(Items.IRON_SPEAR);
        expect(helper, spear.is(GuardVillagerTags.GUARD_CONVERT), "a spear is a convert item");
        ServerPlayer recruiter = player(helper, false);
        recruiter.setItemInHand(InteractionHand.MAIN_HAND, spear);
        Villager villager = helper.spawn(EntityTypes.VILLAGER, new BlockPos(2, 1, 2));
        try {
            Method convert = HandlerEvents.class.getDeclaredMethod("convertVillager", LivingEntity.class, Player.class);
            convert.setAccessible(true);
            convert.invoke(null, villager, recruiter);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("could not call convertVillager", e);
        }
        var guards = helper.getLevel().getEntitiesOfClass(Guard.class, helper.getBounds().inflate(8));
        boolean armed = guards.stream().anyMatch(g -> g.getMainHandItem().is(Items.IRON_SPEAR));
        expect(helper, armed, "the converted guard holds the spear");
        helper.succeed();
    }

    private static void followPacket(GameTestHelper helper) {
        ServerPlayer owner = player(helper, false);
        Guard guard = guard(helper, commandedBy(owner));
        open(owner, guard);
        GuardFollowPacket.handle(new GuardFollowPacket(guard.getId()), context(owner));
        expect(helper, guard.isFollowing() && duty(guard).leader().equals(Optional.of(owner.getUUID())),
                "own recruit follows through the button without Hero of the Village");
        expect(helper, guard.getOwner() == owner, "and the base follow goal sees the owner");
        GuardFollowPacket.handle(new GuardFollowPacket(guard.getId()), context(owner));
        expect(helper, !guard.isFollowing() && duty(guard).leader().isEmpty(), "second press stops following");

        // Someone else with the inventory open: refused, nothing changes.
        ServerPlayer stranger = player(helper, false);
        open(stranger, guard);
        GuardFollowPacket.handle(new GuardFollowPacket(guard.getId()), context(stranger));
        expect(helper, !guard.isFollowing() && duty(guard).leader().isEmpty() && guard.getOwnerId() == null,
                "stranger cannot make another player's guard follow");

        // Unclaimed guard, Hero of the Village: base behaviour, leader stays empty.
        Guard free = guard(helper);
        ServerPlayer hero = player(helper, false);
        hero.addEffect(new MobEffectInstance(MobEffects.HERO_OF_THE_VILLAGE, 600));
        open(hero, free);
        GuardFollowPacket.handle(new GuardFollowPacket(free.getId()), context(hero));
        expect(helper, free.isFollowing() && duty(free).leader().isEmpty() && duty(free).commander().isEmpty(),
                "Hero calls an unclaimed guard through the base path");
        // Without Hero the same kind of guard stays put.
        Guard free2 = guard(helper);
        ServerPlayer plain = player(helper, false);
        open(plain, free2);
        GuardFollowPacket.handle(new GuardFollowPacket(free2.getId()), context(plain));
        expect(helper, !free2.isFollowing(), "no Hero, no rank: unclaimed guard does not follow");
        helper.succeed();
    }

    private static void followPacketForged(GameTestHelper helper) {
        ServerPlayer owner = player(helper, false);
        Guard guard = guard(helper, commandedBy(owner));
        GuardDuty before = duty(guard);
        ServerPlayer forger = player(helper, true);
        // No menu open at all, then the menu of a different guard.
        GuardFollowPacket.handle(new GuardFollowPacket(guard.getId()), context(forger));
        Guard other = guard(helper);
        open(forger, other);
        GuardFollowPacket.handle(new GuardFollowPacket(guard.getId()), context(forger));
        expect(helper, !guard.isFollowing() && duty(guard).equals(before) && guard.getOwnerId() == null,
                "forged follow packet changes nothing");
        // Even the real commander is refused without the inventory open.
        GuardFollowPacket.handle(new GuardFollowPacket(guard.getId()), context(owner));
        expect(helper, !guard.isFollowing(), "commander without open inventory is refused too");
        // A Hero without the menu on an unclaimed guard: refused as well.
        Guard free = guard(helper);
        ServerPlayer hero = player(helper, false);
        hero.addEffect(new MobEffectInstance(MobEffects.HERO_OF_THE_VILLAGE, 600));
        GuardFollowPacket.handle(new GuardFollowPacket(free.getId()), context(hero));
        expect(helper, !free.isFollowing(), "forged packet by a Hero changes nothing");
        // An unknown entity id must not throw.
        GuardFollowPacket.handle(new GuardFollowPacket(-12345), context(forger));
        helper.succeed();
    }

    private static void patrolPacket(GameTestHelper helper) {
        ServerPlayer owner = player(helper, false);
        Guard guard = guard(helper, commandedBy(owner));
        open(owner, guard);
        GuardSetPatrolPosPacket.handle(new GuardSetPatrolPosPacket(guard.getId(), true), context(owner));
        expect(helper, duty(guard).role() == GuardRole.STAY && !guard.isPatrolling()
                && duty(guard).home().get().pos().equals(owner.blockPosition()), "press becomes stay at the player's position");
        GuardSetPatrolPosPacket.handle(new GuardSetPatrolPosPacket(guard.getId(), false), context(owner));
        expect(helper, duty(guard).role() == GuardRole.HOME && !guard.isPatrolling(), "release becomes set home");

        // Someone else with the menu open on a commanded guard: refused.
        ServerPlayer stranger = player(helper, false);
        open(stranger, guard);
        GuardDuty before = duty(guard);
        GuardSetPatrolPosPacket.handle(new GuardSetPatrolPosPacket(guard.getId(), true), context(stranger));
        expect(helper, duty(guard).equals(before) && !guard.isPatrolling(), "stranger cannot patrol-order a commanded guard");

        // Unclaimed and unassigned: the base behaviour runs.
        Guard free = guard(helper);
        open(stranger, free);
        GuardSetPatrolPosPacket.handle(new GuardSetPatrolPosPacket(free.getId(), true), context(stranger));
        expect(helper, free.isPatrolling(), "unclaimed unassigned guard keeps the base patrol behaviour");
        helper.succeed();
    }

    private static void patrolPacketForged(GameTestHelper helper) {
        ServerPlayer owner = player(helper, false);
        Guard guard = guard(helper, commandedBy(owner));
        Guard free = guard(helper);
        ServerPlayer forger = player(helper, true);
        GuardDuty before = duty(guard);
        GuardSetPatrolPosPacket.handle(new GuardSetPatrolPosPacket(guard.getId(), true), context(forger));
        GuardSetPatrolPosPacket.handle(new GuardSetPatrolPosPacket(free.getId(), true), context(forger));
        open(forger, free); // the menu of a different guard
        GuardSetPatrolPosPacket.handle(new GuardSetPatrolPosPacket(guard.getId(), true), context(forger));
        expect(helper, duty(guard).equals(before) && !guard.isPatrolling() && !free.isPatrolling(),
                "forged patrol packets change nothing");
        GuardSetPatrolPosPacket.handle(new GuardSetPatrolPosPacket(-777, true), context(forger));
        helper.succeed();
    }

    private static void ring(GameTestHelper helper, ServerPlayer player, BlockPos bell) {
        BlockPos abs = helper.absolutePos(bell);
        player.setPos(abs.getX() + 0.5, abs.getY() + 1, abs.getZ() + 0.5);
        if (helper.getLevel().getBlockEntity(abs) instanceof BellBlockEntity entity) entity.shaking = false;
        HandlerEvents.onEntityInteract(new PlayerInteractEvent.RightClickBlock(player, InteractionHand.MAIN_HAND, abs,
                new BlockHitResult(Vec3.atCenterOf(abs), Direction.UP, abs, false)));
    }

    private static void bellStranger(GameTestHelper helper) {
        BlockPos bell = new BlockPos(3, 1, 3);
        helper.setBlock(bell, Blocks.BELL);
        ServerPlayer owner = player(helper, false);
        Guard theirs = guard(helper, commandedBy(owner));
        ServerPlayer stranger = player(helper, true);
        stranger.addEffect(new MobEffectInstance(MobEffects.HERO_OF_THE_VILLAGE, 600));
        GuardDuty before = duty(theirs);
        ring(helper, stranger, bell);
        expect(helper, !theirs.isFollowing() && duty(theirs).equals(before),
                "a stranger (even ranked, with Hero) leaves another player's guards alone");
        helper.succeed();
    }

    /** The bell never changes a guard's following: a follower stays a follower, the others do not start, for every kind of player. */
    private static void bellChangesNoFollow(GameTestHelper helper) {
        BlockPos bell = new BlockPos(3, 1, 3);
        helper.setBlock(bell, Blocks.BELL);
        ServerPlayer owner = player(helper, false);
        Guard follower = guard(helper, commandedBy(owner));
        Guard idle = guard(helper, commandedBy(owner));
        GuardOrders.follow(owner, follower);
        expect(helper, follower.isFollowing() && duty(follower).leader().equals(Optional.of(owner.getUUID())), "set-up: one follows the owner");
        GuardDuty before = duty(follower);
        ring(helper, owner, bell);
        expect(helper, follower.isFollowing() && duty(follower).equals(before), "the recruiter's bell does not stop a follower");
        expect(helper, !idle.isFollowing() && duty(idle).leader().isEmpty(), "and does not start the other guard");
        ring(helper, owner, bell);
        expect(helper, follower.isFollowing() && !idle.isFollowing(), "a second ring changes nothing either");

        Guard free = guard(helper);
        ServerPlayer hero = player(helper, false);
        hero.addEffect(new MobEffectInstance(MobEffects.HERO_OF_THE_VILLAGE, 600));
        ring(helper, hero, bell);
        expect(helper, !free.isFollowing() && duty(free).leader().isEmpty(), "a Hero does not call an unclaimed guard any more");
        helper.succeed();
    }

    // ---- command --------------------------------------------------------------------------------------------

    private static void releaseCommand(GameTestHelper helper) {
        ServerPlayer boss = player(helper, true);
        Guard guard = guard(helper, commandedBy(boss).withRole(GuardRole.STAY));
        var server = helper.getLevel().getServer();
        String command = "garrison release " + guard.getStringUUID();
        server.getCommands().performPrefixedCommand(
                server.createCommandSourceStack().withPermission(LevelBasedPermissionSet.ALL).withSuppressedOutput(), command);
        expect(helper, duty(guard).role() == GuardRole.STAY && duty(guard).commander().isPresent(),
                "a source without operator rights cannot release");
        server.getCommands().performPrefixedCommand(
                server.createCommandSourceStack().withPermission(LevelBasedPermissionSet.GAMEMASTER).withSuppressedOutput(), command);
        expect(helper, duty(guard).equals(GuardDuty.UNASSIGNED), "operator release leaves the guard unassigned and unclaimed");
        helper.succeed();
    }
}

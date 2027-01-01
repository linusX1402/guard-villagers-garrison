package io.github.linusx1402.garrison.gametest;

import com.mojang.authlib.GameProfile;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.ai.DutyState;
import io.github.linusx1402.garrison.block.GarrisonBoardBlock;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.CircleArea;
import io.github.linusx1402.garrison.model.SettlementAccess;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.RectArea;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.model.Territory;
import io.github.linusx1402.garrison.network.ActionResultPayload;
import io.github.linusx1402.garrison.network.OrdersAction;
import io.github.linusx1402.garrison.network.OrdersActionPayload;
import io.github.linusx1402.garrison.network.BoardAction;
import io.github.linusx1402.garrison.network.BoardActionPayload;
import io.github.linusx1402.garrison.network.GarrisonNetwork;
import io.github.linusx1402.garrison.network.GuardAction;
import io.github.linusx1402.garrison.network.GuardActionPayload;
import io.github.linusx1402.garrison.network.ServerHandlers;
import io.github.linusx1402.garrison.registry.ModAttachments;
import io.github.linusx1402.garrison.registry.ModBlocks;
import io.github.linusx1402.garrison.registry.ModItems;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.village.ReputationEventType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.GuardEntityType;
import tallestegg.guardvillagers.common.entities.Guard;

/** S12: one player's way from recruiting a villager to running a territory, through the same entry points a client uses. */
// Dedicated-server dist only: the integrated server of runClient would otherwise sync these tests to the client and fail the join.
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class ReleaseGameTests {
    private ReleaseGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        Identifier id = Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "release_whole_story");
        event.registerTest(id, new GarrisonGameTests.LambdaTest(
                new TestData<>(event.registerEnvironment(id), Identifier.withDefaultNamespace("empty"), 40_000, 1, true),
                helper -> new Story(helper).start()));
    }

    private static final class Story {
        /** Far enough from the centre to unload on its own, near enough for a post. */
        private static final int REMOTE = 176;

        private final GameTestHelper helper;
        private final ServerLevel level;
        private final BlockPos centre;
        private final List<Entity> spawned = new ArrayList<>();
        private final List<ActionResultPayload> heroResults = new ArrayList<>();
        private final List<ActionResultPayload> rivalResults = new ArrayList<>();
        private ServerPlayer hero;
        private ServerPlayer rival;
        private Settlement settlement;
        private UUID territory;
        private Villager trader;
        private Guard areaGuard;
        private Guard postGuard;
        private Guard patrolGuard;
        private UUID remoteGuard;
        private Mob husk;
        private final List<Integer> visits = new ArrayList<>();

        Story(GameTestHelper helper) {
            this.helper = helper;
            this.level = helper.getLevel();
            BlockPos corner = helper.absolutePos(BlockPos.ZERO).offset(0, 0, -50_000);
            force(corner, 5, true);
            force(corner.offset(REMOTE, 0, 0), 2, true);
            this.centre = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, corner);
        }

        private void force(BlockPos around, int chunks, boolean forced) {
            for (int x = -chunks; x <= chunks; x++) {
                for (int z = -chunks; z <= chunks; z++) level.setChunkForced((around.getX() >> 4) + x, (around.getZ() >> 4) + z, forced);
            }
        }

        private boolean ready() {
            for (int[] p : new int[][]{{0, 0}, {64, 0}, {-64, 0}, {0, 64}, {0, -64}, {REMOTE, 0}}) {
                if (!level.isPositionEntityTicking(at(p[0], p[1]))) return false;
            }
            return true;
        }

        private BlockPos at(int x, int z) {
            return centre.offset(x, 0, z);
        }

        private void check(boolean condition, String message) {
            helper.assertTrue(condition, message);
        }

        private GarrisonData data() {
            return GarrisonData.get(level.getServer());
        }

        private static GuardDuty duty(Guard guard) {
            return guard.getData(ModAttachments.GUARD_DUTY);
        }

        private static double flat(Entity entity, BlockPos pos) {
            return Math.hypot(entity.getBlockX() - pos.getX(), entity.getBlockZ() - pos.getZ());
        }

        /** The framework's in-level mock is always creative, and creative players earn nothing. */
        private ServerPlayer survivalPlayer(String name, BlockPos pos, List<ActionResultPayload> results) {
            CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.randomUUID(), name), false);
            ServerPlayer player = new ServerPlayer(level.getServer(), level, cookie.gameProfile(), cookie.clientInformation()) {
                @Override
                public GameType gameMode() {
                    return GameType.SURVIVAL;
                }
            };
            Connection connection = new Connection(PacketFlow.SERVERBOUND);
            new EmbeddedChannel(connection);
            level.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
            player.getAbilities().instabuild = false;
            player.getAbilities().invulnerable = true;
            player.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
            GarrisonNetwork.intercept(player.getUUID(), p -> {
                if (p instanceof ActionResultPayload r) results.add(r);
            });
            return player;
        }

        private <T extends Mob> T spawn(EntityType<T> type, BlockPos pos) {
            T mob = type.create(level, EntitySpawnReason.COMMAND);
            mob.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
            mob.setPersistenceRequired();
            level.addFreshEntity(mob);
            spawned.add(mob);
            return mob;
        }

        // ---- what the client sends ------------------------------------------------------------------------------

        private boolean last(List<ActionResultPayload> results) {
            check(!results.isEmpty(), "the server answered");
            return results.getLast().success();
        }

        private boolean board(ServerPlayer player, BoardAction action) {
            ServerHandlers.onBoardAction(player, new BoardActionPayload(centre, action));
            return last(player == hero ? heroResults : rivalResults);
        }

        private boolean orders(ServerPlayer player, OrdersAction action) {
            ServerHandlers.onOrdersAction(player, new OrdersActionPayload(territory, action));
            return last(player == hero ? heroResults : rivalResults);
        }

        private boolean order(ServerPlayer player, Guard guard, boolean atBoard, GuardAction action) {
            ServerHandlers.onGuardAction(player, new GuardActionPayload(guard.getId(), atBoard ? Optional.of(centre) : Optional.empty(), action));
            return last(player == hero ? heroResults : rivalResults);
        }

        private GuardAction assign(GuardRole role, int post) {
            Territory t = data().territory(territory).orElseThrow();
            return new GuardAction.Assign(territory, role, post < 0 ? Optional.empty() : Optional.of(t.posts().get(post).id()), Optional.empty());
        }

        // ---- the story ------------------------------------------------------------------------------------------

        void start() {
            helper.startSequence()
                    .thenWaitUntil(() -> check(TickingArea.loaded(ready()), "chunks tick"))
                    .thenExecute(this::recruit)
                    .thenExecute(() -> {
                        check(order(hero, areaGuard, false, new GuardAction.Follow()), "the recruit follows without the rank");
                        hero.setPos(at(24, 0).getX() + 0.5, centre.getY(), at(24, 0).getZ() + 0.5);
                    })
                    .thenWaitUntil(() -> check(flat(areaGuard, at(24, 0)) <= 6, "the recruit walks after its leader"))
                    .thenExecute(() -> {
                        check(order(hero, areaGuard, false, new GuardAction.SetHome()), "set home without the rank");
                        check(duty(areaGuard).role() == GuardRole.HOME && areaGuard.isFollowing()
                                && duty(areaGuard).home().orElseThrow().pos().equals(areaGuard.blockPosition()), "its home is here: " + duty(areaGuard));
                        check(order(hero, areaGuard, false, new GuardAction.StopFollowing()), "and it stays there");
                        hero.setPos(at(2, 0).getX() + 0.5, centre.getY(), at(2, 0).getZ() + 0.5);
                        check(!board(hero, new BoardAction.ConfirmRank()) && !board(hero, new BoardAction.CreateTerritory("Early")), "nothing to confirm yet");
                        // Raids pay only through RaidWinMixin -> onRaidWin. Omen III pays 40 + 2 * 15 = 70, so the trade and the
                        // defence below reach the threshold of 100 in a few repeats despite their decay.
                        net.minecraft.world.entity.raid.Raid won = new net.minecraft.world.entity.raid.Raid(centre, net.minecraft.world.Difficulty.NORMAL);
                        won.setRaidOmenLevel(3);
                        io.github.linusx1402.garrison.reputation.ReputationEvents.onRaidWin(hero, won);
                        check(data().standing(hero.getUUID()).raidWon() && !board(hero, new BoardAction.ConfirmRank()), "one raid is service, but not enough reputation");
                    })
                    .thenWaitUntil(() -> {
                        tradeAndDefend();
                        check(data().standing(hero.getUUID()).reputation() >= 100, "reputation so far " + data().standing(hero.getUUID()).reputation());
                    })
                    .thenExecute(() -> {
                        check(board(hero, new BoardAction.ConfirmRank()) && data().standing(hero.getUUID()).commander(), "rank confirmed at the board");
                        drawTerritory();
                    })
                    .thenIdle(60)
                    .thenExecute(this::twoPlayers)
                    .thenIdle(60)
                    .thenExecute(this::assignGuards)
                    .thenWaitUntil(() -> {
                        BlockPos a = areaGuard.blockPosition();
                        Territory t = data().territory(territory).orElseThrow();
                        check(t.distance(a.getX(), a.getY(), a.getZ()) == 0, "the area guard is in its area");
                        check(postGuard.blockPosition().equals(at(-20, 10)), "the post guard is at its post");
                        check(visits.size() >= 4, "the patrol is under way: " + visits);
                        Entity far = level.getEntity(remoteGuard);
                        check(far != null && far.blockPosition().equals(at(REMOTE, 4)), "the remote guard is at its post");
                    })
                    .thenExecute(() -> {
                        check(visits.subList(0, 4).equals(List.of(0, 1, 2, 0)), "patrol points in order: " + visits);
                        husk = spawn(EntityTypes.HUSK, at(-29, 10));
                        husk.setNoAi(true);
                    })
                    .thenWaitUntil(() -> check(postGuard.getTarget() == husk && flat(postGuard, at(-20, 10)) >= 3, "the post guard chases"))
                    .thenExecute(() -> husk.setPos(at(-40, 10).getX() + 0.5, centre.getY(), at(-40, 10).getZ() + 0.5))
                    .thenWaitUntil(() -> check(postGuard.getTarget() == null && postGuard.blockPosition().equals(at(-20, 10)), "and returns to its post"))
                    .thenExecute(() -> {
                        check(husk.isAlive() && !DutyState.of(postGuard).isReturning(), "it gave up the enemy");
                        husk.discard();
                        force(at(REMOTE, 0), 2, false);
                    })
                    .thenWaitUntil(() -> check(level.getEntity(remoteGuard) == null, "the remote guard unloads"))
                    .thenExecute(() -> {
                        check(board(hero, new BoardAction.DeleteTerritory(territory)), "the owner deletes the territory");
                        for (Guard g : List.of(areaGuard, postGuard, patrolGuard)) {
                            check(duty(g).role() == GuardRole.HOME && duty(g).territoryId().isEmpty() && duty(g).commander().equals(g == areaGuard ? Optional.of(hero.getUUID()) : Optional.empty())
                                    && duty(g).home().equals(Optional.of(GlobalPos.of(level.dimension(), settlement.center()))), "a loaded guard goes home: " + duty(g));
                        }
                        check(level.getEntity(remoteGuard) == null, "the remote guard is still unloaded");
                        force(at(REMOTE, 0), 2, true);
                    })
                    .thenWaitUntil(() -> {
                        check(level.getEntity(remoteGuard) instanceof Guard g && g.tickCount > 5, "the remote guard loads again");
                        GuardDuty d = duty((Guard) level.getEntity(remoteGuard));
                        check(d.role() == GuardRole.HOME && d.territoryId().isEmpty() && d.postId().isEmpty()
                                && d.commander().equals(Optional.of(hero.getUUID())), "it is a home guard with its commander: " + d);
                    })
                    .thenExecute(this::finish);
        }

        private void recruit() {
            level.setBlockAndUpdate(centre, ModBlocks.GARRISON_BOARD.get().defaultBlockState());
            settlement = GarrisonBoardBlock.resolveSettlement(level, centre);
            // The story draws shapes from 35 blocks west to 180 east of the desk: 13 chunks cover that for any alignment.
            TestLand.give(data(), settlement, 13);
            hero = survivalPlayer("StoryHero", at(2, 0), heroResults);
            rival = survivalPlayer("StoryRival", at(0, 2), rivalResults);
            trader = spawn(EntityTypes.VILLAGER, at(-3, -3));
            trader.setNoAi(true);

            Villager villager = spawn(EntityTypes.VILLAGER, at(4, 0));
            hero.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
            hero.addEffect(new MobEffectInstance(MobEffects.HERO_OF_THE_VILLAGE, 200));
            hero.setPose(Pose.CROUCHING);
            // M3b-S3: converting needs convertMinReputation; the story's hero has none yet, so the gate is opened for this click.
            double gate = io.github.linusx1402.garrison.GarrisonConfig.CONVERT_MIN_REPUTATION.get();
            io.github.linusx1402.garrison.GarrisonConfig.CONVERT_MIN_REPUTATION.set(0.0);
            try {
                CommonHooks.onInteractEntity(hero, villager, InteractionHand.MAIN_HAND, villager.position());
            } finally {
                io.github.linusx1402.garrison.GarrisonConfig.CONVERT_MIN_REPUTATION.set(gate);
            }
            hero.setPose(Pose.STANDING);
            hero.removeEffect(MobEffects.HERO_OF_THE_VILLAGE);
            List<Guard> recruits = level.getEntitiesOfClass(Guard.class, new AABB(centre).inflate(10));
            check(villager.isRemoved() && recruits.size() == 1, "sneaking with a sword turns the villager into a guard");
            areaGuard = recruits.getFirst();
            spawned.add(areaGuard);
            check(duty(areaGuard).commander().equals(Optional.of(hero.getUUID())), "the recruiter commands it");
        }

        private void tradeAndDefend() {
            level.onReputationEvent(ReputationEventType.TRADE, hero, trader);
            var zombie = EntityTypes.ZOMBIE.create(level, EntitySpawnReason.NATURAL);
            zombie.setPos(at(6, 6).getX(), centre.getY(), at(6, 6).getZ());
            zombie.die(level.damageSources().playerAttack(hero));
        }

        private void drawTerritory() {
            check(board(hero, new BoardAction.CreateTerritory("North Gate")), "create a territory");
            territory = data().territoriesOf(settlement.id()).iterator().next().id();
            hero.getInventory().clearContent();
            hero.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.ORDERS_SCROLL.get()));
            check(board(hero, new BoardAction.SelectTerritory(territory)), "put it on the orders scroll");
            int y = centre.getY();
            check(orders(hero, new OrdersAction.AddArea(RectArea.of(at(10, 0).getX(), y, at(0, 10).getZ(), at(18, 0).getX(), y + 4, at(0, 18).getZ()))), "first area");
            check(orders(hero, new OrdersAction.AddArea(CircleArea.of(at(-30, 0).getX(), at(0, -20).getZ(), 5, y, y + 4))), "second, separate area");
            check(orders(hero, new OrdersAction.AddPost(at(-20, 10), "")), "a post");
            List<BlockPos> route = routePoints();
            check(orders(hero, new OrdersAction.StartRoute("", route.getFirst())), "start the patrol route");
            for (int i = 1; i < route.size(); i++) {
                var r = data().territory(territory).orElseThrow().routes().getFirst();
                check(orders(hero, new OrdersAction.InsertRoutePoint(r.id(), i - 1, route.get(i - 1), route.get(i))), "a patrol point");
            }
            check(!orders(hero, new OrdersAction.AddPost(at(REMOTE, 4), "")), "a post out of reach is refused");
            hero.setPos(at(REMOTE - 10, 0).getX(), y, at(REMOTE - 10, 0).getZ());
            check(orders(hero, new OrdersAction.AddPost(at(REMOTE, 4), "")), "a post at the far end, standing near it");
            hero.setPos(at(2, 0).getX() + 0.5, y, at(2, 0).getZ() + 0.5);
            Territory t = data().territory(territory).orElseThrow();
            check(t.areas().size() == 2 && t.posts().size() == 2 && t.routes().getFirst().points().equals(routePoints()), "everything is stored: " + t);
        }

        private List<BlockPos> routePoints() {
            return List.of(at(0, 20), at(12, 24), at(0, 30));
        }

        /** The rival holds the rank too, so every refusal here is about whose guards and territories they are. */
        private void twoPlayers() {
            data().updateStanding(rival.getUUID(), s -> s.withCommander(true));
            rival.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.ORDERS_SCROLL.get()));
            // M3b-S3: only members are assigned; the hero moves the converted guard into the settlement at the board first.
            check(board(hero, new BoardAction.MoveIn(areaGuard.getId())), "the converted guard moves into the settlement");
            areaGuard.setPos(at(3, 3).getX() + 0.5, centre.getY(), at(3, 3).getZ() + 0.5);
            data().setAccess(settlement.id(), SettlementAccess.NONE.withOwner(java.util.Optional.of(hero.getUUID())));
            check(rivalMay() == 0, "a stranger changes nothing, " + rivalMay());
            check(board(hero, new BoardAction.AddTrust("storyrival")), "trust by name");
            data().setAccess(settlement.id(), data().access(settlement.id()).withWhitelisted(rival.getUUID()));
            check(rivalMay() == 4, "a trusted, whitelisted commander may do all of it, " + rivalMay());
            check(board(hero, new BoardAction.RemoveTrust(rival.getUUID())), "take the trust away");
            data().setAccess(settlement.id(), data().access(settlement.id()).without(rival.getUUID()));
            check(rivalMay() == 0, "and is a stranger again, " + rivalMay());
            check(!board(rival, new BoardAction.DeleteTerritory(territory)) && data().territory(territory).isPresent(), "the territory survives");
        }

        private int rivalMay() {
            int allowed = 0;
            if (order(rival, areaGuard, false, new GuardAction.Stay())) allowed++;
            // Without the board: the Guard Orders path (the guard is near the rival). Since M3b-S3 the hero's recruit is an owned
            // member of the settlement (moved in), so a trusted commander may assign it to the settlement's territory.
            if (order(rival, areaGuard, false, assign(GuardRole.AREA, -1))) allowed++;
            if (board(rival, new BoardAction.RenameTerritory(territory, "North Gate"))) allowed++;
            if (orders(rival, new OrdersAction.RemoveArea(UUID.randomUUID())) || rivalResults.getLast().message().getString().contains("area")) allowed++;
            return allowed;
        }

        private void assignGuards() {
            postGuard = spawn(GuardEntityType.GUARD.get(), at(-5, 5));
            patrolGuard = spawn(GuardEntityType.GUARD.get(), at(5, 5));
            // Village guards of this settlement (M3a-S3: the board lists members, not guards that merely stand there). Since
            // M3b-S1 the commander orders them without claiming them: they stay unowned village guards.
            for (Guard g : List.of(postGuard, patrolGuard)) {
                g.setData(ModAttachments.GUARD_DUTY, GuardDuty.UNASSIGNED.withMembership(io.github.linusx1402.garrison.model.Membership.NONE.joined(settlement.id(), 1L)));
            }
            Guard remote = spawn(GuardEntityType.GUARD.get(), at(REMOTE, 0));
            remoteGuard = remote.getUUID();
            check(order(hero, areaGuard, true, assign(GuardRole.AREA, -1)), "area guard");
            check(order(hero, postGuard, true, assign(GuardRole.POST, 0)), "post guard");
            check(order(hero, patrolGuard, true, assign(GuardRole.PATROL, -1)), "patrol guard");
            check(!order(hero, remote, true, assign(GuardRole.POST, 1)), "a guard outside the settlement is not on this board");
            remote.setData(ModAttachments.GUARD_DUTY, GuardDuty.UNASSIGNED.withRole(GuardRole.POST).withCommander(Optional.of(hero.getUUID()))
                    .withTerritoryId(Optional.of(territory)).withPostId(Optional.of(data().territory(territory).orElseThrow().posts().get(1).id())));
            helper.onEachTick(() -> {
                for (int i = 0; i < 3; i++) {
                    if (flat(patrolGuard, routePoints().get(i)) <= 1.5 && (visits.isEmpty() || visits.getLast() != i)) visits.add(i);
                }
            });
        }

        private void finish() {
            level.getEntity(remoteGuard).discard();
            spawned.forEach(Entity::discard);
            for (ServerPlayer p : List.of(hero, rival)) {
                level.getServer().getPlayerList().remove(p);
            }
            force(centre, 5, false);
            force(at(REMOTE, 0), 2, false);
            helper.succeed();
        }
    }
}

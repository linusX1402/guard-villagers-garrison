package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.rules.SpearFootwork;
import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.network.SnapshotFactory;
import net.minecraft.nbt.CompoundTag;
import io.github.linusx1402.garrison.ai.DutyGoal;
import io.github.linusx1402.garrison.ai.DutyState;
import io.github.linusx1402.garrison.ai.DutyZone;
import io.github.linusx1402.garrison.ai.GuardNavigation;
import io.github.linusx1402.garrison.ai.GuardSpearGoal;
import io.github.linusx1402.garrison.ai.LeashGoal;
import com.mojang.logging.LogUtils;
import io.github.linusx1402.garrison.command.TerritoryService;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.*;
import io.github.linusx1402.garrison.registry.ModAttachments;
import io.github.linusx1402.garrison.settlement.SettlementDetector;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.PoiTypeTags;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import tallestegg.guardvillagers.GuardEntityType;
import tallestegg.guardvillagers.common.entities.Guard;

/** S04: village detection, duty movement and the chase limit. */
// Dedicated-server dist only: the integrated server of runClient would otherwise sync these tests to the client and fail the join.
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class DutyGameTests {
    private DutyGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        GameTestArena.register(event, "duty_home_returns", 1500, DutyGameTests::homeReturns);
        GameTestArena.register(event, "duty_home_does_not_drift", 2500, DutyGameTests::homeDoesNotDrift);
        GameTestArena.register(event, "duty_post_holds", 800, DutyGameTests::postHolds);
        GameTestArena.register(event, "duty_stroll_avoids_water", 1200, DutyGameTests::strollAvoidsWater);
        GameTestArena.register(event, "duty_stroll_leaves_lake", 300, DutyGameTests::strollLeavesLake);
        GameTestArena.register(event, "duty_patrol_crosses_ditch", 1500, DutyGameTests::patrolCrossesDitch);
        GameTestArena.register(event, "duty_patrol_in_order", 2500, DutyGameTests::patrolInOrder);
        GameTestArena.register(event, "duty_patrol_join_back", 3000, DutyGameTests::patrolJoinBack);
        GameTestArena.register(event, "duty_patrol_assigned_route", 2500, DutyGameTests::patrolAssignedRoute);
        GameTestArena.register(event, "duty_area_stays_inside", 1500, DutyGameTests::areaStaysInside);
        GameTestArena.register(event, "duty_two_areas", 8000, DutyGameTests::movesBetweenAreas);
        GameTestArena.register(event, "duty_post_fights_on_way_back", 500, a -> fightsOnWayBack(a, true));
        GameTestArena.register(event, "duty_stay_fights_on_way_back", 500, a -> fightsOnWayBack(a, false));
        GameTestArena.register(event, "duty_leash_drops_target", 1200, DutyGameTests::leashDropsTarget);
        GameTestArena.register(event, "duty_out_of_reach_not_targeted", 400, DutyGameTests::outOfReachNotTargeted);
        GameTestArena.register(event, "duty_base_patrol_suspends", 300, DutyGameTests::basePatrolSuspends);
        GameTestArena.register(event, "duty_goals_added_once", 40, DutyGameTests::goalsAddedOnce);
        GameTestArena.register(event, "duty_ladder_up", 1200, DutyGameTests::ladderUp);
        GameTestArena.register(event, "duty_ladder_down", 1200, DutyGameTests::ladderDown);
        GameTestArena.register(event, "duty_loft_ladder_down_post", 1500, a -> loftDown(a, GuardRole.POST, 3));
        GameTestArena.register(event, "duty_loft_ladder_down_post_high", 1500, a -> loftDown(a, GuardRole.POST, 4));
        GameTestArena.register(event, "duty_loft_ladder_down_patrol", 1500, a -> loftDown(a, GuardRole.PATROL, 3));
        GameTestArena.register(event, "duty_loft_ladder_down_area", 1500, a -> loftDown(a, GuardRole.AREA, 3));
        GameTestArena.register(event, "duty_door_swap", 1500, DutyGameTests::doorSwap);
        GameTestArena.register(event, "duty_stuck_patrol_moves_on", 1000, DutyGameTests::stuckPatrolMovesOn);
        GameTestArena.register(event, "duty_spear_charges_repeatedly", 800, DutyGameTests::spearChargesRepeatedly);
        GameTestArena.register(event, "duty_spear_keeps_distance", 500, DutyGameTests::spearKeepsDistance);
        GameTestArena.register(event, "duty_spear_cornered_still_hits", 400, DutyGameTests::spearCorneredStillHits);
        GameTestArena.register(event, "duty_spear_backs_off_from_chaser", 700, DutyGameTests::spearBacksOffFromChaser);
        GameTestArena.register(event, "duty_spear_no_backing_off_ledge", 400, DutyGameTests::spearDoesNotBackOffLedge);
        GameTestArena.register(event, "duty_spear_aims_at_body", 200, DutyGameTests::spearAimsAtBody);
        GameTestArena.register(event, "duty_spear_jabs_vindicator", 800, DutyGameTests::spearJabsVindicator);
        GameTestArena.register(event, "duty_spear_jab_aims_at_body", 200, DutyGameTests::spearJabAimsAtBody);
        GameTestArena.register(event, "duty_unstuck_hop_around_wall", 600, DutyGameTests::unstuckAroundWall);
        GameTestArena.register(event, "duty_unstuck_detour_resumes", 800, DutyGameTests::unstuckDetourResumes);
        GameTestArena.register(event, "duty_dangling_ids_repaired", 100, DutyGameTests::danglingIdsRepaired);
        GameTestArena.register(event, "duty_offline_leader_holds", 600, DutyGameTests::offlineLeaderHolds);
        GameTestArena.register(event, "duty_present_leader_suspends", 300, DutyGameTests::presentLeaderSuspends);
        GameTestArena.register(event, "duty_far_dismissed_assigned_waits", 400, DutyGameTests::farDismissedAssignedWaits);
        GameTestArena.register(event, "duty_far_return_survives_reload", 1500, DutyGameTests::farReturnSurvivesReload);
        GameTestArena.register(event, "duty_deleted_while_unloaded", 600, DutyGameTests::deletedWhileUnloaded);
        GameTestArena.register(event, "duty_fifty_idle_guards", 1200, DutyGameTests::fiftyIdleGuards);
        GameTestArena.register(event, "duty_unreachable_post_becomes_stuck", 5000, DutyGameTests::unreachablePostBecomesStuck);
        GameTestArena.register(event, "duty_given_up_trip_counts_towards_stuck", 2000, DutyGameTests::givenUpTripCounts);
        GameTestArena.register(event, "duty_stuck_guard_defends_fully", 4000, DutyGameTests::stuckGuardDefendsFully);
        GameTestArena.register(event, "duty_stuck_retries_and_recovers", 4000, DutyGameTests::stuckRetriesAndRecovers);
        GameTestArena.register(event, "duty_blocked_post_marked", 3000, DutyGameTests::blockedPostMarked);
        GameTestArena.register(event, "duty_stuck_state_saved", 4000, DutyGameTests::stuckStateSaved);
        GameTestArena.register(event, "duty_lead_drop_far_settles", 400, DutyGameTests::leadDropFarSettles);
        GameTestArena.register(event, "duty_lead_drop_near_returns", 900, DutyGameTests::leadDropNearReturns);
        GameTestArena.register(event, "duty_boat_dismount_checks_distance", 400, DutyGameTests::boatDismountChecksDistance);
        GameTestArena.register(event, "duty_passenger_does_not_run_duty", 400, DutyGameTests::passengerDoesNotRunDuty);
        GameTestArena.register(event, "duty_leader_offline_holds_then_returns", 1500, DutyGameTests::leaderOfflineHoldsThenReturns);
        GameTestArena.register(event, "duty_deleted_territory_unloaded_guard_goes_home", 400, DutyGameTests::deletedTerritoryUnloadedGuardGoesHome);
        GameTestArena.register(event, "duty_zone_fallbacks", 40, DutyGameTests::zoneFallbacks);
        GameTestArena.register(event, "duty_crowd_reaches_posts", 800, DutyGameTests::crowdReachesPosts);
        GameTestArena.register(event, "duty_path_search_cost", 40, DutyGameTests::pathSearchCost);
        GameTestArena.register(event, "settlement_bell", 200, DutyGameTests::bellSettlement);
        GameTestArena.register(event, "settlement_dissolved_village_stays_gone", 200, DutyGameTests::dissolvedVillageStaysGone);
        GameTestArena.register(event, "settlement_board_ignores_no_village_cache", 200, DutyGameTests::boardIgnoresNoVillageCache);
        GameTestArena.register(event, "settlement_place_registers_no_village", 200, DutyGameTests::placeDoesNotRegisterVillage);
        GameTestArena.register(event, "settlement_without_bell", 200, DutyGameTests::settlementWithoutBell);
    }

    private static GuardDuty assigned(GuardRole role, Territory t) {
        return GuardDuty.UNASSIGNED.withRole(role).withTerritoryId(Optional.of(t.id()))
                .withPostId(t.posts().stream().findFirst().map(Post::id));
    }

    private static GuardDuty duty(Guard guard) {
        return guard.getData(ModAttachments.GUARD_DUTY);
    }

    private static double flatDistance(Entity entity, BlockPos pos) {
        return Math.hypot(entity.getBlockX() - pos.getX(), entity.getBlockZ() - pos.getZ());
    }

    private static boolean running(Guard guard, Class<? extends Goal> type) {
        return guard.goalSelector.getAvailableGoals().stream().anyMatch(g -> type.isInstance(g.getGoal()) && g.isRunning());
    }

    private static void homeReturns(GameTestArena a) {
        Guard guard = a.guard(a.at(60, 0), a.home(a.centre));
        a.helper.startSequence()
                .thenWaitUntil(() -> a.check(flatDistance(guard, a.centre) <= 32, "guard walks home, at " + flatDistance(guard, a.centre)))
                .thenExecute(a::succeed);
    }

    private static void homeDoesNotDrift(GameTestArena a) {
        Guard guard = a.guard(a.at(25, 0), a.home(a.centre));
        double[] walked = {0};
        BlockPos[] last = {guard.blockPosition()};
        a.helper.startSequence().thenExecuteFor(2000, () -> {
            a.check(flatDistance(guard, a.centre) <= 33, "guard left its home radius");
            walked[0] += flatDistance(guard, last[0]);
            last[0] = guard.blockPosition();
        }).thenExecute(() -> {
            a.check(walked[0] > 10, "home guard strolls, walked " + walked[0]);
            a.succeed();
        });
    }

    private static void postHolds(GameTestArena a) {
        BlockPos post = a.at(14, 5);
        Guard guard = a.guard(a.centre, assigned(GuardRole.POST, a.territory(List.of(), List.of(post), List.of())));
        a.helper.startSequence()
                .thenWaitUntil(() -> a.check(guard.blockPosition().equals(post), "guard reaches its post"))
                .thenExecuteFor(200, () -> a.check(guard.blockPosition().equals(post), "guard holds its post"))
                .thenExecute(a::succeed);
    }

    /**
     * A 3x3 island in a lake 9 blocks wide on every side: every other land spot is at least 8 wet cells away, more than a
     * roaming trip may swim, so a strolling guard must not leave the island.
     */
    private static void strollAvoidsWater(GameTestArena a) {
        for (int x = -9; x <= 9; x++) {
            for (int z = -9; z <= 9; z++) {
                if (Math.abs(x) <= 1 && Math.abs(z) <= 1) continue;
                BlockPos p = a.at(x, z);
                a.level.setBlockAndUpdate(p.below(3), Blocks.STONE.defaultBlockState());
                a.level.setBlockAndUpdate(p.below(2), Blocks.WATER.defaultBlockState());
                a.level.setBlockAndUpdate(p.below(), Blocks.WATER.defaultBlockState());
            }
        }
        Guard guard = a.guard(a.at(0, 0), a.home(a.at(0, 0)));
        boolean[] swam = {false};
        a.helper.onEachTick(() -> {
            if (guard.isInWater()) swam[0] = true;
        });
        a.helper.startSequence().thenExecuteFor(900, () -> {}).thenExecute(() -> {
            a.check(!swam[0], "a strolling guard stays out of the water");
            a.succeed();
        });
    }

    /** A guard in the middle of a small lake swims out to the shore instead of being stranded. */
    private static void strollLeavesLake(GameTestArena a) {
        for (int x = -4; x <= 4; x++) {
            for (int z = -4; z <= 4; z++) {
                if (x * x + z * z > 20) continue;
                BlockPos p = a.at(x, z);
                a.level.setBlockAndUpdate(p.below(2), Blocks.STONE.defaultBlockState());
                a.level.setBlockAndUpdate(p.below(), Blocks.WATER.defaultBlockState());
            }
        }
        Territory t = a.territory(List.of(a.rect(-9, -9, 9, 9)), List.of(), List.of());
        Guard guard = a.guard(a.at(0, 0), assigned(GuardRole.AREA, t));
        a.helper.startSequence()
                .thenWaitUntil(() -> a.check(!guard.isInWater() && flatDistance(guard, a.centre) >= 5, "guard swam out to the shore"))
                .thenExecute(a::succeed);
    }

    /** A patrol point behind a long 1-wide ditch: no land route, so the guard swims and still arrives. */
    private static void patrolCrossesDitch(GameTestArena a) {
        for (int z = -40; z <= 40; z++) {
            BlockPos p = a.at(5, z);
            a.level.setBlockAndUpdate(p.below(2), Blocks.STONE.defaultBlockState());
            a.level.setBlockAndUpdate(p.below(), Blocks.WATER.defaultBlockState());
        }
        List<BlockPos> points = List.of(a.at(10, 0), a.at(10, 1));
        a.guard(a.at(0, 0), assigned(GuardRole.PATROL, a.territory(List.of(), List.of(), points)));
        Guard guard = (Guard) a.spawned.getFirst();
        a.helper.startSequence().thenWaitUntil(() -> a.check(flatDistance(guard, points.get(0)) <= 2.0, "guard reaches the far side")).thenExecute(a::succeed);
    }

    private static void patrolInOrder(GameTestArena a) {
        List<BlockPos> points = List.of(a.at(0, 0), a.at(12, 0), a.at(6, 10));
        a.guard(a.at(-3, 0), assigned(GuardRole.PATROL, a.territory(List.of(), List.of(), points)));
        Guard guard = (Guard) a.spawned.getFirst();
        List<Integer> visits = new ArrayList<>();
        a.helper.onEachTick(() -> {
            for (int i = 0; i < points.size(); i++) {
                if (flatDistance(guard, points.get(i)) <= 1.5 && (visits.isEmpty() || visits.getLast() != i)) visits.add(i);
            }
        });
        a.helper.startSequence().thenWaitUntil(() -> a.check(visits.size() >= 5, "visits so far " + visits)).thenExecute(() -> {
            a.check(visits.subList(0, 5).equals(List.of(0, 1, 2, 0, 1)), "points in order, was " + visits);
            a.succeed();
        });
    }

    private static void patrolJoinBack(GameTestArena a) {
        List<BlockPos> points = List.of(a.at(0, 0), a.at(12, 0), a.at(12, 10), a.at(0, 10));
        Territory t = a.territoryWithRoutes(List.of(new PatrolRoute(UUID.randomUUID(), "Loop", points, Optional.of(1))));
        Guard guard = a.guard(a.at(-3, 0), assigned(GuardRole.PATROL, t));
        List<Integer> visits = new ArrayList<>();
        a.helper.onEachTick(() -> {
            for (int i = 0; i < points.size(); i++) {
                if (flatDistance(guard, points.get(i)) <= 1.5 && (visits.isEmpty() || visits.getLast() != i)) visits.add(i);
            }
        });
        a.helper.startSequence().thenWaitUntil(() -> a.check(visits.size() >= 7, "visits so far " + visits)).thenExecute(() -> {
            a.check(visits.subList(0, 7).equals(List.of(0, 1, 2, 3, 1, 0, 1)), "walks to the end, joins back and retraces, was " + visits);
            a.succeed();
        });
    }

    private static void patrolAssignedRoute(GameTestArena a) {
        List<BlockPos> first = List.of(a.at(0, 0), a.at(12, 0));
        List<BlockPos> second = List.of(a.at(0, 14), a.at(12, 14));
        PatrolRoute routeA = new PatrolRoute(UUID.randomUUID(), "A", first);
        PatrolRoute routeB = new PatrolRoute(UUID.randomUUID(), "B", second);
        Territory t = a.territoryWithRoutes(List.of(routeA, routeB));
        Guard onSecond = a.guard(a.at(-3, 14), assigned(GuardRole.PATROL, t).withRouteId(Optional.of(routeB.id())));
        Guard onFirst = a.guard(a.at(-3, 0), assigned(GuardRole.PATROL, t));
        boolean[] reached = new boolean[2];
        a.helper.onEachTick(() -> {
            for (BlockPos p : first) a.check(flatDistance(onSecond, p) > 4, "the assigned guard stays off the first route");
            for (BlockPos p : second) a.check(flatDistance(onFirst, p) > 4, "the unassigned guard stays off the second route");
            reached[0] |= flatDistance(onSecond, second.get(1)) <= 1.5;
            reached[1] |= flatDistance(onFirst, first.get(1)) <= 1.5;
        });
        a.helper.startSequence().thenWaitUntil(() -> a.check(reached[0] && reached[1], "both guards walk their own route")).thenExecute(a::succeed);
    }

    private static void areaStaysInside(GameTestArena a) {
        Territory t = a.territory(List.of(a.rect(-6, -6, 6, 6)), List.of(), List.of());
        Guard guard = a.guard(a.at(30, 0), assigned(GuardRole.AREA, t));
        a.helper.startSequence()
                .thenWaitUntil(() -> a.check(flatDistance(guard, a.centre) <= 9 && t.distance(guard.getBlockX(), guard.getBlockY(), guard.getBlockZ()) == 0, "guard enters its area"))
                .thenExecuteFor(600, () -> a.check(t.distance(guard.getBlockX(), guard.getBlockY(), guard.getBlockZ()) <= 1.5, "guard stays in its area"))
                .thenExecute(a::succeed);
    }

    private static void movesBetweenAreas(GameTestArena a) {
        Territory t = a.territory(List.of(a.rect(-4, -4, 4, 4), a.rect(20, -4, 28, 4)), List.of(), List.of());
        Guard guard = a.guard(a.centre, assigned(GuardRole.AREA, t));
        a.helper.startSequence()
                .thenWaitUntil(() -> a.check(guard.getBlockX() >= a.centre.getX() + 20, "guard visits the second area"))
                .thenWaitUntil(() -> a.check(guard.getBlockX() <= a.centre.getX() + 4, "guard comes back to the first area"))
                .thenExecute(a::succeed);
    }

    /** A guard that a fight has led off its post takes on an enemy near its way back instead of walking past it. */
    private static void fightsOnWayBack(GameTestArena a, boolean post) {
        spearPlatform(a);
        Territory t = a.territory(List.of(), List.of(a.centre), List.of());
        Guard guard = a.guard(a.at(0, -12), post ? assigned(GuardRole.POST, t) : a.home(a.centre).withRole(GuardRole.STAY));
        guard.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        Mob[] husk = {null};
        boolean[] seen = {false};
        a.helper.startSequence()
                .thenWaitUntil(() -> a.check(DutyState.of(guard).isReturning(), "the guard is on its way back"))
                .thenExecute(() -> husk[0] = a.spawn(EntityTypes.HUSK, a.at(6, -8), h -> h.setNoAi(true)))
                .thenWaitUntil(() -> {
                    seen[0] |= guard.getTarget() == husk[0];
                    a.check(flatDistance(guard, a.centre) > 1.5 || seen[0], "the guard walked past the enemy");
                    a.check(husk[0].isDeadOrDying(), "the guard fights it until it is dead");
                })
                .thenWaitUntil(() -> a.check(guard.blockPosition().equals(a.centre), "and returns to its place"))
                .thenExecute(a::succeed);
    }

    private static void leashDropsTarget(GameTestArena a) {
        Territory t = a.territory(List.of(), List.of(a.centre), List.of());
        Guard guard = a.guard(a.centre, assigned(GuardRole.POST, t));
        Mob husk = a.spawn(EntityTypes.HUSK, a.at(9, 0), h -> h.setNoAi(true));
        double[] farthest = {0};
        a.helper.onEachTick(() -> farthest[0] = Math.max(farthest[0], flatDistance(guard, a.centre)));
        a.helper.startSequence()
                .thenWaitUntil(() -> a.check(guard.getTarget() == husk, "guard targets an enemy within reach"))
                .thenWaitUntil(() -> a.check(flatDistance(guard, a.centre) >= 3, "guard chases"))
                .thenExecute(() -> husk.setPos(a.centre.getX() + 18.5, a.centre.getY(), a.centre.getZ() + 0.5))
                .thenWaitUntil(() -> a.check(DutyState.of(guard).isReturning() && guard.getTarget() == null, "guard gives up"))
                .thenWaitUntil(() -> {
                    a.check(guard.getTarget() == null, "guard does not pick the enemy up again");
                    a.check(guard.blockPosition().equals(a.centre), "guard is back at its post");
                })
                .thenExecute(() -> {
                    a.check(husk.isAlive(), "enemy is still there");
                    a.check(farthest[0] > 8 && farthest[0] < 12, "chase ended just past the limit, at " + farthest[0]);
                    a.check(!DutyState.of(guard).isReturning(), "returning ends in the zone");
                    a.succeed();
                });
    }

    private static void outOfReachNotTargeted(GameTestArena a) {
        Territory t = a.territory(List.of(), List.of(a.centre), List.of());
        Guard guard = a.guard(a.centre, assigned(GuardRole.POST, t));
        Mob husk = a.spawn(EntityTypes.HUSK, a.at(14, 0), h -> h.setNoAi(true));
        a.helper.startSequence().thenExecuteFor(200, () -> {
            guard.setTarget(husk);
            a.check(guard.getTarget() == null, "enemy beyond reach is never targeted");
        }).thenExecute(() -> {
            // The same enemy is fair game for a guard without duty limits, so the refusal above was ours.
            guard.setPatrolPos(guard.blockPosition());
            guard.setPatrolling(true);
            guard.setTarget(husk);
            a.check(guard.getTarget() == husk, "a suspended guard targets it");
            a.succeed();
        });
    }

    private static void basePatrolSuspends(GameTestArena a) {
        Guard guard = a.guard(a.centre, a.home(a.centre));
        a.helper.startSequence()
                .thenWaitUntil(() -> a.check(running(guard, DutyGoal.class), "duty runs"))
                .thenExecute(() -> {
                    guard.setPatrolPos(guard.blockPosition());
                    guard.setPatrolling(true);
                })
                .thenExecuteAfter(5, () -> {})
                .thenExecuteFor(60, () -> a.check(!running(guard, DutyGoal.class), "duty yields to the base patrol"))
                .thenExecute(() -> guard.setPatrolling(false))
                .thenWaitUntil(() -> a.check(running(guard, DutyGoal.class), "duty resumes"))
                .thenExecute(a::succeed);
    }

    private static void goalsAddedOnce(GameTestArena a) {
        Guard guard = a.guard(a.centre, a.home(a.centre));
        NeoForge.EVENT_BUS.post(new EntityJoinLevelEvent(guard, a.level));
        NeoForge.EVENT_BUS.post(new EntityJoinLevelEvent(guard, a.level, true));
        List<Goal> goals = guard.goalSelector.getAvailableGoals().stream().map(WrappedGoal::getGoal).toList();
        a.check(goals.stream().filter(DutyGoal.class::isInstance).count() == 1, "one duty goal");
        a.check(goals.stream().filter(LeashGoal.class::isInstance).count() == 1, "one leash goal");
        a.check(goals.stream().filter(Guard.GuardMeleeGoal.class::isInstance).count() == 1, "one melee goal, the slower chase");
        a.check(goals.stream().filter(GuardSpearGoal.class::isInstance).count() == 1, "one spear goal of the aiming class");
        a.check(goals.stream().filter(Guard.PassiveMobSpearUseGoal.class::isInstance).count() == 1, "no spear goal of the base class besides it");
        a.check(guard.getNavigation() instanceof GuardNavigation, "ladder navigation: " + guard.getNavigation().getClass());
        a.succeed();
    }

    /** A solid 3x3 tower with a ladder on its west face; the top is reachable only by the ladder. Returns the top centre. */
    private static BlockPos ladderTower(GameTestArena a, int x, int height) {
        BlockPos base = a.at(x, 0);
        for (BlockPos pos : BlockPos.betweenClosed(base.offset(-12, -1, -4), base.offset(4, height + 3, 4))) {
            a.level.setBlockAndUpdate(pos, pos.getY() < base.getY() ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState());
        }
        for (BlockPos pos : BlockPos.betweenClosed(base.offset(0, 0, -1), base.offset(2, height - 1, 1))) {
            a.level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
        }
        for (int y = 0; y < height; y++) {
            a.level.setBlockAndUpdate(base.offset(-1, y, 0), Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.WEST));
        }
        return base.offset(1, height, 0);
    }

    private static void ladderUp(GameTestArena a) {
        BlockPos top = ladderTower(a, 4, 5);
        Guard guard = a.guard(a.at(-6, 0), assigned(GuardRole.POST, a.territory(List.of(), List.of(top), List.of())));
        a.helper.startSequence()
                .thenWaitUntil(() -> a.check(guard.blockPosition().equals(top), "guard climbs to its post, at " + guard.blockPosition()))
                .thenExecute(a::succeed);
    }

    /** Vanilla spear users charge, back off and charge again; the old ranking left guards jabbing after one charge. */
    private static void spearChargesRepeatedly(GameTestArena a) {
        Guard guard = a.guard(a.centre, a.home(a.centre));
        guard.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SPEAR));
        guard.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
        Zombie zombie = a.spawn(EntityTypes.ZOMBIE, a.at(6, 0), z -> {
            z.setNoAi(true);
            // Lives through the whole test, so the guard keeps its target.
            z.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);
            z.setHealth(1000);
        });
        int[] charges = {0};
        boolean[] using = {false};
        a.helper.startSequence().thenExecuteFor(800, () -> {
            if (guard.getTarget() != zombie) guard.setTarget(zombie);
            boolean now = guard.isUsingItem() && guard.getUseItem().is(Items.IRON_SPEAR);
            if (now && !using[0]) charges[0]++;
            using[0] = now;
        }).thenExecute(() -> {
            a.check(charges[0] >= 3, "guard charges again and again, charged " + charges[0] + " times");
            a.succeed();
        });
    }

    /** The base goal looked at the enemy's eyes, tilting the guard up at anything taller than itself: it now looks at the middle of the body. */
    private static void spearAimsAtBody(GameTestArena a) {
        Guard guard = a.guard(a.centre, a.home(a.centre));
        guard.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SPEAR));
        guard.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
        // On a block the zombie's eyes sit a metre above the guard's; its body still spans the guard's eye height.
        a.level.setBlockAndUpdate(a.at(6, 0), Blocks.STONE.defaultBlockState());
        Mob zombie = a.spawn(EntityTypes.ZOMBIE, a.at(6, 0).above(), g -> {
            g.setNoAi(true);
            g.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);
            g.setHealth(1000);
        });
        int[] off = {0};
        int[] samples = {0};
        a.helper.startSequence().thenExecuteFor(150, () -> {
            if (guard.getTarget() != zombie) guard.setTarget(zombie);
            if (running(guard, Guard.PassiveMobSpearUseGoal.class) && guard.distanceTo(zombie) > 2.5) {
                // the pitch that points at the middle of the zombie's body (negative = up)
                double dx = zombie.getX() - guard.getX();
                double dz = zombie.getZ() - guard.getZ();
                double dy = zombie.getY() + zombie.getBbHeight() / 2.0 - guard.getEyeY();
                double expected = -Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz)));
                if (Math.abs(guard.getXRot() - expected) > 4.0) off[0]++;
                samples[0]++;
            }
        }).thenExecute(() -> {
            a.check(samples[0] > 10, "the spear goal ran, samples " + samples[0]);
            // The tick the goal hands over to melee, which looks at the eyes, may be off once; the base goal was off throughout.
            a.check(off[0] <= samples[0] / 10, "guard looks at the middle of the zombie's body, off by more than 4 degrees in " + off[0] + " of " + samples[0] + " ticks");
            a.succeed();
        });
    }

    /** An enemy as fast as the guard cannot be backed away from: the guard fights it up close, and its jabs push it back. */
    private static void spearJabsVindicator(GameTestArena a) {
        spearPlatform(a);
        Guard guard = a.guard(a.centre, a.home(a.centre));
        guard.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SPEAR));
        guard.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
        Mob vindicator = a.spawn(EntityTypes.VINDICATOR, a.at(4, 0), z -> {
            z.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);
            z.setHealth(1000);
            z.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(0);
        });
        int[] n = {0, 0, 0, 0}; // hits, hits that pushed it away, ticks since the last hit, longest gap
        float[] health = {1000};
        a.helper.startSequence().thenExecuteFor(600, () -> {
            if (guard.getTarget() != vindicator) guard.setTarget(vindicator);
            if (vindicator.getTarget() == null) vindicator.setTarget(guard);
            n[2]++;
            if (vindicator.getHealth() < health[0]) {
                health[0] = vindicator.getHealth();
                n[0]++;
                var push = vindicator.getDeltaMovement();
                if (push.x * (vindicator.getX() - guard.getX()) + push.z * (vindicator.getZ() - guard.getZ()) > 0.05) n[1]++;
                n[3] = Math.max(n[3], n[2]);
                n[2] = 0;
            }
        }).thenExecute(() -> {
            String result = "hits " + n[0] + ", pushed back " + n[1] + ", longest gap " + Math.max(n[3], n[2]) + " of 600 ticks, damage " + (1000 - vindicator.getHealth());
            com.mojang.logging.LogUtils.getLogger().info("FOOT {}", result);
            a.check(n[0] >= 12 && n[1] * 2 >= n[0] && Math.max(n[3], n[2]) < 100, result);
            a.succeed();
        });
    }

    /** Between charges a spear guard jabs through the melee goal, which looked at the enemy's eyes: it aims at the body too. */
    private static void spearJabAimsAtBody(GameTestArena a) {
        spearPlatform(a);
        Guard guard = a.guard(a.centre, a.home(a.centre));
        guard.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SPEAR));
        guard.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
        guard.goalSelector.removeAllGoals(g -> g instanceof GuardSpearGoal);
        Mob zombie = a.spawn(EntityTypes.ZOMBIE, a.at(4, 0), g -> {
            g.setNoAi(true);
            g.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);
            g.setHealth(1000);
        });
        int[] off = {0};
        int[] samples = {0};
        a.helper.startSequence().thenExecuteFor(150, () -> {
            if (guard.getTarget() != zombie) guard.setTarget(zombie);
            if (!running(guard, Guard.GuardMeleeGoal.class)) return;
            double flat = Math.hypot(zombie.getX() - guard.getX(), zombie.getZ() - guard.getZ());
            double body = zombie.getY() + zombie.getBbHeight() / 2.0 - guard.getEyeY();
            double expected = Math.min(30, -Math.toDegrees(Math.atan2(body, flat)));
            if (Math.abs(guard.getXRot() - expected) > 5.0) off[0]++;
            samples[0]++;
        }).thenExecute(() -> {
            a.check(samples[0] > 50, "the melee goal ran, samples " + samples[0]);
            a.check(off[0] <= samples[0] / 10, "a jabbing guard looks at the middle of the body, off by more than 5 degrees in " + off[0] + " of " + samples[0] + " ticks");
            a.succeed();
        });
    }

    /** A flat stone floor under the centre, 25 by 25, with three blocks of air above it. */
    private static void spearPlatform(GameTestArena a) {
        for (int x = -12; x <= 12; x++) {
            for (int z = -12; z <= 12; z++) {
                a.level.setBlockAndUpdate(a.at(x, z).below(), Blocks.STONE.defaultBlockState());
                for (int y = 0; y < 4; y++) a.level.setBlockAndUpdate(a.at(x, z).above(y), Blocks.AIR.defaultBlockState());
            }
        }
    }

    private static Guard spearGuard(GameTestArena a, BlockPos pos) {
        Guard guard = a.guard(pos, a.home(pos));
        guard.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SPEAR));
        guard.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
        return guard;
    }

    private static Zombie spearDummy(GameTestArena a, BlockPos pos) {
        return a.spawn(EntityTypes.ZOMBIE, pos, z -> {
            z.setNoAi(true);
            z.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);
            z.setHealth(1000);
        });
    }

    /** After a hit the guard steps back instead of running on: it is rarely inside the enemy's melee reach, and it charges again. */
    private static void spearKeepsDistance(GameTestArena a) {
        spearPlatform(a);
        Guard guard = spearGuard(a, a.at(0, 0));
        Zombie zombie = spearDummy(a, a.at(7, 0));
        int[] charges = {0};
        int[] close = {0};
        int[] samples = {0};
        boolean[] using = {false};
        a.helper.startSequence().thenExecuteFor(400, () -> {
            if (guard.getTarget() != zombie) guard.setTarget(zombie);
            boolean now = guard.isUsingItem() && guard.getUseItem().is(Items.IRON_SPEAR);
            if (now && !using[0]) charges[0]++;
            using[0] = now;
            samples[0]++;
            if (Math.sqrt(zombie.getBoundingBox().distanceToSqr(guard.getEyePosition())) < 0.9) close[0]++;
        }).thenExecute(() -> {
            a.check(charges[0] >= 2, "guard charges at least twice, charged " + charges[0] + " times");
            a.check(close[0] <= 25, "guard is not inside the enemy for long, " + close[0] + " of " + samples[0] + " ticks");
            a.check(zombie.getHealth() < 1000, "the spear hit");
            a.succeed();
        });
    }

    /** A zombie that chases: the guard backs off at a real pace, gets back to charging distance and charges again. */
    private static void spearBacksOffFromChaser(GameTestArena a) {
        spearPlatform(a);
        Guard guard = spearGuard(a, a.at(0, 0));
        guard.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);
        guard.setHealth(1000);
        Zombie zombie = a.spawn(EntityTypes.ZOMBIE, a.at(7, 0), z -> {
            z.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);
            z.setHealth(1000);
            z.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(0);
        });
        int[] charges = {0};
        boolean[] using = {false};
        boolean[] contact = {false};
        double[] far = {0};
        double[] moved = {0};
        int[] backTicks = {0};
        double[] last = {Double.NaN, Double.NaN, Double.NaN};
        a.helper.startSequence().thenExecuteFor(600, () -> {
            if (guard.getTarget() != zombie) guard.setTarget(zombie);
            if (zombie.getTarget() != guard) zombie.setTarget(guard);
            boolean now = guard.isUsingItem() && guard.getUseItem().is(Items.IRON_SPEAR);
            if (now && !using[0]) charges[0]++;
            using[0] = now;
            double d = guard.distanceTo(zombie);
            // The zombie may never reach the guard: its first hit counts as contact as well.
            if (d < 2.0 || zombie.getHealth() < zombie.getMaxHealth()) contact[0] = true;
            if (contact[0]) far[0] = Math.max(far[0], d);
            if (!Double.isNaN(last[0]) && !now && d > last[2] + 0.01) {
                moved[0] += Math.hypot(guard.getX() - last[0], guard.getZ() - last[1]);
                backTicks[0]++;
            }
            last[0] = guard.getX();
            last[1] = guard.getZ();
            last[2] = d;
        }).thenExecute(() -> {
            System.out.println("GVG back-off speed while distance grows: " + (backTicks[0] == 0 ? 0 : moved[0] / backTicks[0] * 20)
                    + " blocks/s over " + backTicks[0] + " ticks");
            a.check(far[0] >= SpearFootwork.CHARGE_DISTANCE, "guard backs off to charging distance, got to " + far[0]);
            a.check(charges[0] >= 2, "guard charges at least twice, charged " + charges[0] + " times");
            a.succeed();
        });
    }

    /** With a wall behind it the guard cannot step back; it still fights (jabs) instead of freezing. */
    private static void spearCorneredStillHits(GameTestArena a) {
        spearPlatform(a);
        for (int z = -3; z <= 3; z++) {
            for (int y = 0; y < 3; y++) a.level.setBlockAndUpdate(a.at(-1, z).above(y), Blocks.STONE.defaultBlockState());
        }
        Guard guard = spearGuard(a, a.at(0, 0));
        Zombie zombie = spearDummy(a, a.at(4, 0));
        a.helper.startSequence().thenExecuteFor(300, () -> {
            if (guard.getTarget() != zombie) guard.setTarget(zombie);
        }).thenExecute(() -> {
            a.check(zombie.getHealth() < 1000, "cornered, the guard still hits, enemy health " + zombie.getHealth());
            a.succeed();
        });
    }

    /** The step back never goes off a ledge. */
    private static void spearDoesNotBackOffLedge(GameTestArena a) {
        spearPlatform(a);
        for (int x = -12; x <= -2; x++) {
            for (int z = -12; z <= 12; z++) a.level.setBlockAndUpdate(a.at(x, z).below(), Blocks.AIR.defaultBlockState());
        }
        Guard guard = spearGuard(a, a.at(0, 0));
        Zombie zombie = spearDummy(a, a.at(7, 0));
        double floorY = guard.getY();
        double[] lowest = {floorY};
        a.helper.startSequence().thenExecuteFor(300, () -> {
            if (guard.getTarget() != zombie) guard.setTarget(zombie);
            lowest[0] = Math.min(lowest[0], guard.getY());
        }).thenExecute(() -> {
            a.check(lowest[0] > floorY - 0.5, "guard stayed on the floor, lowest y " + lowest[0] + " from " + floorY);
            a.succeed();
        });
    }

    /** A guard without goals of its own, so nothing but the test steers the navigation. */
    private static Guard walker(GameTestArena a, BlockPos pos) {
        // After the spawn: joining the world adds the mod's own goals (drift, duty, food), which walked the guard away.
        Guard guard = a.spawn(GuardEntityType.GUARD.get(), pos, g -> {});
        guard.goalSelector.removeAllGoals(goal -> true);
        guard.targetSelector.removeAllGoals(goal -> true);
        return guard;
    }

    /** A wall that goes up after the path was planned: the guard stops at it, hops, re-plans and walks around. */
    private static void unstuckAroundWall(GameTestArena a) {
        BlockPos start = a.at(0, 0);
        BlockPos goal = a.at(12, 0);
        Guard guard = walker(a, start);
        GuardNavigation navigation = (GuardNavigation) guard.getNavigation();
        a.helper.startSequence()
                .thenIdle(5)
                .thenExecute(() -> {
                    a.check(navigation.moveTo(navigation.createPath(goal, 0), 1.0), "the straight path exists");
                    // Without client updates the world does not tell the navigation, as with a guard shoved against an obstacle.
                    for (BlockPos pos : BlockPos.betweenClosed(a.at(6, -2), a.at(6, 2))) {
                        for (int y = 0; y < 3; y++) {
                            a.level.setBlock(pos.above(y), Blocks.STONE.defaultBlockState(), Block.UPDATE_NONE);
                            // The same skipped update would leave the level's path type cache calling the wall open, so every new path went through it.
                            a.level.getPathTypeCache().invalidate(pos.above(y));
                        }
                    }
                })
                .thenWaitUntil(() -> a.check(flatDistance(guard, goal) <= 2, "guard gets around the wall, at " + guard.blockPosition().subtract(a.centre)
                        + ", hops " + navigation.hops()))
                .thenExecute(() -> {
                    a.check(navigation.hops() >= 1, "the hop freed it, hops " + navigation.hops());
                    a.succeed();
                });
    }

    /** Held in place for 90 ticks, the guard hops, then detours; released, it resumes its original destination. */
    private static void unstuckDetourResumes(GameTestArena a) {
        // The detour goes up to 6 blocks any way: from the far side the goal must still be inside the search range (20 blocks).
        BlockPos goal = a.at(8, 0);
        Guard guard = walker(a, a.centre);
        GuardNavigation navigation = (GuardNavigation) guard.getNavigation();
        Vec3 held = guard.position();
        long[] began = {a.level.getGameTime()};
        boolean[] frozen = {false};
        a.helper.onEachTick(() -> {
            if (!frozen[0]) return;
            guard.setPos(held);
            guard.setDeltaMovement(Vec3.ZERO);
            guard.setOnGround(true);
        });
        a.helper.startSequence()
                .thenIdle(5)
                .thenExecute(() -> {
                    a.check(navigation.moveTo(navigation.createPath(goal, 0), 1.0), "path to the goal");
                    frozen[0] = true;
                })
                .thenWaitUntil(() -> a.check(navigation.detours() >= 1, "stuck twice leads to a detour, hops " + navigation.hops() + " ground " + guard.onGround() + " done " + navigation.isDone() + " at " + guard.blockPosition().subtract(a.centre)))
                .thenExecute(() -> {
                    // More than one if no detour spot was found at first.
                    a.check(navigation.hops() >= 1, "the hop came first, hops " + navigation.hops());
                    frozen[0] = false;
                })
                .thenWaitUntil(() -> a.check(flatDistance(guard, goal) <= 2, "guard resumes to its destination, at " + guard.blockPosition().subtract(a.centre) + " done " + navigation.isDone()
                        + " hops " + navigation.hops() + " detours " + navigation.detours() + " walking for " + (a.level.getGameTime() - began[0]) + " ticks"))
                .thenExecute(() -> {
                    a.check(navigation.detours() == 1, "one detour was enough, detours " + navigation.detours());
                    a.succeed();
                });
    }

    /** Two guards swap sides through one door; the base goal shut the door on the second guard again and again. */
    private static void doorSwap(GameTestArena a) {
        BlockPos door = a.at(0, 0);
        for (BlockPos pos : BlockPos.betweenClosed(door.offset(-8, -1, -6), door.offset(8, 4, 6))) {
            a.level.setBlockAndUpdate(pos, pos.getY() < door.getY() ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState());
        }
        for (BlockPos pos : BlockPos.betweenClosed(door.offset(0, 0, -6), door.offset(0, 2, 6))) {
            a.level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
        }
        BlockState lower = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.EAST);
        a.level.setBlock(door, lower.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER), 3);
        a.level.setBlock(door.above(), lower.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER), 3);
        BlockPos west = a.at(-5, 0);
        BlockPos east = a.at(5, 0);
        Guard toEast = a.guard(west, assigned(GuardRole.POST, a.territory(List.of(), List.of(east), List.of())));
        Guard toWest = a.guard(east, assigned(GuardRole.POST, a.territory(List.of(), List.of(west), List.of())));
        a.helper.startSequence()
                .thenWaitUntil(() -> a.check(toEast.blockPosition().equals(east) && toWest.blockPosition().equals(west),
                        "both guards pass the door, at " + toEast.blockPosition().subtract(a.centre) + " and " + toWest.blockPosition().subtract(a.centre)))
                .thenExecute(a::succeed);
    }

    /** A trip that keeps a path but gets nowhere is given up: the patrol moves on to its next point. */
    private static void stuckPatrolMovesOn(GameTestArena a) {
        BlockPos first = a.at(20, 0);
        BlockPos second = a.at(-20, 0);
        Guard guard = a.guard(a.centre, assigned(GuardRole.PATROL, a.territory(List.of(), List.of(), List.of(first, second))));
        // Cannot move, yet its path never fails: vanilla's stuck check scales with speed and never fires at 0.
        guard.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        a.helper.startSequence()
                .thenWaitUntil(() -> {
                    BlockPos target = guard.getNavigation().getTargetPos();
                    a.check(target != null && target.closerThan(second, 3), "patrol gives up on the first point, heading for " + target);
                })
                .thenExecute(a::succeed);
    }

    private static void ladderDown(GameTestArena a) {
        BlockPos top = ladderTower(a, 4, 5);
        BlockPos post = a.at(-6, 0);
        Guard guard = a.guard(top, assigned(GuardRole.POST, a.territory(List.of(), List.of(post), List.of())));
        StringBuilder trace = new StringBuilder();
        a.helper.onEachTick(() -> {
            if (a.level.getGameTime() % 4 == 0) trace.append(' ').append(guard.blockPosition().subtract(a.centre).toShortString().replace(" ", ""));
        });
        a.helper.startSequence()
                .thenWaitUntil(() -> a.check(guard.blockPosition().equals(post), "guard climbs down to its post, at " + guard.blockPosition()))
                .thenExecute(() -> {
                    a.check(guard.getHealth() >= guard.getMaxHealth(), "guard took the ladder, not a fall: health " + guard.getHealth()
                            + " from " + guard.getLastDamageSource() + ", path" + trace);
                    a.succeed();
                });
    }

    /**
     * An enclosed room (interior x 1..5, z -2..2, floor at y 0, ceiling over y 6) with a one block thick loft floor at y 3
     * that has a 1x1 hole at x 1; a ladder against the west wall runs from the room floor up through the hole to
     * {@code ladderTop}. The guard starts on the loft and has to climb down to a target in the room.
     */
    private static void loftDown(GameTestArena a, GuardRole role, int ladderTop) {
        BlockPos base = a.at(0, 0);
        for (BlockPos pos : BlockPos.betweenClosed(base.offset(-2, -1, -5), base.offset(8, 9, 5))) {
            a.level.setBlockAndUpdate(pos, pos.getY() < base.getY() ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState());
        }
        for (BlockPos pos : BlockPos.betweenClosed(base.offset(0, 0, -3), base.offset(6, 7, 3))) {
            boolean shell = pos.getX() == base.getX() || pos.getX() == base.getX() + 6 || pos.getZ() == base.getZ() - 3
                    || pos.getZ() == base.getZ() + 3 || pos.getY() == base.getY() + 7;
            boolean loft = pos.getY() == base.getY() + 3 && !(pos.getX() == base.getX() + 1 && pos.getZ() == base.getZ());
            a.level.setBlockAndUpdate(pos, shell || loft ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState());
        }
        for (int y = 0; y <= ladderTop; y++) {
            a.level.setBlockAndUpdate(base.offset(1, y, 0), Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.EAST));
        }
        BlockPos spot = base.offset(4, 0, 0);
        Territory t = switch (role) {
            case POST -> a.territory(List.of(), List.of(spot), List.of());
            case PATROL -> a.territory(List.of(), List.of(), List.of(spot, base.offset(5, 0, -2)));
            default -> a.territory(List.of(RectArea.of(base.getX() + 1, base.getY(), base.getZ() - 2, base.getX() + 5, base.getY() + 2, base.getZ() + 2)), List.of(), List.of());
        };
        Guard guard = a.guard(base.offset(3, 4, 1), assigned(role, t));
        StringBuilder trace = new StringBuilder();
        double[] lowest = {guard.getY()};
        double[] regress = {0};
        a.helper.onEachTick(() -> {
            lowest[0] = Math.min(lowest[0], guard.getY());
            regress[0] = Math.max(regress[0], guard.getY() - lowest[0]);
            if (a.level.getGameTime() % 2 == 0 && trace.length() < 6000) {
                trace.append(String.format(" %s/%.2f%s%s%s", guard.blockPosition().subtract(a.centre).toShortString().replace(" ", ""),
                        guard.getY() - a.centre.getY(), guard.onGround() ? "g" : "", guard.onClimbable() ? "c" : "", pathInfo(a, guard) + String.format("(%.2f,%.2f%s)", guard.getX() - a.centre.getX(), guard.getZ() - a.centre.getZ(), guard.horizontalCollision ? "H" : "")));
            }
        });
        a.helper.startSequence()
                .thenWaitUntil(() -> {
                    a.check(regress[0] < 0.75, "guard bounced on the ladder by " + regress[0] + ", trace" + trace);
                    a.check(guard.getY() <= a.centre.getY() + 0.5, "guard climbs down to the room, trace" + trace);
                })
                .thenExecuteFor(200, () -> a.check(regress[0] < 0.75 && guard.getY() <= a.centre.getY() + 0.5,
                        "guard went back up, bounce " + regress[0] + ", trace" + trace))
                .thenExecute(() -> {
                    a.check(guard.getHealth() >= guard.getMaxHealth(), "guard took the ladder, not a fall");
                    a.succeed();
                });
    }

    private static String pathInfo(GameTestArena a, Guard guard) {
        Path p = guard.getNavigation().getPath();
        if (p == null) return "[-]";
        StringBuilder sb = new StringBuilder("[").append(p.getNextNodeIndex()).append(':');
        for (int i = 0; i < Math.min(p.getNodeCount(), 5); i++) sb.append(p.getNode(i).y - a.centre.getY()).append(',');
        return sb.append(']').toString();
    }

    private static void danglingIdsRepaired(GameTestArena a) {
        Optional<UUID> commander = Optional.of(UUID.randomUUID());
        Territory t = a.territory(List.of(a.rect(-4, -4, 4, 4)), List.of(), List.of());
        Guard lostTerritory = a.guard(a.at(3, 3), GuardDuty.UNASSIGNED.withRole(GuardRole.PATROL)
                .withTerritoryId(Optional.of(UUID.randomUUID())).withCommander(commander));
        Guard lostPost = a.guard(a.centre, GuardDuty.UNASSIGNED.withRole(GuardRole.POST)
                .withTerritoryId(Optional.of(t.id())).withPostId(Optional.of(UUID.randomUUID())).withCommander(commander));
        a.helper.runAfterDelay(5, () -> {
            GuardDuty home = duty(lostTerritory);
            a.check(home.role() == GuardRole.HOME && home.territoryId().isEmpty() && home.commander().equals(commander), "falls back to home: " + home);
            a.check(home.home().equals(Optional.of(GlobalPos.of(a.level.dimension(), a.centre))), "home at the settlement: " + home);
            GuardDuty area = duty(lostPost);
            a.check(area.role() == GuardRole.AREA && area.postId().isEmpty() && area.territoryId().equals(Optional.of(t.id()))
                    && area.commander().equals(commander), "falls back to area guard: " + area);
            a.succeed();
        });
    }

    private static void offlineLeaderHolds(GameTestArena a) {
        BlockPos spot = a.at(50, 0);
        // Home lies beyond the return distance, so dismissing the guard here must move its home.
        Guard guard = a.spawn(GuardEntityType.GUARD.get(), spot, g -> {
            g.setData(ModAttachments.GUARD_DUTY, a.home(a.at(-150, 0)).withLeader(Optional.of(UUID.randomUUID())));
            g.setFollowing(true);
        });
        a.helper.startSequence()
                .thenExecuteFor(200, () -> a.check(flatDistance(guard, spot) <= 1.5, "guard holds position"))
                .thenExecute(() -> {
                    a.check(duty(guard).home().orElseThrow().pos().equals(a.at(-150, 0)), "home unchanged while following");
                    guard.setData(ModAttachments.GUARD_DUTY, duty(guard).withLeader(Optional.empty()));
                    guard.setFollowing(false);
                })
                .thenExecuteAfter(3, () -> {
                    a.check(flatDistance(guard, duty(guard).home().orElseThrow().pos()) <= 2, "the spot is the new home: " + duty(guard));
                    a.succeed();
                });
    }

    private static void presentLeaderSuspends(GameTestArena a) {
        var player = a.helper.makeMockServerPlayerInLevel();
        Guard guard = a.spawn(GuardEntityType.GUARD.get(), a.centre, g -> {
            g.setData(ModAttachments.GUARD_DUTY, a.home(a.centre).withLeader(Optional.of(player.getUUID())));
            g.setFollowing(true);
        });
        a.helper.startSequence()
                .thenIdle(5)
                .thenExecuteFor(40, () -> a.check(!running(guard, DutyGoal.class), "following a present leader suspends duty"))
                .thenExecute(() -> guard.setData(ModAttachments.GUARD_DUTY, duty(guard).withLeader(Optional.empty())))
                // Still flagged as following, but without leader or owner, like an expired Hero of the Village follow.
                .thenWaitUntil(() -> a.check(running(guard, DutyGoal.class), "duty resumes after an expired follow"))
                .thenExecute(() -> {
                    a.level.getServer().getPlayerList().remove(player);
                    a.succeed();
                });
    }

    private static void farDismissedAssignedWaits(GameTestArena a) {
        BlockPos spot = a.at(50, 0);
        BlockPos far = a.at(-150, 0);
        Guard guard = a.guard(spot, assigned(GuardRole.POST, a.territory(List.of(), List.of(far, a.at(50, 8)), List.of())));
        a.helper.startSequence()
                .thenIdle(3)
                .thenExecuteFor(200, () -> {
                    a.check(DutyState.of(guard).isAway(), "guard counts as away");
                    a.check(flatDistance(guard, spot) <= 1.5, "guard waits where it was left");
                })
                .thenExecute(() -> {
                    Territory t = a.data().territory(duty(guard).territoryId().orElseThrow()).orElseThrow();
                    guard.setData(ModAttachments.GUARD_DUTY, duty(guard).withPostId(Optional.of(t.posts().get(1).id())));
                })
                .thenWaitUntil(() -> a.check(guard.blockPosition().equals(a.at(50, 8)), "a new assignment ends the wait"))
                .thenExecute(a::succeed);
    }

    /** What unloading and loading does: the entity data goes through NBT into a new guard. */
    private static Guard reload(GameTestArena a, Guard old) {
        var access = a.level.registryAccess();
        var out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, access);
        old.saveWithoutId(out);
        old.discard();
        Guard loaded = GuardEntityType.GUARD.get().create(a.level, EntitySpawnReason.LOAD);
        loaded.load(TagValueInput.create(ProblemReporter.DISCARDING, access, out.buildResult()));
        return loaded;
    }

    private static Guard join(GameTestArena a, Guard guard) {
        a.level.addFreshEntity(guard);
        a.spawned.add(guard);
        return guard;
    }

    private static void farReturnSurvivesReload(GameTestArena a) {
        BlockPos spot = a.at(50, 0);
        Territory t = a.territory(List.of(), List.of(a.at(-170, 0), a.at(-170, 4)), List.of());
        GuardDuty assigned = assigned(GuardRole.POST, t);
        Guard walker = a.guard(spot, assigned);
        Guard waiter = a.guard(a.at(50, 20), assigned);
        // Carried away from home by someone else: DECISIONS.md says it counts as away.
        Guard home = a.guard(a.at(50, -20), a.home(a.at(-170, 0)));
        Guard[] loaded = new Guard[3];
        a.helper.startSequence()
                .thenWaitUntil(() -> a.check(DutyState.of(walker).isAway() && DutyState.of(waiter).isAway() && DutyState.of(home).isAway(), "all count as away at first"))
                .thenExecute(() -> walker.setData(ModAttachments.GUARD_DUTY, duty(walker).withPostId(Optional.of(t.posts().get(1).id()))))
                .thenWaitUntil(() -> a.check(!DutyState.of(walker).isAway() && flatDistance(walker, spot) >= 5, "a new order sends it on its way"))
                .thenExecute(() -> {
                    a.check(flatDistance(walker, a.at(-170, 4)) > 160, "still beyond the return distance");
                    // Twice without a tick in between: a chunk can load and save again before its entities tick.
                    loaded[0] = join(a, reload(a, reload(a, walker)));
                    loaded[1] = join(a, reload(a, waiter));
                    loaded[2] = join(a, reload(a, home));
                })
                .thenIdle(5)
                .thenExecute(() -> {
                    a.check(flatDistance(loaded[0], a.at(-170, 4)) > 160, "reloaded beyond the return distance");
                    a.check(!DutyState.of(loaded[0]).isAway(), "the walking guard is not away after the reload");
                })
                .thenWaitUntil(() -> a.check(flatDistance(loaded[0], spot) >= 25, "it walks on, at " + flatDistance(loaded[0], spot)))
                .thenExecute(() -> {
                    a.check(DutyState.of(loaded[1]).isAway() && flatDistance(loaded[1], a.at(50, 20)) <= 2, "a waiting guard still waits");
                    a.check(DutyState.of(loaded[2]).isAway() && duty(loaded[2]).home().equals(duty(home).home()), "a home guard moved far away stays away");
                    a.succeed();
                });
    }

    private static void deletedWhileUnloaded(GameTestArena a) {
        BlockPos spot = a.at(50, 0);
        Territory t = a.territory(List.of(), List.of(a.at(0, 0)), List.of());
        // On its way to a nearby post, with an old home far beyond the return distance.
        GuardDuty duty = assigned(GuardRole.POST, t).withHome(Optional.of(GlobalPos.of(a.level.dimension(), a.at(-1000, 0))));
        Guard walker = a.guard(spot, duty);
        Guard[] loaded = new Guard[1];
        BlockPos[] at = new BlockPos[1];
        a.helper.startSequence()
                .thenWaitUntil(() -> a.check(flatDistance(walker, spot) >= 3, "it sets out"))
                .thenExecute(() -> {
                    Guard unloaded = reload(a, walker);
                    a.data().removeTerritory(t.id());
                    loaded[0] = join(a, unloaded);
                    at[0] = unloaded.blockPosition();
                })
                .thenIdle(5)
                .thenExecuteFor(200, () -> {
                    a.check(duty(loaded[0]).role() == GuardRole.HOME && duty(loaded[0]).territoryId().isEmpty(), "it is a home guard now");
                    a.check(DutyState.of(loaded[0]).isAway(), "far from its home it counts as away");
                    a.check(flatDistance(loaded[0], at[0]) <= 2, "and waits instead of walking 1000 blocks");
                })
                .thenExecute(a::succeed);
    }


    /** Moves the guard and a companion together, as a lead or a boat carries it, without any order or follow. */
    private static void carry(Entity guard, Entity other, BlockPos to) {
        guard.setPos(to.getX() + 0.5, to.getY(), to.getZ() + 0.5);
        other.setPos(to.getX() + 0.5, to.getY(), to.getZ() + 0.5);
    }

    private static void leadDrop(GameTestArena a, int carriedTo, boolean far) {
        int before = GarrisonConfig.MAX_RETURN_DISTANCE.get();
        GarrisonConfig.MAX_RETURN_DISTANCE.set(40);
        Territory t = a.territory(List.of(), List.of(a.centre), List.of());
        Guard guard = a.guard(a.at(10, 0), assigned(GuardRole.POST, t));
        Mob holder = a.spawn(EntityTypes.PIG, a.at(11, 0), p -> p.setNoAi(true));
        a.helper.startSequence()
                .thenIdle(5)
                .thenExecute(() -> {
                    guard.setLeashedTo(holder, true);
                    carry(guard, holder, a.at(carriedTo, 0));
                })
                .thenExecuteFor(10, () -> a.check(!DutyState.of(guard).isAway(), "led away, the guard is not away yet"))
                .thenExecute(guard::dropLeash)
                .thenIdle(3)
                .thenExecute(() -> {
                    GarrisonConfig.MAX_RETURN_DISTANCE.set(before);
                    if (far) {
                        a.check(DutyState.of(guard).isAway(), "far from its post it settles where the lead dropped");
                        a.check(flatDistance(guard, a.at(carriedTo, 0)) <= 2, "and stays there");
                    } else {
                        a.check(!DutyState.of(guard).isAway(), "within range it is not away");
                    }
                })
                .thenWaitUntil(() -> {
                    if (!far) a.check(flatDistance(guard, a.centre) <= 2, "within range it returns to its post");
                })
                .thenExecute(a::succeed);
    }

    private static void leadDropFarSettles(GameTestArena a) {
        leadDrop(a, 60, true);
    }

    private static void leadDropNearReturns(GameTestArena a) {
        leadDrop(a, 25, false);
    }

    private static void boatDismountChecksDistance(GameTestArena a) {
        int before = GarrisonConfig.MAX_RETURN_DISTANCE.get();
        GarrisonConfig.MAX_RETURN_DISTANCE.set(40);
        Territory t = a.territory(List.of(), List.of(a.centre), List.of());
        GuardDuty duty = assigned(GuardRole.POST, t);
        Guard far = a.guard(a.at(10, 0), duty);
        Guard near = a.guard(a.at(10, 8), duty);
        Mob farRide = a.spawn(EntityTypes.PIG, a.at(10, 0), p -> p.setNoAi(true));
        Mob nearRide = a.spawn(EntityTypes.PIG, a.at(10, 8), p -> p.setNoAi(true));
        a.helper.startSequence()
                .thenIdle(5)
                .thenExecute(() -> {
                    far.startRiding(farRide, true, true);
                    near.startRiding(nearRide, true, true);
                    carry(far, farRide, a.at(60, 0));
                    carry(near, nearRide, a.at(25, 8));
                })
                .thenExecuteFor(10, () -> a.check(!DutyState.of(far).isAway() && !DutyState.of(near).isAway(), "riding, nobody is away yet"))
                .thenExecute(() -> {
                    far.stopRiding();
                    near.stopRiding();
                })
                .thenIdle(3)
                .thenExecute(() -> {
                    GarrisonConfig.MAX_RETURN_DISTANCE.set(before);
                    a.check(DutyState.of(far).isAway(), "dismounting far from the post: away");
                    a.check(!DutyState.of(near).isAway(), "dismounting within range: not away");
                    a.succeed();
                });
    }

    private static void passengerDoesNotRunDuty(GameTestArena a) {
        Guard guard = a.guard(a.at(10, 0), a.home(a.centre));
        Mob ride = a.spawn(EntityTypes.PIG, a.at(10, 0), p -> p.setNoAi(true));
        a.helper.startSequence()
                .thenWaitUntil(() -> a.check(running(guard, DutyGoal.class), "a free guard runs its duty"))
                .thenExecute(() -> guard.startRiding(ride, true, true))
                .thenIdle(3)
                .thenExecuteFor(40, () -> a.check(!running(guard, DutyGoal.class), "a passenger does not run duty"))
                .thenExecute(guard::stopRiding)
                .thenWaitUntil(() -> a.check(running(guard, DutyGoal.class), "duty resumes after the dismount"))
                .thenExecute(a::succeed);
    }

    private static void leaderOfflineHoldsThenReturns(GameTestArena a) {
        int before = GarrisonConfig.FOLLOW_HOLD_TIMEOUT_TICKS.get();
        GarrisonConfig.FOLLOW_HOLD_TIMEOUT_TICKS.set(200);
        // Outside the home radius (32): inside it the guard only strolls and comes closer by chance.
        BlockPos spot = a.at(60, 0);
        // A leader UUID with no player in the level: the guard holds, the timer runs.
        Guard guard = a.spawn(GuardEntityType.GUARD.get(), spot, g -> {
            g.setData(ModAttachments.GUARD_DUTY, a.home(a.centre).withLeader(Optional.of(UUID.randomUUID())));
            g.setFollowing(true);
        });
        a.helper.startSequence()
                .thenExecuteFor(150, () -> {
                    a.check(guard.isFollowing(), "still following before the timeout");
                    a.check(flatDistance(guard, spot) <= 1.5, "holds position");
                })
                .thenWaitUntil(() -> a.check(!guard.isFollowing() && duty(guard).leader().isEmpty(), "the follow ends after the timeout"))
                .thenExecute(() -> a.check(duty(guard).home().orElseThrow().pos().equals(a.centre), "its home is kept: " + duty(guard)))
                .thenWaitUntil(() -> a.check(flatDistance(guard, a.centre) <= 32, "it walks back, at " + flatDistance(guard, a.centre)))
                .thenExecute(() -> {
                    GarrisonConfig.FOLLOW_HOLD_TIMEOUT_TICKS.set(before);
                    a.succeed();
                });
    }

    private static void deletedTerritoryUnloadedGuardGoesHome(GameTestArena a) {
        GlobalPos centre = GlobalPos.of(a.level.dimension(), a.data().registerSettlement(SettlementKind.BOARD, a.level.dimension(), a.centre).center());
        GlobalPos oldHome = GlobalPos.of(a.level.dimension(), a.at(-1000, 0));
        Territory deleted = a.territory(List.of(), List.of(a.at(0, 0)), List.of());
        Territory orphan = a.territory(List.of(), List.of(a.at(0, 8)), List.of());
        // Both guards carry an old home: the tombstone has to win over it.
        Guard viaCommand = a.guard(a.at(30, 0), assigned(GuardRole.POST, deleted).withHome(Optional.of(oldHome)));
        Guard bogusSettlement = a.guard(a.at(30, 8), assigned(GuardRole.POST, orphan).withHome(Optional.of(oldHome)));
        a.helper.startSequence()
                .thenIdle(3)
                .thenExecute(() -> {
                    Guard unloaded1 = reload(a, viaCommand);
                    Guard unloaded2 = reload(a, bogusSettlement);
                    // The operator path writes the tombstone; the other territory is removed with a tombstone whose
                    // settlement no longer exists, so its stored centre is used.
                    a.check(TerritoryService.adminDelete(a.level.getServer(), deleted.id()), "deleted");
                    a.data().removeTerritory(orphan.id());
                    a.data().addTombstone(orphan.id(), UUID.randomUUID(), GlobalPos.of(a.level.dimension(), a.at(5, 5)), a.level.getGameTime());
                    a.check(a.data().tombstone(deleted.id()).isPresent(), "tombstone written");
                    join(a, unloaded1);
                    join(a, unloaded2);
                    a.helper.runAfterDelay(5, () -> {
                        GuardDuty d1 = duty(unloaded1);
                        a.check(d1.role() == GuardRole.HOME && d1.territoryId().isEmpty() && d1.home().equals(Optional.of(centre)),
                                "home at the settlement centre, not the old home: " + d1);
                        GuardDuty d2 = duty(unloaded2);
                        a.check(d2.role() == GuardRole.HOME && d2.home().equals(Optional.of(GlobalPos.of(a.level.dimension(), a.at(5, 5)))),
                                "stored centre when the settlement is gone: " + d2);
                        a.succeed();
                    });
                });
    }

    /** Counts new path objects per guard; every plan the goal makes leaves one behind for at least a tick. */
    private static int[] countPaths(GameTestArena a, List<Guard> guards) {
        int[] paths = {0};
        Path[] last = new Path[guards.size()];
        a.helper.onEachTick(() -> {
            for (int i = 0; i < last.length; i++) {
                Path path = guards.get(i).getNavigation().getPath();
                if (path != null && path != last[i]) paths[0]++;
                last[i] = path;
            }
        });
        return paths;
    }

    private static void fiftyIdleGuards(GameTestArena a) {
        List<Guard> guards = new ArrayList<>();
        for (int i = 0; i < 50; i++) guards.add(a.guard(a.at(i % 10 * 2 - 10, i / 10 * 2 - 5), a.home(a.centre)));
        int[] paths = countPaths(a, guards);
        a.helper.startSequence().thenIdle(1000).thenExecute(() -> {
            // One stroll per 60 ticks and guard is the shortest possible rhythm, a path per tick would be 50000.
            a.check(paths[0] > 50 && paths[0] < 50 * 1000 / 60, "paths planned by 50 guards in 1000 ticks: " + paths[0]);
            a.succeed();
        });
    }

    /** Walls around the post on all sides, 4 high: the guard can come next to it but never reach it. */
    private static void enclose(GameTestArena a, BlockPos post) {
        for (BlockPos pos : BlockPos.betweenClosed(post.offset(-1, 0, -1), post.offset(1, 3, 1))) {
            if (pos.getX() != post.getX() || pos.getZ() != post.getZ()) a.level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
        }
    }

    /**
     * Phase 1.2, the fail path: after {@code stuckAfterFailures} paths that lead nowhere the guard is stuck, stays where it
     * gave up and stops searching; it used to search again every 10 seconds forever.
     */
    private static void unreachablePostBecomesStuck(GameTestArena a) {
        BlockPos post = a.at(12, 0);
        enclose(a, post);
        Territory t = a.territory(List.of(), List.of(post), List.of());
        Guard guard = a.guard(a.centre, assigned(GuardRole.POST, t));
        BlockPos[] gaveUpAt = new BlockPos[1];
        int[] searchesAtStuck = {0};
        double[] farthest = {0};
        int window = 2000;
        a.helper.startSequence()
                .thenWaitUntil(() -> a.check(DutyState.of(guard).isStuck(), "guard becomes stuck, fails so far " + DutyGoal.fails(guard)
                        + ", give-ups " + DutyGoal.giveUps(guard) + ", searches " + DutyGoal.searches(guard) + ", at " + guard.blockPosition().subtract(a.centre)
                        + ", path running " + !guard.getNavigation().isDone() + ", target " + guard.getTarget() + ", health " + guard.getHealth()))
                .thenExecute(() -> {
                    a.check(DutyGoal.fails(guard) >= 1, "the failed paths counted");
                    a.check(DutyState.of(guard).stuckTarget().equals(Optional.of(t.posts().getFirst().id())), "stuck at its post");
                    a.check(flatDistance(guard, post) <= 3, "it gave up next to the wall, at " + flatDistance(guard, post));
                    gaveUpAt[0] = guard.blockPosition();
                    searchesAtStuck[0] = DutyGoal.searches(guard);
                })
                .thenExecuteFor(window, () -> {
                    a.check(DutyState.of(guard).isStuck(), "stays stuck");
                    farthest[0] = Math.max(farthest[0], flatDistance(guard, gaveUpAt[0]));
                })
                .thenExecute(() -> {
                    a.check(farthest[0] <= 3, "stays where it gave up, but moved " + farthest[0]);
                    int searches = DutyGoal.searches(guard) - searchesAtStuck[0];
                    // Retrying every 10 s would be window / 200 = 10 searches.
                    int allowed = window / GarrisonConfig.STUCK_RETRY_TICKS.get() + 1;
                    a.check(searches <= allowed, "searches while stuck in " + window + " ticks: " + searches + " (at most " + allowed + ")");
                    a.succeed();
                });
    }

    /**
     * Phase 1.2, the give-up path: a guard that keeps a path but makes no progress gives the trip up, and that counts as
     * a failed attempt too. Its speed is held at zero, so the path stays alive and only the give-up can end the trip.
     */
    private static void givenUpTripCounts(GameTestArena a) {
        int before = GarrisonConfig.STUCK_AFTER_FAILURES.get();
        GarrisonConfig.STUCK_AFTER_FAILURES.set(1);
        Guard guard = a.guard(a.centre, assigned(GuardRole.POST, a.territory(List.of(), List.of(a.at(14, 0)), List.of())));
        a.helper.onEachTick(() -> guard.getNavigation().setSpeedModifier(0));
        a.helper.startSequence()
                .thenWaitUntil(() -> a.check(DutyState.of(guard).isStuck(), "guard becomes stuck, give-ups " + DutyGoal.giveUps(guard)))
                .thenExecute(() -> {
                    GarrisonConfig.STUCK_AFTER_FAILURES.set(before);
                    a.check(DutyGoal.giveUps(guard) == 1 && DutyGoal.fails(guard) == 0,
                            "stuck by the give-up: give-ups " + DutyGoal.giveUps(guard) + ", fails " + DutyGoal.fails(guard));
                    a.succeed();
                });
    }

    /**
     * A guard penned in far from its post counts as returning and only defends itself within 3 blocks. Once stuck it is
     * a normal guard where it stands: a husk 7 blocks away becomes its target.
     */
    private static void stuckGuardDefendsFully(GameTestArena a) {
        for (BlockPos pos : BlockPos.betweenClosed(a.centre.offset(-1, 0, -1), a.centre.offset(1, 0, 1))) {
            if (!pos.equals(a.centre)) a.level.setBlockAndUpdate(pos, Blocks.OAK_FENCE.defaultBlockState());
        }
        Guard guard = a.guard(a.centre, assigned(GuardRole.POST, a.territory(List.of(), List.of(a.at(40, 0)), List.of())));
        Mob husk = a.spawn(EntityTypes.HUSK, a.at(0, 7), h -> h.setNoAi(true));
        a.helper.onEachTick(() -> {
            if (!DutyState.of(guard).isStuck()) a.check(guard.getTarget() != husk, "a returning guard ignores the husk 7 blocks away");
        });
        a.helper.startSequence()
                .thenWaitUntil(() -> a.check(DutyState.of(guard).isReturning() || DutyState.of(guard).isStuck(), "the penned guard is returning"))
                .thenWaitUntil(() -> a.check(DutyState.of(guard).isStuck(), "the penned guard becomes stuck"))
                .thenWaitUntil(() -> a.check(!DutyState.of(guard).isReturning(), "a stuck guard is no longer returning"))
                .thenWaitUntil(() -> a.check(guard.getTarget() == husk, "the stuck guard targets the husk"))
                .thenExecute(a::succeed);
    }

    /** The wall opens; at the next retry the guard reaches its post, the flag clears and the map mark goes. */
    private static void stuckRetriesAndRecovers(GameTestArena a) {
        int before = GarrisonConfig.STUCK_RETRY_TICKS.get();
        // Retries every 5 s from the start: the next retry after the wall opens comes soon.
        GarrisonConfig.STUCK_RETRY_TICKS.set(100);
        BlockPos post = a.at(12, 0);
        enclose(a, post);
        Territory t = a.territory(List.of(), List.of(post), List.of());
        UUID postId = t.posts().getFirst().id();
        Guard guard = a.guard(a.centre, assigned(GuardRole.POST, t));
        a.helper.startSequence()
                .thenWaitUntil(() -> a.check(DutyState.of(guard).isStuck(), "guard becomes stuck"))
                .thenExecute(() -> {
                    var marks = SnapshotFactory.stuckMarks(List.of(guard));
                    a.check(marks.getOrDefault(t.id(), List.of()).stream().anyMatch(m -> m.shape().equals(postId)),
                            "the stuck guard's post is in the territory's stuck marks: " + marks);
                    // Open the side towards the guard.
                    for (int y = 0; y < 4; y++) a.level.setBlockAndUpdate(post.offset(-1, y, 0), Blocks.AIR.defaultBlockState());
                })
                .thenWaitUntil(() -> a.check(guard.blockPosition().equals(post), "guard reaches its post at a retry"))
                .thenExecute(() -> {
                    GarrisonConfig.STUCK_RETRY_TICKS.set(before);
                    a.check(!DutyState.of(guard).isStuck(), "the flag clears");
                    a.check(SnapshotFactory.stuckMarks(List.of(guard)).isEmpty(), "the stuck mark is gone");
                    a.succeed();
                });
    }

    /** Phase 1.3: a post without a floor is marked blocked when the guard fails to reach it, and clears once fixed. */
    private static void blockedPostMarked(GameTestArena a) {
        // Four blocks up in the air: unreachable and not "in the zone" from the ground below.
        BlockPos post = a.at(12, 0).above(4);
        Territory t = a.territory(List.of(), List.of(post), List.of());
        UUID postId = t.posts().getFirst().id();
        a.guard(a.centre, assigned(GuardRole.POST, t));
        a.helper.startSequence()
                .thenWaitUntil(() -> a.check(!a.data().blocked(t.id()).isEmpty(), "the post gets marked"))
                .thenExecute(() -> {
                    BlockedSpot mark = a.data().blocked(t.id()).getFirst();
                    a.check(mark.shape().equals(postId) && mark.point() == BlockedSpot.POST && mark.reason().equals("no_floor"),
                            "marked as a post without floor: " + mark);
                    a.level.setBlockAndUpdate(post.below(), Blocks.STONE.defaultBlockState());
                })
                // Still out of reach, but the next failed attempt finds a floor and clears the mark.
                .thenWaitUntil(() -> a.check(a.data().blocked(t.id()).isEmpty(), "the mark clears once the floor is back"))
                .thenExecute(a::succeed);
    }

    /** The stuck flag survives a reload; a state saved before it existed loads as not stuck. */
    private static void stuckStateSaved(GameTestArena a) {
        BlockPos post = a.at(12, 0);
        enclose(a, post);
        Territory t = a.territory(List.of(), List.of(post), List.of());
        Guard guard = a.guard(a.centre, assigned(GuardRole.POST, t));
        Guard[] loaded = new Guard[1];
        a.helper.startSequence()
                .thenWaitUntil(() -> a.check(DutyState.of(guard).isStuck(), "guard becomes stuck"))
                .thenExecute(() -> {
                    BlockPos at = guard.blockPosition();
                    loaded[0] = join(a, reload(a, guard));
                    a.check(DutyState.of(loaded[0]).isStuck(), "still stuck after a reload");
                    a.check(DutyState.of(loaded[0]).stuckTarget().equals(Optional.of(t.posts().getFirst().id())), "same target after a reload");
                    a.check(loaded[0].blockPosition().equals(at), "same place");

                    var access = a.level.registryAccess();
                    CompoundTag old = new CompoundTag();
                    old.putBoolean("underway", true);
                    DutyState fromOld = new DutyState.Serializer().read(guard, TagValueInput.create(ProblemReporter.DISCARDING, access, old));
                    a.check(!fromOld.isStuck(), "an old state is not stuck");
                    DutyState empty = new DutyState.Serializer().read(guard, TagValueInput.create(ProblemReporter.DISCARDING, access, new CompoundTag()));
                    a.check(!empty.isStuck(), "an empty state is not stuck");
                })
                .thenIdle(40)
                .thenExecute(() -> {
                    a.check(DutyState.of(loaded[0]).isStuck(), "the reloaded guard stays stuck");
                    a.succeed();
                });
    }

    /** 24 guards set out together for 24 posts: all arrive in the time one guard has for one post, within the cap. */
    private static void crowdReachesPosts(GameTestArena a) {
        int count = 24;
        List<BlockPos> posts = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            double angle = 2 * Math.PI * i / count;
            posts.add(a.at((int) Math.round(14 * Math.cos(angle)), (int) Math.round(14 * Math.sin(angle))));
        }
        Territory t = a.territory(List.of(), posts, List.of());
        DutyGoal.resetPeakSearches(a.level.dimension());
        List<Guard> guards = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            GuardDuty duty = GuardDuty.UNASSIGNED.withRole(GuardRole.POST).withTerritoryId(Optional.of(t.id()))
                    .withPostId(Optional.of(t.posts().get(i).id()));
            guards.add(a.guard(a.at(i % 5 * 2 - 4, i / 5 * 2 - 4), duty));
        }
        a.helper.startSequence()
                .thenWaitUntil(() -> {
                    for (int i = 0; i < count; i++) {
                        a.check(guards.get(i).blockPosition().equals(posts.get(i)), "guard " + i + " reaches its post");
                    }
                })
                .thenExecute(() -> {
                    int peak = DutyGoal.peakSearchesPerTick(a.level.dimension());
                    a.check(peak >= 1 && peak <= GarrisonConfig.MAX_PATH_SEARCHES_PER_TICK.get(), "duty searches in one tick: " + peak);
                    a.succeed();
                });
    }

    /**
     * Not a pass/fail check: times 50 duty-sized path searches through a fenced maze against copying the block
     * sections such a search may read, the price of searching off the server thread. Numbers go to the log.
     */
    private static void pathSearchCost(GameTestArena a) {
        // Fence rows with a gap at alternating ends: every search has to wind through them.
        for (int row = -10; row <= 10; row += 4) {
            int gap = (row + 10) / 4 % 2 == 0 ? 18 : -18;
            for (int x = -20; x <= 20; x++) {
                if (Math.abs(x - gap) > 1) a.level.setBlockAndUpdate(a.at(x, row), Blocks.OAK_FENCE.defaultBlockState());
            }
        }
        Guard guard = a.guard(a.at(0, 0), GuardDuty.UNASSIGNED);
        List<BlockPos> targets = List.of(a.at(16, 12), a.at(-16, 12), a.at(16, -12), a.at(-16, -12), a.at(0, 16),
                a.at(0, -16), a.at(12, 8), a.at(-12, -8), a.at(8, -12), a.at(-8, 12));
        a.helper.startSequence().thenIdle(5).thenExecute(() -> {
            var navigation = guard.getNavigation();
            for (int i = 0; i < 10; i++) navigation.createPath(targets.get(i % targets.size()), 1);
            int found = 0;
            long start = System.nanoTime();
            for (int i = 0; i < 50; i++) {
                if (navigation.createPath(targets.get(i % targets.size()), 1) != null) found++;
            }
            long searchNanos = System.nanoTime() - start;

            // PathNavigation searches within follow range + 8 around the mob, in every direction.
            int radius = (int) guard.getAttributeValue(Attributes.FOLLOW_RANGE) + 8;
            BlockPos from = guard.blockPosition();
            int sections = 0;
            start = System.nanoTime();
            for (int i = 0; i < 50; i++) {
                sections = 0;
                for (int cx = (from.getX() - radius) >> 4; cx <= (from.getX() + radius) >> 4; cx++) {
                    for (int cz = (from.getZ() - radius) >> 4; cz <= (from.getZ() + radius) >> 4; cz++) {
                        var chunk = a.level.getChunkSource().getChunkNow(cx, cz);
                        if (chunk == null) continue;
                        int bottom = chunk.getSectionIndex(Math.max(a.level.getMinY(), from.getY() - radius));
                        int top = chunk.getSectionIndex(Math.min(a.level.getMaxY(), from.getY() + radius));
                        for (int s = bottom; s <= top; s++) {
                            chunk.getSection(s).copy();
                            sections++;
                        }
                    }
                }
            }
            long copyNanos = System.nanoTime() - start;
            LogUtils.getLogger().info("[path-cost] 50 searches: {} ms ({} found), 50 region copies of {} sections: {} ms",
                    String.format("%.2f", searchNanos / 1e6), found, sections, String.format("%.2f", copyNanos / 1e6));
            a.check(found > 0, "the maze has a way through");
            a.succeed();
        });
    }

    private static void zoneFallbacks(GameTestArena a) {
        GarrisonData data = new GarrisonData();
        Settlement s = data.registerSettlement(SettlementKind.BOARD, Level.OVERWORLD, a.centre);
        Territory empty = Territory.create(UUID.randomUUID(), "Empty", s.id());
        Territory onePoint = Territory.create(UUID.randomUUID(), "One", s.id())
                .withAreas(List.of(new AreaEntry(UUID.randomUUID(), a.rect(0, 0, 4, 4)))).withRoutes(TestRoutes.of(List.of(a.centre)));
        Territory route = empty.withRoutes(TestRoutes.of(List.of(a.centre, a.at(40, 0))));
        data.putTerritory(empty);
        data.putTerritory(onePoint);
        GuardDuty home = a.home(a.centre);
        for (GuardRole role : List.of(GuardRole.AREA, GuardRole.POST, GuardRole.PATROL)) {
            GuardDuty duty = home.withRole(role).withTerritoryId(Optional.of(empty.id()));
            a.check(DutyZone.of(duty, data).orElseThrow().role() == GuardRole.HOME, role + " without areas behaves as HOME");
            duty = home.withRole(role).withTerritoryId(Optional.of(onePoint.id()));
            a.check(DutyZone.of(duty, data).orElseThrow().role() == GuardRole.AREA, role + " falls back to AREA");
        }
        a.check(DutyZone.of(GuardDuty.UNASSIGNED, data).isEmpty(), "unassigned guards have no zone");
        data.putTerritory(route);
        DutyZone patrol = DutyZone.of(home.withRole(GuardRole.PATROL).withTerritoryId(Optional.of(route.id())), data).orElseThrow();
        a.check(patrol.role() == GuardRole.PATROL, "two points make a patrol");
        a.check(patrol.contains(a.at(48, 0)) && !patrol.contains(a.at(49, 0)), "8 blocks around a patrol point");
        a.check(Math.abs(patrol.distance(a.at(20, 0)) - 12) < 0.01, "distance between patrol points");
        a.succeed();
    }

    private static void occupyPoi(GameTestArena a, BlockPos pos) {
        // The world changed behind the detector: its remembered "no village here" would hide it for up to noVillageCacheTicks.
        SettlementDetector.clearNoVillageCache();
        a.check(a.level.getPoiManager().take(type -> type.is(PoiTypeTags.VILLAGE), (type, p) -> p.equals(pos), pos, 1).isPresent(),
                "point of interest at " + pos + " can be taken");
    }

    private static void bellSettlement(GameTestArena a) {
        BlockPos bell = a.at(30, 0);
        a.level.setBlockAndUpdate(bell, Blocks.BELL.defaultBlockState());
        a.check(SettlementDetector.findOrRegister(a.level, a.centre).isEmpty(), "a lone bell is no village");
        occupyPoi(a, bell);
        Settlement found = SettlementDetector.findOrRegister(a.level, a.centre).orElseThrow();
        a.check(found.center().equals(bell) && found.kind() == SettlementKind.VILLAGE, "registered at the bell: " + found);
        a.check(SettlementDetector.findOrRegister(a.level, a.at(-20, 0)).orElseThrow().id().equals(found.id()), "found again");

        Optional<UUID> commander = Optional.of(UUID.randomUUID());
        Guard guard = a.guard(a.centre, GuardDuty.UNASSIGNED.withCommander(commander));
        a.helper.runAfterDelay(3, () -> {
            GuardDuty duty = duty(guard);
            a.check(duty.role() == GuardRole.HOME && duty.commander().equals(commander)
                    && duty.home().equals(Optional.of(GlobalPos.of(a.level.dimension(), bell))), "guard gets a home: " + duty);
            a.level.removeBlock(bell, false);
            a.succeed();
        });
    }

    /** M2-S4: a dissolved bell village is not registered again by guards or reputation, only by a board used there. */
    private static void dissolvedVillageStaysGone(GameTestArena a) {
        BlockPos bell = a.at(30, 0);
        a.level.setBlockAndUpdate(bell, Blocks.BELL.defaultBlockState());
        occupyPoi(a, bell);
        Settlement village = SettlementDetector.findOrRegister(a.level, a.centre).orElseThrow();
        a.check(village.kind() == SettlementKind.VILLAGE && village.center().equals(bell), "registered at the bell");
        io.github.linusx1402.garrison.command.SettlementService.dissolve(a.level.getServer(), village);
        a.check(a.data().settlement(village.id()).isEmpty(), "dissolved");
        a.check(SettlementDetector.findOrRegister(a.level, a.centre).isEmpty(), "the guard path does not register it again");
        a.check(SettlementDetector.findOrRegister(a.level, a.at(-10, 0)).isEmpty(), "nor from another spot");
        a.check(a.data().settlements().stream().noneMatch(s -> s.center().equals(bell)), "nothing registered at the bell");

        Settlement back = io.github.linusx1402.garrison.block.GarrisonBoardBlock.resolveSettlement(a.level, a.at(24, 0));
        a.check(back.kind() == SettlementKind.VILLAGE && back.center().equals(bell) && !back.id().equals(village.id()),
                "a board used there registers it again: " + back);
        a.check(!a.data().isDissolved(a.level.dimension(), bell), "the mark is cleared");
        a.check(SettlementDetector.findOrRegister(a.level, a.centre).orElseThrow().id().equals(back.id()), "found by the guard path again");
        a.level.removeBlock(bell, false);
        a.succeed();
    }

    /** M1-fix1: a "no village here" answer must not turn a board placed in the village into a BOARD settlement. */
    private static void boardIgnoresNoVillageCache(GameTestArena a) {
        BlockPos bell = a.at(30, 0);
        SettlementDetector.clearNoVillageCache();
        a.level.setBlockAndUpdate(bell, Blocks.BELL.defaultBlockState());
        a.check(SettlementDetector.findOrRegister(a.level, a.centre).isEmpty(), "no village yet (now remembered)");
        // The point of interest appears behind the cache's back; no cache clear here, unlike occupyPoi.
        a.check(a.level.getPoiManager().take(type -> type.is(PoiTypeTags.VILLAGE), (type, p) -> p.equals(bell), bell, 1).isPresent(),
                "point of interest can be taken");
        a.check(SettlementDetector.findOrRegister(a.level, a.centre).isEmpty(), "the cache still answers no village");
        Settlement joined = io.github.linusx1402.garrison.block.GarrisonBoardBlock.resolveSettlement(a.level, a.at(24, 0));
        a.check(joined.kind() == SettlementKind.VILLAGE && joined.center().equals(bell), "the board joined the village: " + joined);
        a.level.removeBlock(bell, false);
        a.succeed();
    }

    /** Placing a desk in an unregistered village registers nothing and sends nothing; the right-click registers the village. */
    private static void placeDoesNotRegisterVillage(GameTestArena a) {
        BlockPos bell = a.at(30, 0);
        a.level.setBlockAndUpdate(bell, Blocks.BELL.defaultBlockState());
        occupyPoi(a, bell);
        int settlements = a.data().settlements().size();
        BlockPos board = a.at(5, 0);
        a.level.setBlockAndUpdate(board, io.github.linusx1402.garrison.registry.ModBlocks.GARRISON_BOARD.get().defaultBlockState());
        net.minecraft.server.level.ServerPlayer player = a.helper.makeMockServerPlayerInLevel();
        player.setPos(board.getX() + 2.5, board.getY(), board.getZ() + 0.5);
        List<net.minecraft.network.protocol.common.custom.CustomPacketPayload> inbox = new java.util.ArrayList<>();
        io.github.linusx1402.garrison.network.GarrisonNetwork.intercept(player.getUUID(), inbox::add);
        io.github.linusx1402.garrison.registry.ModBlocks.GARRISON_BOARD.get().setPlacedBy(a.level, board,
                a.level.getBlockState(board), player, new net.minecraft.world.item.ItemStack(io.github.linusx1402.garrison.registry.ModItems.GARRISON_BOARD.get()));
        a.check(a.data().settlements().size() == settlements, "placing registered no village");
        a.check(a.data().binding(a.level.dimension(), board).isEmpty() && inbox.isEmpty(), "no binding and no packet");
        io.github.linusx1402.garrison.network.ServerHandlers.openBoard(player, board);
        a.check(a.data().settlements().size() == settlements + 1, "the right-click registers the village");
        a.check(!inbox.isEmpty(), "and answers with the board");
        a.level.removeBlock(bell, false);
        a.succeed();
    }

    private static void settlementWithoutBell(GameTestArena a) {
        BlockPos first = a.at(10, 0);
        BlockPos second = a.at(20, 10);
        for (BlockPos pos : List.of(first, second)) {
            a.level.setBlockAndUpdate(pos, Blocks.COMPOSTER.defaultBlockState());
            occupyPoi(a, pos);
        }
        Settlement found = SettlementDetector.findOrRegister(a.level, a.centre).orElseThrow();
        a.check(found.center().equals(a.at(15, 5)), "centre of the occupied points: " + found);
        a.level.removeBlock(first, false);
        a.level.removeBlock(second, false);
        a.succeed();
    }
}

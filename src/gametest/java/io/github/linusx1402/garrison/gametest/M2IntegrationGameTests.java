package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.ai.DutyGoal;
import io.github.linusx1402.garrison.command.GuardOrders;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.*;
import io.github.linusx1402.garrison.registry.ModAttachments;
import io.github.linusx1402.garrison.registry.ModBlocks;
import io.github.linusx1402.garrison.registry.ModItems;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.PoiTypeTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.GuardEntityType;
import tallestegg.guardvillagers.common.entities.Guard;

/** M2: S04 (duty AI, villages) with S06 (orders) and S07 (board). */
// Dedicated-server dist only: the integrated server of runClient would otherwise sync these tests to the client and fail the join.
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class M2IntegrationGameTests {
    private static int arenas;

    private M2IntegrationGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        register(event, "m2_follow_with_home", 400, M2IntegrationGameTests::followWithHome);
        register(event, "m2_follow_with_post", 400, M2IntegrationGameTests::followWithPost);
        register(event, "m2_board_in_unregistered_village", 200, M2IntegrationGameTests::boardInVillage);
        register(event, "m2_kill_in_unregistered_village", 200, M2IntegrationGameTests::killInVillage);
        register(event, "m2_board_far_from_village", 200, M2IntegrationGameTests::boardFarAway);
    }

    private static void register(RegisterGameTestsEvent event, String name, int ticks, Consumer<Arena> body) {
        Identifier id = Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, name);
        var env = event.registerEnvironment(id);
        event.registerTest(id, new GarrisonGameTests.LambdaTest(
                // The server ticks as fast as it can, so loading the arena takes many ticks.
                new TestData<>(env, Identifier.withDefaultNamespace("empty"), ticks + 20_000, 1, true), helper -> {
                    Arena arena = new Arena(helper);
                    helper.startSequence().thenWaitUntil(() -> helper.assertTrue(TickingArea.loaded(arena.ready()), "chunks tick"))
                            .thenExecute(() -> body.accept(arena));
                }));
    }

    /** Flat ground far from all other tests (and from the S04 arenas, which lie along +z). */
    private static final class Arena {
        private static final int CHUNKS = 5;
        final GameTestHelper helper;
        final ServerLevel level;
        final BlockPos centre;
        private final List<Entity> spawned = new ArrayList<>();

        Arena(GameTestHelper helper) {
            this.helper = helper;
            this.level = helper.getLevel();
            BlockPos corner = helper.absolutePos(BlockPos.ZERO).offset(-20_000 - 1000 * arenas++, 0, 0);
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
            return level.isPositionEntityTicking(centre) && level.isPositionEntityTicking(at(r, 0)) && level.isPositionEntityTicking(at(-r, 0))
                    && level.isPositionEntityTicking(at(0, r)) && level.isPositionEntityTicking(at(0, -r));
        }

        BlockPos at(int x, int z) {
            return centre.offset(x, 0, z);
        }

        Guard guard(BlockPos pos, GuardDuty duty) {
            Guard mob = GuardEntityType.GUARD.get().create(level, EntitySpawnReason.COMMAND);
            mob.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
            mob.setPersistenceRequired();
            mob.setData(ModAttachments.GUARD_DUTY, duty);
            level.addFreshEntity(mob);
            spawned.add(mob);
            return mob;
        }

        GarrisonData data() {
            return GarrisonData.get(level.getServer());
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

    private static GuardDuty duty(Guard guard) {
        return guard.getData(ModAttachments.GUARD_DUTY);
    }

    private static double flatDistance(Entity a, Entity b) {
        return Math.hypot(a.getX() - b.getX(), a.getZ() - b.getZ());
    }

    private static boolean running(Guard guard, Class<? extends Goal> type) {
        return guard.goalSelector.getAvailableGoals().stream().anyMatch(g -> type.isInstance(g.getGoal()) && g.isRunning());
    }

    private static ServerPlayer commanderAt(Arena a, BlockPos pos) {
        ServerPlayer player = a.helper.makeMockServerPlayerInLevel();
        player.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
        a.data().updateStanding(player.getUUID(), s -> s.withCommander(true));
        return player;
    }

    private static GuardDuty commandedBy(GuardDuty duty, ServerPlayer player) {
        return duty.withCommander(Optional.of(player.getUUID()));
    }

    /** Orders the guard to follow, checks it walks to the player, then releases it and checks duty resumes. */
    private static void followScenario(Arena a, Guard guard, ServerPlayer player) {
        double start = flatDistance(guard, player);
        a.check(start > 15, "setup: the player starts away from the guard, " + start);
        a.check(GuardOrders.follow(player, guard).success(), "follow accepted");
        a.check(duty(guard).leader().equals(Optional.of(player.getUUID())), "leader recorded");
        a.helper.startSequence()
                .thenIdle(5)
                .thenExecuteFor(20, () -> a.check(!running(guard, DutyGoal.class), "duty is suspended while following"))
                .thenWaitUntil(() -> a.check(flatDistance(guard, player) <= 8, "guard walks after its leader, at " + flatDistance(guard, player)))
                .thenExecute(() -> {
                    a.check(GuardOrders.stopFollowing(player, guard).success(), "stop accepted");
                    a.check(duty(guard).leader().isEmpty() && !guard.isFollowing(), "leader cleared");
                })
                .thenWaitUntil(() -> a.check(running(guard, DutyGoal.class), "duty resumes after stopFollowing"))
                .thenExecute(() -> {
                    a.level.getServer().getPlayerList().remove(player);
                    a.succeed();
                });
    }

    private static void followWithHome(Arena a) {
        ServerPlayer player = commanderAt(a, a.at(24, 0));
        GuardDuty home = GuardDuty.UNASSIGNED.withRole(GuardRole.HOME)
                .withHome(Optional.of(GlobalPos.of(a.level.dimension(), a.centre)));
        followScenario(a, a.guard(a.centre, commandedBy(home, player)), player);
    }

    private static void followWithPost(Arena a) {
        ServerPlayer player = commanderAt(a, a.at(24, 0));
        Settlement s = a.data().registerSettlement(SettlementKind.BOARD, a.level.dimension(), a.centre);
        Territory t = Territory.create(UUID.randomUUID(), "Test", s.id())
                .withPosts(List.of(new Post(UUID.randomUUID(), a.centre)));
        a.data().putTerritory(t);
        GuardDuty post = GuardDuty.UNASSIGNED.withRole(GuardRole.POST).withTerritoryId(Optional.of(t.id()))
                .withPostId(Optional.of(t.posts().get(0).id()));
        followScenario(a, a.guard(a.centre, commandedBy(post, player)), player);
    }

    private static void place(Arena a, BlockPos pos) {
        ModBlocks.GARRISON_BOARD.get().setPlacedBy(a.level, pos, ModBlocks.GARRISON_BOARD.get().defaultBlockState(), null,
                new ItemStack(ModItems.GARRISON_BOARD.get()));
        // Placing alone founds nothing now; the helper founds like an answered prompt would.
        io.github.linusx1402.garrison.block.GarrisonBoardBlock.resolveSettlement(a.level, pos);
    }

    private static void boardInVillage(Arena a) {
        BlockPos bell = a.at(30, 0);
        a.level.setBlockAndUpdate(bell, Blocks.BELL.defaultBlockState());
        a.check(a.level.getPoiManager().take(type -> type.is(PoiTypeTags.VILLAGE), (type, p) -> p.equals(bell), bell, 1).isPresent(),
                "bell point of interest can be taken");
        a.check(a.data().settlementAt(a.level.dimension(), bell).isEmpty(), "the village is not registered yet");
        int before = a.data().settlements().size();

        place(a, a.at(20, 0));
        place(a, a.at(35, 5));
        a.check(a.data().settlements().size() == before + 1, "boards in an unregistered village make one settlement, not two: "
                + a.data().settlements().size() + " vs " + before);
        Settlement found = a.data().settlementAt(a.level.dimension(), a.at(20, 0)).orElseThrow();
        a.check(found.kind() == SettlementKind.VILLAGE && found.center().equals(bell), "it is the village at the bell: " + found);
        a.level.removeBlock(bell, false);
        a.succeed();
    }

    /** A village without guards and without a board still counts for reputation and service. */
    private static void killInVillage(Arena a) {
        BlockPos bell = a.at(30, 0);
        a.level.setBlockAndUpdate(bell, Blocks.BELL.defaultBlockState());
        a.check(a.level.getPoiManager().take(type -> type.is(PoiTypeTags.VILLAGE), (type, p) -> p.equals(bell), bell, 1).isPresent(),
                "bell point of interest can be taken");
        a.check(a.data().settlementAt(a.level.dimension(), bell).isEmpty(), "the village is not registered yet");
        ServerPlayer player = (ServerPlayer) a.helper.makeMockServerPlayer(GameType.SURVIVAL);
        var zombie = EntityTypes.ZOMBIE.create(a.level, EntitySpawnReason.NATURAL);
        zombie.setPos(Vec3.atBottomCenterOf(a.at(20, 0)));
        zombie.die(a.level.damageSources().playerAttack(player));
        var standing = a.data().standing(player.getUUID());
        a.check(standing.defenceKills() == 1 && standing.reputation() > 0, "the kill counts: " + standing);
        Settlement found = a.data().settlementAt(a.level.dimension(), bell).orElseThrow();
        a.check(found.kind() == SettlementKind.VILLAGE && found.center().equals(bell), "the village is registered at its bell: " + found);
        a.level.removeBlock(bell, false);
        a.succeed();
    }

    private static void boardFarAway(Arena a) {
        int before = a.data().settlements().size();
        place(a, a.centre);
        a.check(a.data().settlements().size() == before + 1, "a board outside any village makes its own settlement");
        Settlement found = a.data().settlementAt(a.level.dimension(), a.centre).orElseThrow();
        a.check(found.kind() == SettlementKind.BOARD && found.center().equals(a.centre), "it is a BOARD settlement: " + found);
        a.succeed();
    }
}

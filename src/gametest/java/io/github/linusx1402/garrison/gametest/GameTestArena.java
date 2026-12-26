package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.*;
import io.github.linusx1402.garrison.registry.ModAttachments;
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
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.GuardEntityType;
import tallestegg.guardvillagers.common.entities.Guard;

/** Open flat ground far from all other tests, so settlements and guards of different tests never meet. Chunks tick once {@link #ready()}. */
final class GameTestArena {
    private static int arenas;

    static void register(RegisterGameTestsEvent event, String name, int ticks, Consumer<GameTestArena> body) {
        if (!GarrisonGameTests.selected(name)) return;
        Identifier id = Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, name);
        var env = event.registerEnvironment(id);
        event.registerTest(id, new GarrisonGameTests.LambdaTest(
                // The server ticks as fast as it can, so loading the arena takes many ticks.
                new TestData<>(env, Identifier.withDefaultNamespace("empty"), ticks + 20_000, 1, true), helper -> {
                    GameTestArena arena = new GameTestArena(helper);
                    helper.startSequence().thenWaitUntil(() -> helper.assertTrue(TickingArea.loaded(arena.ready()), "chunks tick"))
                            .thenExecute(() -> body.accept(arena));
                }));
    }

    /** Like {@link #register}, with several arenas; the body runs once all of them tick. */
    static void register(RegisterGameTestsEvent event, String name, int ticks, int count, Consumer<List<GameTestArena>> body) {
        if (!GarrisonGameTests.selected(name)) return;
        Identifier id = Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, name);
        var env = event.registerEnvironment(id);
        event.registerTest(id, new GarrisonGameTests.LambdaTest(
                new TestData<>(env, Identifier.withDefaultNamespace("empty"), ticks + 20_000, 1, true), helper -> {
                    List<GameTestArena> list = new ArrayList<>();
                    for (int i = 0; i < count; i++) list.add(new GameTestArena(helper));
                    helper.startSequence()
                            .thenWaitUntil(() -> helper.assertTrue(TickingArea.loaded(list.stream().allMatch(GameTestArena::ready)), "chunks tick"))
                            .thenExecute(() -> body.accept(list));
                }));
    }

    private static final int CHUNKS = 5;
    final GameTestHelper helper;
    final ServerLevel level;
    final BlockPos centre;
    final List<Entity> spawned = new ArrayList<>();

    GameTestArena(GameTestHelper helper) {
        this.helper = helper;
        this.level = helper.getLevel();
        BlockPos corner = helper.absolutePos(BlockPos.ZERO).offset(0, 0, 1000 + 400 * arenas++);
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

    <T extends Mob> T spawn(EntityType<T> type, BlockPos pos, Consumer<T> setup) {
        T mob = type.create(level, EntitySpawnReason.COMMAND);
        mob.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
        // Mock players from other tests stay in the world; without this a far-away mob despawns under them.
        mob.setPersistenceRequired();
        setup.accept(mob);
        level.addFreshEntity(mob);
        spawned.add(mob);
        return mob;
    }

    Guard guard(BlockPos pos, GuardDuty duty) {
        return spawn(GuardEntityType.GUARD.get(), pos, g -> g.setData(ModAttachments.GUARD_DUTY, duty));
    }

    GarrisonData data() {
        return GarrisonData.get(level.getServer());
    }

    Territory territory(List<Area> areas, List<BlockPos> posts, List<BlockPos> patrol) {
        Settlement s = data().registerSettlement(SettlementKind.BOARD, level.dimension(), centre);
        Territory t = Territory.create(UUID.randomUUID(), "Test", s.id(), UUID.randomUUID())
                .withAreas(areas.stream().map(a -> new AreaEntry(UUID.randomUUID(), a)).toList())
                .withPosts(posts.stream().map(p -> new Post(UUID.randomUUID(), p)).toList())
                .withRoutes(TestRoutes.of(patrol));
        data().putTerritory(t);
        return t;
    }

    Territory territoryWithRoutes(List<PatrolRoute> routes) {
        Settlement s = data().registerSettlement(SettlementKind.BOARD, level.dimension(), centre);
        Territory t = Territory.create(UUID.randomUUID(), "Test", s.id(), UUID.randomUUID()).withRoutes(routes);
        data().putTerritory(t);
        return t;
    }

    RectArea rect(int x1, int z1, int x2, int z2) {
        return RectArea.of(centre.getX() + x1, centre.getY(), centre.getZ() + z1, centre.getX() + x2, centre.getY() + 4, centre.getZ() + z2);
    }

    GuardDuty home(BlockPos pos) {
        return GuardDuty.UNASSIGNED.withRole(GuardRole.HOME).withHome(Optional.of(GlobalPos.of(level.dimension(), pos)));
    }

    void check(boolean condition, String message) {
        helper.assertTrue(condition, message);
    }

    void succeed() {
        cleanUp();
        helper.succeed();
    }

    /** Removes what this arena spawned and lets its chunks go, without ending the test. */
    void cleanUp() {
        spawned.forEach(Entity::discard);
        forceChunks(centre, false);
    }
}

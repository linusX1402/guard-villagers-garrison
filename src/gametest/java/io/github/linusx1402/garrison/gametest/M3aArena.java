package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.registry.ModAttachments;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.GuardEntityType;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Shared fixture of the M3a membership and migration GameTests: forced 3x3 chunk groups far from every other test (one
 * band per test class, x spread per test), guards, ranked mock players and cleanup in every exit path.
 */
final class M3aArena {
    final GameTestHelper helper;
    final ServerLevel level;
    final BlockPos corner;
    private final List<BlockPos> forced = new ArrayList<>();
    private final List<Entity> spawned = new ArrayList<>();
    private final List<Runnable> cleanups = new ArrayList<>();
    private boolean released;
    /** Arena positions taken so far, as "x,z". */
    private static final java.util.Set<String> TAKEN = new java.util.HashSet<>();
    /** How far a test moves when another one has its position already; beyond every other arena. */
    private static final int MOVE = 2_000_000;

    private M3aArena(GameTestHelper helper, int x, int z) {
        this.helper = helper;
        this.level = helper.getLevel();
        BlockPos origin = helper.absolutePos(BlockPos.ZERO).offset(x, 0, z);
        this.corner = new BlockPos(origin.getX(), 64, origin.getZ());
        force(corner);
    }

    /** Registers a test with its own environment (so a test may change config); {@code x}/{@code z} place its arena. */
    static void register(RegisterGameTestsEvent event, String name, int ticks, int x, int z, Consumer<M3aArena> body) {
        Identifier id = Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, name);
        // --repeatCount runs the same test several times at once: every instance gets its own arena, 1000 blocks further on.
        java.util.concurrent.atomic.AtomicInteger instances = new java.util.concurrent.atomic.AtomicInteger();
        // Several test classes chose the same numbers. A shared position lets what one test leaves behind reach the next.
        int free = x;
        while (!TAKEN.add(free + "," + z)) free += MOVE;
        int arenaX = free;
        var env = event.registerEnvironment(id);
        event.registerTest(id, new GarrisonGameTests.LambdaTest(
                new TestData<>(env, Identifier.withDefaultNamespace("empty"), ticks + 20_000, 1, true), helper -> {
                    M3aArena arena = new M3aArena(helper, arenaX + 1_000 * instances.getAndIncrement(), z);
                    helper.startSequence().thenWaitUntil(() -> helper.assertTrue(TickingArea.loaded(arena.ready()), "chunks tick"))
                            .thenExecute(() -> arena.guarded(() -> body.accept(arena)));
                }));
    }

    /** Forces the 3x3 chunks around {@code around}; call before the test body (ready() waits for all groups). */
    void force(BlockPos around) {
        forced.add(around);
        setForced(around, true);
    }

    /** Forces the chunks around {@code around} and runs {@code body} once all forced chunks tick. */
    void forceThen(BlockPos around, Runnable body) {
        force(around);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(TickingArea.loaded(ready()), "far chunks tick"))
                .thenExecute(() -> guarded(body));
    }

    private void setForced(BlockPos around, boolean on) {
        int cx = around.getX() >> 4;
        int cz = around.getZ() >> 4;
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) level.setChunkForced(cx + x, cz + z, on);
    }

    boolean ready() {
        for (BlockPos p : forced) {
            for (int x = -16; x <= 16; x += 16) {
                for (int z = -16; z <= 16; z += 16) {
                    // a ticking chunk can still be waiting for its entities, which load on another thread
                    BlockPos at = p.offset(x, 0, z);
                    if (!level.isPositionEntityTicking(at) || !level.areEntitiesLoaded(net.minecraft.world.level.ChunkPos.pack(at))) return false;
                }
            }
        }
        return true;
    }

    BlockPos ground(int x, int z) {
        return level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, corner.offset(x, 0, z));
    }

    GarrisonData data() {
        return GarrisonData.get(level.getServer());
    }

    /** A guard with {@code duty} written straight to the attachment, as a saved guard decodes to. */
    Guard guard(BlockPos pos, GuardDuty duty, boolean noAi) {
        Guard guard = GuardEntityType.GUARD.get().create(level, EntitySpawnReason.COMMAND);
        guard.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
        guard.setPersistenceRequired();
        guard.setNoAi(noAi);
        guard.setData(ModAttachments.GUARD_DUTY, duty);
        level.addFreshEntity(guard);
        spawned.add(guard);
        return guard;
    }

    void track(Entity entity) {
        spawned.add(entity);
    }

    ServerPlayer player(BlockPos near, boolean rank) {
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        player.setPos(near.getX() + 1.5, near.getY(), near.getZ() + 0.5);
        if (rank) data().updateStanding(player.getUUID(), s -> s.withCommander(true));
        return player;
    }

    void onRelease(Runnable cleanup) {
        cleanups.add(cleanup);
    }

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

    void check(boolean condition, String message) {
        helper.assertTrue(condition, message);
    }

    void finish() {
        release();
        helper.succeed();
    }

    private void release() {
        if (released) return;
        released = true;
        cleanups.forEach(Runnable::run);
        spawned.forEach(Entity::discard);
        forced.forEach(p -> setForced(p, false));
    }

    static GuardDuty duty(Guard guard) {
        return guard.getData(ModAttachments.GUARD_DUTY);
    }
}

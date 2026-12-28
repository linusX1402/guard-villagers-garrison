package io.github.linusx1402.garrison.gametest;

import com.mojang.logging.LogUtils;
import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.ai.Mounts;
import io.github.linusx1402.garrison.model.Membership;
import io.github.linusx1402.garrison.model.MountLink;
import io.github.linusx1402.garrison.registry.ModAttachments;
import io.github.linusx1402.garrison.rules.MountKind;
import io.github.linusx1402.garrison.rules.MountedSpawnSpot;
import io.github.linusx1402.garrison.worldgen.GuardSpawns;
import io.github.linusx1402.garrison.worldgen.HorsePens;
import io.github.linusx1402.garrison.worldgen.HorsePens.PieceRef;
import io.github.linusx1402.garrison.worldgen.StableSpawns;
import io.github.linusx1402.garrison.worldgen.VillageMountedGuards;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.LongFunction;
import java.util.function.Predicate;
import java.util.stream.LongStream;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import net.minecraft.util.ProblemReporter;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.equine.Horse;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import org.slf4j.Logger;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Mounted guards at village horse pens. The village tests place a real plains village chunk by chunk with
 * {@code StructureStart.placeInChunk}, so a guard only appears if the {@code StructureStart} mixin applied.
 */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class MountedSpawnGameTests {
    private static final List<Item> HORSE_ARMOURS =
            List.of(Items.LEATHER_HORSE_ARMOR, Items.COPPER_HORSE_ARMOR, Items.GOLDEN_HORSE_ARMOR, Items.IRON_HORSE_ARMOR);
    private static final String HORSES = "minecraft:village/common/animals/horses_1";
    private static final int SEEDS = 3000;
    private static final int VILLAGES = 5;
    private static final Logger LOGGER = LogUtils.getLogger();

    private MountedSpawnGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        GameTestArena.register(event, "mounted_spawn_village", 200, VILLAGES, MountedSpawnGameTests::village);
        GameTestArena.register(event, "mounted_spawn_village_without_horses", 200, MountedSpawnGameTests::withoutHorses);
        GameTestArena.register(event, "mounted_spawn_beside_stable", 200, MountedSpawnGameTests::besideStable);
        GameTestArena.register(event, "mounted_spawn_zombie_village", 200, 2, MountedSpawnGameTests::zombie);
        GameTestArena.register(event, "mounted_spawn_disabled", 200, VILLAGES, MountedSpawnGameTests::disabled);
        GameTestArena.register(event, "mounted_spawn_survives_worldgen_save", 300, MountedSpawnGameTests::survivesSave);
        GameTestArena.register(event, "mounted_spawn_pen_across_chunks", 200, MountedSpawnGameTests::acrossChunks);
        GameTestArena.register(event, "mounted_spawn_not_indoors", 200, MountedSpawnGameTests::roofed);
        GameTestArena.register(event, "mounted_spawn_direct", 200, MountedSpawnGameTests::direct);
    }

    private static void village(List<GameTestArena> arenas) {
        GameTestArena first = arenas.get(0);
        GameTestArena hit = null;
        StructureStart hitStart = null;
        int hits = 0;
        for (GameTestArena a : arenas) {
            StructureStart start = find(a, refs -> !HorsePens.zombieVillage(refs) && hasOwner(refs));
            place(a, start);
            int count = penGuards(a, start).size();
            first.check(count <= 1, "more than one pen guard in a village: " + count);
            if (count == 0) continue;
            hits++;
            if (hit == null) {
                hit = a;
                hitStart = start;
            }
        }
        LOGGER.info("mounted guard spawn rate: {} of {}", hits, arenas.size());
        first.check(hit != null, "none of " + arenas.size() + " villages got a mounted guard");

        List<PieceRef> refs = HorsePens.refs(hitStart.getPieces());
        BoundingBox pen = HorsePens.pens(refs, 1).get(0);
        Guard guard = penGuards(hit, hitStart).get(0);
        Horse horse = checkGuard(hit, guard);
        // the horse stands on a block corner and covers the two columns on either side of it
        int x = Mth.floor(horse.getX()) - 1;
        int z = Mth.floor(horse.getZ()) - 1;
        hit.check(horse.getX() == x + 1 && horse.getZ() == z + 1, "horse is not in the middle of its footprint: " + horse.position());
        hit.check(x + 1 < pen.minX() || x > pen.maxX() || z + 1 < pen.minZ() || z > pen.maxZ(),
                "guard at " + horse.position() + " is inside the pen " + pen);
        List<BoundingBox> ground = HorsePens.openGround(refs);
        for (int i = 0; i < 4; i++) {
            int cx = x + (i & 1);
            int cz = z + (i >> 1);
            hit.check(ground.stream().anyMatch(b -> cx >= b.minX() && cx <= b.maxX() && cz >= b.minZ() && cz <= b.maxZ()),
                    "guard at " + horse.position() + " is not on a street or town centre");
        }
        GameTestArena checked = hit;
        checked.helper.runAfterDelay(20, () -> {
            checked.check(checkGuard(checked, guard) == horse, "the guard changed its horse");
            arenas.forEach(GameTestArena::cleanUp);
            checked.helper.succeed();
        });
    }

    private static void withoutHorses(GameTestArena a) {
        StructureStart start = find(a, refs -> !HorsePens.zombieVillage(refs) && HorsePens.pens(refs, 1).isEmpty());
        place(a, start);
        a.check(penGuards(a, start).isEmpty(), "a village without a horse piece got a mounted guard");
        a.succeed();
    }

    /** A stable brings its own mounted guard, on top of the guards at the pens. */
    private static void besideStable(GameTestArena a) {
        StructureStart start = find(a, refs -> !HorsePens.zombieVillage(refs) && hasOwner(refs) && !stableCells(refs).isEmpty());
        place(a, start);
        int cells = stableCells(HorsePens.refs(start.getPieces())).size();
        int all = mounted(a, start.getBoundingBox()).size();
        int pen = penGuards(a, start).size();
        a.check(cells == 1, "a village with " + cells + " stable guards");
        a.check(all - pen == 1, "stable guards: " + (all - pen));
        a.check(pen <= 1, "more than one pen guard next to a stable: " + pen);
        a.succeed();
    }

    private static void zombie(List<GameTestArena> arenas) {
        GameTestArena a = arenas.get(0);
        StructureStart start = find(a, refs -> HorsePens.zombieVillage(refs) && hasOwner(refs));
        place(a, start);
        a.check(mounted(a, start.getBoundingBox()).isEmpty(), "a zombie village got a mounted guard");

        // control: the same synthetic pieces give a guard only without the zombie piece
        GameTestArena b = arenas.get(1);
        List<PieceRef> healthy = pieces(b, (b.centre.getX() & ~15) + 8, (b.centre.getZ() & ~15) + 8);
        BoundingBox village = healthy.get(2).box();
        List<PieceRef> infected = new ArrayList<>(healthy);
        infected.add(new PieceRef("minecraft:village/plains/zombie/houses/plains_small_house_1", village));
        everyChunk(village, chunk -> VillageMountedGuards.afterStructure(() -> infected, b.level, chunk), b);
        b.check(mounted(b, village).isEmpty(), "guard although one piece is a zombie piece");
        everyChunk(village, chunk -> VillageMountedGuards.afterStructure(() -> healthy, b.level, chunk), b);
        List<Guard> guards = mounted(b, village);
        b.check(guards.size() == 1, "without the zombie piece there should be a guard, got " + guards.size());
        b.spawned.add(guards.get(0).getVehicle());
        b.spawned.add(guards.get(0));
        b.cleanUp();
        a.succeed();
    }

    private static void disabled(List<GameTestArena> arenas) {
        // a start whose village really has a spot is needed, so that only the config can explain a missing guard
        for (GameTestArena a : arenas) {
            StructureStart start = find(a, refs -> !HorsePens.zombieVillage(refs) && hasOwner(refs));
            // set, place and restore within one tick: no other test can see the changed value
            boolean before = GarrisonConfig.MOUNTED_GUARDS_IN_VILLAGES.get();
            try {
                GarrisonConfig.MOUNTED_GUARDS_IN_VILLAGES.set(false);
                place(a, start);
                a.check(penGuards(a, start).isEmpty(), "mounted guard although switched off");
                GarrisonConfig.MOUNTED_GUARDS_IN_VILLAGES.set(true);
                place(a, start);
            } finally {
                GarrisonConfig.MOUNTED_GUARDS_IN_VILLAGES.set(before);
            }
            int count = penGuards(a, start).size();
            a.check(count <= 1, "more than one pen guard in a village: " + count);
            if (count == 1) {
                arenas.forEach(GameTestArena::cleanUp);
                a.helper.succeed();
                return;
            }
        }
        arenas.get(0).check(false, "switched on again, none of " + arenas.size() + " villages got a guard");
    }

    /** The route of a generated entity: saved in the proto chunk, dropped, loaded again when the chunk is promoted. */
    private static void survivesSave(GameTestArena a) {
        float yaw = 90f;
        Optional<Guard> spawned = GuardSpawns.spawnMountedGuard(a.level, Vec3.atBottomCenterOf(a.at(0, 0)), yaw,
                MountKind.HORSE, RandomSource.create(7));
        a.check(spawned.isPresent(), "no guard");
        Guard before = spawned.get();
        Entity oldHorse = before.getVehicle();
        UUID horseId = oldHorse.getUUID();
        UUID guardId = before.getUUID();
        try (ProblemReporter.ScopedCollector reporter = new ProblemReporter.ScopedCollector(oldHorse.problemPath(), LOGGER)) {
            TagValueOutput out = TagValueOutput.createWithContext(reporter, a.level.registryAccess());
            a.check(oldHorse.save(out), "the horse was not saved");
            CompoundTag tag = out.buildResult();
            before.discard();
            oldHorse.discard();
            a.level.addWorldGenChunkEntities(EntityType.loadEntitiesRecursive(
                    TagValueInput.create(reporter, a.level.registryAccess(), List.of(tag)), a.level, EntitySpawnReason.LOAD));
        }
        a.check(a.level.getEntity(guardId) instanceof Guard loaded && loaded != before, "the guard was not loaded again");
        Guard guard = (Guard) a.level.getEntity(guardId);
        a.spawned.add(guard);
        Horse horse = checkGuard(a, guard);
        a.spawned.add(horse);
        a.check(horse.getUUID().equals(horseId), "another horse after loading");
        checkFacing(a, guard, horse, yaw);
        a.helper.runAfterDelay(120, () -> {
            a.check(checkGuard(a, guard) == horse, "the guard changed its horse");
            Membership membership = guard.getData(ModAttachments.GUARD_DUTY).membership();
            a.check(membership.pendingVillage() || membership.isMember(), "membership is " + membership);
            var speed = horse.getAttribute(Attributes.MOVEMENT_SPEED);
            a.check(speed.getModifier(Mounts.COMPENSATOR_ID) == null, "the base mod's speed compensator is still there");
            a.check(speed.getModifier(Mounts.SPEED_ID) != null, "no mounted speed modifier");
            a.succeed();
        });
    }

    private static void acrossChunks(GameTestArena a) {
        // a pen centred on the corner of four chunks
        int cx = a.centre.getX() & ~15;
        int cz = a.centre.getZ() & ~15;
        List<PieceRef> pieces = pieces(a, cx, cz);
        everyChunk(pieces.get(2).box(), chunk -> VillageMountedGuards.afterStructure(() -> pieces, a.level, chunk), a);
        List<Guard> guards = mounted(a, pieces.get(2).box());
        a.check(guards.size() == 1, "expected exactly one guard for a pen across four chunks, got " + guards.size());
        a.spawned.add(guards.get(0).getVehicle());
        a.spawned.add(guards.get(0));
        a.succeed();
    }

    private static void roofed(GameTestArena a) {
        int cx = (a.centre.getX() & ~15) + 8;
        int cz = (a.centre.getZ() & ~15) + 8;
        List<PieceRef> pieces = pieces(a, cx, cz);
        BoundingBox village = pieces.get(2).box();
        // high enough to leave the guard its headroom: only the roof itself can rule the floor out
        int roof = a.centre.getY() + MountedSpawnSpot.MOUNTED_HEADROOM + 1;
        roof(a, village, roof, true);
        everyChunk(village, chunk -> VillageMountedGuards.afterStructure(() -> pieces, a.level, chunk), a);
        int under = mounted(a, village).size();
        roof(a, village, roof, false);
        a.check(under == 0, "a guard was spawned under a roof");

        everyChunk(village, chunk -> VillageMountedGuards.afterStructure(() -> pieces, a.level, chunk), a);
        List<Guard> guards = mounted(a, village);
        a.check(guards.size() == 1, "without the roof the same pen should get a guard, got " + guards.size());
        a.spawned.add(guards.get(0).getVehicle());
        a.spawned.add(guards.get(0));
        a.succeed();
    }

    private static void direct(GameTestArena a) {
        float[] yaws = {0f, 90f, 180f, 270f};
        Guard[] guards = new Guard[yaws.length];
        for (int i = 0; i < yaws.length; i++) {
            Vec3 pos = Vec3.atBottomCenterOf(a.at(i * 6, 0));
            Optional<Guard> spawned = GuardSpawns.spawnMountedGuard(a.level, pos, yaws[i], MountKind.HORSE,
                    RandomSource.create(i));
            a.check(spawned.isPresent(), "no guard at yaw " + yaws[i]);
            Guard guard = spawned.get();
            guards[i] = guard;
            Horse horse = checkGuard(a, guard);
            a.check(horse.position().equals(pos), "horse at " + horse.position() + " instead of " + pos);
            checkFacing(a, guard, horse, yaws[i]);
            a.spawned.add(horse);
            a.spawned.add(guard);
        }
        a.helper.runAfterDelay(20, () -> {
            for (Guard guard : guards) checkGuard(a, guard);
            a.succeed();
        });
    }

    // ------------------------------------------------------------------ helpers

    /** The mounted guard as it has to look; returns its horse. */
    private static Horse checkGuard(GameTestArena a, Guard guard) {
        a.check(guard.getVehicle() instanceof Horse, "the guard does not ride a horse");
        Horse horse = (Horse) guard.getVehicle();
        a.check(horse.isTamed() && horse.getOwnerReference() == null, "the horse should be tamed and have no owner");
        a.check(!horse.isBaby(), "the horse is a foal");
        a.check(horse.getItemBySlot(EquipmentSlot.SADDLE).is(Items.SADDLE), "no saddle");
        a.check(HORSE_ARMOURS.contains(horse.getItemBySlot(EquipmentSlot.BODY).getItem()),
                "horse armour is " + horse.getItemBySlot(EquipmentSlot.BODY));
        a.check(guard.getMainHandItem().is(Items.IRON_SPEAR), "main hand is " + guard.getMainHandItem());
        MountLink link = guard.getData(ModAttachments.MOUNT);
        a.check(link.wantsMount() && link.horse().equals(Optional.of(horse.getUUID())), "mount link is " + link);
        return horse;
    }

    /** Horse and rider look the same way, with body and head. */
    private static void checkFacing(GameTestArena a, Guard guard, Horse horse, float yaw) {
        float[] actual = {horse.getYRot(), horse.getYHeadRot(), horse.yBodyRot, guard.getYRot(), guard.getYHeadRot(), guard.yBodyRot};
        for (float value : actual) {
            a.check(Math.abs(Mth.wrapDegrees(value - yaw)) < 0.01f,
                    "horse yRot/head/body, guard yRot/head/body are " + Arrays.toString(actual) + " instead of " + yaw);
        }
    }

    private static List<Guard> mounted(GameTestArena a, BoundingBox box) {
        return a.level.getEntitiesOfClass(Guard.class, AABB.of(box).inflate(2, 16, 2),
                guard -> guard.getData(ModAttachments.MOUNT).horse().isPresent());
    }

    /** The mounted guards of a just placed village without those of its stable: they stand on the stable's spawn pieces. */
    private static List<Guard> penGuards(GameTestArena a, StructureStart start) {
        List<BoundingBox> stable = stableCells(HorsePens.refs(start.getPieces()));
        return mounted(a, start.getBoundingBox()).stream()
                .filter(guard -> stable.stream().noneMatch(cell -> cell.isInside(guard.getVehicle().blockPosition()))).toList();
    }

    private static List<BoundingBox> stableCells(List<PieceRef> refs) {
        return refs.stream().filter(ref -> StableSpawns.MOUNTED_GUARD.toString().equals(ref.templateId())).map(PieceRef::box).toList();
    }

    private static boolean hasOwner(List<PieceRef> refs) {
        List<BoundingBox> pens = HorsePens.pens(refs, 1);
        return !pens.isEmpty() && MountedSpawnSpot.ownerChunk(pens.get(0), HorsePens.openGround(refs),
                GarrisonConfig.MOUNTED_SPAWN_SEARCH_RADIUS.get()).isPresent();
    }

    /** A horse piece in a 7 x 7 pen around (x, z) on the arena's ground, on a town centre of 49 x 49. */
    private static List<PieceRef> pieces(GameTestArena a, int x, int z) {
        int ground = a.centre.getY() - 1;
        return List.of(new PieceRef(HORSES, new BoundingBox(x - 1, ground, z - 1, x + 1, ground + 2, z + 1)),
                new PieceRef("pen", new BoundingBox(x - 3, ground, z - 3, x + 3, ground + 2, z + 3)),
                new PieceRef("minecraft:village/plains/town_centers/plains_fountain_01", new BoundingBox(x - 24, ground, z - 24, x + 24, ground + 8, z + 24)));
    }

    private static void roof(GameTestArena a, BoundingBox area, int y, boolean closed) {
        for (int x = area.minX(); x <= area.maxX(); x++) {
            for (int z = area.minZ(); z <= area.maxZ(); z++) {
                a.level.setBlock(new BlockPos(x, y, z), (closed ? Blocks.STONE : Blocks.AIR).defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        }
    }

    /** Calls {@code action} with the box of every chunk the structure touches, as world generation does. */
    private static void everyChunk(BoundingBox area, Consumer<BoundingBox> action, GameTestArena a) {
        for (int x = area.minX() >> 4; x <= area.maxX() >> 4; x++) {
            for (int z = area.minZ() >> 4; z <= area.maxZ() >> 4; z++) {
                action.accept(new BoundingBox(x << 4, a.level.getMinY(), z << 4, (x << 4) + 15, a.level.getMaxY(), (z << 4) + 15));
            }
        }
    }

    private static void place(GameTestArena a, StructureStart start) {
        // these tests expect at most one pen guard, so the limit is pinned to 1 (the default is 2), set and restored within one tick
        int perVillage = GarrisonConfig.MOUNTED_GUARDS_PER_VILLAGE.get();
        try {
            GarrisonConfig.MOUNTED_GUARDS_PER_VILLAGE.set(1);
            ChunkGenerator generator = a.level.getChunkSource().getGenerator();
        everyChunk(start.getBoundingBox(), chunk -> start.placeInChunk(a.level, a.level.structureManager(), generator,
                a.level.getRandom(), chunk, new ChunkPos(chunk.minX() >> 4, chunk.minZ() >> 4)), a);
        } finally {
            GarrisonConfig.MOUNTED_GUARDS_PER_VILLAGE.set(perVillage);
        }
        a.spawned.addAll(a.level.getEntitiesOfClass(Entity.class, AABB.of(start.getBoundingBox()).inflate(2, 16, 2),
                e -> !(e instanceof Player)));
    }

    /** A plains village start in or next to the middle chunk of the arena that satisfies {@code wanted}. */
    private static StructureStart find(GameTestArena a, Predicate<List<PieceRef>> wanted) {
        StructureStart start = search(a, wanted);
        a.check(start != null, "no matching village start in " + SEEDS + " seeds");
        return start;
    }

    private static StructureStart search(GameTestArena a, Predicate<List<PieceRef>> wanted) {
        ChunkPos middle = new ChunkPos(a.centre.getX() >> 4, a.centre.getZ() >> 4);
        return plainsVillages(a, SEEDS, seed -> new ChunkPos(middle.x() + (int) (seed % 3) - 1, middle.z() + (int) (seed / 3 % 3) - 1)).filter(start -> wanted.test(HorsePens.refs(start.getPieces()))).findFirst().orElse(null);
    }

    /**
     * The plains village starts of the first {@code seeds} seeds, generated one by one, not placed. The number of garrison
     * buildings hangs on the position of a village, not on the seed (30% of all positions get none), so {@code chunkOf} has
     * to vary the chunk as well.
     */
    static Stream<StructureStart> plainsVillages(GameTestArena a, int seeds, LongFunction<ChunkPos> chunkOf) {
        var access = a.level.registryAccess();
        ChunkGenerator generator = a.level.getChunkSource().getGenerator();
        RandomState randomState = a.level.getChunkSource().randomState();
        var sampler = randomState.createClimateSampler(SamplerContext.builder().build());
        Holder<Structure> village = access.lookupOrThrow(Registries.STRUCTURE).getOrThrow(BuiltinStructures.VILLAGE_PLAINS);
        return LongStream.range(0, seeds).mapToObj(seed -> village.value().generate(village, a.level.dimension(), access, generator,
                generator.getBiomeSource(), sampler, randomState, a.level.getStructureTemplateManager(), seed, chunkOf.apply(seed), a.level,
                biome -> true)).filter(start -> start != null && !start.getPieces().isEmpty());
    }
}

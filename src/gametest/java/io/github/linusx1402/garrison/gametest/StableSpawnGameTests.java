package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.registry.ModAttachments;
import io.github.linusx1402.garrison.model.Membership;
import io.github.linusx1402.garrison.model.MountLink;
import io.github.linusx1402.garrison.worldgen.StableSpawns;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.equine.Horse;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.JigsawBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.pools.StructurePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import net.minecraft.world.level.levelgen.structure.templatesystem.LiquidSettings;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * The spawn pieces of the village stable, placed as worldgen places them (legacy element, rigid), in every rotation.
 * Covers {@code StableSpawns} and its mixin hook.
 */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class StableSpawnGameTests {
    private static final List<Rotation> ROTATIONS =
            List.of(Rotation.NONE, Rotation.CLOCKWISE_90, Rotation.CLOCKWISE_180, Rotation.COUNTERCLOCKWISE_90);
    /** South based, in the order of {@link #ROTATIONS}. */
    private static final float[] YAWS = {0f, 90f, 180f, 270f};

    private StableSpawnGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        GameTestArena.register(event, "stable_spawn_horse", 200, StableSpawnGameTests::horse);
        GameTestArena.register(event, "stable_spawn_mounted_guard", 200, StableSpawnGameTests::mountedGuard);
        GameTestArena.register(event, "stable_spawn_foot_guard", 200, StableSpawnGameTests::footGuard);
        GameTestArena.register(event, "stable_spawn_one_chunk", 200, StableSpawnGameTests::oneChunk);
    }

    private static void horse(GameTestArena a) {
        StructurePoolElement element = element(a, StableSpawns.HORSE);
        for (int i = 0; i < ROTATIONS.size(); i++) {
            Rotation rotation = ROTATIONS.get(i);
            BlockPos cell = a.at(i * 8, 0);
            checkJigsaw(a, element, cell, rotation);
            place(a, element, cell, rotation, element.getBoundingBox(a.level.getStructureTemplateManager(), cell, rotation).inflatedBy(1));

            List<Horse> horses = near(a, Horse.class, cell);
            a.spawned.addAll(horses);
            a.check(horses.size() == 1, rotation + ": " + horses.size() + " horses");
            a.check(near(a, Guard.class, cell).isEmpty(), rotation + ": a guard at the horse piece");
            a.check(a.level.getBlockState(cell).isAir(), rotation + ": a block was left on the cell");
            Horse horse = horses.getFirst();
            a.check(horse.position().equals(Vec3.atBottomCenterOf(cell)), rotation + ": horse at " + horse.position());
            checkYaw(a, horse.getYRot(), YAWS[i]);
            checkYaw(a, horse.getYHeadRot(), YAWS[i]);
            checkYaw(a, horse.yBodyRot, YAWS[i]);
            a.check(!horse.isBaby(), "a foal");
            a.check(!horse.isTamed() && horse.getOwnerReference() == null, "the horse should be wild");
            a.check(horse.getItemBySlot(EquipmentSlot.SADDLE).isEmpty(), "saddled");
            a.check(horse.getItemBySlot(EquipmentSlot.BODY).isEmpty(), "armoured");
            a.check(horse.isPersistenceRequired(), "not persistent");
        }
        a.succeed();
    }

    private static void mountedGuard(GameTestArena a) {
        StructurePoolElement element = element(a, StableSpawns.MOUNTED_GUARD);
        for (int i = 0; i < ROTATIONS.size(); i++) {
            Rotation rotation = ROTATIONS.get(i);
            BlockPos cell = a.at(i * 8, 0);
            checkJigsaw(a, element, cell, rotation);
            place(a, element, cell, rotation, element.getBoundingBox(a.level.getStructureTemplateManager(), cell, rotation).inflatedBy(1));

            List<Guard> guards = near(a, Guard.class, cell);
            List<Horse> horses = near(a, Horse.class, cell);
            a.spawned.addAll(horses);
            a.spawned.addAll(guards);
            a.check(guards.size() == 1 && horses.size() == 1, rotation + ": " + guards.size() + " guards, " + horses.size() + " horses");
            Guard guard = guards.getFirst();
            Horse horse = horses.getFirst();
            a.check(guard.getVehicle() == horse, "the guard does not ride the horse");
            a.check(horse.position().equals(Vec3.atBottomCenterOf(cell)), rotation + ": horse at " + horse.position());
            checkYaw(a, horse.getYRot(), YAWS[i]);
            checkYaw(a, guard.getYRot(), YAWS[i]);
            a.check(horse.isTamed() && horse.getOwnerReference() == null, "the horse should be tamed and have no owner");
            a.check(horse.getItemBySlot(EquipmentSlot.SADDLE).is(Items.SADDLE), "no saddle");
            a.check(guard.getMainHandItem().is(Items.IRON_SPEAR), "main hand is " + guard.getMainHandItem());
            MountLink link = guard.getData(ModAttachments.MOUNT);
            a.check(link.wantsMount() && link.horse().equals(Optional.of(horse.getUUID())), "mount link is " + link);
            a.check(guard.getData(ModAttachments.GUARD_DUTY).membership().equals(Membership.PENDING_VILLAGE),
                    "membership is " + guard.getData(ModAttachments.GUARD_DUTY).membership());
        }
        a.succeed();
    }

    /** With stableGuardMounted off the same piece gives one building guard on foot and no horse. */
    private static void footGuard(GameTestArena a) {
        BlockPos cell = a.at(0, 0);
        // set, place and restore within one tick: no other test can see the changed value
        boolean before = GarrisonConfig.STABLE_GUARD_MOUNTED.get();
        try {
            GarrisonConfig.STABLE_GUARD_MOUNTED.set(false);
            StructurePoolElement element = element(a, StableSpawns.MOUNTED_GUARD);
            place(a, element, cell, Rotation.NONE,
                    element.getBoundingBox(a.level.getStructureTemplateManager(), cell, Rotation.NONE).inflatedBy(1));
        } finally {
            GarrisonConfig.STABLE_GUARD_MOUNTED.set(before);
        }
        List<Guard> guards = near(a, Guard.class, cell);
        a.spawned.addAll(guards);
        a.check(near(a, Horse.class, cell).isEmpty(), "a horse for a guard on foot");
        a.check(guards.size() == 1, guards.size() + " guards");
        Guard guard = guards.getFirst();
        a.check(guard.getVehicle() == null && guard.getData(ModAttachments.MOUNT).horse().isEmpty(), "the guard is mounted");
        a.check(guard.position().equals(Vec3.atBottomCenterOf(cell)), "guard at " + guard.position());
        a.check(!guard.getMainHandItem().isEmpty(), "no building gear");
        a.check(guard.getData(ModAttachments.GUARD_DUTY).membership().equals(Membership.PENDING_VILLAGE),
                "membership is " + guard.getData(ModAttachments.GUARD_DUTY).membership());
        a.succeed();
    }

    /** A cell at a chunk border: only the call whose chunk box holds the cell spawns, the neighbour chunk's does not. */
    private static void oneChunk(GameTestArena a) {
        int x = (a.centre.getX() & ~15) + 15;
        int z = (a.centre.getZ() & ~15) + 8;
        int offset = 0;
        for (Identifier id : List.of(StableSpawns.HORSE, StableSpawns.MOUNTED_GUARD)) {
            BlockPos cell = new BlockPos(x, a.centre.getY(), z + offset);
            offset += 8;
            StructurePoolElement element = element(a, id);
            for (int cx : new int[] {cell.getX() >> 4, (cell.getX() >> 4) + 1}) {
                int cz = cell.getZ() >> 4;
                place(a, element, cell, Rotation.NONE,
                        new BoundingBox(cx * 16, a.level.getMinY(), cz * 16, cx * 16 + 15, a.level.getMaxY(), cz * 16 + 15));
            }
            List<Horse> horses = near(a, Horse.class, cell);
            List<Guard> guards = near(a, Guard.class, cell);
            a.spawned.addAll(horses);
            a.spawned.addAll(guards);
            a.check(horses.size() == 1, id + ": " + horses.size() + " horses");
            a.check(guards.size() == (id.equals(StableSpawns.MOUNTED_GUARD) ? 1 : 0), id + ": " + guards.size() + " guards");
        }
        a.succeed();
    }

    // ------------------------------------------------------------------ helpers

    private static StructurePoolElement element(GameTestArena a, Identifier template) {
        var processors = a.level.registryAccess().lookupOrThrow(Registries.PROCESSOR_LIST)
                .getOrThrow(ResourceKey.create(Registries.PROCESSOR_LIST, Identifier.withDefaultNamespace("empty")));
        return StructurePoolElement.legacy(template.toString(), processors).apply(StructureTemplatePool.Projection.RIGID);
    }

    private static void place(GameTestArena a, StructurePoolElement element, BlockPos pos, Rotation rotation, BoundingBox chunkBB) {
        a.check(element.place(a.level.getStructureTemplateManager(), a.level, a.level.structureManager(),
                a.level.getChunkSource().getGenerator(), pos, pos, rotation, chunkBB, RandomSource.create(pos.asLong()),
                LiquidSettings.APPLY_WATERLOGGING, false), "the piece was not placed");
    }

    /**
     * The piece's jigsaw is on the cell itself and faces down, so it hangs on a jigsaw facing up one block below: the cell
     * is the one in front of the stable's jigsaw. Its top is the way the mob looks.
     */
    private static void checkJigsaw(GameTestArena a, StructurePoolElement element, BlockPos cell, Rotation rotation) {
        var jigsaws = element.getShuffledJigsawBlocks(a.level.getStructureTemplateManager(), cell, rotation, RandomSource.create(0));
        a.check(jigsaws.size() == 1, jigsaws.size() + " jigsaws");
        var info = jigsaws.getFirst();
        a.check(info.pos().equals(cell), "jigsaw at " + info.pos() + " instead of " + cell);
        a.check(JigsawBlock.getFrontFacing(info.state()) == Direction.DOWN, "jigsaw faces " + JigsawBlock.getFrontFacing(info.state()));
        a.check(JigsawBlock.getTopFacing(info.state()) == rotation.rotate(Direction.SOUTH),
                rotation + ": jigsaw top is " + JigsawBlock.getTopFacing(info.state()));
    }

    private static <T extends net.minecraft.world.entity.Entity> List<T> near(GameTestArena a, Class<T> type, BlockPos cell) {
        return a.level.getEntitiesOfClass(type, new AABB(cell).inflate(2));
    }

    private static void checkYaw(GameTestArena a, float actual, float expected) {
        a.check(Math.abs(Mth.wrapDegrees(actual - expected)) < 0.01f, "yaw is " + actual + " instead of " + expected);
    }
}

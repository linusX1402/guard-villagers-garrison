package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.registry.ModAttachments;
import io.github.linusx1402.garrison.model.Membership;
import io.github.linusx1402.garrison.model.MountLink;
import io.github.linusx1402.garrison.worldgen.StableSpawns;
import io.github.linusx1402.garrison.ai.Seats;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.Mth;
import net.minecraft.util.ProblemReporter;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.camel.Camel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.equine.Horse;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.JigsawBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.pools.StructurePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import net.minecraft.world.level.levelgen.structure.templatesystem.LiquidSettings;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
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
        GameTestArena.register(event, "stable_spawn_camel", 200, StableSpawnGameTests::camel);
        GameTestArena.register(event, "stable_spawn_camel_pair", 200, StableSpawnGameTests::camelPair);
        GameTestArena.register(event, "stable_spawn_camel_pair_on_foot_when_off", 200, StableSpawnGameTests::camelPairOnFoot);
        GameTestArena.register(event, "camel_pair_survives_save_load", 200, StableSpawnGameTests::camelPairSaveLoad);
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

    private static void camel(GameTestArena a) {
        StructurePoolElement element = element(a, StableSpawns.CAMEL);
        for (int i = 0; i < ROTATIONS.size(); i++) {
            Rotation rotation = ROTATIONS.get(i);
            BlockPos cell = a.at(i * 8, 0);
            checkJigsaw(a, element, cell, rotation);
            place(a, element, cell, rotation, element.getBoundingBox(a.level.getStructureTemplateManager(), cell, rotation).inflatedBy(1));

            List<Camel> camels = near(a, Camel.class, cell);
            a.spawned.addAll(camels);
            a.check(camels.size() == 1, rotation + ": " + camels.size() + " camels");
            a.check(near(a, Guard.class, cell).isEmpty(), rotation + ": a guard at the camel piece");
            Camel camel = camels.getFirst();
            a.check(camel.position().equals(Vec3.atBottomCenterOf(cell)), rotation + ": camel at " + camel.position());
            checkYaw(a, camel.getYRot(), YAWS[i]);
            checkYaw(a, camel.yBodyRot, YAWS[i]);
            a.check(!camel.isBaby(), "a calf");
            a.check(camel.getOwnerReference() == null, "the camel has an owner");
            a.check(camel.getItemBySlot(EquipmentSlot.SADDLE).isEmpty(), "saddled");
            a.check(camel.isPersistenceRequired(), "not persistent");
            a.check(camel.getPassengers().isEmpty(), "ridden");
        }
        a.succeed();
    }

    private static void camelPair(GameTestArena a) {
        StructurePoolElement element = element(a, StableSpawns.MOUNTED_CAMEL_GUARD);
        for (int i = 0; i < ROTATIONS.size(); i++) {
            Rotation rotation = ROTATIONS.get(i);
            BlockPos cell = a.at(i * 8, 0);
            checkJigsaw(a, element, cell, rotation);
            place(a, element, cell, rotation, element.getBoundingBox(a.level.getStructureTemplateManager(), cell, rotation).inflatedBy(1));

            List<Guard> guards = near(a, Guard.class, cell);
            List<Camel> camels = near(a, Camel.class, cell);
            a.spawned.addAll(camels);
            a.spawned.addAll(guards);
            a.check(guards.size() == 2 && camels.size() == 1, rotation + ": " + guards.size() + " guards, " + camels.size() + " camels");
            Camel camel = camels.getFirst();
            a.check(camel.position().equals(Vec3.atBottomCenterOf(cell)), rotation + ": camel at " + camel.position());
            checkYaw(a, camel.getYRot(), YAWS[i]);
            a.check(!camel.isBaby() && camel.getOwnerReference() == null && camel.isPersistenceRequired(), "camel state");
            a.check(camel.getItemBySlot(EquipmentSlot.SADDLE).is(Items.SADDLE), "no saddle");
            a.check(camel.getItemBySlot(EquipmentSlot.BODY).isEmpty(), "the camel is armoured");
            a.check(camel.getPassengers().size() == 2, camel.getPassengers().size() + " riders");
            Guard driver = Seats.driver(camel).orElse(null);
            Guard gunner = Seats.gunner(camel).orElse(null);
            a.check(driver != null && gunner != null && driver != gunner, "driver " + driver + ", gunner " + gunner);
            a.check(camel.getFirstPassenger() == driver, "the driver is not in front");
            checkYaw(a, driver.getYRot(), YAWS[i]);
            checkYaw(a, gunner.getYRot(), YAWS[i]);
            a.check(driver.getMainHandItem().is(Items.IRON_SPEAR), "driver hand is " + driver.getMainHandItem());
            a.check(gunner.getMainHandItem().is(Items.CROSSBOW), "gunner hand is " + gunner.getMainHandItem());
            checkPair(a, camel, driver, gunner);
        }
        a.succeed();
    }

    /** Both guards seated, linked to the camel (only the second one as gunner), village members without an owner. */
    private static void checkPair(GameTestArena a, Camel camel, Guard driver, Guard gunner) {
        MountLink front = driver.getData(ModAttachments.MOUNT);
        MountLink back = gunner.getData(ModAttachments.MOUNT);
        a.check(front.wantsMount() && front.horse().equals(Optional.of(camel.getUUID())) && !front.gunner(), "driver link is " + front);
        a.check(back.wantsMount() && back.horse().equals(Optional.of(camel.getUUID())) && back.gunner(), "gunner link is " + back);
        a.check(Seats.partner(driver).orElse(null) == gunner && Seats.isGunner(gunner) && !Seats.isGunner(driver), "seat roles");
        for (Guard guard : List.of(driver, gunner)) {
            var duty = guard.getData(ModAttachments.GUARD_DUTY);
            a.check(duty.membership().equals(Membership.PENDING_VILLAGE), "membership is " + duty.membership());
            a.check(guard.getOwner() == null, "a guard has an owner");
        }
    }

    /** With stableGuardMounted off the pair piece gives two guards on foot and no camel. */
    private static void camelPairOnFoot(GameTestArena a) {
        BlockPos cell = a.at(0, 0);
        boolean before = GarrisonConfig.STABLE_GUARD_MOUNTED.get();
        try {
            GarrisonConfig.STABLE_GUARD_MOUNTED.set(false);
            StructurePoolElement element = element(a, StableSpawns.MOUNTED_CAMEL_GUARD);
            place(a, element, cell, Rotation.NONE,
                    element.getBoundingBox(a.level.getStructureTemplateManager(), cell, Rotation.NONE).inflatedBy(1));
        } finally {
            GarrisonConfig.STABLE_GUARD_MOUNTED.set(before);
        }
        List<Guard> guards = near(a, Guard.class, cell);
        a.spawned.addAll(guards);
        a.check(near(a, Camel.class, cell).isEmpty(), "a camel for guards on foot");
        a.check(guards.size() == 2, guards.size() + " guards");
        for (Guard guard : guards) {
            a.check(guard.getVehicle() == null && guard.getData(ModAttachments.MOUNT).horse().isEmpty(), "a guard is mounted");
            a.check(!guard.getMainHandItem().isEmpty(), "no building gear");
            a.check(guard.getData(ModAttachments.GUARD_DUTY).membership().equals(Membership.PENDING_VILLAGE), "membership");
        }
        a.succeed();
    }

    /** Saved as the world saves it, the pair loads with its seats, order and links. */
    private static void camelPairSaveLoad(GameTestArena a) {
        BlockPos cell = a.at(0, 0);
        StructurePoolElement element = element(a, StableSpawns.MOUNTED_CAMEL_GUARD);
        place(a, element, cell, Rotation.NONE,
                element.getBoundingBox(a.level.getStructureTemplateManager(), cell, Rotation.NONE).inflatedBy(1));
        List<Camel> camels = near(a, Camel.class, cell);
        a.spawned.addAll(camels);
        a.spawned.addAll(near(a, Guard.class, cell));
        a.check(camels.size() == 1, camels.size() + " camels");
        Camel camel = camels.getFirst();
        Guard driver = Seats.driver(camel).orElseThrow();
        Guard gunner = Seats.gunner(camel).orElseThrow();
        var access = a.level.registryAccess();
        var out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, access);
        a.check(camel.save(out), "the camel saves with its riders");
        Entity loaded = EntityType.loadEntityRecursive(TagValueInput.create(ProblemReporter.DISCARDING, access, out.buildResult()),
                a.level, EntitySpawnReason.LOAD, entity -> entity);
        a.check(loaded instanceof Camel && loaded.getPassengers().size() == 2, "both riders load");
        a.check(loaded.getPassengers().get(0).getUUID().equals(driver.getUUID()), "the driver is not in front");
        a.check(loaded.getPassengers().get(1).getUUID().equals(gunner.getUUID()), "the gunner is not behind");
        checkPair(a, (Camel) loaded, Seats.driver(loaded).orElseThrow(), Seats.gunner(loaded).orElseThrow());
        a.check(loaded.getPassengers().get(1).getData(ModAttachments.MOUNT).gunner(), "the gunner flag is lost");
        a.succeed();
    }

    /** A cell at a chunk border: only the call whose chunk box holds the cell spawns, the neighbour chunk's does not. */
    private static void oneChunk(GameTestArena a) {
        int x = (a.centre.getX() & ~15) + 15;
        int z = (a.centre.getZ() & ~15) + 8;
        int offset = 0;
        for (Identifier id : List.of(StableSpawns.HORSE, StableSpawns.MOUNTED_GUARD, StableSpawns.CAMEL, StableSpawns.MOUNTED_CAMEL_GUARD)) {
            BlockPos cell = new BlockPos(x, a.centre.getY(), z + offset);
            offset += 8;
            StructurePoolElement element = element(a, id);
            for (int cx : new int[] {cell.getX() >> 4, (cell.getX() >> 4) + 1}) {
                int cz = cell.getZ() >> 4;
                place(a, element, cell, Rotation.NONE,
                        new BoundingBox(cx * 16, a.level.getMinY(), cz * 16, cx * 16 + 15, a.level.getMaxY(), cz * 16 + 15));
            }
            List<Horse> horses = near(a, Horse.class, cell);
            List<Camel> camels = near(a, Camel.class, cell);
            List<Guard> guards = near(a, Guard.class, cell);
            a.spawned.addAll(horses);
            a.spawned.addAll(camels);
            a.spawned.addAll(guards);
            boolean horse = id.equals(StableSpawns.HORSE) || id.equals(StableSpawns.MOUNTED_GUARD);
            a.check(horses.size() == (horse ? 1 : 0), id + ": " + horses.size() + " horses");
            a.check(camels.size() == (horse ? 0 : 1), id + ": " + camels.size() + " camels");
            int expected = id.equals(StableSpawns.MOUNTED_GUARD) ? 1 : id.equals(StableSpawns.MOUNTED_CAMEL_GUARD) ? 2 : 0;
            a.check(guards.size() == expected, id + ": " + guards.size() + " guards");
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
